import crypto from 'node:crypto';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { EventEmitter } from 'node:events';

import { AcpClient, AcpRpcError, redactSecrets } from './acp-client.mjs';
import { AuthManager } from './auth.mjs';
import { fetchLiveModels } from './models.mjs';
import { aggregateStats } from './stats.mjs';

export const DEFAULT_HOST = '127.0.0.1';
export const DEFAULT_PORT = 47291;
export const TOKEN_HEADER = 'x-agx-token';
export const TOKEN_QUERY_PARAM = 'token';
export const DEFAULT_TOKEN_DIR = path.join(os.homedir(), '.gemini', 'antigravityx');
export const DEFAULT_TOKEN_PATH = path.join(DEFAULT_TOKEN_DIR, 'bridge.token');
export const DEFAULT_PID_PATH = path.join(DEFAULT_TOKEN_DIR, 'bridge.pid');

const ALLOWED_LOOPBACK_HOSTS = new Set(['127.0.0.1', 'localhost', '::1']);
const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
const MAX_WS_PAYLOAD_BYTES = 4 * 1024 * 1024;
const MAX_HTTP_BODY_BYTES = 1 * 1024 * 1024;

/**
 * Assert that the configured bind host is strictly loopback (never wildcard or LAN interfaces).
 * @param {string} host
 */
export function assertLoopbackHost(host) {
  const normalized = String(host ?? '').trim().toLowerCase();
  if (!ALLOWED_LOOPBACK_HOSTS.has(normalized)) {
    throw new Error(`Bridge server must bind strictly to loopback (127.0.0.1), refused host "${host}"`);
  }
  return normalized;
}

/**
 * Generate a 32-byte cryptographically random hex session token.
 * @returns {string}
 */
export function generateSessionToken() {
  return crypto.randomBytes(32).toString('hex');
}

/**
 * Persist token to disk with strict 0600 permissions (0700 parent dir).
 * @param {string} tokenPath
 * @param {string} token
 */
export function writeTokenFile(tokenPath, token) {
  const dir = path.dirname(tokenPath);
  fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
  fs.writeFileSync(tokenPath, `${token}\n`, { encoding: 'utf8', mode: 0o600 });
  fs.chmodSync(tokenPath, 0o600);
}

/**
 * Constant-time token comparison.
 * @param {string} expected
 * @param {string | null | undefined} candidate
 * @returns {boolean}
 */
export function verifyToken(expected, candidate) {
  if (typeof expected !== 'string' || expected.length === 0) return false;
  if (typeof candidate !== 'string' || candidate.length === 0) return false;
  const a = Buffer.from(expected, 'utf8');
  const b = Buffer.from(candidate.trim(), 'utf8');
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}

/**
 * Extract auth token from HTTP headers or query string.
 * @param {http.IncomingMessage} req
 * @param {URL} parsedUrl
 * @returns {string | null}
 */
function extractRequestToken(req, parsedUrl) {
  const headerToken = req.headers[TOKEN_HEADER];
  if (typeof headerToken === 'string' && headerToken.trim()) {
    return headerToken.trim();
  }
  const authHeader = req.headers.authorization;
  if (typeof authHeader === 'string' && /^Bearer\s+/i.test(authHeader)) {
    return authHeader.replace(/^Bearer\s+/i, '').trim();
  }
  const queryToken = parsedUrl.searchParams.get(TOKEN_QUERY_PARAM);
  if (queryToken && queryToken.trim()) {
    return queryToken.trim();
  }
  return null;
}

/**
 * Convert structured ACP diff `{ path, oldText, newText }` or string into a unified diff string.
 * @param {unknown} diff
 * @returns {string | null}
 */
