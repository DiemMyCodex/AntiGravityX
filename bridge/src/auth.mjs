import { spawn } from 'node:child_process';
import { EventEmitter } from 'node:events';
import { redactSecrets } from './acp-client.mjs';

const ANSI_PATTERN = /\x1b\[[0-9;?]*[ -/]*[@-~]/g;
const HTTPS_URL_PATTERN = /https:\/\/[^\s"'<>)\]]+/gi;
const PREFERRED_OAUTH_HOSTS = [
  'accounts.google.com',
  'oauth2.googleapis.com',
  'login.google.com',
];

/**
 * Extract the official Google OAuth HTTPS URL from `agy acp --login` output.
 * Validates `https:` protocol and non-empty host.
 * @param {string} rawText
 * @returns {string | null}
 */
export function extractOAuthUrl(rawText) {
  if (typeof rawText !== 'string' || rawText.length === 0) return null;
  const cleaned = rawText.replace(ANSI_PATTERN, '');
  const matches = cleaned.match(HTTPS_URL_PATTERN);
  if (!matches || matches.length === 0) return null;

  /** @type {string[]} */
  const validUrls = [];

  for (const rawCandidate of matches) {
    const candidate = rawCandidate.replace(/[.,;!?]+$/, '');
    try {
      const parsed = new URL(candidate);
      if (parsed.protocol === 'https:' && parsed.hostname) {
        validUrls.push(parsed.toString());
      }
    } catch {
      // ignore malformed URL fragments
    }
  }

  if (validUrls.length === 0) return null;

  const preferred = validUrls.find((urlStr) => {
    const host = new URL(urlStr).hostname.toLowerCase();
    return PREFERRED_OAUTH_HOSTS.some((h) => host === h || host.endsWith(`.${h}`));
  });

  return preferred ?? validUrls[0];
}

/**
 * Manages official Google OAuth login via `agy acp --login` without storing or logging raw tokens.
 */
export class AuthManager extends EventEmitter {
  /**
   * @param {Object} [options]
   * @param {string} [options.command]
   * @param {string[]} [options.args]
   * @param {string} [options.cwd]
   * @param {NodeJS.ProcessEnv} [options.env]
   * @param {number} [options.urlTimeoutMs]
   * @param {number} [options.loginTimeoutMs]
   * @param {typeof spawn} [options.spawnImpl]
   */
  constructor(options = {}) {
    super();
    this.command = options.command ?? process.env.AGY_BIN ?? 'agy';
    this.args = Array.isArray(options.args) ? [...options.args] : ['acp', '--login'];
    this.cwd = options.cwd ?? process.cwd();
    this.env = options.env ?? process.env;
    this.urlTimeoutMs = options.urlTimeoutMs ?? 15_000;
    this.loginTimeoutMs = options.loginTimeoutMs ?? 5 * 60 * 1000;
    this._spawnImpl = options.spawnImpl ?? spawn;

    /** @type {import('node:child_process').ChildProcess | null} */
    this._child = null;
    this._status = 'idle';
    this._currentUrl = '';
    this._postUrlBuffer = '';
    /** @type {Promise<{ status: string, url: string }> | null} */
    this._pendingStart = null;
    /** @type {NodeJS.Timeout | null} */
    this._loginTimer = null;
  }

  getState() {
    return {
      status: this._status,
      hasActiveProcess: Boolean(this._child && this._child.exitCode === null),
    };
  }

  /**
   * Spawn `agy acp --login`, extract official Google OAuth URL, and emit `auth.complete` on exit.
   * @param {{ force?: boolean }} [options]
   * @returns {Promise<{ status: string, url: string }>}
   */
  async startLogin(options = {}) {
    const force = Boolean(options?.force);
    if (force) {
      this.cancel();
    }
    if (!force && this._child && this._child.exitCode === null && this._currentUrl) {
      return { status: 'pending', url: this._currentUrl };
    }
    if (this._pendingStart) {
      return this._pendingStart;
    }

    this._pendingStart = new Promise((resolve, reject) => {
      let settled = false;
      let outputBuffer = '';

      const child = this._spawnImpl(this.command, this.args, {
        cwd: this.cwd,
        env: {
          ...this.env,
          BROWSER: 'echo',
        },
        stdio: ['pipe', 'pipe', 'pipe'],
      });

      this._child = child;
      this._status = 'pending';
      this._currentUrl = '';
      this._postUrlBuffer = '';

      const urlTimer = setTimeout(() => {
        if (settled) return;
        settled = true;
        this._status = 'error';
        this._cleanupChild();
        reject(new Error(`Timed out waiting for OAuth URL from "${this.command} ${this.args.join(' ')}"`));
      }, this.urlTimeoutMs);
      urlTimer.unref?.();

      this._clearLoginTimer();
      this._loginTimer = setTimeout(() => {
        this._cleanupChild();
      }, this.loginTimeoutMs);
      this._loginTimer.unref?.();

      const inspectChunk = (chunk) => {
        const text = String(chunk ?? '');
        if (settled) {
          this._postUrlBuffer = `${this._postUrlBuffer}${text}`;
          if (this._postUrlBuffer.length > 32_768) {
            this._postUrlBuffer = this._postUrlBuffer.slice(-16_384);
          }
          return;
        }
        outputBuffer += text;
        if (outputBuffer.length > 32_768) {
          outputBuffer = outputBuffer.slice(-16_384);
        }
        const foundUrl = extractOAuthUrl(outputBuffer);
        if (foundUrl) {
          settled = true;
          clearTimeout(urlTimer);
          this._currentUrl = foundUrl;
          this._status = 'pending';
          this.emit('auth.url', { status: 'pending', url: foundUrl });
          resolve({ status: 'pending', url: foundUrl });
        }
      };

      child.stdout?.setEncoding('utf8');
      child.stdout?.on('data', inspectChunk);

      child.stderr?.setEncoding('utf8');
      child.stderr?.on('data', inspectChunk);

      child.on('error', (err) => {
        if (this._child !== child) return;
        clearTimeout(urlTimer);
        this._clearLoginTimer();
        this._child = null;
        this._currentUrl = '';
        this._status = 'error';
        const safeErr = new Error(redactSecrets(`Failed to launch OAuth login: ${err.message}`));
        if (!settled) {
          settled = true;
          reject(safeErr);
        } else {
          this.emit('auth.complete', { ok: false, code: null, error: safeErr.message });
        }
      });

      child.on('exit', (code, signal) => {
        const isCurrentChild = this._child === child;
        if (!isCurrentChild) {
          if (!settled) {
            settled = true;
            reject(new Error('OAuth login superseded or cancelled.'));
          }
          return;
        }
        clearTimeout(urlTimer);
        this._clearLoginTimer();
        this._child = null;
        this._currentUrl = '';
        const ok = code === 0;
        this._status = ok ? 'completed' : 'error';

        if (!settled) {
          settled = true;
          if (ok) {
            resolve({ status: 'completed', url: '' });
          } else {
            const detail = redactSecrets(outputBuffer.trim()).slice(-200);
            reject(new Error(`OAuth login exited with code ${code ?? 'null'}${detail ? `: ${detail}` : ''}`));
          }
        }

        this.emit('auth.complete', { ok, code, signal });
      });
    }).finally(() => {
      this._pendingStart = null;
    });

    return this._pendingStart;
  }

  /**
   * Submit a pasted Google OAuth authorization code (or callback URL) to `agy acp --login` stdin
   * and wait for the CLI process to finish exchanging credentials.
   * Never logs or interpolates the submitted code.
   * @param {string} rawCode
   * @param {{ waitMs?: number }} [options]
   * @returns {Promise<{ ok: boolean, status: string, error?: string }>}
   */
  async submitCode(rawCode, options = {}) {
    const sanitized = String(rawCode ?? '').replace(/[\r\n]+/g, '').trim();
    if (!sanitized) {
      return { ok: false, status: 'error', error: 'Authorization code cannot be empty.' };
    }

    const child = this._child;
    if (!child || child.exitCode !== null || child.killed) {
      return {
        ok: false,
        status: 'error',
        error: 'No active Google sign-in session. Tap Sign in with Google first.',
      };
    }

    if (!child.stdin || child.stdin.destroyed || !child.stdin.writable) {
      return {
        ok: false,
        status: 'error',
        error: 'OAuth stdin stream is closed. Tap Sign in with Google again.',
      };
    }

    const waitMs = options.waitMs ?? 25_000;
    return new Promise((resolve) => {
      let done = false;
      const finish = (payload) => {
        if (done) return;
        done = true;
        clearTimeout(timer);
        child.off('exit', onExit);
        child.off('error', onError);
        resolve(payload);
      };

      const onExit = (code) => {
        if (code === 0) {
          finish({ ok: true, status: 'completed' });
        } else {
          const detail = redactSecrets(this._postUrlBuffer.trim()).slice(-200);
          finish({
            ok: false,
            status: 'error',
            error: detail || `OAuth verification failed (exit code ${code ?? 'null'}).`,
          });
        }
      };

      const onError = (err) => {
        finish({
          ok: false,
          status: 'error',
          error: redactSecrets(err?.message ?? 'Failed to complete OAuth login'),
        });
      };

      const timer = setTimeout(() => {
        finish({
          ok: false,
          status: 'error',
          error: 'Timed out waiting for Google OAuth verification.',
        });
      }, waitMs);
      timer.unref?.();

      child.once('exit', onExit);
      child.once('error', onError);

      try {
        child.stdin.write(`${sanitized}\n`);
      } catch (err) {
        finish({
          ok: false,
          status: 'error',
          error: redactSecrets(err?.message ?? 'Failed to write OAuth code to CLI stdin'),
        });
      }
    });
  }

  cancel() {
    this._clearLoginTimer();
    this._cleanupChild();
    this._status = 'idle';
    this._currentUrl = '';
  }

  close() {
    this.cancel();
  }

  _clearLoginTimer() {
    if (this._loginTimer) {
      clearTimeout(this._loginTimer);
      this._loginTimer = null;
    }
  }

  _cleanupChild() {
    const child = this._child;
    this._child = null;
    if (!child || child.exitCode !== null) return;
    try {
      child.stdin?.end();
    } catch {
      // ignore
    }
    try {
      child.kill('SIGTERM');
    } catch {
      // ignore
    }
  }
}

/**
 * @param {ConstructorParameters<typeof AuthManager>[0]} [options]
 */
export function createAuthManager(options = {}) {
  return new AuthManager(options);
}
