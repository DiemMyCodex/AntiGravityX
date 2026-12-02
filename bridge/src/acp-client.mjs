import { spawn } from 'node:child_process';
import { EventEmitter } from 'node:events';

import {
  AcpRpcError,
  normalizeSessionUpdate,
  redactSecrets,
  resolvePermissionResult,
} from './acp-normalize.mjs';

export const DEFAULT_IDLE_TIMEOUT_MS = 15 * 60 * 1000;
export const DEFAULT_REQUEST_TIMEOUT_MS = 60_000;
export const DEFAULT_SHUTDOWN_GRACE_MS = 3_000;
export const DEFAULT_PROTOCOL_VERSION = 1;

export function isAcpExitedError(err) {
  const msg = String(err?.message ?? '');
  return (
    /ACP child process (?:exited|error)/i.test(msg) ||
    /ACP child process terminated \((?!closed\))[^)]+\)/i.test(msg) ||
    /ACP (?:child )?process is not running/i.test(msg) ||
    /ACP stdin is not writable/i.test(msg)
  );
}

export { AcpRpcError, normalizeSessionUpdate, redactSecrets };

export class AcpClient extends EventEmitter {
  constructor(options = {}) {
    super();
    this.command = options.command ?? process.env.AGY_BIN ?? 'agy';
    this.args = Array.isArray(options.args) ? [...options.args] : ['acp', '--stdio'];
    this.cwd = options.cwd ?? process.cwd();
    this.env = options.env ?? process.env;
    this.idleTimeoutMs = options.idleTimeoutMs ?? DEFAULT_IDLE_TIMEOUT_MS;
    this.requestTimeoutMs = options.requestTimeoutMs ?? DEFAULT_REQUEST_TIMEOUT_MS;
    this.promptTimeoutMs = options.promptTimeoutMs ?? 0;
    this.shutdownGraceMs = options.shutdownGraceMs ?? DEFAULT_SHUTDOWN_GRACE_MS;
    this.protocolVersion = options.protocolVersion ?? DEFAULT_PROTOCOL_VERSION;
    this.clientInfo = options.clientInfo ?? { name: 'AntiGravityX Bridge', version: '0.1.0' };
    this.clientCapabilities = options.clientCapabilities ?? {};
    this._spawnImpl = options.spawnImpl ?? spawn;

    this._child = null;
    this._stdoutBuffer = '';
    this._nextId = 1;
    this._initialized = false;
    this._sleeping = false;
    this._closed = false;
    this._spawnCount = 0;
    this._lastActivityAt = null;
    this._initializeResult = null;
    this._startPromise = null;
    this._terminatePromise = null;
    this._idleTimer = null;

    this._pendingRequests = new Map();
    this._pendingPermissions = new Map();
    this._activePromptCount = 0;
  }

  getStatus() {
    return {
      running: Boolean(this._child && !this._child.killed && this._child.exitCode === null),
      initialized: this._initialized,
      sleeping: this._sleeping,
      closed: this._closed,
      pid: this._child?.pid ?? null,
      spawnCount: this._spawnCount,
      agentInfo: this._initializeResult?.agentInfo ?? null,
      protocolVersion: this._initializeResult?.protocolVersion ?? this.protocolVersion,
      authMethods: this._initializeResult?.authMethods ?? [],
      agentCapabilities: this._initializeResult?.agentCapabilities ?? null,
      lastActivityAt: this._lastActivityAt,
      pendingRequestCount: this._pendingRequests.size,
      pendingPermissionCount: this._pendingPermissions.size,
    };
  }

  getPendingPermissions() {
    return Array.from(this._pendingPermissions.values()).map((entry) => ({
      requestId: entry.requestId,
      sessionId: entry.sessionId,
      toolCall: entry.toolCall,
      options: entry.options,
    }));
  }

