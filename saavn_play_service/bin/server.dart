import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:math';

import 'package:saavn_play/saavn_play.dart';
// saavn_play 1.2.0 omits PlaylistEndpoint and LyricsEndpoint from its barrel file
// despite documenting playlists and lyrics support.
// ignore: implementation_imports
import 'package:saavn_play/src/endpoints/lyrics.dart';
// ignore: implementation_imports
import 'package:saavn_play/src/endpoints/playlist.dart';
import 'package:shelf/shelf.dart';
import 'package:shelf/shelf_io.dart' as shelf_io;
import 'package:shelf_router/shelf_router.dart';
import 'package:vybes_saavn_play_service/firebase_auth_verifier.dart';

/// Single Firebase-Authenticated Dart HTTPS Backend wrapping `saavn_play` 1.2.0 for VYBES Music.
///
/// Architecture:
///   VYBES Android App (existing VYBES Firebase Auth RS256 ID Token)
///     -> This Dart HTTPS Service (/saavn_play_service)
///     -> `saavn_play: 1.2.0` upstream catalog endpoints
///
/// Security & Licensing Safeguards:
/// 1. Direct cryptographic RS256 verification of existing VYBES Firebase ID tokens against
///    Google's official X.509 signing certificates (`securetoken@system.gserviceaccount.com`).
///    Zero static shared service tokens and zero duplicate auth systems.
/// 2. Per-UID + per-IP bounded sliding-window rate limiting preventing abuse and memory growth.
/// 3. Bounded TTL in-memory response caching across search, home, artist, album, radio, podcasts, lyrics.
/// 4. Strict input sanitization, security response headers, and sanitized error responses with `requestId`.
/// 5. Explicit Playback Authorization Gate (`SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED=false` by default):
///    Never exposes decrypted/unofficial playback or download URLs unless the operator holds a
///    licensed JioSaavn playback agreement and explicitly enables the flag.
/// 6. Graceful SIGTERM/SIGINT shutdown for Cloud Run / Kubernetes containers.
Future<void> main() async {
  final port = int.tryParse(Platform.environment['PORT'] ?? '8080') ?? 8080;
  final rawProjectId = (Platform.environment['FIREBASE_PROJECT_ID'] ?? '').trim();
  final firebaseProjectId =
      rawProjectId.isNotEmpty ? rawProjectId : 'gen-lang-client-0495321550';
  final trustProxy =
      (Platform.environment['TRUST_PROXY'] ?? 'false').trim().toLowerCase() == 'true';
  final licensedPlaybackEnabled =
      (Platform.environment['SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED'] ?? 'false')
              .trim()
              .toLowerCase() ==
          'true';

  if (firebaseProjectId.isEmpty) {
    stderr.writeln('FATAL: FIREBASE_PROJECT_ID must be configured. Refusing to start fail-open.');
    exit(64);
  }

  final verifier = FirebaseIdTokenVerifier(projectId: firebaseProjectId);
  final bridge = SaavnPlayBridgeService(
    adapter: LiveSaavnPlayAdapter(),
    licensedPlaybackEnabled: licensedPlaybackEnabled,
  );
  final rateLimiter = SlidingWindowRateLimiter(
    maxRequestsPerMinute: 90,
    maxTrackedClients: 5000,
    trustProxy: trustProxy,
  );

  final handler = buildServerHandler(
    bridge: bridge,
    rateLimiter: rateLimiter,
    firebaseVerifier: verifier,
  );

  final server = await shelf_io.serve(handler, InternetAddress.anyIPv4, port);
  server.autoCompress = true;

  stdout.writeln(
    'VYBES Music saavn_play 1.2.0 backend listening on http://${server.address.host}:${server.port} '
    '(firebaseProject=$firebaseProjectId, licensedPlaybackEnabled=$licensedPlaybackEnabled, trustProxy=$trustProxy)',
  );

  Future<void> shutdown(ProcessSignal signal) async {
    stdout.writeln('Received ${signal.name}; draining VYBES saavn_play backend gracefully...');
    rateLimiter.dispose();
    bridge.dispose();
    await server.close(force: false);
    exit(0);
  }

  ProcessSignal.sigterm.watch().listen(shutdown);
  ProcessSignal.sigint.watch().listen(shutdown);
}

/// Builds the complete Shelf middleware + router pipeline (exported for unit/integration testing).
Handler buildServerHandler({
  required SaavnPlayBridgeService bridge,
  required SlidingWindowRateLimiter rateLimiter,
  required FirebaseIdTokenVerifier firebaseVerifier,
  bool enableRequestLogs = true,
}) {
  var pipeline = const Pipeline();
  if (enableRequestLogs) {
    pipeline = pipeline.addMiddleware(logRequests());
  }
  return pipeline
      .addMiddleware(_securityHeadersMiddleware())
      .addMiddleware(_firebaseAuthMiddleware(firebaseVerifier))
      .addMiddleware(rateLimiter.middleware)
      .addHandler(bridge.router.call);
}

/// Statically typed contract around `saavn_play: 1.2.0` endpoints so `dart analyze`
/// verifies every method signature at compile time and tests can substitute fakes cleanly.
abstract class SaavnCatalogAdapter {
  Future<Map<String, dynamic>> getHomeLaunchData();
  Future<List<Map<String, dynamic>>> getFeaturedPlaylists({
    required int page,
    required int limit,
    String? language,
    String? category,
  });
  Future<List<Map<String, dynamic>>> getFeaturedRadioStations();
  Future<String> createFeaturedRadioStation({required String name, required String language});
  Future<List<Map<String, dynamic>>> getRadioStationSongs(String stationId, {required int count});
  Future<List<Map<String, dynamic>>> getTopPodcasts({required int page, required int limit});
  Future<Map<String, dynamic>> getPodcastShowDetails(String token);
  Future<Map<String, dynamic>> searchSongs(String query, {required int page, required int limit});
  Future<Map<String, dynamic>> searchAlbums(String query, {required int page, required int limit});
  Future<Map<String, dynamic>> searchArtists(String query, {required int page, required int limit});
  Future<Map<String, dynamic>> searchPlaylists(String query, {required int page, required int limit});
  Future<Map<String, dynamic>> getSongsDetailsByIds(List<String> songIds);
  Future<Map<String, dynamic>> getAlbumDetailsById(String albumId);
  Future<Map<String, dynamic>> getAlbumDetailsByToken(String token);
  Future<Map<String, dynamic>> getArtistDetailsById(String artistId);
  Future<Map<String, dynamic>> getArtistSongsPage(String artistId, {required int page});
  Future<Map<String, dynamic>> getArtistAlbumsPage(String artistId, {required int page});
  Future<Map<String, dynamic>> getPlaylistDetailsById(String playlistId);
  Future<Map<String, dynamic>> getLyricsBySongId(String songId);
}

