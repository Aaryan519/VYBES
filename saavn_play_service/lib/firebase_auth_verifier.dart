import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:typed_data';

import 'package:pointycastle/export.dart';

/// Verified VYBES Firebase Authentication user identity extracted from a cryptographically
/// verified RS256 Firebase ID Token.
class VerifiedFirebaseUser {
  final String uid;
  final String email;
  final bool emailVerified;

  const VerifiedFirebaseUser({
    required this.uid,
    required this.email,
    required this.emailVerified,
  });
}

/// Structured, non-sensitive verification outcome for Firebase ID tokens.
/// Never includes raw token strings or signatures.
class FirebaseTokenVerificationResult {
  final VerifiedFirebaseUser? user;
  final String? failureCode;

  const FirebaseTokenVerificationResult.ok(this.user) : failureCode = null;
  const FirebaseTokenVerificationResult.failed(this.failureCode) : user = null;

  bool get isValid => user != null;
}

/// Callback fetching `kid -> PEM certificate or SPKI public key` and cache TTL in seconds.
typedef FirebaseCertLoader = Future<FirebaseCertBundle> Function();

class FirebaseCertBundle {
  final Map<String, String> certsByKid;
  final int maxAgeSeconds;

  const FirebaseCertBundle({
    required this.certsByKid,
    required this.maxAgeSeconds,
  });
}

/// Pure-Dart Firebase Authentication RS256 ID Token verifier.
///
/// Verifies existing VYBES Android Firebase Auth ID tokens directly against Google's official
/// X.509 signing certificates (`securetoken@system.gserviceaccount.com`) with zero shared static
/// tokens and zero native/FFI dependencies.
///
/// Enforces all Firebase ID Token specification requirements:
/// - Header `alg == "RS256"` and non-empty `kid` matching Google's active keyset.
/// - Valid RSA PKCS#1 v1.5 SHA-256 signature verified with `pointycastle`.
/// - `aud == projectId`
/// - `iss == "https://securetoken.google.com/$projectId"`
/// - `sub` non-empty string with length <= 128
/// - `exp + 30 > nowSec` (30s grace for minor clock drift)
/// - `iat <= nowSec + 300` (5-minute clock-skew tolerance matching Firebase Admin SDK)
/// - `auth_time` (when present) <= `nowSec + 300`
class FirebaseIdTokenVerifier {
  static const String googleCertsUrl =
      'https://www.googleapis.com/robot/v1/metadata/x509/securetoken@system.gserviceaccount.com';

  final String projectId;
  final FirebaseCertLoader _certLoader;
  final DateTime Function() _clock;

  Map<String, RSAPublicKey> _cachedKeys = const {};
  int _cacheExpiresAtMs = 0;
  int _lastFetchedAtMs = 0;
  Future<void>? _inFlightRefresh;

  FirebaseIdTokenVerifier({
    required this.projectId,
    FirebaseCertLoader? certLoader,
    DateTime Function()? clock,
  })  : _certLoader = certLoader ?? _fetchGoogleCerts,
        _clock = clock ?? DateTime.now;

  /// Verifies a raw Firebase ID Token JWT string. Returns [VerifiedFirebaseUser] on success
  /// or `null` (fail-closed) on any malformed, expired, wrong-project, or forged token.
  Future<VerifiedFirebaseUser?> verifyIdToken(String rawToken) async {
    return (await verifyIdTokenDetailed(rawToken)).user;
  }

