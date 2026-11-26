import test, { after, before, describe } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

import {
  TOKENS_PER_BOOK,
  aggregateStats,
  computeHeatmapLevel,
  findTranscriptFiles,
} from '../src/stats.mjs';

let tmpDir;
let brainDir;

before(() => {
  tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'agx-stats-test-'));
  brainDir = path.join(tmpDir, 'brain');
  fs.mkdirSync(brainDir, { recursive: true });

  // Conversation 1: real antigravity-cli nested layout (.system_generated/logs/transcript.jsonl)
  const conv1Logs = path.join(brainDir, 'conv-1', '.system_generated', 'logs');
  fs.mkdirSync(conv1Logs, { recursive: true });
  fs.writeFileSync(
    path.join(conv1Logs, 'transcript.jsonl'),
    [
      JSON.stringify({
        type: 'SYSTEM_MESSAGE',
        created_at: '2026-11-26T10:00:00Z',
        content: 'System prompt',
      }),
      JSON.stringify({
        type: 'USER_INPUT',
        created_at: '2026-11-26T10:01:00Z',
        content: 'Build bridge',
      }),
      JSON.stringify({
        type: 'PLANNER_RESPONSE',
        created_at: '2026-11-26T10:01:10Z',
        model: 'gemini-4-neon-high',
        input_tokens: 10_000,
        cache_read_tokens: 30_000,
        output_tokens: 5_000,
      }),
      'malformed-json-line {{{',
      JSON.stringify({
        type: 'PLANNER_RESPONSE',
        created_at: '2026-11-26T10:02:00Z',
        model: 'gemini-4-neon-high',
        input_tokens: 10_000,
        cache_read_tokens: 20_000,
        output_tokens: 2_800,
      }),
    ].join('\n') + '\n',
    'utf8',
  );

  // Conversation 2: flat spec layout (<id>/transcript.jsonl) within 7-day window
  const conv2Dir = path.join(brainDir, 'conv-2');
  fs.mkdirSync(conv2Dir, { recursive: true });
  fs.writeFileSync(
    path.join(conv2Dir, 'transcript.jsonl'),
    [
      JSON.stringify({
        role: 'user',
        created_at: '2026-11-23T08:00:00Z',
        content: 'Review code',
      }),
      JSON.stringify({
        role: 'assistant',
        created_at: '2026-11-23T08:01:00Z',
        model: 'claude-opus-5-5-high',
        input_tokens: 20_000,
        cache_read_tokens: 10_000,
        output_tokens: 10_000,
      }),
    ].join('\n') + '\n',
    'utf8',
  );

  // Conversation 3: older than 7 days, inside 30-day window
  const conv3Dir = path.join(brainDir, 'conv-3');
  fs.mkdirSync(conv3Dir, { recursive: true });
  fs.writeFileSync(
    path.join(conv3Dir, 'transcript.jsonl'),
    [
      JSON.stringify({
        type: 'PLANNER_RESPONSE',
        created_at: '2026-11-10T12:00:00Z',
        model: 'claude-opus-5-5-high',
        input_tokens: 5_000,
        cache_read_tokens: 5_000,
        output_tokens: 2_000,
      }),
    ].join('\n') + '\n',
    'utf8',
  );

  // Conversation 4: older than 30 days (only visible when days=0)
  const conv4Dir = path.join(brainDir, 'conv-4');
  fs.mkdirSync(conv4Dir, { recursive: true });
  fs.writeFileSync(
    path.join(conv4Dir, 'transcript.jsonl'),
    [
      JSON.stringify({
        type: 'PLANNER_RESPONSE',
        created_at: '2026-09-01T09:00:00Z',
        model: 'gemini-3.8-flash-medium',
        input_tokens: 15_000,
        cache_read_tokens: 5_000,
        output_tokens: 5_000,
      }),
    ].join('\n') + '\n',
    'utf8',
  );
});

