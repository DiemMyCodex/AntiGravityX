import { spawn } from 'node:child_process';
import { EventEmitter } from 'node:events';

export const DEFAULT_IDLE_TIMEOUT_MS = 15 * 60 * 1000;
export const DEFAULT_REQUEST_TIMEOUT_MS = 60_000;
export const DEFAULT_SHUTDOWN_GRACE_MS = 3_000;
export const DEFAULT_PROTOCOL_VERSION = 1;

const TERMINAL_TOOL_STATUSES = new Set(['completed', 'failed', 'cancelled', 'canceled', 'error']);

const SECRET_PATTERNS = [
  { regex: /(Bearer\s+)[A-Za-z0-9._~+/=-]{8,}/gi, replacement: '$1[REDACTED]' },
  { regex: /ya29\.[A-Za-z0-9._-]{8,}/g, replacement: '[REDACTED]' },
  { regex: /([?&](?:access_token|refresh_token|id_token|token|key|secret)=)[^&\s]+/gi, replacement: '$1[REDACTED]' },
  { regex: /AIza[0-9A-Za-z_-]{20,}/g, replacement: '[REDACTED]' },
];

/**
 * Redact tokens and credentials from diagnostic output before emitting or logging.
 * @param {string} input
 * @returns {string}
 */
export function redactSecrets(input) {
  let out = String(input ?? '');
  for (const { regex, replacement } of SECRET_PATTERNS) {
    out = out.replace(regex, replacement);
  }
  return out;
}

/**
 * Error representing a JSON-RPC 2.0 error returned by the ACP server.
 */
export class AcpRpcError extends Error {
  /**
   * @param {string} message
   * @param {number} code
   * @param {unknown} [data]
   * @param {string} [method]
   */
  constructor(message, code, data = undefined, method = undefined) {
    super(message || `ACP RPC error (${code})`);
    this.name = 'AcpRpcError';
    this.code = code;
    this.data = data;
    this.method = method;
  }

  get isAuthRequired() {
    return this.code === -32000 || /auth(?:entication)?\s+required/i.test(this.message);
  }
}

/**
 * Extract plain text from various ACP content block shapes.
 * @param {any} container
 * @returns {string}
 */
function extractText(container) {
  if (!container) return '';
  if (typeof container === 'string') return container;
  if (typeof container.text === 'string') return container.text;
  if (typeof container.delta === 'string') return container.delta;
  const content = container.content;
  if (typeof content === 'string') return content;
  if (content && typeof content === 'object' && !Array.isArray(content)) {
    if (typeof content.text === 'string') return content.text;
    if (typeof content.delta === 'string') return content.delta;
  }
  if (Array.isArray(content)) {
    return content
      .map((item) => {
        if (typeof item === 'string') return item;
        if (item && typeof item.text === 'string') return item.text;
        if (item && item.content && typeof item.content.text === 'string') return item.content.text;
        return '';
      })
      .join('');
  }
  return '';
}

/**
 * Extract diff payload if present inside a tool update content block.
 * @param {any} update
 * @returns {{ path: string | null, oldText: string | null, newText: string | null } | null}
 */
function extractDiff(update) {
  if (!update || typeof update !== 'object') return null;
  if (update.diff && typeof update.diff === 'object') {
    return {
      path: update.diff.path ?? null,
      oldText: update.diff.oldText ?? null,
      newText: update.diff.newText ?? null,
    };
  }
  if (Array.isArray(update.content)) {
    for (const block of update.content) {
      if (block && block.type === 'diff') {
        return {
          path: block.path ?? null,
          oldText: block.oldText ?? null,
          newText: block.newText ?? null,
        };
      }
    }
  }
  return null;
}

/**
 * Normalize an ACP `session/update` notification into a structured Bridge event.
 * Unknown update shapes always map cleanly to `unknown.event` for agy 1.5.19+ forward compatibility.
 * @param {any} params
 * @returns {Record<string, any>}
 */
