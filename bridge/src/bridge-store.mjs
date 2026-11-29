import fs from 'node:fs';
import path from 'node:path';

import { redactSecrets } from './acp-client.mjs';

export const QUOTA_CACHE_TTL_MS = 45_000;
const SAFE_SESSION_ID_REGEX = /^[A-Za-z0-9._-]{3,80}$/;
const ANSI_ESCAPE_REGEX = /\x1b\[[0-9;?]*[ -/]*[@-~]/g;

export function isPathInsideDir(baseDir, targetPath) {
  const resolvedBase = path.resolve(baseDir);
  const resolvedTarget = path.resolve(targetPath);
  return resolvedTarget.startsWith(resolvedBase + path.sep);
}

export function escapePbtxtString(str) {
  return String(str ?? '')
    .replace(/\\/g, '\\\\')
    .replace(/"/g, '\\"')
    .replace(/\r?\n/g, ' ');
}

export function loadSessionMeta(metaPath) {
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

export function saveSessionMeta(metaPath, meta) {
  if (!metaPath) return;
  try {
    const dir = path.dirname(metaPath);
    fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
    fs.writeFileSync(metaPath, JSON.stringify(meta, null, 2) + '\n', { encoding: 'utf8', mode: 0o600 });
    fs.chmodSync(metaPath, 0o600);
  } catch {
  }
}

export function redactLargeBase64(input) {
  const str = String(input ?? '');
  if (!str) return '';
  return str
    .replace(/(data:image\/[a-z0-9.+-]+;base64,)[A-Za-z0-9+/=_-]{128,}/gi, '$1[BASE64_OMITTED]')
    .replace(/("(?:data|base64Data|base64)"\s*:\s*")[A-Za-z0-9+/=_-]{128,}(")/gi, '$1[BASE64_OMITTED]$2')
    .replace(/[A-Za-z0-9+/=]{1024,}/g, '[BASE64_OMITTED]');
}

function readTailText(filePath, maxBytes = 8192) {
  let fd;
  try {
    fd = fs.openSync(filePath, 'r');
    const st = fs.fstatSync(fd);
    if (!st.isFile() || st.size <= 0) return '';
    const start = Math.max(0, st.size - maxBytes);
    const len = st.size - start;
    const buf = Buffer.allocUnsafe(len);
    const bytesRead = fs.readSync(fd, buf, 0, len, start);
    return buf.subarray(0, bytesRead).toString('utf8');
  } catch {
    return '';
  } finally {
    if (fd !== undefined) {
      try {
        fs.closeSync(fd);
      } catch {
      }
    }
  }
}

function summarizeToolActivity(toolName, args) {
  const rawName = String(toolName ?? '').trim();
  if (!rawName) return '';
  const lower = rawName.toLowerCase();
  const safeArgs = args && typeof args === 'object' ? args : {};
  const pathVal = String(safeArgs.Path ?? safeArgs.path ?? safeArgs.target_file ?? safeArgs.TargetFile ?? '').trim();
  const cmdVal = String(safeArgs.CommandLine ?? safeArgs.command ?? safeArgs.cmd ?? '').trim();
  const queryVal = String(safeArgs.query ?? safeArgs.Query ?? safeArgs.pattern ?? '').trim();
  const baseTarget = pathVal ? path.basename(pathVal) : '';

  if (/edit|replace|patch|write/.test(lower)) {
    return baseTarget ? `Edit ${baseTarget}` : `Edit file`;
  }
  if (/read|view/.test(lower)) {
    return baseTarget ? `Read ${baseTarget}` : `Read file`;
  }
  if (/run|command|shell|bash|exec/.test(lower)) {
    const shortCmd = cmdVal.replace(/\s+/g, ' ').slice(0, 44);
    return shortCmd ? `Run ${shortCmd}` : `Run command`;
  }
  if (/grep|search|find|list/.test(lower)) {
    const target = baseTarget || queryVal.slice(0, 36);
    return target ? `Search ${target}` : `Search workspace`;
  }
  const suffix = baseTarget || cmdVal.slice(0, 36);
  return suffix ? `${rawName} ${suffix}` : rawName;
}

function extractWorkerActivity(agyHomeDir, conversationId, memberInfo) {
  const direct = String(
    memberInfo?.activity ??
      memberInfo?.current_activity ??
      memberInfo?.status_text ??
      memberInfo?.action ??
      '',
  )
    .replace(/\s+/g, ' ')
    .trim();
  if (direct) return direct.slice(0, 96);

  const convId = String(conversationId ?? '').trim();
  if (!agyHomeDir || !convId || !SAFE_SESSION_ID_REGEX.test(convId)) return '';
  const brainBase = path.join(agyHomeDir, 'brain');
  const transcriptPath = path.join(brainBase, convId, '.system_generated', 'logs', 'transcript.jsonl');
  if (!isPathInsideDir(brainBase, transcriptPath)) return '';
  const tail = readTailText(transcriptPath, 8192);
  if (!tail) return '';

  const lines = tail.split('\n');
  for (let i = lines.length - 1; i >= 0; i -= 1) {
    const trimmed = lines[i].trim();
    if (!trimmed) continue;
    try {
      const entry = JSON.parse(trimmed);
      if (Array.isArray(entry?.tool_calls) && entry.tool_calls.length > 0) {
        const lastTc = entry.tool_calls[entry.tool_calls.length - 1];
        const summary = summarizeToolActivity(lastTc?.name, lastTc?.args);
        if (summary) return summary.slice(0, 96);
      }
      if (typeof entry?.thinking === 'string' && entry.thinking.trim()) {
        return 'Thinking...';
      }
    } catch {
    }
  }
  return '';
}

function parseBoardTimeMs(rawTime) {
  const s = String(rawTime ?? '').trim();
  if (!s) return 0;
  const normalized = /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}/.test(s)
    ? s.replace(' ', 'T')
    : s;
  const ms = Date.parse(normalized);
  return Number.isFinite(ms) ? ms : 0;
}

function extractBoardMentions(text, authorAgent) {
  const selfLower = String(authorAgent ?? '').trim().toLowerCase();
  const seen = new Set();
  const result = [];
  const regex = /@([A-Za-z0-9_#-]+)/g;
  let match;
  while ((match = regex.exec(String(text ?? ''))) !== null) {
    const handle = match[1];
    const lower = handle.toLowerCase();
    if (!handle || lower === selfLower || seen.has(lower)) continue;
    seen.add(lower);
    result.push(handle);
  }
  return result;
}

function makePostPreview(text) {
  return String(text ?? '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 120);
}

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

  const messages = [];
  const lastPostByAgent = new Map();
  let startedAtMs = 0;
  let updatedAtMs = 0;
  if (fs.existsSync(boardPath)) {
    try {
      const lines = fs.readFileSync(boardPath, 'utf8').split('\n');
      for (const line of lines) {
        const trimmed = line.trim();
        if (!trimmed) continue;
        try {
          const item = JSON.parse(trimmed);
          const seq = Number(item?.seq ?? 0);
          const agent = String(item?.agent ?? '');
          const cleanText = redactLargeBase64(redactSecrets(String(item?.text ?? '')));
          const time = String(item?.time ?? '');
          const timestampMs = Number(item?.timestampMs ?? item?.timestamp_ms ?? 0) || parseBoardTimeMs(time);
          const mentions = Array.isArray(item?.mentions)
            ? item.mentions.map((x) => String(x).replace(/^@+/, '').trim()).filter(Boolean)
            : extractBoardMentions(cleanText, agent);
          if (timestampMs > 0) {
            if (startedAtMs === 0 || timestampMs < startedAtMs) startedAtMs = timestampMs;
            if (timestampMs > updatedAtMs) updatedAtMs = timestampMs;
          }
          const msgObj = {
            seq,
            agent,
            text: cleanText,
            time,
            kind: String(item?.kind ?? 'post'),
            mentions,
            timestampMs,
          };
          messages.push(msgObj);
          if (agent) {
            lastPostByAgent.set(agent.toLowerCase(), {
              seq,
              preview: makePostPreview(cleanText),
            });
          }
        } catch {
        }
      }
    } catch {
    }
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
    const rawTask = taskMap[name];
    const task = typeof rawTask === 'string'
      ? rawTask
      : rawTask && typeof rawTask === 'object'
        ? String(rawTask.title ?? rawTask.description ?? '')
        : '';
    const taskStatus = rawTask && typeof rawTask === 'object' ? String(rawTask.status ?? '') : '';
    const conversationId = String(m.conversation_id ?? m.session_id ?? m.conversationId ?? '').trim();
    const activity = killed ? '' : extractWorkerActivity(agyHomeDir, conversationId, m);
    const lastPost = lastPostByAgent.get(name.toLowerCase());
    return {
      name,
      role: String(m.role ?? 'worker'),
      model: String(m.applied_model ?? m.model ?? m.desired_model ?? ''),
      state,
      killed,
      task,
      lastReadSeq: Number(m.last_read_seq ?? 0),
      activity,
      status: String(m.status ?? m.task_status ?? taskStatus ?? ''),
      lastPostSeq: lastPost?.seq ?? 0,
      lastPostPreview: lastPost?.preview ?? '',
      conversationId,
    };
  });

  const threads = Array.isArray(planDoc?.threads)
    ? planDoc.threads.map((t) => ({
        id: String(t?.id ?? ''),
        title: String(t?.title ?? ''),
        goal: String(t?.goal ?? ''),
        tasks: Array.isArray(t?.tasks) ? t.tasks.map((x) => String(x)) : [],
        status: String(t?.status ?? ''),
      }))
    : [];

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
    totalMessages: messages.length,
    startedAtMs,
    updatedAtMs,
    members,
    threads,
    messages: messages.slice(-200),
  };
}

function deriveQuotaWindowKey(windowLabel) {
  const lower = String(windowLabel ?? '').trim().toLowerCase();
  if (!lower) return 'other';
  if (/five\s*hour|5\s*h\b|5-hour/.test(lower)) return '5h';
  if (/week/.test(lower)) return 'weekly';
  return lower.replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '') || 'other';
}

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
