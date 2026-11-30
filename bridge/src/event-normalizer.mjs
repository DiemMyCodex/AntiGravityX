import { redactSecrets } from './acp-client.mjs';
import { redactLargeBase64 } from './bridge-store.mjs';

const EFFORT_SUFFIX_REGEX = /-(low|medium|high|xhigh|max)$/i;
const PLANNER_EFFORT_PAREN_REGEX = /\s*\((low|medium|high|xhigh|max)\)\s*$/i;
const MODEL_BADGE_PAREN_REGEX = /\s*[\[(]\s*(?:leaving\s+soon|new|notice|preview|beta|experimental|deprecated)\s*[\])]\s*/gi;
export const MAX_PROMPT_BLOCKS = 16;
export const MAX_PROMPT_IMAGES = 8;
export const MAX_IMAGE_DATA_CHARS = 16 * 1024 * 1024;
const ALLOWED_IMAGE_MIME_REGEX = /^image\/[a-z0-9.+-]+$/i;
const BASE64_PAYLOAD_REGEX = /^[A-Za-z0-9+/]+={0,2}$/;
const MAX_TOOL_OUTPUT_CHARS = 48_000;

export function stripTranscriptUserWrapper(raw) {
  const text = String(raw ?? '');
  const reqMatch = text.match(/<USER_REQUEST>\s*([\s\S]*?)\s*<\/USER_REQUEST>/i);
  if (reqMatch) {
    return reqMatch[1].trim();
  }
  return text.replace(/<ADDITIONAL_METADATA>[\s\S]*$/i, '').trim();
}

export function derivePromptTitle(blocks) {
  if (!Array.isArray(blocks)) return 'New Chat';
  for (const b of blocks) {
    if (b && b.type === 'text' && typeof b.text === 'string') {
      const firstLine = b.text.split(/\r?\n/)[0]?.trim() ?? '';
      if (firstLine) return firstLine.slice(0, 48);
    }
  }
  return 'Image prompt';
}

export function normalizeAcpMode(mode) {
  const s = String(mode ?? '').trim().toLowerCase();
  if (s === 'accept_edits' || s === 'acceptedits') return 'accept-edits';
  return s || 'default';
}

export function resolveAcpModelValue(modelId, configOptions = []) {
  const raw = String(modelId ?? '').trim();
  if (!raw) return '';
  const modelOpt = Array.isArray(configOptions)
    ? configOptions.find((o) => o && (o.id === 'model' || o.category === 'model'))
    : null;
  const optionValues = Array.isArray(modelOpt?.options)
    ? modelOpt.options.map((o) => String(o.value ?? '')).filter(Boolean)
    : [];

  if (optionValues.includes(raw)) return raw;
  const stripped = raw.replace(EFFORT_SUFFIX_REGEX, '');
  if (optionValues.includes(stripped)) return stripped;
  if (optionValues.length === 0 && stripped) return stripped;
  return stripped || raw;
}

function normalizeModelLookupKey(raw) {
  return String(raw ?? '').trim().toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');
}

function stripModelLabel(label) {
  return String(label ?? '')
    .replace(MODEL_BADGE_PAREN_REGEX, ' ')
    .replace(PLANNER_EFFORT_PAREN_REGEX, ' ')
    .replace(/\s{2,}/g, ' ')
    .trim();
}

function resolvePresetDefaultFamily(modelId) {
  const raw = String(modelId ?? '').trim().toLowerCase().replace(EFFORT_SUFFIX_REGEX, '');
  if (!raw || !/orchestrator/i.test(raw)) return '';
  if (raw.includes('neon')) return 'gemini-4-neon';
  if (raw.includes('argon')) return 'gemini-4-argon';
  if (raw.includes('carbon') || raw === 'gemini-pro-orchestrator') return 'gemini-4-carbon';
  return '';
}

