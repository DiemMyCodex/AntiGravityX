#!/usr/bin/env node
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

import {
  DEFAULT_AGY_HOME_DIR,
  DEFAULT_HOST,
  DEFAULT_META_PATH,
  DEFAULT_PID_PATH,
  DEFAULT_PORT,
  DEFAULT_TOKEN_PATH,
  createBridgeServer,
  resolveOrGenerateToken,
} from '../src/server.mjs';

const args = process.argv.slice(2);
const rotateToken = args.includes('--rotate-token');

// Lower CPU scheduling priority (+10 nice) so background PRoot work yields cleanly to foreground apps/games.
try {
  os.setPriority(0, 10);
} catch {
  // Ignore if platform denies priority adjustment
}

let pairTokenFile = '';
const pairIdx = args.indexOf('--pair-token-file');
if (pairIdx >= 0 && args[pairIdx + 1]) {
  pairTokenFile = args[pairIdx + 1];
}

const port = Number(process.env.AGX_BRIDGE_PORT || DEFAULT_PORT);
if (!Number.isInteger(port) || port < 1 || port > 65535) {
  process.stderr.write(`Invalid AGX_BRIDGE_PORT: ${process.env.AGX_BRIDGE_PORT}\n`);
  process.exit(1);
}

const tokenPath = process.env.AGX_TOKEN_PATH || DEFAULT_TOKEN_PATH;
const pidPath = process.env.AGX_PID_PATH || DEFAULT_PID_PATH;
const metaPath = process.env.AGX_META_PATH || DEFAULT_META_PATH;
const agyHomeDir = process.env.AGX_AGY_HOME_DIR || DEFAULT_AGY_HOME_DIR;
const brainDir = process.env.AGX_BRAIN_DIR || undefined;
const cwd = process.env.AGX_CWD || process.cwd();

let pairFileToken = '';
if (pairTokenFile) {
  try {
    pairFileToken = fs.readFileSync(pairTokenFile, 'utf8').trim();
  } catch {
    // ignore missing/unreadable pair token file
  } finally {
    try {
      fs.unlinkSync(pairTokenFile);
    } catch {
      // ignore cleanup failure
    }
  }
}

const explicitToken = process.env.AGX_BRIDGE_TOKEN?.trim() || pairFileToken;
const token = resolveOrGenerateToken(tokenPath, explicitToken, rotateToken);

const bridge = createBridgeServer({
  host: DEFAULT_HOST,
  port,
  token,
  tokenPath,
  metaPath,
  agyHomeDir,
  brainDir,
  cwd,
  watchExternal: true,
  warmOnStart: true,
  backgroundAcpIdleSleepMs: 60_000,
});

function writePidFile(targetPath) {
  const dir = path.dirname(targetPath);
  fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
  fs.writeFileSync(targetPath, `${process.pid}\n`, { encoding: 'utf8', mode: 0o600 });
  fs.chmodSync(targetPath, 0o600);
}

function removePidFile(targetPath) {
  try {
    fs.unlinkSync(targetPath);
  } catch {
    // ignore if already removed
  }
}

let shuttingDown = false;
async function shutdown(signal) {
  if (shuttingDown) return;
  shuttingDown = true;
  process.stderr.write(`AntiGravityX bridge stopping (${signal})...\n`);
  try {
    await bridge.stop();
  } finally {
    removePidFile(pidPath);
  }
  process.exit(0);
}

process.on('SIGINT', () => {
  void shutdown('SIGINT');
});
process.on('SIGTERM', () => {
  void shutdown('SIGTERM');
});

try {
  const addr = await bridge.start();
  writePidFile(pidPath);
  const boundPort = typeof addr === 'object' && addr ? addr.port : port;
  // Never print the raw token to stdout/stderr.
  process.stdout.write(
    `AntiGravityX bridge listening on http://${DEFAULT_HOST}:${boundPort} (token file: ${tokenPath}, pid: ${process.pid})\n`,
  );
} catch (err) {
  removePidFile(pidPath);
  process.stderr.write(`Failed to start AntiGravityX bridge: ${err?.message ?? err}\n`);
  process.exit(1);
}
