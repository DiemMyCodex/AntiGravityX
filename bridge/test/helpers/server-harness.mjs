import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';

export const MOCK_ACP_SCRIPT = `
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

export const MOCK_AUTH_SCRIPT = `
process.stdout.write('Opening browser for Google sign-in...\\n');
process.stdout.write('Visit https://accounts.google.com/o/oauth2/v2/auth?client_id=mock-client&scope=openid\\n');
setTimeout(() => process.exit(0), 200);
`;

export const MOCK_INTERACTIVE_AUTH_SCRIPT = `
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
export function httpRequest({ port, method = 'GET', urlPath, headers = {}, body = null }) {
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
export function connectTestWs({ port, pathWithQuery, headers = {} }) {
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

/**
 * Create an isolated temporary test workspace with mock ACP/Auth scripts and sample brain transcript.
 */
export function createServerTestEnv() {
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'agx-server-test-'));
  const mockAcpPath = path.join(tmpDir, 'mock-acp.mjs');
  const mockAuthPath = path.join(tmpDir, 'mock-auth.mjs');
  const mockInteractiveAuthPath = path.join(tmpDir, 'mock-interactive-auth.mjs');
  const brainDir = path.join(tmpDir, 'brain');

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

  return {
    tmpDir,
    mockAcpPath,
    mockAuthPath,
    mockInteractiveAuthPath,
    brainDir,
    cleanup() {
      fs.rmSync(tmpDir, { recursive: true, force: true });
    },
  };
}
