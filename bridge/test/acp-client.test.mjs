import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

import {
  AcpClient,
  AcpRpcError,
  DEFAULT_IDLE_TIMEOUT_MS,
  normalizeSessionUpdate,
  redactSecrets,
} from '../src/acp-client.mjs';
import {
  fetchLiveModels,
  groupModelsByFamily,
  parseModelLine,
  parseModelsOutput,
} from '../src/models.mjs';

const MOCK_ACP_SCRIPT = `
import readline from 'node:readline';

const rl = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
const send = (obj) => process.stdout.write(JSON.stringify(obj) + '\\n');

let cancelledSessions = new Set();
let pendingPrompt = null;

rl.on('line', (line) => {
  if (!line.trim()) return;
  let msg;
  try {
    msg = JSON.parse(line);
  } catch {
    return;
  }

  // Handle response from client to our server->client request (permission or unknown request)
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
            toolCallId: 'tc-perm-1',
            title: 'Run shell command',
            kind: 'execute',
            status: 'completed',
            rawOutput: { outcome: msg.result?.outcome ?? null },
          },
        },
      });
      send({
        jsonrpc: '2.0',
        id: promptRpcId,
        result: {
          stopReason: 'end_turn',
          permissionOutcome: msg.result?.outcome ?? null,
        },
      });
    }
    return;
  }

  // Notifications from client
  if (msg.id === undefined && msg.method === 'session/cancel') {
    const sid = msg.params?.sessionId;
    if (sid) cancelledSessions.add(sid);
    send({
      jsonrpc: '2.0',
      method: 'session/update',
      params: {
        sessionId: sid,
        update: {
          sessionUpdate: 'turn_complete',
          stopReason: 'cancelled',
        },
      },
    });
    return;
  }

  // Requests from client
  switch (msg.method) {
    case 'initialize':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          protocolVersion: 1,
          agentInfo: { name: 'Mock Antigravity ACP', version: '1.5.18-mock' },
          agentCapabilities: {
            loadSession: true,
            promptCapabilities: { image: true, embeddedContext: true },
            sessionCapabilities: { list: {}, load: {}, resume: {}, close: {} },
          },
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
              sessionId: 'sess-1',
              cwd: '/root/workspaces/AntiGravityX',
              title: 'Build AntiGravityX',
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
        result: {
          sessionId: 'sess-new-1',
          cwd: msg.params?.cwd ?? '/tmp',
        },
      });
      break;

    case 'session/load':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          sessionId: msg.params?.sessionId,
          loaded: true,
        },
      });
      break;

    case 'session/resume':
      if (msg.params?.sessionId === 'sess-fallback') {
        send({
          jsonrpc: '2.0',
          id: msg.id,
          error: { code: -32601, message: 'Method not found: session/resume' },
        });
      } else {
        send({
          jsonrpc: '2.0',
          id: msg.id,
          result: {
            sessionId: msg.params?.sessionId,
            resumed: true,
          },
        });
      }
      break;

    case 'session/set_config_option':
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          ok: true,
          configId: msg.params?.configId,
          value: msg.params?.value,
        },
      });
      break;

    case 'session/prompt': {
      const sid = msg.params?.sessionId ?? 'sess-1';
      const mode = msg.params?.mode ?? 'stream';

      if (mode === 'auth_error') {
        send({
          jsonrpc: '2.0',
          id: msg.id,
          error: { code: -32000, message: 'Authentication required' },
        });
        break;
      }

      if (mode === 'permission') {
        pendingPrompt = { promptRpcId: msg.id, permId: 'perm-99', sessionId: sid };
        send({
          jsonrpc: '2.0',
          id: 'perm-99',
          method: 'session/request_permission',
          params: {
            sessionId: sid,
            toolCall: {
              toolCallId: 'tc-perm-1',
              title: 'Run npm test',
              kind: 'execute',
            },
            options: [
              { optionId: 'opt-once', name: 'Approve Once', kind: 'allow_once' },
              { optionId: 'opt-always', name: 'Approve Session', kind: 'allow_always' },
              { optionId: 'opt-deny', name: 'Deny', kind: 'reject_once' },
            ],
          },
        });
        break;
      }

      if (mode === 'unknown_server_request') {
        send({
          jsonrpc: '2.0',
          id: 'future-req-1',
          method: 'experimental/future_handshake_v2',
          params: { sessionId: sid, feature: 'quantum-diff' },
        });
        send({
          jsonrpc: '2.0',
          id: msg.id,
          result: { stopReason: 'end_turn' },
        });
        break;
      }

      // Standard streaming sequence: thought, text, tool_call, tool_result, usage, unknown update, unknown notification
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'agent_thought_chunk',
            content: { type: 'text', text: 'Checking files...' },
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
            content: { type: 'text', text: 'Hello from ACP!' },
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
            toolCallId: 'tc-1',
            title: 'Edit App.kt',
            kind: 'edit',
            status: 'in_progress',
            rawInput: { path: 'App.kt' },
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
            toolCallId: 'tc-1',
            title: 'Edit App.kt',
            kind: 'edit',
            status: 'completed',
            content: [{ type: 'diff', path: 'App.kt', oldText: 'val a = 1', newText: 'val a = 2' }],
            rawOutput: { ok: true },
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
            usedTokens: 128000,
            maxTokens: 512000,
            inputTokens: 100000,
            cacheReadTokens: 20000,
            outputTokens: 8000,
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'session/update',
        params: {
          sessionId: sid,
          update: {
            sessionUpdate: 'future_agy_1_5_19_widget',
            widgetId: 'w-42',
          },
        },
      });
      send({
        jsonrpc: '2.0',
        method: 'agy/future_telemetry_ping',
        params: { sessionId: sid, version: '1.5.19' },
      });
      send({
        jsonrpc: '2.0',
        id: msg.id,
        result: {
          stopReason: 'end_turn',
          usage: { inputTokens: 100000, outputTokens: 8000 },
        },
      });
      break;
    }

    default:
      send({
        jsonrpc: '2.0',
        id: msg.id,
        error: { code: -32601, message: 'Method not found: ' + msg.method },
      });
  }
});
`;

