package com.example.music.provider

import com.example.data.MediaUtils
import com.example.data.VybesOriginalsCatalog
import com.example.data.distribution.VybesRightsEngine
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared safe HTTPS JSON fetcher for authorized music provider APIs.
 */
internal object SafeProviderHttp {
    suspend fun getJson(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 7_000,
        readTimeoutMs: Int = 10_000
    ): Pair<Int, String>? = withContext(Dispatchers.IO) {
        if (!MediaUtils.isSafeExternalUrl(url) || StreamSecurityGuard.isUnauthorizedScrapingHost(url)) {
            return@withContext null
        }
        runCatching {
            val conn = MediaUtils.openSafeHttpsConnection(
                initialUrl = url,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                headers = mapOf(
                    "Accept" to "application/json",
                    "User-Agent" to "VybesMusicAndroid/4.0 (Media3)"
                ) + headers
            ) ?: return@runCatching null
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                code to body
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun postJson(
        url: String,
        bodyJson: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 7_000,
        readTimeoutMs: Int = 10_000
    ): Pair<Int, String>? = withContext(Dispatchers.IO) {
        if (!MediaUtils.isSafeExternalUrl(url) || StreamSecurityGuard.isUnauthorizedScrapingHost(url)) {
            return@withContext null
        }
        runCatching {
            val conn = (java.net.URL(url).openConnection() as? javax.net.ssl.HttpsURLConnection)
                ?: return@runCatching null
            conn.requestMethod = "POST"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = false
            conn.doOutput = true
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("User-Agent", "VybesMusicAndroid/4.0 (Media3)")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            try {
                conn.outputStream.use { os ->
                    os.write(bodyJson.toByteArray(Charsets.UTF_8))
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                code to body
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}

/**
 * 1. Owner-Uploaded & VYBES Originals Catalog Provider.
 * Supplies built-in VYBES Originals plus Owner/Admin-published Firestore tracks with full-length
 * streaming, HLS adaptive manifests, and authorized offline downloads.
 */
class OwnerCatalogProvider(
    private val cloudTracksProvider: () -> List<VybesTrack> = { emptyList() },
    private val cloudArtistsProvider: () -> List<MusicArtist> = { emptyList() },
    private val cloudAlbumsProvider: () -> List<MusicAlbum> = { emptyList() }
) : MusicProviderAdapter {

    override val providerId: String = "VYBES_OWNER_CATALOG"
    override val displayName: String = "VYBES Originals & Owner Studio"
    override val deliversFullLength: Boolean = true
    override val downloadPermitted: Boolean = true
    override val requiresCredentials: Boolean = false
    override val licensingNotes: String =
        "Owned and directly published by VYBES Studio & authorized admins. Full-length streaming and offline downloads permitted."

    override fun isConfigured(): Boolean = true

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.isOriginalCatalogTrack() ||
            track.audioProvider == providerId ||
            track.audioProvider == "VYBES_ORIGINALS" ||
            track.audioProvider == "VYBES_ARTIST_DIRECT" ||
            track.audioProvider == "VYBES_ADMIN_UPLOAD" ||
            (!track.id.startsWith("aud_track_") &&
                !track.id.startsWith("ia_track_") &&
                !track.id.startsWith("jam_track_") &&
                !track.id.startsWith("yt_track_") &&
                !track.id.startsWith("js_track_") &&
                !track.isPreviewOnly() &&
                track.primaryStreamUrl().isNotBlank())

    private fun allCatalogTracks(): List<VybesTrack> =
        (cloudTracksProvider() + VybesOriginalsCatalog.tracks)
            .distinctBy { it.id }
            .filter { !it.takedownActive && !it.isPreviewOnly() }

    override suspend fun checkHealth(): ProviderDescriptor = ProviderDescriptor(
        providerId = providerId,
        displayName = displayName,
        availability = ProviderAvailability.CONFIGURED,
        playbackMethod = PlaybackMethod.STUDIO_ORIGINAL,
        deliversFullLength = true,
        downloadPermitted = true,
        requiresCredentials = false,
        licensingNotes = licensingNotes,
        statusDetail = "Active — ${allCatalogTracks().size} authorized studio & owner tracks ready.",
        latencyMs = 1L
    )

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch {
        val q = query.trim().lowercase(Locale.US)
        val tracks = allCatalogTracks().filter { t ->
            q.isBlank() ||
                t.title.lowercase(Locale.US).contains(q) ||
                t.artistName.lowercase(Locale.US).contains(q) ||
                t.albumTitle.lowercase(Locale.US).contains(q) ||
                t.genre.lowercase(Locale.US).contains(q) ||
                t.mood.lowercase(Locale.US).contains(q)
        }.take(limit).map { toProviderResult(it) }

        val artists = (cloudArtistsProvider() + VybesOriginalsCatalog.artists)
            .distinctBy { it.id }
            .filter { q.isBlank() || it.name.lowercase(Locale.US).contains(q) || it.genre.lowercase(Locale.US).contains(q) }
            .take(limit)

        val albums = (cloudAlbumsProvider() + VybesOriginalsCatalog.albums)
            .distinctBy { it.id }
            .filter { q.isBlank() || it.title.lowercase(Locale.US).contains(q) || it.artistName.lowercase(Locale.US).contains(q) }
            .take(limit)

        return ProviderSearchBatch(
            providerId = providerId,
            providerName = displayName,
            songs = tracks,
            artists = artists,
            albums = albums
        )
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> =
        allCatalogTracks().take(limit).map { toProviderResult(it) }

    override suspend fun fetchArtistTracks(artistId: String, artistName: String, limit: Int): List<ProviderTrackResult> =
        allCatalogTracks().filter {
            it.artistId == artistId || (artistName.isNotBlank() && it.artistName.equals(artistName, ignoreCase = true))
        }.take(limit).map { toProviderResult(it) }

    override suspend fun fetchAlbumTracks(albumId: String, albumTitle: String, limit: Int): List<ProviderTrackResult> =
        allCatalogTracks().filter {
            it.albumId == albumId || (albumTitle.isNotBlank() && it.albumTitle.equals(albumTitle, ignoreCase = true))
        }.take(limit).map { toProviderResult(it) }

    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? {
        if (!supportsTrack(track)) return null
        val decision = VybesRightsEngine.evaluatePlayability(track, userTerritory = territoryIso)
        if (!decision.playable) {
            return StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                primaryUrl = "",
                playable = false,
                notice = decision.reason
            )
        }
        val url = track.resolvedStreamUrlForQuality(preferredQuality)
        val validation = StreamSecurityGuard.validateStreamUrl(url)
        val method = when {
            track.isOriginalCatalogTrack() -> PlaybackMethod.STUDIO_ORIGINAL
            url.contains(".m3u8", ignoreCase = true) -> PlaybackMethod.HLS_ADAPTIVE
            else -> PlaybackMethod.DIRECT_HTTPS_STREAM
        }
        return StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = if (validation.valid) method else PlaybackMethod.UNAVAILABLE,
            primaryUrl = if (validation.valid) url else "",
            fallbackUrls = track.fallbackAudioUrls.filter { StreamSecurityGuard.validateStreamUrl(it).valid },
            qualityUrls = track.qualityUrls.filterValues { StreamSecurityGuard.validateStreamUrl(it).valid },
            activeQualityTier = preferredQuality.ifBlank { "AUTO" },
            playable = validation.valid,
            expiresAtEpochMs = validation.expiresAtEpochMs,
            notice = validation.reason
        )
    }

    private fun toProviderResult(track: VybesTrack): ProviderTrackResult {
        val method = when {
            track.isOriginalCatalogTrack() -> PlaybackMethod.STUDIO_ORIGINAL
            track.hlsManifestUrl.isNotBlank() -> PlaybackMethod.HLS_ADAPTIVE
            else -> PlaybackMethod.DIRECT_HTTPS_STREAM
        }
        val playable = StreamSecurityGuard.evaluateTrackRights(track)
        return ProviderTrackResult(
            sourceId = track.id,
            providerId = providerId,
            providerName = displayName,
            track = track,
            playbackMethod = if (playable) method else PlaybackMethod.UNAVAILABLE,
            playable = playable,
            unavailabilityReason = if (playable) null else "Pending rights approval",
            usageRestrictions = licensingNotes
        )
    }
}

/**
 * 2. Official Audius Open Streaming Protocol Provider.
 * Zero API key required; delivers verified independent full-length audio streams with
 * automatic multi-node failover mirrors.
 */
class AudiusMusicProvider(
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter()
) : MusicProviderAdapter {

    override val providerId: String = "AUDIUS_OPEN_PROTOCOL"
    override val displayName: String = "Audius Open Protocol"
    override val deliversFullLength: Boolean = true
    override val downloadPermitted: Boolean = false
    override val requiresCredentials: Boolean = false
    override val licensingNotes: String =
        "Independent artist streams delivered via official Audius discovery nodes. Full-length streaming authorized; offline export disabled unless artist grants download rights."

    private val nodes = listOf(
        "https://discoveryprovider.audius.co",
        "https://discoveryprovider2.audius.co",
        "https://audius-discovery-1.cultur3stake.com"
    )

    @Volatile
    private var activeNode: String = nodes.first()
    private val cachedTracks = ConcurrentHashMap<String, VybesTrack>()

    override fun isConfigured(): Boolean = true

    override fun supportsTrack(track: VybesTrack): Boolean =
        !track.isPreviewOnly() && (
            track.id.startsWith("aud_track_") ||
                track.audioProvider == providerId ||
                track.audioProvider == "AUDIUS_FULL_STREAM" ||
                track.primaryStreamUrl().contains("audius", ignoreCase = true)
            )

    override suspend fun checkHealth(): ProviderDescriptor {
        val started = System.currentTimeMillis()
        for (node in nodes) {
            val resp = SafeProviderHttp.getJson("$node/v1/tracks/trending?app_name=VYBES_MUSIC&limit=1")
            if (resp != null && resp.first in 200..299 && resp.second.contains("\"data\"")) {
                activeNode = node
                return ProviderDescriptor(
                    providerId = providerId,
                    displayName = displayName,
                    availability = ProviderAvailability.CONFIGURED,
                    playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                    deliversFullLength = true,
                    downloadPermitted = false,
                    requiresCredentials = false,
                    licensingNotes = licensingNotes,
                    statusDetail = "Connected to ${URIHost(node)} — full-length streaming ready.",
                    latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                )
            }
        }
        return ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = ProviderAvailability.TEMPORARILY_UNAVAILABLE,
            playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
            deliversFullLength = true,
            downloadPermitted = false,
            requiresCredentials = false,
            licensingNotes = licensingNotes,
            statusDetail = "Audius discovery nodes temporarily unreachable — will retry automatically.",
            latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch {
        val cleanQ = query.trim()
        if (cleanQ.isBlank() || !rateLimiter.tryAcquire("${providerId}_search")) {
            return ProviderSearchBatch(providerId, displayName)
        }
        val encoded = runCatching { URLEncoder.encode(cleanQ, "UTF-8") }.getOrDefault(cleanQ)
        val resp = fetchFromHealthyNode("/v1/tracks/search?query=$encoded&app_name=VYBES_MUSIC&limit=${limit.coerceIn(1, 35)}")
            ?: return ProviderSearchBatch(providerId, displayName, error = "Audius search unavailable")
        val tracks = parseTracksJson(resp, activeNode)
        val artists = tracks.map { t ->
            MusicArtist(
                id = t.artistId,
                name = t.artistName,
                avatarUrl = t.artworkUrl,
                genre = t.genre,
                verified = true
            )
        }.distinctBy { it.id }
        return ProviderSearchBatch(
            providerId = providerId,
            providerName = displayName,
            songs = tracks.map { wrapTrack(it) },
            artists = artists
        )
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> {
        if (!rateLimiter.tryAcquire("${providerId}_trending")) return emptyList()
        val resp = fetchFromHealthyNode("/v1/tracks/trending?app_name=VYBES_MUSIC&limit=${limit.coerceIn(1, 30)}")
            ?: return emptyList()
        return parseTracksJson(resp, activeNode).map { wrapTrack(it) }
    }

    override suspend fun fetchArtistTracks(artistId: String, artistName: String, limit: Int): List<ProviderTrackResult> {
        val rawId = artistId.removePrefix("aud_artist_").trim()
        if (rawId.isNotBlank() && rateLimiter.tryAcquire("${providerId}_artist")) {
            val resp = fetchFromHealthyNode("/v1/users/$rawId/tracks?app_name=VYBES_MUSIC&limit=${limit.coerceIn(1, 30)}")
            if (resp != null) {
                val parsed = parseTracksJson(resp, activeNode)
                if (parsed.isNotEmpty()) return parsed.map { wrapTrack(it) }
            }
        }
        return if (artistName.isNotBlank()) search(artistName, limit).songs else emptyList()
    }

    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? {
        if (!supportsTrack(track)) return null
        val rawId = track.id.removePrefix("aud_track_").trim()
        val primary = track.primaryStreamUrl().ifBlank {
            if (rawId.isNotBlank()) "$activeNode/v1/tracks/$rawId/stream?app_name=VYBES_MUSIC" else ""
        }
        val mirrors = buildList {
            if (rawId.isNotBlank()) {
                nodes.forEach { node ->
                    val mirror = "$node/v1/tracks/$rawId/stream?app_name=VYBES_MUSIC"
                    if (mirror != primary && StreamSecurityGuard.validateStreamUrl(mirror).valid) add(mirror)
                }
            }
            track.fallbackAudioUrls.forEach { fb ->
                if (fb != primary && StreamSecurityGuard.validateStreamUrl(fb).valid) add(fb)
            }
        }.distinct()

        val validation = StreamSecurityGuard.validateStreamUrl(primary)
        return StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = if (validation.valid) PlaybackMethod.DIRECT_HTTPS_STREAM else PlaybackMethod.UNAVAILABLE,
            primaryUrl = if (validation.valid) primary else "",
            fallbackUrls = mirrors,
            qualityUrls = mapOf("STANDARD_128" to primary, "HIGH_256" to primary),
            activeQualityTier = preferredQuality.ifBlank { "AUTO" },
            playable = validation.valid,
            notice = validation.reason
        )
    }

    private suspend fun fetchFromHealthyNode(path: String): String? {
        val ordered = listOf(activeNode) + nodes.filterNot { it == activeNode }
        for (node in ordered) {
            val resp = SafeProviderHttp.getJson("$node$path")
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                activeNode = node
                return resp.second
            }
        }
        return null
    }

    internal fun parseTracksJson(jsonText: String, host: String): List<VybesTrack> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<VybesTrack>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawId = item.optString("id").trim()
            val title = item.optString("title").trim()
            if (rawId.isBlank() || title.isBlank()) continue
            if (item.optBoolean("is_stream_gated", false)) continue
            val durationSec = item.optLong("duration", 0L)
            if (durationSec in 1L..32L) continue // Skip micro clips
            val user = item.optJSONObject("user")
            val artistName = user?.optString("name")?.trim().orEmpty().ifBlank { "Independent Artist" }
            val rawArtistId = user?.optString("id")?.trim().orEmpty().ifBlank { artistName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_") }
            val artworkObj = item.optJSONObject("artwork")
            val artworkUrl = MediaUtils.normalizeHttpsUrl(
                artworkObj?.optString("480x480")?.ifBlank { null }
                    ?: artworkObj?.optString("1000x1000")?.ifBlank { null }
                    ?: artworkObj?.optString("150x150").orEmpty()
            )
            val streamUrl = "$host/v1/tracks/$rawId/stream?app_name=VYBES_MUSIC"
            val fallbacks = nodes.filterNot { it == host }.map { "$it/v1/tracks/$rawId/stream?app_name=VYBES_MUSIC" }
            val genre = item.optString("genre").trim().ifBlank { "Electronic" }
            val mood = item.optString("mood").trim().ifBlank { "Vibe" }
            val downloadable = item.optBoolean("is_downloadable", false)
            val releaseDate = item.optString("release_date").take(10)
            val plays = item.optLong("play_count", 0L).coerceAtLeast(0L)
            val likes = item.optLong("favorite_count", 0L).coerceAtLeast(0L)

            val track = VybesTrack(
                id = "aud_track_$rawId",
                title = title,
                artistId = "aud_artist_$rawArtistId",
                artistName = artistName,
                albumTitle = "Single",
                genre = genre,
                mood = mood,
                language = "English",
                country = "Global",
                region = "Global",
                artworkUrl = artworkUrl,
                audioUrl = streamUrl,
                fullAudioUrl = streamUrl,
                fallbackAudioUrls = fallbacks,
                audioQuality = "HIGH_256",
                availableQualities = listOf("AUTO", "STANDARD_128", "HIGH_256"),
                streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
                audioProvider = providerId,
                durationMs = if (durationSec > 0L) durationSec * 1_000L else 180_000L,
                releaseDate = releaseDate,
                licenseType = "AUDIUS_OPEN_LICENSE",
                copyrightOwner = artistName,
                attributionText = "Streamed via Audius Open Protocol · $artistName",
                rightsVerified = true,
                streamingAllowed = true,
                downloadAllowed = downloadable,
                status = "APPROVED",
                playsCount = plays,
                likesCount = likes
            )
            cachedTracks[track.id] = track
            out.add(track)
        }
        return out
    }

    private fun wrapTrack(track: VybesTrack) = ProviderTrackResult(
        sourceId = track.id,
        providerId = providerId,
        providerName = displayName,
        track = track,
        playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
        playable = true,
        usageRestrictions = licensingNotes
    )

    private fun URIHost(url: String): String =
        runCatching { java.net.URI(url).host ?: url }.getOrDefault(url)
}

/**
 * 3. Internet Archive Public-Domain & Creative Commons Audio Provider (`archive.org`).
 * Zero API key required; searches official public-domain / CC audio recordings and resolves
 * direct full-length MP3/OGG/FLAC files with legitimate download & streaming permissions.
 */
class InternetArchiveMusicProvider(
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter()
) : MusicProviderAdapter {

    override val providerId: String = "INTERNET_ARCHIVE_OPEN"
    override val displayName: String = "Internet Archive Open Audio"
    override val deliversFullLength: Boolean = true
    override val downloadPermitted: Boolean = true
    override val requiresCredentials: Boolean = false
    override val licensingNotes: String =
        "Public domain and Creative Commons recordings from Internet Archive (archive.org). Full-length streaming and offline caching permitted where license allows."

    private val resolvedUrlCache = ConcurrentHashMap<String, String>()

    override fun isConfigured(): Boolean = true

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith("ia_track_") || track.audioProvider == providerId

    override suspend fun checkHealth(): ProviderDescriptor {
        val start = System.currentTimeMillis()
        val url = "https://archive.org/advancedsearch.php?q=mediatype:audio+AND+collection:opensource_audio&fl[]=identifier,title,creator&rows=1&output=json"
        val resp = SafeProviderHttp.getJson(url)
        val ok = resp != null && resp.first in 200..299 && resp.second.contains("\"docs\"")
        return ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = if (ok) ProviderAvailability.CONFIGURED else ProviderAvailability.TEMPORARILY_UNAVAILABLE,
            playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
            deliversFullLength = true,
            downloadPermitted = true,
            requiresCredentials = false,
            licensingNotes = licensingNotes,
            statusDetail = if (ok) "Connected to archive.org open audio catalog." else "Internet Archive temporarily unreachable.",
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch {
        val cleanQ = query.trim()
        if (cleanQ.isBlank() || !rateLimiter.tryAcquire("${providerId}_search")) {
            return ProviderSearchBatch(providerId, displayName)
        }
        val safeQuery = cleanQ.replace(Regex("[^a-zA-Z0-9\\s\\-]"), " ").trim()
        if (safeQuery.isBlank()) return ProviderSearchBatch(providerId, displayName)
        val expr = "mediatype:audio AND (collection:opensource_audio OR collection:netlabels) AND ($safeQuery)"
        val encoded = runCatching { URLEncoder.encode(expr, "UTF-8") }.getOrDefault(safeQuery)
        val url = "https://archive.org/advancedsearch.php?q=$encoded&fl[]=identifier,title,creator,downloads,licenseurl,date&sort[]=downloads+desc&rows=${limit.coerceIn(1, 15)}&output=json"
        val resp = SafeProviderHttp.getJson(url) ?: return ProviderSearchBatch(providerId, displayName, error = "Archive search failed")
        if (resp.first !in 200..299) return ProviderSearchBatch(providerId, displayName, error = "HTTP ${resp.first}")
        val tracks = parseSearchDocs(resp.second)
        return ProviderSearchBatch(
            providerId = providerId,
            providerName = displayName,
            songs = tracks.map { wrap(it) }
        )
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> {
        if (!rateLimiter.tryAcquire("${providerId}_discover")) return emptyList()
        val expr = "mediatype:audio AND collection:netlabels"
        val encoded = runCatching { URLEncoder.encode(expr, "UTF-8") }.getOrDefault("mediatype:audio")
        val url = "https://archive.org/advancedsearch.php?q=$encoded&fl[]=identifier,title,creator,downloads,licenseurl,date&sort[]=downloads+desc&rows=${limit.coerceIn(1, 12)}&output=json"
        val resp = SafeProviderHttp.getJson(url) ?: return emptyList()
        if (resp.first !in 200..299) return emptyList()
        return parseSearchDocs(resp.second).map { wrap(it) }
    }

    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? {
        if (!supportsTrack(track)) return null
        val identifier = track.id.removePrefix("ia_track_").trim()
        if (identifier.isBlank()) return null

        val cached = resolvedUrlCache[identifier]
        val resolvedDirect = cached ?: fetchPrimaryAudioFileUrl(identifier)?.also { resolvedUrlCache[identifier] = it }
        val fallbackDirect = track.primaryStreamUrl().takeIf { !it.endsWith(".m3u", ignoreCase = true) }
        val streamUrl = resolvedDirect ?: fallbackDirect.orEmpty()

        val validation = if (streamUrl.isNotBlank()) StreamSecurityGuard.validateStreamUrl(streamUrl)
        else StreamSecurityGuard.ValidationOutcome(valid = false, reason = "No playable MP3/M4A/OGG/FLAC audio file found in this archive item.")

        return StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = if (validation.valid) PlaybackMethod.DIRECT_HTTPS_STREAM else PlaybackMethod.UNAVAILABLE,
            primaryUrl = if (validation.valid) streamUrl else "",
            activeQualityTier = preferredQuality.ifBlank { "ORIGINAL" },
            playable = validation.valid,
            notice = if (validation.valid) null else (validation.reason ?: "No playable MP3/OGG/FLAC audio file found in this archive item.")
        )
    }

    internal suspend fun fetchPrimaryAudioFileUrl(identifier: String): String? {
        val safeId = identifier.replace(Regex("[^a-zA-Z0-9._\\-]"), "")
        if (safeId.isBlank()) return null
        val resp = SafeProviderHttp.getJson("https://archive.org/metadata/$safeId") ?: return null
        if (resp.first !in 200..299) return null
        return extractPlayableAudioUrlFromMetadata(safeId, resp.second)
    }

    internal fun extractPlayableAudioUrlFromMetadata(identifier: String, metadataJson: String): String? {
        val root = runCatching { JSONObject(metadataJson) }.getOrNull() ?: return null
        val files = root.optJSONArray("files") ?: return null
        val preferredExts = listOf(".mp3", ".m4a", ".ogg", ".flac")
        for (ext in preferredExts) {
            for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                val name = f.optString("name").trim()
                if (name.lowercase(Locale.US).endsWith(ext) && !name.contains("_64kb")) {
                    val encodedName = name.split('/').joinToString("/") { seg ->
                        runCatching { URLEncoder.encode(seg, "UTF-8").replace("+", "%20") }.getOrDefault(seg)
                    }
                    return "https://archive.org/download/$identifier/$encodedName"
                }
            }
        }
        return null
    }

    internal fun parseSearchDocs(jsonText: String): List<VybesTrack> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val docs = root.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        val out = mutableListOf<VybesTrack>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            val id = doc.optString("identifier").trim()
            val title = doc.optString("title").trim()
            if (id.isBlank() || title.isBlank()) continue
            val creatorRaw = doc.opt("creator")
            val artist = when (creatorRaw) {
                is JSONArray -> creatorRaw.optString(0).trim()
                is String -> creatorRaw.trim()
                else -> ""
            }.ifBlank { "Archive Artist" }
            val licenseUrl = doc.optString("licenseurl").trim()
            val downloads = doc.optLong("downloads", 0L).coerceAtLeast(0L)
            val releaseDate = doc.optString("date").take(10)
            val artwork = "https://archive.org/services/img/$id"
            // Direct download endpoint will be resolved via metadata on play
            val placeholderDownloadUrl = "https://archive.org/download/$id/${id}_vbr.m3u"
            val track = VybesTrack(
                id = "ia_track_$id",
                title = title,
                artistId = "ia_artist_${artist.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_")}",
                artistName = artist,
                albumTitle = "Internet Archive Release",
                genre = "Independent",
                mood = "Discovery",
                language = "English",
                artworkUrl = artwork,
                audioUrl = placeholderDownloadUrl,
                fullAudioUrl = placeholderDownloadUrl,
                audioQuality = "HIGH_256",
                availableQualities = listOf("AUTO", "STANDARD_128", "HIGH_256", "ORIGINAL"),
                streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
                audioProvider = providerId,
                durationMs = 210_000L,
                releaseDate = releaseDate,
                licenseType = "CREATIVE_COMMONS",
                licenseUrl = licenseUrl,
                copyrightOwner = artist,
                attributionText = "Internet Archive Open Audio · $artist",
                rightsVerified = true,
                streamingAllowed = true,
                downloadAllowed = true,
                status = "APPROVED",
                playsCount = downloads
            )
            out.add(track)
        }
        return out
    }