function parseOrchestratorRoleText(rawSpec) {
  const trimmed = String(rawSpec ?? '').trim();
  if (!trimmed) {
    return { baseSpec: '', effortRaw: '', specExact: '', specKey: '' };
  }
  let baseSpec = trimmed;
  let effortRaw = '';
  const parenMatch = trimmed.match(PLANNER_EFFORT_PAREN_REGEX);
  if (parenMatch) {
    effortRaw = parenMatch[1].toLowerCase();
    baseSpec = trimmed.slice(0, parenMatch.index).trim();
  } else {
    const idSuffixMatch = trimmed.match(EFFORT_SUFFIX_REGEX);
    if (idSuffixMatch) {
      effortRaw = idSuffixMatch[1].toLowerCase();
      baseSpec = trimmed.slice(0, idSuffixMatch.index).trim();
    }
  }
  return {
    baseSpec,
    effortRaw,
    specExact: baseSpec.toLowerCase(),
    specKey: normalizeModelLookupKey(baseSpec),
  };
}

function matchRoleModelValue(parsed, optionEntries, models = []) {
  if (!parsed?.baseSpec) return '';
  const { specExact, specKey } = parsed;
  let matchedModelValue = '';
  if (optionEntries.length > 0) {
    const exactOpt = optionEntries.find(
      (e) => e.valueExact === specExact || (e.nameExact && e.nameExact === specExact),
    );
    if (exactOpt) {
      matchedModelValue = exactOpt.value;
    } else if (specKey) {
      const keyOpt = optionEntries.find(
        (e) => e.valueKey === specKey || (e.nameKey && e.nameKey === specKey),
      );
      if (keyOpt) {
        matchedModelValue = keyOpt.value;
      } else {
        const prefixOpt = optionEntries.find(
          (e) =>
            e.valueKey.startsWith(`${specKey}-`) ||
            (e.nameKey && e.nameKey.startsWith(`${specKey}-`)) ||
            specKey.startsWith(`${e.valueKey}-`),
        );
        if (prefixOpt) matchedModelValue = prefixOpt.value;
      }
    }
  }

  if (!matchedModelValue && Array.isArray(models) && models.length > 0) {
    const modelCandidates = models
      .map((m) => {
        if (!m || typeof m !== 'object') return null;
        const id = String(m.id ?? '').trim();
        if (!id) return null;
        const baseId = id.replace(EFFORT_SUFFIX_REGEX, '');
        const family = String(m.family ?? '').trim();
        const label = stripModelLabel(m.label ?? '');
        return {
          baseId,
          idExact: id.toLowerCase(),
          baseIdExact: baseId.toLowerCase(),
          familyExact: family.toLowerCase(),
          labelExact: label.toLowerCase(),
          baseIdKey: normalizeModelLookupKey(baseId),
          familyKey: normalizeModelLookupKey(family),
          labelKey: normalizeModelLookupKey(label),
        };
      })
      .filter(Boolean);

    const exactModel = modelCandidates.find(
      (m) =>
        m.baseIdExact === specExact ||
        m.idExact === specExact ||
        (m.familyExact && m.familyExact === specExact) ||
        (m.labelExact && m.labelExact === specExact),
    );
    const matchedModel =
      exactModel ||
      (specKey
        ? modelCandidates.find(
            (m) =>
              m.baseIdKey === specKey ||
              (m.familyKey && m.familyKey === specKey) ||
              (m.labelKey && m.labelKey === specKey),
          ) ||
          modelCandidates.find(
            (m) =>
              m.baseIdKey.startsWith(`${specKey}-`) ||
              (m.familyKey && m.familyKey.startsWith(`${specKey}-`)) ||
              (m.labelKey && m.labelKey.startsWith(`${specKey}-`)),
          )
        : null);

    if (matchedModel) {
      if (optionEntries.length > 0) {
        const optFromModel = optionEntries.find(
          (e) => e.valueExact === matchedModel.baseIdExact || e.valueKey === matchedModel.baseIdKey,
        );
        matchedModelValue = optFromModel ? optFromModel.value : matchedModel.baseId;
      } else {
        matchedModelValue = matchedModel.baseId;
      }
    }
  }

  if (!matchedModelValue && optionEntries.length === 0) {
    matchedModelValue = specKey;
  }

  return matchedModelValue;
}