export function normalizeSessionUpdate(params) {
  const safeParams = params && typeof params === 'object' ? params : {};
  const sessionId = safeParams.sessionId ?? safeParams.session_id ?? null;
  const update = safeParams.update && typeof safeParams.update === 'object'
    ? safeParams.update
    : safeParams;

  const rawType = String(
    update.sessionUpdate
      ?? update.session_update
      ?? update.type
      ?? update.kind
      ?? 'unknown',
  );

  switch (rawType) {
    case 'user_message_chunk':
    case 'user_delta':
      return {
        type: 'user.delta',
        sessionId,
        text: extractText(update),
        content: update.content ?? null,
        raw: safeParams,
      };

    case 'available_commands_update': {
      const rawCommands = Array.isArray(update.availableCommands)
        ? update.availableCommands
        : Array.isArray(update.commands)
          ? update.commands
          : [];
      const commands = rawCommands
        .filter((item) => item && typeof item.name === 'string' && item.name.trim())
        .map((item) => ({
          name: item.name.trim().replace(/^\/+/, ''),
          description: String(item.description ?? '').trim(),
          inputHint: String(item.input?.hint ?? item.inputHint ?? '').trim(),
        }));
      return {
        type: 'commands.updated',
        sessionId,
        commands,
        raw: safeParams,
      };
    }

    case 'session_info_update':
      return {
        type: 'session.info',
        sessionId,
        title: String(update.title ?? update.name ?? '').trim(),
        updatedAt: String(update.updatedAt ?? update.updated_at ?? '').trim(),
        raw: safeParams,
      };

    case 'config_option_update':
    case 'config_options_update':
      return {
        type: 'config.updated',
        sessionId,
        configOptions: Array.isArray(update.configOptions)
          ? update.configOptions
          : Array.isArray(update.options)
            ? update.options
            : [],
        raw: safeParams,
      };

    case 'current_mode_update':
      return {
        type: 'mode.updated',
        sessionId,
        modeId: String(update.currentModeId ?? update.modeId ?? update.mode ?? '').trim(),
        raw: safeParams,
      };

    case 'agent_thought_chunk':
    case 'thought_delta':
    case 'thought':
      return {
        type: 'thought.delta',
        sessionId,
        text: extractText(update),
        content: update.content ?? null,
        raw: safeParams,
      };

    case 'agent_message_chunk':
    case 'text_delta':
    case 'message_chunk':
      return {
        type: 'text.delta',
        sessionId,
        text: extractText(update),
        content: update.content ?? null,
        raw: safeParams,
      };

    case 'tool_call':
      return {
        type: 'tool.call',
        sessionId,
        toolCallId: update.toolCallId ?? update.tool_call_id ?? update.id ?? null,
        title: update.title ?? update.name ?? 'Tool Call',
        kind: update.kind ?? null,
        status: update.status ?? 'pending',
        rawInput: update.rawInput ?? update.raw_input ?? update.input ?? null,
        locations: Array.isArray(update.locations) ? update.locations : [],
        content: update.content ?? null,
        raw: safeParams,
      };

    case 'tool_call_update': {
      const status = String(update.status ?? 'in_progress').toLowerCase();
      const isTerminal = TERMINAL_TOOL_STATUSES.has(status)
        || update.rawOutput !== undefined
        || update.raw_output !== undefined;

      if (isTerminal) {
        return {
          type: 'tool.result',
          sessionId,
          toolCallId: update.toolCallId ?? update.tool_call_id ?? update.id ?? null,
          title: update.title ?? update.name ?? null,
          kind: update.kind ?? null,
          status,
          rawOutput: update.rawOutput ?? update.raw_output ?? update.output ?? null,
          content: update.content ?? null,
          locations: Array.isArray(update.locations) ? update.locations : [],
          diff: extractDiff(update),
          raw: safeParams,
        };
      }

      return {
        type: 'tool.call',
        sessionId,
        toolCallId: update.toolCallId ?? update.tool_call_id ?? update.id ?? null,
        title: update.title ?? update.name ?? null,
        kind: update.kind ?? null,
        status,
        rawInput: update.rawInput ?? update.raw_input ?? update.input ?? null,
        locations: Array.isArray(update.locations) ? update.locations : [],
        content: update.content ?? null,
        raw: safeParams,
      };
    }

    case 'usage_update':
    case 'context_usage':
    case 'token_usage': {
      const usage = update.usage && typeof update.usage === 'object' ? update.usage : update;
      const usedTokens = Number(
        usage.usedTokens ?? usage.used_tokens ?? usage.used ?? usage.totalTokens ?? usage.total_tokens ?? 0,
      );
      const maxTokens = Number(
        usage.maxTokens ?? usage.max_tokens ?? usage.size ?? usage.contextWindow ?? usage.context_window ?? 512_000,
      );
      const inputTokens = Number(usage.inputTokens ?? usage.input_tokens ?? 0);
      const cacheReadTokens = Number(usage.cacheReadTokens ?? usage.cache_read_tokens ?? 0);
      const outputTokens = Number(usage.outputTokens ?? usage.output_tokens ?? 0);
      const ratio = maxTokens > 0 ? Math.min(1, Math.max(0, usedTokens / maxTokens)) : 0;

      return {
        type: 'context.usage',
        sessionId,
        usedTokens,
        maxTokens,
        inputTokens,
        cacheReadTokens,
        outputTokens,
        ratio,
        raw: safeParams,
      };
    }

    case 'turn_done':
    case 'turn_complete':
    case 'session_complete':
      return {
        type: 'turn.done',
        sessionId,
        stopReason: update.stopReason ?? update.stop_reason ?? 'end_turn',
        usage: update.usage ?? null,
        raw: safeParams,
      };

    default:
      return {
        type: 'unknown.event',
        rawType,
        sessionId,
        payload: update,
        raw: safeParams,
      };
  }
}

