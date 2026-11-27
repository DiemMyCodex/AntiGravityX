import { execFile } from 'node:child_process';
import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';

import { AcpClient, AcpRpcError, redactSecrets } from './acp-client.mjs';
import { AuthManager } from './auth.mjs';
import {
  QUOTA_CACHE_TTL_MS,
  loadSessionMeta,
  parseUsageOutput,
  readOrchestratorSettings,
  readSwarmSnapshot,
  redactLargeBase64,
  saveSessionMeta,
  writeOrchestratorSettings,
} from './bridge-store.mjs';
import {
  MAX_IMAGE_DATA_CHARS,
  MAX_PROMPT_BLOCKS,
  MAX_PROMPT_IMAGES,
  derivePromptTitle,
  extractConfigFromOptions,
  formatToolOutput,
  formatUnifiedDiff,
  normalizeAcpMode,
  normalizeEventForWs,
  normalizePromptBlocks,
  resolveAcpEffortValue,
  resolveAcpModelValue,
  stripTranscriptUserWrapper,
} from './event-normalizer.mjs';
import { createExternalSyncController } from './external-sync.mjs';
import { createHttpRequestHandler } from './http-routes.mjs';
import { fetchLiveModels } from './models.mjs';
import { aggregateStats } from './stats.mjs';
import { createWsCommandHandler } from './ws-commands.mjs';
import {
  MAX_WS_PAYLOAD_BYTES,
  TOKEN_HEADER,
  TOKEN_QUERY_PARAM,
  WS_GUID,
  WsConnection,
  assertLoopbackHost,
  extractRequestToken,
  generateSessionToken,
  resolveOrGenerateToken,
  verifyToken,
  writeTokenFile,
} from './ws-transport.mjs';

export const DEFAULT_HOST = '127.0.0.1';
export const DEFAULT_PORT = 47291;
export const DEFAULT_TOKEN_DIR = path.join(os.homedir(), '.gemini', 'antigravityx');
export const DEFAULT_TOKEN_PATH = path.join(DEFAULT_TOKEN_DIR, 'bridge.token');
export const DEFAULT_PID_PATH = path.join(DEFAULT_TOKEN_DIR, 'bridge.pid');
export const DEFAULT_META_PATH = path.join(DEFAULT_TOKEN_DIR, 'session-meta.json');
export const DEFAULT_AGY_HOME_DIR = path.join(os.homedir(), '.gemini', 'antigravity-cli');

export {
  MAX_IMAGE_DATA_CHARS,
  MAX_PROMPT_BLOCKS,
  MAX_PROMPT_IMAGES,
  MAX_WS_PAYLOAD_BYTES,
  QUOTA_CACHE_TTL_MS,
  TOKEN_HEADER,
  TOKEN_QUERY_PARAM,
  WsConnection,
  assertLoopbackHost,
  derivePromptTitle,
  extractConfigFromOptions,
  formatToolOutput,
  formatUnifiedDiff,
  generateSessionToken,
  normalizeAcpMode,
  normalizeEventForWs,
  normalizePromptBlocks,
  parseUsageOutput,
  readOrchestratorSettings,
  readSwarmSnapshot,
  redactLargeBase64,
  resolveAcpEffortValue,
  resolveAcpModelValue,
  resolveOrGenerateToken,
  stripTranscriptUserWrapper,
  verifyToken,
  writeOrchestratorSettings,
  writeTokenFile,
};

const SAFE_SESSION_ID_REGEX = /^[A-Za-z0-9._-]{3,80}$/;