export function formatUnifiedDiff(diff) {
  if (!diff) return null;
  if (typeof diff === 'string') return diff;
  if (typeof diff !== 'object') return null;

  const targetPath = typeof diff.path === 'string' && diff.path ? diff.path : 'file';
  const oldText = typeof diff.oldText === 'string' ? diff.oldText : '';
  const newText = typeof diff.newText === 'string' ? diff.newText : '';

  const lines = [`--- a/${targetPath}`, `+++ b/${targetPath}`];
  if (oldText) {
    for (const line of oldText.split('\n')) {
      lines.push(`-${line}`);
    }
  }
  if (newText) {
    for (const line of newText.split('\n')) {
      lines.push(`+${line}`);
    }
  }
  return lines.join('\n');
}

/**
 * Convert ACP `rawOutput` and/or `content` blocks into a clean redacted display string.
 * @param {unknown} rawOutput
 * @param {unknown} content
 * @returns {string}
 */
export function formatToolOutput(rawOutput, content) {
  if (typeof rawOutput === 'string' && rawOutput.length > 0) {
    return redactSecrets(rawOutput);
  }
  if (rawOutput && typeof rawOutput === 'object') {
    if (typeof rawOutput.output === 'string') return redactSecrets(rawOutput.output);
    if (typeof rawOutput.text === 'string') return redactSecrets(rawOutput.text);
    if (typeof rawOutput.stdout === 'string' || typeof rawOutput.stderr === 'string') {
      const parts = [];
      if (rawOutput.stdout) parts.push(String(rawOutput.stdout));
      if (rawOutput.stderr) parts.push(String(rawOutput.stderr));
      return redactSecrets(parts.join('\n').trim());
    }
    try {
      return redactSecrets(JSON.stringify(rawOutput));
    } catch {
      return '';
    }
  }
  if (typeof content === 'string') {
    return redactSecrets(content);
  }
  if (Array.isArray(content)) {
    const texts = [];
    for (const block of content) {
      if (typeof block === 'string') texts.push(block);
      else if (block && typeof block.text === 'string') texts.push(block.text);
      else if (block && block.content && typeof block.content.text === 'string') texts.push(block.content.text);
    }
    if (texts.length > 0) return redactSecrets(texts.join('\n'));
  }
  return '';
}

/**
 * Map ACP tool status string into Android `ToolCallStatus` wire values.
 * @param {unknown} rawStatus
 * @returns {string}
 */
function mapToolStatus(rawStatus) {
  const s = String(rawStatus ?? '').toLowerCase();
  if (s === 'completed' || s === 'done' || s === 'success') return 'completed';
  if (s === 'failed' || s === 'error') return 'failed';
  if (s === 'denied' || s === 'cancelled' || s === 'canceled') return 'denied';
  if (s === 'pending_approval') return 'pending_approval';
  return 'running';
}

/**
 * Normalize an AcpClient structured event into exact 1:1 `BridgeClient.kt` WebSocket JSON format.
 * @param {Record<string, any>} evt
 * @param {{ sessionId?: string | null, messageId?: string }} [ctx]
 * @returns {Record<string, any>}
 */
