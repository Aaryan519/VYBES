import http from 'node:http';
import crypto from 'node:crypto';
import net from 'node:net';
import os from 'node:os';
import { URL } from 'node:url';

/**
 * VYBES Stateless Distributed Calling Signaling & Token Service
 *
 * Production architecture:
 * - Zero-dependency RFC 6455 WebSocket signaling server (horizontal stateless pods behind L4/L7 LB)
 * - Optional Redis Pub/Sub bridge (REDIS_HOST/REDIS_PORT) for cross-pod signaling & distributed presence
 * - Short-lived HMAC-SHA256 JWT room access tokens (default TTL 15 min) with roomId/uid/role/region claims
 * - Ephemeral coturn TURN REST credentials (RFC draft-uberti-behave-turn-rest / HMAC-SHA1)
 * - Sliding-window per-UID & per-IP rate limiting + anti-spam call initiation protection
 * - Prometheus-compatible /metrics, /healthz, /readyz, and graceful SIGTERM draining
 *
 * All secrets MUST come from environment variables in production (never hardcoded).
 */

const PORT = Number(process.env.PORT || 8089);
const REGION = process.env.VYBES_REGION || 'us-east-1';
const NODE_ID = process.env.HOSTNAME || `vybes-sig-${crypto.randomBytes(3).toString('hex')}`;
const JWT_SECRET = process.env.VYBES_CALL_JWT_SECRET || crypto.randomBytes(32).toString('hex');
const TURN_SHARED_SECRET = process.env.VYBES_TURN_SHARED_SECRET || '';
const TURN_URLS = (process.env.VYBES_TURN_URLS || '')
  .split(',')
  .map((s) => s.trim())
  .filter(Boolean);
const LIVEKIT_WSS_URL = (process.env.VYBES_LIVEKIT_WSS_URL || '').trim();
const MAX_PARTICIPANTS_PER_ROOM = Math.min(32, Math.max(2, Number(process.env.VYBES_MAX_ROOM_PARTICIPANTS || 16)));
const TOKEN_TTL_SEC = Math.min(3600, Math.max(60, Number(process.env.VYBES_TOKEN_TTL_SEC || 900)));
const RATE_LIMIT_MAX_PER_MIN = Number(process.env.VYBES_RATE_LIMIT_PER_MIN || 120);
const REDIS_HOST = (process.env.REDIS_HOST || '').trim();
const REDIS_PORT = Number(process.env.REDIS_PORT || 6379);

const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';

// In-memory local pod maps (bridged across pods via Redis Pub/Sub when REDIS_HOST is set)
/** @type {Map<string, Set<ClientConn>>} */
const rooms = new Map();
/** @type {Set<ClientConn>} */
const allClients = new Set();
/** @type {Map<string, number[]>} */
const rateBuckets = new Map();

let isDraining = false;
const stats = {
  startedAt: Date.now(),
  totalUpgrades: 0,
  rejectedAuth: 0,
  rejectedRateLimit: 0,
  rejectedRoomFull: 0,
  messagesRelayed: 0,
  tokensIssued: 0,
  peakConcurrentConnections: 0,
  redisConnected: false,
};

// --- Base64URL & Short-Lived JWT Helpers ---

function b64urlEncode(buf) {
  return Buffer.from(buf).toString('base64').replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_');
}

function b64urlDecode(str) {
  const padded = str.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (str.length % 4)) % 4);
  return Buffer.from(padded, 'base64');
}

