import 'dart:convert';
import 'dart:typed_data';

import 'package:pointycastle/export.dart';
import 'package:shelf/shelf.dart';
import 'package:test/test.dart';
import 'package:vybes_saavn_play_service/firebase_auth_verifier.dart';

import '../bin/server.dart';

const String _testProjectId = 'gen-lang-client-0495321550';
const String _testKid = 'vybes-test-kid-1';

class _FakeSaavnCatalogAdapter implements SaavnCatalogAdapter {
  @override
  Future<Map<String, dynamic>> getHomeLaunchData() async => {
        'new_trending': [
          _sampleRawSong('s_trend_1', 'Midnight Skyline', 'Arijit Singh'),
          _sampleRawSong('s_trend_2', 'Golden Horizon', 'Shreya Ghoshal'),
        ],
        'popular_songs': [
          _sampleRawSong('s_pop_1', 'Velvet Rain', 'AR Rahman'),
        ],
        'new_albums': [
          {
            'id': 'alb_1',
            'title': 'Neon Nights',
            'primary_artists': 'Arijit Singh',
            'image': 'https://cdn.example.com/alb1.jpg',
            'year': '2025',
            'language': 'hindi',
            'perma_url': 'https://example.com/album/neon-nights/tok_alb_1',
          },
        ],
        'charts': [
          {
            'id': 'chart_1',
            'title': 'India Top 50',
            'subtitle': 'Weekly chart',
            'image': 'https://cdn.example.com/chart1.jpg',
            'language': 'hindi',
          },
        ],
        'top_playlists': [
          {
            'id': 'pl_1',
            'title': 'Late Night Drive',
            'subtitle': 'Curated chill',
            'image': 'https://cdn.example.com/pl1.jpg',
            'language': 'hindi',
          },
        ],
        'artist_recos': [
          {
            'id': 'art_1',
            'name': 'Arijit Singh',
            'image': 'https://cdn.example.com/art1.jpg',
            'isVerified': true,
            'followerCount': '9500000',
          },
        ],
        'radio': [
          {
            'id': 'rad_1',
            'name': 'Chill Lofi Radio',
            'subtitle': 'Hindi Lofi',
            'image': 'https://cdn.example.com/rad1.jpg',
            'language': 'hindi',
          },
        ],
        'podcasts': [
          {
            'id': 'pod_1',
            'title': 'Studio Stories',
            'subtitle': 'VYBES Audio',
            'image': 'https://cdn.example.com/pod1.jpg',
            'language': 'english',
            'perma_url': 'https://example.com/shows/studio-stories/tok_pod_1',
          },
        ],
      };

  @override
  Future<List<Map<String, dynamic>>> getFeaturedPlaylists({
    required int page,
    required int limit,
    String? language,
    String? category,
  }) async =>
      [
        {
          'id': 'pl_feat_1',
          'title': 'Bollywood Focus',
          'subtitle': 'Featured mix',
          'image': 'https://cdn.example.com/fp1.jpg',
          'language': language ?? 'hindi',
        },
      ];

  @override
  Future<List<Map<String, dynamic>>> getFeaturedRadioStations() async => [
        {
          'id': 'rad_1',
          'name': 'Chill Lofi Radio',
          'subtitle': 'Hindi Lofi',
          'image': 'https://cdn.example.com/rad1.jpg',
          'language': 'hindi',
        },
      ];

  @override
  Future<String> createFeaturedRadioStation({
    required String name,
    required String language,
  }) async =>
      'rad_created_42';

  @override
  Future<List<Map<String, dynamic>>> getRadioStationSongs(
    String stationId, {
    required int count,
  }) async =>
      [
        _sampleRawSong('s_rad_1', 'Radio Groove', 'Pritam'),
      ];

  @override
  Future<List<Map<String, dynamic>>> getTopPodcasts({
    required int page,
    required int limit,
  }) async =>
      [
        {
          'id': 'pod_1',
          'title': 'Studio Stories',
          'subtitle': 'VYBES Audio',
          'image': 'https://cdn.example.com/pod1.jpg',
          'language': 'english',
          'perma_url': 'https://example.com/shows/studio-stories/tok_pod_1',
        },
      ];

  @override
  Future<Map<String, dynamic>> getPodcastShowDetails(String token) async {
    if (token == 'missing') return {};
    return {
      'show_details': {
        'id': 'pod_1',
        'title': 'Studio Stories',
        'subtitle': 'VYBES Audio',
        'description': 'Behind the scenes with composers.',
        'image': 'https://cdn.example.com/pod1.jpg',
        'language': 'english',
      },
      'episodes': [
        _sampleRawSong('ep_1', 'Episode 1: Mixing Vocals', 'VYBES Audio'),
      ],
    };
  }