function resolveNativePresetForFamily(matchedModelValue, optionEntries, models = []) {
  const key = normalizeModelLookupKey(matchedModelValue);
  let targetPreset = '';
  if (key === 'gemini-4-neon') targetPreset = 'gemini-pro-orchestrator-neon';
  else if (key === 'gemini-4-carbon') targetPreset = 'gemini-pro-orchestrator';
  else if (key === 'gemini-4-argon') targetPreset = 'gemini-pro-orchestrator-argon';
  if (!targetPreset) return '';

  const targetLower = targetPreset.toLowerCase();
  if (optionEntries.some((e) => e.valueExact === targetLower)) {
    return targetPreset;
  }
  if (Array.isArray(models) && models.some((m) => String(m?.id ?? '').trim().toLowerCase() === targetLower)) {
    return targetPreset;
  }
  return '';
}

export function resolveOrchestratorAcpTarget(modelId, orchestrator, configOptions = [], models = []) {
  const rawModelId = String(modelId ?? '').trim();
  if (!rawModelId || !/orchestrator/i.test(rawModelId)) return null;

  const presetValue = resolveAcpModelValue(rawModelId, configOptions);
  const rawPlanner = typeof orchestrator?.planner === 'string' ? orchestrator.planner.trim() : '';
  if (!rawPlanner) {
    return { modelValue: presetValue, effortValue: '', routedFromOrchestrator: false };
  }

  const plannerParsed = parseOrchestratorRoleText(rawPlanner);
  if (!plannerParsed.baseSpec) {
    return { modelValue: presetValue, effortValue: '', routedFromOrchestrator: false };
  }

  const modelOpt = Array.isArray(configOptions)
    ? configOptions.find((o) => o && (o.id === 'model' || o.category === 'model'))
    : null;
  const rawOptions = Array.isArray(modelOpt?.options) ? modelOpt.options : [];
  const optionEntries = rawOptions
    .map((o) => {
      if (!o || typeof o !== 'object') return null;
      const value = String(o.value ?? o.id ?? '').trim();
      if (!value) return null;
      const name = String(o.name ?? o.label ?? '').trim();
      return {
        value,
        name,
        valueExact: value.toLowerCase(),
        nameExact: name.toLowerCase(),
        valueKey: normalizeModelLookupKey(value),
        nameKey: normalizeModelLookupKey(name),
      };
    })
    .filter(Boolean);

  const matchedModelValue = matchRoleModelValue(plannerParsed, optionEntries, models);
  if (!matchedModelValue) {
    return { modelValue: presetValue, effortValue: '', routedFromOrchestrator: false };
  }

  if (/orchestrator/i.test(matchedModelValue)) {
    return { modelValue: presetValue, effortValue: '', routedFromOrchestrator: false };
  }

  const rawExecutor = typeof orchestrator?.executor === 'string' ? orchestrator.executor.trim() : '';
  const executorParsed = rawExecutor ? parseOrchestratorRoleText(rawExecutor) : null;
  const matchedExecutorValue = executorParsed?.baseSpec
    ? matchRoleModelValue(executorParsed, optionEntries, models)
    : '';
  const isSameModelAndEffort = Boolean(matchedExecutorValue) &&
    normalizeModelLookupKey(matchedModelValue) === normalizeModelLookupKey(matchedExecutorValue) &&
    (plannerParsed.effortRaw || '') === (executorParsed.effortRaw || '');

  if (!isSameModelAndEffort) {
    const defaultFamily = resolvePresetDefaultFamily(rawModelId);
    const matchedKey = normalizeModelLookupKey(matchedModelValue);
    if (defaultFamily && (matchedModelValue.toLowerCase() === defaultFamily || matchedKey === defaultFamily)) {
      return { modelValue: presetValue, effortValue: '', routedFromOrchestrator: false };
    }
    const nativePreset = resolveNativePresetForFamily(matchedModelValue, optionEntries, models);
    if (nativePreset) {
      return { modelValue: nativePreset, effortValue: '', routedFromOrchestrator: false };
    }
  }

  let effortValue = plannerParsed.effortRaw;
  if (plannerParsed.effortRaw && Array.isArray(configOptions) && configOptions.length > 0) {
    const extracted = extractConfigFromOptions(configOptions);
    const hasThoughtOpt = configOptions.some(
      (o) => o && (o.id === 'thought_level' || o.category === 'thought_level'),
    );
    const currentOptModel = extracted.modelId ? resolveAcpModelValue(extracted.modelId, configOptions) : '';
    if (hasThoughtOpt && currentOptModel === matchedModelValue) {
      effortValue = resolveAcpEffortValue(plannerParsed.effortRaw, configOptions);
    }
  }

  return {
    modelValue: matchedModelValue,
    effortValue,
    routedFromOrchestrator: true,
  };
}