export function issueRoomJwt({ uid, roomId, role = 'PARTICIPANT', region = REGION, ttlSec = TOKEN_TTL_SEC }) {
  const nowSec = Math.floor(Date.now() / 1000);
  const header = b64urlEncode(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
  const payload = b64urlEncode(
    JSON.stringify({
      sub: uid,
      room: roomId,
      role,
      region,
      iat: nowSec,
      exp: nowSec + ttlSec,
      jti: crypto.randomBytes(8).toString('hex'),
    })
  );
  const sig = b64urlEncode(crypto.createHmac('sha256', JWT_SECRET).update(`${header}.${payload}`).digest());
  return { token: `${header}.${payload}.${sig}`, expiresAtEpochMs: (nowSec + ttlSec) * 1000 };
}

export function verifyRoomJwt(token, expectedRoomId = null) {
  if (!token || typeof token !== 'string') return { ok: false, error: 'Missing token' };
  const parts = token.split('.');
  if (parts.length !== 3) return { ok: false, error: 'Malformed JWT' };
  const [header, payload, sig] = parts;
  const expected = b64urlEncode(crypto.createHmac('sha256', JWT_SECRET).update(`${header}.${payload}`).digest());
  const sigBuf = Buffer.from(sig);
  const expBuf = Buffer.from(expected);
  if (sigBuf.length !== expBuf.length || !crypto.timingSafeEqual(sigBuf, expBuf)) {
    return { ok: false, error: 'Invalid JWT signature' };
  }
  let claims;
  try {
    claims = JSON.parse(b64urlDecode(payload).toString('utf8'));
  } catch {
    return { ok: false, error: 'Invalid JWT payload' };
  }
  const nowSec = Math.floor(Date.now() / 1000);
  if (!claims.sub || !claims.room || typeof claims.exp !== 'number') {
    return { ok: false, error: 'Missing required JWT claims' };
  }
  if (nowSec >= claims.exp) {
    return { ok: false, error: 'Token expired' };
  }
  if (expectedRoomId && claims.room !== expectedRoomId) {
    return { ok: false, error: 'Token room mismatch' };
  }
  return { ok: true, claims };
}

/**
 * Generates ephemeral coturn TURN REST credentials (HMAC-SHA1).
 */
export function buildEphemeralTurnServers(uid) {
  if (!TURN_URLS.length || !TURN_SHARED_SECRET) {
    return [];
  }
  const expiry = Math.floor(Date.now() / 1000) + 3600;
  const username = `${expiry}:${uid}`;
  const credential = crypto.createHmac('sha1', TURN_SHARED_SECRET).update(username).digest('base64');
  return TURN_URLS.map((url) => ({
    urls: [url],
    username,
    credential,
    isTurn: true,
  }));
}

// --- Sliding-Window Rate Limiter ---

function checkRateLimit(key, limit = RATE_LIMIT_MAX_PER_MIN, windowMs = 60_000) {
  const now = Date.now();
  const bucket = rateBuckets.get(key) || [];
  const pruned = bucket.filter((ts) => now - ts < windowMs);
  if (pruned.length >= limit) {
    rateBuckets.set(key, pruned);
    return false;
  }
  pruned.push(now);
  rateBuckets.set(key, pruned);
  return true;
}

// Periodic cleanup of stale rate-limit buckets
const rateCleanupTimer = setInterval(() => {
  const cutoff = Date.now() - 60_000;
  for (const [k, list] of rateBuckets.entries()) {
    const kept = list.filter((ts) => ts >= cutoff);
    if (kept.length === 0) rateBuckets.delete(k);
    else rateBuckets.set(k, kept);
  }
}, 60_000);
rateCleanupTimer.unref();

// --- Optional Lightweight Redis RESP2 Pub/Sub Bridge ---

let redisPubSocket = null;
let redisSubSocket = null;

function encodeRespCommand(args) {
  let out = `*${args.length}\r\n`;
  for (const arg of args) {
    const str = String(arg);
    out += `$${Buffer.byteLength(str)}\r\n${str}\r\n`;
  }
  return out;
}

function connectRedisBridge() {
  if (!REDIS_HOST) return;
  try {
    redisPubSocket = net.createConnection({ host: REDIS_HOST, port: REDIS_PORT });
    redisSubSocket = net.createConnection({ host: REDIS_HOST, port: REDIS_PORT });
    redisPubSocket.on('connect', () => {
      stats.redisConnected = true;
    });
    redisSubSocket.on('connect', () => {
      redisSubSocket.write(encodeRespCommand(['SUBSCRIBE', 'vybes:call:signals']));
    });
    let buffer = '';
    redisSubSocket.on('data', (chunk) => {
      buffer += chunk.toString('utf8');
      const lines = buffer.split('\r\n');
      buffer = lines.pop() || '';
      for (const line of lines) {
        if (line.startsWith('{') && line.endsWith('}')) {
          try {
            const envelope = JSON.parse(line);
            if (envelope.originNode !== NODE_ID && envelope.roomId) {
              deliverLocally(envelope.roomId, envelope.senderId, envelope.targetUid || 'ALL', envelope.rawJson);
            }
          } catch {
            // ignore non-JSON RESP headers
          }
        }
      }
    });
    const onErr = () => {
      stats.redisConnected = false;
    };
    redisPubSocket.on('error', onErr);
    redisSubSocket.on('error', onErr);
  } catch {
    stats.redisConnected = false;
  }
}

function publishToRedis(roomId, senderId, targetUid, rawJson) {
  if (!redisPubSocket || !stats.redisConnected) return;
  const wrapped = JSON.stringify({ originNode: NODE_ID, roomId, senderId, targetUid, rawJson });
  redisPubSocket.write(encodeRespCommand(['PUBLISH', 'vybes:call:signals', wrapped]));
}

// --- Minimal Spec-Compliant RFC 6455 WebSocket Frame Handling ---

function encodeWsFrame(payloadBuf, opcode = 0x1) {
  const len = payloadBuf.length;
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
  return Buffer.concat([header, payloadBuf]);
}

class ClientConn {
  constructor(socket, uid, roomId, role) {
    this.socket = socket;
    this.uid = uid;
    this.roomId = roomId;
    this.role = role;
    this.closed = false;
    this.buffer = Buffer.alloc(0);
    this.lastActivityAt = Date.now();
  }

  sendText(text) {
    if (this.closed || this.socket.destroyed) return;
    this.socket.write(encodeWsFrame(Buffer.from(text, 'utf8'), 0x1));
  }

  sendPong(payload) {
    if (this.closed || this.socket.destroyed) return;
    this.socket.write(encodeWsFrame(payload, 0x0a));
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
        this.socket.write(encodeWsFrame(payload, 0x08));
        this.socket.end();
      }
    } catch {
      this.socket.destroy();
    }
  }
}

