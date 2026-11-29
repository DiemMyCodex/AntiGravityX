import crypto from 'node:crypto';

import { normalizeEventForWs } from './event-normalizer.mjs';
import {
  WS_GUID,
  WsConnection,
  extractRequestToken,
  verifyToken,
} from './ws-transport.mjs';

/**
 * Create the HTTP -> WebSocket `/ws` upgrade handler with token verification and initial state sync.
 */
export function createWsUpgradeHandler({
  host,
  port,
  token,
  clients,
  state,
  acpClient,
  watchExternal,
  externalSync,
  handleWsMessage,
  buildStateSync,
  resetBackgroundEnteredAt,
  onClientDisconnected,
}) {
  return function handleUpgrade(req, socket, head) {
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
    resetBackgroundEnteredAt();
    if (watchExternal) {
      externalSync.reschedulePollTimer();
    }

    ws.on('message', (text) => {
      void handleWsMessage(ws, text);
    });

    const handleDisconnect = () => {
      const removed = clients.delete(ws);
      if (removed && clients.size === 0 && typeof onClientDisconnected === 'function') {
        onClientDisconnected();
      }
    };

    ws.on('close', handleDisconnect);

    ws.on('error', handleDisconnect);

    ws.sendJson(buildStateSync());
    for (const pending of acpClient.getPendingPermissions()) {
      ws.sendJson(
        normalizeEventForWs(
          { type: 'permission.request', ...pending },
          { sessionId: state.sessionId },
        ),
      );
    }
  };
}
