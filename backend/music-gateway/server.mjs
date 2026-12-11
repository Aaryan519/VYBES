import crypto from 'node:crypto';
import http from 'node:http';
import https from 'node:https';
import { URL } from 'node:url';

const FIREBASE_CERTS_URL =
  'https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com';
const METADATA_IDENTITY_URL =
  'http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/identity';

const MAX_AUTH_HEADER_BYTES = 8192;
const OIDC_REFRESH_SKEW_SEC = 120;
const MAX_RATE_LIMIT_BUCKETS = 5000;
const RATE_WINDOW_MS = 60_000;
const MAX_UPSTREAM_BODY_BYTES = 2 * 1024 * 1024; // 2 MiB safety cap

const BLOCKED_SCRAPING_HOSTS = [
  'saavn.dev',
  'jiosaavn-api',
  'saavn.me',
  'pipedapi',
  'invidious',
];

const FORBIDDEN_PLAYBACK_KEYS = new Set([
  'streamUrl',
  'stream_url',
  'downloadUrl',
  'download_url',
  'encrypted_media_url',
  'media_url',
  'preview_url',
  'qualityUrls',
  'quality_urls',
]);

const SAFE_ID_REGEX = /^[A-Za-z0-9_-]{1,80}$/;
const SAFE_LANG_REGEX = /^[A-Za-z0-9,_-]{1,64}$/;

const ALLOWED_STATIC_ROUTES = new Set([
  '/health',
  '/v1/home',
  '/v1/featured-playlists',
  '/v1/radio',
  '/v1/podcasts',
  '/v1/search/songs',
  '/v1/search/albums',
  '/v1/search/artists',
  '/v1/search/playlists',
]);

const ALLOWED_DYNAMIC_PATTERNS = [
  /^\/v1\/radio\/([A-Za-z0-9_-]{1,80})\/songs$/,
  /^\/v1\/songs\/([A-Za-z0-9_-]{1,80})$/,
  /^\/v1\/albums\/([A-Za-z0-9_-]{1,80})$/,
  /^\/v1\/artists\/([A-Za-z0-9_-]{1,80})$/,
  /^\/v1\/playlists\/([A-Za-z0-9_-]{1,80})$/,
  /^\/v1\/lyrics\/([A-Za-z0-9_-]{1,80})$/,
];

const SECURITY_HEADERS = Object.freeze({
  'content-type': 'application/json; charset=utf-8',
  'x-content-type-options': 'nosniff',
  'x-frame-options': 'DENY',
  'referrer-policy': 'no-referrer',
  'cache-control': 'no-store',
  'strict-transport-security': 'max-age=31536000; includeSubDomains',
});

/**
 * Validates that the configured upstream `saavn_play` microservice URL is safe:
 * - HTTPS required for all remote hosts (HTTP permitted only on loopback for local tests/dev).
 * - Blocks known unofficial scraping mirrors.
 * - Disallows embedded credentials in URLs.
 */
export function validateUpstreamBaseUrl(rawUrl) {
  if (typeof rawUrl !== 'string' || !rawUrl.trim()) {
    return { valid: false, reason: 'SAAVN_PLAY_SERVICE_URL is required.' };
  }
  let parsed;
  try {
    parsed = new URL(rawUrl.trim());
  } catch {
    return { valid: false, reason: 'SAAVN_PLAY_SERVICE_URL is not a valid URL.' };
  }
  if (parsed.username || parsed.password) {
    return { valid: false, reason: 'Upstream URL must not embed credentials.' };
  }
  const host = parsed.hostname.toLowerCase();
  const isLoopback = host === '127.0.0.1' || host === 'localhost' || host === '::1' || host === '[::1]';
  if (parsed.protocol !== 'https:' && !(parsed.protocol === 'http:' && isLoopback)) {
    return { valid: false, reason: 'Upstream URL must use HTTPS (HTTP is allowed only on loopback).' };
  }
  if (BLOCKED_SCRAPING_HOSTS.some((blocked) => host === blocked || host.endsWith(`.${blocked}`) || host.includes(blocked))) {
    return { valid: false, reason: 'Upstream host is blocked as an unofficial scraping mirror.' };
  }
  return { valid: true, normalized: parsed.toString().replace(/\/+$/, '') };
}