function deliverLocally(roomId, senderId, targetUid, rawJson) {
  const peers = rooms.get(roomId);
  if (!peers) return;
  for (const peer of peers) {
    if (peer.uid === senderId) continue;
    if (targetUid === 'ALL' || peer.uid === targetUid) {
      peer.sendText(rawJson);
      stats.messagesRelayed++;
    }
  }
}

function removeClient(client) {
  allClients.delete(client);
  const peers = rooms.get(client.roomId);
  if (peers) {
    peers.delete(client);
    const leaveNotice = JSON.stringify({
      type: 'PEER_LEFT',
      roomId: client.roomId,
      senderId: client.uid,
      targetUid: 'ALL',
      payload: '',
      ts: Date.now(),
    });
    deliverLocally(client.roomId, client.uid, 'ALL', leaveNotice);
    publishToRedis(client.roomId, client.uid, 'ALL', leaveNotice);
    if (peers.size === 0) {
      rooms.delete(client.roomId);
    }
  }
}

function handleClientFrames(client, chunk) {
  client.lastActivityAt = Date.now();
  client.buffer = Buffer.concat([client.buffer, chunk]);

  // Guard against oversized abusive frame accumulation (>256 KB)
  if (client.buffer.length > 262_144) {
    client.close(1009, 'Frame too large');
    return;
  }

  while (client.buffer.length >= 2) {
    const first = client.buffer[0];
    const second = client.buffer[1];
    const opcode = first & 0x0f;
    const masked = (second & 0x80) !== 0;
    let payloadLen = second & 0x7f;
    let offset = 2;

    if (payloadLen === 126) {
      if (client.buffer.length < 4) return;
      payloadLen = client.buffer.readUInt16BE(2);
      offset = 4;
    } else if (payloadLen === 127) {
      if (client.buffer.length < 10) return;
      payloadLen = Number(client.buffer.readBigUInt64BE(2));
      offset = 10;
    }

    const maskLen = masked ? 4 : 0;
    if (client.buffer.length < offset + maskLen + payloadLen) return;

    let payload = client.buffer.subarray(offset + maskLen, offset + maskLen + payloadLen);
    if (masked) {
      const mask = client.buffer.subarray(offset, offset + 4);
      const unmasked = Buffer.allocUnsafe(payloadLen);
      for (let i = 0; i < payloadLen; i++) {
        unmasked[i] = payload[i] ^ mask[i % 4];
      }
      payload = unmasked;
    }
    client.buffer = client.buffer.subarray(offset + maskLen + payloadLen);

    if (opcode === 0x08) {
      client.close(1000, 'Normal closure');
      return;
    }
    if (opcode === 0x09) {
      client.sendPong(payload);
      continue;
    }
    if (opcode === 0x0a) {
      continue;
    }
    if (opcode === 0x01) {
      if (!checkRateLimit(`ws:${client.uid}`, RATE_LIMIT_MAX_PER_MIN * 4)) {
        stats.rejectedRateLimit++;
        client.sendText(JSON.stringify({ type: 'ERROR', payload: 'RATE_LIMITED' }));
        continue;
      }
      try {
        const parsed = JSON.parse(payload.toString('utf8'));
        const type = String(parsed.type || '').slice(0, 32);
        const targetUid = String(parsed.targetUid || 'ALL').slice(0, 128);
        const bodyPayload = typeof parsed.payload === 'string' ? parsed.payload.slice(0, 65_536) : '';
        if (type === 'PING') {
          client.sendText(JSON.stringify({ type: 'PONG', roomId: client.roomId, ts: Date.now() }));
          continue;
        }
        const relayed = JSON.stringify({
          type,
          roomId: client.roomId,
          senderId: client.uid,
          targetUid,
          payload: bodyPayload,
          ts: Date.now(),
        });
        deliverLocally(client.roomId, client.uid, targetUid, relayed);
        publishToRedis(client.roomId, client.uid, targetUid, relayed);
      } catch {
        client.sendText(JSON.stringify({ type: 'ERROR', payload: 'INVALID_JSON' }));
      }
    }
  }
}

