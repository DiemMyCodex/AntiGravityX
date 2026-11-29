import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

import { AcpClient } from '../src/acp-client.mjs';
import { AuthManager } from '../src/auth.mjs';
import {
  assertLoopbackHost,
  createBridgeServer,
  generateSessionToken,
  parseUsageOutput,
  readOrchestratorSettings,
  resolveOrGenerateToken,
  writeTokenFile,
} from '../src/server.mjs';
import {
  connectTestWs,
  createServerTestEnv,
  httpRequest,
} from './helpers/server-harness.mjs';

let env;

before(() => {
  env = createServerTestEnv();
});

after(() => {
  env?.cleanup();
});

describe('server.mjs security, HTTP routes, quota & orchestrator settings', () => {
  test('enforces strict loopback host and 0600 token file permissions', () => {
    assert.equal(assertLoopbackHost('127.0.0.1'), '127.0.0.1');
    const wildcardHost = ['0', '0', '0', '0'].join('.');
    assert.throws(() => assertLoopbackHost(wildcardHost), /loopback/i);
    assert.throws(() => assertLoopbackHost('192.168.1.10'), /loopback/i);

    const token = generateSessionToken();
    assert.equal(token.length, 64);

    const tokenPath = path.join(env.tmpDir, 'secure', 'bridge.token');
    writeTokenFile(tokenPath, token);
    const stat = fs.statSync(tokenPath);
    assert.equal(stat.mode & 0o777, 0o600);
    assert.equal(fs.readFileSync(tokenPath, 'utf8').trim(), token);
  });

  test('serves authenticated HTTP routes (/health, /models, /stats, /auth/login) and rejects 401', async () => {
    const token = generateSessionToken();
    const tokenPath = path.join(env.tmpDir, 'http-test.token');
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const authManager = new AuthManager({
      command: process.execPath,
      args: [env.mockAuthPath],
      urlTimeoutMs: 3000,
    });

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      tokenPath,
      brainDir: env.brainDir,
      acpClient,
      authManager,
      fetchModelsFn: async () => [
        { id: 'gemini-4-neon-high', label: 'Gemini 4 Neon (High)', family: 'Gemini 4 Neon', effort: 'high', badge: 'New' },
        { id: 'gemini-pro-orchestrator-neon', label: 'Orchestrator (Neon)', family: 'Orchestrator (Neon)', effort: null, badge: null },
      ],
    });

    try {
      const addr = await bridge.start();
      const port = addr.port;
      assert.equal(addr.address, '127.0.0.1');

      // Unauthorized request rejected
      const unauth = await httpRequest({ port, urlPath: '/health' });
      assert.equal(unauth.statusCode, 401);

      const authHeaders = { 'X-AGX-Token': token };

      // GET /health
      const health = await httpRequest({ port, urlPath: '/health', headers: authHeaders });
      assert.equal(health.statusCode, 200);
      assert.deepEqual(health.json, {
        ok: true,
        agyVersion: '1.5.18',
        protocolVersion: 1,
        authenticated: true,
      });

      // GET /models (null effort normalized to "medium" for Kotlin non-null String)
      const modelsRes = await httpRequest({ port, urlPath: '/models', headers: authHeaders });
      assert.equal(modelsRes.statusCode, 200);
      assert.equal(modelsRes.json.models.length, 2);
      assert.equal(modelsRes.json.models[0].badge, 'New');
      assert.equal(modelsRes.json.models[1].effort, '');

      // GET /stats?days=7
      const statsRes = await httpRequest({ port, urlPath: '/stats?days=7', headers: authHeaders });
      assert.equal(statsRes.statusCode, 200);
      assert.equal(statsRes.json.conversations, 1);
      assert.equal(statsRes.json.totalTokens, 42_000);
      assert.equal(statsRes.json.cacheHitRate, 0.75);
      assert.equal(statsRes.json.topModel, 'gemini-4-neon-high');
      assert.equal(statsRes.json.heatmap.length, 7);

      // POST /auth/login
      const authRes = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/login',
        headers: { ...authHeaders, 'Content-Type': 'application/json' },
        body: '{}',
      });
      assert.equal(authRes.statusCode, 200);
      assert.equal(authRes.json.status, 'pending');
      assert.ok(authRes.json.url.startsWith('https://accounts.google.com/'));

      // POST /auth/code rejects missing code with 400
      const emptyCodeRes = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/code',
        headers: { ...authHeaders, 'Content-Type': 'application/json' },
        body: JSON.stringify({ code: '   ' }),
      });
      assert.equal(emptyCodeRes.statusCode, 400);
      assert.equal(emptyCodeRes.json.ok, false);
    } finally {
      await bridge.stop();
      await acpClient.close();
      authManager.close();
    }
  });

  test('parses agy -p /usage TSV output and serves authenticated GET /quota with 45s cache and in-flight dedup', async () => {
    const sampleTsv = [
      'Gemini Models\tWeekly Limit Remaining\t52%\t2026-12-03T07:02:06Z',
      'Gemini Models\tFive Hour Limit Remaining\t11%\t2026-11-26T21:26:26Z',
      'Claude and GPT models\tWeekly Limit Remaining\t100%\t1970-01-01T00:00:00Z',
      'Claude and GPT models\tFive Hour Limit Remaining\t100%\t1970-01-01T00:00:00Z',
      'Malformed line ignored',
    ].join('\n');

    const parsed = parseUsageOutput(sampleTsv);
    assert.equal(parsed.length, 4);
    assert.deepEqual(parsed[0], {
      group: 'Gemini Models',
      windowLabel: 'Weekly Limit Remaining',
      windowKey: 'weekly',
      remainingPercent: 52,
      resetAt: '2026-12-03T07:02:06Z',
    });
    assert.deepEqual(parsed[1], {
      group: 'Gemini Models',
      windowLabel: 'Five Hour Limit Remaining',
      windowKey: '5h',
      remainingPercent: 11,
      resetAt: '2026-11-26T21:26:26Z',
    });
    assert.equal(parsed[2].windowKey, 'weekly');
    assert.equal(parsed[3].windowKey, '5h');
    assert.deepEqual(parseUsageOutput(''), []);

    const token = generateSessionToken();
    let callCount = 0;
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient,
      fetchQuotaFn: async () => {
        callCount += 1;
        await new Promise((r) => setTimeout(r, 40));
        if (callCount === 2) {
          throw new Error('quota cli timeout');
        }
        return sampleTsv;
      },
    });

    try {
      const { port } = await bridge.start();

      // Reject unauthorized GET /quota
      const unauth = await httpRequest({ port, urlPath: '/quota' });
      assert.equal(unauth.statusCode, 401);

      // Concurrent requests share a single in-flight execution
      const [r1, r2] = await Promise.all([
        httpRequest({ port, urlPath: '/quota', headers: { 'X-AGX-Token': token } }),
        httpRequest({ port, urlPath: '/quota', headers: { 'X-AGX-Token': token } }),
      ]);
      assert.equal(r1.statusCode, 200);
      assert.equal(r2.statusCode, 200);
      assert.equal(callCount, 1);
      assert.equal(r1.json.ok, true);
      assert.equal(r1.json.buckets.length, 4);
      assert.equal(r1.json.buckets[1].remainingPercent, 11);
      assert.ok(r1.json.updatedAt);

      // Cached hit within 45s TTL
      const r3 = await httpRequest({ port, urlPath: '/quota', headers: { 'X-AGX-Token': token } });
      assert.equal(r3.statusCode, 200);
      assert.equal(callCount, 1);

      // ?refresh=1 bypasses cache and surfaces failures cleanly
      const r4 = await httpRequest({ port, urlPath: '/quota?refresh=1', headers: { 'X-AGX-Token': token } });
      assert.equal(r4.statusCode, 200);
      assert.equal(callCount, 2);
      assert.equal(r4.json.ok, false);
      assert.deepEqual(r4.json.buckets, []);
      assert.ok(r4.json.error.includes('quota cli timeout'));
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('persists bridge token across restarts and reads/writes real orchestrator settings.json safely', async () => {
    const tokenPath = path.join(env.tmpDir, 'persist', 'bridge.token');
    const firstToken = resolveOrGenerateToken(tokenPath, '', false);
    assert.equal(firstToken.length, 64);
    writeTokenFile(tokenPath, firstToken);

    // Reusing persisted token returns the exact same token on restart
    const reusedToken = resolveOrGenerateToken(tokenPath, '', false);
    assert.equal(reusedToken, firstToken);

    // Explicit rotation generates a brand new token
    const rotatedToken = resolveOrGenerateToken(tokenPath, '', true);
    assert.notEqual(rotatedToken, firstToken);

    // Seed real agy settings.json with unrelated keys
    const agyHome = path.join(env.tmpDir, 'agy-orch-home');
    fs.mkdirSync(agyHome, { recursive: true });
    const settingsPath = path.join(agyHome, 'settings.json');
    fs.writeFileSync(
      settingsPath,
      JSON.stringify(
        {
          agentMode: 'accept-edits',
          model: 'Gemini 4 Hydrogen (High)',
          orchestrator: {
            planner: 'Claude Opus 5.5 (High)',
            executor: 'Gemini 4 Hydrogen (High)',
          },
          trustedWorkspaces: ['/root'],
        },
        null,
        2,
      ),
      'utf8',
    );

    assert.deepEqual(readOrchestratorSettings(agyHome), {
      planner: 'Claude Opus 5.5 (High)',
      executor: 'Gemini 4 Hydrogen (High)',
    });

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token: firstToken,
      tokenPath,
      agyHomeDir: agyHome,
      acpClient,
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(firstToken)}` });
      const initialSync = await ws.nextMessage();
      assert.equal(initialSync.type, 'state.sync');
      assert.deepEqual(initialSync.orchestrator, {
        planner: 'Claude Opus 5.5 (High)',
        executor: 'Gemini 4 Hydrogen (High)',
      });

      const getRes = await httpRequest({ port, urlPath: '/orchestrator', headers: { 'X-AGX-Token': firstToken } });
      assert.equal(getRes.statusCode, 200);
      assert.deepEqual(getRes.json.orchestrator, {
        planner: 'Claude Opus 5.5 (High)',
        executor: 'Gemini 4 Hydrogen (High)',
      });

      ws.sendJson({
        type: 'orchestrator.config',
        orchestrator: {
          planner: 'Gemini 4 Neon (XHigh)',
          executor: 'Gemini 4 Carbon (Medium)',
        },
      });
      const cfgEvt = await ws.nextMessage();
      const syncEvt = await ws.nextMessage();
      assert.equal(cfgEvt.type, 'config.updated');
      assert.deepEqual(cfgEvt.orchestrator, {
        planner: 'Gemini 4 Neon (XHigh)',
        executor: 'Gemini 4 Carbon (Medium)',
      });
      assert.equal(syncEvt.type, 'state.sync');
      assert.deepEqual(syncEvt.orchestrator, {
        planner: 'Gemini 4 Neon (XHigh)',
        executor: 'Gemini 4 Carbon (Medium)',
      });

      // Verify unrelated settings.json keys were preserved and mode is 0600
      const saved = JSON.parse(fs.readFileSync(settingsPath, 'utf8'));
      assert.equal(saved.agentMode, 'accept-edits');
      assert.deepEqual(saved.trustedWorkspaces, ['/root']);
      assert.deepEqual(saved.orchestrator, {
        planner: 'Gemini 4 Neon (XHigh)',
        executor: 'Gemini 4 Carbon (Medium)',
      });
      assert.equal(fs.statSync(settingsPath).mode & 0o777, 0o600);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('persists models cache on disk (0600), serves stale cache immediately, broadcasts models.updated, and warms models in parallel', async () => {
    const token = generateSessionToken();
    const modelsCachePath = path.join(env.tmpDir, 'models-cache-test.json');
    const cachedModels = [
      { id: 'gemini-4-neon-high', label: 'Gemini 4 Neon (High)', family: 'Gemini 4 Neon', effort: 'high', badge: 'New' },
    ];
    fs.writeFileSync(
      modelsCachePath,
      JSON.stringify({ updatedAtMs: Date.now() - 10 * 60 * 1000, models: cachedModels }),
      { encoding: 'utf8', mode: 0o600 },
    );

    const refreshedModels = [
      ...cachedModels,
      { id: 'claude-sonnet-5-5-medium', label: 'Claude Sonnet 5.5 (Medium)', family: 'Claude Sonnet 5.5', effort: 'medium', badge: null },
    ];
    let releaseFetch;
    const fetchStarted = new Promise((resolve) => {
      releaseFetch = resolve;
    });
    let fetchGate;
    const waitGate = new Promise((resolve) => {
      fetchGate = resolve;
    });
    let warmStartedOrder = [];

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const origEnsureStarted = acpClient.ensureStarted.bind(acpClient);
    acpClient.ensureStarted = async (...args) => {
      warmStartedOrder.push('probeHealth');
      await new Promise((r) => setTimeout(r, 80));
      return origEnsureStarted(...args);
    };

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient,
      modelsCachePath,
      warmOnStart: true,
      fetchModelsFn: async () => {
        warmStartedOrder.push('fetchModels');
        releaseFetch();
        await waitGate;
        return refreshedModels;
      },
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      const syncEvt = await ws.nextMessage();
      assert.equal(syncEvt.type, 'state.sync');

      // /models must return stale disk cache immediately without waiting for slow fetchGate
      const fastRes = await httpRequest({ port, urlPath: '/models', headers: { 'X-AGX-Token': token } });
      assert.equal(fastRes.statusCode, 200);
      assert.equal(fastRes.json.models.length, 1);
      assert.equal(fastRes.json.models[0].id, 'gemini-4-neon-high');
      assert.equal(warmStartedOrder.includes('fetchModels'), false);

      await fetchStarted;
      assert.equal(warmStartedOrder.includes('fetchModels'), true);
      fetchGate();

      // Background refresh completion persists new catalog and broadcasts models.updated
      let updatedEvt = await ws.nextMessage();
      while (updatedEvt.type !== 'models.updated') {
        updatedEvt = await ws.nextMessage();
      }
      assert.equal(updatedEvt.models.length, 2);
      assert.equal(updatedEvt.models[1].id, 'claude-sonnet-5-5-medium');

      const diskData = JSON.parse(fs.readFileSync(modelsCachePath, 'utf8'));
      assert.equal(diskData.models.length, 2);
      assert.equal(fs.statSync(modelsCachePath).mode & 0o777, 0o600);

      ws.close();
    } finally {
      fetchGate?.();
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('seeds auth from oauth token file, skips sessionList in /health, derives brainDir from agyHomeDir, and skips redundant token write', async () => {
    const token = generateSessionToken();
    const tokenPath = path.join(env.tmpDir, 'skip-write.token');
    writeTokenFile(tokenPath, token);
    const pastTime = new Date(Date.now() - 60_000);
    fs.utimesSync(tokenPath, pastTime, pastTime);
    const beforeStat = fs.statSync(tokenPath);

    const agyHomeDir = path.join(env.tmpDir, 'agy-home-derived');
    const localBrainConv = path.join(agyHomeDir, 'brain', 'conv-derived');
    fs.mkdirSync(localBrainConv, { recursive: true });
    fs.writeFileSync(path.join(agyHomeDir, 'antigravity-oauth-token'), 'oauth-token-present', 'utf8');
    fs.writeFileSync(
      path.join(localBrainConv, 'transcript.jsonl'),
      JSON.stringify({
        type: 'PLANNER_RESPONSE',
        created_at: new Date().toISOString(),
        model: 'gemini-4-neon-high',
        input_tokens: 1000,
        cache_read_tokens: 200,
        output_tokens: 34,
      }) + '\n',
      'utf8',
    );

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    let sessionListCalls = 0;
    const origSessionList = acpClient.sessionList.bind(acpClient);
    acpClient.sessionList = async (...args) => {
      sessionListCalls += 1;
      return origSessionList(...args);
    };

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      tokenPath,
      agyHomeDir,
      acpClient,
      fetchModelsFn: async () => [],
    });

    try {
      const { port } = await bridge.start();
      const afterStat = fs.statSync(tokenPath);
      assert.equal(afterStat.mtimeMs, beforeStat.mtimeMs);
      assert.equal(afterStat.ino, beforeStat.ino);

      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      const initialSync = await ws.nextMessage();
      assert.equal(initialSync.type, 'state.sync');
      assert.equal(initialSync.authenticated, true);

      const health = await httpRequest({ port, urlPath: '/health', headers: { 'X-AGX-Token': token } });
      assert.equal(health.statusCode, 200);
      assert.equal(health.json.ok, true);
      assert.equal(health.json.authenticated, true);
      assert.equal(sessionListCalls, 0);

      const statsRes = await httpRequest({ port, urlPath: '/stats?days=30', headers: { 'X-AGX-Token': token } });
      assert.equal(statsRes.statusCode, 200);
      assert.equal(statsRes.json.conversations, 1);
      assert.equal(statsRes.json.totalTokens, 1234);

      const historyRes = await httpRequest({
        port,
        urlPath: '/sessions/history?sessionId=conv-derived&limit=20',
        headers: { 'X-AGX-Token': token },
      });
      assert.equal(historyRes.statusCode, 200);
      assert.equal(historyRes.json.found, true);
      assert.equal(historyRes.json.messages.length, 1);
      assert.equal(historyRes.json.messages[0].role, 'assistant');
      assert.equal(historyRes.json.usage.inputTokens, 1000);

      const missingHistory = await httpRequest({
        port,
        urlPath: '/sessions/history?sessionId=nonexistent-session-id',
        headers: { 'X-AGX-Token': token },
      });
      assert.equal(missingHistory.statusCode, 200);
      assert.equal(missingHistory.json.found, false);
      assert.deepEqual(missingHistory.json.messages, []);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });
});