/**
 * Checks whether an incoming request path is explicitly allowlisted for forwarding
 * to the isolated `saavn_play` microservice.
 */
export function validateGatewayPath(rawPathname) {
  if (typeof rawPathname !== 'string' || !rawPathname.startsWith('/')) {
    return { valid: false, status: 400, reason: 'Invalid request path.' };
  }
  const lowerRaw = rawPathname.toLowerCase();
  if (
    rawPathname.includes('..') ||
    rawPathname.includes('\\') ||
    lowerRaw.includes('%2e') ||
    lowerRaw.includes('%2f') ||
    lowerRaw.includes('%5c') ||
    /[\x00-\x1f\x7f]/.test(rawPathname)
  ) {
    return { valid: false, status: 400, reason: 'Path traversal or encoded separator rejected.' };
  }
  if (ALLOWED_STATIC_ROUTES.has(rawPathname)) {
    return { valid: true, path: rawPathname };
  }
  for (const pattern of ALLOWED_DYNAMIC_PATTERNS) {
    const match = rawPathname.match(pattern);
    if (match && SAFE_ID_REGEX.test(match[1])) {
      return { valid: true, path: rawPathname };
    }
  }
  return { valid: false, status: 404, reason: 'Endpoint not found.' };
}

/**
 * Allowlists and sanitizes query parameters forwarded to `saavn_play`.
 */
export function sanitizeForwardQuery(searchParams) {
  const out = new URLSearchParams();
  const q = searchParams.get('q');
  if (q !== null) {
    const trimmed = q.trim().slice(0, 160);
    if (trimmed.length > 0) out.set('q', trimmed);
  }
  const page = searchParams.get('page');
  if (page !== null) {
    const num = Number.parseInt(page, 10);
    if (Number.isFinite(num)) out.set('page', String(Math.min(20, Math.max(1, num))));
  }
  const limit = searchParams.get('limit');
  if (limit !== null) {
    const num = Number.parseInt(limit, 10);
    if (Number.isFinite(num)) out.set('limit', String(Math.min(50, Math.max(1, num))));
  }
  const lang = searchParams.get('lang') ?? searchParams.get('language');
  if (lang !== null && SAFE_LANG_REGEX.test(lang.trim())) {
    out.set('lang', lang.trim().toLowerCase());
  }
  const encoded = out.toString();
  return encoded ? `?${encoded}` : '';
}

/**
 * Defense-in-depth playback URL scrubber.
 * When `licensedPlaybackEnabled` is false, recursively removes every streaming/download URL
 * field and forces `playbackAuthorized = false` & `licensedPlaybackEnabled = false`.
 */
export function scrubUnauthorizedPlaybackData(payload, licensedPlaybackEnabled) {
  if (licensedPlaybackEnabled || payload === null || typeof payload !== 'object') {
    return payload;
  }
  if (Array.isArray(payload)) {
    return payload.map((item) => scrubUnauthorizedPlaybackData(item, false));
  }
  const clean = {};
  for (const [key, value] of Object.entries(payload)) {
    if (FORBIDDEN_PLAYBACK_KEYS.has(key)) {
      continue;
    }
    if (key === 'playbackAuthorized') {
      clean[key] = false;
      continue;
    }
    if (key === 'licensedPlaybackEnabled') {
      clean[key] = false;
      continue;
    }
    clean[key] = scrubUnauthorizedPlaybackData(value, false);
  }
  return clean;
}

function decodeBase64UrlJson(segment) {
  const normalized = segment.replace(/-/g, '+').replace(/_/g, '/');
  const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
  const raw = Buffer.from(padded, 'base64').toString('utf8');
  return JSON.parse(raw);
}

/**
 * Fetches and caches Google's official Firebase Auth X.509 signing certificates.
 */