// --- HTTP API + WebSocket Upgrade Server ---

function readJsonBody(req, maxBytes = 16_384) {
  return new Promise((resolve, reject) => {
    let body = '';
    req.on('data', (chunk) => {
      body += chunk.toString('utf8');
      if (body.length > maxBytes) {
        reject(new Error('Payload too large'));
        req.destroy();
      }
    });
    req.on('end', () => {
      try {
        resolve(body ? JSON.parse(body) : {});
      } catch {
        reject(new Error('Invalid JSON body'));
      }
    });
    req.on('error', reject);
  });
}

export function createCallingSignalingServer() {
  const server = http.createServer(async (req, res) => {
    const parsedUrl = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);

    if (req.method === 'GET' && parsedUrl.pathname === '/healthz') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ status: 'ok', nodeId: NODE_ID, region: REGION, uptimeMs: Date.now() - stats.startedAt }));
      return;
    }

    if (req.method === 'GET' && parsedUrl.pathname === '/readyz') {
      res.writeHead(isDraining ? 503 : 200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ ready: !isDraining, activeConnections: allClients.size, activeRooms: rooms.size }));
      return;
    }

    if (req.method === 'GET' && parsedUrl.pathname === '/metrics') {
      const mem = process.memoryUsage();
      res.writeHead(200, { 'Content-Type': 'text/plain; version=0.0.4' });
      res.end(
        [
          `vybes_calling_active_connections{region="${REGION}"} ${allClients.size}`,
          `vybes_calling_peak_connections{region="${REGION}"} ${stats.peakConcurrentConnections}`,
          `vybes_calling_active_rooms{region="${REGION}"} ${rooms.size}`,
          `vybes_calling_messages_relayed_total{region="${REGION}"} ${stats.messagesRelayed}`,
          `vybes_calling_tokens_issued_total{region="${REGION}"} ${stats.tokensIssued}`,
          `vybes_calling_rejected_auth_total{region="${REGION}"} ${stats.rejectedAuth}`,
          `vybes_calling_rejected_ratelimit_total{region="${REGION}"} ${stats.rejectedRateLimit}`,
          `vybes_calling_rejected_room_full_total{region="${REGION}"} ${stats.rejectedRoomFull}`,
          `vybes_calling_process_rss_bytes{region="${REGION}"} ${mem.rss}`,
          `vybes_calling_redis_connected{region="${REGION}"} ${stats.redisConnected ? 1 : 0}`,
          '',
        ].join('\n')
      );
      return;
    }

    // Short-lived Room Token + Ephemeral TURN Credential Endpoint
    if (req.method === 'POST' && parsedUrl.pathname === '/v1/calling/token') {
      const authHeader = String(req.headers.authorization || '');
      if (!authHeader.startsWith('Bearer ') || authHeader.slice(7).trim().length < 8) {
        stats.rejectedAuth++;
        res.writeHead(401, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error: 'Bearer Firebase ID token required' }));
        return;
      }

      const ip = req.socket.remoteAddress || 'unknown';
      if (!checkRateLimit(`token:${ip}`, RATE_LIMIT_MAX_PER_MIN * 10)) {
        stats.rejectedRateLimit++;
        res.writeHead(429, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error: 'Too many token requests' }));
        return;
      }

      try {
        const body = await readJsonBody(req);
        const uid = String(body.uid || '').trim().slice(0, 128);
        const roomId = String(body.roomId || '').trim().slice(0, 128);
        const role = body.role === 'HOST' ? 'HOST' : 'PARTICIPANT';
        const region = String(body.region || REGION).trim().slice(0, 32) || REGION;

        if (!uid || !roomId) {
          res.writeHead(400, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ error: 'uid and roomId are required' }));
          return;
        }

        const { token, expiresAtEpochMs } = issueRoomJwt({ uid, roomId, role, region });
        const iceServers = buildEphemeralTurnServers(uid);
        stats.tokensIssued++;

        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(
          JSON.stringify({
            token,
            roomId,
            uid,
            role,
            region,
            sfuUrl: LIVEKIT_WSS_URL,
            expiresAtEpochMs,
            iceServers,
          })
        );
      } catch (err) {
        res.writeHead(400, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error: err.message || 'Bad request' }));
      }
      return;
    }

    res.writeHead(404, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ error: 'Not found' }));
  });

  server.on('upgrade', (req, socket) => {
    if (isDraining) {
      socket.write('HTTP/1.1 503 Service Unavailable\r\n\r\n');
      socket.destroy();
      return;
    }

    const parsedUrl = new URL(req.url || '/', `http://${req.headers.host || 'localhost'}`);
    const roomId = parsedUrl.searchParams.get('roomId') || '';
    const authHeader = String(req.headers.authorization || '');
    const bearerToken = authHeader.startsWith('Bearer ')
      ? authHeader.slice(7).trim()
      : (parsedUrl.searchParams.get('token') || '').trim();

    const verified = verifyRoomJwt(bearerToken, roomId || null);
    if (!verified.ok) {
      stats.rejectedAuth++;
      socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n');
      socket.destroy();
      return;
    }

    const uid = verified.claims.sub;
    const targetRoom = roomId || verified.claims.room;
    const role = verified.claims.role || 'PARTICIPANT';

    const existingPeers = rooms.get(targetRoom);
    if (existingPeers && existingPeers.size >= MAX_PARTICIPANTS_PER_ROOM) {
      stats.rejectedRoomFull++;
      socket.write('HTTP/1.1 403 Forbidden\r\n\r\n');
      socket.destroy();
      return;
    }

    const wsKey = req.headers['sec-websocket-key'];
    if (!wsKey) {
      socket.write('HTTP/1.1 400 Bad Request\r\n\r\n');
      socket.destroy();
      return;
    }

    const acceptKey = crypto.createHash('sha1').update(`${wsKey}${WS_GUID}`).digest('base64');
    socket.write(
      'HTTP/1.1 101 Switching Protocols\r\n' +
        'Upgrade: websocket\r\n' +
        'Connection: Upgrade\r\n' +
        `Sec-WebSocket-Accept: ${acceptKey}\r\n\r\n`
    );

    const client = new ClientConn(socket, uid, targetRoom, role);
    allClients.add(client);
    if (!rooms.has(targetRoom)) rooms.set(targetRoom, new Set());
    rooms.get(targetRoom).add(client);

    stats.totalUpgrades++;
    if (allClients.size > stats.peakConcurrentConnections) {
      stats.peakConcurrentConnections = allClients.size;
    }

    client.sendText(
      JSON.stringify({
        type: 'ROOM_JOINED',
        roomId: targetRoom,
        senderId: 'server',
        targetUid: uid,
        payload: JSON.stringify({ nodeId: NODE_ID, region: REGION, participants: rooms.get(targetRoom).size }),
        ts: Date.now(),
      })
    );

    socket.on('data', (chunk) => handleClientFrames(client, chunk));
    socket.on('close', () => removeClient(client));
    socket.on('error', () => removeClient(client));
  });

  server.shutdownGracefully = () =>
    new Promise((resolve) => {
      for (const client of Array.from(allClients)) {
        client.close(1001, 'Server restarting — please reconnect');
        if (!client.socket.destroyed) client.socket.destroy();
      }
      server.close(() => resolve());
      if (typeof server.closeAllConnections === 'function') {
        server.closeAllConnections();
      }
    });

  return server;
}

// Start standalone server when executed directly
if (import.meta.url === `file://${process.argv[1]}`) {
  connectRedisBridge();
  const server = createCallingSignalingServer();
  server.listen(PORT, '0.0.0.0', () => {
    console.log(
      JSON.stringify({
        event: 'vybes_calling_signaling_started',
        port: PORT,
        region: REGION,
        nodeId: NODE_ID,
        cpus: os.cpus().length,
        redisConfigured: Boolean(REDIS_HOST),
        liveKitConfigured: Boolean(LIVEKIT_WSS_URL),
        turnConfigured: Boolean(TURN_URLS.length && TURN_SHARED_SECRET),
      })
    );
  });

  const gracefulShutdown = (signal) => {
    isDraining = true;
    console.log(JSON.stringify({ event: 'draining_started', signal, activeClients: allClients.size }));
    for (const client of allClients) {
      client.close(1001, 'Server restarting — please reconnect');
    }
    server.close(() => {
      process.exit(0);
    });
    setTimeout(() => process.exit(0), 5000).unref();
  };

  process.on('SIGTERM', () => gracefulShutdown('SIGTERM'));
  process.on('SIGINT', () => gracefulShutdown('SIGINT'));
}