export function normalizeEventForWs(evt, ctx = {}) {
  const sessionId = evt.sessionId ?? ctx.sessionId ?? '';
  const messageId = evt.messageId ?? ctx.messageId ?? '';

  switch (evt.type) {
    case 'thought.delta':
      return {
        type: 'thought.delta',
        sessionId,
        messageId,
        delta: evt.text ?? evt.delta ?? '',
      };

    case 'text.delta':
      return {
        type: 'text.delta',
        sessionId,
        messageId,
        delta: evt.text ?? evt.delta ?? '',
      };

    case 'tool.call': {
      const status = mapToolStatus(evt.status);
      const rawInput = evt.rawInput ?? evt.arguments ?? null;
      let argumentsSummary = '';
      if (typeof rawInput === 'string') {
        argumentsSummary = redactSecrets(rawInput);
      } else if (rawInput && typeof rawInput === 'object') {
        argumentsSummary = redactSecrets(
          rawInput.path ?? rawInput.command ?? rawInput.CommandLine ?? JSON.stringify(rawInput),
        );
      } else if (Array.isArray(evt.locations) && evt.locations[0]?.path) {
        argumentsSummary = String(evt.locations[0].path);
      }

      return {
        type: 'tool.call',
        sessionId,
        callId: String(evt.toolCallId ?? evt.callId ?? ''),
        name: String(evt.kind ?? evt.name ?? evt.title ?? 'tool'),
        title: String(evt.title ?? evt.kind ?? 'Tool Call'),
        argumentsSummary,
        output: formatToolOutput(evt.rawOutput, evt.content),
        diff: formatUnifiedDiff(evt.diff),
        status,
        isError: status === 'failed',
      };
    }

    case 'tool.result': {
      const status = mapToolStatus(evt.status ?? 'completed');
      const isError = Boolean(evt.isError) || status === 'failed';
      return {
        type: 'tool.result',
        sessionId,
        callId: String(evt.toolCallId ?? evt.callId ?? ''),
        output: formatToolOutput(evt.rawOutput ?? evt.output, evt.content),
        diff: formatUnifiedDiff(evt.diff),
        isError,
        status,
      };
    }

    case 'permission.request': {
      const toolCall = evt.toolCall && typeof evt.toolCall === 'object' ? evt.toolCall : {};
      const rawInput = toolCall.rawInput ?? toolCall.raw_input ?? evt.raw?.rawInput ?? null;
      const commandOrPath = typeof evt.commandOrPath === 'string'
        ? evt.commandOrPath
        : typeof rawInput === 'string'
          ? rawInput
          : rawInput && typeof rawInput === 'object'
            ? String(rawInput.command ?? rawInput.CommandLine ?? rawInput.path ?? '')
            : '';

      const options = Array.isArray(evt.options)
        ? evt.options
            .filter((o) => o && typeof o.optionId === 'string')
            .map((o) => ({
              optionId: o.optionId,
              label: String(o.label ?? o.name ?? o.optionId),
              kind: String(o.kind ?? ''),
            }))
        : [];

      return {
        type: 'permission.request',
        requestId: String(evt.requestId ?? ''),
        sessionId,
        toolCallId: String(toolCall.toolCallId ?? toolCall.id ?? evt.toolCallId ?? ''),
        toolName: String(toolCall.kind ?? toolCall.name ?? evt.kind ?? evt.title ?? 'tool'),
        summary: String(evt.title ?? toolCall.title ?? 'Permission requested'),
        commandOrPath: redactSecrets(commandOrPath),
        diff: formatUnifiedDiff(evt.diff ?? toolCall.diff),
        options,
      };
    }

    case 'context.usage': {
      const inputTokens = Number(evt.inputTokens ?? 0);
      const cacheReadTokens = Number(evt.cacheReadTokens ?? 0);
      const outputTokens = Number(evt.outputTokens ?? 0);
      const rawTotal = Number(evt.totalTokens ?? evt.usedTokens ?? 0);
      const sumTokens = inputTokens + cacheReadTokens + outputTokens;
      const totalTokens = rawTotal > 0 ? rawTotal : sumTokens;
      const maxTokens = Number(evt.maxTokens ?? 512_000);
      return {
        type: 'context.usage',
        sessionId,
        inputTokens,
        cacheReadTokens,
        outputTokens,
        totalTokens,
        maxTokens,
      };
    }

    case 'turn.done': {
      let usage = null;
      if (evt.usage && typeof evt.usage === 'object') {
        const u = evt.usage;
        const inputTokens = Number(u.inputTokens ?? u.input_tokens ?? 0);
        const cacheReadTokens = Number(u.cacheReadTokens ?? u.cache_read_tokens ?? 0);
        const outputTokens = Number(u.outputTokens ?? u.output_tokens ?? 0);
        const rawTotal = Number(u.totalTokens ?? u.total_tokens ?? u.usedTokens ?? u.used_tokens ?? 0);
        const sumTokens = inputTokens + cacheReadTokens + outputTokens;
        usage = {
          inputTokens,
          cacheReadTokens,
          outputTokens,
          totalTokens: rawTotal > 0 ? rawTotal : sumTokens,
          maxTokens: Number(u.maxTokens ?? u.max_tokens ?? 512_000),
        };
      }
      return {
        type: 'turn.done',
        sessionId,
        stopReason: String(evt.stopReason ?? 'end_turn'),
        ...(usage ? { usage } : {}),
      };
    }

    default: {
      const rawType = String(evt.rawType ?? evt.type ?? 'unknown.event');
      let payloadStr;
      try {
        payloadStr = typeof evt.payload === 'string'
          ? evt.payload
          : JSON.stringify(evt.payload ?? evt.raw ?? evt);
      } catch {
        payloadStr = String(evt.payload ?? '');
      }
      return {
        type: 'unknown.event',
        rawType,
        payload: redactSecrets(payloadStr),
      };
    }
  }
}

