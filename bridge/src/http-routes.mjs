import { redactSecrets } from './acp-client.mjs';
import { readOrchestratorSettings, readSwarmSnapshot } from './bridge-store.mjs';
import { readSessionHistoryFromTranscript } from './session-history.mjs';
import { extractRequestToken, readRequestBody, sendJsonResponse, verifyToken } from './ws-transport.mjs';

export function createHttpRequestHandler({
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
  setLastOAuthSig,
  resetAppliedConfig,
  invalidateQuotaCache,
  setPendingAuthReset,
  state,
}) {
  return async function handleHttpRequest(req, res) {
    try {
      const parsedUrl = new URL(req.url || '/', `http://${host}:${port}`);
      const candidateToken = extractRequestToken(req, parsedUrl);

      if (!verifyToken(token, candidateToken)) {
        sendJsonResponse(res, 401, { error: 'unauthorized' });
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/health') {
        const health = await probeHealth();
        sendJsonResponse(res, 200, health);
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/models') {
        const refreshParam = parsedUrl.searchParams.get('refresh');
        const forceRefresh = refreshParam === '1' || refreshParam === 'true';
        const models = await getCachedModels(forceRefresh);
        sendJsonResponse(res, 200, { models });
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/orchestrator') {
        state.orchestrator = readOrchestratorSettings(agyHomeDir);
        sendJsonResponse(res, 200, { ok: true, orchestrator: state.orchestrator });
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/swarm') {
        const sidParam = parsedUrl.searchParams.get('sessionId')?.trim() || state.sessionId || '';
        const swarm = readSwarmSnapshot(agyHomeDir, sidParam);
        sendJsonResponse(res, 200, { ok: true, sessionId: sidParam, swarm });
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/sessions/history') {
        const sidParam = parsedUrl.searchParams.get('sessionId')?.trim() || '';
        const limitParam = Number(parsedUrl.searchParams.get('limit') ?? 60);
        const history = readSessionHistoryFromTranscript({
          agyHomeDir,
          sessionId: sidParam,
          limit: limitParam,
        });
        sendJsonResponse(res, 200, history);
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/stats') {
        const daysParam = parsedUrl.searchParams.get('days');
        const days = daysParam !== null ? Number(daysParam) : 30;
        const stats = await aggregateStatsFn({
          ...(brainDir ? { brainDir } : {}),
          days: Number.isFinite(days) ? days : 30,
        });
        sendJsonResponse(res, 200, stats);
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/quota') {
        const refreshParam = parsedUrl.searchParams.get('refresh');
        const forceRefresh = refreshParam === '1' || refreshParam === 'true';
        const quota = await getQuotaSnapshot(forceRefresh);
        sendJsonResponse(res, 200, quota);
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/login') {
        const rawBody = await readRequestBody(req);
        let force = false;
        if (rawBody.trim()) {
          try {
            const parsedBody = JSON.parse(rawBody);
            force = Boolean(parsedBody?.force);
          } catch {
          }
        }
        const loginRes = await authManager.startLogin({ force });
        sendJsonResponse(res, 200, {
          status: loginRes.status ?? 'pending',
          url: loginRes.url ?? '',
        });
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/cancel') {
        await readRequestBody(req);
        if (typeof authManager.cancel === 'function') {
          authManager.cancel();
        }
        sendJsonResponse(res, 200, { ok: true });
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/code') {
        const rawBody = await readRequestBody(req);
        let parsedBody = {};
        if (rawBody.trim()) {
          try {
            parsedBody = JSON.parse(rawBody);
          } catch {
            sendJsonResponse(res, 400, {
              ok: false,
              status: 'error',
              authenticated: false,
              error: 'Invalid JSON request body',
            });
            return;
          }
        }
        const code = typeof parsedBody?.code === 'string' ? parsedBody.code.trim() : '';
        if (!code) {
          sendJsonResponse(res, 400, {
            ok: false,
            status: 'error',
            authenticated: false,
            error: 'Missing OAuth authorization code',
          });
          return;
        }
        const submitRes = await authManager.submitCode(code);
        if (!submitRes.ok) {
          sendJsonResponse(res, 200, {
            ok: false,
            status: submitRes.status ?? 'error',
            authenticated: false,
            error: redactSecrets(submitRes.error ?? 'Failed to verify authorization code'),
          });
          return;
        }
        const refreshed = await completeOAuthLogin();
        sendJsonResponse(res, 200, {
          ok: true,
          status: 'completed',
          authenticated: Boolean(refreshed?.authenticated ?? true),
          error: '',
        });
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/refresh') {
        await readRequestBody(req);
        if (activeTurns.size > 0) {
          sendJsonResponse(res, 409, { ok: false, error: 'turn_active' });
          return;
        }
        setLastOAuthSig(readOAuthTokenSignature());
        setPendingAuthReset(false);
        invalidateQuotaCache();
        resetAppliedConfig();
        if (acpClient.getStatus().running) {
          await acpClient.sleep('auth_changed');
        }
        const [health, quota] = await Promise.all([probeHealth(), getQuotaSnapshot(true)]);
        broadcastQuotaAndState(quota);
        sendJsonResponse(res, 200, {
          ok: true,
          authenticated: Boolean(health.authenticated),
          quota,
        });
        return;
      }

      sendJsonResponse(res, 404, { error: 'not_found' });
    } catch (err) {
      sendJsonResponse(res, 500, {
        error: 'internal_error',
        message: redactSecrets(err?.message ?? 'Bridge internal error'),
      });
    }
  };
}
