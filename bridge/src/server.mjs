import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';

import { AcpClient, redactSecrets } from './acp-client.mjs';
import { AuthManager } from './auth.mjs';
import {
  QUOTA_CACHE_TTL_MS,
  loadSessionMeta,
  parseUsageOutput,
  readOrchestratorSettings,
  readSwarmSnapshot,
  redactLargeBase64,
  writeOrchestratorSettings,
} from './bridge-store.mjs';
import { createBridgeTelemetry } from './bridge-telemetry.mjs';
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
import { createSessionConfigController } from './session-config-controller.mjs';
import { aggregateStats } from './stats.mjs';
import { createWsCommandHandler } from './ws-commands.mjs';
import {
  MAX_WS_PAYLOAD_BYTES,
  TOKEN_HEADER,
  TOKEN_QUERY_PARAM,
  WsConnection,
  assertLoopbackHost,
  generateSessionToken,
  resolveOrGenerateToken,
  verifyToken,
  writeTokenFile,
} from './ws-transport.mjs';
import { createWsUpgradeHandler } from './ws-upgrade.mjs';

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

function hasMatchingTokenFile(targetPath, expectedToken) {
  try {
    const st = fs.statSync(targetPath);
    if (!st.isFile() || (st.mode & 0o777) !== 0o600) return false;
    return fs.readFileSync(targetPath, 'utf8').trim() === expectedToken;
  } catch {
    return false;
  }
}

export function createBridgeServer(options = {}) {
  const host = assertLoopbackHost(options.host ?? DEFAULT_HOST);
  const port = options.port ?? DEFAULT_PORT;
  const token = options.token ?? generateSessionToken();
  const tokenPath = options.tokenPath === undefined ? null : options.tokenPath;
  const metaPath = options.metaPath === undefined ? null : options.metaPath;
  const modelsCachePath = options.modelsCachePath === undefined
    ? (metaPath ? path.join(path.dirname(metaPath), 'models-cache.json') : null)
    : options.modelsCachePath;
  const modelsWarmDelayMs = Math.max(0, Number(options.modelsWarmDelayMs ?? 2500));
  const agyHomeDir = options.agyHomeDir === undefined ? DEFAULT_AGY_HOME_DIR : options.agyHomeDir;
  const cwd = options.cwd ?? process.cwd();
  const brainDir = options.brainDir === undefined
    ? (agyHomeDir ? path.join(agyHomeDir, 'brain') : undefined)
    : options.brainDir;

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
    models: [],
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

  const activeTurns = new Set();
  const sessionMessageIds = new Map();
  const suppressedReplaySessions = new Set();
  let lastLocalTurnAt = 0;
  let backgroundEnteredAt = 0;
  let stopped = false;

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

  const sessionController = createSessionConfigController({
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
    isStopped: () => stopped,
  });

  const telemetry = createBridgeTelemetry({
    agyHomeDir,
    agyCommand,
    acpClient,
    fetchModelsFn,
    fetchQuotaFn,
    modelsCachePath,
    modelsWarmDelayMs,
    state,
    activeTurns,
    broadcast,
    buildStateSync,
    applySessionMetaToList: sessionController.applySessionMetaToList,
    resetAppliedConfig: sessionController.resetAppliedConfig,
  });

  if (telemetry.hasOAuthToken()) {
    state.authenticated = true;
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
    ensureSessionInState: sessionController.ensureSessionInState,
    refreshSessionsFromAcp: sessionController.refreshSessionsFromAcp,
    syncOAuthChangeIfNeeded: telemetry.syncOAuthChangeIfNeeded,
    probeHealth: telemetry.probeHealth,
    getQuotaSnapshot: telemetry.getQuotaSnapshot,
    broadcastQuotaAndState: telemetry.broadcastQuotaAndState,
    getBackgroundEnteredAt: () => backgroundEnteredAt,
    getLastLocalTurnAt: () => lastLocalTurnAt,
    isStopped: () => stopped,
  });

  acpClient.on('event', sessionController.onAcpEvent);
  acpClient.on('exit', sessionController.onAcpExit);

  const onAuthComplete = (result) => {
    if (result?.ok) {
      state.authenticated = true;
      broadcast({ type: 'auth.completed', authenticated: true });
      broadcast(buildStateSync());
      void telemetry.completeOAuthLogin();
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
    ensureSessionInState: sessionController.ensureSessionInState,
    refreshSessionsFromAcp: sessionController.refreshSessionsFromAcp,
    captureSessionResultState: sessionController.captureSessionResultState,
    syncAppliedConfigFromResult: sessionController.syncAppliedConfigFromResult,
    applyAcpConfigOptions: sessionController.applyAcpConfigOptions,
    ensureSessionAttachedSilently: sessionController.ensureSessionAttachedSilently,
    isSessionNotFoundError: sessionController.isSessionNotFoundError,
    persistSessionMeta: sessionController.persistSessionMeta,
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
    getPendingAuthReset: telemetry.getPendingAuthReset,
    setPendingAuthReset: telemetry.setPendingAuthReset,
    flushPendingAuthResetIfIdle: telemetry.flushPendingAuthResetIfIdle,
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
    probeHealth: telemetry.probeHealth,
    getCachedModels: telemetry.getCachedModels,
    getQuotaSnapshot: telemetry.getQuotaSnapshot,
    completeOAuthLogin: telemetry.completeOAuthLogin,
    broadcastQuotaAndState: telemetry.broadcastQuotaAndState,
    readOAuthTokenSignature: telemetry.readOAuthTokenSignature,
    setLastOAuthSig: telemetry.setLastOAuthSig,
    resetAppliedConfig: sessionController.resetAppliedConfig,
    invalidateQuotaCache: telemetry.invalidateQuotaCache,
    setPendingAuthReset: telemetry.setPendingAuthReset,
    state,
  });

  const server = http.createServer(handleHttpRequest);

  server.on(
    'upgrade',
    createWsUpgradeHandler({
      host,
      port,
      token,
      clients,
      state,
      acpClient,
      watchExternal,
      externalSync,
      handleWsMessage,
      buildStateSync,
      resetBackgroundEnteredAt: () => {
        backgroundEnteredAt = 0;
      },
      onClientDisconnected: () => {
        if (!backgroundEnteredAt) {
          backgroundEnteredAt = Date.now();
        }
        if (watchExternal) {
          externalSync.reschedulePollTimer();
        }
      },
    }),
  );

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
      if (tokenPath && !hasMatchingTokenFile(tokenPath, token)) {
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
        void telemetry
          .probeHealth()
          .then(() => {
            if (clients.size > 0) {
              broadcast(buildStateSync());
            }
          })
          .catch(() => {});
        telemetry.warmModels();
      }
      return server.address();
    },

    address() {
      return server.address();
    },

    async stop() {
      stopped = true;
      telemetry.clearDeferredModelsWarm();
      externalSync.clearPollTimer();
      acpClient.off('event', sessionController.onAcpEvent);
      acpClient.off('exit', sessionController.onAcpExit);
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
