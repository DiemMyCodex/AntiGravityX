import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { EventEmitter } from 'node:events';

export const TOKEN_HEADER = 'x-agx-token';
export const TOKEN_QUERY_PARAM = 'token';
export const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
export const MAX_WS_PAYLOAD_BYTES = 24 * 1024 * 1024;
const MAX_HTTP_BODY_BYTES = 1 * 1024 * 1024;
const ALLOWED_LOOPBACK_HOSTS = new Set(['127.0.0.1', 'localhost', '::1']);

export function assertLoopbackHost(host) {
  const normalized = String(host ?? '').trim().toLowerCase();
  if (!ALLOWED_LOOPBACK_HOSTS.has(normalized)) {
    throw new Error(`Bridge server must bind strictly to loopback (127.0.0.1), refused host "${host}"`);
  }
  return normalized;
}

export function generateSessionToken() {
  return crypto.randomBytes(32).toString('hex');
}

export function writeTokenFile(tokenPath, token) {
  const dir = path.dirname(tokenPath);
  fs.mkdirSync(dir, { recursive: true, mode: 0o700 });
  fs.writeFileSync(tokenPath, `${token}\n`, { encoding: 'utf8', mode: 0o600 });
  fs.chmodSync(tokenPath, 0o600);
}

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
    }
  }
  return generateSessionToken();
}

export function verifyToken(expected, candidate) {
  if (typeof expected !== 'string' || expected.length === 0) return false;
  if (typeof candidate !== 'string' || candidate.length === 0) return false;
  const a = Buffer.from(expected, 'utf8');
  const b = Buffer.from(candidate.trim(), 'utf8');
  if (a.length !== b.length) return false;
  return crypto.timingSafeEqual(a, b);
}

export function extractRequestToken(req, parsedUrl) {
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

export function sendJsonResponse(res, statusCode, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

export function readRequestBody(req) {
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

export class WsConnection extends EventEmitter {
  constructor(socket, initialHead = Buffer.alloc(0)) {
    super();
    this.socket = socket;
    this.closed = false;
    this._buffer = Buffer.alloc(0);
    this._pendingChunks = [];
    this._pendingTotalBytes = 0;
    this._expectedFrameBytes = -1;
    this._fragmentOpcode = 0;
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

  sendText(text) {
    if (this.closed || this.socket.destroyed) return false;
    try {
      this.socket.write(encodeWsFrame(0x1, Buffer.from(text, 'utf8')));
      return true;
    } catch {
      return false;
    }
  }

  sendJson(obj) {
    return this.sendText(JSON.stringify(obj));
  }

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

  _onData(chunk) {
    if (this.closed) return;
    if (chunk && chunk.length > 0) {
      this._pendingChunks.push(chunk);
      this._pendingTotalBytes += chunk.length;
    }

    if (this._expectedFrameBytes > 0 && this._buffer.length + this._pendingTotalBytes < this._expectedFrameBytes) {
      return;
    }

    if (this._pendingChunks.length > 0) {
      if (this._buffer.length > 0) {
        this._pendingChunks.unshift(this._buffer);
        this._pendingTotalBytes += this._buffer.length;
      }
      this._buffer = Buffer.concat(this._pendingChunks, this._pendingTotalBytes);
      this._pendingChunks = [];
      this._pendingTotalBytes = 0;
    }

    while (this._buffer.length >= 2) {
      const b0 = this._buffer[0];
      const b1 = this._buffer[1];
      const fin = (b0 & 0x80) !== 0;
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let payloadLen = b1 & 0x7f;
      let offset = 2;

      if (payloadLen === 126) {
        if (this._buffer.length < 4) {
          this._expectedFrameBytes = 4;
          return;
        }
        payloadLen = this._buffer.readUInt16BE(2);
        offset = 4;
      } else if (payloadLen === 127) {
        if (this._buffer.length < 10) {
          this._expectedFrameBytes = 10;
          return;
        }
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
      if (this._buffer.length < frameLen) {
        this._expectedFrameBytes = frameLen;
        return;
      }
      this._expectedFrameBytes = -1;

      let maskKey = null;
      if (masked) {
        maskKey = this._buffer.subarray(offset, offset + 4);
        offset += 4;
      }

      const payload = Buffer.allocUnsafe(payloadLen);
      this._buffer.copy(payload, 0, offset, offset + payloadLen);
      this._buffer = frameLen < this._buffer.length ? Buffer.from(this._buffer.subarray(frameLen)) : Buffer.alloc(0);

      if (maskKey) {
        const m0 = maskKey[0];
        const m1 = maskKey[1];
        const m2 = maskKey[2];
        const m3 = maskKey[3];
        let i = 0;
        const limit = payload.length - 3;
        while (i < limit) {
          payload[i] ^= m0;
          payload[i + 1] ^= m1;
          payload[i + 2] ^= m2;
          payload[i + 3] ^= m3;
          i += 4;
        }
        while (i < payload.length) {
          payload[i] ^= maskKey[i & 3];
          i += 1;
        }
      }

      this._handleFrame(fin, opcode, payload);
    }
    this._expectedFrameBytes = -1;
  }

  _handleFrame(fin, opcode, payload) {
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
