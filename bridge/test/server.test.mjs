import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';

import { AcpClient } from '../src/acp-client.mjs';
import { AuthManager, extractOAuthUrl } from '../src/auth.mjs';
import {
  assertLoopbackHost,
  createBridgeServer,
  formatToolOutput,
  formatUnifiedDiff,
  generateSessionToken,
  normalizeEventForWs,
  writeTokenFile,
} from '../src/server.mjs';

const MOCK_ACP_SCRIPT = `
import readline from 'node:readline';

const rl = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
const send = (obj) => process.stdout.write(JSON.stringify(obj) + '\\n');
let pendingPrompt = null;

rl.on('line', (line) => {
  if (!line.trim()) return;
  let msg;
  try { msg = JSON.parse(line); } catch { return; }

  if (msg.id !== undefined && msg.method === undefined) {
    if (pendingPrompt && pendingPrompt.permId === msg.id) {
      const { promptRpcId, sessionId } = pendingPrompt;
      pendingPrompt = null;
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId,
          update: {
            sessionUpdate: 'tool_call_update',
            toolCallId: 'tc-perm',
            title: 'Run command',
            kind: 'run_command',
            status: 'completed',
            rawOutput: { stdout: 'tests passed', stderr: '' },
          },
        },
      });
      send({
        jsonrpc: '2.0',
        id: promptRpcId,
        result: { stopReason: 'end_turn' },
      });
    }
    return;
  }

  switch (msg.method) {
    case 'initialize':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          protocolVersion: 1,
          agentInfo: { name: 'Mock ACP Server', version: '1.5.18' },
          agentCapabilities: { loadSession: true },
          authMethods: [{ id: 'oauth-personal', name: 'Log in with Google' }],
        },
      });
      break;

    case 'session/list':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          sessions: [
            {
              sessionId: 'sess-alpha',
              cwd: '/root/workspaces/AntiGravityX',
              title: 'Optical Bridge',
              updatedAt: '2026-11-26T15:00:00Z',
            },
          ],
        },
      });
      break;

    case 'session/new':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: { sessionId: 'sess-created', cwd: msg.params?.cwd ?? '/tmp' },
      });
      break;

    case 'session/load':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: { sessionId: msg.params?.sessionId, loaded: true },
      });
      break;

    case 'session/prompt': {
      const sid = msg.params?.sessionId ?? 'sess-created';
      const promptText = msg.params?.prompt?.[0]?.text ?? '';

      if (promptText.includes('NEED_PERMISSION')) {
        pendingPrompt = { promptRpcId: msg.id, permId: 'perm-42', sessionId: sid };
        send({
          jsonrpc: '2.0',
          id: 'perm-42',
          method: 'session/request_permission',
          params: {
            sessionId: sid,
            toolCall: {
              toolCallId: 'tc-perm',
              title: 'Run unit tests',
              kind: 'run_command',
              rawInput: { command: 'node --test' },
            },
            options: [
              { optionId: 'opt-once', name: 'Approve Once', kind: 'allow_once' },
              { optionId: 'opt-session', name: 'Approve Session', kind: 'allow_always' },
              { optionId: 'opt-deny', name: 'Deny', kind: 'reject_once' },
            ],
          },
        });
        break;
      }

      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'agent_thought_chunk',
            content: { type: 'text', text: 'Planning edits' },
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'agent_message_chunk',
            content: { type: 'text', text: 'Applying diff now' },
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'tool_call',
            toolCallId: 'call-edit-1',
            title: 'Update Main.kt',
            kind: 'edit_file',
            status: 'in_progress',
            rawInput: { path: 'Main.kt' },
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'tool_call_update',
            toolCallId: 'call-edit-1',
            title: 'Update Main.kt',
            kind: 'edit_file',
            status: 'completed',
            content: [{ type: 'diff', path: 'Main.kt', oldText: 'val x = 1', newText: 'val x = 2' }],
            rawOutput: { output: 'Updated Main.kt cleanly' },
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'usage_update',
            inputTokens: 10000,
            cacheReadTokens: 20000,
            outputTokens: 2000,
            maxTokens: 512000,
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'agy_v159_future_signal',
            extra: 123,
          },
        },
      });
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: { stopReason: 'end_turn' },
      });
      break;
    }

    default:
      send({
        jsonrpc: '2.0',
        id: msg.id,
        error: { code: -32601, message: 'Method not found' },
      });
  }
});
`;