  /// Verifies a raw Firebase ID Token JWT string and returns a structured, non-sensitive
  /// [FirebaseTokenVerificationResult] with a diagnostic [FirebaseTokenVerificationResult.failureCode]
  /// on failure (never exposing the token itself).
  Future<FirebaseTokenVerificationResult> verifyIdTokenDetailed(String rawToken) async {
    if (projectId.trim().isEmpty) {
      return const FirebaseTokenVerificationResult.failed('missing_project_id');
    }
    final token = rawToken.trim();
    if (token.isEmpty) {
      return const FirebaseTokenVerificationResult.failed('missing_token');
    }
    if (token.length > 8192) {
      return const FirebaseTokenVerificationResult.failed('token_too_large');
    }

    final parts = token.split('.');
    if (parts.length != 3) {
      return const FirebaseTokenVerificationResult.failed('malformed_jwt');
    }

    final header = _decodeJsonSegment(parts[0]);
    final payload = _decodeJsonSegment(parts[1]);
    final signatureBytes = _decodeBase64Url(parts[2]);
    if (header == null || payload == null || signatureBytes == null || signatureBytes.isEmpty) {
      return const FirebaseTokenVerificationResult.failed('malformed_jwt');
    }

    final alg = header['alg'];
    final kid = header['kid'];
    if (alg != 'RS256') {
      return const FirebaseTokenVerificationResult.failed('unsupported_alg');
    }
    if (kid is! String || kid.trim().isEmpty) {
      return const FirebaseTokenVerificationResult.failed('missing_kid');
    }

    // Validate claims before signature check or key fetch to reject garbage fast.
    final nowSec = _clock().millisecondsSinceEpoch ~/ 1000;
    final exp = _asInt(payload['exp']);
    final iat = _asInt(payload['iat']);
    final authTime = _asInt(payload['auth_time']);
    final aud = payload['aud'];
    final iss = payload['iss'];
    final sub = payload['sub'];

    if (exp == null || exp + 30 <= nowSec) {
      return const FirebaseTokenVerificationResult.failed('token_expired');
    }
    if (iat == null || iat > nowSec + 300) {
      return const FirebaseTokenVerificationResult.failed('iat_in_future');
    }
    if (authTime != null && authTime > nowSec + 300) {
      return const FirebaseTokenVerificationResult.failed('auth_time_in_future');
    }
    if (aud != projectId) {
      return const FirebaseTokenVerificationResult.failed('project_mismatch');
    }
    if (iss != 'https://securetoken.google.com/$projectId') {
      return const FirebaseTokenVerificationResult.failed('issuer_mismatch');
    }
    if (sub is! String || sub.isEmpty || sub.length > 128) {
      return const FirebaseTokenVerificationResult.failed('invalid_subject');
    }

    final publicKey = await _resolvePublicKey(kid);
    if (publicKey == null) {
      return const FirebaseTokenVerificationResult.failed('unknown_kid');
    }

    final signingInput = utf8.encode('${parts[0]}.${parts[1]}');
    final verified = verifyRs256Signature(
      publicKey: publicKey,
      messageBytes: Uint8List.fromList(signingInput),
      signatureBytes: signatureBytes,
    );
    if (!verified) {
      return const FirebaseTokenVerificationResult.failed('signature_invalid');
    }

    final email = payload['email'] is String ? (payload['email'] as String).trim() : '';
    final emailVerified = payload['email_verified'] == true;
    return FirebaseTokenVerificationResult.ok(
      VerifiedFirebaseUser(
        uid: sub,
        email: email,
        emailVerified: emailVerified,
      ),
    );
  }

  Future<RSAPublicKey?> _resolvePublicKey(String kid) async {
    final nowMs = _clock().millisecondsSinceEpoch;
    if (_cachedKeys.isNotEmpty && nowMs < _cacheExpiresAtMs) {
      final cached = _cachedKeys[kid];
      if (cached != null) return cached;
      // Unknown kid — allow forced refresh at most once every 60s to pick up key rotation.
      if (nowMs - _lastFetchedAtMs < 60000) {
        return null;
      }
    }
    await _refreshCertificates();
    return _cachedKeys[kid];
  }

  Future<void> _refreshCertificates() async {
    final existing = _inFlightRefresh;
    if (existing != null) {
      await existing;
      return;
    }
    final completer = Completer<void>();
    _inFlightRefresh = completer.future;
    try {
      final bundle = await _certLoader().timeout(const Duration(seconds: 8));
      final parsed = <String, RSAPublicKey>{};
      for (final entry in bundle.certsByKid.entries) {
        final key = parseRsaPublicKeyFromPem(entry.value);
        if (key != null) {
          parsed[entry.key] = key;
        }
      }
      if (parsed.isNotEmpty) {
        final nowMs = _clock().millisecondsSinceEpoch;
        final clampedMaxAge = bundle.maxAgeSeconds.clamp(60, 86400);
        _cachedKeys = Map.unmodifiable(parsed);
        _lastFetchedAtMs = nowMs;
        _cacheExpiresAtMs = nowMs + clampedMaxAge * 1000;
      }
    } catch (e) {
      stderr.writeln('FirebaseIdTokenVerifier: failed to refresh Google X.509 certs: $e');
    } finally {
      _inFlightRefresh = null;
      completer.complete();
    }
  }

  static Future<FirebaseCertBundle> _fetchGoogleCerts() async {
    final client = HttpClient()..connectionTimeout = const Duration(seconds: 6);
    try {
      final req = await client.getUrl(Uri.parse(googleCertsUrl));
      req.headers.set(HttpHeaders.acceptHeader, 'application/json');
      final res = await req.close().timeout(const Duration(seconds: 8));
      final body = await res.transform(utf8.decoder).join();
      if (res.statusCode < 200 || res.statusCode >= 300) {
        throw HttpException('Google X.509 certs HTTP ${res.statusCode}');
      }
      final decoded = jsonDecode(body);
      if (decoded is! Map) {
        throw const FormatException('Unexpected X.509 certs JSON format');
      }
      final certs = <String, String>{};
      decoded.forEach((k, v) {
        if (k is String && v is String && k.isNotEmpty && v.isNotEmpty) {
          certs[k] = v;
        }
      });
      final cacheControl = res.headers.value(HttpHeaders.cacheControlHeader) ?? '';
      final match = RegExp(r'max-age=(\d+)').firstMatch(cacheControl);
      final maxAge = int.tryParse(match?.group(1) ?? '') ?? 3600;
      return FirebaseCertBundle(certsByKid: certs, maxAgeSeconds: maxAge);
    } finally {
      client.close(force: true);
    }
  }
}