export function createGoogleCertProvider() {
  let cachedCerts = null;
  let expiresAtMs = 0;
  let lastFetchMs = 0;

  async function fetchCertsFromGoogle() {
    return new Promise((resolve, reject) => {
      const req = https.get(FIREBASE_CERTS_URL, { timeout: 8000 }, (res) => {
        if (res.statusCode !== 200) {
          res.resume();
          reject(new Error(`Google cert endpoint returned HTTP ${res.statusCode}`));
          return;
        }
        const chunks = [];
        let total = 0;
        res.on('data', (chunk) => {
          total += chunk.length;
          if (total > 256 * 1024) {
            req.destroy(new Error('Cert response exceeded max size'));
            return;
          }
          chunks.push(chunk);
        });
        res.on('end', () => {
          try {
            const body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
            const cc = String(res.headers['cache-control'] || '');
            const maxAgeMatch = cc.match(/max-age=(\d+)/i);
            const maxAgeSec = maxAgeMatch ? Math.min(86400, Math.max(60, Number.parseInt(maxAgeMatch[1], 10))) : 3600;
            cachedCerts = body;
            lastFetchMs = Date.now();
            expiresAtMs = lastFetchMs + maxAgeSec * 1000;
            resolve(body);
          } catch (err) {
            reject(err);
          }
        });
      });
      req.on('error', reject);
      req.on('timeout', () => req.destroy(new Error('Google cert fetch timed out')));
    });
  }

  return async function getPublicKeys({ forceRefresh = false } = {}) {
    const now = Date.now();
    if (!forceRefresh && cachedCerts && now < expiresAtMs) {
      return cachedCerts;
    }
    if (forceRefresh && cachedCerts && now - lastFetchMs < 30_000) {
      return cachedCerts;
    }
    return fetchCertsFromGoogle();
  };
}

/**
 * Verifies a Firebase Auth ID Token (RS256 JWT) strictly per Firebase Auth verification rules:
 * - alg === 'RS256' and known Google signing kid
 * - Cryptographic RS256 signature verification
 * - aud === projectId
 * - iss === https://securetoken.google.com/<projectId>
 * - non-empty sub (Firebase UID, <= 128 chars)
 * - exp > now && iat <= now + 60 && (auth_time <= now + 60)
 */
export async function verifyFirebaseIdToken({
  token,
  projectId,
  getPublicKeys,
  nowSec = Math.floor(Date.now() / 1000),
}) {
  if (typeof token !== 'string' || !token || token.length > MAX_AUTH_HEADER_BYTES) {
    return { valid: false, reason: 'Missing or oversized Firebase ID token.' };
  }
  const parts = token.split('.');
  if (parts.length !== 3) {
    return { valid: false, reason: 'Malformed JWT structure.' };
  }
  const [headerB64, payloadB64, signatureB64] = parts;
  let header;
  let payload;
  try {
    header = decodeBase64UrlJson(headerB64);
    payload = decodeBase64UrlJson(payloadB64);
  } catch {
    return { valid: false, reason: 'Malformed JWT JSON payload.' };
  }

  if (header?.alg !== 'RS256' || typeof header?.kid !== 'string' || !header.kid.trim()) {
    return { valid: false, reason: 'Unsupported JWT algorithm or missing key id.' };
  }

  let keys = await getPublicKeys({ forceRefresh: false });
  let certOrKey = keys?.[header.kid];
  if (!certOrKey) {
    keys = await getPublicKeys({ forceRefresh: true });
    certOrKey = keys?.[header.kid];
  }
  if (!certOrKey) {
    return { valid: false, reason: 'Unknown Firebase signing key id.' };
  }

  let signatureValid = false;
  try {
    const verifier = crypto.createVerify('RSA-SHA256');
    verifier.update(`${headerB64}.${payloadB64}`);
    verifier.end();
    const sigBuf = Buffer.from(
      signatureB64.replace(/-/g, '+').replace(/_/g, '/'),
      'base64',
    );
    signatureValid = verifier.verify(certOrKey, sigBuf);
  } catch {
    signatureValid = false;
  }
  if (!signatureValid) {
    return { valid: false, reason: 'Invalid Firebase ID token signature.' };
  }

  const expectedIssuer = `https://securetoken.google.com/${projectId}`;
  if (payload?.aud !== projectId) {
    return { valid: false, reason: 'Invalid Firebase token audience.' };
  }
  if (payload?.iss !== expectedIssuer) {
    return { valid: false, reason: 'Invalid Firebase token issuer.' };
  }
  if (typeof payload?.sub !== 'string' || !payload.sub.trim() || payload.sub.length > 128) {
    return { valid: false, reason: 'Invalid Firebase subject UID.' };
  }
  if (typeof payload?.exp !== 'number' || !Number.isFinite(payload.exp) || payload.exp <= nowSec) {
    return { valid: false, reason: 'Firebase ID token has expired.' };
  }
  if (typeof payload?.iat !== 'number' || !Number.isFinite(payload.iat) || payload.iat > nowSec + 60) {
    return { valid: false, reason: 'Firebase ID token issued-at time is invalid.' };
  }
  if (
    payload?.auth_time !== undefined &&
    (typeof payload.auth_time !== 'number' || !Number.isFinite(payload.auth_time) || payload.auth_time > nowSec + 60)
  ) {
    return { valid: false, reason: 'Firebase ID token auth_time is invalid.' };
  }

  return {
    valid: true,
    uid: payload.sub.trim(),
    email: typeof payload.email === 'string' ? payload.email : null,
  };
}

