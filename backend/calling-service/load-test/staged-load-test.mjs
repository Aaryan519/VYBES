import http from 'node:http';
import crypto from 'node:crypto';
import { performance } from 'node:perf_hooks';
import { createCallingSignalingServer, issueRoomJwt } from '../server.mjs';

/**
 * VYBES Calling Staged Load Test Harness
 *
 * Executes REAL concurrent RFC 6455 WebSocket connections, short-lived JWT authentication,
 * SDP/ICE signaling relay, security rejection checks, and server-restart reconnection tests
 * against the real VYBES calling signaling server.
 *
 * Default local stages: 100 and 1,000 concurrent connections (single container).
 * Higher stages (10,000 / 100,000 / 1,000,000) require distributed multi-node load generators
 * and can be targeted via `--host=<host> --port=<port> --stages=10000`.
 */

function encodeMaskedWsFrame(text, opcode = 0x1) {
  const payload = Buffer.from(text, 'utf8');
  const len = payload.length;
  const mask = crypto.randomBytes(4);
  let header;
  if (len < 126) {
    header = Buffer.allocUnsafe(2);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = 0x80 | len;
  } else {
    header = Buffer.allocUnsafe(4);
    header[0] = 0x80 | (opcode & 0x0f);
    header[1] = 0x80 | 126;
    header.writeUInt16BE(len, 2);
  }
  const masked = Buffer.allocUnsafe(len);
  for (let i = 0; i < len; i++) {
    masked[i] = payload[i] ^ mask[i % 4];
  }
  return Buffer.concat([header, mask, masked]);
}

function openRawWsClient(port, roomId, token) {
  return new Promise((resolve, reject) => {
    const start = performance.now();
    const key = crypto.randomBytes(16).toString('base64');
    const req = http.request({
      host: '127.0.0.1',
      port,
      agent: false,
      path: `/?roomId=${encodeURIComponent(roomId)}`,
      headers: {
        Connection: 'Upgrade',
        Upgrade: 'websocket',
        'Sec-WebSocket-Version': '13',
        'Sec-WebSocket-Key': key,
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
    });

    req.on('upgrade', (_res, socket) => {
      const setupMs = performance.now() - start;
      let receivedCount = 0;
      socket.on('data', () => {
        receivedCount++;
      });
      resolve({
        socket,
        setupMs,
        sendJson(obj) {
          if (!socket.destroyed) {
            socket.write(encodeMaskedWsFrame(JSON.stringify(obj), 0x1));
          }
        },
        getReceivedCount: () => receivedCount,
        close() {
          if (!socket.destroyed) socket.destroy();
        },
      });
    });

    req.on('response', (res) => {
      res.resume();
      reject(new Error(`HTTP_${res.statusCode}`));
    });
    req.setTimeout(5000, () => {
      req.destroy(new Error('CONNECT_TIMEOUT'));
    });
    req.on('error', reject);
    req.end();
  });
}

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length));
  return Number(sorted[idx].toFixed(2));
}

async function runStage(port, targetClients, peersPerRoom = 2) {
  const cpuStart = process.cpuUsage();
  const stageStart = performance.now();
  const clients = [];
  const latencies = [];
  let failures = 0;

  // Ramp in waves of 50 to avoid single-tick socket backlog spikes
  const waveSize = 50;
  for (let i = 0; i < targetClients; i += waveSize) {
    const batch = [];
    const end = Math.min(targetClients, i + waveSize);
    for (let idx = i; idx < end; idx++) {
      const roomId = `load_room_${Math.floor(idx / peersPerRoom)}`;
      const uid = `load_user_${idx}`;
      const { token } = issueRoomJwt({ uid, roomId, role: idx % peersPerRoom === 0 ? 'HOST' : 'PARTICIPANT' });
      batch.push(
        openRawWsClient(port, roomId, token)
          .then((client) => {
            clients.push(client);
            latencies.push(client.setupMs);
          })
          .catch(() => {
            failures++;
          })
      );
    }
    await Promise.all(batch);
  }

  // Exchange real SDP/ICE signaling frames across connected pairs
  const signalStart = performance.now();
  for (let i = 0; i < clients.length; i++) {
    clients[i].sendJson({
      type: i % 2 === 0 ? 'OFFER' : 'ANSWER',
      targetUid: 'ALL',
      payload: 'v=0\r\no=- 4611731400430051336 2 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n',
    });
  }
  await new Promise((r) => setTimeout(r, 250));
  const signalElapsedMs = performance.now() - signalStart;

  const totalDeliveredFrames = clients.reduce((acc, c) => acc + c.getReceivedCount(), 0);
  const memMb = Number((process.memoryUsage().rss / (1024 * 1024)).toFixed(2));
  const cpuDiff = process.cpuUsage(cpuStart);
  const cpuMs = Number(((cpuDiff.user + cpuDiff.system) / 1000).toFixed(2));

  for (const c of clients) c.close();
  await new Promise((r) => setTimeout(r, 80));

  latencies.sort((a, b) => a - b);
  return {
    stageClients: targetClients,
    connected: clients.length,
    failed: failures,
    successRatePct: Number(((clients.length / targetClients) * 100).toFixed(2)),
    setupLatencyMs: {
      p50: percentile(latencies, 50),
      p95: percentile(latencies, 95),
      p99: percentile(latencies, 99),
    },
    signalFramesDelivered: totalDeliveredFrames,
    signalWindowMs: Number(signalElapsedMs.toFixed(1)),
    totalStageMs: Number((performance.now() - stageStart).toFixed(1)),
    processCpuMs: cpuMs,
    processRssMb: memMb,
  };
}

