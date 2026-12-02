import fs from 'node:fs';
import path from 'node:path';

import { isPathInsideDir, readSwarmSnapshot } from './bridge-store.mjs';
import { normalizeEventForWs, stripTranscriptUserWrapper } from './event-normalizer.mjs';

const SAFE_SESSION_ID_REGEX = /^[A-Za-z0-9._-]{3,80}$/;
const EMPTY_SWARM_SIG = '0:0|0:0|0:0|0:0';

export function createExternalSyncController({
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
  getBackgroundEnteredAt,
  getLastLocalTurnAt,
  isStopped,
}) {
  let lastExternalPollAt = 0;
  let isPollingExternal = false;
  let pollTimer = null;
  let lastSummariesSig = '';
  let lastSwarmSig = '';
  let pendingExternalCallIds = [];
  const syncedTranscript = {
    sessionId: null,
    offset: 0,
    partial: '',
    seenSteps: new Set(),
  };

  function resolveTranscriptPath(sessionId) {
    if (!agyHomeDir || !sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return null;
    const candidate = path.join(agyHomeDir, 'brain', sessionId, '.system_generated', 'logs', 'transcript.jsonl');
    return isPathInsideDir(path.join(agyHomeDir, 'brain'), candidate) ? candidate : null;
  }

  function readSwarmSignature(sessionId) {
    if (!agyHomeDir || !sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return '';
    const brainBase = path.join(agyHomeDir, 'brain');
    const swarmDir = path.join(brainBase, sessionId, '.system_generated', 'swarm');
    if (!isPathInsideDir(brainBase, swarmDir)) return '';
    const targets = ['swarm.json', 'members.json', 'plan.json', 'board.jsonl'].map((f) => path.join(swarmDir, f));
    const baseParts = targets.map((p) => {
      try {
        const st = fs.statSync(p);
        return `${Math.trunc(st.mtimeMs)}:${st.size}`;
      } catch {
        return '0:0';
      }
    });
    const sig = baseParts.join('|');
    if (sig === EMPTY_SWARM_SIG) return sig;

    const activityParts = [];
    try {
      const membersPath = targets[1];
      if (fs.existsSync(membersPath)) {
        const membersDoc = JSON.parse(fs.readFileSync(membersPath, 'utf8'));
        const rawMembers = membersDoc && typeof membersDoc.members === 'object' && membersDoc.members
          ? membersDoc.members
          : {};
        for (const [name, info] of Object.entries(rawMembers).slice(0, 8)) {
          if (!info || info.killed) continue;
          const convId = String(info.conversation_id ?? info.session_id ?? info.conversationId ?? '').trim();
          if (!convId || !SAFE_SESSION_ID_REGEX.test(convId)) continue;
          const tPath = path.join(brainBase, convId, '.system_generated', 'logs', 'transcript.jsonl');
          if (!isPathInsideDir(brainBase, tPath)) continue;
          try {
            const st = fs.statSync(tPath);
            activityParts.push(`${name}:${Math.trunc(st.mtimeMs)}:${st.size}`);
          } catch {
          }
        }
      }
    } catch {
    }
    return activityParts.length > 0 ? `${sig}|${activityParts.join('|')}` : sig;
  }

  function broadcastSwarmIfPresent(sessionId) {
    if (!sessionId) return;
    const swarm = readSwarmSnapshot(agyHomeDir, sessionId);
    if (swarm) {
      broadcast({ type: 'swarm.updated', sessionId, swarm });
    }
  }

  function readSummariesSignature() {
    if (!agyHomeDir) return '';
    const targets = [
      path.join(agyHomeDir, 'conversation_summaries.db'),
      path.join(agyHomeDir, 'conversation_summaries.db-wal'),
      path.join(agyHomeDir, 'conversations'),
    ];
    return targets
      .map((p) => {
        try {
          const st = fs.statSync(p);
          return `${Math.trunc(st.mtimeMs)}:${st.size}`;
        } catch {
          return '0:0';
        }
      })
      .join('|');
  }

  function seedTranscriptCursor(sessionId) {
    syncedTranscript.sessionId = sessionId || null;
    syncedTranscript.offset = 0;
    syncedTranscript.partial = '';
    syncedTranscript.seenSteps.clear();
    pendingExternalCallIds = [];
    const filePath = resolveTranscriptPath(sessionId);
    if (!filePath || !fs.existsSync(filePath)) return;
    try {
      const st = fs.statSync(filePath);
      const raw = fs.readFileSync(filePath, 'utf8');
      for (const line of raw.split('\n')) {
        const trimmed = line.trim();
        if (!trimmed) continue;
        try {
          const parsed = JSON.parse(trimmed);
          if (typeof parsed.step_index === 'number') {
            syncedTranscript.seenSteps.add(parsed.step_index);
          }
        } catch {
        }
      }
      syncedTranscript.offset = st.size;
    } catch {
    }
  }

  function emitTranscriptEntry(sessionId, entry) {
    if (!entry || typeof entry !== 'object') return;
    const step = typeof entry.step_index === 'number' ? entry.step_index : Date.now();
    if (typeof entry.step_index === 'number') {
      if (syncedTranscript.seenSteps.has(entry.step_index)) return;
      syncedTranscript.seenSteps.add(entry.step_index);
    }

    const src = String(entry.source ?? '').toUpperCase();
    const typ = String(entry.type ?? '').toUpperCase();

    if (typ === 'USER_INPUT' && src.includes('USER')) {
      const cleanPrompt = stripTranscriptUserWrapper(entry.content);
      if (!cleanPrompt) return;
      ensureSessionInState(sessionId, { cwd: state.cwd, title: cleanPrompt.split(/\r?\n/)[0]?.slice(0, 48) ?? '' });
      broadcast(
        normalizeEventForWs(
          { type: 'user.delta', text: cleanPrompt },
          { sessionId, messageId: `ext-user-${step}` },
        ),
      );
      return;
    }

    if (typ === 'PLANNER_RESPONSE') {
      const msgId = `ext-asst-${step}`;
      if (typeof entry.thinking === 'string' && entry.thinking) {
        broadcast(
          normalizeEventForWs(
            { type: 'thought.delta', text: entry.thinking },
            { sessionId, messageId: msgId },
          ),
        );
      }
      const toolCalls = Array.isArray(entry.tool_calls) ? entry.tool_calls : [];
      if (toolCalls.length > 0) {
        pendingExternalCallIds = [];
        toolCalls.forEach((tc, idx) => {
          const callId = `ext-tc-${step}-${idx}`;
          pendingExternalCallIds.push(callId);
          broadcast(
            normalizeEventForWs(
              {
                type: 'tool.call',
                callId,
                name: tc?.name ?? 'tool',
                title: tc?.name ?? 'tool',
                rawInput: tc?.args ?? {},
                status: 'running',
              },
              { sessionId, messageId: msgId },
            ),
          );
        });
      }
      const contentText = typeof entry.content === 'string' ? entry.content : '';
      if (contentText) {
        broadcast(
          normalizeEventForWs(
            { type: 'text.delta', text: contentText },
            { sessionId, messageId: msgId },
          ),
        );
      }
      if (toolCalls.length === 0 && (contentText || entry.status === 'DONE')) {
        const hasTokens =
          Number(entry.input_tokens ?? 0) > 0 ||
          Number(entry.output_tokens ?? 0) > 0 ||
          Number(entry.cache_read_tokens ?? 0) > 0;
        broadcast(
          normalizeEventForWs(
            {
              type: 'turn.done',
              stopReason: 'end_turn',
              ...(hasTokens
                ? {
                    usage: {
                      inputTokens: Number(entry.input_tokens ?? 0),
                      cacheReadTokens: Number(entry.cache_read_tokens ?? 0),
                      outputTokens: Number(entry.output_tokens ?? 0),
                    },
                  }
                : {}),
            },
            { sessionId, messageId: msgId },
          ),
        );
      }
      return;
    }

    if (typ === 'GENERIC' && src === 'MODEL' && pendingExternalCallIds.length > 0) {
      const targetCallId = pendingExternalCallIds.shift();
      broadcast(
        normalizeEventForWs(
          {
            type: 'tool.result',
            callId: targetCallId,
            rawOutput: typeof entry.content === 'string' ? entry.content : '',
            status: 'completed',
            isError: false,
          },
          { sessionId, messageId: `ext-res-${step}` },
        ),
      );
    }
  }

  function areAllClientsBackground() {
    if (clients.size === 0) return true;
    for (const client of clients) {
      if (!client.isBackground) return false;
    }
    return true;
  }

  async function pollExternalUpdates({ force = false } = {}) {
    if (isPollingExternal) return;
    const now = Date.now();
    const allBackground = activeTurns.size === 0 && areAllClientsBackground();
    const acpStatus = acpClient.getStatus();
    if (
      allBackground &&
      backgroundAcpIdleSleepMs > 0 &&
      acpStatus.running &&
      (acpStatus.pendingRequestCount ?? 0) === 0 &&
      (acpStatus.pendingPermissionCount ?? 0) === 0
    ) {
      const idleAnchor = Math.max(getBackgroundEnteredAt(), getLastLocalTurnAt());
      if (idleAnchor > 0 && now - idleAnchor >= backgroundAcpIdleSleepMs) {
        try {
          await acpClient.sleep('background_idle');
        } catch {
        }
      }
    }
    if (clients.size === 0) return;
    if (!force && allBackground) {
      if (now - lastExternalPollAt < backgroundExternalWatchIntervalMs) {
        return;
      }
    }
    isPollingExternal = true;
    lastExternalPollAt = now;
    try {
      if (await syncOAuthChangeIfNeeded()) {
        const [, quota] = await Promise.all([probeHealth(), getQuotaSnapshot(true)]);
        broadcastQuotaAndState(quota);
      }

      if (state.sessionId) {
        const currentSwarmSig = readSwarmSignature(state.sessionId);
        if (currentSwarmSig && currentSwarmSig !== lastSwarmSig) {
          lastSwarmSig = currentSwarmSig;
          if (currentSwarmSig !== EMPTY_SWARM_SIG) {
            broadcastSwarmIfPresent(state.sessionId);
          }
        }
      }

      if (state.sessionId && activeTurns.has(state.sessionId)) return;
      if (Date.now() - getLastLocalTurnAt() < externalWatchCooldownMs) return;

      const currentSig = readSummariesSignature();
      if (currentSig && lastSummariesSig && currentSig !== lastSummariesSig) {
        lastSummariesSig = currentSig;
        const sessions = await refreshSessionsFromAcp();
        broadcast({ type: 'session.list', sessions });
      } else if (currentSig && !lastSummariesSig) {
        lastSummariesSig = currentSig;
      }

      if (state.sessionId) {
        if (syncedTranscript.sessionId !== state.sessionId) {
          seedTranscriptCursor(state.sessionId);
        }
        const filePath = resolveTranscriptPath(state.sessionId);
        if (filePath && fs.existsSync(filePath)) {
          const st = fs.statSync(filePath);
          if (st.size < syncedTranscript.offset) {
            seedTranscriptCursor(state.sessionId);
          } else if (st.size > syncedTranscript.offset) {
            const fd = fs.openSync(filePath, 'r');
            try {
              const deltaBytes = st.size - syncedTranscript.offset;
              const buf = Buffer.allocUnsafe(deltaBytes);
              const bytesRead = fs.readSync(fd, buf, 0, deltaBytes, syncedTranscript.offset);
              syncedTranscript.offset += bytesRead;
              const text = syncedTranscript.partial + buf.subarray(0, bytesRead).toString('utf8');
              const parts = text.split('\n');
              syncedTranscript.partial = parts.pop() ?? '';
              let emitted = false;
              for (const line of parts) {
                const trimmed = line.trim();
                if (!trimmed) continue;
                try {
                  const parsed = JSON.parse(trimmed);
                  emitTranscriptEntry(state.sessionId, parsed);
                  emitted = true;
                } catch {
                }
              }
              if (emitted) {
                const sessions = await refreshSessionsFromAcp();
                broadcast({ type: 'session.list', sessions });
              }
            } finally {
              fs.closeSync(fd);
            }
          }
        }
      }
    } catch {
    } finally {
      isPollingExternal = false;
    }
  }

  function reschedulePollTimer() {
    if (!watchExternal || isStopped()) return;
    if (pollTimer) {
      clearTimeout(pollTimer);
      pollTimer = null;
    }
    const bgBase = Math.min(backgroundExternalWatchIntervalMs, Math.max(externalWatchIntervalMs, 10_000));
    const intervalMs = activeTurns.size === 0 && areAllClientsBackground()
      ? (backgroundAcpIdleSleepMs > 0
        ? Math.min(bgBase, Math.max(backgroundAcpIdleSleepMs, externalWatchIntervalMs))
        : bgBase)
      : externalWatchIntervalMs;
    pollTimer = setTimeout(() => {
      pollTimer = null;
      void pollExternalUpdates().finally(() => {
        reschedulePollTimer();
      });
    }, intervalMs);
    if (typeof pollTimer.unref === 'function') {
      pollTimer.unref();
    }
  }

  function clearPollTimer() {
    if (pollTimer) {
      clearTimeout(pollTimer);
      pollTimer = null;
    }
  }

  return {
    areAllClientsBackground,
    broadcastSwarmIfPresent,
    clearPollTimer,
    hasPollTimer: () => Boolean(pollTimer),
    pollExternalUpdates,
    readSummariesSignature,
    readSwarmSignature,
    reschedulePollTimer,
    seedTranscriptCursor,
    setLastSummariesSig: (sig) => {
      lastSummariesSig = sig;
    },
    setLastSwarmSig: (sig) => {
      lastSwarmSig = sig;
    },
    refreshSignaturesForSession: (sessionId) => {
      lastSummariesSig = readSummariesSignature();
      lastSwarmSig = sessionId ? readSwarmSignature(sessionId) : '';
    },
    refreshSummariesSignature: () => {
      lastSummariesSig = readSummariesSignature();
    },
  };
}