const KNOWN_EFFORT_VALUES = new Set(['low', 'medium', 'high', 'xhigh', 'max']);

const EFFORT_FALLBACK_ORDER = Object.freeze({
  max: ['xhigh', 'high', 'medium'],
  xhigh: ['high', 'medium'],
  high: ['medium'],
  low: ['medium'],
});

export function resolveAcpEffortValue(effort, configOptions = []) {
  const raw = String(effort ?? '').trim().toLowerCase();
  if (!raw) return '';
  const hasConfigOptions = Array.isArray(configOptions) && configOptions.length > 0;
  const opt = hasConfigOptions
    ? configOptions.find((o) => o && (o.id === 'thought_level' || o.category === 'thought_level'))
    : null;
  if (hasConfigOptions && !opt) return '';
  const optionValues = Array.isArray(opt?.options)
    ? opt.options.map((o) => String(o.value ?? '').toLowerCase()).filter(Boolean)
    : [];
  if (optionValues.length === 0) {
    return hasConfigOptions && opt && !String(opt.currentValue ?? '').trim() ? '' : raw;
  }
  if (optionValues.includes(raw)) return raw;
  if (!KNOWN_EFFORT_VALUES.has(raw)) return raw;
  const fallbacks = EFFORT_FALLBACK_ORDER[raw] ?? [];
  for (const candidate of fallbacks) {
    if (optionValues.includes(candidate)) return candidate;
  }
  return '';
}

export function extractConfigFromOptions(configOptions) {
  const result = { modelId: '', effort: '', mode: '' };
  if (!Array.isArray(configOptions)) return result;
  for (const opt of configOptions) {
    if (!opt || typeof opt !== 'object') continue;
    const id = String(opt.id ?? opt.category ?? '').trim().toLowerCase();
    const val = String(opt.currentValue ?? opt.current_value ?? opt.value ?? '').trim();
    if (!val) continue;
    if (id === 'model') {
      result.modelId = val;
    } else if (id === 'thought_level' || id === 'effort') {
      result.effort = val.toLowerCase();
    } else if (id === 'mode') {
      result.mode = normalizeAcpMode(val);
    }
  }
  return result;
}

