import fs from 'node:fs';
import path from 'node:path';

import { isPathInsideDir } from './bridge-store.mjs';
import { stripTranscriptUserWrapper } from './event-normalizer.mjs';

const SAFE_SESSION_ID_REGEX = /^[A-Za-z0-9._-]{3,80}$/;
const MAX_OUTPUT_CHARS = 2048;

function resolveTranscriptFile(agyHomeDir, sessionId) {
  if (!agyHomeDir || !sessionId || !SAFE_SESSION_ID_REGEX.test(sessionId)) return null;
  const brainBase = path.join(agyHomeDir, 'brain');
  const candidates = [
    path.join(brainBase, sessionId, '.system_generated', 'logs', 'transcript.jsonl'),
    path.join(brainBase, sessionId, 'transcript.jsonl'),
  ];
  for (const candidate of candidates) {
    if (!isPathInsideDir(brainBase, candidate)) continue;
    try {
      const st = fs.statSync(candidate);
      if (st.isFile()) {
        return { filePath: candidate, mtimeMs: Math.trunc(st.mtimeMs) };
      }
    } catch {
    }
  }
  return null;
}

function capText(raw, maxChars = MAX_OUTPUT_CHARS) {
  const str = typeof raw === 'string' ? raw : '';
  if (str.length <= maxChars) return str;
  return `${str.slice(0, maxChars)}\n... [truncated]`;
}

function parseEntryTimestampMs(entry) {
  const raw = entry.created_at ?? entry.createdAt ?? entry.timestamp ?? entry.time;
  if (typeof raw === 'number' && Number.isFinite(raw)) {
    return raw > 1e12 ? Math.trunc(raw) : Math.trunc(raw * 1000);
  }
  if (typeof raw === 'string' && raw.trim()) {
    const ms = Date.parse(raw.trim());
    if (!Number.isNaN(ms)) return ms;
  }
  return 0;
}

function summarizeArgs(args) {
  if (!args || typeof args !== 'object') return '';
  for (const key of ['CommandLine', 'command', 'Path', 'path', 'TargetFile', 'url', 'query']) {
    if (typeof args[key] === 'string' && args[key].trim()) {
      return args[key].trim().slice(0, 140);
    }
  }
  try {
    return JSON.stringify(args).slice(0, 140);
  } catch {
    return '';
  }
}

export function readSessionHistoryFromTranscript({ agyHomeDir, sessionId, limit = 60 }) {
  const resolved = resolveTranscriptFile(agyHomeDir, sessionId);
  if (!resolved) {
    return { ok: true, sessionId, found: false, mtimeMs: 0, messages: [], usage: null };
  }

  let raw = '';
  try {
    raw = fs.readFileSync(resolved.filePath, 'utf8');
  } catch {
    return { ok: true, sessionId, found: false, mtimeMs: resolved.mtimeMs, messages: [], usage: null };
  }

  const messages = [];
  let activeAssistant = null;
  const pendingCalls = [];
  let latestUsage = null;
  let seq = 0;

  for (const line of raw.split('\n')) {
    const trimmed = line.trim();
    if (!trimmed) continue;
    let entry;
    try {
      entry = JSON.parse(trimmed);
    } catch {
      continue;
    }
    if (!entry || typeof entry !== 'object') continue;

    seq += 1;
    const step = typeof entry.step_index === 'number' ? entry.step_index : seq;
    const src = String(entry.source ?? '').toUpperCase();
    const typ = String(entry.type ?? '').toUpperCase();
    const ts = parseEntryTimestampMs(entry);

    if (typ === 'USER_INPUT' && src.includes('USER')) {
      const cleanPrompt = stripTranscriptUserWrapper(entry.content);
      if (!cleanPrompt) continue;
      activeAssistant = null;
      pendingCalls.length = 0;
      messages.push({
        id: `hist-user-${step}-${seq}`,
        role: 'user',
        text: cleanPrompt,
        thought: '',
        toolCalls: [],
        timestampMs: ts,
      });
      continue;
    }

    if (typ === 'PLANNER_RESPONSE') {
      if (!activeAssistant) {
        activeAssistant = {
          id: `hist-asst-${step}-${seq}`,
          role: 'assistant',
          text: '',
          thought: '',
          toolCalls: [],
          timestampMs: ts,
        };
        messages.push(activeAssistant);
      }
      if (typeof entry.thinking === 'string' && entry.thinking) {
        activeAssistant.thought = activeAssistant.thought
          ? `${activeAssistant.thought}\n${entry.thinking}`
          : entry.thinking;
      }
      const toolCalls = Array.isArray(entry.tool_calls) ? entry.tool_calls : [];
      toolCalls.forEach((tc, idx) => {
        const callId = `hist-tc-${step}-${idx}`;
        const name = String(tc?.name ?? 'tool');
        const item = {
          callId,
          name,
          title: name,
          argumentsSummary: summarizeArgs(tc?.args),
          output: '',
          status: 'completed',
          isError: false,
        };
        activeAssistant.toolCalls.push(item);
        pendingCalls.push(item);
      });
      const contentText = typeof entry.content === 'string' ? entry.content : '';
      if (contentText) {
        activeAssistant.text = activeAssistant.text
          ? `${activeAssistant.text}\n${contentText}`
          : contentText;
      }
      const inputTokens = Number(entry.input_tokens ?? 0);
      const cacheReadTokens = Number(entry.cache_read_tokens ?? 0);
      const outputTokens = Number(entry.output_tokens ?? 0);
      if (inputTokens > 0 || cacheReadTokens > 0 || outputTokens > 0) {
        latestUsage = {
          inputTokens: Number.isFinite(inputTokens) ? inputTokens : 0,
          cacheReadTokens: Number.isFinite(cacheReadTokens) ? cacheReadTokens : 0,
          outputTokens: Number.isFinite(outputTokens) ? outputTokens : 0,
        };
      }
      if (toolCalls.length === 0 && (contentText || entry.status === 'DONE')) {
        activeAssistant = null;
      }
      continue;
    }

    if (typ === 'GENERIC' && src === 'MODEL' && pendingCalls.length > 0) {
      const target = pendingCalls.shift();
      target.output = capText(typeof entry.content === 'string' ? entry.content : '');
      target.status = 'completed';
    }
  }

  const maxMessages = Number.isFinite(Number(limit)) && Number(limit) > 0 ? Math.min(200, Math.floor(Number(limit))) : 60;
  const sliced = messages.length > maxMessages ? messages.slice(-maxMessages) : messages;

  return {
    ok: true,
    sessionId,
    found: true,
    mtimeMs: resolved.mtimeMs,
    messages: sliced,
    usage: latestUsage,
  };
}
