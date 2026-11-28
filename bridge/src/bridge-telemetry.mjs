import { execFile } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

import { AcpRpcError, redactSecrets } from './acp-client.mjs';
import {
  QUOTA_CACHE_TTL_MS,
  parseUsageOutput,
  redactLargeBase64,
} from './bridge-store.mjs';

const MODELS_CACHE_TTL_MS = 5 * 60 * 1000;

/**
 * Manage Bridge health probes, live models cache, quota snapshots, and OAuth token synchronization.
 */
export function createBridgeTelemetry({
  agyHomeDir,
  agyCommand,
  acpClient,
  fetchModelsFn,
  fetchQuotaFn,
  state,
  activeTurns,
  broadcast,
  buildStateSync,
  applySessionMetaToList,
  resetAppliedConfig,
}) {
  let modelsCache = null;
  let modelsCacheExpiresAt = 0;
  let modelsInFlight = null;
  let healthInFlight = null;
  let agyOneShotQueue = Promise.resolve();

  let quotaCache = null;
  let quotaCacheExpiresAt = 0;
  let quotaEpoch = 0;
  let quotaInFlight = null;

  let pendingAuthComplete = null;
  let pendingAuthReset = false;

  function runAgyCliSerialized(fn) {
    const next = agyOneShotQueue.then(() => fn(), () => fn());
    agyOneShotQueue = next.catch(() => {});
    return next;
  }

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

  let lastOAuthSig = readOAuthTokenSignature();

  function invalidateQuotaCache() {
    quotaCache = null;
    quotaCacheExpiresAt = 0;
    quotaEpoch += 1;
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

  return {
    readOAuthTokenSignature,
    invalidateQuotaCache,
    broadcastQuotaAndState,
    syncOAuthChangeIfNeeded,
    getQuotaSnapshot,
    getCachedModels,
    probeHealth,
    completeOAuthLogin,
    setLastOAuthSig: (sig) => {
      lastOAuthSig = sig;
    },
    getPendingAuthReset: () => pendingAuthReset,
    setPendingAuthReset: (v) => {
      pendingAuthReset = v;
    },
  };
}