/**
 * Encode an unmasked RFC 6455 server->client WebSocket frame.
 * @param {number} opcode
 * @param {Buffer} payload
 * @returns {Buffer}
 */
function encodeWsFrame(opcode, payload) {
  const len = payload.length;
  let header;

  if (len < 126) {
    header = Buffer.allocUnsafe(2);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = len;
  } else if (len < 65536) {
    header = Buffer.allocUnsafe(4);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.allocUnsafe(10);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }

  return Buffer.concat([header, payload]);
}

/**
 * Native Node.js RFC 6455 WebSocket server connection (zero external dependencies).
 */
export class WsConnection extends EventEmitter {
  /**
   * @param {import('node:net').Socket} socket
   * @param {Buffer} [initialHead]
   */
  constructor(socket, initialHead = Buffer.alloc(0)) {
    super();
    this.socket = socket;
    this.closed = false;
    this._buffer = Buffer.alloc(0);
    this._fragmentOpcode = 0;
    /** @type {Buffer[]} */
    this._fragments = [];

    socket.on('data', (chunk) => this._onData(chunk));
    socket.on('close', () => this._handleSocketClose());
    socket.on('end', () => this._handleSocketClose());
    socket.on('error', (err) => {
      this.emit('error', err);
      this._handleSocketClose();
    });

    if (initialHead && initialHead.length > 0) {
      this._onData(initialHead);
    }
  }

  /**
   * @param {string} text
   */
  sendText(text) {
    if (this.closed || this.socket.destroyed) return false;
    try {
      this.socket.write(encodeWsFrame(0x1, Buffer.from(text, 'utf8')));
      return true;
    } catch {
      return false;
    }
  }

  /**
   * @param {Record<string, any>} obj
   */
  sendJson(obj) {
    return this.sendText(JSON.stringify(obj));
  }

  /**
   * @param {number} [code]
   * @param {string} [reason]
   */
  close(code = 1000, reason = '') {
    if (this.closed) return;
    this.closed = true;
    try {
      const reasonBuf = Buffer.from(reason, 'utf8');
      const payload = Buffer.allocUnsafe(2 + reasonBuf.length);
      payload.writeUInt16BE(code, 0);
      reasonBuf.copy(payload, 2);
      if (!this.socket.destroyed) {
        this.socket.end(encodeWsFrame(0x8, payload));
      }
    } catch {
      this.socket.destroy();
    }
    this.emit('close');
  }

  /**
   * @param {Buffer} chunk
   */
  _onData(chunk) {
    if (this.closed) return;
    this._buffer = this._buffer.length === 0 ? Buffer.from(chunk) : Buffer.concat([this._buffer, chunk]);

    while (this._buffer.length >= 2) {
      const b0 = this._buffer[0];
      const b1 = this._buffer[1];
      const fin = (b0 & 0x80) !== 0;
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let payloadLen = b1 & 0x7f;
      let offset = 2;

      if (payloadLen === 126) {
        if (this._buffer.length < 4) return;
        payloadLen = this._buffer.readUInt16BE(2);
        offset = 4;
      } else if (payloadLen === 127) {
        if (this._buffer.length < 10) return;
        const bigLen = this._buffer.readBigUInt64BE(2);
        if (bigLen > BigInt(MAX_WS_PAYLOAD_BYTES)) {
          this.close(1009, 'Message too large');
          return;
        }
        payloadLen = Number(bigLen);
        offset = 10;
      }

      if (payloadLen > MAX_WS_PAYLOAD_BYTES) {
        this.close(1009, 'Message too large');
        return;
      }

      const maskBytes = masked ? 4 : 0;
      const frameLen = offset + maskBytes + payloadLen;
      if (this._buffer.length < frameLen) return;

      let maskKey = null;
      if (masked) {
        maskKey = this._buffer.subarray(offset, offset + 4);
        offset += 4;
      }

      const payload = Buffer.allocUnsafe(payloadLen);
      this._buffer.copy(payload, 0, offset, offset + payloadLen);
      this._buffer = this._buffer.subarray(frameLen);

      if (maskKey) {
        for (let i = 0; i < payload.length; i += 1) {
          payload[i] ^= maskKey[i & 3];
        }
      }

      this._handleFrame(fin, opcode, payload);
    }
  }

