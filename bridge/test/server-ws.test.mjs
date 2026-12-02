import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import fs from 'node:fs';
import path from 'node:path';

import { AcpClient, isAcpExitedError } from '../src/acp-client.mjs';
import { resolveOrchestratorAcpTarget } from '../src/event-normalizer.mjs';
import {
  MAX_WS_PAYLOAD_BYTES,
  createBridgeServer,
  extractConfigFromOptions,
  formatToolOutput,
  formatUnifiedDiff,
  generateSessionToken,
  normalizeAcpMode,
  normalizeEventForWs,
  normalizePromptBlocks,
  redactLargeBase64,
  resolveAcpEffortValue,
  resolveAcpModelValue,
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

describe('server.mjs WS RFC 6455 framing, normalization, prompts & /models cache', () => {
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
      kind: 'edit_file',
      title: 'Edit App.kt',
      status: 'completed',
      rawOutput: { output: 'Done' },
      diff: { path: 'App.kt', oldText: 'old', newText: 'new' },
    });
    assert.equal(wsEvt.type, 'tool.result');
    assert.equal(wsEvt.callId, 'call-9');
    assert.equal(wsEvt.name, 'edit_file');
    assert.equal(wsEvt.title, 'Edit App.kt');
    assert.equal(wsEvt.output, 'Done');
    assert.equal(wsEvt.diff, '--- a/App.kt\n+++ b/App.kt\n-old\n+new');
    assert.equal(wsEvt.isError, false);
    assert.equal(wsEvt.status, 'completed');

    const askEvt = normalizeEventForWs({
      type: 'tool.call',
      sessionId: 's1',
      toolCallId: 'call-ask-1',
      kind: 'ask_question',
      title: 'ask_question',
      rawInput: {
        questions: [
          {
            question: 'Which option?',
            options: ['Alpha', 'Beta'],
            is_multi_select: false,
          },
        ],
      },
    });
    assert.equal(askEvt.type, 'tool.call');
    assert.equal(askEvt.name, 'ask_question');
    const parsedAsk = JSON.parse(askEvt.argumentsSummary);
    assert.equal(parsedAsk.questions.length, 1);
    assert.equal(parsedAsk.questions[0].question, 'Which option?');
  });

  test('handles WebSocket upgrade auth, ping/pong, streaming events, and permission flow end-to-end', async () => {
    const token = generateSessionToken();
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
      args: [env.mockAcpPath],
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

  test('caches and coalesces /models requests and preserves requested modelId across session.load and fresh session.prompt', async () => {
    const token = generateSessionToken();
    let modelFetchCount = 0;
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

  test('recovers silently from pre-progress ACP SIGKILL and reattaches safely after mid-turn SIGKILL', async () => {
    const token = generateSessionToken();
    class StubAcpClient extends EventEmitter {
      constructor() {
        super();
        this.promptCalls = 0;
        this.resumeCalls = 0;
      }

      getStatus() {
        return {
          running: true,
          initialized: true,
          sleeping: false,
          closed: false,
          pid: 123,
          spawnCount: 1,
          agentInfo: { version: '1.5.18' },
          protocolVersion: 1,
          authMethods: [],
          agentCapabilities: null,
          lastActivityAt: Date.now(),
          pendingRequestCount: 0,
          pendingPermissionCount: 0,
        };
      }

      getPendingPermissions() {
        return [];
      }

      async ensureStarted() {
        return { agentInfo: { version: '1.5.18' }, protocolVersion: 1 };
      }

      async sessionList() {
        return { sessions: [{ sessionId: 'sess-crash', cwd: '/root/workspaces', title: 'Crash Test' }] };
      }

      async sessionResume(params) {
        this.resumeCalls += 1;
        return { sessionId: params.sessionId, configOptions: [] };
      }

      async sessionLoad(params) {
        return { sessionId: params.sessionId, configOptions: [] };
      }

      async sessionPrompt(params) {
        this.promptCalls += 1;
        if (this.promptCalls === 1) {
          throw new Error('ACP child process exited (code=null, signal=SIGKILL)');
        }
        if (this.promptCalls === 2) {
          this.emit('event', { type: 'text.delta', sessionId: params.sessionId, delta: 'Recovered reply' });
          this.emit('event', { type: 'turn.done', sessionId: params.sessionId, stopReason: 'end_turn' });
          return { stopReason: 'end_turn' };
        }
        this.emit('event', { type: 'text.delta', sessionId: params.sessionId, delta: 'Halfway ' });
        throw new Error('ACP child process exited (code=null, signal=SIGKILL)');
      }

      async close() {}
    }

    const stubAcp = new StubAcpClient();
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient: stubAcp,
      watchExternal: false,
      fetchModelsFn: async () => [],
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage();

      ws.sendJson({ type: 'session.prompt', sessionId: 'sess-crash', prompt: 'first prompt' });
      const firstDone = await (async () => {
        for (let i = 0; i < 12; i += 1) {
          const msg = await ws.nextMessage();
          if (msg.type === 'error') throw new Error(`Unexpected WS error: ${msg.message}`);
          if (msg.type === 'turn.done') return msg;
        }
        throw new Error('Expected turn.done after pre-progress SIGKILL recovery');
      })();
      assert.equal(firstDone.stopReason, 'end_turn');
      assert.equal(stubAcp.promptCalls, 2);
      assert.equal(stubAcp.resumeCalls, 1);

      ws.sendJson({ type: 'session.prompt', sessionId: 'sess-crash', prompt: 'heavy prompt' });
      const crashErr = await (async () => {
        for (let i = 0; i < 12; i += 1) {
          const msg = await ws.nextMessage();
          if (msg.type === 'error') return msg;
        }
        throw new Error('Expected prompt_error after mid-turn SIGKILL');
      })();
      assert.equal(crashErr.code, 'prompt_error');
      assert.ok(crashErr.message.includes('signal=SIGKILL'));
      assert.equal(stubAcp.promptCalls, 3);
      await new Promise((r) => setTimeout(r, 30));
      assert.equal(stubAcp.resumeCalls, 2);

      ws.close();
    } finally {
      await bridge.stop();
    }
  });

  test('resolveOrchestratorAcpTarget maps custom planner to real ACP model/effort and preserves preset defaults', () => {
    assert.equal(
      resolveOrchestratorAcpTarget('gemini-4-neon-high', { planner: 'Claude Opus 5.5 (High)' }, []),
      null,
    );

    const orchConfigOptsWithoutThought = [
      {
        id: 'model',
        category: 'model',
        currentValue: 'gemini-pro-orchestrator-neon',
        options: [
          { value: 'gemini-4-neon', name: 'Gemini 4 Neon' },
          { value: 'gemini-4-carbon', name: 'Gemini 4 Carbon' },
          { value: 'gemini-pro-orchestrator-neon', name: 'Orchestrator (Neon)' },
          { value: 'gemini-pro-orchestrator', name: 'Orchestrator (Carbon)' },
          { value: 'claude-opus-5-5', name: 'Claude Opus 5.5' },
          { value: 'gpt-oss-120b', name: 'GPT-OSS 120B' },
        ],
      },
      {
        id: 'mode',
        category: 'mode',
        currentValue: 'default',
        options: [{ value: 'default', name: 'Default' }],
      },
    ];

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: '', executor: '' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'gemini-pro-orchestrator-neon',
        effortValue: '',
        routedFromOrchestrator: false,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: 'Gemini 4 Neon (High)', executor: 'Gemini 4 Hydrogen (High)' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'gemini-pro-orchestrator-neon',
        effortValue: '',
        routedFromOrchestrator: false,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator',
        { planner: 'Gemini 4 Carbon (Medium)' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'gemini-pro-orchestrator',
        effortValue: '',
        routedFromOrchestrator: false,
      },
    );

    const modelsCatalog = [
      { id: 'gemini-4-argon-high', label: 'Gemini 4 Argon (High)', family: 'Gemini 4 Argon', effort: 'high' },
      { id: 'gemini-4-hydrogen-xhigh', label: 'Gemini 4 Hydrogen (XHigh)', family: 'Gemini 4 Hydrogen', effort: 'xhigh' },
    ];

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-argon',
        { planner: 'Gemini 4 Argon (High)' },
        [],
        modelsCatalog,
      ),
      {
        modelValue: 'gemini-pro-orchestrator-argon',
        effortValue: '',
        routedFromOrchestrator: false,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: 'Claude Opus 5.5 (High)', executor: 'Gemini 4 Hydrogen (High)' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'claude-opus-5-5',
        effortValue: 'high',
        routedFromOrchestrator: true,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: 'Gemini 4 Hydrogen (XHigh)' },
        orchConfigOptsWithoutThought,
        modelsCatalog,
      ),
      {
        modelValue: 'gemini-4-hydrogen',
        effortValue: 'xhigh',
        routedFromOrchestrator: true,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: 'GPT-OSS (Medium)' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'gpt-oss-120b',
        effortValue: 'medium',
        routedFromOrchestrator: true,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: 'Gemini 4 Carbon (High)', executor: 'Gemini 4 Hydrogen (High)' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'gemini-pro-orchestrator',
        effortValue: '',
        routedFromOrchestrator: false,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: 'Gemini 4 Neon (High)', executor: 'Gemini 4 Neon (High)' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'gemini-4-neon',
        effortValue: 'high',
        routedFromOrchestrator: true,
      },
    );

    assert.deepEqual(
      resolveOrchestratorAcpTarget(
        'gemini-pro-orchestrator-neon',
        { planner: 'Gemini 4 Neon (XHigh)', executor: 'Gemini 4 Neon (Low)' },
        orchConfigOptsWithoutThought,
      ),
      {
        modelValue: 'gemini-pro-orchestrator-neon',
        effortValue: '',
        routedFromOrchestrator: false,
      },
    );
  });

  test('routes Orchestrator Neon with Claude Opus 5.5 (High) planner to real ACP model/effort while preserving orchestrator state.sync', async () => {
    const token = generateSessionToken();
    const agyHomeDir = path.join(env.tmpDir, `agy-orch-route-${Date.now()}`);
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      agyHomeDir,
      acpClient,
      watchExternal: false,
      fetchModelsFn: async () => [],
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage();

      ws.sendJson({ type: 'session.new' });
      const syncNew = await ws.nextMessage();
      assert.equal(syncNew.type, 'state.sync');
      assert.equal(syncNew.sessionId, 'sess-created');

      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'gemini-pro-orchestrator-neon',
        orchestrator: {
          planner: 'Claude Opus 5.5 (High)',
          executor: 'Gemini 4 Hydrogen (High)',
        },
      });

      const cfgOrchEvt = await ws.nextMessage();
      assert.equal(cfgOrchEvt.type, 'config.updated');
      assert.equal(cfgOrchEvt.orchestrator.planner, 'Claude Opus 5.5 (High)');

      const syncAfterOrch = await ws.nextMessage();
      assert.equal(syncAfterOrch.type, 'state.sync');
      assert.equal(syncAfterOrch.modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(syncAfterOrch.effort, 'high');
      assert.equal(bridge.getBridgeState().modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(bridge.getBridgeState().effort, 'high');

      const logsAfterCfg = await acpClient.sendRequest('debug/get_logs', {});
      assert.deepEqual(logsAfterCfg.configLog.slice(-2), [
        { sessionId: 'sess-created', configId: 'model', value: 'claude-opus-5-5' },
        { sessionId: 'sess-created', configId: 'thought_level', value: 'high' },
      ]);

      ws.sendJson({
        type: 'session.prompt',
        sessionId: 'sess-created',
        prompt: 'EMIT_LIVE_V2_UPDATES',
      });
      const liveEvts = [];
      while (liveEvts.length < 3) {
        liveEvts.push(await ws.nextMessage());
      }
      assert.equal(liveEvts[0].type, 'config.updated');
      assert.equal(liveEvts[0].modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(liveEvts[0].effort, 'xhigh');
      assert.equal(
        liveEvts[0].configOptions.find((o) => o.id === 'model')?.currentValue,
        'gemini-pro-orchestrator-neon',
      );
      assert.equal(bridge.getBridgeState().modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(bridge.getBridgeState().effort, 'xhigh');

      ws.sendJson({
        type: 'orchestrator.config',
        orchestrator: {
          planner: 'Gemini 4 Neon (High)',
          executor: 'Gemini 4 Hydrogen (High)',
        },
      });
      const presetCfgEvt = await ws.nextMessage();
      assert.equal(presetCfgEvt.type, 'config.updated');
      const syncAfterPreset = await ws.nextMessage();
      assert.equal(syncAfterPreset.type, 'state.sync');
      assert.equal(syncAfterPreset.modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(syncAfterPreset.effort, '');

      const logsAfterPreset = await acpClient.sendRequest('debug/get_logs', {});
      assert.deepEqual(logsAfterPreset.configLog[logsAfterPreset.configLog.length - 1], {
        sessionId: 'sess-created',
        configId: 'model',
        value: 'gemini-pro-orchestrator-neon',
      });

      ws.sendJson({
        type: 'orchestrator.config',
        orchestrator: {
          planner: 'Claude Opus 5.5 (High)',
          executor: 'Gemini 4 Hydrogen (High)',
        },
      });
      await ws.nextMessage();
      const syncBackToClaude = await ws.nextMessage();
      assert.equal(syncBackToClaude.type, 'state.sync');
      assert.equal(syncBackToClaude.modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(syncBackToClaude.effort, 'high');

      ws.sendJson({
        type: 'session.resume',
        sessionId: 'sess-created',
      });
      let resumeSync = null;
      while (!resumeSync) {
        const msg = await ws.nextMessage();
        if (msg.type === 'state.sync') resumeSync = msg;
      }
      assert.equal(resumeSync.modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(resumeSync.effort, 'high');

      ws.sendJson({
        type: 'session.delete',
        sessionId: 'sess-created',
      });
      await ws.nextMessage();
      await ws.nextMessage();

      ws.sendJson({
        type: 'session.prompt',
        modelId: 'gemini-pro-orchestrator-neon',
        prompt: 'Fresh orchestrator turn',
      });
      const freshSync = await ws.nextMessage();
      assert.equal(freshSync.type, 'state.sync');
      assert.equal(freshSync.modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(freshSync.effort, 'high');

      let freshDone = await ws.nextMessage();
      while (freshDone.type !== 'turn.done') {
        freshDone = await ws.nextMessage();
      }
      assert.equal(freshDone.type, 'turn.done');

      const finalLogs = await acpClient.sendRequest('debug/get_logs', {});
      assert.deepEqual(finalLogs.configLog.slice(-2), [
        { sessionId: 'sess-created', configId: 'model', value: 'claude-opus-5-5' },
        { sessionId: 'sess-created', configId: 'thought_level', value: 'high' },
      ]);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('sleeps ACP automatically after last WebSocket client disconnects', async () => {
    const token = 'disconnect-sleep-token';
    let running = true;
    const sleepReasons = [];

    class StubAcpClient extends EventEmitter {
      getStatus() {
        return { running, initialized: running, sleeping: !running, pid: running ? 99 : null };
      }
      getPendingPermissions() {
        return [];
      }
      async ensureStarted() {
        running = true;
      }
      async sleep(reason) {
        sleepReasons.push(reason);
        running = false;
      }
      async close() {}
    }

    const stubAcp = new StubAcpClient();
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient: stubAcp,
      watchExternal: true,
      externalWatchIntervalMs: 25,
      backgroundExternalWatchIntervalMs: 40,
      backgroundAcpIdleSleepMs: 40,
      warmOnStart: false,
      fetchModelsFn: async () => [],
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage();
      ws.close();

      const deadline = Date.now() + 1_500;
      while (sleepReasons.length === 0 && Date.now() < deadline) {
        await new Promise((r) => setTimeout(r, 25));
      }

      assert.deepEqual(sleepReasons, ['background_idle']);
      assert.equal(stubAcp.getStatus().running, false);
    } finally {
      await bridge.stop();
    }
  });

  test('coalesces concurrent session.resume requests onto one in-flight ACP attach', async () => {
    const token = generateSessionToken();
    let resumeCalls = 0;
    class StubAttachAcpClient extends EventEmitter {
      getStatus() {
        return { running: true, initialized: true, sleeping: false, pid: 101 };
      }
      getPendingPermissions() {
        return [];
      }
      async ensureStarted() {}
      async sessionResume({ sessionId }) {
        resumeCalls += 1;
        await new Promise((r) => setTimeout(r, 80));
        return { sessionId, models: [], configOptions: [] };
      }
      async sessionList() {
        return { sessions: [] };
      }
      async close() {}
    }

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient: new StubAttachAcpClient(),
      watchExternal: false,
      warmOnStart: false,
      fetchModelsFn: async () => [],
    });

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage();

      ws.sendJson({ type: 'session.resume', sessionId: 'sess-concurrent' });
      ws.sendJson({ type: 'session.resume', sessionId: 'sess-concurrent' });

      const deadline = Date.now() + 2_000;
      let syncCount = 0;
      while (syncCount < 2 && Date.now() < deadline) {
        const msg = await ws.nextMessage();
        if (msg.type === 'state.sync' && msg.sessionId === 'sess-concurrent') {
          syncCount += 1;
        }
      }

      assert.equal(resumeCalls, 1);
      assert.equal(syncCount, 2);
      ws.close();
    } finally {
      await bridge.stop();
    }
  });

  test('populates state.models on /models fetch and serializes back-to-back orchestrator preset switches', async () => {
    const token = generateSessionToken();
    const agyHomeDir = path.join(env.tmpDir, `agy-orch-serial-${Date.now()}`);
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });
    const catalog = [
      { id: 'gemini-pro-orchestrator-neon', label: 'Orchestrator (Neon)', family: 'Orchestrator (Neon)', effort: '' },
      { id: 'gemini-pro-orchestrator', label: 'Orchestrator (Carbon)', family: 'Orchestrator (Carbon)', effort: '' },
      { id: 'gemini-4-neon-high', label: 'Gemini 4 Neon (High)', family: 'Gemini 4 Neon', effort: 'high' },
      { id: 'gemini-4-carbon-high', label: 'Gemini 4 Carbon (High)', family: 'Gemini 4 Carbon', effort: 'high' },
      { id: 'gemini-4-hydrogen-high', label: 'Gemini 4 Hydrogen (High)', family: 'Gemini 4 Hydrogen', effort: 'high' },
    ];
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      agyHomeDir,
      acpClient,
      watchExternal: false,
      warmOnStart: false,
      fetchModelsFn: async () => catalog,
    });

    try {
      const { port } = await bridge.start();
      const modelsRes = await httpRequest({
        port,
        urlPath: '/models',
        headers: { 'X-AGX-Token': token },
      });
      assert.equal(modelsRes.statusCode, 200);
      assert.equal(bridge.getBridgeState().models.length, catalog.length);

      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage();

      ws.sendJson({ type: 'session.new' });
      const syncNew = await ws.nextMessage();
      assert.equal(syncNew.sessionId, 'sess-created');

      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'gemini-pro-orchestrator-neon',
        orchestrator: {
          planner: 'Gemini 4 Neon (High)',
          executor: 'Gemini 4 Hydrogen (High)',
        },
      });
      while (true) {
        const m = await ws.nextMessage();
        if (m.type === 'state.sync' && m.modelId === 'gemini-pro-orchestrator-neon') break;
      }

      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'gemini-pro-orchestrator',
        orchestrator: {
          planner: 'Gemini 4 Carbon (High)',
          executor: 'Gemini 4 Hydrogen (High)',
        },
      });
      ws.sendJson({
        type: 'session.config',
        sessionId: 'sess-created',
        modelId: 'gemini-pro-orchestrator-neon',
        orchestrator: {
          planner: 'Gemini 4 Neon (High)',
          executor: 'Gemini 4 Hydrogen (High)',
        },
      });

      let syncCount = 0;
      while (syncCount < 2) {
        const m = await ws.nextMessage();
        if (m.type === 'state.sync') syncCount += 1;
      }

      assert.equal(bridge.getBridgeState().modelId, 'gemini-pro-orchestrator-neon');
      assert.equal(bridge.getBridgeState().orchestrator.planner, 'Gemini 4 Neon (High)');

      const logs = await acpClient.sendRequest('debug/get_logs', {});
      const modelValues = logs.configLog.filter((c) => c.configId === 'model').map((c) => c.value);
      assert.equal(modelValues.includes('gemini-4-neon'), false);
      assert.equal(modelValues.includes('gemini-4-carbon'), false);
      assert.deepEqual(modelValues.slice(-3), [
        'gemini-pro-orchestrator-neon',
        'gemini-pro-orchestrator',
        'gemini-pro-orchestrator-neon',
      ]);

      ws.close();
    } finally {
      await bridge.stop();
      await acpClient.close();
      fs.rmSync(agyHomeDir, { recursive: true, force: true });
    }
  });

  test('transparently retries session.new, session.resume, session.config, and pre-progress session.prompt after auth_changed recycle', async () => {
    assert.equal(isAcpExitedError(new Error('ACP child process terminated (auth_changed)')), true);
    assert.equal(isAcpExitedError(new Error('ACP child process terminated (background_idle)')), true);
    assert.equal(isAcpExitedError(new Error('ACP child process terminated (closed)')), false);

    const token = generateSessionToken();
    const makeConfigOptions = (modelValue = 'gemini-4-neon') => [
      {
        id: 'model',
        category: 'model',
        currentValue: modelValue,
        options: [
          { value: 'gemini-4-neon', name: 'Gemini 4 Neon' },
          { value: 'gemini-4-carbon', name: 'Gemini 4 Carbon' },
        ],
      },
    ];

    class StubAuthRecycleAcpClient extends EventEmitter {
      constructor() {
        super();
        this.newCalls = 0;
        this.resumeCalls = 0;
        this.setConfigCalls = 0;
        this.promptCalls = 0;
        this.ensureStartedCalls = 0;
        this.initialized = true;
      }

      getStatus() {
        return {
          running: this.initialized,
          initialized: this.initialized,
          sleeping: false,
          closed: false,
          agentInfo: { version: '1.5.18' },
          pendingRequestCount: 0,
          pendingPermissionCount: 0,
        };
      }

      getPendingPermissions() {
        return [];
      }

      async ensureStarted() {
        this.ensureStartedCalls += 1;
        this.initialized = true;
        return { agentInfo: { version: '1.5.18' }, protocolVersion: 1 };
      }

      async sessionList() {
        return { sessions: [{ sessionId: 'sess-recycled', cwd: '/root/workspaces', title: 'Recycled' }] };
      }

      async sessionNew(params) {
        this.newCalls += 1;
        if (this.newCalls === 1) {
          this.initialized = false;
          throw new Error('ACP child process terminated (auth_changed)');
        }
        this.initialized = true;
        return {
          sessionId: 'sess-recycled',
          cwd: params.cwd ?? '/root/workspaces',
          configOptions: makeConfigOptions('gemini-4-neon'),
        };
      }

      async sessionResume(params) {
        this.resumeCalls += 1;
        if (this.resumeCalls === 1) {
          this.initialized = false;
          throw new Error('ACP child process terminated (auth_changed)');
        }
        this.initialized = true;
        return {
          sessionId: params.sessionId,
          configOptions: makeConfigOptions('gemini-4-neon'),
        };
      }

      async sessionSetConfig(params) {
        this.setConfigCalls += 1;
        if (this.setConfigCalls === 1) {
          this.initialized = false;
          throw new Error('ACP child process terminated (auth_changed)');
        }
        this.initialized = true;
        return { configOptions: makeConfigOptions(params.value) };
      }

      async sessionPrompt(params) {
        this.promptCalls += 1;
        if (this.promptCalls === 1) {
          this.initialized = false;
          throw new Error('ACP child process terminated (auth_changed)');
        }
        this.initialized = true;
        this.emit('event', { type: 'text.delta', sessionId: params.sessionId, delta: 'Clean reply' });
        this.emit('event', { type: 'turn.done', sessionId: params.sessionId, stopReason: 'end_turn' });
        return { stopReason: 'end_turn' };
      }

      async close() {}
    }

    const stubAcp = new StubAuthRecycleAcpClient();
    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient: stubAcp,
      watchExternal: false,
      fetchModelsFn: async () => [],
    });

    const nextNonError = async (ws, predicate) => {
      for (let i = 0; i < 12; i += 1) {
        const msg = await ws.nextMessage(2000);
        if (msg.type === 'error') {
          throw new Error(`Unexpected WS error: ${msg.code}: ${msg.message}`);
        }
        if (predicate(msg)) return msg;
      }
      throw new Error('Timed out waiting for expected WS event');
    };

    try {
      const { port } = await bridge.start();
      const ws = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws.nextMessage(); // initial state.sync

      ws.sendJson({ type: 'session.new', cwd: '/root/workspaces' });
      const createdSync = await nextNonError(ws, (m) => m.type === 'state.sync' && m.sessionId === 'sess-recycled');
      assert.equal(createdSync.sessionId, 'sess-recycled');
      assert.equal(stubAcp.newCalls, 2);

      ws.sendJson({ type: 'session.resume', sessionId: 'sess-recycled', cwd: '/root/workspaces' });
      await nextNonError(ws, (m) => m.type === 'turn.done' && m.stopReason === 'session_loaded');
      await nextNonError(ws, (m) => m.type === 'state.sync' && m.sessionId === 'sess-recycled');
      assert.equal(stubAcp.resumeCalls, 2);

      ws.sendJson({ type: 'session.config', sessionId: 'sess-recycled', modelId: 'gemini-4-carbon' });
      const configSync = await nextNonError(ws, (m) => m.type === 'state.sync' && m.modelId === 'gemini-4-carbon');
      assert.equal(configSync.modelId, 'gemini-4-carbon');
      assert.equal(stubAcp.setConfigCalls, 2);
      assert.equal(stubAcp.resumeCalls, 3);

      ws.sendJson({ type: 'session.prompt', sessionId: 'sess-recycled', prompt: 'hello after recycle' });
      const promptDone = await nextNonError(ws, (m) => m.type === 'turn.done' && m.stopReason === 'end_turn');
      assert.equal(promptDone.stopReason, 'end_turn');
      assert.equal(stubAcp.promptCalls, 2);
      assert.equal(stubAcp.resumeCalls, 4);

      ws.close();
    } finally {
      await bridge.stop();
    }
  });
});