const MOCK_AUTH_SCRIPT = `
process.stdout.write('Opening browser for Google sign-in...\\n');
process.stdout.write('Visit https://accounts.google.com/o/oauth2/v2/auth?client_id=mock-client&scope=openid\\n');
setTimeout(() => process.exit(0), 200);
`;

/**
 * Helper to make loopback HTTP requests.
 */
function httpRequest({ port, method = 'GET', urlPath, headers = {}, body = null }) {
  return new Promise((resolve, reject) => {
    const req = http.request(
      {
        host: '127.0.0.1',
        port,
        method,
        path: urlPath,
        headers,
      },
      (res) => {
        const chunks = [];
        res.on('data', (c) => chunks.push(c));
        res.on('end', () => {
          const text = Buffer.concat(chunks).toString('utf8');
          let json = null;
          try { json = JSON.parse(text); } catch { /* ignore */ }
          resolve({ statusCode: res.statusCode, headers: res.headers, text, json });
        });
      },
    );
    req.on('error', reject);
    if (body) req.write(body);
    req.end();
  });
}

/**
 * Minimal masked RFC 6455 test WebSocket client built on `node:net`.
 */
function connectTestWs({ port, pathWithQuery, headers = {} }) {
  return new Promise((resolve, reject) => {
    const key = crypto.randomBytes(16).toString('base64');
    const socket = net.createConnection({ host: '127.0.0.1', port }, () => {
      const headerLines = [
        `GET ${pathWithQuery} HTTP/1.1`,
        `Host: 127.0.0.1:${port}`,
        'Upgrade: websocket',
        'Connection: Upgrade',
        `Sec-WebSocket-Key: ${key}`,
        'Sec-WebSocket-Version: 13',
        ...Object.entries(headers).map(([k, v]) => `${k}: ${v}`),
        '',
        '',
      ];
      socket.write(headerLines.join('\r\n'));
    });

    let handshakeDone = false;
    let rawBuf = Buffer.alloc(0);
    const receivedMessages = [];
    const receivedPongs = [];
    const waiters = [];

    const flushWaiters = () => {
      while (waiters.length > 0 && receivedMessages.length > 0) {
        const w = waiters.shift();
        w.resolve(receivedMessages.shift());
      }
    };

    const parseServerFrames = () => {
      while (rawBuf.length >= 2) {
        const opcode = rawBuf[0] & 0x0f;
        let len = rawBuf[1] & 0x7f;
        let offset = 2;
        if (len === 126) {
          if (rawBuf.length < 4) return;
          len = rawBuf.readUInt16BE(2);
          offset = 4;
        } else if (len === 127) {
          if (rawBuf.length < 10) return;
          len = Number(rawBuf.readBigUInt64BE(2));
          offset = 10;
        }
        if (rawBuf.length < offset + len) return;
        const payload = rawBuf.subarray(offset, offset + len);
        rawBuf = rawBuf.subarray(offset + len);

        if (opcode === 0x1) {
          receivedMessages.push(JSON.parse(payload.toString('utf8')));
          flushWaiters();
        } else if (opcode === 0xA) {
          receivedPongs.push(payload.toString('utf8'));
        }
      }
    };

    const sendMaskedFrame = (opcode, payloadBuf) => {
      const mask = crypto.randomBytes(4);
      const len = payloadBuf.length;
      let header;
      if (len < 126) {
        header = Buffer.allocUnsafe(2);
        header[0] = 0x80 | opcode;
        header[1] = 0x80 | len;
      } else {
        header = Buffer.allocUnsafe(4);
        header[0] = 0x80 | opcode;
        header[1] = 0x80 | 126;
        header.writeUInt16BE(len, 2);
      }
      const masked = Buffer.allocUnsafe(len);
      for (let i = 0; i < len; i += 1) {
        masked[i] = payloadBuf[i] ^ mask[i & 3];
      }
      socket.write(Buffer.concat([header, mask, masked]));
    };

    socket.on('data', (chunk) => {
      rawBuf = Buffer.concat([rawBuf, chunk]);
      if (!handshakeDone) {
        const idx = rawBuf.indexOf('\r\n\r\n');
        if (idx === -1) return;
        const headText = rawBuf.subarray(0, idx).toString('utf8');
        rawBuf = rawBuf.subarray(idx + 4);
        const statusLine = headText.split('\r\n')[0];
        const statusCode = Number(statusLine.split(' ')[1]);
        handshakeDone = true;

        if (statusCode !== 101) {
          socket.destroy();
          resolve({ statusCode });
          return;
        }

        parseServerFrames();
        resolve({
          statusCode: 101,
          socket,
          receivedPongs,
          sendJson(obj) {
            sendMaskedFrame(0x1, Buffer.from(JSON.stringify(obj), 'utf8'));
          },
          sendPing(text) {
            sendMaskedFrame(0x9, Buffer.from(text, 'utf8'));
          },
          nextMessage(timeoutMs = 3000) {
            if (receivedMessages.length > 0) {
              return Promise.resolve(receivedMessages.shift());
            }
            return new Promise((res, rej) => {
              const timer = setTimeout(() => rej(new Error('Timed out waiting for WS message')), timeoutMs);
              waiters.push({
                resolve: (msg) => {
                  clearTimeout(timer);
                  res(msg);
                },
              });
            });
          },
          close() {
            sendMaskedFrame(0x8, Buffer.alloc(0));
            socket.end();
          },
        });
        return;
      }
      parseServerFrames();
    });

    socket.on('error', (err) => {
      if (!handshakeDone) reject(err);
    });
  });
}