const MOCK_MODELS_SCRIPT = `
process.stderr.write('\\r⠋ Fetching available models...\\r⠙ Fetching available models...');
process.stdout.write([
  'Fetching available models...',
  'gemini-4-neon-high\\tGemini 4 Neon (High) [New]',
  'gemini-4-neon-xhigh\\tGemini 4 Neon (XHigh)',
  'gemini-4-neon-medium\\tGemini 4 Neon (Medium)',
  'claude-opus-5-5-high\\tClaude Opus 5.5 (High)',
  'claude-sonnet-5-5-low\\tClaude Sonnet 5.5 (Low) (Leaving Soon)',
  'gemini-pro-orchestrator-neon\\tOrchestrator (Neon)',
  'gpt-oss-120b-medium\\tGPT-OSS 120B (Medium) [Notice]',
].join('\\n') + '\\n');
`;

let tmpDir;
let mockAcpPath;
let mockModelsPath;

before(() => {
  tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'agx-bridge-test-'));
  mockAcpPath = path.join(tmpDir, 'mock-acp.mjs');
  mockModelsPath = path.join(tmpDir, 'mock-models.mjs');
  fs.writeFileSync(mockAcpPath, MOCK_ACP_SCRIPT, 'utf8');
  fs.writeFileSync(mockModelsPath, MOCK_MODELS_SCRIPT, 'utf8');
});