  /**
   * @param {boolean} fin
   * @param {number} opcode
   * @param {Buffer} payload
   */
  _handleFrame(fin, opcode, payload) {
    // Control frames (Close=0x8, Ping=0x9, Pong=0xA)
    if (opcode === 0x8) {
      this.close(1000, 'Normal closure');
      return;
    }
    if (opcode === 0x9) {
      if (!this.closed && !this.socket.destroyed) {
        this.socket.write(encodeWsFrame(0xA, payload));
      }
      return;
    }
    if (opcode === 0xA) {
      return;
    }

    if (opcode === 0x1 || opcode === 0x2) {
      if (fin) {
        if (opcode === 0x1) {
          this.emit('message', payload.toString('utf8'));
        }
      } else {
        this._fragmentOpcode = opcode;
        this._fragments = [payload];
      }
      return;
    }

    if (opcode === 0x0 && this._fragmentOpcode !== 0) {
      this._fragments.push(payload);
      if (fin) {
        const combined = Buffer.concat(this._fragments);
        const origOpcode = this._fragmentOpcode;
        this._fragmentOpcode = 0;
        this._fragments = [];
        if (origOpcode === 0x1) {
          this.emit('message', combined.toString('utf8'));
        }
      }
    }
  }

  _handleSocketClose() {
    if (this.closed) return;
    this.closed = true;
    this.emit('close');
  }
}

/**
 * Send JSON HTTP response.
 * @param {http.ServerResponse} res
 * @param {number} statusCode
 * @param {Record<string, any>} payload
 */