function createBoundedRateLimiter(maxPerMinute) {
  const buckets = new Map();

  function prune(nowMs) {
    const cutoff = nowMs - RATE_WINDOW_MS;
    for (const [key, timestamps] of buckets.entries()) {
      const recent = timestamps.filter((t) => t > cutoff);
      if (recent.length === 0) {
        buckets.delete(key);
      } else {
        buckets.set(key, recent);
      }
    }
  }

  return function allow(key, nowMs = Date.now()) {
    if (buckets.size >= MAX_RATE_LIMIT_BUCKETS) {
      prune(nowMs);
      if (buckets.size >= MAX_RATE_LIMIT_BUCKETS) {
        const oldestKey = buckets.keys().next().value;
        if (oldestKey !== undefined) buckets.delete(oldestKey);
      }
    }
    const cutoff = nowMs - RATE_WINDOW_MS;
    const recent = (buckets.get(key) ?? []).filter((t) => t > cutoff);
    if (recent.length >= maxPerMinute) {
      buckets.set(key, recent);
      return false;
    }
    recent.push(nowMs);
    buckets.set(key, recent);
    return true;
  };
}

function extractClientIp(req, trustProxy) {
  if (trustProxy) {
    const xff = req.headers['x-forwarded-for'];
    if (typeof xff === 'string' && xff.trim()) {
      const parts = xff.split(',').map((p) => p.trim()).filter(Boolean);
      if (parts.length > 0) return parts[parts.length - 1];
    }
  }
  return req.socket?.remoteAddress || 'unknown';
}

/**
 * Creates a cached Google-signed OIDC ID token provider backed by the Cloud Run / GCE
 * metadata server for authenticating to private (`--no-allow-unauthenticated`) Cloud Run services
 * via `X-Serverless-Authorization: Bearer <OIDC_ID_TOKEN>`.
 */
