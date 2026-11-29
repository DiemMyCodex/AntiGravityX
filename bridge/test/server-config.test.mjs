import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

import { AcpClient } from '../src/acp-client.mjs';
import {
  createBridgeServer,
  generateSessionToken,
  resolveAcpEffortValue,
} from '../src/server.mjs';
import {
  connectTestWs,
  createServerTestEnv,
} from './helpers/server-harness.mjs';

let env;

before(() => {
  env = createServerTestEnv();
});

after(() => {
  env?.cleanup();
});

describe('server.mjs session.config, effort clamping & mid-batch suppression', () => {
  test('applies session.config via session/set_config_option, emits config_warning on -32601/-32602, and keeps session.prompt clean', async () => {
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

  test('suppresses intermediate config.updated echoes during session.config batch so effort does not bounce', async () => {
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
    const agyHomeDir = path.join(env.tmpDir, `agy-home-config-${Date.now()}`);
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
      fs.rmSync(agyHomeDir, { recursive: true, force: true });
    }
  });
});