function sendJsonResponse(res, statusCode, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

/**
 * Drain request body safely up to MAX_HTTP_BODY_BYTES.
 * @param {http.IncomingMessage} req
 * @returns {Promise<string>}
 */
function readRequestBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on('data', (chunk) => {
      size += chunk.length;
      if (size > MAX_HTTP_BODY_BYTES) {
        reject(new Error('Request body too large'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

/**
 * Create the AntiGravityX loopback HTTP + WebSocket bridge server.
 * @param {Object} [options]
 * @param {string} [options.host]
 * @param {number} [options.port]
 * @param {string} [options.token]
 * @param {string | null} [options.tokenPath]
 * @param {string} [options.cwd]
 * @param {string} [options.brainDir]
 * @param {AcpClient} [options.acpClient]
 * @param {AuthManager} [options.authManager]
 * @param {typeof fetchLiveModels} [options.fetchModelsFn]
 * @param {typeof aggregateStats} [options.aggregateStatsFn]
 */
export function createBridgeServer(options = {}) {
  const host = assertLoopbackHost(options.host ?? DEFAULT_HOST);
  const port = options.port ?? DEFAULT_PORT;
  const token = options.token ?? generateSessionToken();
  const tokenPath = options.tokenPath === undefined ? null : options.tokenPath;
  const cwd = options.cwd ?? process.cwd();
  const brainDir = options.brainDir;

  const ownsAcpClient = !options.acpClient;
  const ownsAuthManager = !options.authManager;
  const acpClient = options.acpClient ?? new AcpClient({ cwd });
  const authManager = options.authManager ?? new AuthManager({ cwd });
  const fetchModelsFn = options.fetchModelsFn ?? fetchLiveModels;
  const aggregateStatsFn = options.aggregateStatsFn ?? aggregateStats;

  /** @type {Set<WsConnection>} */
  const clients = new Set();

  const state = {
    sessionId: null,
    cwd,
    modelId: '',
    effort: 'medium',
    mode: 'default',
    authenticated: false,
    agyVersion: '',
    protocolVersion: 1,
    sessions: [],
    currentMessageId: '',
  };

  let messageSeq = 1;

  /**
   * @param {Record<string, any>} payload
   */
  function broadcast(payload) {
    const encoded = JSON.stringify(payload);
    for (const ws of clients) {
      ws.sendText(encoded);
    }
  }

  /**
   * @param {WsConnection} ws
   * @param {string} code
   * @param {string} message
   * @param {boolean} [recoverable]
   */
  function sendWsError(ws, code, message, recoverable = true) {
    ws.sendJson({
      type: 'error',
      code,
      message: redactSecrets(message),
      recoverable,
    });
  }

  /**
   * Build `state.sync` event aligned with `BridgeProtocol.parseStateSync`.
   */
  function buildStateSync() {
    const acpStatus = acpClient.getStatus();
    return {
      type: 'state.sync',
      sessionId: state.sessionId,
      cwd: state.cwd,
      modelId: state.modelId,
      effort: state.effort,
      mode: state.mode,
      authenticated: state.authenticated,
      agyVersion: acpStatus.agentInfo?.version ?? state.agyVersion,
      sessions: state.sessions,
    };
  }

  /**
   * Probe ACP initialize + session/list to determine live agy version and auth state.
   */
  async function probeHealth() {
    let ok = true;
    let agyVersion = state.agyVersion;
    let protocolVersion = state.protocolVersion;
    let authenticated = state.authenticated;

    try {
      const initRes = await acpClient.ensureStarted();
      agyVersion = initRes?.agentInfo?.version ?? acpClient.getStatus().agentInfo?.version ?? '';
      protocolVersion = Number(initRes?.protocolVersion ?? 1);
      state.agyVersion = agyVersion;
      state.protocolVersion = protocolVersion;

      try {
        const listRes = await acpClient.sessionList({});
        authenticated = true;
        if (Array.isArray(listRes?.sessions)) {
          state.sessions = listRes.sessions;
        }
      } catch (err) {
        if (err instanceof AcpRpcError && err.isAuthRequired) {
          authenticated = false;
        } else {
          // Non-auth error on session/list does not mean server itself is down
          authenticated = state.authenticated;
        }
      }
      state.authenticated = authenticated;
    } catch {
      ok = false;
    }

    return {
      ok,
      agyVersion,
      protocolVersion,
      authenticated,
    };
  }

  // Forward all AcpClient structured events to every connected WebSocket client
  const onAcpEvent = (evt) => {
    const normalized = normalizeEventForWs(evt, {
      sessionId: state.sessionId,
      messageId: state.currentMessageId,
    });
    broadcast(normalized);
  };
  acpClient.on('event', onAcpEvent);

  const onAuthComplete = (result) => {
    if (result?.ok) {
      state.authenticated = true;
      broadcast(buildStateSync());
    }
  };
  authManager.on('auth.complete', onAuthComplete);

  /**
   * Handle incoming WebSocket command from Android `BridgeClient`.
   * @param {WsConnection} ws
   * @param {string} rawText
   */
  async function handleWsMessage(ws, rawText) {
    let msg;
    try {
      msg = JSON.parse(rawText);
    } catch {
      sendWsError(ws, 'invalid_json', 'Malformed JSON WebSocket command', true);
      return;
    }

    if (!msg || typeof msg !== 'object' || typeof msg.type !== 'string') {
      sendWsError(ws, 'invalid_command', 'WebSocket command requires a string "type" field', true);
      return;
    }

    try {
      switch (msg.type) {
        case 'session.list': {
          const res = await acpClient.sessionList(msg.cwd ? { cwd: msg.cwd } : {});
          const sessions = Array.isArray(res?.sessions) ? res.sessions : [];
          state.sessions = sessions;
          state.authenticated = true;
          ws.sendJson({ type: 'session.list', sessions });
          break;
        }

        case 'session.new': {
          const targetCwd = msg.cwd || state.cwd;
          const res = await acpClient.sessionNew({ cwd: targetCwd });
          state.sessionId = res?.sessionId ?? null;
          state.cwd = targetCwd;
          if (msg.modelId) state.modelId = String(msg.modelId);
          if (msg.effort) state.effort = String(msg.effort);
          if (msg.mode) state.mode = String(msg.mode);
          state.authenticated = true;
          broadcast(buildStateSync());
          break;
        }

        case 'session.load': {
          if (!msg.sessionId) {
            sendWsError(ws, 'missing_session_id', 'session.load requires sessionId', true);
            return;
          }
          const targetCwd = msg.cwd || state.cwd;
          await acpClient.sessionLoad({ sessionId: msg.sessionId, cwd: targetCwd });
          state.sessionId = String(msg.sessionId);
          state.cwd = targetCwd;
          state.authenticated = true;
          broadcast(buildStateSync());
          break;
        }

        case 'session.prompt': {
          let sessionId = msg.sessionId || state.sessionId;
          if (!sessionId) {
            const created = await acpClient.sessionNew({ cwd: state.cwd });
            sessionId = created?.sessionId ?? null;
            state.sessionId = sessionId;
            broadcast(buildStateSync());
          }
          if (!sessionId) {
            sendWsError(ws, 'no_session', 'Unable to establish active session for prompt', true);
            return;
          }

          if (msg.modelId) state.modelId = String(msg.modelId);
          if (msg.effort) state.effort = String(msg.effort);
          if (msg.mode) state.mode = String(msg.mode);
          state.currentMessageId = `msg-${Date.now()}-${messageSeq++}`;

          const promptBlocks = Array.isArray(msg.prompt)
            ? msg.prompt
            : [{ type: 'text', text: String(msg.prompt ?? '') }];

          // Fire prompt asynchronously so WS stays responsive to session.cancel & permission.respond
          void acpClient
            .sessionPrompt({
              sessionId,
              prompt: promptBlocks,
              ...(msg.modelId ? { modelId: msg.modelId } : {}),
              ...(msg.effort ? { effort: msg.effort } : {}),
              ...(msg.mode ? { mode: msg.mode } : {}),
            })
            .catch((err) => {
              const code = err instanceof AcpRpcError && err.isAuthRequired ? 'auth_required' : 'prompt_error';
              if (code === 'auth_required') {
                state.authenticated = false;
              }
              sendWsError(ws, code, err?.message ?? 'Prompt execution failed', true);
            });
          break;
        }

        case 'session.cancel': {
          const targetSessionId = msg.sessionId || state.sessionId;
          if (!targetSessionId) {
            sendWsError(ws, 'no_session', 'No active session to cancel', true);
            return;
          }
          await acpClient.sessionCancel({ sessionId: targetSessionId });
          break;
        }

        case 'permission.respond': {
          if (!msg.requestId) {
            sendWsError(ws, 'missing_request_id', 'permission.respond requires requestId', true);
            return;
          }
          acpClient.respondPermission(msg.requestId, {
            decision: msg.decision,
            optionId: msg.optionId,
          });
          break;
        }

        case 'session.config': {
          if (msg.modelId) state.modelId = String(msg.modelId);
          if (msg.effort) state.effort = String(msg.effort);
          if (msg.mode) state.mode = String(msg.mode);

          const targetSessionId = msg.sessionId || state.sessionId;
          if (targetSessionId && acpClient.getStatus().initialized) {
            try {
              if (msg.mode) {
                await acpClient.sessionSetMode({ sessionId: targetSessionId, modeId: msg.mode });
              }
              if (msg.modelId || msg.effort) {
                await acpClient.sessionSetConfig({
                  sessionId: targetSessionId,
                  ...(msg.modelId ? { modelId: msg.modelId } : {}),
                  ...(msg.effort ? { effort: msg.effort } : {}),
                });
              }
            } catch (err) {
              // Forward-compat: ignore Method Not Found (-32601) from older/minimal ACP servers
              if (!(err instanceof AcpRpcError && err.code === -32601)) {
                throw err;
              }
            }
          }
          broadcast(buildStateSync());
          break;
        }

        default:
          sendWsError(ws, 'unknown_command', `Unsupported command type: ${msg.type}`, true);
      }
    } catch (err) {
      const code = err instanceof AcpRpcError && err.isAuthRequired ? 'auth_required' : 'bridge_error';
      if (code === 'auth_required') {
        state.authenticated = false;
      }
      sendWsError(ws, code, err?.message ?? 'Bridge command failed', true);
    }
  }

  const server = http.createServer(async (req, res) => {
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
        const rawModels = await fetchModelsFn();
        const models = rawModels.map((m) => ({
          id: m.id,
          label: m.label,
          family: m.family ?? '',
          effort: m.effort ?? 'medium',
          badge: m.badge ?? null,
        }));
        sendJsonResponse(res, 200, { models });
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

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/login') {
        await readRequestBody(req);
        const loginRes = await authManager.startLogin();
        sendJsonResponse(res, 200, {
          status: loginRes.status ?? 'pending',
          url: loginRes.url ?? '',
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
  });

  server.on('upgrade', (req, socket, head) => {
    const parsedUrl = new URL(req.url || '/', `http://${host}:${port}`);
    if (parsedUrl.pathname !== '/ws') {
      socket.write('HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    const candidateToken = extractRequestToken(req, parsedUrl);
    if (!verifyToken(token, candidateToken)) {
      socket.write('HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    const wsKey = req.headers['sec-websocket-key'];
    const upgradeHeader = String(req.headers.upgrade ?? '').toLowerCase();
    if (upgradeHeader !== 'websocket' || typeof wsKey !== 'string' || !wsKey) {
      socket.write('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }

    const acceptKey = crypto
      .createHash('sha1')
      .update(`${wsKey}${WS_GUID}`)
      .digest('base64');

    socket.write(
      [
        'HTTP/1.1 101 Switching Protocols',
        'Upgrade: websocket',
        'Connection: Upgrade',
        `Sec-WebSocket-Accept: ${acceptKey}`,
        '',
        '',
      ].join('\r\n'),
    );

    const ws = new WsConnection(socket, head);
    clients.add(ws);

    ws.on('message', (text) => {
      void handleWsMessage(ws, text);
    });

    ws.on('close', () => {
      clients.delete(ws);
    });

    ws.on('error', () => {
      clients.delete(ws);
    });

    // Push immediate state.sync + any pending permission requests
    ws.sendJson(buildStateSync());
    for (const pending of acpClient.getPendingPermissions()) {
      ws.sendJson(
        normalizeEventForWs(
          { type: 'permission.request', ...pending },
          { sessionId: state.sessionId },
        ),
      );
    }
  });

  return {
    server,
    token,
    host,
    port,
    clients,
    broadcast,
    getBridgeState: () => ({ ...state }),

    async start() {
      if (tokenPath) {
        writeTokenFile(tokenPath, token);
      }
      await new Promise((resolve, reject) => {
        server.once('error', reject);
        server.listen(port, host, () => {
          server.off('error', reject);
          resolve();
        });
      });
      return server.address();
    },

    address() {
      return server.address();
    },

    async stop() {
      acpClient.off('event', onAcpEvent);
      authManager.off('auth.complete', onAuthComplete);

      for (const ws of Array.from(clients)) {
        ws.close(1001, 'Bridge shutting down');
      }
      clients.clear();

      await new Promise((resolve) => {
        if (!server.listening) {
          resolve();
          return;
        }
        server.close(() => resolve());
      });

      if (ownsAcpClient) {
        await acpClient.close();
      }
      if (ownsAuthManager) {
        authManager.close();
      }
    },
  };
}