after(() => {
  if (tmpDir) {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

describe('stats.mjs transcript aggregator', () => {
  const refNow = new Date('2026-11-26T18:00:00Z');

  test('discovers both nested .system_generated/logs/transcript.jsonl and flat transcript.jsonl', async () => {
    const files = await findTranscriptFiles(brainDir);
    assert.equal(files.length, 4);
    assert.ok(files.some((f) => f.endsWith(path.join('conv-1', '.system_generated', 'logs', 'transcript.jsonl'))));
    assert.ok(files.some((f) => f.endsWith(path.join('conv-2', 'transcript.jsonl'))));
  });

  test('aggregates 7-day window accurately including cacheHitRate, topModel, heatmap, and bookEquivalent', async () => {
    const stats = await aggregateStats({ brainDir, days: 7, now: refNow });

    // conv-1 (Nov 26): 3 messages (1 USER_INPUT + 2 PLANNER_RESPONSE), tokens = 45000 + 32800 = 77800
    // conv-2 (Nov 23): 2 messages (user + assistant), tokens = 40000
    assert.equal(stats.conversations, 2);
    assert.equal(stats.messages, 5);
    assert.equal(stats.totalTokens, 117_800);
    assert.equal(stats.activeDays, 2);

    // input = 10000 + 10000 + 20000 = 40000; cache_read = 30000 + 20000 + 10000 = 60000
    // cacheHitRate = 60000 / (40000 + 60000) = 0.6
    assert.equal(stats.cacheHitRate, 0.6);
    assert.equal(stats.topModel, 'gemini-4-neon-high');
    assert.equal(stats.bookEquivalent, Number((117_800 / TOKENS_PER_BOOK).toFixed(2)));

    assert.equal(stats.heatmap.length, 7);
    assert.equal(stats.heatmap[0].date, '2026-11-20');
    assert.equal(stats.heatmap[6].date, '2026-11-26');
    assert.equal(stats.heatmap[6].tokens, 77_800);
    assert.equal(stats.heatmap[6].level, 4);

    const nov23 = stats.heatmap.find((c) => c.date === '2026-11-23');
    assert.ok(nov23);
    assert.equal(nov23.tokens, 40_000);
    assert.ok(nov23.level >= 2 && nov23.level <= 3);

    const nov21 = stats.heatmap.find((c) => c.date === '2026-11-21');
    assert.equal(nov21.tokens, 0);
    assert.equal(nov21.level, 0);
  });

  test('supports 30-day and all-time (days=0) windows', async () => {
    const stats30 = await aggregateStats({ brainDir, days: 30, now: refNow });
    assert.equal(stats30.conversations, 3);
    assert.equal(stats30.messages, 6);
    assert.equal(stats30.totalTokens, 129_800);
    assert.equal(stats30.activeDays, 3);
    assert.equal(stats30.heatmap.length, 30);

    const statsAll = await aggregateStats({ brainDir, days: 0, now: refNow });
    assert.equal(statsAll.conversations, 4);
    assert.equal(statsAll.messages, 7);
    assert.equal(statsAll.totalTokens, 154_800);
    assert.equal(statsAll.activeDays, 4);
    assert.equal(statsAll.heatmap.length, 4);
    assert.equal(statsAll.heatmap[0].date, '2026-09-01');
  });

  test('handles missing brain directory gracefully with zeroed metrics', async () => {
    const stats = await aggregateStats({
      brainDir: path.join(tmpDir, 'does-not-exist'),
      days: 7,
      now: refNow,
    });
    assert.equal(stats.conversations, 0);
    assert.equal(stats.messages, 0);
    assert.equal(stats.totalTokens, 0);
    assert.equal(stats.activeDays, 0);
    assert.equal(stats.cacheHitRate, 0);
    assert.equal(stats.topModel, '');
    assert.equal(stats.bookEquivalent, 0);
    assert.equal(stats.heatmap.length, 7);
    assert.ok(stats.heatmap.every((c) => c.tokens === 0 && c.level === 0));
  });

  test('computeHeatmapLevel buckets ratios cleanly into 0..4', () => {
    assert.equal(computeHeatmapLevel(0, 100), 0);
    assert.equal(computeHeatmapLevel(10, 100), 1);
    assert.equal(computeHeatmapLevel(40, 100), 2);
    assert.equal(computeHeatmapLevel(70, 100), 3);
    assert.equal(computeHeatmapLevel(100, 100), 4);
  });
});