export function normalizePromptBlocks(rawPrompt) {
  if (!Array.isArray(rawPrompt)) {
    if (rawPrompt === undefined || rawPrompt === null || typeof rawPrompt === 'string') {
      return { ok: true, blocks: [{ type: 'text', text: String(rawPrompt ?? '') }] };
    }
    return { ok: false, error: 'Prompt must be a string or an array of content blocks' };
  }

  if (rawPrompt.length === 0) {
    return { ok: false, error: 'Prompt content blocks cannot be empty' };
  }
  if (rawPrompt.length > MAX_PROMPT_BLOCKS) {
    return { ok: false, error: `Too many prompt content blocks (max ${MAX_PROMPT_BLOCKS})` };
  }

  const blocks = [];
  let imageCount = 0;

  for (const block of rawPrompt) {
    if (!block || typeof block !== 'object' || typeof block.type !== 'string') {
      return { ok: false, error: 'Each prompt block must be an object with a string "type"' };
    }

    const blockType = block.type.trim().toLowerCase();
    if (blockType === 'text') {
      if (typeof block.text !== 'string') {
        return { ok: false, error: 'Text prompt block requires a string "text" field' };
      }
      blocks.push({ type: 'text', text: block.text });
      continue;
    }

    if (blockType === 'image') {
      imageCount += 1;
      if (imageCount > MAX_PROMPT_IMAGES) {
        return { ok: false, error: `Too many image blocks in a single prompt (max ${MAX_PROMPT_IMAGES})` };
      }
      const mimeType = typeof block.mimeType === 'string' ? block.mimeType.trim().toLowerCase() : '';
      if (!ALLOWED_IMAGE_MIME_REGEX.test(mimeType)) {
        return { ok: false, error: 'Image prompt block requires a valid image/* mimeType' };
      }
      const rawData = typeof block.data === 'string' ? block.data.trim() : '';
      if (!rawData) {
        return { ok: false, error: 'Image prompt block requires non-empty base64 "data"' };
      }
      if (rawData.length > MAX_IMAGE_DATA_CHARS) {
        return { ok: false, error: 'Image prompt block exceeds maximum allowed size' };
      }
      if (!BASE64_PAYLOAD_REGEX.test(rawData)) {
        return { ok: false, error: 'Image prompt block contains invalid base64 data' };
      }
      blocks.push({ type: 'image', data: rawData, mimeType });
      continue;
    }

    return { ok: false, error: `Unsupported prompt block type: ${block.type}` };
  }

  return { ok: true, blocks };
}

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

function capToolOutput(text) {
  const str = String(text ?? '');
  if (str.length <= MAX_TOOL_OUTPUT_CHARS) return str;
  const head = str.slice(0, 20_000);
  const tail = str.slice(-20_000);
  const omitted = str.length - head.length - tail.length;
  return `${head}\n... [${omitted} chars omitted] ...\n${tail}`;
}

export function formatToolOutput(rawOutput, content) {
  if (typeof rawOutput === 'string' && rawOutput.length > 0) {
    return capToolOutput(redactSecrets(rawOutput));
  }
  if (rawOutput && typeof rawOutput === 'object') {
    if (typeof rawOutput.output === 'string') return capToolOutput(redactSecrets(rawOutput.output));
    if (typeof rawOutput.text === 'string') return capToolOutput(redactSecrets(rawOutput.text));
    if (typeof rawOutput.stdout === 'string' || typeof rawOutput.stderr === 'string') {
      const parts = [];
      if (rawOutput.stdout) parts.push(String(rawOutput.stdout));
      if (rawOutput.stderr) parts.push(String(rawOutput.stderr));
      return capToolOutput(redactSecrets(parts.join('\n').trim()));
    }
    try {
      return capToolOutput(redactSecrets(JSON.stringify(rawOutput)));
    } catch {
      return '';
    }
  }
  if (typeof content === 'string') {
    return capToolOutput(redactSecrets(content));
  }
  if (Array.isArray(content)) {
    const texts = [];
    for (const block of content) {
      if (typeof block === 'string') texts.push(block);
      else if (block && typeof block.text === 'string') texts.push(block.text);
      else if (block && block.content && typeof block.content.text === 'string') texts.push(block.content.text);
    }
    if (texts.length > 0) return capToolOutput(redactSecrets(texts.join('\n')));
  }
  return '';
}

function mapToolStatus(rawStatus) {
  const s = String(rawStatus ?? '').toLowerCase();
  if (s === 'completed' || s === 'done' || s === 'success') return 'completed';
  if (s === 'failed' || s === 'error') return 'failed';
  if (s === 'denied' || s === 'cancelled' || s === 'canceled') return 'denied';
  if (s === 'pending_approval') return 'pending_approval';
  return 'running';
}