/// Verifies an RSASSA-PKCS1-v1_5 SHA-256 signature using `pointycastle`.
bool verifyRs256Signature({
  required RSAPublicKey publicKey,
  required Uint8List messageBytes,
  required Uint8List signatureBytes,
}) {
  try {
    // Official DER DigestInfo OID identifier for SHA-256 used by pointycastle RSASigner.
    final signer = RSASigner(SHA256Digest(), '0609608648016503040201');
    signer.init(false, PublicKeyParameter<RSAPublicKey>(publicKey));
    return signer.verifySignature(messageBytes, RSASignature(signatureBytes));
  } catch (_) {
    return false;
  }
}

/// Signs raw message bytes with RSASSA-PKCS1-v1_5 SHA-256 (used by tests to mint real RS256 JWTs).
Uint8List signRs256({
  required RSAPrivateKey privateKey,
  required Uint8List messageBytes,
}) {
  final signer = RSASigner(SHA256Digest(), '0609608648016503040201');
  signer.init(true, PrivateKeyParameter<RSAPrivateKey>(privateKey));
  return signer.generateSignature(messageBytes).bytes;
}

/// Parses an RSA public key from either an X.509 PEM certificate (`-----BEGIN CERTIFICATE-----`)
/// or an X.509 SubjectPublicKeyInfo PEM public key (`-----BEGIN PUBLIC KEY-----`).
RSAPublicKey? parseRsaPublicKeyFromPem(String pem) {
  try {
    final cleaned = pem
        .replaceAll(RegExp(r'-----BEGIN [A-Z0-9 ]+-----'), '')
        .replaceAll(RegExp(r'-----END [A-Z0-9 ]+-----'), '')
        .replaceAll(RegExp(r'\s+'), '');
    if (cleaned.isEmpty) return null;
    final der = base64Decode(cleaned);
    final root = _Asn1Reader(der).readElement();
    if (root == null) return null;
    return _findRsaPublicKeyInAsn1(root);
  } catch (_) {
    return null;
  }
}

/// Encodes an [RSAPublicKey] into a standard X.509 SubjectPublicKeyInfo PEM (`-----BEGIN PUBLIC KEY-----`).
String encodeRsaPublicKeyToSpkiPem(RSAPublicKey key) {
  final rsaSeq = _encodeDerSequence([
    _encodeDerInteger(key.modulus!),
    _encodeDerInteger(key.exponent!),
  ]);
  final bitString = _encodeDerTag(0x03, Uint8List.fromList([0x00, ...rsaSeq]));
  final algId = _encodeDerSequence([
    // OID 1.2.840.113549.1.1.1 (rsaEncryption)
    _encodeDerTag(0x06, Uint8List.fromList(_rsaEncryptionOid)),
    // NULL
    _encodeDerTag(0x05, Uint8List(0)),
  ]);
  final spki = _encodeDerSequence([algId, bitString]);
  final b64 = base64Encode(spki);
  final buf = StringBuffer('-----BEGIN PUBLIC KEY-----\n');
  for (var i = 0; i < b64.length; i += 64) {
    final end = (i + 64 < b64.length) ? i + 64 : b64.length;
    buf.writeln(b64.substring(i, end));
  }
  buf.write('-----END PUBLIC KEY-----');
  return buf.toString();
}

const List<int> _rsaEncryptionOid = [0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x01];

