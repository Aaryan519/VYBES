package com.example.music.provider

import com.example.data.MediaUtils
import com.example.data.model.MusicArtist
import com.example.data.model.VybesTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/**
 * Single verified/community lyric annotation from the official Genius API (`/referents`).
 */
data class GeniusLyricAnnotation(
    val lyricFragment: String,
    val explanation: String,
    val verifiedByArtist: Boolean = false
)

/**
 * Official Genius song story, credits, Behind-the-Lyrics annotations, and verified Genius page link
 * returned exclusively via official `https://api.genius.com` JSON endpoints (zero HTML scraping).
 */
data class GeniusSongInsights(
    val songId: Long,
    val title: String,
    val artistName: String,
    val albumName: String = "",
    val releaseDate: String = "",
    val description: String = "",
    val producers: List<String> = emptyList(),
    val writers: List<String> = emptyList(),
    val featuredArtists: List<String> = emptyList(),
    val geniusPageUrl: String = "",
    val youtubeUrl: String = "",
    val annotations: List<GeniusLyricAnnotation> = emptyList()
) {
    val hasContent: Boolean
        get() = description.isNotBlank() ||
            producers.isNotEmpty() ||
            writers.isNotEmpty() ||
            annotations.isNotEmpty() ||
            geniusPageUrl.isNotBlank()
}

/**
 * 8. Official Genius API Provider (`https://api.genius.com`).
 *
 * Uses OAuth 2.0 Bearer authentication via `BuildConfig.GENIUS_ACCESS_TOKEN` (configured in the
 * AI Studio Secrets panel from `https://genius.com/api-clients`).
 *
 * Capabilities:
 * - Official song & artist search (`GET /search`)
 * - Artist discography (`GET /artists/{id}/songs`)
 * - Song story, release date, album, writer & producer credits (`GET /songs/{id}?text_format=plain`)
 * - Behind-the-Lyrics annotations (`GET /referents?song_id={id}&text_format=plain`)
 * - Verified external Genius lyrics link (strictly NO scraping of genius.com HTML pages)
 *
 * Licensing & security safeguards:
 * - Never streams copyrighted audio; honestly marks tracks as catalog metadata (`deliversFullLength = false`).
 * - Pins outbound links to `genius.com` / `youtube.com` and validates all URLs via [MediaUtils.isSafeExternalUrl].
 * - Never hardcodes API tokens; gracefully reports `NOT_CONFIGURED` until `GENIUS_ACCESS_TOKEN` is set.
 */
