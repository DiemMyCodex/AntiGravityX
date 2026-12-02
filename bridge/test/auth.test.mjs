import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import fs from 'node:fs';
import path from 'node:path';

import { AcpClient } from '../src/acp-client.mjs';
import { AuthManager, extractOAuthUrl } from '../src/auth.mjs';
import {
  createBridgeServer,
  formatToolOutput,
  generateSessionToken,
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

describe('auth.mjs OAuth launcher & URL extraction', () => {
  test('extractOAuthUrl validates https:// and prioritizes Google OAuth hosts', () => {
    assert.equal(extractOAuthUrl('http://insecure.example.com/login'), null);
    assert.equal(
      extractOAuthUrl('Docs: https://example.com/help\nSign in: https://accounts.google.com/o/oauth2/v2/auth?client_id=abc'),
      'https://accounts.google.com/o/oauth2/v2/auth?client_id=abc',
    );
  });

  test('AuthManager captures official OAuth URL and emits auth.complete on process exit', async () => {
    const auth = new AuthManager({
      command: process.execPath,
      args: [env.mockAuthPath],
      urlTimeoutMs: 3000,
    });

    const completedPromise = new Promise((resolve) => auth.once('auth.complete', resolve));
    const res = await auth.startLogin();
    assert.equal(res.status, 'pending');
    assert.ok(res.url.startsWith('https://accounts.google.com/o/oauth2/v2/auth'));

    const completion = await completedPromise;
    assert.equal(completion.ok, true);
    auth.close();
  });

  test('AuthManager.submitCode writes authorization code to stdin and resolves completion status', async () => {
    const auth = new AuthManager({
      command: process.execPath,
      args: [env.mockInteractiveAuthPath],
      urlTimeoutMs: 3000,
    });

    const startRes = await auth.startLogin();
    assert.equal(startRes.status, 'pending');
    assert.ok(startRes.url.startsWith('https://accounts.google.com/'));

    const emptyRes = await auth.submitCode('   ');
    assert.equal(emptyRes.ok, false);

    const submitRes = await auth.submitCode('4/valid-mock-code');
    assert.equal(submitRes.ok, true);
    assert.equal(submitRes.status, 'completed');
    auth.close();
  });
});

describe('server.mjs OAuth HTTP/WS flows & token refresh', () => {
  test('POST /auth/code completes interactive OAuth flow end-to-end', async () => {
    const token = generateSessionToken();
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const authManager = new AuthManager({
      command: process.execPath,
      args: [env.mockInteractiveAuthPath],
      urlTimeoutMs: 3000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      brainDir: env.brainDir,
      acpClient,
      authManager,
    });

    try {
      const { port } = await bridge.start();
      const authHeaders = { 'X-AGX-Token': token, 'Content-Type': 'application/json' };
      const loginRes = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/login',
        headers: authHeaders,
        body: '{}',
      });
      assert.equal(loginRes.statusCode, 200);
      assert.equal(loginRes.json.status, 'pending');

      const submitRes = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/code',
        headers: authHeaders,
        body: JSON.stringify({ code: '4/valid-mock-code' }),
      });
      assert.equal(submitRes.statusCode, 200);
      assert.equal(submitRes.json.ok, true);
      assert.equal(submitRes.json.status, 'completed');
      assert.equal(submitRes.json.authenticated, true);
    } finally {
      await bridge.stop();
      await acpClient.close();
      authManager.close();
    }
  });

  test('supports POST /auth/login force reset, POST /auth/cancel, auth.completed WS event, and bounded formatToolOutput', async () => {
    const oversized = `${'A'.repeat(90_000)}\nTAIL_END`;
    const truncated = formatToolOutput({ stdout: oversized }, null);
    assert.ok(truncated.length < 70_000);
    assert.match(truncated, /chars omitted/);

    const token = generateSessionToken();
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const authManager = new AuthManager({
      command: process.execPath,
      args: [env.mockInteractiveAuthPath],
      urlTimeoutMs: 3000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      brainDir: env.brainDir,
      acpClient,
      authManager,
    });

    try {
      const { port } = await bridge.start();
      const authHeaders = { 'X-AGX-Token': token, 'Content-Type': 'application/json' };
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      const firstLogin = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/login',
        headers: authHeaders,
        body: '{}',
      });
      assert.equal(firstLogin.statusCode, 200);
      assert.ok(firstLogin.json.url.startsWith('https://accounts.google.com/'));

      const cancelRes = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/cancel',
        headers: authHeaders,
        body: '{}',
      });
      assert.equal(cancelRes.statusCode, 200);
      assert.equal(cancelRes.json.ok, true);

      const forcedLogin = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/login',
        headers: authHeaders,
        body: JSON.stringify({ force: true }),
      });
      assert.equal(forcedLogin.statusCode, 200);
      assert.equal(forcedLogin.json.status, 'pending');

      const submitRes = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/code',
        headers: authHeaders,
        body: JSON.stringify({ code: '4/valid-mock-code' }),
      });
      assert.equal(submitRes.statusCode, 200);
      assert.equal(submitRes.json.ok, true);

      let authEvt = await ws.nextMessage();
      while (authEvt.type !== 'auth.completed') {
        authEvt = await ws.nextMessage();
      }
      assert.equal(authEvt.type, 'auth.completed');
      assert.equal(authEvt.authenticated, true);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
      authManager.close();
    }
  });

  test('detects antigravity-oauth-token changes, recycles ACP, invalidates quotaCache, and serves POST /auth/refresh', async () => {
    const agyHome = path.join(env.tmpDir, 'agy-oauth-switch');
    fs.mkdirSync(agyHome, { recursive: true });
    const oauthTokenPath = path.join(agyHome, 'antigravity-oauth-token');
    fs.writeFileSync(oauthTokenPath, 'secret-account-a-token', 'utf8');

    const token = generateSessionToken();
    const authHeaders = { 'X-AGX-Token': token };
    let quotaFetchCount = 0;

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const sleepEvents = [];
    acpClient.on('sleep', (evt) => sleepEvents.push(evt));

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      agyHomeDir: agyHome,
      acpClient,
      watchExternal: true,
      externalWatchIntervalMs: 100,
      externalWatchCooldownMs: 5000,
      fetchQuotaFn: async () => {
        quotaFetchCount += 1;
        const pct = quotaFetchCount === 1 ? 42 : 98;
        return `Gemini Models\tFive Hour Limit Remaining\t${pct}%\t2026-11-27T12:00:00Z\n`;
      },
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      // Prime ACP child (spawnCount = 1) and quotaCache (42%)
      const health1 = await httpRequest({ port, urlPath: '/health', headers: authHeaders });
      assert.equal(health1.statusCode, 200);
      assert.equal(health1.json.authenticated, true);
      assert.equal(acpClient.getStatus().spawnCount, 1);

      const quota1 = await httpRequest({ port, urlPath: '/quota', headers: authHeaders });
      assert.equal(quota1.statusCode, 200);
      assert.equal(quota1.json.buckets[0].remainingPercent, 42);
      assert.equal(quotaFetchCount, 1);

      // Confirm cache hit before switch
      const quotaCached = await httpRequest({ port, urlPath: '/quota', headers: authHeaders });
      assert.equal(quotaCached.json.buckets[0].remainingPercent, 42);
      assert.equal(quotaFetchCount, 1);

      // Simulate Termux account switch via antigravity-oauth-token metadata change
      fs.writeFileSync(oauthTokenPath, 'secret-account-b-token-updated', 'utf8');

      // Wait for pollExternalUpdates -> sleep('auth_changed'), probeHealth() respawn, and WS broadcasts
      const evtA = await ws.nextMessage(4000);
      const evtB = await ws.nextMessage(4000);
      const byType = Object.fromEntries([evtA, evtB].map((e) => [e.type, e]));
      assert.ok(byType['quota.updated']);
      assert.ok(byType['state.sync']);
      assert.equal(byType['quota.updated'].ok, true);
      assert.ok(byType['quota.updated'].updatedAt);
      assert.equal(byType['quota.updated'].buckets[0].remainingPercent, 98);
      assert.equal(byType['state.sync'].authenticated, true);
      assert.equal(sleepEvents.some((s) => s.reason === 'auth_changed'), true);
      assert.equal(acpClient.getStatus().spawnCount, 2);

      // quotaCache should now hold refreshed 98%
      const quotaAfterSwitch = await httpRequest({ port, urlPath: '/quota', headers: authHeaders });
      assert.equal(quotaAfterSwitch.json.buckets[0].remainingPercent, 98);

      // POST /auth/refresh requires auth
      const unauthRefresh = await httpRequest({ port, method: 'POST', urlPath: '/auth/refresh', body: '{}' });
      assert.equal(unauthRefresh.statusCode, 401);

      // POST /auth/refresh when idle recycles ACP, refreshes quota, and broadcasts
      const sleepCountBefore = sleepEvents.length;
      const refreshRes = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/refresh',
        headers: { ...authHeaders, 'Content-Type': 'application/json' },
        body: '{}',
      });
      assert.equal(refreshRes.statusCode, 200);
      assert.equal(refreshRes.json.ok, true);
      assert.equal(refreshRes.json.authenticated, true);
      assert.equal(refreshRes.json.quota.ok, true);
      assert.equal(refreshRes.json.quota.buckets[0].remainingPercent, 98);
      assert.equal(sleepEvents.length, sleepCountBefore + 1);
      assert.equal(sleepEvents[sleepEvents.length - 1].reason, 'auth_changed');
      assert.equal(acpClient.getStatus().spawnCount, 3);

      const refreshEvt1 = await ws.nextMessage(4000);
      const refreshEvt2 = await ws.nextMessage(4000);
      assert.deepEqual(new Set([refreshEvt1.type, refreshEvt2.type]), new Set(['quota.updated', 'state.sync']));

      // Start active turn -> POST /auth/refresh returns 409 turn_active
      ws.sendJson({ type: 'session.new' });
      await ws.nextMessage(); // state.sync
      ws.sendJson({ type: 'session.prompt', sessionId: 'sess-created', prompt: 'NEED_PERMISSION' });
      const permEvt = await ws.nextMessage();
      assert.equal(permEvt.type, 'permission.request');

      const busyRefresh = await httpRequest({
        port,
        method: 'POST',
        urlPath: '/auth/refresh',
        headers: { ...authHeaders, 'Content-Type': 'application/json' },
        body: '{}',
      });
      assert.equal(busyRefresh.statusCode, 409);
      assert.deepEqual(busyRefresh.json, { ok: false, error: 'turn_active' });

      // Token change during active turn defers acpClient.sleep('auth_changed') until turn .finally()
      const sleepsDuringBusyBefore = sleepEvents.length;
      fs.writeFileSync(oauthTokenPath, 'secret-account-c-token-while-busy', 'utf8');
      const busyEvt1 = await ws.nextMessage(4000);
      const busyEvt2 = await ws.nextMessage(4000);
      assert.deepEqual(new Set([busyEvt1.type, busyEvt2.type]), new Set(['quota.updated', 'state.sync']));
      assert.equal(sleepEvents.length, sleepsDuringBusyBefore);

      // Complete active turn -> pendingAuthReset sleeps ACP cleanly in .finally()
      ws.sendJson({ type: 'permission.respond', requestId: permEvt.requestId, decision: 'approve_once' });
      const finishEvts = [await ws.nextMessage(), await ws.nextMessage()];
      assert.deepEqual(finishEvts.map((e) => e.type), ['tool.result', 'turn.done']);
      await new Promise((r) => setTimeout(r, 120));
      assert.equal(sleepEvents.length, sleepsDuringBusyBefore + 1);
      assert.equal(sleepEvents[sleepEvents.length - 1].reason, 'auth_changed');
      assert.equal(acpClient.getStatus().running, false);

      // Subsequent request transparently respawns ACP
      const postTurnHealth = await httpRequest({ port, urlPath: '/health', headers: authHeaders });
      assert.equal(postTurnHealth.statusCode, 200);
      assert.equal(acpClient.getStatus().spawnCount, 4);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('defers auth_changed sleep while non-prompt RPC is in flight and drains once idle', async () => {
    const agyHome = path.join(env.tmpDir, 'agy-oauth-inflight-rpc');
    fs.mkdirSync(agyHome, { recursive: true });
    const oauthTokenPath = path.join(agyHome, 'antigravity-oauth-token');
    fs.writeFileSync(oauthTokenPath, 'secret-token-1', 'utf8');

    const sleepReasons = [];
    let notifyResumeStarted;
    const resumeStarted = new Promise((resolve) => {
      notifyResumeStarted = resolve;
    });
    let releaseResume;
    const resumeBlocked = new Promise((resolve) => {
      releaseResume = resolve;
    });
    let pendingRequestCount = 0;

    const stubAcp = new EventEmitter();
    stubAcp.running = true;
    stubAcp.getStatus = () => ({
      running: stubAcp.running,
      initialized: stubAcp.running,
      sleeping: !stubAcp.running,
      closed: false,
      agentInfo: { version: '1.5.18' },
      pendingRequestCount,
      pendingPermissionCount: 0,
    });
    stubAcp.getPendingPermissions = () => [];
    stubAcp.ensureStarted = async () => {
      stubAcp.running = true;
      return { agentInfo: { version: '1.5.18' }, protocolVersion: 1 };
    };
    stubAcp.sessionList = async () => ({
      sessions: [{ sessionId: 'sess-rpc', cwd: '/tmp', title: 'RPC' }],
    });
    stubAcp.sessionResume = async (params) => {
      pendingRequestCount += 1;
      notifyResumeStarted();
      try {
        await resumeBlocked;
        return { sessionId: params.sessionId, configOptions: [] };
      } finally {
        pendingRequestCount -= 1;
      }
    };
    stubAcp.sleep = async (reason) => {
      sleepReasons.push(reason);
      stubAcp.running = false;
    };
    stubAcp.close = async () => {};

    const token = generateSessionToken();
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      agyHomeDir: agyHome,
      acpClient: stubAcp,
      watchExternal: true,
      externalWatchIntervalMs: 60,
      externalWatchCooldownMs: 0,
      fetchQuotaFn: async () => 'Gemini Models\tFive Hour Limit Remaining\t99%\t2026-11-27T12:00:00Z\n',
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      ws.sendJson({ type: 'session.resume', sessionId: 'sess-rpc' });
      await resumeStarted;

      // Token switches while session.resume is still awaiting ACP response
      fs.writeFileSync(oauthTokenPath, 'secret-token-2-updated', 'utf8');
      await new Promise((r) => setTimeout(r, 220));
      assert.equal(sleepReasons.length, 0);

      // Complete session.resume -> no error frame emitted
      releaseResume();
      const seenTypes = [];
      let sawError = false;
      for (let i = 0; i < 6; i += 1) {
        const msg = await ws.nextMessage(2000);
        seenTypes.push(msg.type);
        if (msg.type === 'error') sawError = true;
        if (seenTypes.includes('turn.done')) break;
      }
      assert.equal(sawError, false);
      assert.ok(seenTypes.includes('turn.done'));

      // Next poll drains the deferred auth_changed sleep cleanly once idle
      const deadline = Date.now() + 2000;
      while (!sleepReasons.includes('auth_changed') && Date.now() < deadline) {
        await new Promise((r) => setTimeout(r, 40));
      }
      assert.deepEqual(sleepReasons, ['auth_changed']);
      ws.close();
    } finally {
      await bridge.stop();
    }
  });
});