  @override
  Future<Map<String, dynamic>> searchSongs(
    String query, {
    required int page,
    required int limit,
  }) async =>
      {
        'total': 1,
        'results': [_sampleRawSong('s_1', 'Kesariya', 'Arijit Singh')],
      };

  @override
  Future<Map<String, dynamic>> searchAlbums(
    String query, {
    required int page,
    required int limit,
  }) async =>
      {
        'results': [
          {
            'id': 'alb_1',
            'name': 'Brahmastra',
            'primary_artists': 'Pritam',
            'image': 'https://cdn.example.com/alb1.jpg',
            'year': '2022',
            'language': 'hindi',
          },
        ],
      };

  @override
  Future<Map<String, dynamic>> searchArtists(
    String query, {
    required int page,
    required int limit,
  }) async =>
      {
        'results': [
          {
            'id': 'art_1',
            'name': 'Arijit Singh',
            'image': 'https://cdn.example.com/art1.jpg',
            'isVerified': true,
            'followerCount': '9500000',
          },
        ],
      };

  @override
  Future<Map<String, dynamic>> searchPlaylists(
    String query, {
    required int page,
    required int limit,
  }) async =>
      {
        'results': [
          {
            'id': 'pl_1',
            'name': 'Best of Arijit',
            'subtitle': 'Top hits',
            'image': 'https://cdn.example.com/pl1.jpg',
            'language': 'hindi',
          },
        ],
      };

  @override
  Future<Map<String, dynamic>> getSongsDetailsByIds(List<String> songIds) async {
    final map = <String, dynamic>{};
    for (final id in songIds) {
      if (id == 'missing') continue;
      map[id] = _sampleRawSong(id, 'Song $id', 'Arijit Singh');
    }
    return map;
  }

  @override
  Future<Map<String, dynamic>> getAlbumDetailsById(String albumId) async {
    if (albumId == 'missing') return {};
    return {
      'id': albumId,
      'name': 'Neon Nights',
      'primary_artists': 'Arijit Singh',
      'image': 'https://cdn.example.com/alb1.jpg',
      'year': '2025',
      'songs': [_sampleRawSong('s_alb_1', 'Track One', 'Arijit Singh')],
    };
  }

  @override
  Future<Map<String, dynamic>> getAlbumDetailsByToken(String token) async {
    if (token == 'missing') return {};
    return getAlbumDetailsById('alb_from_$token');
  }

  @override
  Future<Map<String, dynamic>> getArtistDetailsById(String artistId) async {
    if (artistId == 'missing') return {};
    return {
      'artistId': artistId,
      'name': 'Arijit Singh',
      'image': 'https://cdn.example.com/art1.jpg',
      'bio': 'Indian playback singer and composer.',
      'isVerified': true,
      'followerCount': '9500000',
      'topSongs': [_sampleRawSong('s_top_1', 'Tum Hi Ho', 'Arijit Singh')],
      'topAlbums': [
        {
          'id': 'alb_2',
          'name': 'Aashiqui 2',
          'primary_artists': 'Mithoon',
          'image': 'https://cdn.example.com/alb2.jpg',
          'year': '2013',
        },
      ],
      'latest_release': [
        {
          'id': 'alb_latest',
          'name': 'New Horizon',
          'primary_artists': 'Arijit Singh',
          'image': 'https://cdn.example.com/alb3.jpg',
          'year': '2025',
        },
      ],
    };
  }

  @override
  Future<Map<String, dynamic>> getArtistSongsPage(String artistId, {required int page}) async => {
        'topSongs': [_sampleRawSong('s_page_${page}_1', 'Page $page Song', 'Arijit Singh')],
      };

  @override
  Future<Map<String, dynamic>> getArtistAlbumsPage(String artistId, {required int page}) async => {
        'topAlbums': [
          {
            'id': 'alb_page_${page}_1',
            'name': 'Album Page $page',
            'primary_artists': 'Arijit Singh',
            'image': 'https://cdn.example.com/alb_p.jpg',
            'year': '2024',
          },
        ],
      };

  @override
  Future<Map<String, dynamic>> getPlaylistDetailsById(String playlistId) async {
    if (playlistId == 'missing') return {};
    return {
      'id': playlistId,
      'title': 'Late Night Drive',
      'image': 'https://cdn.example.com/pl1.jpg',
      'songs': [_sampleRawSong('s_pl_1', 'Nightfall', 'Arijit Singh')],
    };
  }