/// Production adapter bound strictly to `saavn_play: 1.2.0` concrete classes and method signatures.
class LiveSaavnPlayAdapter implements SaavnCatalogAdapter {
  final SaavnPlayClient _client;
  final FeaturedPlaylistEndpoint _featuredPlaylists;
  final WebapiEndpoint _webapi;
  final PlaylistEndpoint _playlists;
  final LyricsEndpoint _lyrics;

  LiveSaavnPlayAdapter({
    SaavnPlayClient? client,
    FeaturedPlaylistEndpoint? featuredPlaylists,
    WebapiEndpoint? webapi,
    PlaylistEndpoint? playlists,
    LyricsEndpoint? lyrics,
  })  : _client = client ?? SaavnPlayClient(),
        _featuredPlaylists = featuredPlaylists ?? FeaturedPlaylistEndpoint(),
        _webapi = webapi ?? WebapiEndpoint(),
        _playlists = playlists ?? PlaylistEndpoint(),
        _lyrics = lyrics ?? LyricsEndpoint();

  @override
  Future<Map<String, dynamic>> getHomeLaunchData() async {
    try {
      final HomeLaunchData dynamicData = await _client.home.getLaunchDataWithDynamicSections();
      return dynamicData.toJson();
    } catch (_) {
      final HomeLaunchData data = await _client.home.getLaunchData();
      return data.toJson();
    }
  }

  @override
  Future<List<Map<String, dynamic>>> getFeaturedPlaylists({
    required int page,
    required int limit,
    String? language,
    String? category,
  }) async {
    final FeaturedPlaylistsResponse res = await _featuredPlaylists.getFeaturedPlaylists(
      p: page,
      n: limit,
      language: (language != null && language != 'all') ? language : null,
      category: category,
    );
    return res.data.map((item) => item.toJson()).toList();
  }

  @override
  Future<List<Map<String, dynamic>>> getFeaturedRadioStations() async {
    final RadioResponse res = await _client.radio.getFeaturedStations();
    return res.featuredStations.map((station) => station.toJson()).toList();
  }

  @override
  Future<String> createFeaturedRadioStation({
    required String name,
    required String language,
  }) async {
    final CreatedRadioStation created = await _client.radio.createFeaturedStation(
      name: name,
      language: language,
    );
    return created.stationId;
  }

  @override
  Future<List<Map<String, dynamic>>> getRadioStationSongs(
    String stationId, {
    required int count,
  }) async {
    final RadioStationSongsResponse res = await _client.radio.getStationSongs(
      stationId: stationId,
      count: count,
    );
    return res.songs.map((song) => song.toJson()).toList();
  }

  @override
  Future<List<Map<String, dynamic>>> getTopPodcasts({
    required int page,
    required int limit,
  }) async {
    final PodcastShowsResponse res = await _client.podcasts.getTopShows(
      page: page,
      n: limit,
    );
    return res.shows.map((show) => show.toJson()).toList();
  }

  @override
  Future<Map<String, dynamic>> getPodcastShowDetails(String token) async {
    final ShowResponse res = await _webapi.getShow(token: token);
    return res.toJson();
  }

  @override
  Future<Map<String, dynamic>> searchSongs(
    String query, {
    required int page,
    required int limit,
  }) {
    return _client.search.songs(query, page: page, limit: limit);
  }

  @override
  Future<Map<String, dynamic>> searchAlbums(
    String query, {
    required int page,
    required int limit,
  }) {
    return _client.search.albums(query, page: page, limit: limit);
  }

  @override
  Future<Map<String, dynamic>> searchArtists(
    String query, {
    required int page,
    required int limit,
  }) {
    return _client.search.artists(query, page: page, limit: limit);
  }

  @override
  Future<Map<String, dynamic>> searchPlaylists(
    String query, {
    required int page,
    required int limit,
  }) {
    return _client.search.playlists(query, page: page, limit: limit);
  }

  @override
  Future<Map<String, dynamic>> getSongsDetailsByIds(List<String> songIds) {
    return _client.songs.detailsById(songIds);
  }

  @override
  Future<Map<String, dynamic>> getAlbumDetailsById(String albumId) {
    return _client.albums.detailsById(albumId);
  }

  @override
  Future<Map<String, dynamic>> getAlbumDetailsByToken(String token) {
    return _client.albums.detailsByToken(token);
  }

  @override
  Future<Map<String, dynamic>> getArtistDetailsById(String artistId) {
    return _client.artists.detailsById(artistId);
  }

  @override
  Future<Map<String, dynamic>> getArtistSongsPage(String artistId, {required int page}) {
    return _client.artists.artistSongs(artistId, page: page);
  }

  @override
  Future<Map<String, dynamic>> getArtistAlbumsPage(String artistId, {required int page}) {
    return _client.artists.artistAlbums(artistId, page: page);
  }

  @override
  Future<Map<String, dynamic>> getPlaylistDetailsById(String playlistId) {
    return _playlists.detailsById(playlistId);
  }

  @override
  Future<Map<String, dynamic>> getLyricsBySongId(String songId) async {
    try {
      final LyricsResponse res = await _lyrics.get(songId);
      return res.toJson();
    } catch (e) {
      if (e.toString().toLowerCase().contains('lyrics not found')) {
        return <String, dynamic>{'lyrics': '', 'copyright': '', 'snippet': ''};
      }
      rethrow;
    }
  }
}

Middleware _securityHeadersMiddleware() {
  return (Handler innerHandler) {
    return (Request request) async {
      final response = await innerHandler(request);
      return response.change(headers: {
        'x-content-type-options': 'nosniff',
        'x-frame-options': 'DENY',
        'referrer-policy': 'no-referrer',
        'cache-control': 'no-store',
        'strict-transport-security': 'max-age=31536000; includeSubDomains',
      });
    };
  };
}

Middleware _firebaseAuthMiddleware(FirebaseIdTokenVerifier verifier) {
  return (Handler innerHandler) {
    return (Request request) async {
      // Lightweight container liveness probe only; exposes zero catalog data or upstream calls.
      if (request.url.path == 'livez') {
        return innerHandler(request);
      }

      final authHeader = (request.headers['authorization'] ?? '').trim();
      final bearerMatch = RegExp(r'^Bearer\s+(.+)$', caseSensitive: false).firstMatch(authHeader);
      if (bearerMatch == null) {
        stderr.writeln('[auth] Rejected request to /${request.url.path}: code=missing_bearer_header');
        return _jsonResponse(
          {
            'error': 'Authentication required. Provide a valid VYBES Firebase ID token.',
            'code': 'missing_bearer_header',
          },
          statusCode: 401,
          extraHeaders: const {
            'www-authenticate': 'Bearer realm="vybes-saavn-play", error="invalid_request"',
          },
        );
      }

      final token = bearerMatch.group(1)!.trim();
      final result = await verifier.verifyIdTokenDetailed(token);
      final verified = result.user;
      if (verified == null) {
        final code = result.failureCode ?? 'invalid_token';
        stderr.writeln('[auth] Rejected token on /${request.url.path}: code=$code');
        return _jsonResponse(
          {
            'error': 'Invalid or expired VYBES Firebase ID token.',
            'code': code,
          },
          statusCode: 401,
          extraHeaders: const {
            'www-authenticate': 'Bearer realm="vybes-saavn-play", error="invalid_token"',
          },
        );
      }

      final authedRequest = request.change(context: {
        'vybes.uid': verified.uid,
        'vybes.email': verified.email,
      });
      return innerHandler(authedRequest);
    };
  };
}