after(() => {
  if (tmpDir) {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

describe('models.mjs parser & live runner', () => {
  test('parses tab-delimited and space-padded agy models output while ignoring headers/spinners', () => {
    const raw = [
      '\r\x1b[2K⠋ Fetching available models...\r⠙ Fetching available models...',
      'Fetching available models...',
      '---',
      '\r⠸ Fetching available models...\rgemini-4-neon-high\tGemini 4 Neon (High) [New]',
      'gemini-4-neon-xhigh\tGemini 4 Neon (XHigh)',
      'gemini-4-neon-low           Gemini 4 Neon (Low)',
      'gemini-4-neon-high\tGemini 4 Neon (High) [New]', // duplicate id
      'claude-opus-5-5-medium\tClaude Opus 5.5 (Medium)',
      'claude-sonnet-5-5-high\tClaude Sonnet 5.5 (High) (Leaving Soon)',
      'gemini-pro-orchestrator-neon\tOrchestrator (Neon)',
      'gpt-oss-120b-max\tGPT-OSS 120B (Max) [Preview]',
      '   ',
    ].join('\n');

    const models = parseModelsOutput(raw);
    assert.equal(models.length, 7);

    assert.deepEqual(models[0], {
      id: 'gemini-4-neon-high',
      label: 'Gemini 4 Neon (High) [New]',
      family: 'Gemini 4 Neon',
      effort: 'high',
      badge: 'New',
    });
    assert.deepEqual(models[1], {
      id: 'gemini-4-neon-xhigh',
      label: 'Gemini 4 Neon (XHigh)',
      family: 'Gemini 4 Neon',
      effort: 'xhigh',
      badge: null,
    });
    assert.deepEqual(models[2], {
      id: 'gemini-4-neon-low',
      label: 'Gemini 4 Neon (Low)',
      family: 'Gemini 4 Neon',
      effort: 'low',
      badge: null,
    });
    assert.deepEqual(models[4], {
      id: 'claude-sonnet-5-5-high',
      label: 'Claude Sonnet 5.5 (High) (Leaving Soon)',
      family: 'Claude Sonnet 5.5',
      effort: 'high',
      badge: 'Leaving Soon',
    });
    assert.deepEqual(models[5], {
      id: 'gemini-pro-orchestrator-neon',
      label: 'Orchestrator (Neon)',
      family: 'Orchestrator (Neon)',
      effort: null,
      badge: null,
    });
    assert.deepEqual(models[6], {
      id: 'gpt-oss-120b-max',
      label: 'GPT-OSS 120B (Max) [Preview]',
      family: 'GPT-OSS 120B',
      effort: 'max',
      badge: 'Preview',
    });

    const groups = groupModelsByFamily(models);
    const neonGroup = groups.find((g) => g.family === 'Gemini 4 Neon');
    assert.ok(neonGroup);
    assert.equal(neonGroup.badge, 'New');
    assert.deepEqual(neonGroup.efforts, ['high', 'xhigh', 'low']);
    assert.equal(neonGroup.models.length, 3);
  });

  test('parseModelLine returns null for noise lines', () => {
    assert.equal(parseModelLine(''), null);
    assert.equal(parseModelLine('⠋ Fetching available models...'), null);
    assert.equal(parseModelLine('MODEL ID\tLABEL'), null);
    assert.equal(parseModelLine('not a model row'), null);
  });

  test('fetchLiveModels executes command dynamically without hardcoding', async () => {
    const models = await fetchLiveModels({
      command: process.execPath,
      args: [mockModelsPath],
    });
    assert.equal(models.length, 7);
    assert.equal(models[0].id, 'gemini-4-neon-high');
    assert.equal(models[0].badge, 'New');
    assert.equal(models[4].badge, 'Leaving Soon');
    assert.equal(models[6].badge, 'Notice');
  });
});

describe('acp-client.mjs JSON-RPC 2.0 transport & lifecycle', () => {
  test('handshake (initialize), session/list, session/new, session/load, and session/cancel', async () => {
    const client = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    try {
      const initRes = await client.initialize();
      assert.equal(initRes.protocolVersion, 1);
      assert.equal(initRes.agentInfo.version, '1.5.18-mock');

      const status = client.getStatus();
      assert.equal(status.running, true);
      assert.equal(status.initialized, true);
      assert.equal(status.spawnCount, 1);

      const listRes = await client.sessionList();
      assert.equal(listRes.sessions.length, 1);
      assert.equal(listRes.sessions[0].sessionId, 'sess-1');

      const newRes = await client.sessionNew({ cwd: '/root/workspaces/AntiGravityX' });
      assert.equal(newRes.sessionId, 'sess-new-1');

      const loadRes = await client.sessionLoad({ sessionId: 'sess-1' });
      assert.equal(loadRes.loaded, true);

      const cancelledEventPromise = new Promise((resolve) => {
        client.once('turn.done', resolve);
      });
      const cancelRes = await client.sessionCancel({ sessionId: 'sess-1' });
      assert.equal(cancelRes.cancelled, true);
      const cancelEvt = await cancelledEventPromise;
      assert.equal(cancelEvt.stopReason, 'cancelled');
    } finally {
      await client.close();
    }
  });

  test('streams structured events and routes unrecognized updates/notifications to unknown.event', async () => {
    const client = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    const events = [];
    client.on('event', (evt) => events.push(evt));

    try {
      const promptRes = await client.sessionPrompt({
        sessionId: 'sess-1',
        prompt: [{ type: 'text', text: 'Hi' }],
      });
      assert.equal(promptRes.stopReason, 'end_turn');

      const types = events.map((e) => e.type);
      assert.deepEqual(types, [
        'thought.delta',
        'text.delta',
        'tool.call',
        'tool.result',
        'context.usage',
        'unknown.event',
        'unknown.event',
        'turn.done',
      ]);

      assert.equal(events[0].text, 'Checking files...');
      assert.equal(events[1].text, 'Hello from ACP!');
      assert.equal(events[2].toolCallId, 'tc-1');
      assert.equal(events[2].status, 'in_progress');
      assert.equal(events[3].status, 'completed');
      assert.deepEqual(events[3].diff, {
        path: 'App.kt',
        oldText: 'val a = 1',
        newText: 'val a = 2',
      });
      assert.equal(events[4].usedTokens, 128000);
      assert.equal(events[4].maxTokens, 512000);
      assert.equal(events[4].ratio, 0.25);
      assert.equal(events[5].rawType, 'future_agy_1_5_19_widget');
      assert.equal(events[6].rawType, 'agy/future_telemetry_ping');
      assert.equal(events[7].stopReason, 'end_turn');
    } finally {
      await client.close();
    }
  });

  test('handles session/request_permission and sends selected ACP outcome back to child', async () => {
    const client = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    try {
      let seenPermission = null;
      client.on('permission.request', (req) => {
        seenPermission = req;
        assert.equal(client.getPendingPermissions().length, 1);
        client.respondPermission(req.requestId, { decision: 'approve_session' });
      });

      const result = await client.sessionPrompt({
        sessionId: 'sess-1',
        mode: 'permission',
        prompt: [{ type: 'text', text: 'Run tests' }],
      });

      assert.ok(seenPermission);
      assert.equal(seenPermission.requestId, 'perm-99');
      assert.equal(seenPermission.title, 'Run npm test');
      assert.deepEqual(result.permissionOutcome, {
        outcome: 'selected',
        optionId: 'opt-always',
      });
      assert.equal(client.getPendingPermissions().length, 0);
    } finally {
      await client.close();
    }
  });

  test('handles unknown server->client requests cleanly without deadlocking', async () => {
    const client = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    const unknownEvents = [];
    client.on('unknown.event', (evt) => unknownEvents.push(evt));

    try {
      const result = await client.sessionPrompt({
        sessionId: 'sess-1',
        mode: 'unknown_server_request',
        prompt: [{ type: 'text', text: 'Probe future RPC' }],
      });
      assert.equal(result.stopReason, 'end_turn');
      assert.equal(unknownEvents.length, 1);
      assert.equal(unknownEvents[0].rawType, 'experimental/future_handshake_v2');
      assert.equal(unknownEvents[0].rpcId, 'future-req-1');
    } finally {
      await client.close();
    }
  });

  test('surfaces AcpRpcError with isAuthRequired on -32000 authentication errors', async () => {
    const client = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    try {
      await assert.rejects(
        () => client.sessionPrompt({ sessionId: 'sess-1', mode: 'auth_error', prompt: [] }),
        (err) => {
          assert.ok(err instanceof AcpRpcError);
          assert.equal(err.code, -32000);
          assert.equal(err.isAuthRequired, true);
          return true;
        },
      );
    } finally {
      await client.close();
    }
  });

  test('auto-sleeps child process after idle timeout and respawns transparently on next request', async () => {
    assert.equal(DEFAULT_IDLE_TIMEOUT_MS, 15 * 60 * 1000);

    const client = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 120,
      shutdownGraceMs: 500,
    });

    try {
      await client.initialize();
      const firstPid = client.getStatus().pid;
      assert.ok(firstPid);
      assert.equal(client.getStatus().spawnCount, 1);

      const sleepEvent = await new Promise((resolve, reject) => {
        const failTimer = setTimeout(() => reject(new Error('Did not auto-sleep in time')), 2000);
        client.once('sleep', (evt) => {
          clearTimeout(failTimer);
          resolve(evt);
        });
      });

      assert.equal(sleepEvent.reason, 'idle');
      assert.equal(client.getStatus().running, false);
      assert.equal(client.getStatus().sleeping, true);

      // Next call transparently respawns & re-initializes
      const listRes = await client.sessionList();
      assert.equal(listRes.sessions.length, 1);
      assert.equal(client.getStatus().running, true);
      assert.equal(client.getStatus().sleeping, false);
      assert.equal(client.getStatus().spawnCount, 2);
      assert.notEqual(client.getStatus().pid, firstPid);
    } finally {
      await client.close();
    }
  });

  test('normalizeSessionUpdate handles all agy 1.5.18 v2 events without falling into unknown.event', () => {
    const userDelta = normalizeSessionUpdate({
      sessionId: 's1',
      update: { sessionUpdate: 'user_message_chunk', content: { type: 'text', text: 'Replay user turn' } },
    });
    assert.equal(userDelta.type, 'user.delta');
    assert.equal(userDelta.text, 'Replay user turn');

    const cmds = normalizeSessionUpdate({
      sessionId: 's1',
      update: {
        sessionUpdate: 'available_commands_update',
        availableCommands: [
          { name: '/plan', description: 'Create plan', input: { hint: '<goal>' } },
          { name: 'compact', description: 'Compact context' },
        ],
      },
    });
    assert.equal(cmds.type, 'commands.updated');
    assert.deepEqual(cmds.commands, [
      { name: 'plan', description: 'Create plan', inputHint: '<goal>' },
      { name: 'compact', description: 'Compact context', inputHint: '' },
    ]);

    const info = normalizeSessionUpdate({
      sessionId: 's1',
      update: { sessionUpdate: 'session_info_update', title: 'Optical Redesign', updatedAt: '2026-11-26T16:00:00Z' },
    });
    assert.equal(info.type, 'session.info');
    assert.equal(info.title, 'Optical Redesign');
    assert.equal(info.updatedAt, '2026-11-26T16:00:00Z');

    const cfg = normalizeSessionUpdate({
      sessionId: 's1',
      update: {
        sessionUpdate: 'config_option_update',
        configOptions: [{ id: 'model', currentValue: 'gemini-4-neon' }],
      },
    });
    assert.equal(cfg.type, 'config.updated');
    assert.equal(cfg.configOptions.length, 1);
    assert.equal(cfg.configOptions[0].currentValue, 'gemini-4-neon');

    const mode = normalizeSessionUpdate({
      sessionId: 's1',
      update: { sessionUpdate: 'current_mode_update', currentModeId: 'accept-edits' },
    });
    assert.equal(mode.type, 'mode.updated');
    assert.equal(mode.modeId, 'accept-edits');
  });

  test('sessionResume calls session/resume and falls back to session/load on -32601', async () => {
    const client = new AcpClient({
      command: process.execPath,
      args: [mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    try {
      const resumed = await client.sessionResume({ sessionId: 'sess-1' });
      assert.equal(resumed.resumed, true);
      assert.equal(resumed.sessionId, 'sess-1');

      const fallbackLoaded = await client.sessionResume({ sessionId: 'sess-fallback' });
      assert.equal(fallbackLoaded.loaded, true);
      assert.equal(fallbackLoaded.sessionId, 'sess-fallback');

      const cfgRes = await client.sessionSetConfig({
        sessionId: 'sess-1',
        configId: 'thought_level',
        value: 'xhigh',
      });
      assert.equal(cfgRes.ok, true);
      assert.equal(cfgRes.configId, 'thought_level');
      assert.equal(cfgRes.value, 'xhigh');
    } finally {
      await client.close();
    }
  });

  test('normalizeSessionUpdate and redactSecrets handle edge cases defensively', () => {
    const fallback = normalizeSessionUpdate({ sessionId: 's1', update: { sessionUpdate: 'brand_new_event', x: 1 } });
    assert.equal(fallback.type, 'unknown.event');
    assert.equal(fallback.rawType, 'brand_new_event');

    const redacted = redactSecrets('Authorization: Bearer super_secret_token_12345 &token=abc123 ya29.secret_oauth_token');
    assert.equal(redacted.includes('super_secret_token_12345'), false);
    assert.equal(redacted.includes('abc123'), false);
    assert.equal(redacted.includes('secret_oauth_token'), false);
  });
});
