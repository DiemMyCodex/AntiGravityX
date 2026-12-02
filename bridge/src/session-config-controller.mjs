import { AcpRpcError, isAcpExitedError } from './acp-client.mjs';
import { saveSessionMeta } from './bridge-store.mjs';
import {
  extractConfigFromOptions,
  normalizeAcpMode,
  normalizeEventForWs,
  resolveAcpEffortValue,
  resolveAcpModelValue,
  resolveOrchestratorAcpTarget,
} from './event-normalizer.mjs';

const SAFE_SESSION_ID_REGEX = /^[A-Za-z0-9._-]{3,80}$/;

/**
 * Manage session metadata overlays, ACP config synchronization, and normalized ACP event relay.
 */
export function createSessionConfigController({
  acpClient,
  metaPath,
  sessionMeta,
  deletedSet,
  state,
  appliedConfig,
  pendingConfig,
  sessionMessageIds,
  suppressedReplaySessions,
  broadcast,
  sendWsError,
  isStopped,
}) {
  let activeConfigBatch = null;
  const sessionsRefreshInFlight = new Map();

  function resetAppliedConfig() {
    appliedConfig.sessionId = null;
    appliedConfig.modelValue = '';
    appliedConfig.effortValue = '';
    appliedConfig.modeValue = '';
  }

  function persistSessionMeta() {
    saveSessionMeta(metaPath, {
      renamed: sessionMeta.renamed,
      deleted: Array.from(deletedSet),
    });
  }

  function applySessionMetaToList(rawSessions) {
    if (!Array.isArray(rawSessions)) return [];
    return rawSessions
      .filter((s) => s && typeof s.sessionId === 'string' && !deletedSet.has(s.sessionId))
      .map((s) => {
        const renamedTitle = sessionMeta.renamed[s.sessionId];
        if (typeof renamedTitle === 'string' && renamedTitle.trim()) {
          return { ...s, title: renamedTitle.trim() };
        }
        return s;
      });
  }

  function ensureSessionInState(sessionId, { cwd: sessionCwd = '', title = '' } = {}) {
    if (!sessionId || deletedSet.has(sessionId)) return;
    const cleanTitle = (sessionMeta.renamed[sessionId] || title || 'New Chat').trim();
    const nowIso = new Date().toISOString();
    const existingIdx = state.sessions.findIndex((s) => s && s.sessionId === sessionId);
    if (existingIdx >= 0) {
      const prev = state.sessions[existingIdx];
      const prevTitle = String(prev.title ?? '').trim();
      const shouldReplaceTitle =
        Boolean(cleanTitle) &&
        (!prevTitle || prevTitle === 'New Chat' || prevTitle === 'Session') &&
        cleanTitle !== 'New Chat';
      const updated = {
        ...prev,
        ...(sessionCwd ? { cwd: sessionCwd } : {}),
        ...(shouldReplaceTitle ? { title: cleanTitle } : {}),
        updatedAt: nowIso,
      };
      state.sessions = [
        updated,
        ...state.sessions.filter((_, idx) => idx !== existingIdx),
      ];
    } else {
      state.sessions = [
        {
          sessionId,
          cwd: sessionCwd || state.cwd,
          title: cleanTitle || 'New Chat',
          updatedAt: nowIso,
        },
        ...state.sessions,
      ];
    }
  }

  function refreshSessionsFromAcp({ cwd: filterCwd = '' } = {}) {
    const key = String(filterCwd || '');
    const existing = sessionsRefreshInFlight.get(key);
    if (existing) {
      return existing;
    }
    const pending = (async () => {
      try {
        const listParams = key ? { cwd: key } : {};
        let res;
        try {
          res = await acpClient.sessionList(listParams);
        } catch (err) {
          if (!isAcpExitedError(err)) throw err;
          await acpClient.ensureStarted();
          res = await acpClient.sessionList(listParams);
        }
        let sessions = applySessionMetaToList(Array.isArray(res?.sessions) ? res.sessions : []);
        if (state.sessionId && !deletedSet.has(state.sessionId)) {
          const localEntry = state.sessions.find((s) => s && s.sessionId === state.sessionId);
          if (localEntry && sessions.every((s) => s && s.sessionId !== state.sessionId)) {
            sessions = [localEntry, ...sessions];
          }
        }
        state.sessions = sessions;
        return sessions;
      } catch {
        return state.sessions;
      } finally {
        if (sessionsRefreshInFlight.get(key) === pending) {
          sessionsRefreshInFlight.delete(key);
        }
      }
    })();
    sessionsRefreshInFlight.set(key, pending);
    return pending;
  }

  function captureSessionResultState(res) {
    if (!res || typeof res !== 'object') return;
    if (Array.isArray(res.configOptions)) {
      state.configOptions = res.configOptions;
    }
    const extracted = extractConfigFromOptions(res.configOptions);
    const currentModelId = res.models?.currentModelId ?? res.models?.current_model_id;
    const incomingModelId = (typeof currentModelId === 'string' && currentModelId.trim())
      ? currentModelId.trim()
      : extracted.modelId;

    const orchTarget = /orchestrator/i.test(state.modelId)
      ? resolveOrchestratorAcpTarget(state.modelId, state.orchestrator, state.configOptions, state.models)
      : null;

    if (incomingModelId) {
      const incomingValue = resolveAcpModelValue(incomingModelId, state.configOptions);
      if (!orchTarget?.routedFromOrchestrator || incomingValue !== orchTarget.modelValue) {
        state.modelId = incomingModelId;
      }
    }

    if (Array.isArray(res.configOptions)) {
      if (extracted.effort) {
        state.effort = extracted.effort;
      } else if (
        res.configOptions.length > 0 &&
        !res.configOptions.some((o) => o && (o.id === 'thought_level' || o.category === 'thought_level'))
      ) {
        if (orchTarget?.routedFromOrchestrator && orchTarget.effortValue) {
          state.effort = orchTarget.effortValue;
        } else {
          state.effort = '';
        }
      }
      if (extracted.mode) state.mode = extracted.mode;
    }

    const currentModeId = res.modes?.currentModeId ?? res.modes?.current_mode_id;
    if (typeof currentModeId === 'string' && currentModeId.trim()) {
      state.mode = normalizeAcpMode(currentModeId);
    }
  }

  function syncAppliedConfigFromResult(sessionId, res) {
    const configOpts = Array.isArray(res?.configOptions) ? res.configOptions : state.configOptions;
    const extracted = extractConfigFromOptions(configOpts);
    const resModel = String(
      res?.models?.currentModelId ?? res?.models?.current_model_id ?? extracted.modelId ?? '',
    ).trim();
    const resEffort = String(extracted.effort ?? '').trim().toLowerCase();
    const resModeRaw = String(
      res?.modes?.currentModeId ?? res?.modes?.current_mode_id ?? extracted.mode ?? '',
    ).trim();

    appliedConfig.sessionId = sessionId;
    appliedConfig.modelValue = resModel ? resolveAcpModelValue(resModel, configOpts) : '';
    appliedConfig.effortValue = resEffort ? resolveAcpEffortValue(resEffort, configOpts) : '';
    appliedConfig.modeValue = resModeRaw ? normalizeAcpMode(resModeRaw) : '';
  }

  function isSessionNotFoundError(err) {
    return err instanceof AcpRpcError && /session\s+not\s+found/i.test(String(err.message ?? ''));
  }

  async function ensureSessionAttachedSilently(sessionId) {
    if (!sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return false;
    const preserved = {
      modelId: state.modelId,
      effort: state.effort,
      mode: state.mode,
    };
    suppressedReplaySessions.add(sessionId);
    try {
      let res;
      try {
        res = await acpClient.sessionResume({ sessionId, cwd: state.cwd });
      } catch (err) {
        if (!isAcpExitedError(err)) throw err;
        await acpClient.ensureStarted();
        res = await acpClient.sessionResume({ sessionId, cwd: state.cwd });
      }
      captureSessionResultState(res);
      syncAppliedConfigFromResult(sessionId, res);
      return true;
    } catch {
      return false;
    } finally {
      suppressedReplaySessions.delete(sessionId);
      if (preserved.modelId) state.modelId = preserved.modelId;
      if (preserved.effort) state.effort = preserved.effort;
      if (preserved.mode) state.mode = preserved.mode;
    }
  }

  function hasThoughtLevelOption() {
    return Array.isArray(state.configOptions) &&
      state.configOptions.some((o) => o && (o.id === 'thought_level' || o.category === 'thought_level'));
  }

  function resolveConfigStep(stepName, desired, onlyIfChanged, sameSession) {
    const targetModelCandidate = desired.modelId || (/orchestrator/i.test(state.modelId) ? state.modelId : '');
    const orchTarget = targetModelCandidate
      ? resolveOrchestratorAcpTarget(targetModelCandidate, state.orchestrator, state.configOptions, state.models)
      : null;

    if (stepName === 'model' && desired.modelId) {
      const value = orchTarget?.routedFromOrchestrator
        ? orchTarget.modelValue
        : resolveAcpModelValue(desired.modelId, state.configOptions);
      if (value && (!onlyIfChanged || !sameSession || appliedConfig.modelValue !== value)) {
        return { configId: 'model', value, field: 'modelValue' };
      }
      return null;
    }
    if (stepName === 'thought_level') {
      const targetEffort = orchTarget?.routedFromOrchestrator
        ? (orchTarget.effortValue || desired.effort || '')
        : (desired.modelId && /orchestrator/i.test(desired.modelId) ? '' : (desired.effort || ''));

      if (!targetEffort) {
        if (Array.isArray(state.configOptions) && state.configOptions.length > 0 && !hasThoughtLevelOption()) {
          appliedConfig.effortValue = '';
          state.effort = '';
        }
        return null;
      }
      const value = resolveAcpEffortValue(targetEffort, state.configOptions);
      if (!value) {
        appliedConfig.effortValue = '';
        if (Array.isArray(state.configOptions) && state.configOptions.length > 0 && !hasThoughtLevelOption()) {
          state.effort = '';
        }
        return null;
      }
      if (!onlyIfChanged || !sameSession || appliedConfig.effortValue !== value) {
        return { configId: 'thought_level', value, field: 'effortValue' };
      }
      state.effort = value;
      return null;
    }
    if (stepName === 'mode' && desired.mode) {
      const value = normalizeAcpMode(desired.mode);
      if (value && (!onlyIfChanged || !sameSession || appliedConfig.modeValue !== value)) {
        return { configId: 'mode', value, field: 'modeValue' };
      }
      return null;
    }
    return null;
  }

  async function applyAcpConfigOptions(ws, sessionId, desired, opts = {}) {
    if (!sessionId || !acpClient.getStatus().initialized) return;
    const onlyIfChanged = Boolean(opts.onlyIfChanged);
    const sameSession = appliedConfig.sessionId === sessionId;
    const stepOrder = ['model', 'thought_level', 'mode'];
    if (!desired.modelId && !desired.effort && !desired.mode) return;

    let attemptedReattach = false;
    appliedConfig.sessionId = sessionId;
    if (desired.modelId) {
      state.modelId = desired.modelId;
    }
    activeConfigBatch = {
      sessionId,
      modelId: desired.modelId || '',
      effort: desired.effort || '',
      mode: desired.mode || '',
    };
    try {
      for (let i = 0; i < stepOrder.length; i += 1) {
        const op = resolveConfigStep(stepOrder[i], desired, onlyIfChanged, sameSession);
        if (!op) continue;
        try {
          const res = await acpClient.sessionSetConfig({
            sessionId,
            configId: op.configId,
            value: op.value,
          });
          if (Array.isArray(res?.configOptions)) {
            state.configOptions = res.configOptions;
          }
          appliedConfig[op.field] = op.value;
          if (op.configId === 'model' && desired.modelId) {
            state.modelId = desired.modelId;
          } else if (op.configId === 'thought_level') {
            state.effort = op.value;
          } else if (op.configId === 'mode') {
            state.mode = op.value;
          }
        } catch (err) {
          if (isSessionNotFoundError(err) || isAcpExitedError(err)) {
            if (!attemptedReattach) {
              attemptedReattach = true;
              const attached = await ensureSessionAttachedSilently(sessionId);
              if (attached) {
                i -= 1;
                continue;
              }
            }
            if (desired.modelId) pendingConfig.modelId = desired.modelId;
            if (desired.effort) pendingConfig.effort = desired.effort;
            if (desired.mode) pendingConfig.mode = desired.mode;
            return;
          }
          if (err instanceof AcpRpcError && (err.code === -32601 || err.code === -32602)) {
            if (ws) {
              sendWsError(
                ws,
                'config_warning',
                `ACP rejected ${op.configId}="${op.value}": ${err.message}`,
                true,
              );
            }
            continue;
          }
          throw err;
        }
      }
    } finally {
      activeConfigBatch = null;
    }
  }

  function onAcpEvent(evt) {
    const evtSessionId = (typeof evt?.sessionId === 'string' && evt.sessionId) ? evt.sessionId : state.sessionId;
    const evtMessageId = (evtSessionId && sessionMessageIds.get(evtSessionId)) || state.currentMessageId;
    const normalized = normalizeEventForWs(evt, {
      sessionId: evtSessionId,
      messageId: evtMessageId,
    });

    if (
      evtSessionId &&
      suppressedReplaySessions.has(evtSessionId) &&
      (normalized.type === 'user.delta' ||
        normalized.type === 'text.delta' ||
        normalized.type === 'thought.delta' ||
        normalized.type === 'tool.call' ||
        normalized.type === 'tool.result' ||
        normalized.type === 'turn.done' ||
        normalized.type === 'config.updated' ||
        normalized.type === 'mode.updated')
    ) {
      return;
    }

    if (normalized.type === 'commands.updated') {
      state.commands = normalized.commands;
    } else if (normalized.type === 'session.info' && normalized.sessionId) {
      const effectiveTitle = sessionMeta.renamed[normalized.sessionId] || normalized.title;
      if (effectiveTitle) {
        normalized.title = effectiveTitle;
        state.sessions = state.sessions.map((s) =>
          s && s.sessionId === normalized.sessionId
            ? {
                ...s,
                title: effectiveTitle,
                ...(normalized.updatedAt ? { updatedAt: normalized.updatedAt } : {}),
              }
            : s,
        );
      }
    } else if (normalized.type === 'config.updated') {
      if (Array.isArray(normalized.configOptions) && normalized.configOptions.length > 0) {
        state.configOptions = normalized.configOptions;
      }
      if (
        activeConfigBatch &&
        (!evtSessionId || activeConfigBatch.sessionId === evtSessionId)
      ) {
        return;
      }
      const orchTarget = /orchestrator/i.test(state.modelId)
        ? resolveOrchestratorAcpTarget(state.modelId, state.orchestrator, state.configOptions, state.models)
        : null;
      const incomingModelValue = normalized.modelId
        ? resolveAcpModelValue(normalized.modelId, state.configOptions)
        : '';
      const matchesRoutedOrch =
        Boolean(orchTarget?.routedFromOrchestrator) &&
        Boolean(incomingModelValue) &&
        incomingModelValue === orchTarget.modelValue;

      if (normalized.modelId && !matchesRoutedOrch) {
        state.modelId = normalized.modelId;
      } else if (matchesRoutedOrch) {
        normalized.modelId = state.modelId;
        if (Array.isArray(normalized.configOptions)) {
          normalized.configOptions = normalized.configOptions.map((opt) =>
            opt && (opt.id === 'model' || opt.category === 'model')
              ? { ...opt, currentValue: state.modelId }
              : opt,
          );
        }
      }
      if (normalized.effort) {
        state.effort = normalized.effort;
      } else if (matchesRoutedOrch && orchTarget?.effortValue) {
        state.effort = orchTarget.effortValue;
      }
      if (normalized.mode) state.mode = normalized.mode;
      if (!normalized.sessionId || normalized.sessionId === state.sessionId) {
        if (normalized.modelId) {
          appliedConfig.modelValue = incomingModelValue;
        }
        if (normalized.effort) {
          appliedConfig.effortValue = resolveAcpEffortValue(normalized.effort, state.configOptions);
        }
        if (normalized.mode) {
          appliedConfig.modeValue = normalizeAcpMode(normalized.mode);
        }
      }
    } else if (normalized.type === 'mode.updated') {
      if (normalized.mode) {
        state.mode = normalized.mode;
        if (!normalized.sessionId || normalized.sessionId === state.sessionId) {
          appliedConfig.modeValue = normalized.mode;
        }
      }
    }

    broadcast(normalized);
  }

  function onAcpExit(info = {}) {
    resetAppliedConfig();
    if (!info.sleeping && !isStopped()) {
      if (state.modelId) pendingConfig.modelId = state.modelId;
      if (state.effort) pendingConfig.effort = state.effort;
      if (state.mode) pendingConfig.mode = state.mode;
    }
  }

  return {
    resetAppliedConfig,
    persistSessionMeta,
    applySessionMetaToList,
    ensureSessionInState,
    refreshSessionsFromAcp,
    captureSessionResultState,
    syncAppliedConfigFromResult,
    isSessionNotFoundError,
    ensureSessionAttachedSilently,
    applyAcpConfigOptions,
    onAcpEvent,
    onAcpExit,
  };
}