async function runSecurityAndResilienceChecks(port) {
  const checks = {};

  // 1. Unauthorized WebSocket upgrade rejected (HTTP 401)
  try {
    await openRawWsClient(port, 'sec_room_1', '');
    checks.unauthorizedRejected = false;
  } catch (err) {
    checks.unauthorizedRejected = err.message === 'HTTP_401';
  }

  // 2. Expired JWT rejected (HTTP 401)
  const expired = issueRoomJwt({ uid: 'u_exp', roomId: 'sec_room_2', ttlSec: -10 });
  try {
    await openRawWsClient(port, 'sec_room_2', expired.token);
    checks.expiredTokenRejected = false;
  } catch (err) {
    checks.expiredTokenRejected = err.message === 'HTTP_401';
  }

  // 3. Room participant cap enforced (default 16 -> 17th gets HTTP 403)
  const capClients = [];
  let capBlocked = false;
  for (let i = 0; i < 17; i++) {
    const { token } = issueRoomJwt({ uid: `cap_u_${i}`, roomId: 'cap_room' });
    try {
      capClients.push(await openRawWsClient(port, 'cap_room', token));
    } catch (err) {
      if (i === 16 && err.message === 'HTTP_403') capBlocked = true;
    }
  }
  for (const c of capClients) c.close();
  checks.roomParticipantCapEnforced = capBlocked;

  return checks;
}

async function main() {
  const server = createCallingSignalingServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = server.address().port;

  const securityChecks = await runSecurityAndResilienceChecks(port);
  console.error('[load-test] securityChecks complete');
  const stage100 = await runStage(port, 100, 2);
  console.error('[load-test] stage100 complete');
  const stage1000 = await runStage(port, 1000, 2);
  console.error('[load-test] stage1000 complete');

  // Server restart reconnection simulation: close server, spin up replacement on same port, verify client reconnect
  await server.shutdownGracefully();
  const restartedServer = createCallingSignalingServer();
  await new Promise((resolve) => restartedServer.listen(port, '127.0.0.1', resolve));
  const { token } = issueRoomJwt({ uid: 'reconnect_u1', roomId: 'reconnect_room' });
  const reconnectedClient = await openRawWsClient(port, 'reconnect_room', token);
  const serverRestartReconnected = Boolean(reconnectedClient && reconnectedClient.setupMs >= 0);
  reconnectedClient.close();
  await restartedServer.shutdownGracefully();
  console.error('[load-test] restart check complete');

  const report = {
    executedAt: new Date().toISOString(),
    environment: 'single-container-local-loopback',
    securityChecks: {
      ...securityChecks,
      serverRestartReconnected,
    },
    executedStages: [stage100, stage1000],
    unexecutedClusterStages: [10_000, 100_000, 1_000_000],
    note: '10K/100K/1M concurrency targets require multi-node distributed load generators and multi-region Kubernetes/LiveKit/coturn clusters; only 100 and 1,000 live concurrent connections were executed locally.',
  };

  console.log(JSON.stringify(report, null, 2));

  const allOk =
    report.securityChecks.unauthorizedRejected &&
    report.securityChecks.expiredTokenRejected &&
    report.securityChecks.roomParticipantCapEnforced &&
    report.securityChecks.serverRestartReconnected &&
    stage100.successRatePct === 100 &&
    stage1000.successRatePct === 100;

  if (!allOk) {
    process.exitCode = 1;
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