    private fun wrap(track: VybesTrack) = ProviderTrackResult(
        sourceId = track.id,
        providerId = providerId,
        providerName = displayName,
        track = track,
        playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
        playable = true,
        usageRestrictions = licensingNotes
    )
}

/**
 * 4. Official Jamendo API v3.0 Creative Commons Provider.
 * Gracefully reports NOT_CONFIGURED when `JAMENDO_CLIENT_ID` is absent.
 */
class JamendoMusicProvider(
    private val clientIdProvider: () -> String = { readOptionalMusicSecret("JAMENDO_CLIENT_ID") },
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter()
) : MusicProviderAdapter {

    override val providerId: String = "JAMENDO_OFFICIAL_API"
    override val displayName: String = "Jamendo Official API v3"
    override val deliversFullLength: Boolean = true
    override val downloadPermitted: Boolean = true
    override val requiresCredentials: Boolean = true
    override val licensingNotes: String =
        "Creative Commons full-length independent catalog via Jamendo API v3.0. Requires JAMENDO_CLIENT_ID secret."

    override fun isConfigured(): Boolean = clientIdProvider().trim().isNotBlank()

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith("jam_track_") || track.audioProvider == providerId || track.audioProvider == "JAMENDO_LICENSED"

    override suspend fun checkHealth(): ProviderDescriptor {
        val clientId = clientIdProvider().trim()
        if (clientId.isBlank()) {
            return ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.NOT_CONFIGURED,
                playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                deliversFullLength = true,
                downloadPermitted = true,
                requiresCredentials = true,
                licensingNotes = licensingNotes,
                statusDetail = "Not configured — add JAMENDO_CLIENT_ID in AI Studio Secrets to enable."
            )
        }
        val start = System.currentTimeMillis()
        val cidEnc = runCatching { URLEncoder.encode(clientId, "UTF-8") }.getOrDefault(clientId)
        val resp = SafeProviderHttp.getJson("https://api.jamendo.com/v3.0/tracks/?client_id=$cidEnc&format=json&limit=1")
        val availability = when {
            resp == null -> ProviderAvailability.TEMPORARILY_UNAVAILABLE
            resp.first in listOf(401, 403) -> ProviderAvailability.AUTH_FAILED
            resp.first in 200..299 && resp.second.contains("\"status\":\"success\"") -> ProviderAvailability.CONFIGURED
            else -> ProviderAvailability.TEMPORARILY_UNAVAILABLE
        }
        return ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = availability,
            playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
            deliversFullLength = true,
            downloadPermitted = true,
            requiresCredentials = true,
            licensingNotes = licensingNotes,
            statusDetail = when (availability) {
                ProviderAvailability.CONFIGURED -> "Configured — Creative Commons full-length catalog active."
                ProviderAvailability.AUTH_FAILED -> "Authentication failed — verify JAMENDO_CLIENT_ID."
                else -> "Temporarily unavailable."
            },
            latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch {
        val clientId = clientIdProvider().trim()
        if (clientId.isBlank() || query.isBlank() || !rateLimiter.tryAcquire("${providerId}_search")) {
            return ProviderSearchBatch(providerId, displayName)
        }
        val cidEnc = runCatching { URLEncoder.encode(clientId, "UTF-8") }.getOrDefault(clientId)
        val qEnc = runCatching { URLEncoder.encode(query.trim(), "UTF-8") }.getOrDefault(query.trim())
        val url = "https://api.jamendo.com/v3.0/tracks/?client_id=$cidEnc&format=json&limit=${limit.coerceIn(1, 30)}&include=musicinfo+licenses&audioformat=mp32&search=$qEnc"
        val resp = SafeProviderHttp.getJson(url) ?: return ProviderSearchBatch(providerId, displayName)
        if (resp.first !in 200..299) return ProviderSearchBatch(providerId, displayName)
        val tracks = parseJamendoTracks(resp.second)
        return ProviderSearchBatch(
            providerId = providerId,
            providerName = displayName,
            songs = tracks.map { wrap(it) }
        )
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> {
        val clientId = clientIdProvider().trim()
        if (clientId.isBlank() || !rateLimiter.tryAcquire("${providerId}_discover")) return emptyList()
        val cidEnc = runCatching { URLEncoder.encode(clientId, "UTF-8") }.getOrDefault(clientId)
        val url = "https://api.jamendo.com/v3.0/tracks/?client_id=$cidEnc&format=json&limit=${limit.coerceIn(1, 25)}&include=musicinfo+licenses&audioformat=mp32&order=popularity_week"
        val resp = SafeProviderHttp.getJson(url) ?: return emptyList()
        if (resp.first !in 200..299) return emptyList()
        return parseJamendoTracks(resp.second).map { wrap(it) }
    }

    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? {
        if (!supportsTrack(track)) return null
        val url = track.resolvedStreamUrlForQuality(preferredQuality)
        val validation = StreamSecurityGuard.validateStreamUrl(url)
        return StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = if (validation.valid) PlaybackMethod.DIRECT_HTTPS_STREAM else PlaybackMethod.UNAVAILABLE,
            primaryUrl = if (validation.valid) url else "",
            activeQualityTier = preferredQuality.ifBlank { "HIGH_256" },
            playable = validation.valid,
            notice = validation.reason ?: track.attributionText.takeIf { it.isNotBlank() }
        )
    }

    internal fun parseJamendoTracks(jsonText: String): List<VybesTrack> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val results = root.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<VybesTrack>()
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val rawId = item.optString("id").trim()
            val title = item.optString("name").trim()
            val audioUrl = MediaUtils.normalizeHttpsUrl(item.optString("audio").trim())
            val durationSec = item.optLong("duration", 0L)
            if (rawId.isBlank() || title.isBlank() || audioUrl.isBlank() || durationSec <= 32L) continue
            if (VybesTrack.isKnownPreviewStreamUrl(audioUrl)) continue
            val artist = item.optString("artist_name").trim().ifBlank { "Jamendo Artist" }
            val album = item.optString("album_name").trim().ifBlank { "Single" }
            val artwork = MediaUtils.normalizeHttpsUrl(item.optString("album_image").ifBlank { item.optString("image") })
            val licenseUrl = item.optString("license_ccurl").trim()
            val downloadAllowed = item.optBoolean("audiodownload_allowed", false)
            val track = VybesTrack(
                id = "jam_track_$rawId",
                title = title,
                artistId = "jam_artist_${item.optString("artist_id").ifBlank { rawId }}",
                artistName = artist,
                albumId = "jam_album_${item.optString("album_id").ifBlank { rawId }}",
                albumTitle = album,
                genre = item.optJSONObject("musicinfo")?.optJSONObject("tags")?.optJSONArray("genres")?.optString(0)?.takeIf { it.isNotBlank() } ?: "Indie",
                artworkUrl = artwork,
                audioUrl = audioUrl,
                fullAudioUrl = audioUrl,
                audioQuality = "HIGH_256",
                availableQualities = listOf("AUTO", "STANDARD_128", "HIGH_256"),
                streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
                audioProvider = providerId,
                durationMs = durationSec * 1_000L,
                releaseDate = item.optString("releasedate").take(10),
                licenseType = "CREATIVE_COMMONS",
                licenseUrl = licenseUrl,
                copyrightOwner = artist,
                attributionText = "Creative Commons via Jamendo · $artist",
                rightsVerified = true,
                streamingAllowed = true,
                downloadAllowed = downloadAllowed,
                status = "APPROVED"
            )
            out.add(track)
        }
        return out
    }

    private fun wrap(track: VybesTrack) = ProviderTrackResult(
        sourceId = track.id,
        providerId = providerId,
        providerName = displayName,
        track = track,
        playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
        playable = true,
        usageRestrictions = licensingNotes
    )
}

