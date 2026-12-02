import fs from 'node:fs';
import path from 'node:path';

import { AcpRpcError, isAcpExitedError } from './acp-client.mjs';
import {
  escapePbtxtString,
  isPathInsideDir,
  writeOrchestratorSettings,
} from './bridge-store.mjs';
import {
  derivePromptTitle,
  normalizeAcpMode,
  normalizePromptBlocks,
  resolveOrchestratorAcpTarget,
} from './event-normalizer.mjs';

const SAFE_SESSION_ID_REGEX = /^[A-Za-z0-9._-]{3,80}$/;
const SAFE_FS_UUID_REGEX = /^[0-9a-fA-F-]{8,64}$/;

function formatAcpCrashErrorMessage(err) {
  const base = String(err?.message ?? 'ACP child process exited').trim();
  if (/terminated \(auth_changed\)/i.test(base)) {
    return 'Session credentials refreshed — runtime restarted cleanly; please retry your request.';
  }
  if (/signal=SIGKILL/i.test(base)) {
    return `${base} — system memory manager killed the runtime; session re-attached, please retry or narrow heavy commands.`;
  }
  return `${base} — runtime exited unexpectedly; session re-attached cleanly.`;
}

export function createWsCommandHandler({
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
  setLastLocalTurnAt,
  getBackgroundEnteredAt,
  setBackgroundEnteredAt,
  getPendingAuthReset,
  setPendingAuthReset,
  flushPendingAuthResetIfIdle,
}) {
  let messageSeq = 1;
  const inFlightSessionAttach = new Map();
  let configCommandQueue = Promise.resolve();

  function enqueueConfigCommand(fn) {
    const next = configCommandQueue.then(fn, fn);
    configCommandQueue = next.catch(() => {});
    return next;
  }

  async function callSessionNewWithRetry(targetCwd) {
    try {
      return await acpClient.sessionNew({ cwd: targetCwd });
    } catch (err) {
      if (!isAcpExitedError(err)) throw err;
      await acpClient.ensureStarted();
      return acpClient.sessionNew({ cwd: targetCwd });
    }
  }

  function needsOrchestratorConfigSync(sessionId, orchTarget, forceCheck = false) {
    if (!orchTarget) return false;
    if (forceCheck) return true;
    if (appliedConfig.sessionId !== sessionId) return true;
    if (appliedConfig.modelValue !== orchTarget.modelValue) return true;
    if (orchTarget.effortValue && appliedConfig.effortValue !== orchTarget.effortValue) return true;
    return false;
  }

  return async function handleWsMessage(ws, rawText) {
    let msg;
    try {
      msg = JSON.parse(rawText);
    } catch {
      sendWsError(ws, 'invalid_json', 'Malformed JSON WebSocket command', true);
      return;
    }

    if (!msg || typeof msg !== 'object' || typeof msg.type !== 'string') {
      sendWsError(ws, 'invalid_command', 'WebSocket command requires a string "type" field', true);
      return;
    }

    try {
      switch (msg.type) {
        case 'session.list': {
          const sessions = await refreshSessionsFromAcp({ cwd: msg.cwd ? String(msg.cwd) : '' });
          state.authenticated = true;
          externalSync.refreshSummariesSignature();
          ws.sendJson({ type: 'session.list', sessions });
          break;
        }

        case 'session.new': {
          const targetCwd = msg.cwd || state.cwd;
          const res = await callSessionNewWithRetry(targetCwd);
          state.sessionId = res?.sessionId ?? null;
          state.cwd = targetCwd;
          captureSessionResultState(res);
          syncAppliedConfigFromResult(state.sessionId, res);

          const requestedModelId = msg.modelId ? String(msg.modelId) : pendingConfig.modelId;
          const requestedEffort = msg.effort ? String(msg.effort).toLowerCase() : pendingConfig.effort;
          const requestedMode = msg.mode ? normalizeAcpMode(msg.mode) : pendingConfig.mode;

          if (requestedModelId) state.modelId = requestedModelId;
          if (requestedEffort) state.effort = requestedEffort;
          if (requestedMode) state.mode = requestedMode;

          if (state.sessionId && (requestedModelId || requestedEffort || requestedMode)) {
            await applyAcpConfigOptions(
              ws,
              state.sessionId,
              {
                ...(requestedModelId ? { modelId: requestedModelId } : {}),
                ...(requestedEffort ? { effort: requestedEffort } : {}),
                ...(requestedMode ? { mode: requestedMode } : {}),
              },
              { onlyIfChanged: true },
            );
            pendingConfig.modelId = '';
            pendingConfig.effort = '';
            pendingConfig.mode = '';
          }

          state.authenticated = true;
          ensureSessionInState(state.sessionId, { cwd: targetCwd, title: 'New Chat' });
          externalSync.seedTranscriptCursor(state.sessionId);
          externalSync.refreshSummariesSignature();
          externalSync.setLastSwarmSig('');
          broadcast(buildStateSync());
          break;
        }

        case 'session.load':
        case 'session.resume': {
          const requestedId = String(msg.sessionId ?? '').trim();
          if (!requestedId) {
            sendWsError(ws, 'missing_session_id', `${msg.type} requires sessionId`, true);
            return;
          }
          if (!SAFE_SESSION_ID_REGEX.test(requestedId)) {
            sendWsError(ws, 'invalid_session_id', `Invalid sessionId for ${msg.type}`, true);
            return;
          }
          const targetCwd = msg.cwd || state.cwd;
          if (activeTurns.has(requestedId)) {
            state.sessionId = requestedId;
            state.cwd = targetCwd;
            state.authenticated = true;
            broadcast(buildStateSync());
            break;
          }
          if (inFlightSessionAttach.has(requestedId)) {
            try {
              await inFlightSessionAttach.get(requestedId);
              if (state.sessionId === requestedId) {
                broadcast(buildStateSync());
                break;
              }
            } catch {
            }
          }
          state.currentMessageId = '';
          const attachPromise = (async () => {
            let res;
            try {
              res = msg.type === 'session.resume'
                ? await acpClient.sessionResume({ sessionId: requestedId, cwd: targetCwd })
                : await acpClient.sessionLoad({ sessionId: requestedId, cwd: targetCwd });
            } catch (loadErr) {
              if (!isAcpExitedError(loadErr)) throw loadErr;
              await acpClient.ensureStarted();
              res = msg.type === 'session.resume'
                ? await acpClient.sessionResume({ sessionId: requestedId, cwd: targetCwd })
                : await acpClient.sessionLoad({ sessionId: requestedId, cwd: targetCwd });
            }
            return res;
          })();
          inFlightSessionAttach.set(requestedId, attachPromise);
          let res;
          try {
            res = await attachPromise;
          } finally {
            if (inFlightSessionAttach.get(requestedId) === attachPromise) {
              inFlightSessionAttach.delete(requestedId);
            }
          }

          const requestedModelId = msg.modelId ? String(msg.modelId) : pendingConfig.modelId;
          const requestedEffort = msg.effort ? String(msg.effort).toLowerCase() : pendingConfig.effort;
          const requestedMode = msg.mode ? normalizeAcpMode(msg.mode) : pendingConfig.mode;
          const preLoadOrchId =
            !requestedModelId && msg.type === 'session.resume' && /orchestrator/i.test(state.modelId)
              ? state.modelId
              : '';

          state.sessionId = String(res?.sessionId ?? requestedId);
          state.cwd = targetCwd;
          state.authenticated = true;
          captureSessionResultState(res);
          if (preLoadOrchId && !/orchestrator/i.test(state.modelId)) {
            state.modelId = preLoadOrchId;
          }
          syncAppliedConfigFromResult(state.sessionId, res);

          const effectiveModelId = requestedModelId || (/orchestrator/i.test(state.modelId) ? state.modelId : '');
          const orchTarget = effectiveModelId
            ? resolveOrchestratorAcpTarget(effectiveModelId, state.orchestrator, state.configOptions, state.models)
            : null;
          const needsOrchSync = needsOrchestratorConfigSync(state.sessionId, orchTarget);

          if (requestedModelId) state.modelId = requestedModelId;
          if (requestedEffort) {
            state.effort = requestedEffort;
          } else if (orchTarget?.routedFromOrchestrator && orchTarget.effortValue) {
            state.effort = orchTarget.effortValue;
          }
          if (requestedMode) state.mode = requestedMode;
          if (state.sessionId && (requestedModelId || requestedEffort || requestedMode || needsOrchSync)) {
            await applyAcpConfigOptions(
              ws,
              state.sessionId,
              {
                ...(effectiveModelId ? { modelId: effectiveModelId } : {}),
                ...(requestedEffort ? { effort: requestedEffort } : {}),
                ...(requestedMode ? { mode: requestedMode } : {}),
              },
              { onlyIfChanged: true },
            );
            if (requestedModelId) pendingConfig.modelId = '';
            if (requestedEffort) pendingConfig.effort = '';
            if (requestedMode) pendingConfig.mode = '';
          }

          externalSync.seedTranscriptCursor(state.sessionId);
          externalSync.refreshSignaturesForSession(state.sessionId);

          broadcast({
            type: 'turn.done',
            sessionId: state.sessionId,
            stopReason: 'session_loaded',
          });
          broadcast(buildStateSync());
          externalSync.broadcastSwarmIfPresent(state.sessionId);
          break;
        }

        case 'session.rename': {
          const targetId = String(msg.sessionId ?? '').trim();
          const newTitle = String(msg.title ?? '').trim().slice(0, 200);
          if (!targetId || !SAFE_SESSION_ID_REGEX.test(targetId)) {
            sendWsError(ws, 'invalid_session_id', 'session.rename requires a valid sessionId', true);
            return;
          }
          if (!newTitle) {
            sendWsError(ws, 'invalid_title', 'session.rename requires a non-empty title', true);
            return;
          }

          sessionMeta.renamed[targetId] = newTitle;
          persistSessionMeta();

          if (agyHomeDir && SAFE_FS_UUID_REGEX.test(targetId) && fs.existsSync(agyHomeDir)) {
            try {
              const annotationsDir = path.join(agyHomeDir, 'annotations');
              fs.mkdirSync(annotationsDir, { recursive: true, mode: 0o700 });
              const pbtxtPath = path.join(annotationsDir, `${targetId}.pbtxt`);
              if (isPathInsideDir(annotationsDir, pbtxtPath)) {
                const titleLine = `title:"${escapePbtxtString(newTitle)}"`;
                let content = `${titleLine}\n`;
                if (fs.existsSync(pbtxtPath)) {
                  const existing = fs.readFileSync(pbtxtPath, 'utf8');
                  if (/^title\s*:/m.test(existing)) {
                    content = existing.replace(/^title\s*:.*$/m, titleLine);
                    if (!content.endsWith('\n')) content += '\n';
                  } else {
                    content = existing ? `${titleLine}\n${existing}` : `${titleLine}\n`;
                  }
                }
                fs.writeFileSync(pbtxtPath, content, { encoding: 'utf8', mode: 0o600 });
              }
            } catch {
            }
          }

          const updatedAt = new Date().toISOString();
          state.sessions = state.sessions.map((s) =>
            s && s.sessionId === targetId ? { ...s, title: newTitle, updatedAt } : s,
          );

          broadcast({
            type: 'session.info',
            sessionId: targetId,
            title: newTitle,
            updatedAt,
          });
          broadcast({
            type: 'session.list',
            sessions: state.sessions,
          });
          break;
        }

        case 'session.delete': {
          const targetId = String(msg.sessionId ?? '').trim();
          if (!targetId || !SAFE_SESSION_ID_REGEX.test(targetId)) {
            sendWsError(ws, 'invalid_session_id', 'session.delete requires a valid sessionId', true);
            return;
          }

          deletedSet.add(targetId);
          delete sessionMeta.renamed[targetId];
          persistSessionMeta();

          if (agyHomeDir && SAFE_FS_UUID_REGEX.test(targetId)) {
            const cleanupTargets = [
              {
                base: path.join(agyHomeDir, 'conversations'),
                target: path.join(agyHomeDir, 'conversations', `${targetId}.db`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'conversations'),
                target: path.join(agyHomeDir, 'conversations', `${targetId}.db-wal`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'conversations'),
                target: path.join(agyHomeDir, 'conversations', `${targetId}.db-shm`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'annotations'),
                target: path.join(agyHomeDir, 'annotations', `${targetId}.pbtxt`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'brain'),
                target: path.join(agyHomeDir, 'brain', targetId),
                recursive: true,
              },
            ];
            for (const { base, target, recursive } of cleanupTargets) {
              if (!isPathInsideDir(base, target)) continue;
              try {
                fs.rmSync(target, { recursive, force: true });
              } catch {
              }
            }
          }

          state.sessions = state.sessions.filter((s) => s && s.sessionId !== targetId);
          if (state.sessionId === targetId) {
            state.sessionId = null;
            state.currentMessageId = '';
            externalSync.setLastSwarmSig('');
            appliedConfig.sessionId = null;
          }

          broadcast({
            type: 'session.list',
            sessions: state.sessions,
          });
          broadcast(buildStateSync());
          break;
        }

        case 'session.prompt': {
          const normalizedPrompt = normalizePromptBlocks(msg.prompt);
          if (!normalizedPrompt.ok) {
            sendWsError(ws, 'invalid_prompt', normalizedPrompt.error, true);
            return;
          }

          await configCommandQueue;

          let sessionId = msg.sessionId || state.sessionId;
          if (sessionId && inFlightSessionAttach.has(sessionId)) {
            try {
              await inFlightSessionAttach.get(sessionId);
            } catch {
            }
          }
          const desiredModelId = msg.modelId ? String(msg.modelId) : pendingConfig.modelId;
          const desiredEffort = msg.effort ? String(msg.effort).toLowerCase() : pendingConfig.effort;
          const desiredMode = msg.mode ? normalizeAcpMode(msg.mode) : pendingConfig.mode;
          const stickyOrchModelId = !desiredModelId && /orchestrator/i.test(state.modelId) ? state.modelId : '';
          const effectiveModelId = desiredModelId || stickyOrchModelId;

          const createdFreshSession = !sessionId;
          if (!sessionId) {
            const created = await callSessionNewWithRetry(state.cwd);
            sessionId = created?.sessionId ?? null;
            state.sessionId = sessionId;
            captureSessionResultState(created);
            syncAppliedConfigFromResult(sessionId, created);
            if (effectiveModelId) state.modelId = effectiveModelId;
            if (desiredEffort) state.effort = desiredEffort;
            if (desiredMode) state.mode = desiredMode;
          }
          if (!sessionId) {
            sendWsError(ws, 'no_session', 'Unable to establish active session for prompt', true);
            return;
          }

          ensureSessionInState(sessionId, {
            cwd: state.cwd,
            title: derivePromptTitle(normalizedPrompt.blocks),
          });

          if (effectiveModelId) state.modelId = effectiveModelId;
          if (desiredEffort) state.effort = desiredEffort;
          if (desiredMode) state.mode = desiredMode;

          const orchTarget = effectiveModelId
            ? resolveOrchestratorAcpTarget(effectiveModelId, state.orchestrator, state.configOptions, state.models)
            : null;
          if (orchTarget && !desiredEffort) {
            state.effort = orchTarget.routedFromOrchestrator ? orchTarget.effortValue : '';
          }

          if (createdFreshSession) {
            externalSync.seedTranscriptCursor(sessionId);
            externalSync.setLastSwarmSig('');
            broadcast(buildStateSync());
          }

          const needsOrchSync = needsOrchestratorConfigSync(sessionId, orchTarget);

          if (desiredModelId || desiredEffort || desiredMode || needsOrchSync) {
            await acpClient.ensureStarted();
            await applyAcpConfigOptions(
              ws,
              sessionId,
              {
                ...(effectiveModelId ? { modelId: effectiveModelId } : {}),
                ...(desiredEffort ? { effort: desiredEffort } : {}),
                ...(desiredMode ? { mode: desiredMode } : {}),
              },
              { onlyIfChanged: true },
            );
            pendingConfig.modelId = '';
            pendingConfig.effort = '';
            pendingConfig.mode = '';
          }

          const nextMsgId = `msg-${Date.now()}-${messageSeq++}`;
          state.currentMessageId = nextMsgId;
          sessionMessageIds.set(sessionId, nextMsgId);
          activeTurns.add(sessionId);
          setLastLocalTurnAt(Date.now());

          void (async () => {
            let turnHasProgress = false;
            const onPromptProgress = (evt) => {
              if (!evt || typeof evt.type !== 'string') return;
              if (evt.sessionId && evt.sessionId !== sessionId) return;
              if (
                evt.type === 'thought.delta' ||
                evt.type === 'text.delta' ||
                evt.type === 'tool.call' ||
                evt.type === 'tool.result' ||
                evt.type === 'permission.request'
              ) {
                turnHasProgress = true;
              }
            };
            acpClient.on('event', onPromptProgress);
            const reapplyConfig = async () => {
              const retryModelId = desiredModelId || (/orchestrator/i.test(state.modelId) ? state.modelId : '');
              if (!retryModelId && !desiredEffort && !desiredMode) return;
              await applyAcpConfigOptions(
                ws,
                sessionId,
                {
                  ...(retryModelId ? { modelId: retryModelId } : {}),
                  ...(desiredEffort ? { effort: desiredEffort } : {}),
                  ...(desiredMode ? { mode: desiredMode } : {}),
                },
                { onlyIfChanged: true },
              );
            };
            try {
              await acpClient.sessionPrompt({
                sessionId,
                prompt: normalizedPrompt.blocks,
              });
            } catch (err) {
              const canRetryQuietly = isSessionNotFoundError(err) || (isAcpExitedError(err) && !turnHasProgress);
              if (canRetryQuietly) {
                const attached = await ensureSessionAttachedSilently(sessionId);
                if (attached) {
                  await reapplyConfig();
                  await acpClient.sessionPrompt({
                    sessionId,
                    prompt: normalizedPrompt.blocks,
                  });
                  return;
                }
              }
              if (isAcpExitedError(err)) {
                void ensureSessionAttachedSilently(sessionId).catch(() => {});
                throw new Error(formatAcpCrashErrorMessage(err));
              }
              throw err;
            } finally {
              acpClient.off('event', onPromptProgress);
            }
          })()
            .catch((err) => {
              const code = err instanceof AcpRpcError && err.isAuthRequired ? 'auth_required' : 'prompt_error';
              if (code === 'auth_required') {
                state.authenticated = false;
              }
              sendWsError(ws, code, err?.message ?? 'Prompt execution failed', true);
            })
            .finally(async () => {
              activeTurns.delete(sessionId);
              sessionMessageIds.delete(sessionId);
              setLastLocalTurnAt(Date.now());
              if (state.sessionId === sessionId) {
                externalSync.seedTranscriptCursor(sessionId);
                externalSync.setLastSwarmSig(externalSync.readSwarmSignature(sessionId));
                externalSync.broadcastSwarmIfPresent(sessionId);
              }
              externalSync.refreshSummariesSignature();
              if (typeof flushPendingAuthResetIfIdle === 'function') {
                try {
                  await flushPendingAuthResetIfIdle();
                } catch {
                }
              } else if (getPendingAuthReset() && activeTurns.size === 0) {
                const acpStatus = acpClient.getStatus();
                if (
                  (acpStatus.pendingRequestCount ?? 0) === 0 &&
                  (acpStatus.pendingPermissionCount ?? 0) === 0
                ) {
                  setPendingAuthReset(false);
                  if (acpStatus.running) {
                    try {
                      await acpClient.sleep('auth_changed');
                    } catch {
                    }
                  }
                }
              }
            });
          break;
        }

        case 'session.cancel': {
          const targetSessionId = msg.sessionId || state.sessionId;
          if (!targetSessionId) {
            sendWsError(ws, 'no_session', 'No active session to cancel', true);
            return;
          }
          await acpClient.sessionCancel({ sessionId: targetSessionId });
          break;
        }

        case 'permission.respond': {
          if (!msg.requestId) {
            sendWsError(ws, 'missing_request_id', 'permission.respond requires requestId', true);
            return;
          }
          acpClient.respondPermission(msg.requestId, {
            decision: msg.decision,
            optionId: msg.optionId,
          });
          break;
        }

        case 'orchestrator.config':
        case 'session.config': {
          await enqueueConfigCommand(async () => {
            const nextModelId = msg.modelId ? String(msg.modelId) : '';
            const nextEffort = msg.effort ? String(msg.effort).toLowerCase() : '';
            const nextMode = msg.mode ? normalizeAcpMode(msg.mode) : '';

            let orchestratorChanged = false;
            if (msg.orchestrator && typeof msg.orchestrator === 'object') {
              const planner = typeof msg.orchestrator.planner === 'string' ? msg.orchestrator.planner.trim() : '';
              const executor = typeof msg.orchestrator.executor === 'string' ? msg.orchestrator.executor.trim() : '';
              if (planner || executor) {
                const prevOrch = state.orchestrator || { planner: '', executor: '' };
                state.orchestrator = writeOrchestratorSettings(agyHomeDir, { planner, executor });
                orchestratorChanged =
                  state.orchestrator.planner !== prevOrch.planner ||
                  state.orchestrator.executor !== prevOrch.executor;
                broadcast({
                  type: 'config.updated',
                  sessionId: state.sessionId || '',
                  orchestrator: state.orchestrator,
                });
              }
            }

            let effectiveModelId = nextModelId || (/orchestrator/i.test(state.modelId) ? state.modelId : '');
            const orchTarget = effectiveModelId
              ? resolveOrchestratorAcpTarget(effectiveModelId, state.orchestrator, state.configOptions, state.models)
              : null;

            if (nextModelId) {
              state.modelId = nextModelId;
            } else if (
              orchTarget &&
              !orchTarget.routedFromOrchestrator &&
              orchTarget.modelValue &&
              /orchestrator/i.test(orchTarget.modelValue)
            ) {
              effectiveModelId = orchTarget.modelValue;
              state.modelId = orchTarget.modelValue;
            }

            if (nextEffort) {
              state.effort = nextEffort;
            } else if (orchTarget?.routedFromOrchestrator && orchTarget.effortValue) {
              state.effort = orchTarget.effortValue;
            } else if ((nextModelId || effectiveModelId) && orchTarget && !orchTarget.routedFromOrchestrator) {
              state.effort = '';
            }
            if (nextMode) state.mode = nextMode;

            const targetSessionId = msg.sessionId || state.sessionId;
            const hasExplicitStep = Boolean(nextModelId || nextEffort || nextMode);
            const needsOrchSync = needsOrchestratorConfigSync(targetSessionId, orchTarget, orchestratorChanged);

            if (targetSessionId && acpClient.getStatus().initialized) {
              if (hasExplicitStep || needsOrchSync) {
                await applyAcpConfigOptions(
                  ws,
                  targetSessionId,
                  {
                    ...(effectiveModelId ? { modelId: effectiveModelId } : {}),
                    ...(nextEffort ? { effort: nextEffort } : {}),
                    ...(nextMode ? { mode: nextMode } : {}),
                  },
                  { onlyIfChanged: !hasExplicitStep },
                );
              }
              if (nextModelId) pendingConfig.modelId = '';
              if (nextEffort) pendingConfig.effort = '';
              else if (orchTarget && !orchTarget.routedFromOrchestrator) pendingConfig.effort = '';
              if (nextMode) pendingConfig.mode = '';
            } else {
              if (effectiveModelId) pendingConfig.modelId = effectiveModelId;
              if (nextEffort) {
                pendingConfig.effort = nextEffort;
              } else if (orchTarget?.routedFromOrchestrator && orchTarget.effortValue) {
                pendingConfig.effort = orchTarget.effortValue;
              } else if (orchTarget && !orchTarget.routedFromOrchestrator) {
                pendingConfig.effort = '';
              }
              if (nextMode) pendingConfig.mode = nextMode;
            }
            broadcast(buildStateSync());
          });
          break;
        }

        case 'client.lifecycle': {
          const nextBackground = Boolean(msg.background);
          const wasBackground = Boolean(ws.isBackground);
          ws.isBackground = nextBackground;
          if (nextBackground) {
            if (!getBackgroundEnteredAt() && externalSync.areAllClientsBackground()) {
              setBackgroundEnteredAt(Date.now());
            }
          } else {
            setBackgroundEnteredAt(0);
            if (wasBackground) {
              if (warmOnStart && state.authenticated && !acpClient.getStatus().running) {
                void acpClient.ensureStarted().catch(() => {});
              }
              if (watchExternal) {
                void externalSync.pollExternalUpdates({ force: true });
                externalSync.reschedulePollTimer();
              }
            }
          }
          break;
        }

        default:
          sendWsError(ws, 'unknown_command', `Unsupported command type: ${msg.type}`, true);
      }
    } catch (err) {
      const code = err instanceof AcpRpcError && err.isAuthRequired ? 'auth_required' : 'bridge_error';
      if (code === 'auth_required') {
        state.authenticated = false;
      }
      sendWsError(ws, code, err?.message ?? 'Bridge command failed', true);
    }
  };
}
