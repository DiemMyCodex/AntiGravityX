const TERMINAL_TOOL_STATUSES = new Set(['completed', 'failed', 'cancelled', 'canceled', 'error']);

const SECRET_PATTERNS = [
  { regex: /(Bearer\s+)[A-Za-z0-9._~+/=-]{8,}/gi, replacement: '$1[REDACTED]' },
  { regex: /ya29\.[A-Za-z0-9._-]{8,}/g, replacement: '[REDACTED]' },
  { regex: /([?&](?:access_token|refresh_token|id_token|token|key|secret)=)[^&\s]+/gi, replacement: '$1[REDACTED]' },
  { regex: /AIza[0-9A-Za-z_-]{20,}/g, replacement: '[REDACTED]' },
];

export function redactSecrets(input) {
  let out = String(input ?? '');
  for (const { regex, replacement } of SECRET_PATTERNS) {
    out = out.replace(regex, replacement);
  }
  return out;
}

export class AcpRpcError extends Error {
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

export function resolvePermissionResult(response, options) {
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
