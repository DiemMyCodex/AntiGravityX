import fs from 'node:fs/promises';
import { createReadStream } from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import readline from 'node:readline';

export const DEFAULT_BRAIN_DIR = path.join(os.homedir(), '.gemini', 'antigravity-cli', 'brain');
export const TOKENS_PER_BOOK = 38_900;
const STATS_CACHE_TTL_MS = 60_000;
const statsCache = new Map();

/**
 * Format a Date object as UTC YYYY-MM-DD.
 * @param {Date} date
 * @returns {string}
 */
export function formatUtcDate(date) {
  const year = date.getUTCFullYear();
  const month = String(date.getUTCMonth() + 1).padStart(2, '0');
  const day = String(date.getUTCDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

/**
 * Parse a timestamp string or epoch value into a valid Date or null.
 * @param {unknown} raw
 * @returns {Date | null}
 */
function parseTimestamp(raw) {
  if (raw === null || raw === undefined || raw === '') return null;
  if (typeof raw === 'number' && Number.isFinite(raw)) {
    const ms = raw > 1e12 ? raw : raw * 1000;
    const d = new Date(ms);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  if (typeof raw === 'string') {
    const trimmed = raw.trim();
    if (!trimmed) return null;
    const d = new Date(trimmed);
    return Number.isNaN(d.getTime()) ? null : d;
  }
  return null;
}

/**
 * Compute GitHub-style heatmap intensity level (0..4).
 * @param {number} tokens
 * @param {number} maxDailyTokens
 * @returns {number}
 */
export function computeHeatmapLevel(tokens, maxDailyTokens) {
  if (!Number.isFinite(tokens) || tokens <= 0 || maxDailyTokens <= 0) {
    return 0;
  }
  const ratio = tokens / maxDailyTokens;
  if (ratio <= 0.25) return 1;
  if (ratio <= 0.5) return 2;
  if (ratio <= 0.75) return 3;
  return 4;
}

/**
 * Discover all `transcript.jsonl` files under a brain directory.
 * Supports both `<brainDir>/<id>/transcript.jsonl` and
 * `<brainDir>/<id>/.system_generated/logs/transcript.jsonl`.
 * @param {string} brainDir
 * @returns {Promise<string[]>}
 */
export async function findTranscriptFiles(brainDir = DEFAULT_BRAIN_DIR) {
  let entries;
  try {
    entries = await fs.readdir(brainDir, { withFileTypes: true });
  } catch (err) {
    if (err && (err.code === 'ENOENT' || err.code === 'ENOTDIR')) {
      return [];
    }
    throw err;
  }

  /** @type {string[]} */
  const files = [];

  for (const entry of entries) {
    if (!entry.isDirectory()) continue;
    const convDir = path.join(brainDir, entry.name);
    const candidates = [
      path.join(convDir, '.system_generated', 'logs', 'transcript.jsonl'),
      path.join(convDir, 'transcript.jsonl'),
    ];

    for (const candidate of candidates) {
      try {
        const stat = await fs.stat(candidate);
        if (stat.isFile()) {
          files.push(candidate);
          break;
        }
      } catch {
        // try next candidate
      }
    }
  }

  files.sort();
  return files;
}

/**
 * Safely extract a non-negative finite number from candidate values.
 * @param {...unknown} values
 * @returns {number}
 */
function firstNumber(...values) {
  for (const val of values) {
    if (val === undefined || val === null || val === '') continue;
    const n = Number(val);
    if (Number.isFinite(n) && n >= 0) return n;
  }
  return 0;
}

/**
 * Determine if a transcript line counts as a conversation message.
 * @param {Record<string, any>} rec
 * @param {number} recordTokens
 * @returns {boolean}
 */
function isMessageRecord(rec, recordTokens) {
  const type = typeof rec.type === 'string' ? rec.type.toUpperCase() : '';
  const role = typeof rec.role === 'string' ? rec.role.toLowerCase() : '';

  if (type === 'SYSTEM_MESSAGE' && recordTokens === 0) {
    return false;
  }
  if (type === 'PLANNER_RESPONSE' || type === 'USER_INPUT' || type === 'ASSISTANT_MESSAGE' || type === 'USER_MESSAGE') {
    return true;
  }
  if (role === 'user' || role === 'assistant') {
    return true;
  }
  if (recordTokens > 0 || typeof rec.model === 'string') {
    return true;
  }
  return false;
}

/**
 * Aggregate real Overview stats and daily heatmap from Antigravity `transcript.jsonl` files.
 * @param {Object} [options]
 * @param {string} [options.brainDir]
 * @param {number} [options.days] Number of trailing UTC days (e.g. 7, 30); 0 means all time.
 * @param {Date} [options.now] Reference timestamp for deterministic windowing/testing.
 * @returns {Promise<{
 *   conversations: number,
 *   messages: number,
 *   totalTokens: number,
 *   activeDays: number,
 *   cacheHitRate: number,
 *   topModel: string,
 *   heatmap: Array<{ date: string, tokens: number, level: number }>,
 *   bookEquivalent: number,
 * }>}
 */
export async function aggregateStats(options = {}) {
  const brainDir = options.brainDir ?? DEFAULT_BRAIN_DIR;
  const rawDays = options.days === undefined ? 30 : Number(options.days);
  const days = Number.isFinite(rawDays) && rawDays > 0 ? Math.floor(rawDays) : 0;
  const now = options.now instanceof Date ? options.now : new Date();

  let cutoffDateStr = null;
  /** @type {string[]} */
  const windowDates = [];

  if (days > 0) {
    const todayUtc = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate()));
    const startUtc = new Date(todayUtc.getTime() - (days - 1) * 86_400_000);
    cutoffDateStr = formatUtcDate(startUtc);

    for (let i = 0; i < days; i += 1) {
      windowDates.push(formatUtcDate(new Date(startUtc.getTime() + i * 86_400_000)));
    }
  }

  const files = await findTranscriptFiles(brainDir);

  let filesSignature = '';
  const useCache = !(options.now instanceof Date);
  if (useCache) {
    const sigParts = [];
    for (const filePath of files) {
      try {
        const st = await fs.stat(filePath);
        sigParts.push(`${path.basename(path.dirname(path.dirname(path.dirname(filePath))))}:${Math.trunc(st.mtimeMs)}:${st.size}`);
      } catch {
      }
    }
    filesSignature = sigParts.join('|');
    const cacheKey = `${brainDir}:${days}`;
    const cached = statsCache.get(cacheKey);
    if (cached && cached.sig === filesSignature && Date.now() < cached.expiresAt) {
      return cached.value;
    }
  }

  let conversations = 0;
  let messages = 0;
  let totalInputTokens = 0;
  let totalCacheReadTokens = 0;
  let totalOutputTokens = 0;
  let totalTokens = 0;

  /** @type {Map<string, number>} */
  const dailyTokens = new Map();
  /** @type {Set<string>} */
  const activeDaySet = new Set();
  /** @type {Map<string, { count: number, tokens: number }>} */
  const modelUsage = new Map();

  for (const filePath of files) {
    let stat;
    try {
      stat = await fs.stat(filePath);
    } catch {
      continue;
    }
    const fallbackDateStr = formatUtcDate(stat.mtime);
    if (cutoffDateStr && fallbackDateStr < cutoffDateStr) {
      continue;
    }

    let conversationMatched = false;
    const rl = readline.createInterface({
      input: createReadStream(filePath, { encoding: 'utf8' }),
      crlfDelay: Infinity,
    });

    try {
      for await (const rawLine of rl) {
        const line = rawLine.trim();
        if (!line) continue;

        let rec;
        try {
          rec = JSON.parse(line);
        } catch {
          continue;
        }
        if (!rec || typeof rec !== 'object') continue;

        const parsedDate = parseTimestamp(rec.created_at ?? rec.createdAt ?? rec.timestamp ?? rec.time);
        const dateStr = parsedDate ? formatUtcDate(parsedDate) : fallbackDateStr;

        if (cutoffDateStr && dateStr && dateStr < cutoffDateStr) {
          continue;
        }

        const usage = rec.usage && typeof rec.usage === 'object' ? rec.usage : null;
        const inputTokens = firstNumber(rec.input_tokens, rec.inputTokens, usage?.input_tokens, usage?.inputTokens);
        const cacheReadTokens = firstNumber(
          rec.cache_read_tokens,
          rec.cacheReadTokens,
          usage?.cache_read_tokens,
          usage?.cacheReadTokens,
        );
        const outputTokens = firstNumber(rec.output_tokens, rec.outputTokens, usage?.output_tokens, usage?.outputTokens);
        const explicitTotal = firstNumber(rec.total_tokens, rec.totalTokens, usage?.total_tokens, usage?.totalTokens);
        const recordTokens = explicitTotal > 0 ? explicitTotal : inputTokens + cacheReadTokens + outputTokens;

        const countsAsMessage = isMessageRecord(rec, recordTokens);
        if (!countsAsMessage && recordTokens === 0) {
          continue;
        }

        conversationMatched = true;
        if (countsAsMessage) {
          messages += 1;
        }

        totalInputTokens += inputTokens;
        totalCacheReadTokens += cacheReadTokens;
        totalOutputTokens += outputTokens;
        totalTokens += recordTokens;

        if (dateStr) {
          dailyTokens.set(dateStr, (dailyTokens.get(dateStr) ?? 0) + recordTokens);
          activeDaySet.add(dateStr);
        }

        const modelName = typeof rec.model === 'string' ? rec.model.trim() : '';
        if (modelName) {
          const entry = modelUsage.get(modelName) ?? { count: 0, tokens: 0 };
          entry.count += 1;
          entry.tokens += recordTokens;
          modelUsage.set(modelName, entry);
        }
      }
    } catch {
      continue;
    } finally {
      rl.close();
    }

    if (conversationMatched) {
      conversations += 1;
    }
  }

  let topModel = '';
  let topScore = { count: -1, tokens: -1 };
  for (const [modelName, stats] of modelUsage.entries()) {
    if (
      stats.count > topScore.count
      || (stats.count === topScore.count && stats.tokens > topScore.tokens)
    ) {
      topModel = modelName;
      topScore = stats;
    }
  }

  const cacheDenominator = totalInputTokens + totalCacheReadTokens;
  const cacheHitRate = cacheDenominator > 0
    ? Number(Math.min(1, Math.max(0, totalCacheReadTokens / cacheDenominator)).toFixed(4))
    : 0;

  const bookEquivalent = Number((totalTokens / TOKENS_PER_BOOK).toFixed(2));

  const heatmapDates = days > 0
    ? windowDates
    : Array.from(dailyTokens.keys()).sort();

  let maxDailyTokens = 0;
  for (const d of heatmapDates) {
    const t = dailyTokens.get(d) ?? 0;
    if (t > maxDailyTokens) maxDailyTokens = t;
  }

  const heatmap = heatmapDates.map((date) => {
    const tokens = dailyTokens.get(date) ?? 0;
    return {
      date,
      tokens,
      level: computeHeatmapLevel(tokens, maxDailyTokens),
    };
  });

  const result = {
    conversations,
    messages,
    totalTokens,
    activeDays: activeDaySet.size,
    cacheHitRate,
    topModel,
    heatmap,
    bookEquivalent,
  };
  if (useCache) {
    statsCache.set(`${brainDir}:${days}`, {
      sig: filesSignature,
      expiresAt: Date.now() + STATS_CACHE_TTL_MS,
      value: result,
    });
  }
  return result;
}