class SlidingWindowRateLimiter {
  final int maxRequestsPerMinute;
  final int maxTrackedClients;
  final bool trustProxy;
  final Map<String, List<int>> _buckets = <String, List<int>>{};
  late final Timer _cleanupTimer;

  SlidingWindowRateLimiter({
    required this.maxRequestsPerMinute,
    required this.maxTrackedClients,
    required this.trustProxy,
  }) {
    _cleanupTimer = Timer.periodic(const Duration(minutes: 1), (_) => _prune());
  }

  String _extractClientKey(Request request) {
    final uid = request.context['vybes.uid'];
    if (uid is String && uid.isNotEmpty) {
      return 'uid:$uid';
    }
    if (trustProxy) {
      final xff = request.headers['x-forwarded-for'] ?? '';
      final parts = xff.split(',').map((s) => s.trim()).where((s) => s.isNotEmpty).toList();
      if (parts.isNotEmpty) {
        return 'ip:${parts.last}';
      }
    }
    final connInfo = request.context['shelf.io.connection_info'];
    if (connInfo is HttpConnectionInfo) {
      return 'ip:${connInfo.remoteAddress.address}';
    }
    return 'ip:unknown';
  }

  Middleware get middleware {
    return (Handler innerHandler) {
      return (Request request) async {
        if (request.url.path == 'livez') {
          return innerHandler(request);
        }
        final key = _extractClientKey(request);
        final now = DateTime.now().millisecondsSinceEpoch;
        if (!_buckets.containsKey(key) && _buckets.length >= maxTrackedClients) {
          _prune();
          if (_buckets.length >= maxTrackedClients) {
            _buckets.remove(_buckets.keys.first);
          }
        }
        final hits = _buckets.putIfAbsent(key, () => <int>[]);
        hits.removeWhere((ts) => now - ts >= 60000);
        if (hits.length >= maxRequestsPerMinute) {
          return _jsonResponse(
            {'error': 'Rate limit exceeded. Retry shortly.'},
            statusCode: 429,
            extraHeaders: {'retry-after': '15'},
          );
        }
        hits.add(now);
        return innerHandler(request);
      };
    };
  }

  void _prune() {
    final cutoff = DateTime.now().millisecondsSinceEpoch - 60000;
    _buckets.removeWhere((_, list) {
      list.removeWhere((ts) => ts < cutoff);
      return list.isEmpty;
    });
  }

  void dispose() {
    _cleanupTimer.cancel();
    _buckets.clear();
  }
}

Response _jsonResponse(
  Object body, {
  int statusCode = 200,
  Map<String, String> extraHeaders = const {},
}) {
  return Response(
    statusCode,
    body: jsonEncode(body),
    headers: {
      'content-type': 'application/json; charset=utf-8',
      'cache-control': 'no-store',
      ...extraHeaders,
    },
  );
}

class _CacheEntry {
  final Object data;
  final int expiresAtMs;
  _CacheEntry(this.data, this.expiresAtMs);
}

class SaavnPlayBridgeService {
  final SaavnCatalogAdapter adapter;
  final bool licensedPlaybackEnabled;
  final int maxCacheEntries;
  final Map<String, _CacheEntry> _cache = <String, _CacheEntry>{};
  final Random _rng = Random.secure();
  late final Timer _cacheSweepTimer;

  SaavnPlayBridgeService({
    required this.adapter,
    required this.licensedPlaybackEnabled,
    this.maxCacheEntries = 500,
  }) {
    _cacheSweepTimer = Timer.periodic(const Duration(minutes: 2), (_) => _evictExpiredCache());
  }

  void dispose() {
    _cacheSweepTimer.cancel();
    _cache.clear();
  }

  Router get router {
    final r = Router(
      notFoundHandler: (Request req) =>
          _jsonResponse({'error': 'Endpoint not found'}, statusCode: 404),
    );

    r.get('/livez', _handleLivez);
    r.get('/health', _handleHealth);
    r.get('/v1/home', _handleHome);
    r.get('/v1/featured-playlists', _handleFeaturedPlaylists);
    r.get('/v1/radio', _handleRadioStations);
    r.post('/v1/radio/create', _handleCreateRadioStation);
    r.get('/v1/radio/<id>/songs', _handleRadioStationSongs);
    r.get('/v1/podcasts', _handlePodcasts);
    r.get('/v1/podcasts/<token>', _handlePodcastShowDetails);
    r.get('/v1/search/songs', _handleSearchSongs);
    r.get('/v1/search/albums', _handleSearchAlbums);
    r.get('/v1/search/artists', _handleSearchArtists);
    r.get('/v1/search/playlists', _handleSearchPlaylists);
    r.get('/v1/songs', _handleSongsBatch);
    r.get('/v1/songs/<id>', _handleSongDetails);
    r.get('/v1/albums/by-token/<token>', _handleAlbumDetailsByToken);
    r.get('/v1/albums/<id>', _handleAlbumDetails);
    r.get('/v1/artists/<id>/songs', _handleArtistSongsPage);
    r.get('/v1/artists/<id>/albums', _handleArtistAlbumsPage);
    r.get('/v1/artists/<id>', _handleArtistDetails);
    r.get('/v1/playlists/<id>', _handlePlaylistDetails);
    r.get('/v1/lyrics/<id>', _handleLyrics);

    return r;
  }

  Future<Response> _handleLivez(Request request) async {
    return _jsonResponse({'status': 'ok'});
  }

  Future<Response> _handleHealth(Request request) async {
    final uid = request.context['vybes.uid'] as String? ?? '';
    return _jsonResponse({
      'status': 'ok',
      'package': 'saavn_play',
      'version': '1.2.0',
      'authMode': 'firebase_id_token_rs256',
      'authenticatedUid': uid,
      'licensedPlaybackEnabled': licensedPlaybackEnabled,
      'notice': licensedPlaybackEnabled
          ? 'Operator attested licensed playback agreement.'
          : 'Catalog discovery, search, albums, artists, radio, podcasts, and lyrics active via Firebase Auth. '
              'Direct audio playback requires a licensed JioSaavn agreement.',
    });
  }

