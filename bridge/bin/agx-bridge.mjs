#!/usr/bin/env node
import fs from 'node:fs';
import path from 'node:path';

import {
  DEFAULT_AGY_HOME_DIR,
  DEFAULT_HOST,
  DEFAULT_META_PATH,
  DEFAULT_PID_PATH,
  DEFAULT_PORT,
  DEFAULT_TOKEN_PATH,
  createBridgeServer,
  generateSessionToken,
} from '../src/server.mjs';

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
const token = process.env.AGX_BRIDGE_TOKEN?.trim() || generateSessionToken();

const bridge = createBridgeServer({
  host: DEFAULT_HOST,
  port,
  token,
  tokenPath,
  metaPath,
  agyHomeDir,
  brainDir,
  cwd,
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
