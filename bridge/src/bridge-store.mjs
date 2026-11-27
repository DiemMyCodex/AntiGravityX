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
        }
      }
    } catch {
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