RSAPublicKey? _findRsaPublicKeyInAsn1(_Asn1Element node) {
  if (node.tag == 0x30) {
    final children = _Asn1Reader(node.content).readAll();
    // Match SubjectPublicKeyInfo: SEQUENCE { AlgorithmIdentifier(rsaEncryption), BIT STRING }
    if (children.length == 2 && children[0].tag == 0x30 && children[1].tag == 0x03) {
      final algChildren = _Asn1Reader(children[0].content).readAll();
      if (algChildren.isNotEmpty &&
          algChildren[0].tag == 0x06 &&
          _bytesEqual(algChildren[0].content, _rsaEncryptionOid)) {
        final bitString = children[1].content;
        if (bitString.length > 1 && bitString[0] == 0x00) {
          final keySeq = _Asn1Reader(bitString.sublist(1)).readElement();
          if (keySeq != null && keySeq.tag == 0x30) {
            final keyParts = _Asn1Reader(keySeq.content).readAll();
            if (keyParts.length == 2 && keyParts[0].tag == 0x02 && keyParts[1].tag == 0x02) {
              final n = _bytesToBigInt(keyParts[0].content);
              final e = _bytesToBigInt(keyParts[1].content);
              if (n > BigInt.zero && e > BigInt.zero) {
                return RSAPublicKey(n, e);
              }
            }
          }
        }
      }
    }
    for (final child in children) {
      final found = _findRsaPublicKeyInAsn1(child);
      if (found != null) return found;
    }
  } else if ((node.tag & 0x20) != 0) {
    // Constructed context-specific or set wrappers
    final children = _Asn1Reader(node.content).readAll();
    for (final child in children) {
      final found = _findRsaPublicKeyInAsn1(child);
      if (found != null) return found;
    }
  }
  return null;
}

class _Asn1Element {
  final int tag;
  final Uint8List content;
  const _Asn1Element(this.tag, this.content);
}

class _Asn1Reader {
  final Uint8List _bytes;
  int _offset = 0;

  _Asn1Reader(this._bytes);

  _Asn1Element? readElement() {
    if (_offset >= _bytes.length) return null;
    final tag = _bytes[_offset++];
    if (_offset >= _bytes.length) return null;
    final firstLen = _bytes[_offset++];
    int length;
    if ((firstLen & 0x80) == 0) {
      length = firstLen;
    } else {
      final numOctets = firstLen & 0x7F;
      if (numOctets == 0 || numOctets > 4 || _offset + numOctets > _bytes.length) {
        return null;
      }
      length = 0;
      for (var i = 0; i < numOctets; i++) {
        length = (length << 8) | _bytes[_offset++];
      }
    }
    if (length < 0 || _offset + length > _bytes.length) return null;
    final content = Uint8List.sublistView(_bytes, _offset, _offset + length);
    _offset += length;
    return _Asn1Element(tag, content);
  }

  List<_Asn1Element> readAll() {
    final result = <_Asn1Element>[];
    while (_offset < _bytes.length) {
      final el = readElement();
      if (el == null) break;
      result.add(el);
    }
    return result;
  }
}

Uint8List _encodeDerTag(int tag, Uint8List content) {
  final lenBytes = _encodeDerLength(content.length);
  return Uint8List.fromList([tag, ...lenBytes, ...content]);
}

Uint8List _encodeDerSequence(List<Uint8List> items) {
  final total = items.fold<int>(0, (acc, el) => acc + el.length);
  final out = Uint8List(total);
  var offset = 0;
  for (final item in items) {
    out.setRange(offset, offset + item.length, item);
    offset += item.length;
  }
  return _encodeDerTag(0x30, out);
}

Uint8List _encodeDerInteger(BigInt value) {
  final bytes = <int>[];
  var v = value;
  while (v > BigInt.zero) {
    bytes.insert(0, (v & BigInt.from(0xFF)).toInt());
    v = v >> 8;
  }
  if (bytes.isEmpty) bytes.add(0);
  if ((bytes.first & 0x80) != 0) bytes.insert(0, 0x00);
  return _encodeDerTag(0x02, Uint8List.fromList(bytes));
}

List<int> _encodeDerLength(int length) {
  if (length < 0x80) return [length];
  final octets = <int>[];
  var v = length;
  while (v > 0) {
    octets.insert(0, v & 0xFF);
    v >>= 8;
  }
  return [0x80 | octets.length, ...octets];
}

BigInt _bytesToBigInt(Uint8List bytes) {
  var result = BigInt.zero;
  for (final b in bytes) {
    result = (result << 8) | BigInt.from(b);
  }
  return result;
}

bool _bytesEqual(Uint8List a, List<int> b) {
  if (a.length != b.length) return false;
  for (var i = 0; i < a.length; i++) {
    if (a[i] != b[i]) return false;
  }
  return true;
}

Map<String, dynamic>? _decodeJsonSegment(String segment) {
  final bytes = _decodeBase64Url(segment);
  if (bytes == null) return null;
  try {
    final decoded = jsonDecode(utf8.decode(bytes));
    if (decoded is Map<String, dynamic>) return decoded;
    if (decoded is Map) return decoded.map((k, v) => MapEntry(k.toString(), v));
    return null;
  } catch (_) {
    return null;
  }
}

Uint8List? _decodeBase64Url(String input) {
  try {
    return base64Url.decode(base64Url.normalize(input));
  } catch (_) {
    return null;
  }
}

int? _asInt(dynamic value) {
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value);
  return null;
}