class GeniusMusicProvider(
    private val accessTokenProvider: () -> String = { readOptionalMusicSecret("GENIUS_ACCESS_TOKEN") },
    private val httpGet: suspend (url: String, headers: Map<String, String>) -> Pair<Int, String>? = { url, headers ->
        SafeProviderHttp.getJson(url = url, headers = headers)
    },
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter(
        maxRequestsPerWindow = 30,
        windowMs = 60_000L
    )
) : MusicProviderAdapter {

    override val providerId: String = PROVIDER_ID
    override val displayName: String = "Genius Official API"
    override val deliversFullLength: Boolean = false
    override val downloadPermitted: Boolean = false
    override val requiresCredentials: Boolean = true
    override val licensingNotes: String =
        "Official Genius API (api.genius.com) for worldwide song metadata, credits, song stories, " +
            "Behind-the-Lyrics annotations, and verified Genius lyrics links. Audio streaming is not provided by Genius."

    private fun currentToken(): String = accessTokenProvider().trim()

    override fun isConfigured(): Boolean = currentToken().isNotBlank()

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith(TRACK_ID_PREFIX) || track.audioProvider == providerId

    private fun authHeaders(token: String): Map<String, String> = mapOf(
        "Authorization" to "Bearer $token",
        "Accept" to "application/json"
    )

    override suspend fun checkHealth(): ProviderDescriptor = withContext(Dispatchers.IO) {
        val token = currentToken()
        if (token.isBlank()) {
            return@withContext ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.NOT_CONFIGURED,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                deliversFullLength = false,
                downloadPermitted = false,
                requiresCredentials = true,
                licensingNotes = licensingNotes,
                statusDetail = "Set GENIUS_ACCESS_TOKEN in AI Studio Secrets (from genius.com/api-clients) to enable Genius search, song credits & Behind-the-Lyrics annotations."
            )
        }
        val started = System.currentTimeMillis()
        val resp = runCatching {
            httpGet("$API_BASE/search?q=music", authHeaders(token))
        }.getOrNull()
        val availability = when {
            resp == null -> ProviderAvailability.TEMPORARILY_UNAVAILABLE
            resp.first == 401 || resp.first == 403 -> ProviderAvailability.AUTH_FAILED
            resp.first in 200..299 && resp.second.contains("\"response\"") -> ProviderAvailability.CONFIGURED
            else -> ProviderAvailability.TEMPORARILY_UNAVAILABLE
        }
        val detail = when (availability) {
            ProviderAvailability.CONFIGURED ->
                "Active — Official Genius song metadata, credits & Behind-the-Lyrics annotations ready."
            ProviderAvailability.AUTH_FAILED ->
                "GENIUS_ACCESS_TOKEN rejected by api.genius.com (HTTP ${resp?.first}). Verify your Client Access Token."
            else ->
                "Genius API temporarily unreachable."
        }
        ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = availability,
            playbackMethod = PlaybackMethod.UNAVAILABLE,
            deliversFullLength = false,
            downloadPermitted = false,
            requiresCredentials = true,
            licensingNotes = licensingNotes,
            statusDetail = detail,
            latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch = withContext(Dispatchers.IO) {
        val token = currentToken()
        val cleanQ = query.trim()
        if (token.isBlank() || cleanQ.length < 2 || !rateLimiter.tryAcquire("${providerId}_search")) {
            return@withContext ProviderSearchBatch(providerId, displayName)
        }
        val safeLimit = limit.coerceIn(1, 25)
        val encoded = encodeQuery(cleanQ)
        val resp = runCatching {
            httpGet("$API_BASE/search?q=$encoded", authHeaders(token))
        }.getOrNull() ?: return@withContext ProviderSearchBatch(
            providerId = providerId,
            providerName = displayName,
            error = "Genius API unreachable"
        )

        if (resp.first == 401 || resp.first == 403) {
            return@withContext ProviderSearchBatch(
                providerId = providerId,
                providerName = displayName,
                error = "Invalid GENIUS_ACCESS_TOKEN"
            )
        }
        if (resp.first !in 200..299 || resp.second.isBlank()) {
            return@withContext ProviderSearchBatch(
                providerId = providerId,
                providerName = displayName,
                error = "Genius search returned HTTP ${resp.first}"
            )
        }

        val (songs, artists) = parseSearchHits(resp.second, safeLimit)
        ProviderSearchBatch(
            providerId = providerId,
            providerName = displayName,
            songs = songs,
            artists = artists
        )
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> = emptyList()

    override suspend fun fetchArtistTracks(artistId: String, artistName: String, limit: Int): List<ProviderTrackResult> =
        withContext(Dispatchers.IO) {
            val token = currentToken()
            if (token.isBlank()) return@withContext emptyList()
            val rawId = artistId.removePrefix(ARTIST_ID_PREFIX).trim()
            if (rawId.isNotBlank() && rawId.all { it.isDigit() } && rateLimiter.tryAcquire("${providerId}_artist")) {
                val safeLimit = limit.coerceIn(1, 25)
                val resp = runCatching {
                    httpGet("$API_BASE/artists/$rawId/songs?sort=popularity&per_page=$safeLimit", authHeaders(token))
                }.getOrNull()
                if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                    val parsed = parseArtistSongs(resp.second, safeLimit)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
            if (artistName.isNotBlank()) search(artistName, limit).songs else emptyList()
        }

    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? {
        if (!supportsTrack(track)) return null
        return StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = PlaybackMethod.UNAVAILABLE,
            primaryUrl = "",
            playable = false,
            notice = "Genius provides official song metadata, credits, and Behind-the-Lyrics annotations rather than audio streams. Use Play Authorized Match or Official YouTube handoff."
        )
    }

    /**
     * Fetches official song story, producer/writer credits, Behind-the-Lyrics annotations,
     * and verified Genius lyrics link for any track currently playing in VYBES Music.
     */
    suspend fun fetchSongInsights(
        title: String,
        artistName: String,
        trackId: String = ""
    ): GeniusSongInsights? = withContext(Dispatchers.IO) {
        val token = currentToken()
        if (token.isBlank() || !rateLimiter.tryAcquire("${providerId}_insights")) return@withContext null

        val directId = trackId.takeIf { it.startsWith(TRACK_ID_PREFIX) }
            ?.removePrefix(TRACK_ID_PREFIX)
            ?.toLongOrNull()

        val resolvedSongId = directId ?: findBestSongId(title, artistName, token) ?: return@withContext null

        coroutineScope {
            val songJob = async {
                runCatching {
                    httpGet("$API_BASE/songs/$resolvedSongId?text_format=plain", authHeaders(token))
                }.getOrNull()
            }
            val referentsJob = async {
                runCatching {
                    httpGet(
                        "$API_BASE/referents?song_id=$resolvedSongId&text_format=plain&per_page=6",
                        authHeaders(token)
                    )
                }.getOrNull()
            }

            val songResp = songJob.await()
            val referentsResp = referentsJob.await()
            if (songResp == null || songResp.first !in 200..299 || songResp.second.isBlank()) {
                return@coroutineScope null
            }

            val annotations = if (referentsResp != null && referentsResp.first in 200..299) {
                parseReferents(referentsResp.second)
            } else {
                emptyList()
            }
            parseSongDetails(songResp.second, annotations)
        }
    }

    private suspend fun findBestSongId(title: String, artistName: String, token: String): Long? {
        val cleanTitle = title.replace(Regex("\\s*[(\\[].*?[)\\]]"), "").trim()
        val cleanArtist = artistName.substringBefore(",").substringBefore("&").trim()
        val q = "$cleanTitle $cleanArtist".trim()
        if (q.length < 2) return null
        val resp = runCatching {
            httpGet("$API_BASE/search?q=${encodeQuery(q)}", authHeaders(token))
        }.getOrNull() ?: return null
        if (resp.first !in 200..299 || resp.second.isBlank()) return null

        val root = runCatching { JSONObject(resp.second) }.getOrNull() ?: return null
        val hits = root.optJSONObject("response")?.optJSONArray("hits") ?: return null
        val normTitle = cleanTitle.lowercase(Locale.US)
        val normArtist = cleanArtist.lowercase(Locale.US)

        var bestId: Long? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until hits.length()) {
            val hit = hits.optJSONObject(i) ?: continue
            if (!hit.optString("type").equals("song", ignoreCase = true)) continue
            val result = hit.optJSONObject("result") ?: continue
            val id = result.optLong("id", 0L)
            if (id <= 0L) continue
            val hitTitle = result.optString("title", "").lowercase(Locale.US)
            val hitArtist = result.optString("artist_names", "")
                .ifBlank { result.optJSONObject("primary_artist")?.optString("name", "").orEmpty() }
                .lowercase(Locale.US)
            var score = 0
            if (hitTitle == normTitle) score += 50 else if (hitTitle.contains(normTitle) || normTitle.contains(hitTitle)) score += 25
            if (normArtist.isNotBlank() && (hitArtist.contains(normArtist) || normArtist.contains(hitArtist))) score += 35
            if (score > bestScore) {
                bestScore = score
                bestId = id
            }
        }
        return if (bestScore > 0) bestId else null
    }

    internal fun parseSearchHits(rawJson: String, limit: Int): Pair<List<ProviderTrackResult>, List<MusicArtist>> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList<ProviderTrackResult>() to emptyList()
        val hits = root.optJSONObject("response")?.optJSONArray("hits") ?: return emptyList<ProviderTrackResult>() to emptyList()
        val songs = mutableListOf<ProviderTrackResult>()
        val artists = mutableListOf<MusicArtist>()
        val seenArtistIds = HashSet<String>()

        for (i in 0 until hits.length()) {
            if (songs.size >= limit) break
            val hit = hits.optJSONObject(i) ?: continue
            if (!hit.optString("type").equals("song", ignoreCase = true)) continue
            val result = hit.optJSONObject("result") ?: continue
            val parsed = parseSongSummaryObject(result) ?: continue
            songs.add(parsed.first)
            parsed.second?.let { artist ->
                if (seenArtistIds.add(artist.id)) artists.add(artist)
            }
        }
        return songs to artists
    }

    private fun parseArtistSongs(rawJson: String, limit: Int): List<ProviderTrackResult> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val songsArr = root.optJSONObject("response")?.optJSONArray("songs") ?: return emptyList()
        val out = mutableListOf<ProviderTrackResult>()
        for (i in 0 until songsArr.length()) {
            if (out.size >= limit) break
            val obj = songsArr.optJSONObject(i) ?: continue
            parseSongSummaryObject(obj)?.first?.let { out.add(it) }
        }
        return out
    }

    private fun parseSongSummaryObject(obj: JSONObject): Pair<ProviderTrackResult, MusicArtist?>? {
        val songId = obj.optLong("id", 0L)
        val title = obj.optString("title", "").trim()
        if (songId <= 0L || title.isBlank()) return null

        val primaryArtistObj = obj.optJSONObject("primary_artist")
        val primaryArtistId = primaryArtistObj?.optLong("id", 0L) ?: 0L
        val primaryArtistName = primaryArtistObj?.optString("name", "")?.trim().orEmpty()
        val artistNames = obj.optString("artist_names", "").trim()
            .ifBlank { primaryArtistName }
            .ifBlank { "Unknown Artist" }

        val artworkUrl = firstSafeHttpsUrl(
            obj.optString("song_art_image_url", ""),
            obj.optString("header_image_url", ""),
            obj.optString("song_art_image_thumbnail_url", "")
        )
        val geniusPageUrl = validateGeniusUrl(obj.optString("url", ""))
        val releaseDate = obj.optString("release_date_for_display", "").trim()
        val pageViews = obj.optJSONObject("stats")?.optLong("pageviews", 0L) ?: 0L

        val safeArtistId = if (primaryArtistId > 0L) {
            "$ARTIST_ID_PREFIX$primaryArtistId"
        } else {
            "$ARTIST_ID_PREFIX${slugify(artistNames)}"
        }

        val track = VybesTrack(
            id = "$TRACK_ID_PREFIX$songId",
            title = title,
            artistId = safeArtistId,
            artistName = artistNames,
            albumTitle = "Genius Catalog",
            genre = "Global",
            language = "Global",
            region = "Global",
            country = "Global",
            artworkUrl = artworkUrl,
            audioUrl = "",
            fullAudioUrl = "",
            streamType = VybesTrack.STREAM_TYPE_METADATA_ONLY,
            audioProvider = providerId,
            durationMs = 0L,
            releaseDate = releaseDate,
            licenseType = "GENIUS_OFFICIAL_METADATA",
            licenseUrl = geniusPageUrl,
            copyrightOwner = artistNames,
            attributionText = "Song metadata & annotations via Genius (genius.com)",
            rightsVerified = false,
            streamingAllowed = false,
            downloadAllowed = false,
            status = "METADATA_ONLY",
            playsCount = pageViews
        )

        val artist = primaryArtistObj?.let { a ->
            val name = a.optString("name", "").trim()
            if (name.isBlank()) null else MusicArtist(
                id = safeArtistId,
                name = name,
                avatarUrl = firstSafeHttpsUrl(a.optString("image_url", ""), artworkUrl),
                bio = "Verified artist metadata on Genius (genius.com)",
                verified = a.optBoolean("is_verified", false)
            )
        }

        val result = ProviderTrackResult(
            sourceId = songId.toString(),
            providerId = providerId,
            providerName = displayName,
            track = track,
            playbackMethod = PlaybackMethod.UNAVAILABLE,
            playable = false,
            unavailabilityReason = "Genius provides official song info, credits & lyrics annotations — tap Play Authorized Match or Official YouTube for audio.",
            usageRestrictions = "Official Genius API metadata (genius.com)."
        )
        return result to artist
    }

    internal fun parseSongDetails(rawJson: String, annotations: List<GeniusLyricAnnotation>): GeniusSongInsights? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val song = root.optJSONObject("response")?.optJSONObject("song") ?: return null
        val id = song.optLong("id", 0L)
        val title = song.optString("title", "").trim()
        if (id <= 0L || title.isBlank()) return null

        val artistName = song.optString("artist_names", "").trim()
            .ifBlank { song.optJSONObject("primary_artist")?.optString("name", "").orEmpty().trim() }
            .ifBlank { "Unknown Artist" }
        val albumName = song.optJSONObject("album")?.optString("name", "")?.trim().orEmpty()
        val releaseDate = song.optString("release_date_for_display", "").trim()
        val description = song.optJSONObject("description")?.optString("plain", "")?.trim().orEmpty()
            .takeUnless { it == "?" || it.equals("null", ignoreCase = true) }
            .orEmpty()

        val producers = extractArtistNamesArray(song.optJSONArray("producer_artists"))
        val writers = extractArtistNamesArray(song.optJSONArray("writer_artists"))
        val featured = extractArtistNamesArray(song.optJSONArray("featured_artists"))
        val geniusPageUrl = validateGeniusUrl(song.optString("url", ""))
        val youtubeUrl = extractValidatedYouTubeUrl(song.optJSONArray("media"))

        return GeniusSongInsights(
            songId = id,
            title = title,
            artistName = artistName,
            albumName = albumName,
            releaseDate = releaseDate,
            description = description,
            producers = producers,
            writers = writers,
            featuredArtists = featured,
            geniusPageUrl = geniusPageUrl,
            youtubeUrl = youtubeUrl,
            annotations = annotations
        )
    }

    internal fun parseReferents(rawJson: String): List<GeniusLyricAnnotation> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val referents = root.optJSONObject("response")?.optJSONArray("referents") ?: return emptyList()
        val out = mutableListOf<GeniusLyricAnnotation>()
        for (i in 0 until referents.length()) {
            val ref = referents.optJSONObject(i) ?: continue
            val fragment = ref.optString("fragment", "").trim()
            val annotationsArr = ref.optJSONArray("annotations") ?: continue
            val firstAnn = annotationsArr.optJSONObject(0) ?: continue
            val bodyPlain = firstAnn.optJSONObject("body")?.optString("plain", "")?.trim().orEmpty()
            val verified = firstAnn.optBoolean("verified", false)
            if (fragment.isNotBlank() && bodyPlain.isNotBlank()) {
                out.add(
                    GeniusLyricAnnotation(
                        lyricFragment = fragment.take(180),
                        explanation = bodyPlain.take(420),
                        verifiedByArtist = verified
                    )
                )
            }
        }
        return out
    }

    private fun extractArtistNamesArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val name = arr.optJSONObject(i)?.optString("name", "")?.trim().orEmpty()
            if (name.isNotBlank()) out.add(name)
        }
        return out.distinct()
    }

    private fun extractValidatedYouTubeUrl(mediaArr: JSONArray?): String {
        if (mediaArr == null) return ""
        for (i in 0 until mediaArr.length()) {
            val item = mediaArr.optJSONObject(i) ?: continue
            if (!item.optString("provider", "").equals("youtube", ignoreCase = true)) continue
            val rawUrl = MediaUtils.normalizeHttpsUrl(item.optString("url", "").trim())
            if (rawUrl.isNotBlank() && MediaUtils.isSafeExternalUrl(rawUrl)) {
                val host = runCatching { URI(rawUrl).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
                if (host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be") {
                    return rawUrl
                }
            }
        }
        return ""
    }

    private fun validateGeniusUrl(raw: String): String {
        val normalized = MediaUtils.normalizeHttpsUrl(raw.trim())
        if (normalized.isBlank() || !MediaUtils.isSafeExternalUrl(normalized)) return ""
        val host = runCatching { URI(normalized).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
        return if (host == "genius.com" || host.endsWith(".genius.com")) normalized else ""
    }

    private fun firstSafeHttpsUrl(vararg rawUrls: String): String =
        rawUrls.asSequence()
            .map { MediaUtils.normalizeHttpsUrl(it.trim()) }
            .firstOrNull { it.isNotBlank() && MediaUtils.isSafeExternalUrl(it) }
            .orEmpty()

    private fun slugify(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "artist" }.take(48)

    private fun encodeQuery(raw: String): String =
        runCatching { URLEncoder.encode(raw, "UTF-8") }.getOrDefault(raw)

    companion object {
        const val PROVIDER_ID = "GENIUS_OFFICIAL_API"
        const val TRACK_ID_PREFIX = "gn_track_"
        const val ARTIST_ID_PREFIX = "gn_artist_"
        const val API_BASE = "https://api.genius.com"
    }
}
