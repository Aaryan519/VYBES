package com.example.music.provider

import com.example.data.MediaUtils
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/**
 * Single Firebase-Authenticated `saavn_play` 1.2.0 Backend Adapter for VYBES Music.
 *
 * Architecture:
 * - VYBES Android App (existing VYBES Firebase Auth RS256 ID Token)
 *     -> Single Dart `saavn_play: 1.2.0` HTTPS Backend (`/saavn_play_service/`, configured via `VYBES_MUSIC_BACKEND_URL`)
 * - Zero static service secrets are ever embedded in the Android APK.
 * - Normalizes all responses (songs, batch songs, albums by ID/token, artists + paginated songs/albums,
 *   playlists, lyrics, radio stations + station creation, podcasts + show episodes, rich home launch data)
 *   into unified VYBES Music models.
 * - Strictly enforces playback authorization: NEVER treats a decrypted/unofficial download URL
 *   as unrestricted streaming permission. Playback is only enabled when the backend attests
 *   `playbackAuthorized == true` under a licensed agreement AND the URL passes
 *   [StreamSecurityGuard.validateStreamUrl] + supported Android Media3 format checks.
 */
class SaavnPlayProvider(
    private val serviceBaseUrlProvider: () -> String = { readOptionalMusicSecret("VYBES_MUSIC_BACKEND_URL") },
    private val firebaseIdTokenProvider: suspend () -> String? = { fetchCurrentFirebaseIdToken() },
    private val httpGet: suspend (url: String, headers: Map<String, String>) -> Pair<Int, String>? = { url, headers ->
        SafeProviderHttp.getJson(url = url, headers = headers)
    },
    private val httpPost: suspend (url: String, bodyJson: String, headers: Map<String, String>) -> Pair<Int, String>? = { url, bodyJson, headers ->
        SafeProviderHttp.postJson(url = url, bodyJson = bodyJson, headers = headers)
    },
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 40, windowMs = 60_000L),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : MusicProviderAdapter {

    override val providerId: String = PROVIDER_ID
    override val displayName: String = "saavn_play 1.2.0 Service"
    override val deliversFullLength: Boolean = true
    override val downloadPermitted: Boolean = false
    override val requiresCredentials: Boolean = true
    override val licensingNotes: String =
        "Single Firebase-authenticated Dart saavn_play 1.2.0 backend (/saavn_play_service/). " +
            "Catalog discovery, search, lyrics, radio, and podcasts operate via your VYBES " +
            "Firebase session; direct audio playback requires a verified licensed agreement."

    private data class CacheEntry<T>(val value: T, val expiresAtMs: Long)

    private val searchCache = ConcurrentHashMap<String, CacheEntry<ProviderSearchBatch>>()
    private val homeCache = ConcurrentHashMap<String, CacheEntry<ProviderHomeBundle>>()
    private val lyricsCache = ConcurrentHashMap<String, CacheEntry<ProviderLyricsPayload>>()
    private val songDetailsCache = ConcurrentHashMap<String, CacheEntry<ProviderTrackResult>>()
    private val albumDetailsCache = ConcurrentHashMap<String, CacheEntry<List<ProviderTrackResult>>>()
    private val artistDiscographyCache = ConcurrentHashMap<String, CacheEntry<ProviderArtistDiscography>>()
    private val playlistDetailsCache = ConcurrentHashMap<String, CacheEntry<ProviderPlaylistDetails>>()
    private val radioSongsCache = ConcurrentHashMap<String, CacheEntry<List<ProviderTrackResult>>>()

    @Volatile
    private var rateLimitedUntilMs: Long = 0L

    override fun isConfigured(): Boolean {
        val base = normalizedBaseUrl()
        return base.isNotBlank() &&
            MediaUtils.isSafeExternalUrl(base) &&
            !StreamSecurityGuard.isUnauthorizedScrapingHost(base)
    }

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith(TRACK_ID_PREFIX) || track.audioProvider == providerId

    override suspend fun checkHealth(): ProviderDescriptor = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.NOT_CONFIGURED,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                deliversFullLength = true,
                downloadPermitted = false,
                requiresCredentials = true,
                licensingNotes = licensingNotes,
                statusDetail = "Not configured — deploy /saavn_play_service/ and set VYBES_MUSIC_BACKEND_URL in AI Studio Secrets."
            )
        }
        val started = clockMs()
        val resp = requestJsonWithRetry("${normalizedBaseUrl()}/health")
        val latency = (clockMs() - started).coerceAtLeast(0L)
        if (resp == null) {
            return@withContext ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.TEMPORARILY_UNAVAILABLE,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                deliversFullLength = true,
                downloadPermitted = false,
                requiresCredentials = true,
                licensingNotes = licensingNotes,
                statusDetail = "VYBES saavn_play backend is unreachable.",
                latencyMs = latency
            )
        }
        if (resp.first == 401 || resp.first == 403) {
            return@withContext ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.AUTH_FAILED,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                deliversFullLength = true,
                downloadPermitted = false,
                requiresCredentials = true,
                licensingNotes = licensingNotes,
                statusDetail = "VYBES session authentication required (HTTP ${resp.first}). Sign in with your VYBES account.",
                latencyMs = latency
            )
        }
        if (resp.first !in 200..299) {
            return@withContext ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.TEMPORARILY_UNAVAILABLE,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                deliversFullLength = true,
                downloadPermitted = false,
                requiresCredentials = true,
                licensingNotes = licensingNotes,
                statusDetail = "Service health HTTP ${resp.first}.",
                latencyMs = latency
            )
        }
        val json = runCatching { JSONObject(resp.second) }.getOrNull()
        val licensedPlayback = json?.optBoolean("licensedPlaybackEnabled", false) ?: false
        val pkgVersion = json?.optString("version").orEmpty().ifBlank { "1.2.0" }
        val notice = json?.optString("notice").orEmpty().ifBlank {
            if (licensedPlayback) "saavn_play $pkgVersion online with licensed playback attested."
            else "saavn_play $pkgVersion online (catalog/lyrics/radio/podcasts active; licensed playback agreement required for streaming)."
        }
        ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = ProviderAvailability.CONFIGURED,
            playbackMethod = if (licensedPlayback) PlaybackMethod.DIRECT_HTTPS_STREAM else PlaybackMethod.UNAVAILABLE,
            deliversFullLength = true,
            downloadPermitted = false,
            requiresCredentials = true,
            licensingNotes = licensingNotes,
            statusDetail = notice,
            latencyMs = latency
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch =
        searchWithOptions(query = query, page = 1, limit = limit, language = "all")

    /**
     * Full-featured search across Songs, Albums, Artists, and Playlists with pagination,
     * language filter, duplicate filtering, and TTL caching.
     */
    suspend fun searchWithOptions(
        query: String,
        page: Int = 1,
        limit: Int = 20,
        language: String = "all"
    ): ProviderSearchBatch = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (!isConfigured() || cleanQuery.length < 2) {
            return@withContext ProviderSearchBatch(providerId, displayName)
        }
        val safePage = page.coerceIn(1, 20)
        val safeLimit = limit.coerceIn(1, 50)
        val safeLang = language.trim().lowercase(Locale.US).ifBlank { "all" }
        val cacheKey = "${cleanQuery.lowercase(Locale.US)}|$safePage|$safeLimit|$safeLang"
        getCached(searchCache, cacheKey)?.let { return@withContext it }

        val base = normalizedBaseUrl()
        val qEnc = urlEncode(cleanQuery)
        val langEnc = urlEncode(safeLang)

        val batch = coroutineScope {
            val songsJob = async { requestJsonWithRetry("$base/v1/search/songs?q=$qEnc&page=$safePage&limit=$safeLimit&lang=$langEnc") }
            val albumsJob = async { requestJsonWithRetry("$base/v1/search/albums?q=$qEnc&page=$safePage&limit=${safeLimit.coerceAtMost(20)}") }
            val artistsJob = async { requestJsonWithRetry("$base/v1/search/artists?q=$qEnc&page=$safePage&limit=${safeLimit.coerceAtMost(20)}") }
            val playlistsJob = async { requestJsonWithRetry("$base/v1/search/playlists?q=$qEnc&page=$safePage&limit=${safeLimit.coerceAtMost(20)}") }

            val songsResp = songsJob.await()
            val albumsResp = albumsJob.await()
            val artistsResp = artistsJob.await()
            val playlistsResp = playlistsJob.await()

            if (songsResp == null && albumsResp == null && artistsResp == null && playlistsResp == null) {
                return@coroutineScope ProviderSearchBatch(
                    providerId = providerId,
                    providerName = displayName,
                    error = "saavn_play service unreachable"
                )
            }
            val rateLimited = listOfNotNull(songsResp, albumsResp, artistsResp, playlistsResp).any { it.first == 429 }
            if (rateLimited) {
                return@coroutineScope ProviderSearchBatch(
                    providerId = providerId,
                    providerName = displayName,
                    error = "Provider rate limit reached. Try again shortly."
                )
            }

            val songs = parseSongsArray(extractJsonArray(songsResp, "songs"))
                .distinctBy { normalizeTrackMatchKey(it.track.title, it.track.artistName) + "|" + it.sourceId }
            val albums = parseAlbumsArray(extractJsonArray(albumsResp, "albums"))
                .distinctBy { it.id }
            val artists = parseArtistsArray(extractJsonArray(artistsResp, "artists"))
                .distinctBy { it.id }
            val playlists = parsePlaylistsArray(extractJsonArray(playlistsResp, "playlists"))
                .distinctBy { it.id }

            val anyError = when {
                songsResp != null && songsResp.first !in 200..299 && songs.isEmpty() ->
                    "saavn_play search HTTP ${songsResp.first}"
                else -> null
            }

            ProviderSearchBatch(
                providerId = providerId,
                providerName = displayName,
                songs = songs,
                artists = artists,
                albums = albums,
                playlists = playlists,
                error = anyError
            )
        }

        if (batch.error == null) {
            putCached(searchCache, cacheKey, batch, SEARCH_CACHE_TTL_MS)
        }
        batch
    }

    /**
     * Fetches curated Home / Launch data (trending songs, featured playlists, recommended albums,
     * radio stations, podcasts) normalized into VYBES domain models.
     */
    suspend fun fetchHomeBundle(language: String = "all", forceRefresh: Boolean = false): ProviderHomeBundle =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) {
                return@withContext ProviderHomeBundle(providerId = providerId)
            }
            val safeLang = language.trim().lowercase(Locale.US).ifBlank { "all" }
            if (!forceRefresh) {
                getCached(homeCache, safeLang)?.let { return@withContext it }
            }
            val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/home?lang=${urlEncode(safeLang)}")
                ?: return@withContext ProviderHomeBundle(providerId = providerId, error = "saavn_play home unreachable")
            if (resp.first !in 200..299) {
                return@withContext ProviderHomeBundle(providerId = providerId, error = "saavn_play home HTTP ${resp.first}")
            }
            val obj = runCatching { JSONObject(resp.second) }.getOrNull()
                ?: return@withContext ProviderHomeBundle(providerId = providerId, error = "Invalid home JSON response")

            val bundle = ProviderHomeBundle(
                providerId = providerId,
                trendingSongs = parseSongsArray(obj.optJSONArray("trendingSongs")),
                popularSongs = parseSongsArray(obj.optJSONArray("popularSongs")),
                newReleases = parseAlbumsArray(obj.optJSONArray("newReleases")),
                charts = parsePlaylistsArray(obj.optJSONArray("charts")),
                featuredPlaylists = parsePlaylistsArray(obj.optJSONArray("featuredPlaylists")),
                recommendedAlbums = parseAlbumsArray(obj.optJSONArray("recommendedAlbums")),
                popularArtists = parseArtistsArray(obj.optJSONArray("popularArtists")),
                radioStations = parseRadioStationsArray(obj.optJSONArray("radioStations")),
                podcasts = parsePodcastsArray(obj.optJSONArray("podcasts"))
            )
            putCached(homeCache, safeLang, bundle, HOME_CACHE_TTL_MS)
            bundle
        }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> {
        if (!isConfigured()) return emptyList()
        return fetchHomeBundle().trendingSongs.take(limit.coerceIn(1, 50))
    }

    suspend fun fetchFeaturedPlaylists(page: Int = 1, limit: Int = 20): List<VybesPlaylist> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val resp = requestJsonWithRetry(
            "${normalizedBaseUrl()}/v1/featured-playlists?page=${page.coerceIn(1, 20)}&limit=${limit.coerceIn(1, 50)}"
        ) ?: return@withContext emptyList()
        if (resp.first !in 200..299) return@withContext emptyList()
        parsePlaylistsArray(extractJsonArray(resp, "playlists"))
    }

    suspend fun fetchRadioStations(): List<MusicRadioStation> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/radio") ?: return@withContext emptyList()
        if (resp.first !in 200..299) return@withContext emptyList()
        parseRadioStationsArray(extractJsonArray(resp, "stations"))
    }

    suspend fun fetchRadioStationTracks(stationId: String, limit: Int = 20): List<ProviderTrackResult> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext emptyList()
            val rawId = stripPrefix(stationId, RADIO_ID_PREFIX)
            if (!isValidSafeId(rawId)) return@withContext emptyList()
            getCached(radioSongsCache, rawId)?.let { return@withContext it }

            val resp = requestJsonWithRetry(
                "${normalizedBaseUrl()}/v1/radio/${urlEncode(rawId)}/songs?limit=${limit.coerceIn(1, 40)}"
            ) ?: return@withContext emptyList()
            if (resp.first !in 200..299) return@withContext emptyList()
            val songs = parseSongsArray(extractJsonArray(resp, "songs"))
            if (songs.isNotEmpty()) putCached(radioSongsCache, rawId, songs, RADIO_CACHE_TTL_MS)
            songs
        }

    suspend fun fetchPodcasts(page: Int = 1, limit: Int = 20): List<MusicPodcastShow> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val resp = requestJsonWithRetry(
            "${normalizedBaseUrl()}/v1/podcasts?page=${page.coerceIn(1, 20)}&limit=${limit.coerceIn(1, 40)}"
        ) ?: return@withContext emptyList()
        if (resp.first !in 200..299) return@withContext emptyList()
        parsePodcastsArray(extractJsonArray(resp, "podcasts"))
    }

    suspend fun createRadioStation(
        name: String,
        language: String = "hindi"
    ): Pair<MusicRadioStation, List<ProviderTrackResult>>? = withContext(Dispatchers.IO) {
        val cleanName = name.trim()
        if (!isConfigured() || cleanName.length < 2) return@withContext null
        val payload = JSONObject()
            .put("name", cleanName.take(80))
            .put("language", language.trim().lowercase(Locale.US).ifBlank { "hindi" })
            .toString()
        val resp = postJsonWithAuth("${normalizedBaseUrl()}/v1/radio/create", payload)
            ?: return@withContext null
        if (resp.first !in 200..299) return@withContext null
        val obj = runCatching { JSONObject(resp.second) }.getOrNull() ?: return@withContext null
        val stObj = obj.optJSONObject("station") ?: return@withContext null
        val rawId = stObj.optString("id").trim()
        val stationName = stObj.optString("name").trim().ifBlank { cleanName }
        if (!isValidSafeId(rawId)) return@withContext null
        val station = MusicRadioStation(
            id = "$RADIO_ID_PREFIX$rawId",
            providerId = providerId,
            providerName = displayName,
            name = stationName,
            subtitle = stObj.optString("subtitle").trim(),
            artworkUrl = stObj.optString("artworkUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty(),
            language = stObj.optString("language").trim()
        )
        val songs = parseSongsArray(obj.optJSONArray("songs"))
        if (songs.isNotEmpty()) putCached(radioSongsCache, rawId, songs, RADIO_CACHE_TTL_MS)
        station to songs
    }

    suspend fun fetchPodcastDetails(tokenOrId: String): MusicPodcastDetails? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val cleanToken = stripPrefix(tokenOrId, PODCAST_ID_PREFIX)
        if (!isValidSafeId(cleanToken)) return@withContext null
        val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/podcasts/${urlEncode(cleanToken)}")
            ?: return@withContext null
        if (resp.first !in 200..299) return@withContext null
        val obj = runCatching { JSONObject(resp.second) }.getOrNull() ?: return@withContext null
        val podObj = obj.optJSONObject("podcast") ?: return@withContext null
        val rawId = podObj.optString("id").trim().ifBlank { cleanToken }
        val title = podObj.optString("title").trim().ifBlank { "Podcast Show" }
        val show = MusicPodcastShow(
            id = "$PODCAST_ID_PREFIX$rawId",
            providerId = providerId,
            providerName = displayName,
            title = title,
            publisher = podObj.optString("publisher").trim(),
            artworkUrl = podObj.optString("artworkUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty(),
            language = podObj.optString("language").trim(),
            token = podObj.optString("token").trim().ifBlank { cleanToken }
        )
        MusicPodcastDetails(
            podcast = show,
            description = obj.optString("description").trim(),
            episodes = parseSongsArray(obj.optJSONArray("episodes"))
        )
    }

    suspend fun fetchSongsByIds(trackIds: List<String>): List<ProviderTrackResult> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val rawIds = trackIds.map { stripPrefix(it, TRACK_ID_PREFIX) }
            .filter(::isValidSafeId)
            .distinct()
            .take(25)
        if (rawIds.isEmpty()) return@withContext emptyList()
        val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/songs?ids=${urlEncode(rawIds.joinToString(","))}")
            ?: return@withContext emptyList()
        if (resp.first !in 200..299) return@withContext emptyList()
        val songs = parseSongsArray(extractJsonArray(resp, "songs"))
        songs.forEach { putCached(songDetailsCache, it.sourceId, it, DETAILS_CACHE_TTL_MS) }
        songs
    }

    suspend fun fetchAlbumByToken(token: String, limit: Int = 50): List<ProviderTrackResult> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val cleanToken = token.trim()
        if (!isValidSafeId(cleanToken)) return@withContext emptyList()
        val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/albums/by-token/${urlEncode(cleanToken)}")
            ?: return@withContext emptyList()
        if (resp.first !in 200..299) return@withContext emptyList()
        parseSongsArray(extractJsonArray(resp, "songs")).take(limit.coerceIn(1, 50))
    }

    suspend fun fetchArtistSongsPage(artistId: String, page: Int = 1): List<ProviderTrackResult> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val rawId = stripPrefix(artistId, ARTIST_ID_PREFIX)
        if (!isValidSafeId(rawId)) return@withContext emptyList()
        val resp = requestJsonWithRetry(
            "${normalizedBaseUrl()}/v1/artists/${urlEncode(rawId)}/songs?page=${page.coerceIn(0, 20)}"
        ) ?: return@withContext emptyList()
        if (resp.first !in 200..299) return@withContext emptyList()
        parseSongsArray(extractJsonArray(resp, "songs"))
    }

    suspend fun fetchArtistAlbumsPage(artistId: String, page: Int = 1): List<MusicAlbum> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        val rawId = stripPrefix(artistId, ARTIST_ID_PREFIX)
        if (!isValidSafeId(rawId)) return@withContext emptyList()
        val resp = requestJsonWithRetry(
            "${normalizedBaseUrl()}/v1/artists/${urlEncode(rawId)}/albums?page=${page.coerceIn(0, 20)}"
        ) ?: return@withContext emptyList()
        if (resp.first !in 200..299) return@withContext emptyList()
        parseAlbumsArray(extractJsonArray(resp, "albums"))
    }

    suspend fun fetchSongDetails(trackId: String, forceRefresh: Boolean = false): ProviderTrackResult? =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext null
            val rawId = stripPrefix(trackId, TRACK_ID_PREFIX)
            if (!isValidSafeId(rawId)) return@withContext null
            if (!forceRefresh) {
                getCached(songDetailsCache, rawId)?.let { return@withContext it }
            }
            val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/songs/${urlEncode(rawId)}")
                ?: return@withContext null
            if (resp.first !in 200..299) return@withContext null
            val obj = runCatching { JSONObject(resp.second) }.getOrNull() ?: return@withContext null
            val songObj = obj.optJSONObject("song") ?: return@withContext null
            val parsed = parseSongObject(songObj) ?: return@withContext null
            putCached(songDetailsCache, rawId, parsed, DETAILS_CACHE_TTL_MS)
            parsed
        }

    suspend fun fetchArtistDiscography(artistId: String): ProviderArtistDiscography? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val rawId = stripPrefix(artistId, ARTIST_ID_PREFIX)
        if (!isValidSafeId(rawId)) return@withContext null
        getCached(artistDiscographyCache, rawId)?.let { return@withContext it }

        val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/artists/${urlEncode(rawId)}")
            ?: return@withContext null
        if (resp.first !in 200..299) return@withContext null
        val obj = runCatching { JSONObject(resp.second) }.getOrNull() ?: return@withContext null
        val artist = obj.optJSONObject("artist")?.let(::parseArtistObject) ?: return@withContext null
        val discography = ProviderArtistDiscography(
            artist = artist,
            topTracks = parseSongsArray(obj.optJSONArray("topSongs")),
            albums = parseAlbumsArray(obj.optJSONArray("albums")),
            latestReleases = parseAlbumsArray(obj.optJSONArray("latestReleases"))
        )
        putCached(artistDiscographyCache, rawId, discography, DETAILS_CACHE_TTL_MS)
        discography
    }

    override suspend fun fetchArtistTracks(artistId: String, artistName: String, limit: Int): List<ProviderTrackResult> {
        if (!isConfigured()) return emptyList()
        if (artistId.startsWith(ARTIST_ID_PREFIX)) {
            val disc = fetchArtistDiscography(artistId)
            if (disc != null && disc.topTracks.isNotEmpty()) {
                return disc.topTracks.take(limit.coerceIn(1, 50))
            }
        }
        return if (artistName.isNotBlank()) {
            search(artistName, limit).songs.filter {
                it.track.artistName.contains(artistName, ignoreCase = true)
            }
        } else {
            emptyList()
        }
    }

    override suspend fun fetchAlbumTracks(albumId: String, albumTitle: String, limit: Int): List<ProviderTrackResult> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext emptyList()
            val rawId = stripPrefix(albumId, ALBUM_ID_PREFIX)
            if (albumId.startsWith(ALBUM_ID_PREFIX) && isValidSafeId(rawId)) {
                getCached(albumDetailsCache, rawId)?.let { return@withContext it.take(limit.coerceIn(1, 50)) }
                val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/albums/${urlEncode(rawId)}")
                if (resp != null && resp.first in 200..299) {
                    val songs = parseSongsArray(extractJsonArray(resp, "songs"))
                    if (songs.isNotEmpty()) {
                        putCached(albumDetailsCache, rawId, songs, DETAILS_CACHE_TTL_MS)
                        return@withContext songs.take(limit.coerceIn(1, 50))
                    }
                }
            }
            if (albumTitle.isNotBlank()) {
                search(albumTitle, limit).songs
            } else {
                emptyList()
            }
        }

    suspend fun fetchPlaylistDetails(playlistId: String): ProviderPlaylistDetails? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val rawId = stripPrefix(playlistId, PLAYLIST_ID_PREFIX)
        if (!isValidSafeId(rawId)) return@withContext null
        getCached(playlistDetailsCache, rawId)?.let { return@withContext it }

        val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/playlists/${urlEncode(rawId)}")
            ?: return@withContext null
        if (resp.first !in 200..299) return@withContext null
        val obj = runCatching { JSONObject(resp.second) }.getOrNull() ?: return@withContext null
        val pl = obj.optJSONObject("playlist")?.let(::parsePlaylistObject) ?: return@withContext null
        val tracks = parseSongsArray(obj.optJSONArray("songs"))
        val hydrated = pl.copy(tracks = tracks.map { it.track.id })
        val details = ProviderPlaylistDetails(playlist = hydrated, tracks = tracks)
        putCached(playlistDetailsCache, rawId, details, DETAILS_CACHE_TTL_MS)
        details
    }

    /**
     * Fetches lyrics, attribution, and copyright metadata via `saavn_play` with 30-minute TTL caching.
     * Never fabricates lyrics when unavailable.
     */
    suspend fun fetchLyrics(trackId: String, forceRefresh: Boolean = false): ProviderLyricsPayload? =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext null
            val rawId = stripPrefix(trackId, TRACK_ID_PREFIX)
            if (!isValidSafeId(rawId)) return@withContext null
            if (!forceRefresh) {
                getCached(lyricsCache, rawId)?.let { return@withContext it }
            }
            val resp = requestJsonWithRetry("${normalizedBaseUrl()}/v1/lyrics/${urlEncode(rawId)}")
                ?: return@withContext null
            if (resp.first !in 200..299) return@withContext null
            val obj = runCatching { JSONObject(resp.second) }.getOrNull() ?: return@withContext null
            val plain = obj.optString("plainLyrics").trim()
            val synced = obj.optString("syncedLyrics").trim()
            val available = obj.optBoolean("available", plain.isNotBlank() || synced.isNotBlank())
            val payload = ProviderLyricsPayload(
                trackId = "$TRACK_ID_PREFIX$rawId",
                available = available && (plain.isNotBlank() || synced.isNotBlank()),
                plainLyrics = plain,
                syncedLyrics = synced,
                copyright = obj.optString("copyright").trim(),
                snippet = obj.optString("snippet").trim(),
                attribution = obj.optString("attribution").trim().ifBlank { "Lyrics via saavn_play 1.2.0" }
            )
            putCached(lyricsCache, rawId, payload, LYRICS_CACHE_TTL_MS)
            payload
        }

    /**
     * Strict authorized playback resolution:
     * 1. Rejects when service is unconfigured or track lacks verified streaming authorization.
     * 2. Refreshes live song details if the cached URL is missing or expired.
     * 3. Validates every candidate URL against [StreamSecurityGuard.validateStreamUrl] (HTTPS,
     *    non-preview, non-expired, non-scraping domain) AND supported Android Media3 audio formats.
     */
    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? {
        if (!supportsTrack(track)) return null
        if (!isConfigured()) {
            return StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                primaryUrl = "",
                playable = false,
                notice = "saavn_play 1.2.0 service is not configured."
            )
        }
        if (track.isPreviewOnly()) {
            return StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                primaryUrl = "",
                playable = false,
                notice = "Preview-only audio is blocked — VYBES never presents previews as full songs."
            )
        }

        // Check existing track URL; if missing, expired, or unverified, refresh live from service
        var activeTrack = track
        var candidateUrl = activeTrack.resolvedStreamUrlForQuality(preferredQuality)
        val initialValidation = if (candidateUrl.isNotBlank()) StreamSecurityGuard.validateStreamUrl(candidateUrl, clockMs()) else null
        if (!activeTrack.streamingAllowed || !activeTrack.rightsVerified || candidateUrl.isBlank() || initialValidation?.expired == true) {
            val refreshed = fetchSongDetails(track.id, forceRefresh = true)
            if (refreshed != null) {
                activeTrack = refreshed.track
                candidateUrl = activeTrack.resolvedStreamUrlForQuality(preferredQuality)
                if (!refreshed.playable) {
                    return StreamResolution(
                        trackId = track.id,
                        providerId = providerId,
                        providerName = displayName,
                        playbackMethod = PlaybackMethod.UNAVAILABLE,
                        primaryUrl = "",
                        playable = false,
                        notice = refreshed.unavailabilityReason
                            ?: "Licensed JioSaavn playback agreement is required before streaming this track."
                    )
                }
            }
        }

        if (!activeTrack.streamingAllowed || !activeTrack.rightsVerified) {
            return StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                primaryUrl = "",
                playable = false,
                notice = "Licensed JioSaavn playback agreement is required — unofficial download URLs are not streamed without authorization."
            )
        }

        val validation = StreamSecurityGuard.validateStreamUrl(candidateUrl, clockMs())
        if (!validation.valid) {
            return StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                primaryUrl = "",
                playable = false,
                expiresAtEpochMs = validation.expiresAtEpochMs,
                notice = validation.reason ?: "Playback URL failed security or expiration validation."
            )
        }

        if (!isSupportedMedia3Format(candidateUrl)) {
            return StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                primaryUrl = "",
                playable = false,
                notice = "Unsupported audio container format for ExoPlayer."
            )
        }

        val isHls = candidateUrl.lowercase(Locale.US).contains(".m3u8")
        return StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = if (isHls) PlaybackMethod.HLS_ADAPTIVE else PlaybackMethod.DIRECT_HTTPS_STREAM,
            primaryUrl = candidateUrl,
            qualityUrls = activeTrack.qualityUrls.filterValues { StreamSecurityGuard.validateStreamUrl(it, clockMs()).valid },
            activeQualityTier = preferredQuality,
            playable = true,
            expiresAtEpochMs = validation.expiresAtEpochMs
        )
    }

    fun clearCaches() {
        searchCache.clear()
        homeCache.clear()
        lyricsCache.clear()
        songDetailsCache.clear()
        albumDetailsCache.clear()
        artistDiscographyCache.clear()
        playlistDetailsCache.clear()
        radioSongsCache.clear()
    }

    // --- Internal HTTP, Retry, Rate-Limit, Caching & Normalization ---

    private suspend fun requestJsonWithRetry(url: String): Pair<Int, String>? {
        if (clockMs() < rateLimitedUntilMs) return 429 to """{"error":"Client rate-limit backoff active"}"""
        if (!rateLimiter.tryAcquire(providerId)) return 429 to """{"error":"Local provider rate limit reached"}"""

        val firebaseToken = runCatching { firebaseIdTokenProvider()?.trim() }.getOrNull().orEmpty()
        if (firebaseToken.isBlank()) {
            return 401 to """{"error":"Sign in to VYBES to access music catalog"}"""
        }

        val headers = mapOf(
            "Accept" to "application/json",
            "Authorization" to "Bearer $firebaseToken"
        )

        var lastResponse: Pair<Int, String>? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            val resp = runCatching { httpGet(url, headers) }.getOrNull()
            lastResponse = resp
            if (resp != null) {
                if (resp.first == 429) {
                    rateLimitedUntilMs = clockMs() + RATE_LIMIT_BACKOFF_MS
                    return resp
                }
                if (resp.first in 200..499) return resp
            }
            if (attempt < MAX_ATTEMPTS - 1) {
                delay(180L * (attempt + 1))
            }
        }
        return lastResponse
    }

    private suspend fun postJsonWithAuth(url: String, bodyJson: String): Pair<Int, String>? {
        if (clockMs() < rateLimitedUntilMs) return 429 to """{"error":"Client rate-limit backoff active"}"""
        if (!rateLimiter.tryAcquire(providerId)) return 429 to """{"error":"Local provider rate limit reached"}"""

        val firebaseToken = runCatching { firebaseIdTokenProvider()?.trim() }.getOrNull().orEmpty()
        if (firebaseToken.isBlank()) {
            return 401 to """{"error":"Sign in to VYBES to access music catalog"}"""
        }
        val headers = mapOf(
            "Accept" to "application/json",
            "Authorization" to "Bearer $firebaseToken"
        )
        val resp = runCatching { httpPost(url, bodyJson, headers) }.getOrNull()
        if (resp?.first == 429) {
            rateLimitedUntilMs = clockMs() + RATE_LIMIT_BACKOFF_MS
        }
        return resp
    }

    private fun parseSongsArray(arr: JSONArray?): List<ProviderTrackResult> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseSongObject(obj)?.let(::add)
            }
        }
    }

    private fun parseSongObject(obj: JSONObject): ProviderTrackResult? {
        val rawId = obj.optString("id").trim()
        val title = obj.optString("title").trim()
        if (!isValidSafeId(rawId) || title.isBlank()) return null

        val artistName = obj.optString("artistName").trim().ifBlank { "Unknown Artist" }
        val albumIdRaw = obj.optString("albumId").trim()
        val albumTitle = obj.optString("albumTitle").trim().ifBlank { "Single" }
        val artworkUrl = obj.optString("artworkUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty()
        val durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L)
        val language = obj.optString("language").trim()
        val releaseDate = obj.optString("releaseDate").trim()
        val explicit = obj.optBoolean("explicit", false)
        val copyright = obj.optString("copyright").trim()
        val playbackAuthorized = obj.optBoolean("playbackAuthorized", false)
        val rawStreamUrl = obj.optString("streamUrl").trim()
        val unavailabilityReason = obj.optString("unavailabilityReason").trim()

        val qualityUrls = LinkedHashMap<String, String>()
        val qObj = obj.optJSONObject("qualityUrls")
        if (playbackAuthorized && qObj != null) {
            qObj.keys().forEach { k ->
                val v = qObj.optString(k).trim()
                if (v.isNotBlank() && StreamSecurityGuard.validateStreamUrl(v, clockMs()).valid && isSupportedMedia3Format(v)) {
                    qualityUrls[mapQualityKey(k)] = v
                }
            }
        }

        val streamValidation = if (playbackAuthorized && rawStreamUrl.isNotBlank()) {
            StreamSecurityGuard.validateStreamUrl(rawStreamUrl, clockMs())
        } else {
            null
        }
        val validStreamUrl = if (
            playbackAuthorized &&
            streamValidation?.valid == true &&
            isSupportedMedia3Format(rawStreamUrl) &&
            (durationMs == 0L || durationMs > 35_000L)
        ) {
            rawStreamUrl
        } else {
            ""
        }
        val playable = validStreamUrl.isNotBlank()
        val reason = when {
            playable -> null
            unavailabilityReason.isNotBlank() -> unavailabilityReason
            !playbackAuthorized -> "Metadata via saavn_play 1.2.0 — licensed JioSaavn playback agreement required."
            durationMs in 1L..35_000L -> "Blocked short preview-length audio."
            streamValidation?.reason != null -> streamValidation.reason
            else -> "No authorized full-length audio stream available."
        }

        val metadataQualities = buildList {
            val arr = obj.optJSONArray("availableQualities")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val q = arr.optString(i).trim()
                    if (q.isNotBlank()) add(q)
                }
            }
        }

        val trackId = "$TRACK_ID_PREFIX$rawId"
        val track = VybesTrack(
            id = trackId,
            title = title,
            artistId = "${ARTIST_ID_PREFIX}${artistName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_").take(36)}",
            artistName = artistName,
            albumId = if (albumIdRaw.isNotBlank()) "$ALBUM_ID_PREFIX$albumIdRaw" else "",
            albumTitle = albumTitle,
            artworkUrl = artworkUrl,
            audioUrl = validStreamUrl,
            fullAudioUrl = validStreamUrl,
            qualityUrls = qualityUrls,
            availableQualities = if (qualityUrls.isNotEmpty()) qualityUrls.keys.toList() else metadataQualities,
            streamType = if (playable) VybesTrack.STREAM_TYPE_FULL_LENGTH else VybesTrack.STREAM_TYPE_METADATA_ONLY,
            audioProvider = providerId,
            durationMs = durationMs,
            genre = language.ifBlank { "Catalog" },
            language = language,
            releaseDate = releaseDate,
            explicit = explicit,
            copyrightOwner = copyright.ifBlank { artistName },
            licenseType = if (playable) "LICENSED_PARTNER" else "METADATA_ONLY",
            rightsVerified = playable,
            streamingAllowed = playable,
            downloadAllowed = false,
            status = if (playable) "APPROVED" else "METADATA_ONLY"
        )

        return ProviderTrackResult(
            sourceId = rawId,
            providerId = providerId,
            providerName = displayName,
            track = track,
            playbackMethod = when {
                !playable -> PlaybackMethod.UNAVAILABLE
                validStreamUrl.lowercase(Locale.US).contains(".m3u8") -> PlaybackMethod.HLS_ADAPTIVE
                else -> PlaybackMethod.DIRECT_HTTPS_STREAM
            },
            playable = playable,
            unavailabilityReason = reason,
            usageRestrictions = if (playable) "Licensed streaming only (no offline redistribution)." else "Metadata discovery only."
        )
    }

    private fun parseAlbumsArray(arr: JSONArray?): List<MusicAlbum> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseAlbumObject(obj)?.let(::add)
            }
        }
    }

    private fun parseAlbumObject(obj: JSONObject): MusicAlbum? {
        val rawId = obj.optString("id").trim()
        val title = obj.optString("title").trim()
        if (!isValidSafeId(rawId) || title.isBlank()) return null
        return MusicAlbum(
            id = "$ALBUM_ID_PREFIX$rawId",
            title = title,
            artistName = obj.optString("artistName").trim().ifBlank { "Various Artists" },
            artworkUrl = obj.optString("artworkUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty(),
            releaseDate = obj.optString("releaseDate").trim(),
            genre = obj.optString("language").trim().ifBlank { "Album" },
            language = obj.optString("language").trim()
        )
    }

    private fun parseArtistsArray(arr: JSONArray?): List<MusicArtist> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseArtistObject(obj)?.let(::add)
            }
        }
    }

    private fun parseArtistObject(obj: JSONObject): MusicArtist? {
        val rawId = obj.optString("id").trim()
        val name = obj.optString("name").trim()
        if (!isValidSafeId(rawId) || name.isBlank()) return null
        return MusicArtist(
            id = "$ARTIST_ID_PREFIX$rawId",
            name = name,
            avatarUrl = obj.optString("avatarUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty(),
            bio = obj.optString("bio").trim(),
            verified = obj.optBoolean("verified", false),
            followersCount = obj.optLong("followersCount", 0L).coerceAtLeast(0L)
        )
    }

    private fun parsePlaylistsArray(arr: JSONArray?): List<VybesPlaylist> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parsePlaylistObject(obj)?.let(::add)
            }
        }
    }

    private fun parsePlaylistObject(obj: JSONObject): VybesPlaylist? {
        val rawId = obj.optString("id").trim()
        val title = obj.optString("title").trim()
        if (!isValidSafeId(rawId) || title.isBlank()) return null
        return VybesPlaylist(
            id = "$PLAYLIST_ID_PREFIX$rawId",
            ownerId = providerId,
            ownerUsername = "saavn_play",
            title = title,
            description = obj.optString("description").trim(),
            genre = obj.optString("language").trim().ifBlank { "Curated" },
            coverUrl = obj.optString("coverUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty(),
            visibility = "PUBLIC"
        )
    }

    private fun parseRadioStationsArray(arr: JSONArray?): List<MusicRadioStation> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawId = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (!isValidSafeId(rawId) || name.isBlank()) continue
                add(
                    MusicRadioStation(
                        id = "$RADIO_ID_PREFIX$rawId",
                        providerId = providerId,
                        providerName = displayName,
                        name = name,
                        subtitle = obj.optString("subtitle").trim(),
                        artworkUrl = obj.optString("artworkUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty(),
                        language = obj.optString("language").trim()
                    )
                )
            }
        }
    }

    private fun parsePodcastsArray(arr: JSONArray?): List<MusicPodcastShow> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rawId = obj.optString("id").trim()
                val title = obj.optString("title").trim()
                if (!isValidSafeId(rawId) || title.isBlank()) continue
                add(
                    MusicPodcastShow(
                        id = "$PODCAST_ID_PREFIX$rawId",
                        providerId = providerId,
                        providerName = displayName,
                        title = title,
                        publisher = obj.optString("publisher").trim(),
                        artworkUrl = obj.optString("artworkUrl").trim().takeIf { MediaUtils.isSafeExternalUrl(it) }.orEmpty(),
                        language = obj.optString("language").trim(),
                        token = obj.optString("token").trim()
                    )
                )
            }
        }
    }

    private fun extractJsonArray(resp: Pair<Int, String>?, key: String): JSONArray? {
        if (resp == null || resp.first !in 200..299 || resp.second.isBlank()) return null
        return runCatching { JSONObject(resp.second).optJSONArray(key) }.getOrNull()
    }

    private fun normalizedBaseUrl(): String = serviceBaseUrlProvider().trim().trimEnd('/')

    private fun stripPrefix(id: String, prefix: String): String =
        id.trim().removePrefix(prefix)

    private fun isValidSafeId(rawId: String): Boolean = SAFE_ID_REGEX.matches(rawId)

    private fun urlEncode(value: String): String =
        runCatching { URLEncoder.encode(value, "UTF-8") }.getOrDefault(value)

    private fun mapQualityKey(rawQuality: String): String = when {
        rawQuality.contains("320") -> "HIGH_320"
        rawQuality.contains("160") -> "MEDIUM_160"
        rawQuality.contains("96") -> "MEDIUM_160"
        rawQuality.contains("48") || rawQuality.contains("64") || rawQuality.contains("12") -> "LOW_64"
        else -> rawQuality.uppercase(Locale.US)
    }

    private fun <T> getCached(map: ConcurrentHashMap<String, CacheEntry<T>>, key: String): T? {
        val entry = map[key] ?: return null
        return if (entry.expiresAtMs > clockMs()) entry.value else {
            map.remove(key)
            null
        }
    }

    private fun <T> putCached(map: ConcurrentHashMap<String, CacheEntry<T>>, key: String, value: T, ttlMs: Long) {
        map[key] = CacheEntry(value, clockMs() + ttlMs)
    }

    companion object {
        const val PROVIDER_ID = "SAAVN_PLAY_SERVICE"
        const val TRACK_ID_PREFIX = "sp_track_"
        const val ALBUM_ID_PREFIX = "sp_album_"
        const val ARTIST_ID_PREFIX = "sp_artist_"
        const val PLAYLIST_ID_PREFIX = "sp_playlist_"
        const val RADIO_ID_PREFIX = "sp_radio_"
        const val PODCAST_ID_PREFIX = "sp_podcast_"

        private const val MAX_ATTEMPTS = 2
        private const val RATE_LIMIT_BACKOFF_MS = 15_000L
        private const val SEARCH_CACHE_TTL_MS = 2 * 60_000L
        private const val HOME_CACHE_TTL_MS = 5 * 60_000L
        private const val DETAILS_CACHE_TTL_MS = 10 * 60_000L
        private const val RADIO_CACHE_TTL_MS = 3 * 60_000L
        private const val LYRICS_CACHE_TTL_MS = 30 * 60_000L

        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,80}$")
        private val SUPPORTED_AUDIO_EXTENSIONS = setOf("mp3", "m4a", "mp4", "aac", "flac", "ogg", "opus", "m3u8", "wav")
        private val UNSUPPORTED_EXTENSIONS = setOf("exe", "zip", "pdf", "html", "htm", "txt", "json", "apk", "swf", "wma")

        private suspend fun fetchCurrentFirebaseIdToken(): String? {
            val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull() ?: return null
            return suspendCancellableCoroutine { cont ->
                user.getIdToken(false)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result?.token?.takeIf { it.isNotBlank() })
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        }

        /**
         * Verifies that the URL path does not point to an unsupported container format for Media3 ExoPlayer.
         * Allows extensionless CDN streaming URLs (common with signed tokenized CDNs) while rejecting
         * non-audio / unsupported extensions.
         */
        fun isSupportedMedia3Format(url: String): Boolean {
            val path = runCatching { URI(url.trim()).path.orEmpty() }.getOrDefault("").lowercase(Locale.US)
            val lastSegment = path.substringAfterLast('/', "")
            val dotIdx = lastSegment.lastIndexOf('.')
            if (dotIdx <= 0 || dotIdx == lastSegment.lastIndex) return true
            val ext = lastSegment.substring(dotIdx + 1)
            if (ext in UNSUPPORTED_EXTENSIONS) return false
            return ext in SUPPORTED_AUDIO_EXTENSIONS
        }
    }
}