  @override
  Future<Map<String, dynamic>> getLyricsBySongId(String songId) async => {
        'lyrics': 'Line one<br>Line two',
        'copyright': '© Example Music',
        'snippet': 'Line one',
      };

  static Map<String, dynamic> _sampleRawSong(String id, String title, String artist) => {
        'id': id,
        'name': title,
        'primaryArtists': artist,
        'duration': '240',
        'language': 'hindi',
        'year': '2024',
        'hasLyrics': true,
        'image': [
          {'quality': '150x150', 'url': 'https://cdn.example.com/$id-150.jpg'},
          {'quality': '500x500', 'url': 'https://cdn.example.com/$id-500.jpg'},
        ],
        'downloadUrl': [
          {'quality': '96kbps', 'url': 'https://aac.example.com/$id-96.mp4'},
          {'quality': '160kbps', 'url': 'https://aac.example.com/$id-160.mp4'},
          {'quality': '320kbps', 'url': 'https://aac.example.com/$id-320.mp4'},
        ],
      };
}

AsymmetricKeyPair<PublicKey, PrivateKey> _generateTestRsaKeyPair() {
  final rnd = FortunaRandom();
  final seed = Uint8List.fromList(List<int>.generate(32, (i) => (i * 19 + 7) & 0xFF));
  rnd.seed(KeyParameter(seed));
  final gen = RSAKeyGenerator()
    ..init(ParametersWithRandom(RSAKeyGeneratorParameters(BigInt.from(65537), 2048, 64), rnd));
  return gen.generateKeyPair();
}

String _mintFirebaseJwt({
  required RSAPrivateKey privateKey,
  String kid = _testKid,
  String alg = 'RS256',
  String projectId = _testProjectId,
  String uid = 'vybes_user_123',
  String email = 'listener@vybes.app',
  int? expOffsetSec,
  int? iatOffsetSec,
}) {
  final now = DateTime.now().millisecondsSinceEpoch ~/ 1000;
  final header = base64Url.encode(utf8.encode(jsonEncode({'alg': alg, 'typ': 'JWT', 'kid': kid}))).replaceAll('=', '');
  final payload = base64Url.encode(utf8.encode(jsonEncode({
    'aud': projectId,
    'iss': 'https://securetoken.google.com/$projectId',
    'sub': uid,
    'email': email,
    'email_verified': true,
    'iat': now + (iatOffsetSec ?? -10),
    'auth_time': now - 30,
    'exp': now + (expOffsetSec ?? 3600),
  }))).replaceAll('=', '');
  final signingInput = '$header.$payload';
  final sig = signRs256(
    privateKey: privateKey,
    messageBytes: Uint8List.fromList(utf8.encode(signingInput)),
  );
  final sigB64 = base64Url.encode(sig).replaceAll('=', '');
  return '$signingInput.$sigB64';
}