  async ensureStarted() {
    if (this._closed) {
      throw new Error('AcpClient is closed');
    }
    while (this._terminatePromise) {
      await this._terminatePromise;
      if (this._closed) {
        throw new Error('AcpClient is closed');
      }
    }
    if (this._child && this._initialized && this._child.exitCode === null) {
      this._touchActivity();
      return this._initializeResult;
    }
    if (this._startPromise) {
      return this._startPromise;
    }

    this._startPromise = (async () => {
      try {
        for (let attempt = 0; attempt < 2; attempt += 1) {
          while (this._terminatePromise) {
            await this._terminatePromise;
            if (this._closed) {
              throw new Error('AcpClient is closed');
            }
          }
          try {
            this._spawnChild();
            const result = await this._sendRawRequest(
              'initialize',
              {
                protocolVersion: this.protocolVersion,
                clientCapabilities: this.clientCapabilities,
                clientInfo: this.clientInfo,
              },
              this.requestTimeoutMs,
            );
            this._initializeResult = result;
            this._initialized = true;
            this._sleeping = false;
            this._touchActivity();
            return result;
          } catch (err) {
            const isRecoverableTerminate =
              attempt === 0 &&
              !this._closed &&
              /ACP child process terminated \((?!closed\)|init_failed\))[^)]+\)/i.test(String(err?.message ?? ''));
            if (isRecoverableTerminate) {
              while (this._terminatePromise) {
                await this._terminatePromise;
              }
              if (!this._closed) {
                continue;
              }
            }
            await this._terminateChild('init_failed');
            throw err;
          }
        }
      } finally {
        this._startPromise = null;
      }
    })();

    return this._startPromise;
  }

  async initialize(paramsOverride = undefined) {
    if (!paramsOverride) {
      return this.ensureStarted();
    }
    if (this._closed) {
      throw new Error('AcpClient is closed');
    }
    if (this._terminatePromise) {
      await this._terminatePromise;
    }
    if (!this._child || this._child.exitCode !== null) {
      this._spawnChild();
    }
    const result = await this._sendRawRequest(
      'initialize',
      {
        protocolVersion: this.protocolVersion,
        clientCapabilities: this.clientCapabilities,
        clientInfo: this.clientInfo,
        ...paramsOverride,
      },
      this.requestTimeoutMs,
    );
    this._initializeResult = result;
    this._initialized = true;
    this._sleeping = false;
    this._touchActivity();
    return result;
  }

  async sendRequest(method, params = {}, options = {}) {
    await this.ensureStarted();
    if (this._terminatePromise || !this._child || this._child.exitCode !== null) {
      await this.ensureStarted();
    }
    const timeoutMs = options.timeoutMs ?? this.requestTimeoutMs;
    return this._sendRawRequest(method, params, timeoutMs);
  }

  async sendNotification(method, params = {}) {
    await this.ensureStarted();
    this._writeJson({
      jsonrpc: '2.0',
      method,
      params,
    });
    this._touchActivity();
  }

  async sessionList(params = {}) {
    return this.sendRequest('session/list', params);
  }

  async sessionNew(params = {}) {
    return this.sendRequest('session/new', {
      cwd: params.cwd ?? this.cwd,
      mcpServers: params.mcpServers ?? [],
      ...params,
    });
  }

  async sessionLoad(params) {
    if (!params || !params.sessionId) {
      throw new Error('sessionLoad requires params.sessionId');
    }
    return this.sendRequest('session/load', {
      cwd: params.cwd ?? this.cwd,
      mcpServers: params.mcpServers ?? [],
      ...params,
    });
  }

  async sessionResume(params) {
    if (!params || !params.sessionId) {
      throw new Error('sessionResume requires params.sessionId');
    }
    try {
      return await this.sendRequest('session/resume', {
        cwd: params.cwd ?? this.cwd,
        mcpServers: params.mcpServers ?? [],
        ...params,
      });
    } catch (err) {
      if (err instanceof AcpRpcError && err.code === -32601) {
        return this.sessionLoad(params);
      }
      throw err;
    }
  }

  async sessionPrompt(params) {
    if (!params || !params.sessionId) {
      throw new Error('sessionPrompt requires params.sessionId');
    }
    await this.ensureStarted();
    this._activePromptCount += 1;
    this._clearIdleTimer();
    try {
      const result = await this._sendRawRequest('session/prompt', params, this.promptTimeoutMs);
      this._emitStructuredEvent({
        type: 'turn.done',
        sessionId: params.sessionId,
        stopReason: result?.stopReason ?? result?.stop_reason ?? 'end_turn',
        usage: result?.usage ?? null,
        raw: result ?? null,
      });
      return result;
    } finally {
      this._activePromptCount = Math.max(0, this._activePromptCount - 1);
      this._touchActivity();
    }
  }

  async sessionCancel(params) {
    if (!params || !params.sessionId) {
      throw new Error('sessionCancel requires params.sessionId');
    }
    if (!this._child || this._child.exitCode !== null || !this._initialized) {
      return { cancelled: false, reason: 'not_running' };
    }
    this._writeJson({
      jsonrpc: '2.0',
      method: 'session/cancel',
      params: { sessionId: params.sessionId },
    });
    this._touchActivity();
    return { cancelled: true, sessionId: params.sessionId };
  }

  async sessionSetConfig(params) {
    return this.sendRequest('session/set_config_option', params);
  }

  async sessionSetMode(params) {
    return this.sendRequest('session/set_mode', params);
  }

  respondPermission(requestId, response) {
    const key = String(requestId);
    const pending = this._pendingPermissions.get(key);
    if (!pending) {
      throw new Error(`No pending permission request with id "${key}"`);
    }
    if (!this._child || this._child.exitCode !== null) {
      this._pendingPermissions.delete(key);
      throw new Error('ACP child process is not running');
    }

    const result = resolvePermissionResult(response, pending.options);
    this._pendingPermissions.delete(key);
    this._writeJson({
      jsonrpc: '2.0',
      id: pending.rpcId,
      result,
    });
    this._touchActivity();
    return { requestId: key, result };
  }

  async sleep(reason = 'manual') {
    if (this._closed) return;
    this._clearIdleTimer();
    const wasRunning = Boolean(this._child && this._child.exitCode === null);
    this._sleeping = true;
    this._initialized = false;
    this._initializeResult = null;
    await this._terminateChild(reason);
    if (wasRunning) {
      this.emit('sleep', { reason, idleTimeoutMs: this.idleTimeoutMs });
    }
  }

  async close() {
    if (this._closed) return;
    this._closed = true;
    this._clearIdleTimer();
    this._initialized = false;
    this._sleeping = false;
    await this._terminateChild('closed');
    this.emit('close');
  }

  _spawnChild() {
    if (this._child && this._child.exitCode === null) {
      return;
    }

    const spawnEnv = {
      ...this.env,
      MALLOC_ARENA_MAX: this.env?.MALLOC_ARENA_MAX || '2',
      NODE_OPTIONS: this.env?.NODE_OPTIONS || '--max-old-space-size=512',
    };

    const child = this._spawnImpl(this.command, this.args, {
      cwd: this.cwd,
      env: spawnEnv,
      stdio: ['pipe', 'pipe', 'pipe'],
    });

    this._child = child;
    this._stdoutBuffer = '';
    this._initialized = false;
    this._sleeping = false;
    this._spawnCount += 1;

    this.emit('spawn', { pid: child.pid ?? null, spawnCount: this._spawnCount });

    child.stdin.on('error', () => {});

    child.stdout.setEncoding('utf8');
    child.stdout.on('data', (chunk) => {
      if (this._child !== child) return;
      this._handleStdoutChunk(chunk);
    });

    child.stderr.setEncoding('utf8');
    child.stderr.on('data', (chunk) => {
      if (this._child !== child) return;
      const sanitized = redactSecrets(chunk);
      if (sanitized.trim()) {
        this.emit('stderr', sanitized);
      }
    });

    child.on('error', (err) => {
      if (this._child !== child) return;
      this._rejectAllPending(new Error(`ACP child process error: ${err.message}`));
    });

    child.on('exit', (code, signal) => {
      if (this._child === child) {
        this._child = null;
        this._initialized = false;
        this._clearIdleTimer();
      }
      this._pendingPermissions.clear();
      this._rejectAllPending(
        new Error(`ACP child process exited (code=${code ?? 'null'}, signal=${signal ?? 'null'})`),
      );
      this.emit('exit', { code, signal, sleeping: this._sleeping });
    });
  }

  _sendRawRequest(method, params, timeoutMs) {
    if (!this._child || this._child.exitCode !== null) {
      return Promise.reject(new Error(`Cannot send "${method}": ACP process is not running`));
    }

    const id = this._nextId++;
    this._touchActivity();

    return new Promise((resolve, reject) => {
      let timer = null;
      if (timeoutMs > 0) {
        timer = setTimeout(() => {
          this._pendingRequests.delete(id);
          this._armIdleTimerIfIdle();
          reject(new Error(`ACP request "${method}" timed out after ${timeoutMs}ms`));
        }, timeoutMs);
        timer.unref?.();
      }

      this._pendingRequests.set(id, { method, resolve, reject, timer });

      try {
        this._writeJson({
          jsonrpc: '2.0',
          id,
          method,
          params,
        });
      } catch (err) {
        if (timer) clearTimeout(timer);
        this._pendingRequests.delete(id);
        this._armIdleTimerIfIdle();
        reject(err);
      }
    });
  }

  _writeJson(payload) {
    if (!this._child || !this._child.stdin || this._child.stdin.destroyed) {
      throw new Error('ACP stdin is not writable');
    }
    this._child.stdin.write(`${JSON.stringify(payload)}\n`);
  }

  _handleStdoutChunk(chunk) {
    this._stdoutBuffer += chunk;
    if (this._stdoutBuffer.length > 8 * 1024 * 1024 && !this._stdoutBuffer.includes('\n')) {
      const preview = redactSecrets(this._stdoutBuffer.slice(0, 512));
      this._stdoutBuffer = '';
      this._emitStructuredEvent({
        type: 'unknown.event',
        rawType: 'oversized_stdout_line',
        sessionId: null,
        payload: { preview },
        raw: preview,
      });
      return;
    }
    let newlineIndex = this._stdoutBuffer.indexOf('\n');

    while (newlineIndex !== -1) {
      const rawLine = this._stdoutBuffer.slice(0, newlineIndex).replace(/\r$/, '');
      this._stdoutBuffer = this._stdoutBuffer.slice(newlineIndex + 1);

      if (rawLine.trim().length > 0) {
        this._handleJsonLine(rawLine);
      }
      newlineIndex = this._stdoutBuffer.indexOf('\n');
    }
  }

  _handleJsonLine(rawLine) {
    let msg;
    try {
      msg = JSON.parse(rawLine);
    } catch {
      this._emitStructuredEvent({
        type: 'unknown.event',
        rawType: 'non_json_stdout',
        sessionId: null,
        payload: { line: redactSecrets(rawLine) },
        raw: redactSecrets(rawLine),
      });
      return;
    }

    if (!msg || typeof msg !== 'object') {
      this._emitStructuredEvent({
        type: 'unknown.event',
        rawType: 'invalid_jsonrpc_frame',
        sessionId: null,
        payload: msg,
        raw: msg,
      });
      return;
    }

    this._touchActivity();

    if (msg.id !== undefined && msg.method === undefined) {
      const pending = this._pendingRequests.get(msg.id);
      if (!pending) return;
      this._pendingRequests.delete(msg.id);
      if (pending.timer) clearTimeout(pending.timer);
      this._armIdleTimerIfIdle();

      if (msg.error) {
        pending.reject(
          new AcpRpcError(
            msg.error.message ?? 'ACP RPC error',
            msg.error.code ?? -32000,
            msg.error.data,
            pending.method,
          ),
        );
      } else {
        pending.resolve(msg.result);
      }
      return;
    }

    if (msg.id !== undefined && typeof msg.method === 'string') {
      this._handleServerRequest(msg);
      return;
    }

    if (typeof msg.method === 'string') {
      this._handleNotification(msg);
      return;
    }

    this._emitStructuredEvent({
      type: 'unknown.event',
      rawType: 'unrecognized_frame',
      sessionId: null,
      payload: msg,
      raw: msg,
    });
  }

  _handleServerRequest(msg) {
    if (msg.method === 'session/request_permission') {
      const params = msg.params && typeof msg.params === 'object' ? msg.params : {};
      const requestId = String(msg.id);
      const sessionId = params.sessionId ?? params.session_id ?? null;
      const toolCall = params.toolCall ?? params.tool_call ?? null;
      const options = Array.isArray(params.options) ? params.options : [];

      this._pendingPermissions.set(requestId, {
        requestId,
        rpcId: msg.id,
        sessionId,
        toolCall,
        options,
        raw: params,
      });
      this._clearIdleTimer();

      this._emitStructuredEvent({
        type: 'permission.request',
        requestId,
        sessionId,
        toolCall,
        title: toolCall?.title ?? params.title ?? 'Permission Request',
        kind: toolCall?.kind ?? params.kind ?? null,
        options,
        raw: params,
      });
      return;
    }

    this._emitStructuredEvent({
      type: 'unknown.event',
      rawType: msg.method,
      rpcId: msg.id,
      sessionId: msg.params?.sessionId ?? null,
      payload: msg.params ?? null,
      raw: msg,
    });

    try {
      this._writeJson({
        jsonrpc: '2.0',
        id: msg.id,
        error: {
          code: -32601,
          message: `Method not implemented by bridge: ${msg.method}`,
        },
      });
    } catch {
    }
  }

  _handleNotification(msg) {
    if (msg.method === 'session/update') {
      const normalized = normalizeSessionUpdate(msg.params);
      this._emitStructuredEvent(normalized);
      return;
    }

    this._emitStructuredEvent({
      type: 'unknown.event',
      rawType: msg.method,
      sessionId: msg.params?.sessionId ?? null,
      payload: msg.params ?? null,
      raw: msg,
    });
  }

  _emitStructuredEvent(event) {
    this.emit('event', event);
    if (event && typeof event.type === 'string') {
      this.emit(event.type, event);
    }
  }

  _isIdle() {
    return (
      this._pendingRequests.size === 0
      && this._pendingPermissions.size === 0
      && this._activePromptCount === 0
    );
  }

  _touchActivity() {
    this._lastActivityAt = Date.now();
    this._clearIdleTimer();
    this._armIdleTimerIfIdle();
  }

  _armIdleTimerIfIdle() {
    if (this._closed || !this._child || this._child.exitCode !== null) {
      return;
    }
    if (!this.idleTimeoutMs || this.idleTimeoutMs <= 0) {
      return;
    }
    if (!this._isIdle()) {
      return;
    }

    this._clearIdleTimer();
    this._idleTimer = setTimeout(() => {
      this._idleTimer = null;
      if (this._isIdle() && this._child && this._child.exitCode === null) {
        void this.sleep('idle');
      }
    }, this.idleTimeoutMs);
    this._idleTimer.unref?.();
  }

  _clearIdleTimer() {
    if (this._idleTimer) {
      clearTimeout(this._idleTimer);
      this._idleTimer = null;
    }
  }

  _rejectAllPending(err) {
    for (const [, pending] of this._pendingRequests) {
      if (pending.timer) clearTimeout(pending.timer);
      pending.reject(err);
    }
    this._pendingRequests.clear();
  }

  async _terminateChild(reason) {
    if (this._terminatePromise) {
      return this._terminatePromise;
    }
    const child = this._child;
    if (!child) return;

    this._terminatePromise = (async () => {
      this._pendingPermissions.clear();
      this._rejectAllPending(new Error(`ACP child process terminated (${reason})`));

      if (child.exitCode !== null || child.signalCode !== null) {
        if (this._child === child) this._child = null;
        return;
      }

      await new Promise((resolve) => {
        let settled = false;
        const done = () => {
          if (settled) return;
          settled = true;
          clearTimeout(killTimer);
          if (this._child === child) {
            this._child = null;
          }
          resolve();
        };

        child.once('exit', done);

        const killTimer = setTimeout(() => {
          try {
            child.kill('SIGKILL');
          } catch {
          }
          done();
        }, this.shutdownGraceMs);
        killTimer.unref?.();

        try {
          if (child.stdin && !child.stdin.destroyed) {
            child.stdin.end();
          }
        } catch {
        }

        try {
          child.kill('SIGTERM');
        } catch {
          done();
        }
      });
    })();

    try {
      await this._terminatePromise;
    } finally {
      this._terminatePromise = null;
    }
  }
}

export function createAcpClient(options = {}) {
  return new AcpClient(options);
}
