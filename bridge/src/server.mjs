import { execFile } from 'node:child_process';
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
export const DEFAULT_META_PATH = path.join(DEFAULT_TOKEN_DIR, 'session-meta.json');
export const DEFAULT_AGY_HOME_DIR = path.join(os.homedir(), '.gemini', 'antigravity-cli');

const SAFE_SESSION_ID_REGEX = /^[A-Za-z0-9._-]{3,80}$/;
const SAFE_FS_UUID_REGEX = /^[0-9a-fA-F-]{8,64}$/;
const EFFORT_SUFFIX_REGEX = /-(low|medium|high|xhigh|max)$/i;

/**
 * Strip `<USER_REQUEST>` and `<ADDITIONAL_METADATA>` wrappers from agy transcript entries.
 * @param {string} raw
 * @returns {string}
 */
export function stripTranscriptUserWrapper(raw) {
  const text = String(raw ?? '');
  const reqMatch = text.match(/<USER_REQUEST>\s*([\s\S]*?)\s*<\/USER_REQUEST>/i);
  if (reqMatch) {
    return reqMatch[1].trim();
  }
  return text.replace(/<ADDITIONAL_METADATA>[\s\S]*$/i, '').trim();
}

/**
 * Read live swarm roster, plan, and board messages from agy's `.system_generated/swarm` directory.
 * Returns null if no swarm exists for `sessionId`.
 * @param {string | null | undefined} agyHomeDir
 * @param {string | null | undefined} sessionId
 */