/**
 * 5. Official YouTube Data API v3 Provider (Official Player Handoff Only).
 * Strictly honors YouTube Terms of Service: never scrapes streams or uses Piped/Invidious.
 * Reports OFFICIAL_YOUTUBE_HANDOFF so tracks open in the official YouTube app/embed.
 */
class OfficialYouTubeProvider(
    private val apiKeyProvider: () -> String = { readOptionalMusicSecret("YOUTUBE_API_KEY") },
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter()
) : MusicProviderAdapter {

    override val providerId: String = "YOUTUBE_OFFICIAL_API"
    override val displayName: String = "YouTube Official Data API v3"
    override val deliversFullLength: Boolean = true
    override val downloadPermitted: Boolean = false
    override val requiresCredentials: Boolean = true
    override val licensingNotes: String =
        "Official YouTube Data API v3 search with official YouTube Player handoff. Raw audio extraction & scraping are strictly disabled."

    override fun isConfigured(): Boolean = apiKeyProvider().trim().isNotBlank()

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith("yt_track_") || track.audioProvider == providerId

    override suspend fun checkHealth(): ProviderDescriptor {
        val key = apiKeyProvider().trim()
        if (key.isBlank()) {
            return ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.NOT_CONFIGURED,
                playbackMethod = PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF,
                deliversFullLength = true,
                downloadPermitted = false,
                requiresCredentials = true,
                licensingNotes = licensingNotes,
                statusDetail = "Not configured — add YOUTUBE_API_KEY in AI Studio Secrets for official YouTube search & handoff."
            )
        }
        return ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = ProviderAvailability.CONFIGURED,
            playbackMethod = PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF,
            deliversFullLength = true,
            downloadPermitted = false,
            requiresCredentials = true,
            licensingNotes = licensingNotes,
            statusDetail = "Configured — Official YouTube Player handoff ready."
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch {
        val key = apiKeyProvider().trim()
        if (key.isBlank() || query.isBlank() || !rateLimiter.tryAcquire("${providerId}_search")) {
            return ProviderSearchBatch(providerId, displayName)
        }
        val qEnc = runCatching { URLEncoder.encode(query.trim(), "UTF-8") }.getOrDefault(query.trim())
        val keyEnc = runCatching { URLEncoder.encode(key, "UTF-8") }.getOrDefault(key)
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&videoCategoryId=10&maxResults=${limit.coerceIn(1, 15)}&q=$qEnc&key=$keyEnc"
        val resp = SafeProviderHttp.getJson(url) ?: return ProviderSearchBatch(providerId, displayName)
        if (resp.first !in 200..299) return ProviderSearchBatch(providerId, displayName)
        val root = runCatching { JSONObject(resp.second) }.getOrNull() ?: return ProviderSearchBatch(providerId, displayName)
        val items = root.optJSONArray("items") ?: return ProviderSearchBatch(providerId, displayName)
        val songs = mutableListOf<ProviderTrackResult>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val vid = item.optJSONObject("id")?.optString("videoId")?.trim().orEmpty()
            val snippet = item.optJSONObject("snippet") ?: continue
            val title = snippet.optString("title").trim()
            val channel = snippet.optString("channelTitle").trim().ifBlank { "YouTube Artist" }
            if (vid.isBlank() || title.isBlank()) continue
            val thumb = snippet.optJSONObject("thumbnails")?.optJSONObject("high")?.optString("url").orEmpty()
            val watchUrl = "https://www.youtube.com/watch?v=$vid"
            val track = VybesTrack(
                id = "yt_track_$vid",
                title = title,
                artistName = channel,
                artworkUrl = MediaUtils.normalizeHttpsUrl(thumb),
                audioUrl = watchUrl,
                audioProvider = providerId,
                streamType = VybesTrack.STREAM_TYPE_METADATA_ONLY,
                licenseType = "YOUTUBE_OFFICIAL",
                copyrightOwner = channel,
                attributionText = "Opens in Official YouTube Player",
                rightsVerified = true,
                streamingAllowed = false,
                downloadAllowed = false,
                status = "APPROVED"
            )
            songs.add(
                ProviderTrackResult(
                    sourceId = vid,
                    providerId = providerId,
                    providerName = displayName,
                    track = track,
                    playbackMethod = PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF,
                    playable = true,
                    usageRestrictions = "Plays via Official YouTube App / Player only (no raw audio extraction)."
                )
            )
        }
        return ProviderSearchBatch(providerId, displayName, songs = songs)
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> = emptyList()

    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? {
        if (!supportsTrack(track)) return null
        val vid = track.id.removePrefix("yt_track_").trim()
        val valid = isValidVideoId(vid)
        val watchUrl = if (valid) "https://www.youtube.com/watch?v=$vid" else ""
        return StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = if (valid) PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF else PlaybackMethod.UNAVAILABLE,
            primaryUrl = watchUrl,
            playable = valid,
            notice = if (valid) "Opens in Official YouTube Player — raw stream extraction is disabled." else "Invalid YouTube video ID."
        )
    }

    companion object {
        private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_\\-]{11}$")
        fun isValidVideoId(videoId: String): Boolean = VIDEO_ID_REGEX.matches(videoId.trim())
    }
}