export function createBridgeServer(options = {}) {
  const host = assertLoopbackHost(options.host ?? DEFAULT_HOST);
  const port = options.port ?? DEFAULT_PORT;
  const token = options.token ?? generateSessionToken();
  const tokenPath = options.tokenPath === undefined ? null : options.tokenPath;
  const metaPath = options.metaPath === undefined ? null : options.metaPath;
  const agyHomeDir = options.agyHomeDir === undefined ? DEFAULT_AGY_HOME_DIR : options.agyHomeDir;
  const cwd = options.cwd ?? process.cwd();
  const brainDir = options.brainDir;

  const ownsAcpClient = !options.acpClient;
  const ownsAuthManager = !options.authManager;
  const acpClient = options.acpClient ?? new AcpClient({ cwd });
  const authManager = options.authManager ?? new AuthManager({ cwd });
  const fetchModelsFn = options.fetchModelsFn ?? fetchLiveModels;
  const aggregateStatsFn = options.aggregateStatsFn ?? aggregateStats;
  const agyCommand = options.agyCommand ?? acpClient?.command ?? process.env.AGY_BIN ?? 'agy';
  const fetchQuotaFn = options.fetchQuotaFn ?? null;
  const watchExternal = Boolean(options.watchExternal);
  const warmOnStart = Boolean(options.warmOnStart);
  const externalWatchIntervalMs = Math.max(100, Number(options.externalWatchIntervalMs ?? 2000));
  const backgroundExternalWatchIntervalMs = Math.max(
    externalWatchIntervalMs,
    Number(options.backgroundExternalWatchIntervalMs ?? 30000),
  );
  const externalWatchCooldownMs = Math.max(0, Number(options.externalWatchCooldownMs ?? 2500));
  const backgroundAcpIdleSleepMs = Math.max(0, Number(options.backgroundAcpIdleSleepMs ?? 0));

  const MODELS_CACHE_TTL_MS = 5 * 60 * 1000;
  let modelsCache = null;
  let modelsCacheExpiresAt = 0;
  let modelsInFlight = null;
  let healthInFlight = null;
  let agyOneShotQueue = Promise.resolve();

  function runAgyCliSerialized(fn) {
    const next = agyOneShotQueue.then(() => fn(), () => fn());
    agyOneShotQueue = next.catch(() => {});
    return next;
  }

  let quotaCache = null;
  let quotaCacheExpiresAt = 0;
  let quotaEpoch = 0;
  let quotaInFlight = null;

  function runAgyUsageCli() {
    return runAgyCliSerialized(() => new Promise((resolve, reject) => {
      execFile(
        agyCommand,
        ['-p', '/usage'],
        {
          encoding: 'utf8',
          timeout: 15_000,
          maxBuffer: 1024 * 1024,
          env: process.env,
        },
        (err, stdout, stderr) => {
          if (err) {
            const detail = typeof stderr === 'string' && stderr.trim() ? `: ${stderr.trim().slice(0, 200)}` : '';
            reject(new Error(`Failed to fetch agy quota${detail}`));
            return;
          }
          resolve(parseUsageOutput(stdout || ''));
        },
      );
    }));
  }

  async function getQuotaSnapshot(forceRefresh = false) {
    if (forceRefresh) {
      await syncOAuthChangeIfNeeded();
    }
    if (!forceRefresh && quotaCache && Date.now() < quotaCacheExpiresAt) {
      return quotaCache;
    }
    if (quotaInFlight) {
      const existing = await quotaInFlight;
      if (!forceRefresh || existing._epoch === quotaEpoch) {
        const { _epoch, ...publicExisting } = existing;
        return publicExisting;
      }
    }

    const fetchEpoch = quotaEpoch;
    const currentFetch = (async () => {
      try {
        const rawOrParsed = fetchQuotaFn ? await fetchQuotaFn() : await runAgyUsageCli();
        const buckets = typeof rawOrParsed === 'string'
          ? parseUsageOutput(rawOrParsed)
          : Array.isArray(rawOrParsed)
            ? rawOrParsed
            : [];
        const snapshot = {
          ok: true,
          updatedAt: new Date().toISOString(),
          buckets,
        };
        if (fetchEpoch === quotaEpoch) {
          quotaCache = snapshot;
          quotaCacheExpiresAt = Date.now() + QUOTA_CACHE_TTL_MS;
        }
        return { ...snapshot, _epoch: fetchEpoch };
      } catch (err) {
        return {
          ok: false,
          error: redactLargeBase64(redactSecrets(err?.message ?? 'Failed to fetch agy quota')),
          buckets: [],
          _epoch: fetchEpoch,
        };
      } finally {
        if (quotaInFlight === currentFetch) {
          quotaInFlight = null;
        }
      }
    })();
    quotaInFlight = currentFetch;

    const result = await currentFetch;
    const { _epoch, ...publicResult } = result;
    return publicResult;
  }

  const clients = new Set();
  const sessionMeta = loadSessionMeta(metaPath);
  const deletedSet = new Set(sessionMeta.deleted);

  const state = {
    sessionId: null,
    cwd,
    modelId: '',
    effort: 'medium',
    mode: 'default',
    orchestrator: readOrchestratorSettings(agyHomeDir),
    authenticated: false,
    agyVersion: '',
    protocolVersion: 1,
    sessions: [],
    commands: [],
    configOptions: [],
    currentMessageId: '',
  };

  const appliedConfig = {
    sessionId: null,
    modelValue: '',
    effortValue: '',
    modeValue: '',
  };

  const pendingConfig = {
    modelId: '',
    effort: '',
    mode: '',
  };

  let activeConfigBatch = null;
  const activeTurns = new Set();
  const sessionMessageIds = new Map();
  const suppressedReplaySessions = new Set();
  let lastLocalTurnAt = 0;
  let backgroundEnteredAt = 0;
  let stopped = false;
  let lastOAuthSig = '';
  let pendingAuthReset = false;

  function readOAuthTokenSignature() {
    if (!agyHomeDir) return '';
    const tokenFilePath = path.join(agyHomeDir, 'antigravity-oauth-token');
    try {
      const st = fs.statSync(tokenFilePath);
      if (!st.isFile()) return 'missing';
      return `1:${st.mtimeMs}:${st.size}`;
    } catch {
      return 'missing';
    }
  }

  lastOAuthSig = readOAuthTokenSignature();

  function resetAppliedConfig() {
    appliedConfig.sessionId = null;
    appliedConfig.modelValue = '';
    appliedConfig.effortValue = '';
    appliedConfig.modeValue = '';
  }

  function invalidateQuotaCache() {
    quotaCache = null;
    quotaCacheExpiresAt = 0;
    quotaEpoch += 1;
  }

  function broadcast(payload) {
    const encoded = JSON.stringify(payload);
    for (const ws of clients) {
      ws.sendText(encoded);
    }
  }

  function sendWsError(ws, code, message, recoverable = true) {
    ws.sendJson({
      type: 'error',
      code,
      message: redactLargeBase64(redactSecrets(message)),
      recoverable,
    });
  }

  function buildStateSync() {
    const acpStatus = acpClient.getStatus();
    state.orchestrator = readOrchestratorSettings(agyHomeDir);
    return {
      type: 'state.sync',
      sessionId: state.sessionId,
      cwd: state.cwd,
      modelId: state.modelId,
      effort: state.effort,
      mode: state.mode,
      orchestrator: state.orchestrator,
      authenticated: state.authenticated,
      agyVersion: acpStatus.agentInfo?.version ?? state.agyVersion,
      sessions: state.sessions,
      commands: state.commands,
    };
  }

  function broadcastQuotaAndState(quota) {
    broadcast({
      type: 'quota.updated',
      ok: Boolean(quota?.ok),
      updatedAt: quota?.updatedAt ?? new Date().toISOString(),
      buckets: Array.isArray(quota?.buckets) ? quota.buckets : [],
    });
    broadcast(buildStateSync());
  }

  async function syncOAuthChangeIfNeeded() {
    const currentOAuthSig = readOAuthTokenSignature();
    if (!agyHomeDir || !currentOAuthSig || currentOAuthSig === lastOAuthSig) {
      return false;
    }
    lastOAuthSig = currentOAuthSig;
    invalidateQuotaCache();
    resetAppliedConfig();

    if (activeTurns.size === 0) {
      pendingAuthReset = false;
      if (acpClient.getStatus().running) {
        await acpClient.sleep('auth_changed');
      }
    } else {
      pendingAuthReset = true;
    }
    return true;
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

  async function refreshSessionsFromAcp({ cwd: filterCwd = '' } = {}) {
    try {
      const res = await acpClient.sessionList(filterCwd ? { cwd: filterCwd } : {});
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
    }
  }

  function captureSessionResultState(res) {
    if (!res || typeof res !== 'object') return;
    if (Array.isArray(res.configOptions)) {
      state.configOptions = res.configOptions;
      const extracted = extractConfigFromOptions(res.configOptions);
      if (extracted.modelId) state.modelId = extracted.modelId;
      if (extracted.effort) {
        state.effort = extracted.effort;
      } else if (res.configOptions.length > 0 && !res.configOptions.some((o) => o && (o.id === 'thought_level' || o.category === 'thought_level'))) {
        state.effort = '';
      }
      if (extracted.mode) state.mode = extracted.mode;
    }
    const currentModelId = res.models?.currentModelId ?? res.models?.current_model_id;
    if (typeof currentModelId === 'string' && currentModelId.trim()) {
      state.modelId = currentModelId.trim();
    }
    const currentModeId = res.modes?.currentModeId ?? res.modes?.current_mode_id;
    if (typeof currentModeId === 'string' && currentModeId.trim()) {
      state.mode = normalizeAcpMode(currentModeId);
    }
  }

  function syncAppliedConfigFromResult(sessionId, res) {
    const extracted = extractConfigFromOptions(res?.configOptions);
    const resModel = String(
      res?.models?.currentModelId ?? res?.models?.current_model_id ?? extracted.modelId ?? '',
    ).trim();
    const resEffort = String(extracted.effort ?? '').trim().toLowerCase();
    const resModeRaw = String(
      res?.modes?.currentModeId ?? res?.modes?.current_mode_id ?? extracted.mode ?? '',
    ).trim();

    appliedConfig.sessionId = sessionId;
    appliedConfig.modelValue = resModel ? resolveAcpModelValue(resModel, state.configOptions) : '';
    appliedConfig.effortValue = resEffort ? resolveAcpEffortValue(resEffort, state.configOptions) : '';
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
      const res = await acpClient.sessionResume({ sessionId, cwd: state.cwd });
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
    if (stepName === 'model' && desired.modelId) {
      const value = resolveAcpModelValue(desired.modelId, state.configOptions);
      if (value && (!onlyIfChanged || !sameSession || appliedConfig.modelValue !== value)) {
        return { configId: 'model', value, field: 'modelValue' };
      }
      return null;
    }
    if (stepName === 'thought_level') {
      if (!desired.effort) {
        if (Array.isArray(state.configOptions) && state.configOptions.length > 0 && !hasThoughtLevelOption()) {
          appliedConfig.effortValue = '';
          state.effort = '';
        }
        return null;
      }
      const value = resolveAcpEffortValue(desired.effort, state.configOptions);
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
          if (isSessionNotFoundError(err)) {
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

  async function getCachedModels() {
    if (Array.isArray(modelsCache) && modelsCache.length > 0 && Date.now() < modelsCacheExpiresAt) {
      return modelsCache;
    }
    if (modelsInFlight) {
      return modelsInFlight;
    }
    const currentFetch = runAgyCliSerialized(async () => {
      const rawModels = await fetchModelsFn();
      const mapped = (Array.isArray(rawModels) ? rawModels : []).map((m) => ({
        id: m.id,
        label: m.label,
        family: m.family ?? '',
        effort: m.effort ?? '',
        badge: m.badge ?? null,
      }));
      if (mapped.length > 0) {
        modelsCache = mapped;
        modelsCacheExpiresAt = Date.now() + MODELS_CACHE_TTL_MS;
      }
      return mapped;
    }).finally(() => {
      if (modelsInFlight === currentFetch) {
        modelsInFlight = null;
      }
    });
    modelsInFlight = currentFetch;
    return currentFetch;
  }

  async function probeHealth() {
    if (healthInFlight) {
      return healthInFlight;
    }
    const currentProbe = (async () => {
      await syncOAuthChangeIfNeeded();
      let ok = true;
      let agyVersion = state.agyVersion;
      let protocolVersion = state.protocolVersion;
      let authenticated = state.authenticated;

      try {
        const initRes = await acpClient.ensureStarted();
        agyVersion = initRes?.agentInfo?.version ?? acpClient.getStatus().agentInfo?.version ?? '';
        protocolVersion = Number(initRes?.protocolVersion ?? 1);
        state.agyVersion = agyVersion;
        state.protocolVersion = protocolVersion;

        try {
          const listRes = await acpClient.sessionList({});
          authenticated = true;
          if (Array.isArray(listRes?.sessions)) {
            state.sessions = applySessionMetaToList(listRes.sessions);
          }
        } catch (err) {
          if (err instanceof AcpRpcError && err.isAuthRequired) {
            authenticated = false;
          } else {
            authenticated = state.authenticated;
          }
        }
        state.authenticated = authenticated;
      } catch {
        ok = false;
      }

      return {
        ok,
        agyVersion,
        protocolVersion,
        authenticated,
      };
    })().finally(() => {
      if (healthInFlight === currentProbe) {
        healthInFlight = null;
      }
    });
    healthInFlight = currentProbe;
    return currentProbe;
  }

  const externalSync = createExternalSyncController({
    agyHomeDir,
    state,
    clients,
    activeTurns,
    acpClient,
    watchExternal,
    externalWatchIntervalMs,
    backgroundExternalWatchIntervalMs,
    externalWatchCooldownMs,
    backgroundAcpIdleSleepMs,
    broadcast,
    ensureSessionInState,
    refreshSessionsFromAcp,
    syncOAuthChangeIfNeeded,
    probeHealth,
    getQuotaSnapshot,
    broadcastQuotaAndState,
    getBackgroundEnteredAt: () => backgroundEnteredAt,
    getLastLocalTurnAt: () => lastLocalTurnAt,
    isStopped: () => stopped,
  });

  const onAcpEvent = (evt) => {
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
      if (normalized.modelId) state.modelId = normalized.modelId;
      if (normalized.effort) state.effort = normalized.effort;
      if (normalized.mode) state.mode = normalized.mode;
      if (!normalized.sessionId || normalized.sessionId === state.sessionId) {
        if (normalized.modelId) {
          appliedConfig.modelValue = resolveAcpModelValue(normalized.modelId, state.configOptions);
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
  };
  acpClient.on('event', onAcpEvent);

  const onAcpExit = (info = {}) => {
    resetAppliedConfig();
    if (!info.sleeping && !stopped) {
      if (state.modelId) pendingConfig.modelId = state.modelId;
      if (state.effort) pendingConfig.effort = state.effort;
      if (state.mode) pendingConfig.mode = state.mode;
    }
  };
  acpClient.on('exit', onAcpExit);

  let pendingAuthComplete = null;
  async function completeOAuthLogin() {
    if (pendingAuthComplete) return pendingAuthComplete;
    pendingAuthComplete = (async () => {
      state.authenticated = true;
      lastOAuthSig = readOAuthTokenSignature();
      pendingAuthReset = false;
      invalidateQuotaCache();
      resetAppliedConfig();
      if (acpClient.getStatus().running) {
        await acpClient.sleep('auth_changed');
      }
      const [health, quota] = await Promise.all([probeHealth(), getQuotaSnapshot(true)]);
      if (health?.authenticated) {
        state.authenticated = true;
      }
      broadcastQuotaAndState(quota);
      return { authenticated: state.authenticated, quota };
    })().finally(() => {
      pendingAuthComplete = null;
    });
    return pendingAuthComplete;
  }

  const onAuthComplete = (result) => {
    if (result?.ok) {
      state.authenticated = true;
      broadcast({ type: 'auth.completed', authenticated: true });
      broadcast(buildStateSync());
      void completeOAuthLogin();
    }
  };
  authManager.on('auth.complete', onAuthComplete);

  const handleWsMessage = createWsCommandHandler({
    agyHomeDir,
    acpClient,
    state,
    appliedConfig,
    pendingConfig,
    activeTurns,
    sessionMessageIds,
    deletedSet,
    sessionMeta,
    broadcast,
    buildStateSync,
    sendWsError,
    ensureSessionInState,
    refreshSessionsFromAcp,
    captureSessionResultState,
    syncAppliedConfigFromResult,
    applyAcpConfigOptions,
    ensureSessionAttachedSilently,
    isSessionNotFoundError,
    persistSessionMeta,
    externalSync,
    warmOnStart,
    watchExternal,
    setLastLocalTurnAt: (ts) => {
      lastLocalTurnAt = ts;
    },
    getBackgroundEnteredAt: () => backgroundEnteredAt,
    setBackgroundEnteredAt: (ts) => {
      backgroundEnteredAt = ts;
    },
    getPendingAuthReset: () => pendingAuthReset,
    setPendingAuthReset: (v) => {
      pendingAuthReset = v;
    },
  });

  const handleHttpRequest = createHttpRequestHandler({
    host,
    port,
    token,
    agyHomeDir,
    brainDir,
    authManager,
    acpClient,
    aggregateStatsFn,
    activeTurns,
    probeHealth,
    getCachedModels,
    getQuotaSnapshot,
    completeOAuthLogin,
    broadcastQuotaAndState,
    readOAuthTokenSignature,
    setLastOAuthSig: (sig) => {
      lastOAuthSig = sig;
    },
    resetAppliedConfig,
    invalidateQuotaCache,
    setPendingAuthReset: (v) => {
      pendingAuthReset = v;
    },
    state,
  });

  const server = http.createServer(handleHttpRequest);

  server.on('upgrade', (req, socket, head) => {
    const parsedUrl = new URL(req.url || '/', `http://${host}:${port}`);
    if (parsedUrl.pathname !== '/ws') {
      socket.write('HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    const candidateToken = extractRequestToken(req, parsedUrl);
    if (!verifyToken(token, candidateToken)) {
      socket.write('HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    const wsKey = req.headers['sec-websocket-key'];
    const upgradeHeader = String(req.headers.upgrade ?? '').toLowerCase();
    if (upgradeHeader !== 'websocket' || typeof wsKey !== 'string' || !wsKey) {
      socket.write('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    const acceptKey = crypto
      .createHash('sha1')
      .update(`${wsKey}${WS_GUID}`)
      .digest('base64');

    socket.write(
      [
        'HTTP/1.1 101 Switching Protocols',
        'Upgrade: websocket',
        'Connection: Upgrade',
        `Sec-WebSocket-Accept: ${acceptKey}`,
        '',
        '',
      ].join('\r\n'),
    );

    const ws = new WsConnection(socket, head);
    clients.add(ws);
    backgroundEnteredAt = 0;
    if (watchExternal) {
      externalSync.reschedulePollTimer();
    }

    ws.on('message', (text) => {
      void handleWsMessage(ws, text);
    });

    ws.on('close', () => {
      clients.delete(ws);
    });

    ws.on('error', () => {
      clients.delete(ws);
    });

    ws.sendJson(buildStateSync());
    for (const pending of acpClient.getPendingPermissions()) {
      ws.sendJson(
        normalizeEventForWs(
          { type: 'permission.request', ...pending },
          { sessionId: state.sessionId },
        ),
      );
    }
  });

  return {
    server,
    token,
    host,
    port,
    clients,
    broadcast,
    getBridgeState: () => ({ ...state }),

    async start() {
      stopped = false;
      if (tokenPath) {
        writeTokenFile(tokenPath, token);
      }
      externalSync.refreshSummariesSignature();
      if (watchExternal && !externalSync.hasPollTimer()) {
        externalSync.reschedulePollTimer();
      }
      await new Promise((resolve, reject) => {
        server.once('error', reject);
        server.listen(port, host, () => {
          server.off('error', reject);
          resolve();
        });
      });
      if (warmOnStart) {
        void probeHealth()
          .then(() => {
            if (clients.size > 0) {
              broadcast(buildStateSync());
            }
          })
          .catch(() => {})
          .finally(() => {
            if (!stopped) {
              void getCachedModels().catch(() => {});
            }
          });
      }
      return server.address();
    },

    address() {
      return server.address();
    },

    async stop() {
      stopped = true;
      externalSync.clearPollTimer();
      acpClient.off('event', onAcpEvent);
      acpClient.off('exit', onAcpExit);
      authManager.off('auth.complete', onAuthComplete);

      for (const ws of Array.from(clients)) {
        ws.close(1001, 'Bridge shutting down');
      }
      clients.clear();

      await new Promise((resolve) => {
        if (!server.listening) {
          resolve();
          return;
        }
        server.close(() => resolve());
      });

      if (ownsAcpClient) {
        await acpClient.close();
      }
      if (ownsAuthManager) {
        authManager.close();
      }
    },
  };
}