export function createCloudRunOidcTokenProvider({
  audience,
  metadataBaseUrl = METADATA_IDENTITY_URL,
  timeoutMs = 5000,
  clockSec = () => Math.floor(Date.now() / 1000),
} = {}) {
  if (typeof audience !== 'string' || !audience.trim()) {
    throw new Error('Cloud Run OIDC audience is required.');
  }
  const cleanAudience = audience.trim();
  let cachedToken = null;
  let expiresAtSec = 0;
  let inFlight = null;

  function extractJwtExpirySec(token, nowSec) {
    try {
      const parts = token.split('.');
      if (parts.length === 3) {
        const payload = decodeBase64UrlJson(parts[1]);
        if (typeof payload?.exp === 'number' && Number.isFinite(payload.exp)) {
          return payload.exp;
        }
      }
    } catch {
      // Fall through to conservative default TTL
    }
    return nowSec + 300;
  }

  function fetchFromMetadataServer() {
    const requestUrl = `${metadataBaseUrl}?audience=${encodeURIComponent(cleanAudience)}&format=full`;
    const parsed = new URL(requestUrl);
    const transport = parsed.protocol === 'https:' ? https : http;

    return new Promise((resolve, reject) => {
      const req = transport.request(
        {
          protocol: parsed.protocol,
          hostname: parsed.hostname,
          port: parsed.port || (parsed.protocol === 'https:' ? 443 : 80),
          path: `${parsed.pathname}${parsed.search}`,
          method: 'GET',
          timeout: timeoutMs,
          headers: {
            'Metadata-Flavor': 'Google',
          },
        },
        (res) => {
          const chunks = [];
          let total = 0;
          res.on('data', (chunk) => {
            total += chunk.length;
            if (total > 32 * 1024) {
              req.destroy(new Error('Metadata OIDC response exceeded maximum size'));
              return;
            }
            chunks.push(chunk);
          });
          res.on('end', () => {
            if (res.statusCode !== 200) {
              reject(new Error(`Metadata server returned HTTP ${res.statusCode}`));
              return;
            }
            const token = Buffer.concat(chunks).toString('utf8').trim();
            if (!token || /[\r\n]/.test(token)) {
              reject(new Error('Metadata server returned an invalid OIDC token'));
              return;
            }
            resolve(token);
          });
        },
      );
      req.on('error', reject);
      req.on('timeout', () => req.destroy(new Error('Metadata OIDC token request timed out')));
      req.end();
    });
  }

  return async function getOidcIdToken({ forceRefresh = false } = {}) {
    const nowSec = clockSec();
    if (!forceRefresh && cachedToken && nowSec < expiresAtSec - OIDC_REFRESH_SKEW_SEC) {
      return cachedToken;
    }
    if (!inFlight) {
      inFlight = fetchFromMetadataServer()
        .then((token) => {
          cachedToken = token;
          expiresAtSec = extractJwtExpirySec(token, clockSec());
          return token;
        })
        .finally(() => {
          inFlight = null;
        });
    }
    return inFlight;
  };
}

function forwardGetJson({ targetUrl, serviceToken, oidcIdToken = null, timeoutMs, requestId }) {
  return new Promise((resolve, reject) => {
    const parsed = new URL(targetUrl);
    const transport = parsed.protocol === 'https:' ? https : http;
    const headers = {
      Accept: 'application/json',
      Authorization: `Bearer ${serviceToken}`,
      'X-Request-Id': requestId,
      'User-Agent': 'VYBES-Music-Gateway/1.0',
    };
    if (oidcIdToken) {
      // Cloud Run IAM verifies X-Serverless-Authorization while preserving Authorization
      // for the private Dart microservice's own bearer-token check.
      headers['X-Serverless-Authorization'] = `Bearer ${oidcIdToken}`;
    }

    const req = transport.request(
      {
        protocol: parsed.protocol,
        hostname: parsed.hostname,
        port: parsed.port || (parsed.protocol === 'https:' ? 443 : 80),
        path: `${parsed.pathname}${parsed.search}`,
        method: 'GET',
        timeout: timeoutMs,
        headers,
      },
      (res) => {
        const chunks = [];
        let total = 0;
        res.on('data', (chunk) => {
          total += chunk.length;
          if (total > MAX_UPSTREAM_BODY_BYTES) {
            req.destroy(new Error('Upstream payload exceeded maximum size'));
            return;
          }
          chunks.push(chunk);
        });
        res.on('end', () => {
          resolve({
            statusCode: res.statusCode ?? 502,
            bodyText: Buffer.concat(chunks).toString('utf8'),
          });
        });
      },
    );
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('Upstream request timed out')));
    req.end();
  });
}

function writeJson(res, statusCode, bodyObj, extraHeaders = {}) {
  res.writeHead(statusCode, { ...SECURITY_HEADERS, ...extraHeaders });
  res.end(JSON.stringify(bodyObj));
}

/**
 * Creates the Authenticated VYBES Music Backend Gateway HTTP server.
 *
 * Security Architecture:
 *   VYBES Android App (Firebase ID Token)
 *     -> Authenticated VYBES Backend Gateway (verifies Firebase RS256 JWT)
 *     -> Isolated saavn_play 1.2.0 Dart Microservice (server-side SAAVN_PLAY_SERVICE_TOKEN)
 */