export function normalizeEventForWs(evt, ctx = {}) {
  const sessionId = evt.sessionId ?? ctx.sessionId ?? '';
  const messageId = evt.messageId ?? ctx.messageId ?? '';

  switch (evt.type) {
    case 'user.delta':
    case 'user_message_chunk':
      return {
        type: 'user.delta',
        sessionId,
        messageId,
        delta: evt.text ?? evt.delta ?? '',
      };

    case 'commands.updated':
    case 'available_commands_update': {
      const rawCommands = Array.isArray(evt.commands)
        ? evt.commands
        : Array.isArray(evt.availableCommands)
          ? evt.availableCommands
          : [];
      const commands = rawCommands
        .filter((item) => item && typeof item.name === 'string' && item.name.trim())
        .map((item) => ({
          name: item.name.trim().replace(/^\/+/, ''),
          description: String(item.description ?? '').trim(),
          inputHint: String(item.inputHint ?? item.input?.hint ?? '').trim(),
        }));
      return {
        type: 'commands.updated',
        sessionId,
        commands,
      };
    }

    case 'session.info':
    case 'session_info_update':
      return {
        type: 'session.info',
        sessionId,
        title: String(evt.title ?? evt.name ?? '').trim(),
        updatedAt: String(evt.updatedAt ?? evt.updated_at ?? '').trim(),
      };

    case 'config.updated':
    case 'config_option_update':
    case 'config_options_update': {
      const configOptions = Array.isArray(evt.configOptions)
        ? evt.configOptions
        : Array.isArray(evt.options)
          ? evt.options
          : [];
      const extracted = extractConfigFromOptions(configOptions);
      const modelId = String(evt.modelId ?? evt.model_id ?? extracted.modelId ?? '').trim();
      const effort = String(evt.effort ?? evt.thought_level ?? extracted.effort ?? '').trim().toLowerCase();
      const rawMode = String(evt.mode ?? evt.modeId ?? evt.currentModeId ?? extracted.mode ?? '').trim();
      const mode = rawMode ? normalizeAcpMode(rawMode) : '';
      const orchestrator = evt.orchestrator && typeof evt.orchestrator === 'object'
        ? {
            planner: String(evt.orchestrator.planner ?? '').trim(),
            executor: String(evt.orchestrator.executor ?? '').trim(),
          }
        : null;
      return {
        type: 'config.updated',
        sessionId,
        configOptions,
        ...(modelId ? { modelId } : {}),
        ...(effort ? { effort } : {}),
        ...(mode ? { mode } : {}),
        ...(orchestrator ? { orchestrator } : {}),
      };
    }

    case 'mode.updated':
    case 'current_mode_update': {
      const mode = normalizeAcpMode(evt.modeId ?? evt.currentModeId ?? evt.mode ?? '');
      return {
        type: 'mode.updated',
        sessionId,
        mode,
        modeId: mode,
      };
    }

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
        const isAskQuestion =
          String(evt.kind ?? '').toLowerCase() === 'ask_question' ||
          String(evt.name ?? '').toLowerCase() === 'ask_question' ||
          String(evt.title ?? '').toLowerCase() === 'ask_question' ||
          Array.isArray(rawInput.questions);
        const picked = isAskQuestion
          ? JSON.stringify(rawInput)
          : rawInput.Path ??
            rawInput.path ??
            rawInput.CommandLine ??
            rawInput.command ??
            rawInput.query ??
            rawInput.url ??
            JSON.stringify(rawInput);
        const cleanPicked = typeof picked === 'string' ? picked.replace(/^"(.*)"$/, '$1') : String(picked);
        argumentsSummary = redactSecrets(cleanPicked);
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
      const resolvedName = String(evt.kind ?? evt.name ?? '').trim();
      const resolvedTitle = String(evt.title ?? '').trim();
      return {
        type: 'tool.result',
        sessionId,
        callId: String(evt.toolCallId ?? evt.callId ?? ''),
        ...(resolvedName ? { name: resolvedName } : {}),
        ...(resolvedTitle ? { title: resolvedTitle } : {}),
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
        payload: redactLargeBase64(redactSecrets(payloadStr)),
      };
    }
  }
}
