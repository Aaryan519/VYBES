import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import http from 'node:http';
import test from 'node:test';
import {
  createCloudRunOidcTokenProvider,
  createMusicGatewayServer,
  scrubUnauthorizedPlaybackData,
  validateGatewayPath,
  validateUpstreamBaseUrl,
} from './server.mjs';

const TEST_PROJECT_ID = 'gen-lang-client-0495321550';
const TEST_SERVICE_TOKEN = 'a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6a1b2c3d4e5f6';
const TEST_KID = 'test-google-key-1';

const { privateKey, publicKey } = crypto.generateKeyPairSync('rsa', {
  modulusLength: 2048,
  publicKeyEncoding: { type: 'spki', format: 'pem' },
  privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
});

function base64Url(input) {
  return Buffer.from(input)
    .toString('base64')
    .replace(/=/g, '')
    .replace(/\+/g, '-')
    .replace(/\//g, '_');
}

function signTestFirebaseJwt(payloadOverrides = {}, headerOverrides = {}, signingKey = privateKey) {
  const nowSec = Math.floor(Date.now() / 1000);
  const header = { alg: 'RS256', typ: 'JWT', kid: TEST_KID, ...headerOverrides };
  const payload = {
    aud: TEST_PROJECT_ID,
    iss: `https://securetoken.google.com/${TEST_PROJECT_ID}`,
    sub: 'vybes_uid_42',
    email: 'listener@vybes.app',
    iat: nowSec - 10,
    auth_time: nowSec - 10,
    exp: nowSec + 3600,
    ...payloadOverrides,
  };
  const headerB64 = base64Url(JSON.stringify(header));
  const payloadB64 = base64Url(JSON.stringify(payload));
  const signer = crypto.createSign('RSA-SHA256');
  signer.update(`${headerB64}.${payloadB64}`);
  signer.end();
  const sigB64 = signer
    .sign(signingKey)
    .toString('base64')
    .replace(/=/g, '')
    .replace(/\+/g, '-')
    .replace(/\//g, '_');
  return `${headerB64}.${payloadB64}.${sigB64}`;
}

async function listen(server) {
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  return `http://127.0.0.1:${addr.port}`;
}

async function close(server) {
  await new Promise((resolve) => server.close(resolve));
}

async function httpRequest(url, { method = 'GET', headers = {}, rawPath = null } = {}) {
  const parsed = new URL(url);
  return new Promise((resolve, reject) => {
    const req = http.request(
      {
        hostname: parsed.hostname,
        port: parsed.port,
        path: rawPath ?? `${parsed.pathname}${parsed.search}`,
        method,
        headers,
      },
      (res) => {
        const chunks = [];
        res.on('data', (c) => chunks.push(c));
        res.on('end', () => {
          const text = Buffer.concat(chunks).toString('utf8');
          let json = null;
          try {
            json = JSON.parse(text);
          } catch {
            json = null;
          }
          resolve({ status: res.statusCode, headers: res.headers, text, json });
        });
      },
    );
    req.on('error', reject);
    req.end();
  });
}

test('validateUpstreamBaseUrl rejects cleartext remote URLs, embedded creds, and scraping mirrors', () => {
  assert.equal(validateUpstreamBaseUrl('http://saavn-service.example.com').valid, false);
  assert.equal(validateUpstreamBaseUrl('https://user:pass@saavn-service.example.com').valid, false);
  assert.equal(validateUpstreamBaseUrl('https://saavn.dev').valid, false);
  assert.equal(validateUpstreamBaseUrl('https://jiosaavn-api-privatecvc2.vercel.app').valid, false);
  assert.equal(validateUpstreamBaseUrl('https://saavn-play.internal.vybes.app/').valid, true);
  assert.equal(validateUpstreamBaseUrl('http://127.0.0.1:8080').valid, true);
});

test('validateGatewayPath blocks path traversal and unknown endpoints', () => {
  assert.equal(validateGatewayPath('/v1/songs/../admin').valid, false);
  assert.equal(validateGatewayPath('/v1/songs/%2e%2e/secret').valid, false);
  assert.equal(validateGatewayPath('/v1/admin/keys').valid, false);
  assert.equal(validateGatewayPath('/v1/songs/abc_123').valid, true);
  assert.equal(validateGatewayPath('/v1/radio/rad_1/songs').valid, true);
});

test('scrubUnauthorizedPlaybackData strips stream/download URLs when licensedPlaybackEnabled is false', () => {
  const dirty = {
    songs: [
      {
        id: 's1',
        title: 'Test Song',
        playbackAuthorized: true,
        streamUrl: 'https://cdn.example.com/leaked.mp3',
        downloadUrl: 'https://cdn.example.com/leaked_dl.mp3',
        qualityUrls: { '320kbps': 'https://cdn.example.com/leaked_320.mp3' },
      },
    ],
  };
  const scrubbed = scrubUnauthorizedPlaybackData(dirty, false);
  assert.equal(scrubbed.songs[0].playbackAuthorized, false);
  assert.equal(scrubbed.songs[0].streamUrl, undefined);
  assert.equal(scrubbed.songs[0].downloadUrl, undefined);
  assert.equal(scrubbed.songs[0].qualityUrls, undefined);
});

test('End-to-end gateway verifies Firebase RS256 JWT, injects server-side saavn_play token, proxies all 15 routes, and enforces security controls', async () => {
  const upstreamCalls = [];
  const mockUpstream = http.createServer((req, res) => {
    upstreamCalls.push({
      url: req.url,
      auth: req.headers.authorization,
    });
    if (req.headers.authorization !== `Bearer ${TEST_SERVICE_TOKEN}`) {
      res.writeHead(401, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ error: 'Invalid upstream token' }));
      return;
    }
    res.writeHead(200, { 'content-type': 'application/json' });
    if (req.url.startsWith('/v1/songs/leaked')) {
      // Simulate misconfigured upstream attempting to return an unauthorized playback URL
      res.end(
        JSON.stringify({
          song: {
            id: 'leaked',
            title: 'Leaked Stream Test',
            playbackAuthorized: true,
            streamUrl: 'https://cdn.example.com/should_be_stripped.mp3',
            qualityUrls: { '320kbps': 'https://cdn.example.com/should_be_stripped_320.mp3' },
          },
        }),
      );
      return;
    }
    res.end(
      JSON.stringify({
        status: 'ok',
        package: 'saavn_play',
        version: '1.2.0',
        licensedPlaybackEnabled: false,
        echoPath: req.url,
      }),
    );
  });

  const upstreamUrl = await listen(mockUpstream);
  const gateway = createMusicGatewayServer({
    firebaseProjectId: TEST_PROJECT_ID,
    saavnServiceUrl: upstreamUrl,
    saavnServiceToken: TEST_SERVICE_TOKEN,
    licensedPlaybackEnabled: false,
    rateLimitMax: 25,
    getPublicKeys: async () => ({ [TEST_KID]: publicKey }),
  });
  const gatewayUrl = await listen(gateway);

  try {
    // 1. Unauthenticated /livez succeeds without touching upstream
    const livez = await httpRequest(`${gatewayUrl}/livez`);
    assert.equal(livez.status, 200);
    assert.equal(livez.json.status, 'ok');
    assert.equal(livez.headers['x-content-type-options'], 'nosniff');
    assert.equal(livez.headers['x-frame-options'], 'DENY');
    assert.equal(upstreamCalls.length, 0);

    // 2. Missing Authorization header -> 401
    const noAuth = await httpRequest(`${gatewayUrl}/v1/search/songs?q=test`);
    assert.equal(noAuth.status, 401);

    // 3. Passing SAAVN_PLAY_SERVICE_TOKEN directly from client -> MUST BE REJECTED (401)
    const directServiceToken = await httpRequest(`${gatewayUrl}/v1/search/songs?q=test`, {
      headers: { Authorization: `Bearer ${TEST_SERVICE_TOKEN}` },
    });
    assert.equal(directServiceToken.status, 401);

    // 4. Expired Firebase JWT -> 401
    const expiredJwt = signTestFirebaseJwt({ exp: Math.floor(Date.now() / 1000) - 60 });
    const expiredRes = await httpRequest(`${gatewayUrl}/v1/home`, {
      headers: { Authorization: `Bearer ${expiredJwt}` },
    });
    assert.equal(expiredRes.status, 401);

    // 5. Wrong Firebase project audience -> 401
    const wrongAudJwt = signTestFirebaseJwt({
      aud: 'other-firebase-project',
      iss: 'https://securetoken.google.com/other-firebase-project',
    });
    const wrongAudRes = await httpRequest(`${gatewayUrl}/v1/home`, {
      headers: { Authorization: `Bearer ${wrongAudJwt}` },
    });
    assert.equal(wrongAudRes.status, 401);

    // 6. Tampered JWT signature -> 401
    const validJwt = signTestFirebaseJwt();
    const tamperedJwt = `${validJwt.slice(0, -4)}AAAA`;
    const tamperedRes = await httpRequest(`${gatewayUrl}/v1/home`, {
      headers: { Authorization: `Bearer ${tamperedJwt}` },
    });
    assert.equal(tamperedRes.status, 401);

    // 7. Non-GET method -> 405
    const postRes = await httpRequest(`${gatewayUrl}/v1/home`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${validJwt}` },
    });
    assert.equal(postRes.status, 405);

    // 8. Path traversal (raw %2e%2e on the wire) -> 400
    const traversalRes = await httpRequest(gatewayUrl, {
      rawPath: '/v1/songs/%2e%2e/secrets',
      headers: { Authorization: `Bearer ${validJwt}` },
    });
    assert.equal(traversalRes.status, 400);

    // Zero upstream calls should have happened for any rejected request!
    assert.equal(upstreamCalls.length, 0);

    // 9. Valid Firebase ID token proxies all 15 documented endpoints and injects server-side SAAVN_PLAY_SERVICE_TOKEN
    const routes = [
      '/health',
      '/v1/home?lang=hindi',
      '/v1/featured-playlists?page=1&limit=10',
      '/v1/radio',
      '/v1/radio/rad1/songs?limit=10',
      '/v1/podcasts?page=1&limit=10',
      '/v1/search/songs?q=Kesariya&page=1&limit=10&lang=hindi&injected=dropme',
      '/v1/search/albums?q=Brahmastra',
      '/v1/search/artists?q=Arijit',
      '/v1/search/playlists?q=Chill',
      '/v1/songs/abc123',
      '/v1/albums/alb99',
      '/v1/artists/art77',
      '/v1/playlists/pl55',
      '/v1/lyrics/abc123',
    ];
    for (const route of routes) {
      const res = await httpRequest(`${gatewayUrl}${route}`, {
        headers: { Authorization: `Bearer ${validJwt}` },
      });
      assert.equal(res.status, 200, `Expected 200 for ${route}`);
    }
    assert.equal(upstreamCalls.length, routes.length);
    for (const call of upstreamCalls) {
      assert.equal(call.auth, `Bearer ${TEST_SERVICE_TOKEN}`, 'Upstream must receive server-side service token, NOT client Firebase JWT');
      assert.equal(call.url.includes('injected=dropme'), false, 'Unknown query params must be stripped');
    }

    // 10. Defense-in-depth playback URL scrubber strips streamUrl even if upstream returns one
    const leakedRes = await httpRequest(`${gatewayUrl}/v1/songs/leaked`, {
      headers: { Authorization: `Bearer ${validJwt}` },
    });
    assert.equal(leakedRes.status, 200);
    assert.equal(leakedRes.json.song.playbackAuthorized, false);
    assert.equal(leakedRes.json.song.streamUrl, undefined);
    assert.equal(leakedRes.json.song.qualityUrls, undefined);

    // 11. Per-UID sliding-window rate limit triggers 429 once ceiling is exceeded
    let got429 = false;
    for (let i = 0; i < 20; i++) {
      const r = await httpRequest(`${gatewayUrl}/v1/radio`, {
        headers: { Authorization: `Bearer ${validJwt}` },
      });
      if (r.status === 429) {
        got429 = true;
        break;
      }
    }
    assert.equal(got429, true, 'Expected HTTP 429 after exceeding per-UID rate limit');
  } finally {
    await close(gateway);
    await close(mockUpstream);
  }
});

test('Cloud Run OIDC provider fetches Metadata-Flavor: Google token, caches it, and refreshes before expiry', async () => {
  let nowSec = 1_800_000_000;
  let metadataCalls = 0;
  const seenRequests = [];

  const mockMetadata = http.createServer((req, res) => {
    metadataCalls++;
    seenRequests.push({
      url: req.url,
      flavor: req.headers['metadata-flavor'],
    });
    if (req.headers['metadata-flavor'] !== 'Google') {
      res.writeHead(403);
      res.end('Missing Metadata-Flavor');
      return;
    }
    const oidcJwt = signTestFirebaseJwt({
      aud: 'https://vybes-saavn-play-test-el.a.run.app',
      iss: 'https://accounts.google.com',
      sub: '1234567890',
      email: 'vybes-music-gateway-sa@gen-lang-client-0495321550.iam.gserviceaccount.com',
      iat: nowSec,
      exp: nowSec + 3600,
      jti: `tok-${metadataCalls}`,
    });
    res.writeHead(200, { 'content-type': 'text/plain' });
    res.end(oidcJwt);
  });

  const metaUrl = await listen(mockMetadata);
  try {
    const getOidc = createCloudRunOidcTokenProvider({
      audience: 'https://vybes-saavn-play-test-el.a.run.app',
      metadataBaseUrl: `${metaUrl}/computeMetadata/v1/instance/service-accounts/default/identity`,
      clockSec: () => nowSec,
    });

    const t1 = await getOidc();
    const t2 = await getOidc();
    assert.equal(t1, t2, 'Second call within TTL must return cached OIDC token');
    assert.equal(metadataCalls, 1);
    assert.equal(seenRequests[0].flavor, 'Google');
    assert.equal(
      seenRequests[0].url,
      '/computeMetadata/v1/instance/service-accounts/default/identity?audience=https%3A%2F%2Fvybes-saavn-play-test-el.a.run.app&format=full',
    );

    // Advance clock to within 120s skew window -> must proactively refresh
    nowSec += 3500;
    const t3 = await getOidc();
    assert.notEqual(t3, t1, 'Token within refresh skew must be refreshed');
    assert.equal(metadataCalls, 2);
  } finally {
    await close(mockMetadata);
  }
});

test('Dual Cloud Run auth sends X-Serverless-Authorization (Google OIDC) AND preserves Authorization: Bearer SAAVN_PLAY_SERVICE_TOKEN', async () => {
  let oidcIssueCount = 0;
  let lastAuthHeaders = null;

  const mockCloudRunPrivateService = http.createServer((req, res) => {
    lastAuthHeaders = {
      serverlessAuth: req.headers['x-serverless-authorization'],
      authorization: req.headers.authorization,
    };

    // Layer 1: Simulated Google Cloud Run IAM check via X-Serverless-Authorization
    const serverlessHeader = req.headers['x-serverless-authorization'] || '';
    if (!serverlessHeader.startsWith('Bearer ')) {
      res.writeHead(403, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ error: 'Cloud Run IAM denied: missing X-Serverless-Authorization' }));
      return;
    }
    const oidcToken = serverlessHeader.slice('Bearer '.length);
    if (oidcToken === 'stale-oidc-token') {
      res.writeHead(401, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ error: 'Cloud Run IAM: expired OIDC token' }));
      return;
    }

    // Layer 2: Private Dart microservice's own bearer token check
    if (req.headers.authorization !== `Bearer ${TEST_SERVICE_TOKEN}`) {
      res.writeHead(401, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ error: 'Dart service: invalid SAAVN_PLAY_SERVICE_TOKEN' }));
      return;
    }

    res.writeHead(200, { 'content-type': 'application/json' });
    res.end(
      JSON.stringify({
        status: 'ok',
        package: 'saavn_play',
        version: '1.2.0',
        licensedPlaybackEnabled: false,
      }),
    );
  });

  const upstreamUrl = await listen(mockCloudRunPrivateService);
  const gateway = createMusicGatewayServer({
    firebaseProjectId: TEST_PROJECT_ID,
    saavnServiceUrl: upstreamUrl,
    saavnServiceToken: TEST_SERVICE_TOKEN,
    licensedPlaybackEnabled: false,
    cloudRunIamAuthEnabled: true,
    getOidcIdToken: async ({ forceRefresh } = {}) => {
      oidcIssueCount++;
      // Return a stale token first to prove automatic forceRefresh retry works cleanly
      if (!forceRefresh && oidcIssueCount === 1) return 'stale-oidc-token';
      return signTestFirebaseJwt({
        aud: upstreamUrl,
        iss: 'https://accounts.google.com',
        email: 'vybes-music-gateway-sa@gen-lang-client-0495321550.iam.gserviceaccount.com',
      });
    },
    getPublicKeys: async () => ({ [TEST_KID]: publicKey }),
  });
  const gatewayUrl = await listen(gateway);

  try {
    const livez = await httpRequest(`${gatewayUrl}/livez`);
    assert.equal(livez.status, 200);
    assert.equal(livez.json.cloudRunIamAuthEnabled, true);

    const validFirebaseJwt = signTestFirebaseJwt();
    const res = await httpRequest(`${gatewayUrl}/health`, {
      headers: { Authorization: `Bearer ${validFirebaseJwt}` },
    });
    assert.equal(res.status, 200);
    assert.equal(oidcIssueCount, 2, 'Gateway must retry once with a refreshed OIDC token after 401');
    assert.equal(lastAuthHeaders.authorization, `Bearer ${TEST_SERVICE_TOKEN}`);
    assert.ok(lastAuthHeaders.serverlessAuth.startsWith('Bearer eyJ'));
    assert.notEqual(
      lastAuthHeaders.serverlessAuth,
      `Bearer ${validFirebaseJwt}`,
      'Client Firebase JWT must never be forwarded as Cloud Run OIDC token',
    );
    assert.equal(res.text.includes(TEST_SERVICE_TOKEN), false);
  } finally {
    await close(gateway);
    await close(mockCloudRunPrivateService);
  }
});