export function readSwarmSnapshot(agyHomeDir, sessionId) {
  if (!agyHomeDir || !sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return null;
  const brainBase = path.join(agyHomeDir, 'brain');
  const swarmDir = path.join(brainBase, sessionId, '.system_generated', 'swarm');
  if (!isPathInsideDir(brainBase, swarmDir) || !fs.existsSync(swarmDir)) return null;

  const swarmPath = path.join(swarmDir, 'swarm.json');
  const membersPath = path.join(swarmDir, 'members.json');
  const planPath = path.join(swarmDir, 'plan.json');
  const boardPath = path.join(swarmDir, 'board.jsonl');
  if (!fs.existsSync(swarmPath) && !fs.existsSync(membersPath)) return null;

  let swarmMeta = {};
  let membersDoc = {};
  let planDoc = {};
  try {
    if (fs.existsSync(swarmPath)) swarmMeta = JSON.parse(fs.readFileSync(swarmPath, 'utf8')) || {};
  } catch {
    swarmMeta = {};
  }
  try {
    if (fs.existsSync(membersPath)) membersDoc = JSON.parse(fs.readFileSync(membersPath, 'utf8')) || {};
  } catch {
    membersDoc = {};
  }
  try {
    if (fs.existsSync(planPath)) planDoc = JSON.parse(fs.readFileSync(planPath, 'utf8')) || {};
  } catch {
    planDoc = {};
  }

  const taskMap = planDoc && typeof planDoc.tasks === 'object' && planDoc.tasks ? planDoc.tasks : {};
  const rawMembers = membersDoc && typeof membersDoc.members === 'object' && membersDoc.members ? membersDoc.members : {};
  const members = Object.entries(rawMembers).map(([name, info]) => {
    const m = info && typeof info === 'object' ? info : {};
    const killed = Boolean(m.killed);
    const wakeMode = String(m.wake_mode ?? '').toLowerCase();
    const phase = String(m.phase ?? '').toUpperCase();
    const state = killed
      ? 'killed'
      : wakeMode === 'working'
        ? 'working'
        : phase === 'STOPPED'
          ? 'stopped'
          : 'waiting';
    return {
      name,
      role: String(m.role ?? 'worker'),
      model: String(m.applied_model ?? m.model ?? m.desired_model ?? ''),
      state,
      killed,
      task: typeof taskMap[name] === 'string' ? taskMap[name] : '',
      lastReadSeq: Number(m.last_read_seq ?? 0),
    };
  });

  const threads = Array.isArray(planDoc?.threads)
    ? planDoc.threads.map((t) => ({
        id: String(t?.id ?? ''),
        title: String(t?.title ?? ''),
        goal: String(t?.goal ?? ''),
        tasks: Array.isArray(t?.tasks) ? t.tasks.map((x) => String(x)) : [],
      }))
    : [];

  const messages = [];
  if (fs.existsSync(boardPath)) {
    try {
      const lines = fs.readFileSync(boardPath, 'utf8').split('\n');
      for (const line of lines) {
        const trimmed = line.trim();
        if (!trimmed) continue;
        try {
          const item = JSON.parse(trimmed);
          messages.push({
            seq: Number(item?.seq ?? 0),
            agent: String(item?.agent ?? ''),
            text: redactLargeBase64(redactSecrets(String(item?.text ?? ''))),
            time: String(item?.time ?? ''),
            kind: String(item?.kind ?? 'post'),
          });
        } catch {
          // skip malformed board line
        }
      }
    } catch {
      // ignore board read error
    }
  }

  const head = messages.length > 0 ? messages[messages.length - 1].seq : 0;
  const title =
    String(membersDoc?.title ?? '').trim() ||
    String(planDoc?.goal?.title ?? '').trim() ||
    'Active Swarm';

  return {
    active: members.some((m) => !m.killed) || messages.length > 0,
    swarmId: String(swarmMeta?.swarm_id ?? sessionId),
    title,
    goalTitle: String(planDoc?.goal?.title ?? '').trim(),
    goalLine: String(planDoc?.goal?.line ?? '').trim(),
    head,
    members,
    threads,
    messages: messages.slice(-80),
  };
}

/**
 * Derive a concise single-line title from normalized prompt content blocks.
 * @param {Array<Record<string, any>>} blocks
 * @returns {string}
 */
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

/**
 * Normalize AgentMode wire value for ACP (`accept_edits` -> `accept-edits`).
 * @param {string} mode
 * @returns {string}
 */
export function normalizeAcpMode(mode) {
  const s = String(mode ?? '').trim().toLowerCase();
  if (s === 'accept_edits' || s === 'acceptedits') return 'accept-edits';
  return s || 'default';
}

/**
 * Resolve full model id (e.g. `gemini-4-neon-high`) to ACP `configId: "model"` base value
 * (e.g. `gemini-4-neon`) using live `configOptions` when available.
 * @param {string} modelId
 * @param {Array<Record<string, any>>} configOptions
 * @returns {string}
 */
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

/**
 * Resolve effort wire value against available ACP `thought_level` options (e.g. map `max` -> `xhigh`).
 * @param {string} effort
 * @param {Array<Record<string, any>>} configOptions
 * @returns {string}
 */
export function resolveAcpEffortValue(effort, configOptions = []) {
  const raw = String(effort ?? '').trim().toLowerCase();
  if (!raw) return '';
  const opt = Array.isArray(configOptions)
    ? configOptions.find((o) => o && (o.id === 'thought_level' || o.category === 'thought_level'))
    : null;
  const optionValues = Array.isArray(opt?.options)
    ? opt.options.map((o) => String(o.value ?? '').toLowerCase()).filter(Boolean)
    : [];
  if (optionValues.includes(raw)) return raw;
  if (raw === 'max' && optionValues.includes('xhigh')) return 'xhigh';
  if (raw === 'max' && optionValues.includes('high')) return 'high';
  return raw;
}

function loadSessionMeta(metaPath) {
  if (!metaPath) return { renamed: {}, deleted: [] };
  try {
    const raw = fs.readFileSync(metaPath, 'utf8');
    const parsed = JSON.parse(raw);
    return {
      renamed: parsed && typeof parsed.renamed === 'object' && parsed.renamed ? parsed.renamed : {},
      deleted: Array.isArray(parsed?.deleted) ? parsed.deleted.map(String) : [],
    };
  } catch {
    return { renamed: {}, deleted: [] };
  }
}

function saveSessionMeta(metaPath, meta) {
  if (!metaPath) return;
  try {
    const dir = path.dirname(metaPath);
    fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
    fs.writeFileSync(metaPath, JSON.stringify(meta, null, 2) + '\n', { encoding: 'utf8', mode: 0o600 });
    fs.chmodSync(metaPath, 0o600);
  } catch {
    // Non-fatal persistence failure
  }
}

function escapePbtxtString(str) {
  return String(str ?? '')
    .replace(/\\/g, '\\\\')
    .replace(/"/g, '\\"')
    .replace(/\r?\n/g, ' ');
}

function isPathInsideDir(baseDir, targetPath) {
  const resolvedBase = path.resolve(baseDir);
  const resolvedTarget = path.resolve(targetPath);
  return resolvedTarget.startsWith(resolvedBase + path.sep);
}

/**
 * Extract `{ modelId, effort, mode }` from an ACP `configOptions` array.
 * @param {unknown} configOptions
 * @returns {{ modelId: string, effort: string, mode: string }}
 */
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

const ALLOWED_LOOPBACK_HOSTS = new Set(['127.0.0.1', 'localhost', '::1']);
const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
export const MAX_WS_PAYLOAD_BYTES = 24 * 1024 * 1024;
const MAX_HTTP_BODY_BYTES = 1 * 1024 * 1024;
export const MAX_PROMPT_BLOCKS = 16;
export const MAX_PROMPT_IMAGES = 8;
export const MAX_IMAGE_DATA_CHARS = 16 * 1024 * 1024;
const ALLOWED_IMAGE_MIME_REGEX = /^image\/[a-z0-9.+-]+$/i;
const BASE64_PAYLOAD_REGEX = /^[A-Za-z0-9+/]+={0,2}$/;
const ANSI_ESCAPE_REGEX = /\x1b\[[0-9;?]*[ -/]*[@-~]/g;
export const QUOTA_CACHE_TTL_MS = 45_000;

/**
 * Derive a normalized quota window key (`5h`, `weekly`, ...) from an `agy -p "/usage"` window label.
 * @param {string} windowLabel
 * @returns {string}
 */
function deriveQuotaWindowKey(windowLabel) {
  const lower = String(windowLabel ?? '').trim().toLowerCase();
  if (!lower) return 'other';
  if (/five\s*hour|5\s*h\b|5-hour/.test(lower)) return '5h';
  if (/week/.test(lower)) return 'weekly';
  return lower.replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '') || 'other';
}

/**
 * Parse 4-column TSV output from `agy -p "/usage"` into structured quota buckets.
 * @param {string} rawText
 * @returns {Array<{ group: string, windowLabel: string, windowKey: string, remainingPercent: number, resetAt: string }>}
 */
export function parseUsageOutput(rawText) {
  if (typeof rawText !== 'string' || !rawText.trim()) return [];
  const cleaned = rawText.replace(ANSI_ESCAPE_REGEX, '');
  const buckets = [];

  for (const rawLine of cleaned.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line) continue;
    const cols = line.split('\t');
    if (cols.length < 4) continue;

    const group = cols[0].trim();
    const windowLabel = cols[1].trim();
    const pctMatch = cols[2].trim().match(/(\d+(?:\.\d+)?)\s*%?/);
    const resetAt = cols[3].trim();
    if (!group || !windowLabel || !pctMatch) continue;

    const parsedNum = Number(pctMatch[1]);
    if (!Number.isFinite(parsedNum)) continue;
    const remainingPercent = Math.max(0, Math.min(100, Math.round(parsedNum)));

    buckets.push({
      group,
      windowLabel,
      windowKey: deriveQuotaWindowKey(windowLabel),
      remainingPercent,
      resetAt,
    });
  }

  return buckets;
}

/**
 * Strip or summarize huge raw base64 payloads so BridgeEvents and error logs never dump raw image data.
 * @param {string} input
 * @returns {string}
 */
export function redactLargeBase64(input) {
  const str = String(input ?? '');
  if (!str) return '';
  return str
    .replace(/(data:image\/[a-z0-9.+-]+;base64,)[A-Za-z0-9+/=_-]{128,}/gi, '$1[BASE64_OMITTED]')
    .replace(/("(?:data|base64Data|base64)"\s*:\s*")[A-Za-z0-9+/=_-]{128,}(")/gi, '$1[BASE64_OMITTED]$2')
    .replace(/[A-Za-z0-9+/=]{1024,}/g, '[BASE64_OMITTED]');
}

/**
 * Validate and normalize `session.prompt` payloads (string or ACP content block array).
 * @param {unknown} rawPrompt
 * @returns {{ ok: true, blocks: Array<Record<string, any>> } | { ok: false, error: string }}
 */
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
 * Reuse an existing valid persisted bridge token on disk so Android stays paired
 * across bridge restarts unless explicitly rotated or overridden.
 * @param {string | null | undefined} tokenPath
 * @param {string | null | undefined} explicitToken
 * @param {boolean} [rotate]
 * @returns {string}
 */
export function resolveOrGenerateToken(tokenPath, explicitToken, rotate = false) {
  const override = String(explicitToken ?? '').trim();
  if (override) return override;
  if (!rotate && tokenPath) {
    try {
      const existing = fs.readFileSync(tokenPath, 'utf8').trim();
      if (/^[A-Za-z0-9._~+/=-]{32,256}$/.test(existing)) {
        return existing;
      }
    } catch {
      // No valid persisted token yet
    }
  }
  return generateSessionToken();
}

/**
 * Read real `orchestrator: { planner, executor }` from `${agyHomeDir}/settings.json`.
 * @param {string | null | undefined} agyHomeDir
 * @returns {{ planner: string, executor: string }}
 */
export function readOrchestratorSettings(agyHomeDir) {
  if (!agyHomeDir) return { planner: '', executor: '' };
  const settingsPath = path.join(agyHomeDir, 'settings.json');
  try {
    const raw = fs.readFileSync(settingsPath, 'utf8');
    const parsed = JSON.parse(raw);
    const orch = parsed && typeof parsed.orchestrator === 'object' && parsed.orchestrator
      ? parsed.orchestrator
      : {};
    return {
      planner: typeof orch.planner === 'string' ? orch.planner.trim() : '',
      executor: typeof orch.executor === 'string' ? orch.executor.trim() : '',
    };
  } catch {
    return { planner: '', executor: '' };
  }
}

/**
 * Atomically update `orchestrator: { planner, executor }` inside `${agyHomeDir}/settings.json`
 * while preserving all unrelated CLI settings and enforcing 0600 permissions.
 * @param {string | null | undefined} agyHomeDir
 * @param {{ planner?: string, executor?: string }} patch
 * @returns {{ planner: string, executor: string }}
 */
export function writeOrchestratorSettings(agyHomeDir, patch) {
  const current = readOrchestratorSettings(agyHomeDir);
  const next = {
    planner: typeof patch?.planner === 'string' && patch.planner.trim()
      ? patch.planner.trim().slice(0, 200)
      : current.planner,
    executor: typeof patch?.executor === 'string' && patch.executor.trim()
      ? patch.executor.trim().slice(0, 200)
      : current.executor,
  };
  if (!agyHomeDir) return next;

  const settingsPath = path.join(agyHomeDir, 'settings.json');
  let rootObj = {};
  try {
    const raw = fs.readFileSync(settingsPath, 'utf8');
    const parsed = JSON.parse(raw);
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
      rootObj = parsed;
    }
  } catch {
    // Start with empty object if settings.json does not exist yet
  }

  rootObj.orchestrator = {
    ...(rootObj.orchestrator && typeof rootObj.orchestrator === 'object' ? rootObj.orchestrator : {}),
    planner: next.planner,
    executor: next.executor,
  };

  fs.mkdirSync(agyHomeDir, { recursive: true, mode: 0o700 });
  const tmpPath = `${settingsPath}.tmp-${process.pid}-${Date.now()}`;
  fs.writeFileSync(tmpPath, JSON.stringify(rootObj, null, 2) + '\n', { encoding: 'utf8', mode: 0o600 });
  fs.chmodSync(tmpPath, 0o600);
  fs.renameSync(tmpPath, settingsPath);
  fs.chmodSync(settingsPath, 0o600);
  return next;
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

const MAX_TOOL_OUTPUT_CHARS = 48_000;

function capToolOutput(text) {
  const str = String(text ?? '');
  if (str.length <= MAX_TOOL_OUTPUT_CHARS) return str;
  const head = str.slice(0, 20_000);
  const tail = str.slice(-20_000);
  const omitted = str.length - head.length - tail.length;
  return `${head}\n... [${omitted} chars omitted] ...\n${tail}`;
}

/**
 * Convert ACP `rawOutput` and/or `content` blocks into a clean redacted display string.
 * @param {unknown} rawOutput
 * @param {unknown} content
 * @returns {string}
 */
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
        const picked =
          rawInput.Path ??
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
        payload: redactLargeBase64(redactSecrets(payloadStr)),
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
      const currentSize = this._fragments.reduce((sum, buf) => sum + buf.length, 0);
      if (currentSize + payload.length > MAX_WS_PAYLOAD_BYTES) {
        this._fragmentOpcode = 0;
        this._fragments = [];
        this.close(1009, 'Message too large');
        return;
      }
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
 * @param {string | null} [options.metaPath]
 * @param {string | null} [options.agyHomeDir]
 * @param {string} [options.cwd]
 * @param {string} [options.brainDir]
 * @param {AcpClient} [options.acpClient]
 * @param {AuthManager} [options.authManager]
 * @param {typeof fetchLiveModels} [options.fetchModelsFn]
 * @param {typeof aggregateStats} [options.aggregateStatsFn]
 * @param {() => Promise<string | Array<Record<string, any>>>} [options.fetchQuotaFn]
 * @param {string} [options.agyCommand]
 */
export function createBridgeServer(options = {}) {
  const host = assertLoopbackHost(options.host ?? DEFAULT_HOST);
  const port = options.port ?? DEFAULT_PORT;
  const token = options.token ?? generateSessionToken();
  const tokenPath = options.tokenPath === undefined ? null : options.tokenPath;
  const metaPath = options.metaPath === undefined ? null : options.metaPath;
  const agyHomeDir = options.agyHomeDir === undefined ? DEFAULT_AGY_HOME_DIR : options.agyHomeDir;
  const cwd = options.cwd ?? process.cwd();
  const brainDir = options.brainDir;

  const ownsAcpClient = !options.acpClient;
  const ownsAuthManager = !options.authManager;
  const acpClient = options.acpClient ?? new AcpClient({ cwd });
  const authManager = options.authManager ?? new AuthManager({ cwd });
  const fetchModelsFn = options.fetchModelsFn ?? fetchLiveModels;
  const aggregateStatsFn = options.aggregateStatsFn ?? aggregateStats;
  const agyCommand = options.agyCommand ?? acpClient?.command ?? process.env.AGY_BIN ?? 'agy';
  const fetchQuotaFn = options.fetchQuotaFn ?? null;
  const watchExternal = Boolean(options.watchExternal);
  const warmOnStart = Boolean(options.warmOnStart);
  const externalWatchIntervalMs = Math.max(100, Number(options.externalWatchIntervalMs ?? 2000));
  const backgroundExternalWatchIntervalMs = Math.max(
    externalWatchIntervalMs,
    Number(options.backgroundExternalWatchIntervalMs ?? 30000),
  );
  const externalWatchCooldownMs = Math.max(0, Number(options.externalWatchCooldownMs ?? 2500));
  const backgroundAcpIdleSleepMs = Math.max(0, Number(options.backgroundAcpIdleSleepMs ?? 0));

  const MODELS_CACHE_TTL_MS = 5 * 60 * 1000;
  let modelsCache = null;
  let modelsCacheExpiresAt = 0;
  let modelsInFlight = null;
  let healthInFlight = null;
  let agyOneShotQueue = Promise.resolve();

  function runAgyCliSerialized(fn) {
    const next = agyOneShotQueue.then(() => fn(), () => fn());
    agyOneShotQueue = next.catch(() => {});
    return next;
  }

  /** @type {{ ok: boolean, updatedAt: string, buckets: Array<Record<string, any>> } | null} */
  let quotaCache = null;
  let quotaCacheExpiresAt = 0;
  let quotaEpoch = 0;
  /** @type {Promise<{ ok: boolean, updatedAt?: string, buckets: Array<Record<string, any>>, error?: string, _epoch: number }> | null} */
  let quotaInFlight = null;

  function runAgyUsageCli() {
    return runAgyCliSerialized(() => new Promise((resolve, reject) => {
      execFile(
        agyCommand,
        ['-p', '/usage'],
        {
          encoding: 'utf8',
          timeout: 15_000,
          maxBuffer: 1024 * 1024,
          env: process.env,
        },
        (err, stdout, stderr) => {
          if (err) {
            const detail = typeof stderr === 'string' && stderr.trim() ? `: ${stderr.trim().slice(0, 200)}` : '';
            reject(new Error(`Failed to fetch agy quota${detail}`));
            return;
          }
          resolve(parseUsageOutput(stdout || ''));
        },
      );
    }));
  }

  async function getQuotaSnapshot(forceRefresh = false) {
    if (forceRefresh) {
      await syncOAuthChangeIfNeeded();
    }
    if (!forceRefresh && quotaCache && Date.now() < quotaCacheExpiresAt) {
      return quotaCache;
    }
    if (quotaInFlight) {
      const existing = await quotaInFlight;
      if (!forceRefresh || existing._epoch === quotaEpoch) {
        const { _epoch, ...publicExisting } = existing;
        return publicExisting;
      }
    }

    const fetchEpoch = quotaEpoch;
    const currentFetch = (async () => {
      try {
        const rawOrParsed = fetchQuotaFn ? await fetchQuotaFn() : await runAgyUsageCli();
        const buckets = typeof rawOrParsed === 'string'
          ? parseUsageOutput(rawOrParsed)
          : Array.isArray(rawOrParsed)
            ? rawOrParsed
            : [];
        const snapshot = {
          ok: true,
          updatedAt: new Date().toISOString(),
          buckets,
        };
        if (fetchEpoch === quotaEpoch) {
          quotaCache = snapshot;
          quotaCacheExpiresAt = Date.now() + QUOTA_CACHE_TTL_MS;
        }
        return { ...snapshot, _epoch: fetchEpoch };
      } catch (err) {
        return {
          ok: false,
          error: redactLargeBase64(redactSecrets(err?.message ?? 'Failed to fetch agy quota')),
          buckets: [],
          _epoch: fetchEpoch,
        };
      } finally {
        if (quotaInFlight === currentFetch) {
          quotaInFlight = null;
        }
      }
    })();
    quotaInFlight = currentFetch;

    const result = await currentFetch;
    const { _epoch, ...publicResult } = result;
    return publicResult;
  }

  /** @type {Set<WsConnection>} */
  const clients = new Set();

  const sessionMeta = loadSessionMeta(metaPath);
  const deletedSet = new Set(sessionMeta.deleted);

  const state = {
    sessionId: null,
    cwd,
    modelId: '',
    effort: 'medium',
    mode: 'default',
    orchestrator: readOrchestratorSettings(agyHomeDir),
    authenticated: false,
    agyVersion: '',
    protocolVersion: 1,
    sessions: [],
    commands: [],
    configOptions: [],
    currentMessageId: '',
  };

  /** Tracks last config values confirmed/applied on ACP for the active session. */
  const appliedConfig = {
    sessionId: null,
    modelValue: '',
    effortValue: '',
    modeValue: '',
  };

  /** Tracks config choices requested before a session existed or while ACP was asleep. */
  const pendingConfig = {
    modelId: '',
    effort: '',
    mode: '',
  };

  let messageSeq = 1;
  const activeTurns = new Set();
  const sessionMessageIds = new Map();
  const suppressedReplaySessions = new Set();
  const EMPTY_SWARM_SIG = '0:0|0:0|0:0|0:0';
  let lastLocalTurnAt = 0;
  let lastExternalPollAt = 0;
  let backgroundEnteredAt = 0;
  let isPollingExternal = false;
  let pollTimer = null;
  let stopped = false;
  let lastSummariesSig = '';
  let lastSwarmSig = '';
  let lastOAuthSig = '';
  let pendingAuthReset = false;
  let pendingExternalCallIds = [];
  const syncedTranscript = {
    sessionId: null,
    offset: 0,
    partial: '',
    seenSteps: new Set(),
  };

  function resolveTranscriptPath(sessionId) {
    if (!agyHomeDir || !sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return null;
    const candidate = path.join(agyHomeDir, 'brain', sessionId, '.system_generated', 'logs', 'transcript.jsonl');
    return isPathInsideDir(path.join(agyHomeDir, 'brain'), candidate) ? candidate : null;
  }

  function readSwarmSignature(sessionId) {
    if (!agyHomeDir || !sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return '';
    const swarmDir = path.join(agyHomeDir, 'brain', sessionId, '.system_generated', 'swarm');
    const targets = ['swarm.json', 'members.json', 'plan.json', 'board.jsonl'].map((f) => path.join(swarmDir, f));
    return targets
      .map((p) => {
        try {
          const st = fs.statSync(p);
          return `${Math.trunc(st.mtimeMs)}:${st.size}`;
        } catch {
          return '0:0';
        }
      })
      .join('|');
  }

  function broadcastSwarmIfPresent(sessionId) {
    if (!sessionId) return;
    const swarm = readSwarmSnapshot(agyHomeDir, sessionId);
    if (swarm) {
      broadcast({ type: 'swarm.updated', sessionId, swarm });
    }
  }

  function readSummariesSignature() {
    if (!agyHomeDir) return '';
    const targets = [
      path.join(agyHomeDir, 'conversation_summaries.db'),
      path.join(agyHomeDir, 'conversation_summaries.db-wal'),
      path.join(agyHomeDir, 'conversations'),
    ];
    return targets
      .map((p) => {
        try {
          const st = fs.statSync(p);
          return `${Math.trunc(st.mtimeMs)}:${st.size}`;
        } catch {
          return '0:0';
        }
      })
      .join('|');
  }

  /**
   * Inspect metadata (exists + mtimeMs + size) of `antigravity-oauth-token` without reading or logging contents.
   * @returns {string}
   */
  function readOAuthTokenSignature() {
    if (!agyHomeDir) return '';
    const tokenFilePath = path.join(agyHomeDir, 'antigravity-oauth-token');
    try {
      const st = fs.statSync(tokenFilePath);
      if (!st.isFile()) return 'missing';
      return `1:${st.mtimeMs}:${st.size}`;
    } catch {
      return 'missing';
    }
  }

  lastOAuthSig = readOAuthTokenSignature();

  function resetAppliedConfig() {
    appliedConfig.sessionId = null;
    appliedConfig.modelValue = '';
    appliedConfig.effortValue = '';
    appliedConfig.modeValue = '';
  }

  function invalidateQuotaCache() {
    quotaCache = null;
    quotaCacheExpiresAt = 0;
    quotaEpoch += 1;
  }

  function broadcastQuotaAndState(quota) {
    broadcast({
      type: 'quota.updated',
      ok: Boolean(quota?.ok),
      updatedAt: quota?.updatedAt ?? new Date().toISOString(),
      buckets: Array.isArray(quota?.buckets) ? quota.buckets : [],
    });
    broadcast(buildStateSync());
  }

  async function syncOAuthChangeIfNeeded() {
    const currentOAuthSig = readOAuthTokenSignature();
    if (!agyHomeDir || !currentOAuthSig || currentOAuthSig === lastOAuthSig) {
      return false;
    }
    lastOAuthSig = currentOAuthSig;
    invalidateQuotaCache();
    resetAppliedConfig();

    if (activeTurns.size === 0) {
      pendingAuthReset = false;
      if (acpClient.getStatus().running) {
        await acpClient.sleep('auth_changed');
      }
    } else {
      pendingAuthReset = true;
    }
    return true;
  }

  function seedTranscriptCursor(sessionId) {
    syncedTranscript.sessionId = sessionId || null;
    syncedTranscript.offset = 0;
    syncedTranscript.partial = '';
    syncedTranscript.seenSteps.clear();
    pendingExternalCallIds = [];
    const filePath = resolveTranscriptPath(sessionId);
    if (!filePath || !fs.existsSync(filePath)) return;
    try {
      const st = fs.statSync(filePath);
      const raw = fs.readFileSync(filePath, 'utf8');
      for (const line of raw.split('\n')) {
        const trimmed = line.trim();
        if (!trimmed) continue;
        try {
          const parsed = JSON.parse(trimmed);
          if (typeof parsed.step_index === 'number') {
            syncedTranscript.seenSteps.add(parsed.step_index);
          }
        } catch {
          // ignore malformed line during cursor seed
        }
      }
      syncedTranscript.offset = st.size;
    } catch {
      // ignore stat/read failure
    }
  }

  function ensureSessionInState(sessionId, { cwd: sessionCwd = '', title = '' } = {}) {
    if (!sessionId || deletedSet.has(sessionId)) return;
    const cleanTitle = (sessionMeta.renamed[sessionId] || title || 'New Chat').trim();
    const nowIso = new Date().toISOString();
    const existingIdx = state.sessions.findIndex((s) => s && s.sessionId === sessionId);
    if (existingIdx >= 0) {
      const prev = state.sessions[existingIdx];
      const prevTitle = String(prev.title ?? '').trim();
      const shouldReplaceTitle =
        Boolean(cleanTitle) &&
        (!prevTitle || prevTitle === 'New Chat' || prevTitle === 'Session') &&
        cleanTitle !== 'New Chat';
      const updated = {
        ...prev,
        ...(sessionCwd ? { cwd: sessionCwd } : {}),
        ...(shouldReplaceTitle ? { title: cleanTitle } : {}),
        updatedAt: nowIso,
      };
      state.sessions = [
        updated,
        ...state.sessions.filter((_, idx) => idx !== existingIdx),
      ];
    } else {
      state.sessions = [
        {
          sessionId,
          cwd: sessionCwd || state.cwd,
          title: cleanTitle || 'New Chat',
          updatedAt: nowIso,
        },
        ...state.sessions,
      ];
    }
  }

  async function refreshSessionsFromAcp({ cwd: filterCwd = '' } = {}) {
    try {
      const res = await acpClient.sessionList(filterCwd ? { cwd: filterCwd } : {});
      let sessions = applySessionMetaToList(Array.isArray(res?.sessions) ? res.sessions : []);
      if (state.sessionId && !deletedSet.has(state.sessionId)) {
        const localEntry = state.sessions.find((s) => s && s.sessionId === state.sessionId);
        if (localEntry && sessions.every((s) => s && s.sessionId !== state.sessionId)) {
          sessions = [localEntry, ...sessions];
        }
      }
      state.sessions = sessions;
      return sessions;
    } catch {
      return state.sessions;
    }
  }

  function emitTranscriptEntry(sessionId, entry) {
    if (!entry || typeof entry !== 'object') return;
    const step = typeof entry.step_index === 'number' ? entry.step_index : Date.now();
    if (typeof entry.step_index === 'number') {
      if (syncedTranscript.seenSteps.has(entry.step_index)) return;
      syncedTranscript.seenSteps.add(entry.step_index);
    }

    const src = String(entry.source ?? '').toUpperCase();
    const typ = String(entry.type ?? '').toUpperCase();

    if (typ === 'USER_INPUT' && src.includes('USER')) {
      const cleanPrompt = stripTranscriptUserWrapper(entry.content);
      if (!cleanPrompt) return;
      ensureSessionInState(sessionId, { cwd: state.cwd, title: cleanPrompt.split(/\r?\n/)[0]?.slice(0, 48) ?? '' });
      broadcast(
        normalizeEventForWs(
          { type: 'user.delta', text: cleanPrompt },
          { sessionId, messageId: `ext-user-${step}` },
        ),
      );
      return;
    }

    if (typ === 'PLANNER_RESPONSE') {
      const msgId = `ext-asst-${step}`;
      if (typeof entry.thinking === 'string' && entry.thinking) {
        broadcast(
          normalizeEventForWs(
            { type: 'thought.delta', text: entry.thinking },
            { sessionId, messageId: msgId },
          ),
        );
      }
      const toolCalls = Array.isArray(entry.tool_calls) ? entry.tool_calls : [];
      if (toolCalls.length > 0) {
        pendingExternalCallIds = [];
        toolCalls.forEach((tc, idx) => {
          const callId = `ext-tc-${step}-${idx}`;
          pendingExternalCallIds.push(callId);
          broadcast(
            normalizeEventForWs(
              {
                type: 'tool.call',
                callId,
                name: tc?.name ?? 'tool',
                title: tc?.name ?? 'tool',
                rawInput: tc?.args ?? {},
                status: 'running',
              },
              { sessionId, messageId: msgId },
            ),
          );
        });
      }
      const contentText = typeof entry.content === 'string' ? entry.content : '';
      if (contentText) {
        broadcast(
          normalizeEventForWs(
            { type: 'text.delta', text: contentText },
            { sessionId, messageId: msgId },
          ),
        );
      }
      if (toolCalls.length === 0 && (contentText || entry.status === 'DONE')) {
        const hasTokens =
          Number(entry.input_tokens ?? 0) > 0 ||
          Number(entry.output_tokens ?? 0) > 0 ||
          Number(entry.cache_read_tokens ?? 0) > 0;
        broadcast(
          normalizeEventForWs(
            {
              type: 'turn.done',
              stopReason: 'end_turn',
              ...(hasTokens
                ? {
                    usage: {
                      inputTokens: Number(entry.input_tokens ?? 0),
                      cacheReadTokens: Number(entry.cache_read_tokens ?? 0),
                      outputTokens: Number(entry.output_tokens ?? 0),
                    },
                  }
                : {}),
            },
            { sessionId, messageId: msgId },
          ),
        );
      }
      return;
    }

    if (typ === 'GENERIC' && src === 'MODEL' && pendingExternalCallIds.length > 0) {
      const targetCallId = pendingExternalCallIds.shift();
      broadcast(
        normalizeEventForWs(
          {
            type: 'tool.result',
            callId: targetCallId,
            rawOutput: typeof entry.content === 'string' ? entry.content : '',
            status: 'completed',
            isError: false,
          },
          { sessionId, messageId: `ext-res-${step}` },
        ),
      );
    }
  }

  function areAllClientsBackground() {
    if (clients.size === 0) return true;
    for (const client of clients) {
      if (!client.isBackground) return false;
    }
    return true;
  }

  async function pollExternalUpdates({ force = false } = {}) {
    if (clients.size === 0 || isPollingExternal) return;
    const now = Date.now();
    const allBackground = activeTurns.size === 0 && areAllClientsBackground();
    if (allBackground && backgroundAcpIdleSleepMs > 0 && acpClient.getStatus().running) {
      const idleAnchor = Math.max(backgroundEnteredAt, lastLocalTurnAt);
      if (idleAnchor > 0 && now - idleAnchor >= backgroundAcpIdleSleepMs) {
        try {
          await acpClient.sleep('background_idle');
        } catch {
          // Non-fatal idle sleep failure
        }
      }
    }
    if (!force && allBackground) {
      if (now - lastExternalPollAt < backgroundExternalWatchIntervalMs) {
        return;
      }
    }
    isPollingExternal = true;
    lastExternalPollAt = now;
    try {
      if (await syncOAuthChangeIfNeeded()) {
        const [, quota] = await Promise.all([probeHealth(), getQuotaSnapshot(true)]);
        broadcastQuotaAndState(quota);
      }

      if (state.sessionId) {
        const currentSwarmSig = readSwarmSignature(state.sessionId);
        if (currentSwarmSig && currentSwarmSig !== lastSwarmSig) {
          lastSwarmSig = currentSwarmSig;
          if (currentSwarmSig !== EMPTY_SWARM_SIG) {
            broadcastSwarmIfPresent(state.sessionId);
          }
        }
      }

      if (state.sessionId && activeTurns.has(state.sessionId)) return;
      if (Date.now() - lastLocalTurnAt < externalWatchCooldownMs) return;

      const currentSig = readSummariesSignature();
      if (currentSig && lastSummariesSig && currentSig !== lastSummariesSig) {
        lastSummariesSig = currentSig;
        const sessions = await refreshSessionsFromAcp();
        broadcast({ type: 'session.list', sessions });
      } else if (currentSig && !lastSummariesSig) {
        lastSummariesSig = currentSig;
      }

      if (state.sessionId) {
        if (syncedTranscript.sessionId !== state.sessionId) {
          seedTranscriptCursor(state.sessionId);
        }
        const filePath = resolveTranscriptPath(state.sessionId);
        if (filePath && fs.existsSync(filePath)) {
          const st = fs.statSync(filePath);
          if (st.size < syncedTranscript.offset) {
            seedTranscriptCursor(state.sessionId);
          } else if (st.size > syncedTranscript.offset) {
            const fd = fs.openSync(filePath, 'r');
            try {
              const deltaBytes = st.size - syncedTranscript.offset;
              const buf = Buffer.allocUnsafe(deltaBytes);
              const bytesRead = fs.readSync(fd, buf, 0, deltaBytes, syncedTranscript.offset);
              syncedTranscript.offset += bytesRead;
              const text = syncedTranscript.partial + buf.subarray(0, bytesRead).toString('utf8');
              const parts = text.split('\n');
              syncedTranscript.partial = parts.pop() ?? '';
              let emitted = false;
              for (const line of parts) {
                const trimmed = line.trim();
                if (!trimmed) continue;
                try {
                  const parsed = JSON.parse(trimmed);
                  emitTranscriptEntry(state.sessionId, parsed);
                  emitted = true;
                } catch {
                  // ignore partial/corrupt JSONL row
                }
              }
              if (emitted) {
                const sessions = await refreshSessionsFromAcp();
                broadcast({ type: 'session.list', sessions });
              }
            } finally {
              fs.closeSync(fd);
            }
          }
        }
      }
    } catch {
      // Non-fatal background sync error
    } finally {
      isPollingExternal = false;
    }
  }

  /**
   * Persist current session metadata (renamed titles & deleted IDs) with 0600 permissions.
   */
  function persistSessionMeta() {
    saveSessionMeta(metaPath, {
      renamed: sessionMeta.renamed,
      deleted: Array.from(deletedSet),
    });
  }

  /**
   * Filter deleted sessions and overlay renamed titles.
   * @param {unknown} rawSessions
   * @returns {Array<Record<string, any>>}
   */
  function applySessionMetaToList(rawSessions) {
    if (!Array.isArray(rawSessions)) return [];
    return rawSessions
      .filter((s) => s && typeof s.sessionId === 'string' && !deletedSet.has(s.sessionId))
      .map((s) => {
        const renamedTitle = sessionMeta.renamed[s.sessionId];
        if (typeof renamedTitle === 'string' && renamedTitle.trim()) {
          return { ...s, title: renamedTitle.trim() };
        }
        return s;
      });
  }

  /**
   * Capture `models.currentModelId`, `modes.currentModeId`, and `configOptions`
   * returned by ACP `session/new`, `session/load`, or `session/resume`.
   * @param {any} res
   */
  function captureSessionResultState(res) {
    if (!res || typeof res !== 'object') return;
    if (Array.isArray(res.configOptions)) {
      state.configOptions = res.configOptions;
      const extracted = extractConfigFromOptions(res.configOptions);
      if (extracted.modelId) state.modelId = extracted.modelId;
      if (extracted.effort) state.effort = extracted.effort;
      if (extracted.mode) state.mode = extracted.mode;
    }
    const currentModelId = res.models?.currentModelId ?? res.models?.current_model_id;
    if (typeof currentModelId === 'string' && currentModelId.trim()) {
      state.modelId = currentModelId.trim();
    }
    const currentModeId = res.modes?.currentModeId ?? res.modes?.current_mode_id;
    if (typeof currentModeId === 'string' && currentModeId.trim()) {
      state.mode = normalizeAcpMode(currentModeId);
    }
  }

  /**
   * Snapshot what ACP itself reported as active config for `sessionId`.
   * @param {string | null} sessionId
   * @param {any} res
   */
  function syncAppliedConfigFromResult(sessionId, res) {
    const extracted = extractConfigFromOptions(res?.configOptions);
    const resModel = String(
      res?.models?.currentModelId ?? res?.models?.current_model_id ?? extracted.modelId ?? '',
    ).trim();
    const resEffort = String(extracted.effort ?? '').trim().toLowerCase();
    const resModeRaw = String(
      res?.modes?.currentModeId ?? res?.modes?.current_mode_id ?? extracted.mode ?? '',
    ).trim();

    appliedConfig.sessionId = sessionId;
    appliedConfig.modelValue = resModel ? resolveAcpModelValue(resModel, state.configOptions) : '';
    appliedConfig.effortValue = resEffort ? resolveAcpEffortValue(resEffort, state.configOptions) : '';
    appliedConfig.modeValue = resModeRaw ? normalizeAcpMode(resModeRaw) : '';
  }

  function isSessionNotFoundError(err) {
    return err instanceof AcpRpcError && /session\s+not\s+found/i.test(String(err.message ?? ''));
  }

  /**
   * Silently re-attach an existing ACP session after bridge restart or ACP idle sleep
   * without re-broadcasting duplicate history chunks to connected clients.
   * @param {string} sessionId
   * @returns {Promise<boolean>}
   */
  async function ensureSessionAttachedSilently(sessionId) {
    if (!sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return false;
    const preserved = {
      modelId: state.modelId,
      effort: state.effort,
      mode: state.mode,
    };
    suppressedReplaySessions.add(sessionId);
    try {
      const res = await acpClient.sessionResume({ sessionId, cwd: state.cwd });
      captureSessionResultState(res);
      syncAppliedConfigFromResult(sessionId, res);
      return true;
    } catch {
      return false;
    } finally {
      suppressedReplaySessions.delete(sessionId);
      if (preserved.modelId) state.modelId = preserved.modelId;
      if (preserved.effort) state.effort = preserved.effort;
      if (preserved.mode) state.mode = preserved.mode;
    }
  }

  /**
   * Apply model/effort/mode via ACP `session/set_config_option` individually.
   * Auto-resumes stale/unloaded sessions on "Session not found" instead of emitting
   * spurious config_warning toasts, and falls back cleanly to pendingConfig.
   * @param {WsConnection | null} ws
   * @param {string} sessionId
   * @param {{ modelId?: string, effort?: string, mode?: string }} desired
   * @param {{ onlyIfChanged?: boolean }} [opts]
   */
  async function applyAcpConfigOptions(ws, sessionId, desired, opts = {}) {
    if (!sessionId || !acpClient.getStatus().initialized) return;
    const onlyIfChanged = Boolean(opts.onlyIfChanged);
    const sameSession = appliedConfig.sessionId === sessionId;

    const ops = [];
    if (desired.modelId) {
      const value = resolveAcpModelValue(desired.modelId, state.configOptions);
      if (value && (!onlyIfChanged || !sameSession || appliedConfig.modelValue !== value)) {
        ops.push({ configId: 'model', value, field: 'modelValue' });
      }
    }
    if (desired.effort) {
      const value = resolveAcpEffortValue(desired.effort, state.configOptions);
      if (value && (!onlyIfChanged || !sameSession || appliedConfig.effortValue !== value)) {
        ops.push({ configId: 'thought_level', value, field: 'effortValue' });
      }
    }
    if (desired.mode) {
      const value = normalizeAcpMode(desired.mode);
      if (value && (!onlyIfChanged || !sameSession || appliedConfig.modeValue !== value)) {
        ops.push({ configId: 'mode', value, field: 'modeValue' });
      }
    }

    if (ops.length === 0) return;

    let attemptedReattach = false;
    appliedConfig.sessionId = sessionId;
    for (let i = 0; i < ops.length; i += 1) {
      const op = ops[i];
      try {
        const res = await acpClient.sessionSetConfig({
          sessionId,
          configId: op.configId,
          value: op.value,
        });
        if (Array.isArray(res?.configOptions)) {
          state.configOptions = res.configOptions;
        }
        appliedConfig[op.field] = op.value;
        if (op.configId === 'model' && desired.modelId) {
          state.modelId = desired.modelId;
        } else if (op.configId === 'thought_level') {
          state.effort = op.value;
        } else if (op.configId === 'mode') {
          state.mode = op.value;
        }
      } catch (err) {
        if (isSessionNotFoundError(err)) {
          if (!attemptedReattach) {
            attemptedReattach = true;
            const attached = await ensureSessionAttachedSilently(sessionId);
            if (attached) {
              i -= 1; // retry same op after re-attaching session
              continue;
            }
          }
          // Session not loaded yet in ACP: defer cleanly via pendingConfig without noisy warning
          if (desired.modelId) pendingConfig.modelId = desired.modelId;
          if (desired.effort) pendingConfig.effort = desired.effort;
          if (desired.mode) pendingConfig.mode = desired.mode;
          return;
        }
        if (err instanceof AcpRpcError && (err.code === -32601 || err.code === -32602)) {
          if (ws) {
            sendWsError(
              ws,
              'config_warning',
              `ACP rejected ${op.configId}="${op.value}": ${err.message}`,
              true,
            );
          }
          continue;
        }
        throw err;
      }
    }
  }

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
      message: redactLargeBase64(redactSecrets(message)),
      recoverable,
    });
  }

  /**
   * Build `state.sync` event aligned with `BridgeProtocol.parseStateSync`.
   */
  function buildStateSync() {
    const acpStatus = acpClient.getStatus();
    state.orchestrator = readOrchestratorSettings(agyHomeDir);
    return {
      type: 'state.sync',
      sessionId: state.sessionId,
      cwd: state.cwd,
      modelId: state.modelId,
      effort: state.effort,
      mode: state.mode,
      orchestrator: state.orchestrator,
      authenticated: state.authenticated,
      agyVersion: acpStatus.agentInfo?.version ?? state.agyVersion,
      sessions: state.sessions,
      commands: state.commands,
    };
  }

  async function getCachedModels() {
    if (Array.isArray(modelsCache) && modelsCache.length > 0 && Date.now() < modelsCacheExpiresAt) {
      return modelsCache;
    }
    if (modelsInFlight) {
      return modelsInFlight;
    }
    const currentFetch = runAgyCliSerialized(async () => {
      const rawModels = await fetchModelsFn();
      const mapped = (Array.isArray(rawModels) ? rawModels : []).map((m) => ({
        id: m.id,
        label: m.label,
        family: m.family ?? '',
        effort: m.effort ?? 'medium',
        badge: m.badge ?? null,
      }));
      if (mapped.length > 0) {
        modelsCache = mapped;
        modelsCacheExpiresAt = Date.now() + MODELS_CACHE_TTL_MS;
      }
      return mapped;
    }).finally(() => {
      if (modelsInFlight === currentFetch) {
        modelsInFlight = null;
      }
    });
    modelsInFlight = currentFetch;
    return currentFetch;
  }

  /**
   * Probe ACP initialize + session/list to determine live agy version and auth state.
   */
  async function probeHealth() {
    if (healthInFlight) {
      return healthInFlight;
    }
    const currentProbe = (async () => {
      await syncOAuthChangeIfNeeded();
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
            state.sessions = applySessionMetaToList(listRes.sessions);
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
    })().finally(() => {
      if (healthInFlight === currentProbe) {
        healthInFlight = null;
      }
    });
    healthInFlight = currentProbe;
    return currentProbe;
  }

  // Forward all AcpClient structured events to every connected WebSocket client
  const onAcpEvent = (evt) => {
    const evtSessionId = (typeof evt?.sessionId === 'string' && evt.sessionId) ? evt.sessionId : state.sessionId;
    const evtMessageId = (evtSessionId && sessionMessageIds.get(evtSessionId)) || state.currentMessageId;
    const normalized = normalizeEventForWs(evt, {
      sessionId: evtSessionId,
      messageId: evtMessageId,
    });

    if (
      evtSessionId &&
      suppressedReplaySessions.has(evtSessionId) &&
      (normalized.type === 'user.delta' ||
        normalized.type === 'text.delta' ||
        normalized.type === 'thought.delta' ||
        normalized.type === 'tool.call' ||
        normalized.type === 'tool.result' ||
        normalized.type === 'turn.done' ||
        normalized.type === 'config.updated' ||
        normalized.type === 'mode.updated')
    ) {
      return;
    }

    if (normalized.type === 'commands.updated') {
      state.commands = normalized.commands;
    } else if (normalized.type === 'session.info' && normalized.sessionId) {
      const effectiveTitle = sessionMeta.renamed[normalized.sessionId] || normalized.title;
      if (effectiveTitle) {
        normalized.title = effectiveTitle;
        state.sessions = state.sessions.map((s) =>
          s && s.sessionId === normalized.sessionId
            ? {
                ...s,
                title: effectiveTitle,
                ...(normalized.updatedAt ? { updatedAt: normalized.updatedAt } : {}),
              }
            : s,
        );
      }
    } else if (normalized.type === 'config.updated') {
      if (Array.isArray(normalized.configOptions) && normalized.configOptions.length > 0) {
        state.configOptions = normalized.configOptions;
      }
      if (normalized.modelId) state.modelId = normalized.modelId;
      if (normalized.effort) state.effort = normalized.effort;
      if (normalized.mode) state.mode = normalized.mode;
      if (!normalized.sessionId || normalized.sessionId === state.sessionId) {
        if (normalized.modelId) {
          appliedConfig.modelValue = resolveAcpModelValue(normalized.modelId, state.configOptions);
        }
        if (normalized.effort) {
          appliedConfig.effortValue = resolveAcpEffortValue(normalized.effort, state.configOptions);
        }
        if (normalized.mode) {
          appliedConfig.modeValue = normalizeAcpMode(normalized.mode);
        }
      }
    } else if (normalized.type === 'mode.updated') {
      if (normalized.mode) {
        state.mode = normalized.mode;
        if (!normalized.sessionId || normalized.sessionId === state.sessionId) {
          appliedConfig.modeValue = normalized.mode;
        }
      }
    }

    broadcast(normalized);
  };
  acpClient.on('event', onAcpEvent);

  const onAcpExit = (info = {}) => {
    resetAppliedConfig();
    if (!info.sleeping && !stopped) {
      if (state.modelId) pendingConfig.modelId = state.modelId;
      if (state.effort) pendingConfig.effort = state.effort;
      if (state.mode) pendingConfig.mode = state.mode;
    }
  };
  acpClient.on('exit', onAcpExit);

  let pendingAuthComplete = null;
  async function completeOAuthLogin() {
    if (pendingAuthComplete) return pendingAuthComplete;
    pendingAuthComplete = (async () => {
      state.authenticated = true;
      lastOAuthSig = readOAuthTokenSignature();
      pendingAuthReset = false;
      invalidateQuotaCache();
      resetAppliedConfig();
      if (acpClient.getStatus().running) {
        await acpClient.sleep('auth_changed');
      }
      const [health, quota] = await Promise.all([probeHealth(), getQuotaSnapshot(true)]);
      if (health?.authenticated) {
        state.authenticated = true;
      }
      broadcastQuotaAndState(quota);
      return { authenticated: state.authenticated, quota };
    })().finally(() => {
      pendingAuthComplete = null;
    });
    return pendingAuthComplete;
  }

  const onAuthComplete = (result) => {
    if (result?.ok) {
      state.authenticated = true;
      broadcast({ type: 'auth.completed', authenticated: true });
      broadcast(buildStateSync());
      void completeOAuthLogin();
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
          const sessions = await refreshSessionsFromAcp({ cwd: msg.cwd ? String(msg.cwd) : '' });
          state.authenticated = true;
          lastSummariesSig = readSummariesSignature();
          ws.sendJson({ type: 'session.list', sessions });
          break;
        }

        case 'session.new': {
          const targetCwd = msg.cwd || state.cwd;
          const res = await acpClient.sessionNew({ cwd: targetCwd });
          state.sessionId = res?.sessionId ?? null;
          state.cwd = targetCwd;
          captureSessionResultState(res);
          syncAppliedConfigFromResult(state.sessionId, res);

          const requestedModelId = msg.modelId ? String(msg.modelId) : pendingConfig.modelId;
          const requestedEffort = msg.effort ? String(msg.effort).toLowerCase() : pendingConfig.effort;
          const requestedMode = msg.mode ? normalizeAcpMode(msg.mode) : pendingConfig.mode;

          if (requestedModelId) state.modelId = requestedModelId;
          if (requestedEffort) state.effort = requestedEffort;
          if (requestedMode) state.mode = requestedMode;

          if (state.sessionId && (requestedModelId || requestedEffort || requestedMode)) {
            await applyAcpConfigOptions(
              ws,
              state.sessionId,
              {
                ...(requestedModelId ? { modelId: requestedModelId } : {}),
                ...(requestedEffort ? { effort: requestedEffort } : {}),
                ...(requestedMode ? { mode: requestedMode } : {}),
              },
              { onlyIfChanged: true },
            );
            pendingConfig.modelId = '';
            pendingConfig.effort = '';
            pendingConfig.mode = '';
          }

          state.authenticated = true;
          ensureSessionInState(state.sessionId, { cwd: targetCwd, title: 'New Chat' });
          seedTranscriptCursor(state.sessionId);
          lastSummariesSig = readSummariesSignature();
          lastSwarmSig = '';
          broadcast(buildStateSync());
          break;
        }

        case 'session.load':
        case 'session.resume': {
          const requestedId = String(msg.sessionId ?? '').trim();
          if (!requestedId) {
            sendWsError(ws, 'missing_session_id', `${msg.type} requires sessionId`, true);
            return;
          }
          if (!SAFE_SESSION_ID_REGEX.test(requestedId)) {
            sendWsError(ws, 'invalid_session_id', `Invalid sessionId for ${msg.type}`, true);
            return;
          }
          const targetCwd = msg.cwd || state.cwd;
          if (activeTurns.has(requestedId)) {
            state.sessionId = requestedId;
            state.cwd = targetCwd;
            state.authenticated = true;
            broadcast(buildStateSync());
            break;
          }
          state.currentMessageId = '';
          const res = msg.type === 'session.resume'
            ? await acpClient.sessionResume({ sessionId: requestedId, cwd: targetCwd })
            : await acpClient.sessionLoad({ sessionId: requestedId, cwd: targetCwd });

          state.sessionId = String(res?.sessionId ?? requestedId);
          state.cwd = targetCwd;
          state.authenticated = true;
          captureSessionResultState(res);
          syncAppliedConfigFromResult(state.sessionId, res);

          const requestedModelId = msg.modelId ? String(msg.modelId) : pendingConfig.modelId;
          const requestedEffort = msg.effort ? String(msg.effort).toLowerCase() : pendingConfig.effort;
          const requestedMode = msg.mode ? normalizeAcpMode(msg.mode) : pendingConfig.mode;
          if (requestedModelId) state.modelId = requestedModelId;
          if (requestedEffort) state.effort = requestedEffort;
          if (requestedMode) state.mode = requestedMode;
          if (state.sessionId && (requestedModelId || requestedEffort || requestedMode)) {
            await applyAcpConfigOptions(
              ws,
              state.sessionId,
              {
                ...(requestedModelId ? { modelId: requestedModelId } : {}),
                ...(requestedEffort ? { effort: requestedEffort } : {}),
                ...(requestedMode ? { mode: requestedMode } : {}),
              },
              { onlyIfChanged: true },
            );
            if (requestedModelId) pendingConfig.modelId = '';
            if (requestedEffort) pendingConfig.effort = '';
            if (requestedMode) pendingConfig.mode = '';
          }

          seedTranscriptCursor(state.sessionId);
          lastSummariesSig = readSummariesSignature();
          lastSwarmSig = readSwarmSignature(state.sessionId);

          broadcast({
            type: 'turn.done',
            sessionId: state.sessionId,
            stopReason: 'session_loaded',
          });
          broadcast(buildStateSync());
          broadcastSwarmIfPresent(state.sessionId);
          break;
        }

        case 'session.rename': {
          const targetId = String(msg.sessionId ?? '').trim();
          const newTitle = String(msg.title ?? '').trim().slice(0, 200);
          if (!targetId || !SAFE_SESSION_ID_REGEX.test(targetId)) {
            sendWsError(ws, 'invalid_session_id', 'session.rename requires a valid sessionId', true);
            return;
          }
          if (!newTitle) {
            sendWsError(ws, 'invalid_title', 'session.rename requires a non-empty title', true);
            return;
          }

          sessionMeta.renamed[targetId] = newTitle;
          persistSessionMeta();

          if (agyHomeDir && SAFE_FS_UUID_REGEX.test(targetId) && fs.existsSync(agyHomeDir)) {
            try {
              const annotationsDir = path.join(agyHomeDir, 'annotations');
              fs.mkdirSync(annotationsDir, { recursive: true, mode: 0o700 });
              const pbtxtPath = path.join(annotationsDir, `${targetId}.pbtxt`);
              if (isPathInsideDir(annotationsDir, pbtxtPath)) {
                const titleLine = `title:"${escapePbtxtString(newTitle)}"`;
                let content = `${titleLine}\n`;
                if (fs.existsSync(pbtxtPath)) {
                  const existing = fs.readFileSync(pbtxtPath, 'utf8');
                  if (/^title\s*:/m.test(existing)) {
                    content = existing.replace(/^title\s*:.*$/m, titleLine);
                    if (!content.endsWith('\n')) content += '\n';
                  } else {
                    content = existing ? `${titleLine}\n${existing}` : `${titleLine}\n`;
                  }
                }
                fs.writeFileSync(pbtxtPath, content, { encoding: 'utf8', mode: 0o600 });
              }
            } catch {
              // Non-fatal annotation write failure
            }
          }

          const updatedAt = new Date().toISOString();
          state.sessions = state.sessions.map((s) =>
            s && s.sessionId === targetId ? { ...s, title: newTitle, updatedAt } : s,
          );

          broadcast({
            type: 'session.info',
            sessionId: targetId,
            title: newTitle,
            updatedAt,
          });
          broadcast({
            type: 'session.list',
            sessions: state.sessions,
          });
          break;
        }

        case 'session.delete': {
          const targetId = String(msg.sessionId ?? '').trim();
          if (!targetId || !SAFE_SESSION_ID_REGEX.test(targetId)) {
            sendWsError(ws, 'invalid_session_id', 'session.delete requires a valid sessionId', true);
            return;
          }

          deletedSet.add(targetId);
          delete sessionMeta.renamed[targetId];
          persistSessionMeta();

          if (agyHomeDir && SAFE_FS_UUID_REGEX.test(targetId)) {
            const cleanupTargets = [
              {
                base: path.join(agyHomeDir, 'conversations'),
                target: path.join(agyHomeDir, 'conversations', `${targetId}.db`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'conversations'),
                target: path.join(agyHomeDir, 'conversations', `${targetId}.db-wal`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'conversations'),
                target: path.join(agyHomeDir, 'conversations', `${targetId}.db-shm`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'annotations'),
                target: path.join(agyHomeDir, 'annotations', `${targetId}.pbtxt`),
                recursive: false,
              },
              {
                base: path.join(agyHomeDir, 'brain'),
                target: path.join(agyHomeDir, 'brain', targetId),
                recursive: true,
              },
            ];
            for (const { base, target, recursive } of cleanupTargets) {
              if (!isPathInsideDir(base, target)) continue;
              try {
                fs.rmSync(target, { recursive, force: true });
              } catch {
                // Non-fatal cleanup failure
              }
            }
          }

          state.sessions = state.sessions.filter((s) => s && s.sessionId !== targetId);
          if (state.sessionId === targetId) {
            state.sessionId = null;
            state.currentMessageId = '';
            lastSwarmSig = '';
            appliedConfig.sessionId = null;
          }

          broadcast({
            type: 'session.list',
            sessions: state.sessions,
          });
          broadcast(buildStateSync());
          break;
        }

        case 'session.prompt': {
          const normalizedPrompt = normalizePromptBlocks(msg.prompt);
          if (!normalizedPrompt.ok) {
            sendWsError(ws, 'invalid_prompt', normalizedPrompt.error, true);
            return;
          }

          let sessionId = msg.sessionId || state.sessionId;
          const desiredModelId = msg.modelId ? String(msg.modelId) : pendingConfig.modelId;
          const desiredEffort = msg.effort ? String(msg.effort).toLowerCase() : pendingConfig.effort;
          const desiredMode = msg.mode ? normalizeAcpMode(msg.mode) : pendingConfig.mode;

          const createdFreshSession = !sessionId;
          if (!sessionId) {
            const created = await acpClient.sessionNew({ cwd: state.cwd });
            sessionId = created?.sessionId ?? null;
            state.sessionId = sessionId;
            captureSessionResultState(created);
            syncAppliedConfigFromResult(sessionId, created);
            if (desiredModelId) state.modelId = desiredModelId;
            if (desiredEffort) state.effort = desiredEffort;
            if (desiredMode) state.mode = desiredMode;
          }
          if (!sessionId) {
            sendWsError(ws, 'no_session', 'Unable to establish active session for prompt', true);
            return;
          }

          ensureSessionInState(sessionId, {
            cwd: state.cwd,
            title: derivePromptTitle(normalizedPrompt.blocks),
          });
          if (createdFreshSession) {
            seedTranscriptCursor(sessionId);
            lastSwarmSig = '';
            broadcast(buildStateSync());
          }

          if (desiredModelId) state.modelId = desiredModelId;
          if (desiredEffort) state.effort = desiredEffort;
          if (desiredMode) state.mode = desiredMode;

          if (desiredModelId || desiredEffort || desiredMode) {
            await acpClient.ensureStarted();
            await applyAcpConfigOptions(
              ws,
              sessionId,
              {
                ...(desiredModelId ? { modelId: desiredModelId } : {}),
                ...(desiredEffort ? { effort: desiredEffort } : {}),
                ...(desiredMode ? { mode: desiredMode } : {}),
              },
              { onlyIfChanged: true },
            );
            pendingConfig.modelId = '';
            pendingConfig.effort = '';
            pendingConfig.mode = '';
          }

          const nextMsgId = `msg-${Date.now()}-${messageSeq++}`;
          state.currentMessageId = nextMsgId;
          sessionMessageIds.set(sessionId, nextMsgId);
          activeTurns.add(sessionId);
          lastLocalTurnAt = Date.now();

          // Fire prompt asynchronously so WS stays responsive to session.cancel & permission.respond
          void (async () => {
            try {
              await acpClient.sessionPrompt({
                sessionId,
                prompt: normalizedPrompt.blocks,
              });
            } catch (err) {
              if (isSessionNotFoundError(err)) {
                const attached = await ensureSessionAttachedSilently(sessionId);
                if (attached) {
                  await applyAcpConfigOptions(
                    ws,
                    sessionId,
                    {
                      ...(desiredModelId ? { modelId: desiredModelId } : {}),
                      ...(desiredEffort ? { effort: desiredEffort } : {}),
                      ...(desiredMode ? { mode: desiredMode } : {}),
                    },
                    { onlyIfChanged: true },
                  );
                  await acpClient.sessionPrompt({
                    sessionId,
                    prompt: normalizedPrompt.blocks,
                  });
                  return;
                }
              }
              throw err;
            }
          })()
            .catch((err) => {
              const code = err instanceof AcpRpcError && err.isAuthRequired ? 'auth_required' : 'prompt_error';
              if (code === 'auth_required') {
                state.authenticated = false;
              }
              sendWsError(ws, code, err?.message ?? 'Prompt execution failed', true);
            })
            .finally(async () => {
              activeTurns.delete(sessionId);
              sessionMessageIds.delete(sessionId);
              lastLocalTurnAt = Date.now();
              if (state.sessionId === sessionId) {
                seedTranscriptCursor(sessionId);
                lastSwarmSig = readSwarmSignature(sessionId);
                broadcastSwarmIfPresent(sessionId);
              }
              lastSummariesSig = readSummariesSignature();
              if (pendingAuthReset && activeTurns.size === 0) {
                pendingAuthReset = false;
                if (acpClient.getStatus().running) {
                  try {
                    await acpClient.sleep('auth_changed');
                  } catch {
                    // Non-fatal sleep error after turn completion
                  }
                }
              }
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

        case 'orchestrator.config':
        case 'session.config': {
          const nextModelId = msg.modelId ? String(msg.modelId) : '';
          const nextEffort = msg.effort ? String(msg.effort).toLowerCase() : '';
          const nextMode = msg.mode ? normalizeAcpMode(msg.mode) : '';

          if (msg.orchestrator && typeof msg.orchestrator === 'object') {
            const planner = typeof msg.orchestrator.planner === 'string' ? msg.orchestrator.planner.trim() : '';
            const executor = typeof msg.orchestrator.executor === 'string' ? msg.orchestrator.executor.trim() : '';
            if (planner || executor) {
              state.orchestrator = writeOrchestratorSettings(agyHomeDir, { planner, executor });
              broadcast({
                type: 'config.updated',
                sessionId: state.sessionId || '',
                orchestrator: state.orchestrator,
              });
            }
          }

          if (nextModelId) state.modelId = nextModelId;
          if (nextEffort) state.effort = nextEffort;
          if (nextMode) state.mode = nextMode;

          const targetSessionId = msg.sessionId || state.sessionId;
          if (targetSessionId && acpClient.getStatus().initialized) {
            await applyAcpConfigOptions(
              ws,
              targetSessionId,
              {
                ...(nextModelId ? { modelId: nextModelId } : {}),
                ...(nextEffort ? { effort: nextEffort } : {}),
                ...(nextMode ? { mode: nextMode } : {}),
              },
              { onlyIfChanged: false },
            );
            if (nextModelId) pendingConfig.modelId = '';
            if (nextEffort) pendingConfig.effort = '';
            if (nextMode) pendingConfig.mode = '';
          } else {
            if (nextModelId) pendingConfig.modelId = nextModelId;
            if (nextEffort) pendingConfig.effort = nextEffort;
            if (nextMode) pendingConfig.mode = nextMode;
          }
          broadcast(buildStateSync());
          break;
        }

        case 'client.lifecycle': {
          const nextBackground = Boolean(msg.background);
          const wasBackground = Boolean(ws.isBackground);
          ws.isBackground = nextBackground;
          if (nextBackground) {
            if (!backgroundEnteredAt && areAllClientsBackground()) {
              backgroundEnteredAt = Date.now();
            }
          } else {
            backgroundEnteredAt = 0;
            if (wasBackground) {
              if (warmOnStart && state.authenticated && !acpClient.getStatus().running) {
                void acpClient.ensureStarted().catch(() => {});
              }
              if (watchExternal) {
                void pollExternalUpdates({ force: true });
                reschedulePollTimer();
              }
            }
          }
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
        const models = await getCachedModels();
        sendJsonResponse(res, 200, { models });
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/orchestrator') {
        state.orchestrator = readOrchestratorSettings(agyHomeDir);
        sendJsonResponse(res, 200, { ok: true, orchestrator: state.orchestrator });
        return;
      }

      if (req.method === 'GET' && parsedUrl.pathname === '/swarm') {
        const sidParam = parsedUrl.searchParams.get('sessionId')?.trim() || state.sessionId || '';
        const swarm = readSwarmSnapshot(agyHomeDir, sidParam);
        sendJsonResponse(res, 200, { ok: true, sessionId: sidParam, swarm });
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

      if (req.method === 'GET' && parsedUrl.pathname === '/quota') {
        const refreshParam = parsedUrl.searchParams.get('refresh');
        const forceRefresh = refreshParam === '1' || refreshParam === 'true';
        const quota = await getQuotaSnapshot(forceRefresh);
        sendJsonResponse(res, 200, quota);
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/login') {
        const rawBody = await readRequestBody(req);
        let force = false;
        if (rawBody.trim()) {
          try {
            const parsedBody = JSON.parse(rawBody);
            force = Boolean(parsedBody?.force);
          } catch {
            // Ignore malformed optional body and proceed with default startLogin behavior.
          }
        }
        const loginRes = await authManager.startLogin({ force });
        sendJsonResponse(res, 200, {
          status: loginRes.status ?? 'pending',
          url: loginRes.url ?? '',
        });
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/cancel') {
        await readRequestBody(req);
        if (typeof authManager.cancel === 'function') {
          authManager.cancel();
        }
        sendJsonResponse(res, 200, { ok: true });
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/code') {
        const rawBody = await readRequestBody(req);
        let parsedBody = {};
        if (rawBody.trim()) {
          try {
            parsedBody = JSON.parse(rawBody);
          } catch {
            sendJsonResponse(res, 400, {
              ok: false,
              status: 'error',
              authenticated: false,
              error: 'Invalid JSON request body',
            });
            return;
          }
        }
        const code = typeof parsedBody?.code === 'string' ? parsedBody.code.trim() : '';
        if (!code) {
          sendJsonResponse(res, 400, {
            ok: false,
            status: 'error',
            authenticated: false,
            error: 'Missing OAuth authorization code',
          });
          return;
        }
        const submitRes = await authManager.submitCode(code);
        if (!submitRes.ok) {
          sendJsonResponse(res, 200, {
            ok: false,
            status: submitRes.status ?? 'error',
            authenticated: false,
            error: redactSecrets(submitRes.error ?? 'Failed to verify authorization code'),
          });
          return;
        }
        const refreshed = await completeOAuthLogin();
        sendJsonResponse(res, 200, {
          ok: true,
          status: 'completed',
          authenticated: Boolean(refreshed?.authenticated ?? true),
          error: '',
        });
        return;
      }

      if (req.method === 'POST' && parsedUrl.pathname === '/auth/refresh') {
        await readRequestBody(req);
        if (activeTurns.size > 0) {
          sendJsonResponse(res, 409, { ok: false, error: 'turn_active' });
          return;
        }
        lastOAuthSig = readOAuthTokenSignature();
        pendingAuthReset = false;
        invalidateQuotaCache();
        resetAppliedConfig();
        if (acpClient.getStatus().running) {
          await acpClient.sleep('auth_changed');
        }
        const [health, quota] = await Promise.all([probeHealth(), getQuotaSnapshot(true)]);
        broadcastQuotaAndState(quota);
        sendJsonResponse(res, 200, {
          ok: true,
          authenticated: Boolean(health.authenticated),
          quota,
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
    backgroundEnteredAt = 0;
    if (watchExternal) {
      reschedulePollTimer();
    }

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

  function reschedulePollTimer() {
    if (!watchExternal || stopped) return;
    if (pollTimer) {
      clearTimeout(pollTimer);
      pollTimer = null;
    }
    const intervalMs = activeTurns.size === 0 && areAllClientsBackground()
      ? Math.min(backgroundExternalWatchIntervalMs, Math.max(externalWatchIntervalMs, 10_000))
      : externalWatchIntervalMs;
    pollTimer = setTimeout(() => {
      pollTimer = null;
      void pollExternalUpdates().finally(() => {
        reschedulePollTimer();
      });
    }, intervalMs);
    if (typeof pollTimer.unref === 'function') {
      pollTimer.unref();
    }
  }

  return {
    server,
    token,
    host,
    port,
    clients,
    broadcast,
    getBridgeState: () => ({ ...state }),

    async start() {
      stopped = false;
      if (tokenPath) {
        writeTokenFile(tokenPath, token);
      }
      lastSummariesSig = readSummariesSignature();
      if (watchExternal && !pollTimer) {
        reschedulePollTimer();
      }
      await new Promise((resolve, reject) => {
        server.once('error', reject);
        server.listen(port, host, () => {
          server.off('error', reject);
          resolve();
        });
      });
      if (warmOnStart) {
        void probeHealth()
          .then(() => {
            if (clients.size > 0) {
              broadcast(buildStateSync());
            }
          })
          .catch(() => {})
          .finally(() => {
            if (!stopped) {
              void getCachedModels().catch(() => {});
            }
          });
      }
      return server.address();
    },

    address() {
      return server.address();
    },

    async stop() {
      stopped = true;
      if (pollTimer) {
        clearTimeout(pollTimer);
        pollTimer = null;
      }
      acpClient.off('event', onAcpEvent);
      acpClient.off('exit', onAcpExit);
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
