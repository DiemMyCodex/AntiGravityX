import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';

import { AcpClient } from '../src/acp-client.mjs';
import {
  createBridgeServer,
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

describe('server.mjs sessions, live transcript sync, lifecycle & swarm', () => {
  test('session.load and session.resume replay history, update state, and always broadcast turn.done(session_loaded) + state.sync', async () => {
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
    const metaPath = path.join(env.tmpDir, 'meta', 'session-meta.json');
    const agyHomeDir = path.join(env.tmpDir, 'agy-home');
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
      args: [env.mockAcpPath],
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

  test('syncs newly created sessions immediately and tails external CLI transcript updates live', async () => {
    const agyHome = path.join(env.tmpDir, 'agy-live-sync');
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
      args: [env.mockAcpPath],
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

  test('client.lifecycle throttles external polling in background and resumes immediately on foreground', async () => {
    const agyHome = path.join(env.tmpDir, 'agy-bg-lifecycle');
    const brainRoot = path.join(agyHome, 'brain', 'sess-created', '.system_generated', 'logs');
    fs.mkdirSync(brainRoot, { recursive: true });
    const transcriptPath = path.join(brainRoot, 'transcript.jsonl');
    fs.writeFileSync(transcriptPath, '', 'utf8');

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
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

  test('serves live swarm snapshot from .system_generated/swarm via GET /swarm', async () => {
    const agyHome = path.join(env.tmpDir, 'agy-swarm-home');
    const swarmDir = path.join(agyHome, 'brain', 'sess-swarm-1', '.system_generated', 'swarm');
    fs.mkdirSync(swarmDir, { recursive: true });
    fs.writeFileSync(
      path.join(swarmDir, 'swarm.json'),
      JSON.stringify({ version: 1, backend: 'local', swarm_id: 'sess-swarm-1' }),
      'utf8',
    );
    const workerLogsDir = path.join(agyHome, 'brain', 'worker-conv-1', '.system_generated', 'logs');
    fs.mkdirSync(workerLogsDir, { recursive: true });
    fs.writeFileSync(
      path.join(workerLogsDir, 'transcript.jsonl'),
      `${JSON.stringify({
        step_index: 1,
        source: 'MODEL',
        type: 'PLANNER_RESPONSE',
        tool_calls: [{ name: 'edit_file', args: { Path: '/tmp/src/anatomy.rs' } }],
      })}\n`,
      'utf8',
    );
    fs.writeFileSync(
      path.join(swarmDir, 'members.json'),
      JSON.stringify({
        title: 'Demo Swarm',
        members: {
          coordinator: { role: 'coordinator', wake_mode: 'working', killed: false, model: 'gemini-4-neon-high', last_read_seq: 1 },
          verifier: { role: 'worker', wake_mode: 'mentions', killed: false, model: 'gemini-4-neon-high', last_read_seq: 1, conversation_id: 'worker-conv-1' },
          intruder: { role: 'worker', wake_mode: 'mentions', killed: false, model: 'gemini-4-neon-high', last_read_seq: 0, conversation_id: '../../etc/passwd' },
        },
      }),
      'utf8',
    );
    fs.writeFileSync(
      path.join(swarmDir, 'plan.json'),
      JSON.stringify({
        goal: { title: 'Ship Swarm UI', line: 'Add dedicated board and dismiss bar.' },
        tasks: { verifier: 'Audit build and tests' },
        threads: [{ id: 't1', title: 'UI', goal: 'Render board', tasks: ['verifier'], status: 'moving' }],
      }),
      'utf8',
    );
    fs.writeFileSync(
      path.join(swarmDir, 'board.jsonl'),
      [
        JSON.stringify({ seq: 1, agent: 'coordinator', text: '@verifier @intruder check build', time: '2026-11-27 06:00:00', kind: 'brief' }),
        JSON.stringify({ seq: 2, agent: 'verifier', text: '@coordinator [done] Verified tests', time: '2026-11-27 06:05:10', kind: 'post' }),
      ].join('\n') + '\n',
      'utf8',
    );

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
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
      assert.equal(res.json.swarm.totalMessages, 2);
      assert.ok(res.json.swarm.startedAtMs > 0);
      assert.ok(res.json.swarm.updatedAtMs > res.json.swarm.startedAtMs);
      assert.equal(res.json.swarm.members.length, 3);
      assert.equal(res.json.swarm.members[0].state, 'working');
      assert.equal(res.json.swarm.members[0].lastPostSeq, 1);
      assert.equal(res.json.swarm.members[1].state, 'waiting');
      assert.equal(res.json.swarm.members[1].activity, 'Edit anatomy.rs');
      assert.equal(res.json.swarm.members[1].lastPostSeq, 2);
      assert.equal(res.json.swarm.members[2].activity, '');
      assert.equal(res.json.swarm.threads[0].status, 'moving');
      assert.equal(res.json.swarm.messages.length, 2);
      assert.deepEqual(res.json.swarm.messages[0].mentions, ['verifier', 'intruder']);
      assert.deepEqual(res.json.swarm.messages[1].mentions, ['coordinator']);
      assert.equal(res.json.swarm.messages[0].seq, 1);
    } finally {
      await bridge.stop();
      await acpClient.close();
    }
  });

  test('broadcasts live swarm.updated during active session.prompt turns from no-swarm state', async () => {
    const agyHome = path.join(env.tmpDir, 'agy-swarm-active-turn');
    fs.mkdirSync(agyHome, { recursive: true });

    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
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

  test('coalesces concurrent session.list requests into a single ACP sessionList call', async () => {
    const token = generateSessionToken();
    const acpClient = new AcpClient({
      command: process.execPath,
      args: [env.mockAcpPath],
      idleTimeoutMs: 60_000,
    });

    let sessionListCalls = 0;
    let releaseList;
    const listGate = new Promise((resolve) => {
      releaseList = resolve;
    });
    const origSessionList = acpClient.sessionList.bind(acpClient);
    acpClient.sessionList = async (params) => {
      sessionListCalls += 1;
      await listGate;
      return origSessionList(params);
    };

    const bridge = createBridgeServer({
      host: '127.0.0.1',
      port: 0,
      token,
      acpClient,
    });

    try {
      const { port } = await bridge.start();
      const ws1 = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      const ws2 = await connectTestWs({ port, pathWithQuery: `/ws?token=${encodeURIComponent(token)}` });
      await ws1.nextMessage();
      await ws2.nextMessage();

      ws1.sendJson({ type: 'session.list' });
      ws2.sendJson({ type: 'session.list' });
      await new Promise((r) => setTimeout(r, 30));
      assert.equal(sessionListCalls, 1);

      releaseList();
      const [evt1, evt2] = await Promise.all([ws1.nextMessage(), ws2.nextMessage()]);
      assert.equal(evt1.type, 'session.list');
      assert.equal(evt2.type, 'session.list');
      assert.equal(evt1.sessions.length, 2);
      assert.equal(evt2.sessions.length, 2);

      ws1.close();
      ws2.close();
    } finally {
      releaseList?.();
      await bridge.stop();
      await acpClient.close();
    }
  });
});