  Future<Response> _handleHome(Request request) async {
    final lang = _sanitizeLang(request.url.queryParameters['lang']);
    return _cachedJson('home:$lang', const Duration(minutes: 5), () async {
      final map = await adapter.getHomeLaunchData();

      final trendingRaw = _extractList(map, ['new_trending', 'trending', 'songs']);
      final trendingSongs = trendingRaw
          .map(_normalizeSong)
          .whereType<Map<String, dynamic>>()
          .toList();

      final popularSongsRaw = _extractList(map, ['popular_songs', 'top_songs', 'city_mod']);
      final popularSongs = popularSongsRaw
          .map(_normalizeSong)
          .whereType<Map<String, dynamic>>()
          .toList();

      final newAlbumsRaw = _extractList(map, ['new_albums', 'albums']);
      final newReleases = newAlbumsRaw
          .map(_normalizeAlbum)
          .whereType<Map<String, dynamic>>()
          .toList();

      final chartsRaw = _extractList(map, ['charts', 'top_charts']);
      final charts = chartsRaw
          .map(_normalizePlaylist)
          .whereType<Map<String, dynamic>>()
          .toList();

      final featuredPlaylists =
          _extractList(map, ['top_playlists', 'featured_playlists', 'playlists'])
              .map(_normalizePlaylist)
              .whereType<Map<String, dynamic>>()
              .toList();

      final popularArtists = _extractList(map, ['artist_recos', 'top_artists', 'artists'])
          .map(_normalizeArtist)
          .whereType<Map<String, dynamic>>()
          .toList();

      var radios = _extractList(map, ['radio', 'featured_stations'])
          .map(_normalizeRadio)
          .whereType<Map<String, dynamic>>()
          .toList();
      if (radios.isEmpty) {
        try {
          final fetched = await adapter.getFeaturedRadioStations();
          radios = fetched.map(_normalizeRadio).whereType<Map<String, dynamic>>().toList();
        } catch (_) {}
      }

      var podcasts = _extractList(map, ['podcasts', 'top_shows'])
          .map(_normalizePodcast)
          .whereType<Map<String, dynamic>>()
          .toList();
      if (podcasts.isEmpty) {
        try {
          final fetched = await adapter.getTopPodcasts(page: 1, limit: 12);
          podcasts = fetched.map(_normalizePodcast).whereType<Map<String, dynamic>>().toList();
        } catch (_) {}
      }

      return {
        'language': lang,
        'trendingSongs': trendingSongs,
        'popularSongs': popularSongs.isNotEmpty ? popularSongs : trendingSongs.skip(4).take(12).toList(),
        'newReleases': newReleases,
        'charts': charts,
        'featuredPlaylists': featuredPlaylists,
        'recommendedAlbums': newReleases,
        'popularArtists': popularArtists,
        'radioStations': radios,
        'podcasts': podcasts,
        'licensedPlaybackEnabled': licensedPlaybackEnabled,
      };
    });
  }

  Future<Response> _handleFeaturedPlaylists(Request request) async {
    final page = _parsePositiveInt(request.url.queryParameters['page'], 1, 1, 20);
    final limit = _parsePositiveInt(request.url.queryParameters['limit'], 20, 1, 50);
    final lang = _sanitizeLang(request.url.queryParameters['lang']);
    final category = _sanitizeOptionalSlug(request.url.queryParameters['category']);
    return _cachedJson(
      'featured_pl:$page:$limit:$lang:${category ?? ''}',
      const Duration(minutes: 5),
      () async {
        final raw = await adapter.getFeaturedPlaylists(
          page: page,
          limit: limit,
          language: lang,
          category: category,
        );
        final list = raw.map(_normalizePlaylist).whereType<Map<String, dynamic>>().toList();
        return {'page': page, 'limit': limit, 'language': lang, 'playlists': list};
      },
    );
  }

  Future<Response> _handleRadioStations(Request request) async {
    return _cachedJson('radio:featured', const Duration(minutes: 5), () async {
      final raw = await adapter.getFeaturedRadioStations();
      final stations = raw.map(_normalizeRadio).whereType<Map<String, dynamic>>().toList();
      return {'stations': stations};
    });
  }

  Future<Response> _handleCreateRadioStation(Request request) async {
    final reqId = _nextRequestId();
    try {
      final rawBody = await request.readAsString();
      if (rawBody.length > 2048) {
        return _jsonResponse({'error': 'Payload too large'}, statusCode: 413);
      }
      final parsed = rawBody.trim().isEmpty ? <String, dynamic>{} : jsonDecode(rawBody);
      if (parsed is! Map) {
        return _jsonResponse({'error': 'Invalid JSON payload'}, statusCode: 400);
      }
      final name = (parsed['name'] ?? '').toString().trim();
      final language = _sanitizeLang(parsed['language']?.toString());
      if (name.length < 2 || name.length > 80) {
        return _jsonResponse(
          {'error': 'Station name must be between 2 and 80 characters'},
          statusCode: 400,
        );
      }
      final safeLang = language == 'all' ? 'hindi' : language;
      final stationId = await adapter
          .createFeaturedRadioStation(name: name, language: safeLang)
          .timeout(const Duration(seconds: 10));
      if (stationId.trim().isEmpty) {
        return _jsonResponse({'error': 'Unable to create radio station', 'requestId': reqId},
            statusCode: 502);
      }
      final rawSongs = await adapter
          .getRadioStationSongs(stationId, count: 15)
          .timeout(const Duration(seconds: 10));
      final songs = rawSongs.map(_normalizeSong).whereType<Map<String, dynamic>>().toList();
      return _jsonResponse({
        'station': {
          'id': _sanitizeId(stationId),
          'name': name,
          'subtitle': '${safeLang[0].toUpperCase()}${safeLang.substring(1)} Radio',
          'artworkUrl': songs.isNotEmpty ? (songs.first['artworkUrl'] ?? '') : '',
          'language': safeLang,
        },
        'songs': songs,
      });
    } on FormatException {
      return _jsonResponse({'error': 'Malformed JSON payload'}, statusCode: 400);
    } on TimeoutException {
      stderr.writeln('[$reqId] Upstream timeout creating radio station');
      return _jsonResponse({'error': 'Upstream radio service timed out', 'requestId': reqId},
          statusCode: 504);
    } catch (e, st) {
      stderr.writeln('[$reqId] Error creating radio station: $e\n$st');
      return _jsonResponse(
        {'error': 'Upstream radio service temporarily unavailable', 'requestId': reqId},
        statusCode: 502,
      );
    }
  }