let tmpDir;
let mockAcpPath;
let mockAuthPath;
let brainDir;

before(() => {
  tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'agx-server-test-'));
  mockAcpPath = path.join(tmpDir, 'mock-acp.mjs');
  mockAuthPath = path.join(tmpDir, 'mock-auth.mjs');
  brainDir = path.join(tmpDir, 'brain');
  fs.writeFileSync(mockAcpPath, MOCK_ACP_SCRIPT, 'utf8');
  fs.writeFileSync(mockAuthPath, MOCK_AUTH_SCRIPT, 'utf8');

  const convDir = path.join(brainDir, 'conv-sample');
  fs.mkdirSync(convDir, { recursive: true });
  fs.writeFileSync(
    path.join(convDir, 'transcript.jsonl'),
    JSON.stringify({
      type: 'PLANNER_RESPONSE',
      created_at: new Date().toISOString(),
      model: 'gemini-4-neon-high',
      input_tokens: 10000,
      cache_read_tokens: 30000,
      output_tokens: 2000,
    }) + '\n',
    'utf8',
  );
});

after(() => {
  if (tmpDir) {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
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
      args: [mockAuthPath],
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
});

describe('server.mjs security, HTTP routes, WS RFC 6455 framing, and 1:1 BridgeClient normalization', () => {
  test('enforces strict loopback host and 0600 token file permissions', () => {
    assert.equal(assertLoopbackHost('127.0.0.1'), '127.0.0.1');
    const wildcardHost = ['0', '0', '0', '0'].join('.');
    assert.throws(() => assertLoopbackHost(wildcardHost), /loopback/i);
    assert.throws(() => assertLoopbackHost('192.168.1.10'), /loopback/i);

    const token = generateSessionToken();
    assert.equal(token.length, 64);

    const tokenPath = path.join(tmpDir, 'secure', 'bridge.token');
    writeTokenFile(tokenPath, token);
    const stat = fs.statSync(tokenPath);
    assert.equal(stat.mode & 0o777, 0o600);
    assert.equal(fs.readFileSync(tokenPath, 'utf8').trim(), token);
  });

  test('normalizes tool.result rawOutput -> string and structured diff -> unified diff string', () => {
    const unified = formatUnifiedDiff({
      path: 'Main.kt',
      oldText: 'val a = 1',
      newText: 'val a = 2',
    });
    assert.equal(unified, '--- a/Main.kt\n+++ b/Main.kt\n-val a = 1\n+val a = 2');

    const outputStr = formatToolOutput({ stdout: 'ok Bearer secret_token_12345', stderr: '' }, null);
    assert.equal(outputStr.includes('secret_token_12345'), false);
    assert.ok(outputStr.includes('[REDACTED]'));

    const wsEvt = normalizeEventForWs({
      type: 'tool.result',
      sessionId: 's1',
      toolCallId: 'call-9',
      status: 'completed',
      rawOutput: { output: 'Done' },
      diff: { path: 'App.kt', oldText: 'old', newText: 'new' },
    });
    assert.equal(wsEvt.type, 'tool.result');
    assert.equal(wsEvt.callId, 'call-9');
    assert.equal(wsEvt.output, 'Done');
    assert.equal(wsEvt.diff, '--- a/App.kt\n+++ b/App.kt\n-old\n+new');
    assert.equal(wsEvt.isError, false);
    assert.equal(wsEvt.status, 'completed');
  });

  test('serves authenticated HTTP routes (/health, /models, /stats, /auth/login) and rejects 401', async () => {
    const token = generateSessionToken();
    const tokenPath = path.join(tmpDir, 'http-test.token');
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const authManager = new AuthManager({
      command: process.execPath,
      args: [mockAuthPath],
      urlTimeoutMs: 3000,
    });

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      tokenPath,
      brainDir,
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
      assert.equal(modelsRes.json.models[1].effort, 'medium');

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
    } finally {
      await bridge.stop();
      await acpClient.close();
      authManager.close();
    }
  });

  test('handles WebSocket upgrade auth, ping/pong, streaming events, and permission flow end-to-end', async () => {
    const token = generateSessionToken();
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient,
    });

    try {
      const { port } = await bridge.start();

      // Reject unauthorized WS upgrade
      const denied = await connectTestWs({ port, pathWithQuery: '/ws?token=wrong' });
      assert.equal(denied.statusCode, 401);

      // Connect with valid token query param
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      assert.equal(ws.statusCode, 101);

      // Immediate state.sync on connect
      const sync1 = await ws.nextMessage();
      assert.equal(sync1.type, 'state.sync');

      // Ping -> Pong verification (matches OkHttp 25s pingInterval)
      ws.sendPing('hb-1');
      await new Promise((r) => setTimeout(r, 40));
      assert.deepEqual(ws.receivedPongs, ['hb-1']);

      // session.list
      ws.sendJson({ type: 'session.list' });
      const listEvt = await ws.nextMessage();
      assert.equal(listEvt.type, 'session.list');
      assert.equal(listEvt.sessions.length, 1);
      assert.equal(listEvt.sessions[0].sessionId, 'sess-alpha');

      // session.new -> state.sync
      ws.sendJson({ type: 'session.new', modelId: 'gemini-4-neon-high', effort: 'high', mode: 'plan' });
      const sync2 = await ws.nextMessage();
      assert.equal(sync2.type, 'state.sync');
      assert.equal(sync2.sessionId, 'sess-created');
      assert.equal(sync2.effort, 'high');
      assert.equal(sync2.mode, 'plan');

      // session.prompt -> streaming normalized events
      ws.sendJson({ type: 'session.prompt', sessionId: 'sess-created', prompt: 'Apply edits' });
      const streamed = [];
      while (streamed.length < 7) {
        streamed.push(await ws.nextMessage());
      }
      assert.deepEqual(
        streamed.map((e) => e.type),
        ['thought.delta', 'text.delta', 'tool.call', 'tool.result', 'context.usage', 'unknown.event', 'turn.done'],
      );
      assert.equal(streamed[0].delta, 'Planning edits');
      assert.equal(streamed[1].delta, 'Applying diff now');
      assert.equal(streamed[2].callId, 'call-edit-1');
      assert.equal(streamed[2].status, 'running');
      assert.equal(streamed[3].callId, 'call-edit-1');
      assert.equal(streamed[3].output, 'Updated Main.kt cleanly');
      assert.equal(streamed[3].diff, '--- a/Main.kt\n+++ b/Main.kt\n-val x = 1\n+val x = 2');
      assert.equal(streamed[3].status, 'completed');
      assert.equal(streamed[4].totalTokens, 32_000);
      assert.equal(streamed[5].rawType, 'agy_v159_future_signal');
      assert.equal(typeof streamed[5].payload, 'string');
      assert.equal(streamed[6].stopReason, 'end_turn');

      // permission.request -> permission.respond round-trip
      ws.sendJson({ type: 'session.prompt', sessionId: 'sess-created', prompt: 'NEED_PERMISSION' });
      const permEvt = await ws.nextMessage();
      assert.equal(permEvt.type, 'permission.request');
      assert.equal(permEvt.requestId, 'perm-42');
      assert.equal(permEvt.toolName, 'run_command');
      assert.equal(permEvt.commandOrPath, 'node --test');
      assert.equal(permEvt.options.length, 3);
      assert.equal(permEvt.options[0].label, 'Approve Once');

      ws.sendJson({ type: 'permission.respond', requestId: 'perm-42', decision: 'approve_session' });
      const toolDone = await ws.nextMessage();
      assert.equal(toolDone.type, 'tool.result');
      assert.equal(toolDone.output, 'tests passed');
      const turnDone = await ws.nextMessage();
      assert.equal(turnDone.type, 'turn.done');

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });
});
