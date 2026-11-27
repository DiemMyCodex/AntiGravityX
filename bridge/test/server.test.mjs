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
  MAX_WS_PAYLOAD_BYTES,
  assertLoopbackHost,
  createBridgeServer,
  extractConfigFromOptions,
  formatToolOutput,
  formatUnifiedDiff,
  generateSessionToken,
  normalizeAcpMode,
  normalizeEventForWs,
  normalizePromptBlocks,
  parseUsageOutput,
  readOrchestratorSettings,
  redactLargeBase64,
  resolveAcpEffortValue,
  resolveAcpModelValue,
  resolveOrGenerateToken,
  writeOrchestratorSettings,
  writeTokenFile,
} from '../src/server.mjs';

const MOCK_ACP_SCRIPT = `
import readline from 'node:readline';

const rl = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
const send = (obj) => process.stdout.write(JSON.stringify(obj) + '\\n');
let pendingPrompt = null;
let currentAcpModel = 'gemini-4-neon';
const configLog = [];
const promptLog = [];

const defaultConfigOptions = (modelValue = currentAcpModel) => {
  const isOrch = String(modelValue || '').startsWith('gemini-pro-orchestrator');
  const isCarbon = modelValue === 'gemini-4-carbon';
  const opts = [
    {
      id: 'model',
      category: 'model',
      currentValue: modelValue,
      options: [
        { value: 'gemini-4-neon', name: 'Gemini 4 Neon' },
        { value: 'gemini-4-carbon', name: 'Gemini 4 Carbon' },
        { value: 'gemini-pro-orchestrator-neon', name: 'Orchestrator (Neon)' },
        { value: 'gemini-pro-orchestrator', name: 'Orchestrator (Carbon)' },
        { value: 'claude-opus-5-5', name: 'Claude Opus 5.5' },
      ],
    },
  ];
  if (!isOrch) {
    opts.push({
      id: 'thought_level',
      category: 'thought_level',
      currentValue: 'medium',
      options: isCarbon
        ? [
            { value: 'low', name: 'Low' },
            { value: 'medium', name: 'Medium' },
            { value: 'high', name: 'High' },
          ]
        : [
            { value: 'low', name: 'Low' },
            { value: 'medium', name: 'Medium' },
            { value: 'high', name: 'High' },
            { value: 'xhigh', name: 'XHigh' },
          ],
    });
  }
  opts.push({
    id: 'mode',
    category: 'mode',
    currentValue: 'default',
    options: [
      { value: 'default', name: 'Default' },
      { value: 'accept-edits', name: 'Accept Edits' },
      { value: 'plan', name: 'Plan' },
    ],
  });
  return opts;
};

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
            {
              sessionId: '11111111-2222-3333-4444-555555555555',
              cwd: '/root/workspaces/AntiGravityX',
              title: 'Original UUID Title',
              updatedAt: '2026-11-26T15:10:00Z',
            },
          ],
        },
      });
      break;

    case 'session/new':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          sessionId: 'sess-created',
          cwd: msg.params?.cwd ?? '/tmp',
          models: { currentModelId: 'gemini-4-neon-medium' },
          modes: { currentModeId: 'default' },
          configOptions: defaultConfigOptions(),
        },
      });
      break;

    case 'session/load':
    case 'session/resume': {
      const sid = msg.params?.sessionId;
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'user_message_chunk',
            content: { type: 'text', text: 'Previous user prompt' },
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
            content: { type: 'text', text: 'Previous assistant reply' },
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'available_commands_update',
            availableCommands: [
              { name: '/plan', description: 'Plan work', input: { hint: '<task>' } },
              { name: 'compact', description: 'Compact context' },
            ],
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'session_info_update',
            title: 'Loaded Session Title',
            updatedAt: '2026-11-26T16:10:00Z',
          },
        },
      });
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          sessionId: sid,
          loaded: true,
          models: { currentModelId: 'claude-opus-5-5-high' },
          modes: { currentModeId: 'accept-edits' },
          configOptions: [
            {
              id: 'model',
              category: 'model',
              currentValue: 'claude-opus-5-5',
              options: [
                { value: 'gemini-4-neon', name: 'Gemini 4 Neon' },
                { value: 'claude-opus-5-5', name: 'Claude Opus 5.5' },
              ],
            },
            {
              id: 'thought_level',
              category: 'thought_level',
              currentValue: 'high',
              options: [
                { value: 'low', name: 'Low' },
                { value: 'medium', name: 'Medium' },
                { value: 'high', name: 'High' },
                { value: 'xhigh', name: 'XHigh' },
              ],
            },
            {
              id: 'mode',
              category: 'mode',
              currentValue: 'accept-edits',
              options: [
                { value: 'default', name: 'Default' },
                { value: 'accept-edits', name: 'Accept Edits' },
                { value: 'plan', name: 'Plan' },
              ],
            },
          ],
        },
      });
      break;
    }

    case 'session/set_config_option': {
      configLog.push(msg.params);
      if (msg.params?.value === 'reject-invalid') {
        send({
          jsonrpc: '2.0',
          id: msg.id,
          error: { code: -32602, message: 'Invalid option value' },
        });
        break;
      }
      if (msg.params?.value === 'reject-unimpl') {
        send({
          jsonrpc: '2.0',
          id: msg.id,
          error: { code: -32601, message: 'Config option unsupported' },
        });
        break;
      }
      if (msg.params?.configId === 'model' && msg.params?.value) {
        currentAcpModel = String(msg.params.value);
      }
      if (msg.params?.configId === 'thought_level' && currentAcpModel.startsWith('gemini-pro-orchestrator')) {
        send({
          jsonrpc: '2.0',
          id: msg.id,
          error: { code: -32602, message: 'Thinking level "' + msg.params?.value + '" is not offered for model "Orchestrator (Neon)"' },
        });
        break;
      }
      if (msg.params?.configId === 'model' && msg.params?.value === 'emit-midbatch-bounce') {
        send({
          jsonrpc: '2.0',
          method: 'session/update',
          params: {
            sessionId: msg.params?.sessionId ?? 'sess-created',
            update: {
              sessionUpdate: 'config_option_update',
              configOptions: [
                { id: 'model', currentValue: 'emit-midbatch-bounce' },
                { id: 'thought_level', currentValue: 'medium' },
                { id: 'mode', currentValue: 'default' },
              ],
            },
          },
        });
      }
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          configOptions: defaultConfigOptions(currentAcpModel).map((opt) =>
            opt.id === msg.params?.configId ? { ...opt, currentValue: msg.params?.value } : opt,
          ),
        },
      });
      break;
    }

    case 'debug/get_logs':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: { configLog, promptLog },
      });
      break;

    case 'session/prompt': {
      promptLog.push(msg.params);
      const sid = msg.params?.sessionId ?? 'sess-created';
      const promptText = Array.isArray(msg.params?.prompt)
        ? (msg.params.prompt.find((b) => b && b.type === 'text')?.text ?? '')
        : String(msg.params?.prompt ?? '');

      if (promptText.includes('EMIT_LIVE_V2_UPDATES')) {
        send({
          jsonrpc: '2.0',
          method: 'session/update',
          params: {
            sessionId: sid,
            update: {
              sessionUpdate: 'config_option_update',
              configOptions: [
                { id: 'model', currentValue: 'claude-opus-5-5' },
                { id: 'thought_level', currentValue: 'xhigh' },
                { id: 'mode', currentValue: 'accept-edits' },
              ],
            },
          },
        });
        send({
          jsonrpc: '2.0',
          method: 'session/update',
          params: {
            sessionId: sid,
            update: {
              sessionUpdate: 'current_mode_update',
              currentModeId: 'plan',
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

const MOCK_INTERACTIVE_AUTH_SCRIPT = `
import readline from 'node:readline';
process.stdout.write('Open this link in a browser to log in with Google:\\n');
process.stdout.write('  https://accounts.google.com/o/oauth2/auth?client_id=mock&scope=openid\\n');
process.stdout.write('Then paste the authorization code:\\n');
const rl = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
rl.once('line', (line) => {
  const code = String(line || '').trim();
  if (code === '4/valid-mock-code' || code.includes('code=valid-mock-code')) {
    process.stdout.write('Successfully logged in!\\n');
    process.exit(0);
  }
  process.stderr.write('invalid authorization code\\n');
  process.exit(1);
});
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
      } else if (len < 65536) {
        header = Buffer.allocUnsafe(4);
        header[0] = 0x80 | opcode;
        header[1] = 0x80 | 126;
        header.writeUInt16BE(len, 2);
      } else {
        header = Buffer.allocUnsafe(10);
        header[0] = 0x80 | opcode;
        header[1] = 0x80 | 127;
        header.writeBigUInt64BE(BigInt(len), 2);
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
let mockInteractiveAuthPath;
let brainDir;

before(() => {
  tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'agx-server-test-'));
  mockAcpPath = path.join(tmpDir, 'mock-acp.mjs');
  mockAuthPath = path.join(tmpDir, 'mock-auth.mjs');
  mockInteractiveAuthPath = path.join(tmpDir, 'mock-interactive-auth.mjs');
  brainDir = path.join(tmpDir, 'brain');
  fs.writeFileSync(mockAcpPath, MOCK_ACP_SCRIPT, 'utf8');
  fs.writeFileSync(mockAuthPath, MOCK_AUTH_SCRIPT, 'utf8');
  fs.writeFileSync(mockInteractiveAuthPath, MOCK_INTERACTIVE_AUTH_SCRIPT, 'utf8');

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

  test('AuthManager.submitCode writes authorization code to stdin and resolves completion status', async () => {
    const auth = new AuthManager({
      command: process.execPath,
      args: [mockInteractiveAuthPath],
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

  test('POST /auth/code completes interactive OAuth flow end-to-end', async () => {
    const token = generateSessionToken();
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const authManager = new AuthManager({
      command: process.execPath,
      args: [mockInteractiveAuthPath],
      urlTimeoutMs: 3000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      brainDir,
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
      assert.equal(listEvt.sessions.length, 2);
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

  test('normalizes v2 ACP events and resolves config helpers accurately', () => {
    assert.equal(normalizeAcpMode('accept_edits'), 'accept-edits');
    assert.equal(normalizeAcpMode('acceptedits'), 'accept-edits');
    assert.equal(normalizeAcpMode('plan'), 'plan');
    assert.equal(normalizeAcpMode(''), 'default');

    const cfgOpts = [
      { id: 'model', currentValue: 'gemini-4-neon', options: [{ value: 'gemini-4-neon' }, { value: 'claude-opus-5-5' }] },
      { id: 'thought_level', currentValue: 'medium', options: [{ value: 'low' }, { value: 'medium' }, { value: 'high' }, { value: 'xhigh' }] },
      { id: 'mode', currentValue: 'accept_edits', options: [{ value: 'default' }, { value: 'accept-edits' }] },
    ];
    assert.equal(resolveAcpModelValue('gemini-4-neon-high', cfgOpts), 'gemini-4-neon');
    assert.equal(resolveAcpModelValue('claude-opus-5-5-xhigh', cfgOpts), 'claude-opus-5-5');
    assert.equal(resolveAcpEffortValue('max', cfgOpts), 'xhigh');
    assert.equal(resolveAcpEffortValue('high', cfgOpts), 'high');
    assert.deepEqual(extractConfigFromOptions(cfgOpts), {
      modelId: 'gemini-4-neon',
      effort: 'medium',
      mode: 'accept-edits',
    });

    const userEvt = normalizeEventForWs({ type: 'user.delta', sessionId: 's1', text: 'hello' }, { messageId: 'm1' });
    assert.deepEqual(userEvt, { type: 'user.delta', sessionId: 's1', messageId: 'm1', delta: 'hello' });

    const cmdEvt = normalizeEventForWs({
      type: 'commands.updated',
      sessionId: 's1',
      commands: [{ name: '/plan', description: 'Plan', inputHint: '<goal>' }],
    });
    assert.deepEqual(cmdEvt, {
      type: 'commands.updated',
      sessionId: 's1',
      commands: [{ name: 'plan', description: 'Plan', inputHint: '<goal>' }],
    });

    const infoEvt = normalizeEventForWs({
      type: 'session.info',
      sessionId: 's1',
      title: 'My Chat',
      updatedAt: '2026-11-26T16:00:00Z',
    });
    assert.deepEqual(infoEvt, {
      type: 'session.info',
      sessionId: 's1',
      title: 'My Chat',
      updatedAt: '2026-11-26T16:00:00Z',
    });

    const cfgEvt = normalizeEventForWs({
      type: 'config.updated',
      sessionId: 's1',
      configOptions: cfgOpts,
    });
    assert.equal(cfgEvt.type, 'config.updated');
    assert.equal(cfgEvt.modelId, 'gemini-4-neon');
    assert.equal(cfgEvt.effort, 'medium');
    assert.equal(cfgEvt.mode, 'accept-edits');

    const modeEvt = normalizeEventForWs({
      type: 'mode.updated',
      sessionId: 's1',
      modeId: 'accept_edits',
    });
    assert.deepEqual(modeEvt, {
      type: 'mode.updated',
      sessionId: 's1',
      mode: 'accept-edits',
      modeId: 'accept-edits',
    });

    // Raw ACP sessionUpdate names must never fall into unknown.event
    for (const rawType of [
      'user_message_chunk',
      'available_commands_update',
      'session_info_update',
      'config_option_update',
      'current_mode_update',
    ]) {
      const normalized = normalizeEventForWs({ type: rawType, sessionId: 's1' });
      assert.notEqual(normalized.type, 'unknown.event');
    }
  });

  test('applies session.config via session/set_config_option, emits config_warning on -32601/-32602, and keeps session.prompt clean', async () => {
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
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      // Create session -> captures models.currentModelId, modes.currentModeId, configOptions
      ws.sendJson({ type: 'session.new' });
      const syncNew = await ws.nextMessage();
      assert.equal(syncNew.type, 'state.sync');
      assert.equal(syncNew.sessionId, 'sess-created');
      assert.equal(syncNew.modelId, 'gemini-4-neon-medium');
      assert.equal(syncNew.effort, 'medium');
      assert.equal(syncNew.mode, 'default');
      assert.deepEqual(syncNew.commands, []);

      // session.config maps model -> base id, max -> xhigh, accept_edits -> accept-edits
      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'claude-opus-5-5-high',
        effort: 'max',
        mode: 'accept_edits',
      });
      const syncCfg = await ws.nextMessage();
      assert.equal(syncCfg.type, 'state.sync');
      assert.equal(syncCfg.modelId, 'claude-opus-5-5-high');
      assert.equal(syncCfg.mode, 'accept-edits');

      // session.config with invalid (-32602) and unsupported (-32601) values emits config_warning without breaking chat
      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'reject-invalid',
        effort: 'reject-unimpl',
        mode: 'plan',
      });
      const warn1 = await ws.nextMessage();
      const warn2 = await ws.nextMessage();
      const syncAfterWarn = await ws.nextMessage();
      assert.equal(warn1.type, 'error');
      assert.equal(warn1.code, 'config_warning');
      assert.equal(warn1.recoverable, true);
      assert.equal(warn2.type, 'error');
      assert.equal(warn2.code, 'config_warning');
      assert.equal(warn2.recoverable, true);
      assert.equal(syncAfterWarn.type, 'state.sync');
      assert.equal(syncAfterWarn.mode, 'plan');

      // session.prompt with unchanged mode='plan' should NOT resend mode; only changed modelId triggers set_config_option
      ws.sendJson({
        type: 'session.prompt',
        sessionId: 'sess-created',
        prompt: 'EMIT_LIVE_V2_UPDATES',
        modelId: 'gemini-4-neon-high',
        mode: 'plan',
      });
      const liveEvts = [];
      while (liveEvts.length < 3) {
        liveEvts.push(await ws.nextMessage());
      }
      assert.deepEqual(
        liveEvts.map((e) => e.type),
        ['config.updated', 'mode.updated', 'turn.done'],
      );
      assert.equal(liveEvts[0].modelId, 'claude-opus-5-5');
      assert.equal(liveEvts[0].effort, 'xhigh');
      assert.equal(liveEvts[1].mode, 'plan');
      assert.equal(bridge.getBridgeState().modelId, 'claude-opus-5-5');
      assert.equal(bridge.getBridgeState().effort, 'xhigh');
      assert.equal(bridge.getBridgeState().mode, 'plan');

      // Verify exact ACP RPC logs: session/prompt receives ONLY { sessionId, prompt }
      const logs = await acpClient.sendRequest('debug/get_logs', {});
      assert.deepEqual(logs.configLog.slice(0, 3), [
        { sessionId: 'sess-created', configId: 'model', value: 'claude-opus-5-5' },
        { sessionId: 'sess-created', configId: 'thought_level', value: 'xhigh' },
        { sessionId: 'sess-created', configId: 'mode', value: 'accept-edits' },
      ]);
      // From the prompt call, mode='plan' was unchanged so only model='gemini-4-neon' was sent
      const lastConfigOp = logs.configLog[logs.configLog.length - 1];
      assert.deepEqual(lastConfigOp, {
        sessionId: 'sess-created',
        configId: 'model',
        value: 'gemini-4-neon',
      });
      assert.equal(logs.promptLog.length, 1);
      assert.deepEqual(Object.keys(logs.promptLog[0]).sort(), ['prompt', 'sessionId']);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('session.load and session.resume replay history, update state, and always broadcast turn.done(session_loaded) + state.sync', async () => {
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
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      // Prime session list so session.info updates matching session title
      ws.sendJson({ type: 'session.list' });
      await ws.nextMessage();

      for (const cmdType of ['session.load', 'session.resume']) {
        ws.sendJson({ type: cmdType, sessionId: 'sess-alpha' });
        const evts = [];
        while (evts.length < 6) {
          evts.push(await ws.nextMessage());
        }
        assert.deepEqual(
          evts.map((e) => e.type),
          ['user.delta', 'text.delta', 'commands.updated', 'session.info', 'turn.done', 'state.sync'],
        );
        assert.equal(evts[0].delta, 'Previous user prompt');
        assert.equal(evts[1].delta, 'Previous assistant reply');
        assert.equal(evts[2].commands.length, 2);
        assert.equal(evts[2].commands[0].name, 'plan');
        assert.equal(evts[3].title, 'Loaded Session Title');
        assert.equal(evts[4].stopReason, 'session_loaded');
        assert.equal(evts[4].sessionId, 'sess-alpha');
        assert.equal(evts[5].sessionId, 'sess-alpha');
        assert.equal(evts[5].modelId, 'claude-opus-5-5-high');
        assert.equal(evts[5].effort, 'high');
        assert.equal(evts[5].mode, 'accept-edits');
        assert.equal(evts[5].commands.length, 2);
        assert.equal(evts[5].sessions.find((s) => s.sessionId === 'sess-alpha').title, 'Loaded Session Title');
      }

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('session.rename and session.delete persist 0600 meta, update agyHomeDir safely, and overlay/filter session.list & /health', async () => {
    const token = generateSessionToken();
    const metaPath = path.join(tmpDir, 'meta', 'session-meta.json');
    const agyHomeDir = path.join(tmpDir, 'agy-home');
    const uuidId = '11111111-2222-3333-4444-555555555555';

    // Seed fake agy home artifacts for uuidId
    fs.mkdirSync(path.join(agyHomeDir, 'conversations'), { recursive: true });
    fs.mkdirSync(path.join(agyHomeDir, 'annotations'), { recursive: true });
    fs.mkdirSync(path.join(agyHomeDir, 'brain', uuidId), { recursive: true });
    fs.writeFileSync(path.join(agyHomeDir, 'conversations', `${uuidId}.db`), 'sqlite-placeholder', 'utf8');
    fs.writeFileSync(path.join(agyHomeDir, 'annotations', `${uuidId}.pbtxt`), 'title:"Old Title"\n', 'utf8');
    fs.writeFileSync(path.join(agyHomeDir, 'brain', uuidId, 'notes.txt'), 'artifact', 'utf8');

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      metaPath,
      agyHomeDir,
      acpClient,
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      // Load session list first
      ws.sendJson({ type: 'session.list' });
      const initialList = await ws.nextMessage();
      assert.equal(initialList.sessions.length, 2);

      // Invalid traversal sessionId rejected
      ws.sendJson({ type: 'session.delete', sessionId: '../etc/passwd' });
      const badErr = await ws.nextMessage();
      assert.equal(badErr.type, 'error');
      assert.equal(badErr.code, 'invalid_session_id');

      // Rename UUID session (with quotes & newline to verify escaping)
      ws.sendJson({
        type: 'session.rename',
        sessionId: uuidId,
        title: 'Renamed "Optical"\nSession',
      });
      const renameInfo = await ws.nextMessage();
      const renameList = await ws.nextMessage();
      assert.equal(renameInfo.type, 'session.info');
      assert.equal(renameInfo.sessionId, uuidId);
      assert.equal(renameInfo.title, 'Renamed "Optical"\nSession');
      assert.equal(renameList.type, 'session.list');
      assert.equal(renameList.sessions.find((s) => s.sessionId === uuidId).title, 'Renamed "Optical"\nSession');

      // Verify 0600 meta file + escaped pbtxt
      const metaStat = fs.statSync(metaPath);
      assert.equal(metaStat.mode & 0o777, 0o600);
      const pbtxt = fs.readFileSync(path.join(agyHomeDir, 'annotations', `${uuidId}.pbtxt`), 'utf8');
      assert.equal(pbtxt, 'title:"Renamed \\"Optical\\" Session"\n');

      // Rename non-UUID session (persisted in meta, no pbtxt created)
      ws.sendJson({ type: 'session.rename', sessionId: 'sess-alpha', title: 'Alpha Custom' });
      await ws.nextMessage(); // session.info
      await ws.nextMessage(); // session.list
      assert.equal(fs.existsSync(path.join(agyHomeDir, 'annotations', 'sess-alpha.pbtxt')), false);

      // Verify session.list overlays renamed titles
      ws.sendJson({ type: 'session.list' });
      const overlaidList = await ws.nextMessage();
      assert.equal(overlaidList.sessions.find((s) => s.sessionId === 'sess-alpha').title, 'Alpha Custom');
      assert.equal(overlaidList.sessions.find((s) => s.sessionId === uuidId).title, 'Renamed "Optical"\nSession');

      // Activate uuidId then delete it -> clears active sessionId + removes fs files + broadcasts list & state.sync
      ws.sendJson({ type: 'session.load', sessionId: uuidId });
      for (let i = 0; i < 6; i += 1) await ws.nextMessage();
      assert.equal(bridge.getBridgeState().sessionId, uuidId);

      ws.sendJson({ type: 'session.delete', sessionId: uuidId });
      const delList = await ws.nextMessage();
      const delSync = await ws.nextMessage();
      assert.equal(delList.type, 'session.list');
      assert.equal(delList.sessions.length, 1);
      assert.equal(delList.sessions[0].sessionId, 'sess-alpha');
      assert.equal(delSync.type, 'state.sync');
      assert.equal(delSync.sessionId, null);

      // Verify filesystem artifacts for uuidId were safely deleted
      assert.equal(fs.existsSync(path.join(agyHomeDir, 'conversations', `${uuidId}.db`)), false);
      assert.equal(fs.existsSync(path.join(agyHomeDir, 'annotations', `${uuidId}.pbtxt`)), false);
      assert.equal(fs.existsSync(path.join(agyHomeDir, 'brain', uuidId)), false);

      // Verify probeHealth (/health) overlays renamed titles and filters deletedIds
      const health = await httpRequest({ port, urlPath: '/health', headers: { 'X-AGX-Token': token } });
      assert.equal(health.statusCode, 200);
      assert.equal(bridge.getBridgeState().sessions.length, 1);
      assert.equal(bridge.getBridgeState().sessions[0].sessionId, 'sess-alpha');
      assert.equal(bridge.getBridgeState().sessions[0].title, 'Alpha Custom');

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('validates multi-image session.prompt blocks, raises MAX_WS_PAYLOAD_BYTES to 24MB, and redacts base64 from events', async () => {
    assert.equal(MAX_WS_PAYLOAD_BYTES, 24 * 1024 * 1024);

    // Unit checks for normalizePromptBlocks and redactLargeBase64
    const validMulti = normalizePromptBlocks([
      { type: 'image', data: 'AQIDBA==', mimeType: 'IMAGE/JPEG' },
      { type: 'image', data: 'iVBORw0KGgo=', mimeType: 'image/png' },
      { type: 'text', text: 'Compare these two screenshots' },
    ]);
    assert.equal(validMulti.ok, true);
    assert.equal(validMulti.blocks.length, 3);
    assert.equal(validMulti.blocks[0].mimeType, 'image/jpeg');
    assert.equal(validMulti.blocks[1].mimeType, 'image/png');
    assert.equal(validMulti.blocks[2].text, 'Compare these two screenshots');

    assert.equal(normalizePromptBlocks([]).ok, false);
    assert.equal(normalizePromptBlocks([{ type: 'audio', data: 'abc' }]).ok, false);
    assert.equal(normalizePromptBlocks([{ type: 'image', data: 'AQID', mimeType: 'text/html' }]).ok, false);
    assert.equal(normalizePromptBlocks([{ type: 'image', data: 'not!valid*base64', mimeType: 'image/png' }]).ok, false);
    assert.equal(normalizePromptBlocks([{ type: 'image', data: '', mimeType: 'image/png' }]).ok, false);

    const hugeFakeBase64 = 'A'.repeat(2048);
    const sanitizedUnknown = normalizeEventForWs({
      type: 'unknown.event',
      rawType: 'debug_dump',
      payload: { type: 'image', mimeType: 'image/jpeg', data: hugeFakeBase64 },
    });
    assert.equal(sanitizedUnknown.type, 'unknown.event');
    assert.equal(sanitizedUnknown.payload.includes(hugeFakeBase64), false);
    assert.equal(sanitizedUnknown.payload.includes('[BASE64_OMITTED]'), true);
    assert.equal(redactLargeBase64(`data:image/jpeg;base64,${hugeFakeBase64}`).includes('[BASE64_OMITTED]'), true);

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
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      ws.sendJson({ type: 'session.new' });
      await ws.nextMessage(); // state.sync

      // Reject malformed prompt array cleanly without invoking ACP
      ws.sendJson({
        type: 'session.prompt',
        sessionId: 'sess-created',
        prompt: [{ type: 'image', data: 'bad!base64', mimeType: 'image/jpeg' }],
      });
      const invalidErr = await ws.nextMessage();
      assert.equal(invalidErr.type, 'error');
      assert.equal(invalidErr.code, 'invalid_prompt');
      assert.equal(invalidErr.recoverable, true);

      // Multi-image WS payload > 4MB (verifies 16MB MAX_WS_PAYLOAD_BYTES frame limit)
      const largeValidBase64 = 'QUJD'.repeat(1_200_000); // ~4.8 MB valid base64 chars
      ws.sendJson({
        type: 'session.prompt',
        sessionId: 'sess-created',
        prompt: [
          { type: 'image', data: largeValidBase64, mimeType: 'image/jpeg' },
          { type: 'image', data: 'AQIDBA==', mimeType: 'image/png' },
          { type: 'text', text: 'Inspect both UI frames' },
        ],
      });

      const streamed = [];
      while (streamed.length < 7) {
        streamed.push(await ws.nextMessage());
      }
      assert.equal(streamed[6].type, 'turn.done');

      const logs = await acpClient.sendRequest('debug/get_logs', {});
      assert.equal(logs.promptLog.length, 1);
      assert.equal(logs.promptLog[0].prompt.length, 3);
      assert.equal(logs.promptLog[0].prompt[0].type, 'image');
      assert.equal(logs.promptLog[0].prompt[0].mimeType, 'image/jpeg');
      assert.equal(logs.promptLog[0].prompt[0].data.length, largeValidBase64.length);
      assert.equal(logs.promptLog[0].prompt[1].type, 'image');
      assert.equal(logs.promptLog[0].prompt[1].mimeType, 'image/png');
      assert.equal(logs.promptLog[0].prompt[2].type, 'text');
      assert.equal(logs.promptLog[0].prompt[2].text, 'Inspect both UI frames');

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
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
      args: [mockAcpPath],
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
    const tokenPath = path.join(tmpDir, 'persist', 'bridge.token');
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
    const agyHome = path.join(tmpDir, 'agy-orch-home');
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
      args: [mockAcpPath],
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

  test('syncs newly created sessions immediately and tails external CLI transcript updates live', async () => {
    const agyHome = path.join(tmpDir, 'agy-live-sync');
    const logsDir = path.join(agyHome, 'brain', 'sess-created', '.system_generated', 'logs');
    fs.mkdirSync(logsDir, { recursive: true });
    const transcriptPath = path.join(logsDir, 'transcript.jsonl');

    // Seed an initial turn that should already be marked seen on session.new/load
    fs.writeFileSync(
      transcriptPath,
      `${JSON.stringify({
        step_index: 0,
        source: 'USER_EXPLICIT',
        type: 'USER_INPUT',
        status: 'DONE',
        content: '<USER_REQUEST>\ninitial prompt\n</USER_REQUEST>',
      })}\n`,
      'utf8',
    );

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token: 'live-sync-token-1234',
      agyHomeDir: agyHome,
      acpClient,
      watchExternal: true,
      externalWatchIntervalMs: 120,
      externalWatchCooldownMs: 20,
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: '/ws?token=live-sync-token-1234' });
      await ws.nextMessage(); // initial state.sync

      // Creating a new chat immediately surfaces the session in state.sync.sessions and session.list
      ws.sendJson({ type: 'session.new' });
      const syncNew = await ws.nextMessage();
      assert.equal(syncNew.type, 'state.sync');
      assert.equal(syncNew.sessionId, 'sess-created');
      assert.ok(syncNew.sessions.some((s) => s.sessionId === 'sess-created'));

      ws.sendJson({ type: 'session.list' });
      const listAfterNew = await ws.nextMessage();
      assert.equal(listAfterNew.type, 'session.list');
      assert.ok(listAfterNew.sessions.some((s) => s.sessionId === 'sess-created'));

      // Append an external CLI turn (user -> thought + tool -> tool output -> final text)
      fs.appendFileSync(
        transcriptPath,
        [
          JSON.stringify({
            step_index: 1,
            source: 'USER_EXPLICIT',
            type: 'USER_INPUT',
            status: 'DONE',
            content: '<USER_REQUEST>\nhi from cli\n</USER_REQUEST>\n<ADDITIONAL_METADATA>\nignore\n</ADDITIONAL_METADATA>',
          }),
          JSON.stringify({
            step_index: 2,
            source: 'MODEL',
            type: 'PLANNER_RESPONSE',
            status: 'DONE',
            thinking: 'Checking workspace',
            tool_calls: [{ name: 'read_file', args: { Path: '/tmp/a' } }],
            content: '',
          }),
          JSON.stringify({
            step_index: 3,
            source: 'MODEL',
            type: 'GENERIC',
            status: 'DONE',
            content: 'File read ok',
          }),
          JSON.stringify({
            step_index: 4,
            source: 'MODEL',
            type: 'PLANNER_RESPONSE',
            status: 'DONE',
            content: 'Reply synced from CLI',
            input_tokens: 120,
            cache_read_tokens: 80,
            output_tokens: 30,
          }),
        ].join('\n') + '\n',
        'utf8',
      );

      const syncedEvts = [];
      while (syncedEvts.length < 7) {
        syncedEvts.push(await ws.nextMessage(4000));
      }
      assert.deepEqual(
        syncedEvts.map((e) => e.type),
        ['user.delta', 'thought.delta', 'tool.call', 'tool.result', 'text.delta', 'turn.done', 'session.list'],
      );
      assert.equal(syncedEvts[0].delta, 'hi from cli');
      assert.equal(syncedEvts[1].delta, 'Checking workspace');
      assert.equal(syncedEvts[2].name, 'read_file');
      assert.equal(syncedEvts[3].output, 'File read ok');
      assert.equal(syncedEvts[4].delta, 'Reply synced from CLI');
      assert.equal(syncedEvts[5].usage.outputTokens, 30);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('serves live swarm snapshot from .system_generated/swarm via GET /swarm', async () => {
    const agyHome = path.join(tmpDir, 'agy-swarm-home');
    const swarmDir = path.join(agyHome, 'brain', 'sess-swarm-1', '.system_generated', 'swarm');
    fs.mkdirSync(swarmDir, { recursive: true });
    fs.writeFileSync(
      path.join(swarmDir, 'swarm.json'),
      JSON.stringify({ version: 1, backend: 'local', swarm_id: 'sess-swarm-1' }),
      'utf8',
    );
    fs.writeFileSync(
      path.join(swarmDir, 'members.json'),
      JSON.stringify({
        title: 'Demo Swarm',
        members: {
          coordinator: { role: 'coordinator', wake_mode: 'working', killed: false, model: 'gemini-4-neon-high', last_read_seq: 1 },
          verifier: { role: 'worker', wake_mode: 'mentions', killed: false, model: 'gemini-4-neon-high', last_read_seq: 1 },
        },
      }),
      'utf8',
    );
    fs.writeFileSync(
      path.join(swarmDir, 'plan.json'),
      JSON.stringify({
        goal: { title: 'Ship Swarm UI', line: 'Add dedicated board and dismiss bar.' },
        tasks: { verifier: 'Audit build and tests' },
        threads: [{ id: 't1', title: 'UI', goal: 'Render board', tasks: ['verifier'] }],
      }),
      'utf8',
    );
    fs.writeFileSync(
      path.join(swarmDir, 'board.jsonl'),
      `${JSON.stringify({ seq: 1, agent: 'coordinator', text: '@verifier check build', time: '2026-11-27 06:00:00', kind: 'brief' })}\n`,
      'utf8',
    );

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token: 'swarm-test-token-1234',
      agyHomeDir: agyHome,
      acpClient,
    });

    try {
      const { port } = await bridge.start();
      const res = await httpRequest({
        port,
        urlPath: '/swarm?sessionId=sess-swarm-1',
        headers: { 'X-AGX-Token': 'swarm-test-token-1234' },
      });
      assert.equal(res.statusCode, 200);
      assert.equal(res.json.ok, true);
      assert.equal(res.json.swarm.active, true);
      assert.equal(res.json.swarm.title, 'Demo Swarm');
      assert.equal(res.json.swarm.members.length, 2);
      assert.equal(res.json.swarm.members[0].state, 'working');
      assert.equal(res.json.swarm.members[1].state, 'waiting');
      assert.equal(res.json.swarm.messages.length, 1);
      assert.equal(res.json.swarm.messages[0].seq, 1);
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('broadcasts live swarm.updated during active session.prompt turns from no-swarm state', async () => {
    const agyHome = path.join(tmpDir, 'agy-swarm-active-turn');
    fs.mkdirSync(agyHome, { recursive: true });

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token: 'swarm-active-turn-token',
      agyHomeDir: agyHome,
      acpClient,
      watchExternal: true,
      externalWatchIntervalMs: 100,
      externalWatchCooldownMs: 10_000,
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: '/ws?token=swarm-active-turn-token' });
      await ws.nextMessage(); // initial state.sync

      ws.sendJson({ type: 'session.new' });
      const syncNew = await ws.nextMessage();
      assert.equal(syncNew.sessionId, 'sess-created');

      // Allow at least one poll tick with no swarm dir so lastSwarmSig becomes '0:0|0:0|0:0|0:0'
      await new Promise((r) => setTimeout(r, 150));

      // Start an active turn that blocks on permission.request
      ws.sendJson({ type: 'session.prompt', sessionId: 'sess-created', prompt: 'NEED_PERMISSION' });
      const permEvt = await ws.nextMessage();
      assert.equal(permEvt.type, 'permission.request');

      // Create swarm dir while the turn is active and within externalWatchCooldownMs
      const swarmDir = path.join(agyHome, 'brain', 'sess-created', '.system_generated', 'swarm');
      fs.mkdirSync(swarmDir, { recursive: true });
      fs.writeFileSync(
        path.join(swarmDir, 'swarm.json'),
        JSON.stringify({ version: 1, backend: 'local', swarm_id: 'sess-created' }),
        'utf8',
      );
      fs.writeFileSync(
        path.join(swarmDir, 'members.json'),
        JSON.stringify({
          title: 'Live Active Swarm',
          members: {
            coordinator: { role: 'coordinator', wake_mode: 'working', killed: false, model: 'gemini-4-neon-high', last_read_seq: 1 },
            worker: { role: 'worker', wake_mode: 'mentions', killed: false, model: 'gemini-4-neon-high', last_read_seq: 1 },
          },
        }),
        'utf8',
      );
      fs.writeFileSync(
        path.join(swarmDir, 'board.jsonl'),
        `${JSON.stringify({ seq: 1, agent: 'coordinator', text: '@worker start', time: '2026-11-27 07:00:00', kind: 'brief' })}\n`,
        'utf8',
      );

      const swarmEvt1 = await ws.nextMessage(4000);
      assert.equal(swarmEvt1.type, 'swarm.updated');
      assert.equal(swarmEvt1.sessionId, 'sess-created');
      assert.equal(swarmEvt1.swarm.title, 'Live Active Swarm');
      assert.equal(swarmEvt1.swarm.members.length, 2);
      assert.equal(swarmEvt1.swarm.messages.length, 1);

      // Append another board message while turn is still active
      fs.appendFileSync(
        path.join(swarmDir, 'board.jsonl'),
        `${JSON.stringify({ seq: 2, agent: 'worker', text: '@coordinator [done] finished', time: '2026-11-27 07:01:00', kind: 'post' })}\n`,
        'utf8',
      );

      const swarmEvt2 = await ws.nextMessage(4000);
      assert.equal(swarmEvt2.type, 'swarm.updated');
      assert.equal(swarmEvt2.swarm.messages.length, 2);
      assert.equal(swarmEvt2.swarm.messages[1].seq, 2);

      // Finish active turn cleanly
      ws.sendJson({ type: 'permission.respond', requestId: permEvt.requestId, decision: 'approve_once' });
      const postPerm = [await ws.nextMessage(), await ws.nextMessage()];
      assert.deepEqual(postPerm.map((e) => e.type), ['tool.result', 'turn.done']);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('detects antigravity-oauth-token changes, recycles ACP, invalidates quotaCache, and serves POST /auth/refresh', async () => {
    const agyHome = path.join(tmpDir, 'agy-oauth-switch');
    fs.mkdirSync(agyHome, { recursive: true });
    const oauthTokenPath = path.join(agyHome, 'antigravity-oauth-token');
    fs.writeFileSync(oauthTokenPath, 'secret-account-a-token', 'utf8');

    const token = generateSessionToken();
    const authHeaders = { 'X-AGX-Token': token };
    let quotaFetchCount = 0;

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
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

  test('client.lifecycle throttles external polling in background and resumes immediately on foreground', async () => {
    const agyHome = path.join(tmpDir, 'agy-bg-lifecycle');
    const brainRoot = path.join(agyHome, 'brain', 'sess-created', '.system_generated', 'logs');
    fs.mkdirSync(brainRoot, { recursive: true });
    const transcriptPath = path.join(brainRoot, 'transcript.jsonl');
    fs.writeFileSync(transcriptPath, '', 'utf8');

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token: 'bg-lifecycle-token-1234',
      agyHomeDir: agyHome,
      acpClient,
      watchExternal: true,
      externalWatchIntervalMs: 100,
      backgroundExternalWatchIntervalMs: 10000,
      externalWatchCooldownMs: 0,
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: '/ws?token=bg-lifecycle-token-1234' });
      await ws.nextMessage(); // initial state.sync

      ws.sendJson({ type: 'session.new' });
      const created = await ws.nextMessage();
      assert.equal(created.type, 'state.sync');
      assert.equal(created.sessionId, 'sess-created');

      // Enter background: external transcript updates should be throttled (no WS frame pushed during 350ms)
      ws.sendJson({ type: 'client.lifecycle', background: true });
      await new Promise((r) => setTimeout(r, 150));

      let pushedWhileBg = false;
      const onBgData = () => {
        pushedWhileBg = true;
      };
      ws.socket.on('data', onBgData);

      fs.appendFileSync(
        transcriptPath,
        `${JSON.stringify({
          step_index: 1,
          source: 'MODEL',
          type: 'PLANNER_RESPONSE',
          status: 'DONE',
          content: 'Deferred until foreground',
        })}\n`,
        'utf8',
      );

      await new Promise((r) => setTimeout(r, 350));
      ws.socket.off('data', onBgData);
      assert.equal(pushedWhileBg, false);

      // Return to foreground: bridge immediately runs external poll and pushes delta
      ws.sendJson({ type: 'client.lifecycle', background: false });
      const resumedEvt = await ws.nextMessage(2000);
      assert.equal(resumedEvt.type, 'text.delta');
      assert.equal(resumedEvt.delta, 'Deferred until foreground');
      const doneEvt = await ws.nextMessage(2000);
      assert.equal(doneEvt.type, 'turn.done');

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('caches and coalesces /models requests and preserves requested modelId across session.load and fresh session.prompt', async () => {
    const token = generateSessionToken();
    let modelFetchCount = 0;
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
      fetchModelsFn: async () => {
        modelFetchCount += 1;
        await new Promise((r) => setTimeout(r, 40));
        return [
          { id: 'gemini-4-neon-high', label: 'Gemini 4 Neon (High)', family: 'Gemini 4 Neon', effort: 'high', badge: 'New' },
          { id: 'gemini-4-hydrogen-medium', label: 'Gemini 4 Hydrogen (Medium)', family: 'Gemini 4 Hydrogen', effort: 'medium', badge: null },
        ];
      },
    });

    try {
      const { port } = await bridge.start();
      const authHeaders = { 'X-AGX-Token': token };

      // Concurrent + sequential /models requests invoke fetchModelsFn only once
      const [m1, m2] = await Promise.all([
        httpRequest({ port, urlPath: '/models', headers: authHeaders }),
        httpRequest({ port, urlPath: '/models', headers: authHeaders }),
      ]);
      const m3 = await httpRequest({ port, urlPath: '/models', headers: authHeaders });
      assert.equal(m1.statusCode, 200);
      assert.equal(m2.statusCode, 200);
      assert.equal(m3.statusCode, 200);
      assert.equal(modelFetchCount, 1);

      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      // Fresh session.prompt with explicit modelId should emit state.sync with that modelId (never flash default neon)
      ws.sendJson({
        type: 'session.prompt',
        prompt: 'hello',
        modelId: 'gemini-4-hydrogen-medium',
        effort: 'medium',
      });
      const promptSync = await ws.nextMessage();
      assert.equal(promptSync.type, 'state.sync');
      assert.equal(promptSync.modelId, 'gemini-4-hydrogen-medium');
      assert.equal(promptSync.effort, 'medium');

      let promptDone = await ws.nextMessage();
      while (promptDone.type !== 'turn.done') {
        promptDone = await ws.nextMessage();
      }
      assert.equal(promptDone.type, 'turn.done');

      // session.load with explicit modelId/effort overrides loaded session default (claude-opus-5-5-high)
      ws.sendJson({
        type: 'session.load',
        sessionId: 'sess-alpha',
        modelId: 'gemini-4-hydrogen-medium',
        effort: 'medium',
      });
      let loadSync = await ws.nextMessage();
      while (loadSync.type !== 'state.sync') {
        loadSync = await ws.nextMessage();
      }
      assert.equal(loadSync.type, 'state.sync');
      assert.equal(loadSync.modelId, 'gemini-4-hydrogen-medium');
      assert.equal(loadSync.effort, 'medium');

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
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
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const authManager = new AuthManager({
      command: process.execPath,
      args: [mockInteractiveAuthPath],
      urlTimeoutMs: 3000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      brainDir,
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

  test('suppresses intermediate config.updated echoes during session.config batch so effort does not bounce', async () => {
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
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage();

      ws.sendJson({ type: 'session.new' });
      const syncNew = await ws.nextMessage();
      assert.equal(syncNew.type, 'state.sync');
      assert.equal(syncNew.effort, 'medium');

      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'emit-midbatch-bounce-low',
        effort: 'high',
        mode: 'accept_edits',
      });
      const firstAfterBatch = await ws.nextMessage();
      assert.equal(firstAfterBatch.type, 'state.sync');
      assert.equal(firstAfterBatch.effort, 'high');
      assert.equal(firstAfterBatch.mode, 'accept-edits');
      assert.equal(bridge.getBridgeState().effort, 'high');

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('skips thought_level when switching to Orchestrator models and clamps unsupported efforts cleanly', async () => {
    const noThoughtOpts = [
      {
        id: 'model',
        category: 'model',
        currentValue: 'gemini-pro-orchestrator-neon',
        options: [
          { value: 'gemini-4-neon', name: 'Gemini 4 Neon' },
          { value: 'gemini-pro-orchestrator-neon', name: 'Orchestrator (Neon)' },
          { value: 'gemini-pro-orchestrator', name: 'Orchestrator (Carbon)' },
        ],
      },
      {
        id: 'mode',
        category: 'mode',
        currentValue: 'default',
        options: [{ value: 'default', name: 'Default' }],
      },
    ];
    assert.equal(resolveAcpEffortValue('medium', noThoughtOpts), '');

    const carbonOpts = [
      {
        id: 'thought_level',
        category: 'thought_level',
        currentValue: 'high',
        options: [{ value: 'low' }, { value: 'medium' }, { value: 'high' }],
      },
    ];
    assert.equal(resolveAcpEffortValue('xhigh', carbonOpts), 'high');
    assert.equal(resolveAcpEffortValue('max', carbonOpts), 'high');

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
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage();

      ws.sendJson({ type: 'session.new' });
      const syncNew = await ws.nextMessage();
      assert.equal(syncNew.type, 'state.sync');

      const warnings = [];
      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'gemini-pro-orchestrator-neon',
        effort: 'medium',
        mode: 'default',
      });

      let syncAfterOrch = null;
      while (!syncAfterOrch) {
        const msg = await ws.nextMessage();
        if (msg.type === 'error') {
          warnings.push(msg);
        } else if (msg.type === 'state.sync' && msg.modelId === 'gemini-pro-orchestrator-neon') {
          syncAfterOrch = msg;
        }
      }
      assert.equal(warnings.length, 0);
      assert.equal(syncAfterOrch.modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(bridge.getBridgeState().effort, '');

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });
});