  Future<Response> _handleRadioStationSongs(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid radio station ID'}, statusCode: 400);
    }
    final count = _parsePositiveInt(request.url.queryParameters['limit'], 20, 1, 40);
    return _cachedJson(
      'radio_songs:$cleanId:$count',
      const Duration(minutes: 3),
      () async {
        final raw = await adapter.getRadioStationSongs(cleanId, count: count);
        final songs = raw.map(_normalizeSong).whereType<Map<String, dynamic>>().toList();
        return {'stationId': cleanId, 'songs': songs};
      },
    );
  }

  Future<Response> _handlePodcasts(Request request) async {
    final page = _parsePositiveInt(request.url.queryParameters['page'], 1, 1, 20);
    final limit = _parsePositiveInt(request.url.queryParameters['limit'], 20, 1, 40);
    return _cachedJson('podcasts:$page:$limit', const Duration(minutes: 10), () async {
      final raw = await adapter.getTopPodcasts(page: page, limit: limit);
      final shows = raw.map(_normalizePodcast).whereType<Map<String, dynamic>>().toList();
      return {'page': page, 'limit': limit, 'podcasts': shows};
    });
  }

  Future<Response> _handlePodcastShowDetails(Request request, String token) async {
    final cleanToken = _sanitizeId(token);
    if (cleanToken.isEmpty) {
      return _jsonResponse({'error': 'Invalid podcast token'}, statusCode: 400);
    }
    return _cachedJson('podcast_show:$cleanToken', const Duration(minutes: 10), () async {
      final raw = await adapter.getPodcastShowDetails(cleanToken);
      final detailsMap = _toMap(raw['show_details'] ?? raw);
      final show = _normalizePodcast(detailsMap);
      final episodesRaw = _extractList(raw, ['episodes', 'list']);
      final episodes = episodesRaw
          .map(_normalizeSong)
          .whereType<Map<String, dynamic>>()
          .toList();
      if (show == null && episodes.isEmpty) return null;
      return {
        'podcast': show ??
            {
              'id': cleanToken,
              'title': _unescapeHtml((detailsMap['title'] ?? 'Podcast Show').toString()),
              'publisher': _unescapeHtml((detailsMap['subtitle'] ?? '').toString()),
              'artworkUrl': _extractBestImage(detailsMap['image']),
              'language': (detailsMap['language'] ?? '').toString(),
              'token': cleanToken,
            },
        'description': _unescapeHtml((detailsMap['description'] ?? '').toString().trim()),
        'episodes': episodes,
      };
    });
  }

  Future<Response> _handleSearchSongs(Request request) async {
    final q = (request.url.queryParameters['q'] ?? '').trim();
    if (q.length < 2 || q.length > 120) {
      return _jsonResponse({'error': 'Query must be between 2 and 120 characters'}, statusCode: 400);
    }
    final page = _parsePositiveInt(request.url.queryParameters['page'], 1, 1, 20);
    final limit = _parsePositiveInt(request.url.queryParameters['limit'], 20, 1, 50);
    final lang = _sanitizeLang(request.url.queryParameters['lang']);

    return _cachedJson(
      'search_songs:$q:$page:$limit:$lang',
      const Duration(minutes: 2),
      () async {
        final res = await adapter.searchSongs(q, page: page, limit: limit);
        final songs = _extractCollectionItems(res)
            .map(_normalizeSong)
            .whereType<Map<String, dynamic>>()
            .where((s) =>
                lang == 'all' ||
                (s['language'] as String? ?? '').toLowerCase().contains(lang))
            .toList();
        return {
          'query': q,
          'page': page,
          'limit': limit,
          'total': _extractTotal(res, songs.length),
          'songs': songs,
        };
      },
    );
  }

  Future<Response> _handleSearchAlbums(Request request) async {
    final q = (request.url.queryParameters['q'] ?? '').trim();
    if (q.length < 2 || q.length > 120) {
      return _jsonResponse({'error': 'Query must be between 2 and 120 characters'}, statusCode: 400);
    }
    final page = _parsePositiveInt(request.url.queryParameters['page'], 1, 1, 20);
    final limit = _parsePositiveInt(request.url.queryParameters['limit'], 15, 1, 40);
    return _cachedJson(
      'search_albums:$q:$page:$limit',
      const Duration(minutes: 3),
      () async {
        final res = await adapter.searchAlbums(q, page: page, limit: limit);
        final albums = _extractCollectionItems(res)
            .map(_normalizeAlbum)
            .whereType<Map<String, dynamic>>()
            .toList();
        return {'query': q, 'page': page, 'limit': limit, 'albums': albums};
      },
    );
  }

  Future<Response> _handleSearchArtists(Request request) async {
    final q = (request.url.queryParameters['q'] ?? '').trim();
    if (q.length < 2 || q.length > 120) {
      return _jsonResponse({'error': 'Query must be between 2 and 120 characters'}, statusCode: 400);
    }
    final page = _parsePositiveInt(request.url.queryParameters['page'], 1, 1, 20);
    final limit = _parsePositiveInt(request.url.queryParameters['limit'], 15, 1, 40);
    return _cachedJson(
      'search_artists:$q:$page:$limit',
      const Duration(minutes: 3),
      () async {
        final res = await adapter.searchArtists(q, page: page, limit: limit);
        final artists = _extractCollectionItems(res)
            .map(_normalizeArtist)
            .whereType<Map<String, dynamic>>()
            .toList();
        return {'query': q, 'page': page, 'limit': limit, 'artists': artists};
      },
    );
  }

  Future<Response> _handleSearchPlaylists(Request request) async {
    final q = (request.url.queryParameters['q'] ?? '').trim();
    if (q.length < 2 || q.length > 120) {
      return _jsonResponse({'error': 'Query must be between 2 and 120 characters'}, statusCode: 400);
    }
    final page = _parsePositiveInt(request.url.queryParameters['page'], 1, 1, 20);
    final limit = _parsePositiveInt(request.url.queryParameters['limit'], 15, 1, 40);
    return _cachedJson(
      'search_playlists:$q:$page:$limit',
      const Duration(minutes: 3),
      () async {
        final res = await adapter.searchPlaylists(q, page: page, limit: limit);
        final playlists = _extractCollectionItems(res)
            .map(_normalizePlaylist)
            .whereType<Map<String, dynamic>>()
            .toList();
        return {'query': q, 'page': page, 'limit': limit, 'playlists': playlists};
      },
    );
  }

  Future<Response> _handleSongsBatch(Request request) async {
    final rawIds = (request.url.queryParameters['ids'] ?? '')
        .split(',')
        .map(_sanitizeId)
        .where((id) => id.isNotEmpty)
        .toSet()
        .take(25)
        .toList();
    if (rawIds.isEmpty) {
      return _jsonResponse({'error': 'Provide 1 to 25 comma-separated song IDs via ?ids='},
          statusCode: 400);
    }
    final cacheKey = 'songs_batch:${rawIds.join(',')}';
    return _cachedJson(cacheKey, const Duration(minutes: 5), () async {
      final raw = await adapter.getSongsDetailsByIds(rawIds);
      final normalized = <Map<String, dynamic>>[];
      final items = _extractCollectionItems(raw);
      if (items.isNotEmpty) {
        for (final item in items) {
          final song = _normalizeSong(item);
          if (song != null) normalized.add(song);
        }
      } else {
        for (final id in rawIds) {
          final entry = raw[id];
          if (entry is Map) {
            final song = _normalizeSong(entry);
            if (song != null) normalized.add(song);
          }
        }
      }
      return {'songs': normalized};
    });
  }

  Future<Response> _handleSongDetails(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid song ID'}, statusCode: 400);
    }
    return _cachedJson('song:$cleanId', const Duration(minutes: 5), () async {
      final raw = await adapter.getSongsDetailsByIds([cleanId]);
      final items = _extractCollectionItems(raw);
      final dynamic songObj = items.isNotEmpty
          ? items.first
          : (raw[cleanId] is Map ? raw[cleanId] : raw);
      final normalized = _normalizeSong(songObj);
      if (normalized == null) {
        return null;
      }
      return {'song': normalized};
    });
  }

  Future<Response> _handleAlbumDetails(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid album ID'}, statusCode: 400);
    }
    return _cachedJson('album:$cleanId', const Duration(minutes: 10), () async {
      final map = await adapter.getAlbumDetailsById(cleanId);
      return _buildAlbumPayload(map);
    });
  }

  Future<Response> _handleAlbumDetailsByToken(Request request, String token) async {
    final cleanToken = _sanitizeId(token);
    if (cleanToken.isEmpty) {
      return _jsonResponse({'error': 'Invalid album token'}, statusCode: 400);
    }
    return _cachedJson('album_tok:$cleanToken', const Duration(minutes: 10), () async {
      final map = await adapter.getAlbumDetailsByToken(cleanToken);
      return _buildAlbumPayload(map);
    });
  }

  Map<String, dynamic>? _buildAlbumPayload(Map<String, dynamic> map) {
    final album = _normalizeAlbum(map);
    if (album == null) return null;
    final songs = _extractList(map, ['songs', 'list'])
        .map(_normalizeSong)
        .whereType<Map<String, dynamic>>()
        .toList();
    return {
      'album': album,
      'songs': songs,
    };
  }

  Future<Response> _handleArtistDetails(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid artist ID'}, statusCode: 400);
    }
    return _cachedJson('artist:$cleanId', const Duration(minutes: 10), () async {
      final map = await adapter.getArtistDetailsById(cleanId);
      final artist = _normalizeArtist(map);
      if (artist == null) return null;
      final topSongs = _extractList(map, ['topSongs', 'top_songs', 'songs'])
          .map(_normalizeSong)
          .whereType<Map<String, dynamic>>()
          .toList();
      final topAlbums = _extractList(map, ['topAlbums', 'top_albums', 'albums'])
          .map(_normalizeAlbum)
          .whereType<Map<String, dynamic>>()
          .toList();
      final latestReleases = _extractList(map, ['latest_release', 'latestReleases', 'singles'])
          .map(_normalizeAlbum)
          .whereType<Map<String, dynamic>>()
          .toList();
      return {
        'artist': artist,
        'topSongs': topSongs,
        'albums': topAlbums,
        'latestReleases': latestReleases,
      };
    });
  }

  Future<Response> _handleArtistSongsPage(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid artist ID'}, statusCode: 400);
    }
    final page = _parsePositiveInt(request.url.queryParameters['page'], 0, 0, 20);
    return _cachedJson('artist_songs:$cleanId:$page', const Duration(minutes: 5), () async {
      final map = await adapter.getArtistSongsPage(cleanId, page: page);
      final songs = _extractList(map, ['topSongs', 'songs', 'results', 'list'])
          .map(_normalizeSong)
          .whereType<Map<String, dynamic>>()
          .toList();
      return {'artistId': cleanId, 'page': page, 'songs': songs};
    });
  }

  Future<Response> _handleArtistAlbumsPage(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid artist ID'}, statusCode: 400);
    }
    final page = _parsePositiveInt(request.url.queryParameters['page'], 0, 0, 20);
    return _cachedJson('artist_albums:$cleanId:$page', const Duration(minutes: 5), () async {
      final map = await adapter.getArtistAlbumsPage(cleanId, page: page);
      final albums = _extractList(map, ['topAlbums', 'albums', 'results', 'list'])
          .map(_normalizeAlbum)
          .whereType<Map<String, dynamic>>()
          .toList();
      return {'artistId': cleanId, 'page': page, 'albums': albums};
    });
  }

  Future<Response> _handlePlaylistDetails(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid playlist ID'}, statusCode: 400);
    }
    return _cachedJson('playlist:$cleanId', const Duration(minutes: 5), () async {
      final map = await adapter.getPlaylistDetailsById(cleanId);
      final playlist = _normalizePlaylist(map);
      if (playlist == null) return null;
      final songs = _extractList(map, ['songs', 'list'])
          .map(_normalizeSong)
          .whereType<Map<String, dynamic>>()
          .toList();
      return {
        'playlist': playlist,
        'songs': songs,
      };
    });
  }

  Future<Response> _handleLyrics(Request request, String id) async {
    final cleanId = _sanitizeId(id);
    if (cleanId.isEmpty) {
      return _jsonResponse({'error': 'Invalid song ID'}, statusCode: 400);
    }
    return _cachedJson('lyrics:$cleanId', const Duration(minutes: 30), () async {
      final map = await adapter.getLyricsBySongId(cleanId);
      final rawText = (map['lyrics'] ?? '').toString().trim();
      final plainText = rawText
          .replaceAll(RegExp(r'<br\s*/?>', caseSensitive: false), '\n')
          .replaceAll(RegExp(r'<[^>]+>'), '')
          .trim();
      return {
        'trackId': cleanId,
        'available': plainText.isNotEmpty,
        'plainLyrics': plainText,
        'syncedLyrics': (map['syncedLyrics'] ?? '').toString().trim(),
        'copyright': (map['lyricsCopyright'] ?? map['copyright'] ?? '').toString().trim(),
        'snippet': (map['snippet'] ?? '').toString().trim(),
        'attribution': 'Lyrics via saavn_play 1.2.0 (JioSaavn metadata)',
      };
    });
  }

  Future<Response> _cachedJson(
    String cacheKey,
    Duration ttl,
    Future<Map<String, dynamic>?> Function() producer,
  ) async {
    final now = DateTime.now().millisecondsSinceEpoch;
    final cached = _cache[cacheKey];
    if (cached != null && cached.expiresAtMs > now) {
      return _jsonResponse(cached.data, extraHeaders: {'x-vybes-cache': 'HIT'});
    }
    final reqId = _nextRequestId();
    try {
      final result = await producer().timeout(const Duration(seconds: 12));
      if (result == null) {
        return _jsonResponse({'error': 'Resource not found', 'requestId': reqId}, statusCode: 404);
      }
      _putCache(cacheKey, result, now + ttl.inMilliseconds);
      return _jsonResponse(result, extraHeaders: {'x-vybes-cache': 'MISS'});
    } on TimeoutException {
      stderr.writeln('[$reqId] Upstream timeout for $cacheKey');
      return _jsonResponse(
        {'error': 'Upstream music catalog timed out', 'requestId': reqId},
        statusCode: 504,
      );
    } catch (e, st) {
      stderr.writeln('[$reqId] Upstream error for $cacheKey: $e\n$st');
      return _jsonResponse(
        {'error': 'Upstream music catalog temporarily unavailable', 'requestId': reqId},
        statusCode: 502,
      );
    }
  }

  void _putCache(String key, Map<String, dynamic> value, int expiresAtMs) {
    if (_cache.length >= maxCacheEntries) {
      _evictExpiredCache();
      if (_cache.length >= maxCacheEntries) {
        _cache.remove(_cache.keys.first);
      }
    }
    _cache[key] = _CacheEntry(value, expiresAtMs);
  }

  void _evictExpiredCache() {
    final now = DateTime.now().millisecondsSinceEpoch;
    _cache.removeWhere((_, entry) => entry.expiresAtMs <= now);
  }

  String _nextRequestId() {
    final n = _rng.nextInt(0x7fffffff);
    return 'sp-${n.toRadixString(16).padLeft(8, '0')}';
  }

  Map<String, dynamic>? _normalizeSong(dynamic raw) {
    final map = _toMap(raw);
    final moreInfo = _toMap(map['more_info']);
    final id = (map['id'] ?? '').toString().trim();
    final title =
        _unescapeHtml((map['name'] ?? map['title'] ?? map['song'] ?? '').toString().trim());
    if (id.isEmpty || title.isEmpty) return null;

    final durationSec =
        int.tryParse((map['duration'] ?? moreInfo['duration'] ?? '0').toString()) ?? 0;
    final albumMap = _toMap(map['album']);
    final artwork = _extractBestImage(map['image']);

    // Extract catalog bitrate metadata (e.g., "96kbps", "160kbps", "320kbps") without leaking URLs.
    final availableQualities = <String>[];
    final qualityUrls = <String, String>{};
    var primaryStreamUrl = '';
    final dlList = map['downloadUrl'] ?? map['download_url'];
    if (dlList is List) {
      for (final entry in dlList) {
        final eMap = _toMap(entry);
        final quality = (eMap['quality'] ?? '').toString().trim();
        if (quality.isNotEmpty && !availableQualities.contains(quality)) {
          availableQualities.add(quality);
        }
        if (licensedPlaybackEnabled) {
          final link = (eMap['url'] ?? eMap['link'] ?? '').toString().trim();
          if (link.startsWith('https://')) {
            if (quality.isNotEmpty) qualityUrls[quality] = link;
            primaryStreamUrl = link;
          }
        }
      }
    } else if (licensedPlaybackEnabled && dlList is String && dlList.startsWith('https://')) {
      primaryStreamUrl = dlList;
    }

    if (availableQualities.isEmpty && (map['320kbps'] == true || map['320kbps'] == 'true' || moreInfo['320kbps'] == 'true')) {
      availableQualities.addAll(const ['96kbps', '160kbps', '320kbps']);
    }

    final explicitRaw = map['explicitContent'] ?? map['explicit_content'];
    final hasLyricsRaw = map['hasLyrics'] ?? map['has_lyrics'] ?? moreInfo['has_lyrics'];

    return {
      'id': id,
      'title': title,
      'artistName': _extractArtistNames(map, moreInfo),
      'albumId':
          (albumMap['id'] ?? map['albumId'] ?? map['albumid'] ?? moreInfo['album_id'] ?? '')
              .toString()
              .trim(),
      'albumTitle': _unescapeHtml(
        (albumMap['name'] ??
                map['albumTitle'] ??
                moreInfo['album'] ??
                (map['album'] is String ? map['album'] : '') ??
                '')
            .toString()
            .trim(),
      ),
      'artworkUrl': artwork,
      'durationMs': durationSec * 1000,
      'language': (map['language'] ?? '').toString().trim(),
      'releaseDate':
          (map['releaseDate'] ?? map['release_date'] ?? moreInfo['release_date'] ?? map['year'] ?? '')
              .toString()
              .trim(),
      'explicit': explicitRaw == true ||
          explicitRaw == 1 ||
          explicitRaw == '1' ||
          explicitRaw == 'true',
      'hasLyrics': hasLyricsRaw == true || hasLyricsRaw == 'true',
      'copyright': _unescapeHtml(
        (map['copyright'] ??
                map['copyright_text'] ??
                moreInfo['copyright_text'] ??
                map['label'] ??
                moreInfo['label'] ??
                '')
            .toString()
            .trim(),
      ),
      'availableQualities': availableQualities,
      'playbackAuthorized': licensedPlaybackEnabled && primaryStreamUrl.isNotEmpty,
      'streamUrl': licensedPlaybackEnabled ? primaryStreamUrl : '',
      'qualityUrls': licensedPlaybackEnabled ? qualityUrls : <String, String>{},
      'unavailabilityReason': licensedPlaybackEnabled
          ? (primaryStreamUrl.isEmpty ? 'No authorized stream returned' : '')
          : 'Catalog metadata via saavn_play 1.2.0 — licensed JioSaavn playback agreement required for audio streaming.',
    };
  }

  Map<String, dynamic>? _normalizeAlbum(dynamic raw) {
    final map = _toMap(raw);
    final moreInfo = _toMap(map['more_info']);
    final id = (map['id'] ?? map['albumid'] ?? '').toString().trim();
    final title = _unescapeHtml((map['name'] ?? map['title'] ?? '').toString().trim());
    if (id.isEmpty || title.isEmpty) return null;
    final permaUrl = (map['perma_url'] ?? map['url'] ?? '').toString().trim();
    return {
      'id': id,
      'title': title,
      'artistName': _extractArtistNames(map, moreInfo),
      'artworkUrl': _extractBestImage(map['image']),
      'releaseDate':
          (map['year'] ?? map['releaseDate'] ?? moreInfo['release_date'] ?? '').toString().trim(),
      'language': (map['language'] ?? '').toString().trim(),
      'songCount': int.tryParse((map['songCount'] ?? moreInfo['song_count'] ?? '0').toString()) ?? 0,
      'token': _extractPermaToken(permaUrl),
    };
  }

  Map<String, dynamic>? _normalizeArtist(dynamic raw) {
    final map = _toMap(raw);
    final id = (map['id'] ?? map['artistId'] ?? '').toString().trim();
    final name = _unescapeHtml((map['name'] ?? map['title'] ?? '').toString().trim());
    if (id.isEmpty || name.isEmpty) return null;
    return {
      'id': id,
      'name': name,
      'avatarUrl': _extractBestImage(map['image']),
      'bio': _unescapeHtml(
        (map['bio'] is String
                ? map['bio']
                : (map['description'] ?? map['dominantType'] ?? ''))
            .toString()
            .trim(),
      ),
      'verified': map['isVerified'] == true,
      'followersCount':
          int.tryParse((map['followerCount'] ?? map['follower_count'] ?? '0').toString()) ?? 0,
    };
  }

  Map<String, dynamic>? _normalizePlaylist(dynamic raw) {
    final map = _toMap(raw);
    final moreInfo = _toMap(map['more_info']);
    final id = (map['id'] ?? map['listid'] ?? '').toString().trim();
    final title =
        _unescapeHtml((map['name'] ?? map['title'] ?? map['listname'] ?? '').toString().trim());
    if (id.isEmpty || title.isEmpty) return null;
    return {
      'id': id,
      'title': title,
      'description': _unescapeHtml((map['description'] ?? map['subtitle'] ?? '').toString().trim()),
      'coverUrl': _extractBestImage(map['image']),
      'language': (map['language'] ?? '').toString().trim(),
      'songCount': int.tryParse(
              (map['songCount'] ?? map['list_count'] ?? moreInfo['song_count'] ?? '0').toString()) ??
          0,
    };
  }

  Map<String, dynamic>? _normalizeRadio(dynamic raw) {
    final map = _toMap(raw);
    final name = _unescapeHtml(
        (map['name'] ?? map['title'] ?? map['station_display_text'] ?? '').toString().trim());
    final rawId = (map['id'] ?? map['stationid'] ?? map['query'] ?? name).toString().trim();
    final id = rawId.replaceAll(RegExp(r'[^a-zA-Z0-9_\-]'), '_');
    if (id.isEmpty || name.isEmpty) return null;
    return {
      'id': id,
      'name': name,
      'subtitle': _unescapeHtml((map['subtitle'] ?? map['description'] ?? '').toString().trim()),
      'artworkUrl': _extractBestImage(map['image']),
      'language': (map['language'] ?? '').toString().trim(),
    };
  }

  Map<String, dynamic>? _normalizePodcast(dynamic raw) {
    final map = _toMap(raw);
    final id = (map['id'] ?? '').toString().trim();
    final title = _unescapeHtml((map['title'] ?? map['name'] ?? '').toString().trim());
    if (id.isEmpty || title.isEmpty) return null;
    final permaUrl = (map['perma_url'] ?? map['url'] ?? '').toString().trim();
    return {
      'id': id,
      'title': title,
      'publisher': _unescapeHtml((map['subtitle'] ?? map['partner_name'] ?? '').toString().trim()),
      'artworkUrl': _extractBestImage(map['image']),
      'language': (map['language'] ?? '').toString().trim(),
      'token': _extractPermaToken(permaUrl),
    };
  }

  String _extractPermaToken(String url) {
    if (url.isEmpty) return '';
    final segments = Uri.tryParse(url)?.pathSegments.where((s) => s.isNotEmpty).toList();
    if (segments == null || segments.isEmpty) return '';
    return _sanitizeId(segments.last);
  }

  String _extractArtistNames(Map<String, dynamic> map, Map<String, dynamic> moreInfo) {
    final primary =
        map['primaryArtists'] ?? map['primary_artists'] ?? map['singers'] ?? moreInfo['music'];
    if (primary is String && primary.trim().isNotEmpty) return _unescapeHtml(primary.trim());
    final artistsObj = map['artists'] ?? moreInfo['artistMap'];
    if (artistsObj is Map) {
      final p = artistsObj['primary'] ?? artistsObj['primary_artists'];
      if (p is List) {
        final names = p
            .map((e) => _toMap(e)['name']?.toString().trim() ?? '')
            .where((n) => n.isNotEmpty)
            .toList();
        if (names.isNotEmpty) return _unescapeHtml(names.join(', '));
      }
    }
    return _unescapeHtml((map['subtitle'] ?? 'Unknown Artist').toString().trim());
  }

  String _extractBestImage(dynamic imageField) {
    if (imageField is String && imageField.startsWith('https://')) return imageField;
    if (imageField is List && imageField.isNotEmpty) {
      for (final item in imageField.reversed) {
        final m = _toMap(item);
        final u = (m['url'] ?? m['link'] ?? '').toString().trim();
        if (u.startsWith('https://')) return u;
      }
    }
    return '';
  }

  List<dynamic> _extractCollectionItems(dynamic raw) {
    if (raw is List) return raw;
    final map = _toMap(raw);
    for (final key in [
      'results',
      'data',
      'songs',
      'albums',
      'artists',
      'playlists',
      'stations',
      'shows',
      'list',
    ]) {
      final v = map[key];
      if (v is List) return v;
      if (v is Map && v['results'] is List) return v['results'] as List;
    }
    return const [];
  }

  List<dynamic> _extractList(Map<String, dynamic> map, List<String> keys) {
    for (final key in keys) {
      final v = map[key];
      if (v is List) return v;
      if (v is Map) {
        for (final nested in ['songs', 'albums', 'data', 'results', 'list']) {
          if (v[nested] is List) return v[nested] as List;
        }
      }
    }
    return const [];
  }

  int _extractTotal(dynamic raw, int fallback) {
    final map = _toMap(raw);
    return int.tryParse((map['total'] ?? '').toString()) ?? fallback;
  }

  Map<String, dynamic> _toMap(dynamic obj) {
    if (obj == null) return <String, dynamic>{};
    if (obj is Map<String, dynamic>) return obj;
    if (obj is Map) return obj.map((k, v) => MapEntry(k.toString(), v));
    return <String, dynamic>{};
  }

  String _sanitizeId(String raw) => raw.trim().replaceAll(RegExp(r'[^a-zA-Z0-9_\-]'), '');

  String _sanitizeLang(String? raw) {
    final clean = (raw ?? 'all').trim().toLowerCase();
    return RegExp(r'^[a-z]{2,20}$').hasMatch(clean) ? clean : 'all';
  }

  String? _sanitizeOptionalSlug(String? raw) {
    final clean = (raw ?? '').trim().toLowerCase();
    if (clean.isEmpty) return null;
    return RegExp(r'^[a-z0-9_\-]{2,40}$').hasMatch(clean) ? clean : null;
  }

  int _parsePositiveInt(String? raw, int fallback, int min, int max) {
    final parsed = int.tryParse(raw ?? '') ?? fallback;
    if (parsed < min) return min;
    if (parsed > max) return max;
    return parsed;
  }

  String _unescapeHtml(String input) => input
      .replaceAll('&quot;', '"')
      .replaceAll('&amp;', '&')
      .replaceAll('&#039;', "'")
      .replaceAll('&lt;', '<')
      .replaceAll('&gt;', '>');
}