export function createMusicGatewayServer(options = {}) {
  const firebaseProjectId =
    options.firebaseProjectId ?? process.env.FIREBASE_PROJECT_ID?.trim() ?? 'gen-lang-client-0495321550';
  const upstreamCheck = validateUpstreamBaseUrl(
    options.saavnServiceUrl ?? process.env.SAAVN_PLAY_SERVICE_URL ?? '',
  );
  if (!upstreamCheck.valid) {
    throw new Error(upstreamCheck.reason);
  }
  const saavnServiceUrl = upstreamCheck.normalized;
  const saavnServiceToken = String(
    options.saavnServiceToken ?? process.env.SAAVN_PLAY_SERVICE_TOKEN ?? '',
  ).trim();
  if (saavnServiceToken.length < 32) {
    throw new Error('SAAVN_PLAY_SERVICE_TOKEN must be at least 32 characters.');
  }

  const licensedPlaybackEnabled =
    options.licensedPlaybackEnabled ??
    (process.env.SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED?.toLowerCase() === 'true');
  const trustProxy =
    options.trustProxy ?? (process.env.TRUST_PROXY?.toLowerCase() === 'true');
  const rateLimitMax =
    options.rateLimitMax ?? Math.max(10, Number.parseInt(process.env.RATE_LIMIT_PER_MIN ?? '120', 10) || 120);
  const upstreamTimeoutMs =
    options.upstreamTimeoutMs ?? Math.max(2000, Number.parseInt(process.env.UPSTREAM_TIMEOUT_MS ?? '12000', 10) || 12000);
  const getPublicKeys = options.getPublicKeys ?? createGoogleCertProvider();
  const clockSec = options.clockSec ?? (() => Math.floor(Date.now() / 1000));

  // Automatically enable Cloud Run IAM OIDC authentication when running on Cloud Run
  // (K_SERVICE set) or when CLOUD_RUN_IAM_AUTH_ENABLED=true.
  const cloudRunIamEnv = process.env.CLOUD_RUN_IAM_AUTH_ENABLED?.trim().toLowerCase();
  const cloudRunIamAuthEnabled =
    options.cloudRunIamAuthEnabled ??
    (cloudRunIamEnv === 'true' || (Boolean(process.env.K_SERVICE) && cloudRunIamEnv !== 'false'));
  const cloudRunAudience =
    options.cloudRunAudience ??
    process.env.CLOUD_RUN_INVOKER_AUDIENCE?.trim() ??
    new URL(saavnServiceUrl).origin;
  const getOidcIdToken = cloudRunIamAuthEnabled
    ? (options.getOidcIdToken ??
        createCloudRunOidcTokenProvider({
          audience: cloudRunAudience,
          clockSec,
        }))
    : null;

  const allowRateLimit = createBoundedRateLimiter(rateLimitMax);

  const server = http.createServer(async (req, res) => {
    const requestId = crypto.randomUUID();
    try {
      if (req.method !== 'GET') {
        writeJson(res, 405, { error: 'Method not allowed. Only GET is supported.' }, { Allow: 'GET' });
        return;
      }

      const rawUrl = req.url || '/';
      const rawPathOnly = rawUrl.split('?')[0];

      // Unauthenticated container liveness probe (exposes zero secrets or upstream calls)
      if (rawPathOnly === '/livez') {
        writeJson(res, 200, {
          status: 'ok',
          service: 'vybes-music-gateway',
          licensedPlaybackEnabled,
          cloudRunIamAuthEnabled,
        });
        return;
      }

      const pathValidation = validateGatewayPath(rawPathOnly);
      if (!pathValidation.valid) {
        writeJson(res, pathValidation.status, { error: pathValidation.reason });
        return;
      }

      // Authenticate VYBES user via existing Firebase Auth ID Token
      const authHeader = req.headers.authorization;
      if (typeof authHeader !== 'string' || !authHeader.startsWith('Bearer ')) {
        writeJson(
          res,
          401,
          { error: 'Authentication required. Provide a valid VYBES Firebase ID token.' },
          { 'WWW-Authenticate': 'Bearer realm="vybes-music-gateway"' },
        );
        return;
      }
      const idToken = authHeader.slice('Bearer '.length).trim();
      const authResult = await verifyFirebaseIdToken({
        token: idToken,
        projectId: firebaseProjectId,
        getPublicKeys,
        nowSec: clockSec(),
      });
      if (!authResult.valid) {
        writeJson(
          res,
          401,
          { error: 'Unauthorized Firebase session.' },
          { 'WWW-Authenticate': 'Bearer realm="vybes-music-gateway", error="invalid_token"' },
        );
        return;
      }

      // Sliding-window rate limiting per authenticated UID and per client IP
      const clientIp = extractClientIp(req, trustProxy);
      if (!allowRateLimit(`uid:${authResult.uid}`) || !allowRateLimit(`ip:${clientIp}`)) {
        writeJson(res, 429, { error: 'Rate limit exceeded. Please retry shortly.' }, { 'Retry-After': '60' });
        return;
      }

      const parsedIncoming = new URL(rawUrl, 'http://gateway.local');
      const forwardQuery = sanitizeForwardQuery(parsedIncoming.searchParams);
      const targetUrl = `${saavnServiceUrl}${pathValidation.path}${forwardQuery}`;

      let oidcIdToken = null;
      if (getOidcIdToken) {
        oidcIdToken = await getOidcIdToken({ forceRefresh: false });
      }

      let upstream = await forwardGetJson({
        targetUrl,
        serviceToken: saavnServiceToken,
        oidcIdToken,
        timeoutMs: upstreamTimeoutMs,
        requestId,
      });

      // If Cloud Run IAM rejected a stale OIDC token, refresh once and retry.
      if (getOidcIdToken && (upstream.statusCode === 401 || upstream.statusCode === 403)) {
        oidcIdToken = await getOidcIdToken({ forceRefresh: true });
        upstream = await forwardGetJson({
          targetUrl,
          serviceToken: saavnServiceToken,
          oidcIdToken,
          timeoutMs: upstreamTimeoutMs,
          requestId,
        });
      }

      let parsedBody;
      try {
        parsedBody = JSON.parse(upstream.bodyText);
      } catch {
        console.error(`[vybes-music-gateway][${requestId}] Non-JSON upstream response (${upstream.statusCode})`);
        writeJson(res, 502, { error: 'Upstream music service returned invalid JSON.', requestId });
        return;
      }

      if (upstream.statusCode === 401 || upstream.statusCode === 403) {
        console.error(`[vybes-music-gateway][${requestId}] Upstream service auth mismatch (${upstream.statusCode})`);
        writeJson(res, 502, { error: 'Music service configuration error.', requestId });
        return;
      }

      const sanitized = scrubUnauthorizedPlaybackData(parsedBody, licensedPlaybackEnabled);
      writeJson(res, upstream.statusCode, sanitized);
    } catch (err) {
      console.error(`[vybes-music-gateway][${requestId}] Gateway error: ${err?.message || 'unknown'}`);
      if (!res.headersSent) {
        writeJson(res, 502, { error: 'Music service temporarily unavailable.', requestId });
      }
    }
  });

  server.requestTimeout = 20_000;
  server.headersTimeout = 10_000;
  server.keepAliveTimeout = 5_000;

  return server;
}

// Start standalone HTTP server when executed directly (`node server.mjs`)
const isDirectRun =
  process.argv[1] && new URL(`file://${process.argv[1]}`).href === import.meta.url;

if (isDirectRun) {
  const port = Number.parseInt(process.env.PORT ?? '8081', 10);
  const host = process.env.HOST?.trim() || '0.0.0.0';

  let server;
  try {
    server = createMusicGatewayServer();
  } catch (err) {
    console.error(`[vybes-music-gateway] Refusing to start: ${err.message}`);
    process.exit(64);
  }

  server.listen(port, host, () => {
    console.log(
      `vybes-music-gateway listening on http://${host}:${port} (licensedPlayback=${process.env.SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED === 'true'})`,
    );
  });

  const shutdown = (signal) => {
    console.log(`[vybes-music-gateway] Received ${signal}, closing gracefully...`);
    server.close(() => process.exit(0));
    setTimeout(() => process.exit(1), 5000).unref();
  };
  process.on('SIGTERM', () => shutdown('SIGTERM'));
  process.on('SIGINT', () => shutdown('SIGINT'));
}