/**
 * Resolve a shorthand or ACP-native permission response into an ACP `session/request_permission` result.
 * @param {any} response
 * @param {Array<{ optionId?: string, kind?: string, name?: string }>} options
 * @returns {{ outcome: Record<string, any> }}
 */
function resolvePermissionResult(response, options) {
  if (response && typeof response === 'object' && response.outcome) {
    if (typeof response.outcome === 'object') {
      return { outcome: response.outcome };
    }
    if (response.outcome === 'cancelled') {
      return { outcome: { outcome: 'cancelled' } };
    }
  }

  if (response && typeof response === 'object' && typeof response.optionId === 'string' && response.optionId) {
    return {
      outcome: {
        outcome: 'selected',
        optionId: response.optionId,
      },
    };
  }

  const list = Array.isArray(options) ? options : [];
  const decision = String(
    response?.decision
      ?? (response?.approved === true ? 'approve_once' : response?.approved === false ? 'deny' : 'deny'),
  ).toLowerCase();

  const findByKind = (kinds) => {
    for (const kind of kinds) {
      const hit = list.find(
        (opt) => opt && typeof opt.optionId === 'string' && String(opt.kind ?? '').toLowerCase() === kind,
      );
      if (hit) return hit;
    }
    return undefined;
  };

  if (decision === 'deny' || decision === 'reject' || decision === 'cancel' || decision === 'cancelled') {
    const rejectOpt = findByKind(['reject_once', 'reject_always', 'deny']);
    if (rejectOpt) {
      return {
        outcome: {
          outcome: 'selected',
          optionId: rejectOpt.optionId,
        },
      };
    }
    return { outcome: { outcome: 'cancelled' } };
  }

  if (decision === 'approve_session' || decision === 'allow_always') {
    const alwaysOpt = findByKind(['allow_always', 'allow_once']) ?? list[0];
    if (alwaysOpt && alwaysOpt.optionId) {
      return {
        outcome: {
          outcome: 'selected',
          optionId: alwaysOpt.optionId,
        },
      };
    }
    return { outcome: { outcome: 'selected', optionId: 'allow_always' } };
  }

  const onceOpt = findByKind(['allow_once', 'allow_always']) ?? list[0];
  if (onceOpt && onceOpt.optionId) {
    return {
      outcome: {
        outcome: 'selected',
        optionId: onceOpt.optionId,
      },
    };
  }
  return { outcome: { outcome: 'selected', optionId: 'allow_once' } };
}

/**
 * JSON-RPC 2.0 NDJSON client managing the official `agy acp --stdio` child process.
 * Emits structured events on both `'event'` and each specific event name:
 * `thought.delta`, `text.delta`, `tool.call`, `tool.result`, `permission.request`,
 * `context.usage`, `turn.done`, and `unknown.event`.
 */