void main() {
  late RSAPublicKey publicKey;
  late RSAPrivateKey privateKey;
  late String spkiPem;
  late FirebaseIdTokenVerifier verifier;
  late SaavnPlayBridgeService bridge;
  late SlidingWindowRateLimiter rateLimiter;
  late Handler handler;
  late String validToken;

  setUpAll(() {
    final pair = _generateTestRsaKeyPair();
    publicKey = pair.publicKey as RSAPublicKey;
    privateKey = pair.privateKey as RSAPrivateKey;
    spkiPem = encodeRsaPublicKeyToSpkiPem(publicKey);
  });

  setUp(() {
    verifier = FirebaseIdTokenVerifier(
      projectId: _testProjectId,
      certLoader: () async => FirebaseCertBundle(
        certsByKid: {_testKid: spkiPem},
        maxAgeSeconds: 3600,
      ),
    );
    bridge = SaavnPlayBridgeService(
      adapter: _FakeSaavnCatalogAdapter(),
      licensedPlaybackEnabled: false,
    );
    rateLimiter = SlidingWindowRateLimiter(
      maxRequestsPerMinute: 90,
      maxTrackedClients: 500,
      trustProxy: false,
    );
    handler = buildServerHandler(
      bridge: bridge,
      rateLimiter: rateLimiter,
      firebaseVerifier: verifier,
      enableRequestLogs: false,
    );
    validToken = _mintFirebaseJwt(privateKey: privateKey);
  });

  tearDown(() {
    bridge.dispose();
    rateLimiter.dispose();
  });

  Map<String, String> authHeaders([String? token]) => {
        'authorization': 'Bearer ${token ?? validToken}',
      };

  test('GET /livez succeeds without authentication and exposes no secrets', () async {
    final res = await handler(Request('GET', Uri.parse('http://localhost/livez')));
    expect(res.statusCode, 200);
    final body = jsonDecode(await res.readAsString()) as Map<String, dynamic>;
    expect(body['status'], 'ok');
    expect(res.headers['x-content-type-options'], 'nosniff');
    expect(res.headers['x-frame-options'], 'DENY');
  });

  test('Firebase RS256 auth rejects missing, expired, wrong-project, and tampered tokens with safe codes', () async {
    // Missing auth
    final r1 = await handler(Request('GET', Uri.parse('http://localhost/v1/home')));
    expect(r1.statusCode, 401);
    expect(r1.headers['www-authenticate'], contains('Bearer'));
    final b1 = jsonDecode(await r1.readAsString()) as Map<String, dynamic>;
    expect(b1['code'], 'missing_bearer_header');

    // Expired token
    final expired = _mintFirebaseJwt(privateKey: privateKey, expOffsetSec: -120);
    final r2 = await handler(Request('GET', Uri.parse('http://localhost/v1/home'), headers: authHeaders(expired)));
    expect(r2.statusCode, 401);
    final b2 = jsonDecode(await r2.readAsString()) as Map<String, dynamic>;
    expect(b2['code'], 'token_expired');

    // Wrong project audience/issuer
    final wrongProj = _mintFirebaseJwt(privateKey: privateKey, projectId: 'other-firebase-project');
    final r3 = await handler(Request('GET', Uri.parse('http://localhost/v1/home'), headers: authHeaders(wrongProj)));
    expect(r3.statusCode, 401);
    final b3 = jsonDecode(await r3.readAsString()) as Map<String, dynamic>;
    expect(b3['code'], 'project_mismatch');

    // Tampered payload with original signature
    final parts = validToken.split('.');
    final tamperedPayload = base64Url
        .encode(utf8.encode(jsonEncode({
          'aud': _testProjectId,
          'iss': 'https://securetoken.google.com/$_testProjectId',
          'sub': 'admin_attacker',
          'iat': DateTime.now().millisecondsSinceEpoch ~/ 1000 - 5,
          'exp': DateTime.now().millisecondsSinceEpoch ~/ 1000 + 3600,
        })))
        .replaceAll('=', '');
    final tampered = '${parts[0]}.$tamperedPayload.${parts[2]}';
    final r4 = await handler(Request('GET', Uri.parse('http://localhost/v1/home'), headers: authHeaders(tampered)));
    expect(r4.statusCode, 401);
    final b4 = jsonDecode(await r4.readAsString()) as Map<String, dynamic>;
    expect(b4['code'], 'signature_invalid');

    // Valid token with RFC 6750 lowercase 'bearer' scheme and +180s iat skew succeeds
    final skewedToken = _mintFirebaseJwt(privateKey: privateKey, iatOffsetSec: 180);
    final okSkew = await handler(
      Request('GET', Uri.parse('http://localhost/health'), headers: {'authorization': 'bearer $skewedToken'}),
    );
    expect(okSkew.statusCode, 200);

    // Valid Firebase ID token succeeds on /health and echoes authenticatedUid
    final ok = await handler(Request('GET', Uri.parse('http://localhost/health'), headers: authHeaders()));
    expect(ok.statusCode, 200);
    final healthBody = jsonDecode(await ok.readAsString()) as Map<String, dynamic>;
    expect(healthBody['authMode'], 'firebase_id_token_rs256');
    expect(healthBody['authenticatedUid'], 'vybes_user_123');
    expect(healthBody['licensedPlaybackEnabled'], isFalse);
  });

  test('GET /v1/home returns full rich sections and scrubs unauthorized playback URLs', () async {
    final res = await handler(Request('GET', Uri.parse('http://localhost/v1/home?lang=hindi'), headers: authHeaders()));
    expect(res.statusCode, 200);
    final body = jsonDecode(await res.readAsString()) as Map<String, dynamic>;
    expect((body['trendingSongs'] as List).length, 2);
    expect((body['popularSongs'] as List).length, 1);
    expect((body['newReleases'] as List).length, 1);
    expect((body['charts'] as List).length, 1);
    expect((body['featuredPlaylists'] as List).length, 1);
    expect((body['popularArtists'] as List).length, 1);
    expect((body['radioStations'] as List).length, 1);
    expect((body['podcasts'] as List).length, 1);

    final firstSong = (body['trendingSongs'] as List).first as Map<String, dynamic>;
    expect(firstSong['playbackAuthorized'], isFalse);
    expect(firstSong['streamUrl'], isEmpty);
    expect(firstSong['qualityUrls'], isEmpty);
    expect(firstSong['availableQualities'], containsAll(['96kbps', '160kbps', '320kbps']));
  });

  test('Batch songs, album by token, artist pagination, radio creation, podcasts & lyrics work', () async {
    // Batch songs
    final batchRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/songs?ids=s_1,s_2'), headers: authHeaders()),
    );
    expect(batchRes.statusCode, 200);
    final batchBody = jsonDecode(await batchRes.readAsString()) as Map<String, dynamic>;
    expect((batchBody['songs'] as List).length, 2);

    // Album by token
    final albTokRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/albums/by-token/tok_alb_1'), headers: authHeaders()),
    );
    expect(albTokRes.statusCode, 200);
    final albTokBody = jsonDecode(await albTokRes.readAsString()) as Map<String, dynamic>;
    expect((albTokBody['album'] as Map)['id'], 'alb_from_tok_alb_1');

    // Artist details + paginated songs & albums
    final artistRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/artists/art_1'), headers: authHeaders()),
    );
    expect(artistRes.statusCode, 200);
    final artistBody = jsonDecode(await artistRes.readAsString()) as Map<String, dynamic>;
    expect((artistBody['latestReleases'] as List).length, 1);

    final artistSongsRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/artists/art_1/songs?page=2'), headers: authHeaders()),
    );
    expect(artistSongsRes.statusCode, 200);
    expect(((jsonDecode(await artistSongsRes.readAsString()) as Map)['songs'] as List).length, 1);

    final artistAlbumsRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/artists/art_1/albums?page=1'), headers: authHeaders()),
    );
    expect(artistAlbumsRes.statusCode, 200);
    expect(((jsonDecode(await artistAlbumsRes.readAsString()) as Map)['albums'] as List).length, 1);

    // Create radio station
    final createRadioRes = await handler(
      Request(
        'POST',
        Uri.parse('http://localhost/v1/radio/create'),
        headers: {...authHeaders(), 'content-type': 'application/json'},
        body: jsonEncode({'name': 'Monsoon Chill', 'language': 'hindi'}),
      ),
    );
    expect(createRadioRes.statusCode, 200);
    final radioBody = jsonDecode(await createRadioRes.readAsString()) as Map<String, dynamic>;
    expect((radioBody['station'] as Map)['id'], 'rad_created_42');
    expect((radioBody['songs'] as List).length, 1);

    // Podcast show details
    final podRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/podcasts/tok_pod_1'), headers: authHeaders()),
    );
    expect(podRes.statusCode, 200);
    final podBody = jsonDecode(await podRes.readAsString()) as Map<String, dynamic>;
    expect((podBody['episodes'] as List).length, 1);

    // Lyrics
    final lyricsRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/lyrics/s_1'), headers: authHeaders()),
    );
    expect(lyricsRes.statusCode, 200);
    final lyricsBody = jsonDecode(await lyricsRes.readAsString()) as Map<String, dynamic>;
    expect(lyricsBody['available'], isTrue);
    expect(lyricsBody['plainLyrics'], 'Line one\nLine two');
  });

  test('Missing resources return 404 and per-UID rate limiting enforces 429', () async {
    final missingRes = await handler(
      Request('GET', Uri.parse('http://localhost/v1/songs/missing'), headers: authHeaders()),
    );
    expect(missingRes.statusCode, 404);

    final tightLimiter = SlidingWindowRateLimiter(
      maxRequestsPerMinute: 2,
      maxTrackedClients: 10,
      trustProxy: false,
    );
    final tightHandler = buildServerHandler(
      bridge: bridge,
      rateLimiter: tightLimiter,
      firebaseVerifier: verifier,
      enableRequestLogs: false,
    );
    try {
      expect((await tightHandler(Request('GET', Uri.parse('http://localhost/health'), headers: authHeaders()))).statusCode, 200);
      expect((await tightHandler(Request('GET', Uri.parse('http://localhost/health'), headers: authHeaders()))).statusCode, 200);
      expect((await tightHandler(Request('GET', Uri.parse('http://localhost/health'), headers: authHeaders()))).statusCode, 429);
    } finally {
      tightLimiter.dispose();
    }
  });
}