export class AcpClient extends EventEmitter {
  /**
   * @param {Object} [options]
   * @param {string} [options.command]
   * @param {string[]} [options.args]
   * @param {string} [options.cwd]
   * @param {NodeJS.ProcessEnv} [options.env]
   * @param {number} [options.idleTimeoutMs]
   * @param {number} [options.requestTimeoutMs]
   * @param {number} [options.promptTimeoutMs]
   * @param {number} [options.shutdownGraceMs]
   * @param {number} [options.protocolVersion]
   * @param {{ name: string, version: string }} [options.clientInfo]
   * @param {Record<string, any>} [options.clientCapabilities]
   * @param {typeof spawn} [options.spawnImpl]
   */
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

    /** @type {import('node:child_process').ChildProcess | null} */
    this._child = null;
    this._stdoutBuffer = '';
    this._nextId = 1;
    this._initialized = false;
    this._sleeping = false;
    this._closed = false;
    this._spawnCount = 0;
    this._lastActivityAt = null;
    this._initializeResult = null;
    /** @type {Promise<any> | null} */
    this._startPromise = null;
    /** @type {Promise<void> | null} */
    this._terminatePromise = null;
    /** @type {NodeJS.Timeout | null} */
    this._idleTimer = null;

    /** @type {Map<number, { method: string, resolve: Function, reject: Function, timer: NodeJS.Timeout | null }>} */
    this._pendingRequests = new Map();
    /** @type {Map<string, { requestId: string, rpcId: number | string, sessionId: string | null, toolCall: any, options: any[], raw: any }>} */
    this._pendingPermissions = new Map();
    this._activePromptCount = 0;
  }

  /**
   * Snapshot of bridge/ACP lifecycle status for health checks and diagnostics.
   */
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

  /**
   * List currently pending permission requests (useful for WS state sync).
   */
  getPendingPermissions() {
    return Array.from(this._pendingPermissions.values()).map((entry) => ({
      requestId: entry.requestId,
      sessionId: entry.sessionId,
      toolCall: entry.toolCall,
      options: entry.options,
    }));
  }

  /**
   * Ensure the child ACP process is spawned and JSON-RPC initialized.
   * Coalesces concurrent callers so only a single child process is spawned.
   * @returns {Promise<any>}
   */
  async ensureStarted() {
    if (this._closed) {
      throw new Error('AcpClient is closed');
    }
    if (this._terminatePromise) {
      await this._terminatePromise;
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
        await this._terminateChild('init_failed');
        throw err;
      } finally {
        this._startPromise = null;
      }
    })();

    return this._startPromise;
  }

  /**
   * Explicitly spawn (if needed) and perform `initialize` handshake.
   * @param {Record<string, any>} [paramsOverride]
   * @returns {Promise<any>}
   */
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

  /**
   * Send any JSON-RPC 2.0 request to the ACP process, auto-spawning if asleep.
   * @param {string} method
   * @param {Record<string, any>} [params]
   * @param {{ timeoutMs?: number }} [options]
   * @returns {Promise<any>}
   */
  async sendRequest(method, params = {}, options = {}) {
    await this.ensureStarted();
    const timeoutMs = options.timeoutMs ?? this.requestTimeoutMs;
    return this._sendRawRequest(method, params, timeoutMs);
  }

  /**
   * Send a JSON-RPC 2.0 notification (no id / no response expected).
   * @param {string} method
   * @param {Record<string, any>} [params]
   * @returns {Promise<void>}
   */
  async sendNotification(method, params = {}) {
    await this.ensureStarted();
    this._writeJson({
      jsonrpc: '2.0',
      method,
      params,
    });
    this._touchActivity();
  }

  /**
   * ACP `session/list`
   * @param {Record<string, any>} [params]
   */
  async sessionList(params = {}) {
    return this.sendRequest('session/list', params);
  }

  /**
   * ACP `session/new`
   * @param {Record<string, any>} [params]
   */
  async sessionNew(params = {}) {
    return this.sendRequest('session/new', {
      cwd: params.cwd ?? this.cwd,
      mcpServers: params.mcpServers ?? [],
      ...params,
    });
  }

  /**
   * ACP `session/load`
   * @param {Record<string, any>} params
   */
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

  /**
   * ACP `session/resume` with fallback to `session/load`.
   * @param {Record<string, any>} params
   */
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

  /**
   * ACP `session/prompt`
   * Streams intermediate `session/update` notifications and emits `turn.done` on completion.
   * @param {Record<string, any>} params
   */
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

  /**
   * ACP `session/cancel` notification.
   * Does not spawn a sleeping child process if nothing is running.
   * @param {{ sessionId: string }} params
   */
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

  /**
   * ACP `session/set_config_option` helper for model/mode/effort updates.
   * @param {Record<string, any>} params
   */
  async sessionSetConfig(params) {
    return this.sendRequest('session/set_config_option', params);
  }

  /**
   * ACP `session/set_mode` helper.
   * @param {Record<string, any>} params
   */
  async sessionSetMode(params) {
    return this.sendRequest('session/set_mode', params);
  }

  /**
   * Reply to a pending server-initiated `session/request_permission` request.
   * Accepts `{ optionId }`, `{ decision: 'approve_once' | 'approve_session' | 'deny' }`,
   * `{ approved: boolean }`, or raw `{ outcome: ... }`.
   * @param {string | number} requestId
   * @param {Record<string, any>} response
   */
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

  /**
   * Put the child ACP process to sleep cleanly; next request will respawn transparently.
   * @param {string} [reason]
   */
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

  /**
   * Permanently shut down the client and terminate any child process.
   */
  async close() {
    if (this._closed) return;
    this._closed = true;
    this._clearIdleTimer();
    this._initialized = false;
    this._sleeping = false;
    await this._terminateChild('closed');
    this.emit('close');
  }

  // --- Internal Transport & Lifecycle ---

  _spawnChild() {
    if (this._child && this._child.exitCode === null) {
      return;
    }

    const child = this._spawnImpl(this.command, this.args, {
      cwd: this.cwd,
      env: this.env,
      stdio: ['pipe', 'pipe', 'pipe'],
    });

    this._child = child;
    this._stdoutBuffer = '';
    this._initialized = false;
    this._sleeping = false;
    this._spawnCount += 1;

    this.emit('spawn', { pid: child.pid ?? null, spawnCount: this._spawnCount });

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

  /**
   * @param {string} method
   * @param {Record<string, any>} params
   * @param {number} timeoutMs
   * @returns {Promise<any>}
   */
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

  /**
   * @param {Record<string, any>} payload
   */
  _writeJson(payload) {
    if (!this._child || !this._child.stdin || this._child.stdin.destroyed) {
      throw new Error('ACP stdin is not writable');
    }
    this._child.stdin.write(`${JSON.stringify(payload)}\n`);
  }

  /**
   * @param {string} chunk
   */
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

  /**
   * @param {string} rawLine
   */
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

    // 1. Response to a client->server request (has id, no method)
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

    // 2. Server->client request (has both id and method)
    if (msg.id !== undefined && typeof msg.method === 'string') {
      this._handleServerRequest(msg);
      return;
    }

    // 3. Server->client notification (has method, no id)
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

  /**
   * @param {any} msg
   */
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

    // Forward compatibility: never deadlock agy 1.5.19+ on unknown server->client requests.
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
      // Ignore write failures if child is already exiting
    }
  }

  /**
   * @param {any} msg
   */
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

  /**
   * @param {Record<string, any>} event
   */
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

  /**
   * @param {Error} err
   */
  _rejectAllPending(err) {
    for (const [, pending] of this._pendingRequests) {
      if (pending.timer) clearTimeout(pending.timer);
      pending.reject(err);
    }
    this._pendingRequests.clear();
  }

  /**
   * Cleanly terminate the child process (close stdin -> SIGTERM -> SIGKILL fallback).
   * @param {string} reason
   */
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
            // ignore
          }
          done();
        }, this.shutdownGraceMs);
        killTimer.unref?.();

        try {
          if (child.stdin && !child.stdin.destroyed) {
            child.stdin.end();
          }
        } catch {
          // ignore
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

/**
 * Factory helper for creating an AcpClient instance.
 * @param {ConstructorParameters<typeof AcpClient>[0]} [options]
 */
export function createAcpClient(options = {}) {
  return new AcpClient(options);
}
