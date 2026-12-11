package com.example.music.provider

import com.example.data.MediaUtils
import com.example.data.distribution.VybesRightsEngine
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import java.net.URI
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Authorized playback delivery methods supported by the VYBES replacement music system.
 * Never mislabels a 30-second preview as full-length or bypasses access restrictions.
 */
enum class PlaybackMethod {
    DIRECT_HTTPS_STREAM,
    HLS_ADAPTIVE,
    STUDIO_ORIGINAL,
    OFFICIAL_YOUTUBE_HANDOFF,
    UNAVAILABLE
}

/**
 * Operational availability states reported by each provider adapter.
 */
enum class ProviderAvailability {
    CONFIGURED,
    NOT_CONFIGURED,
    AUTH_FAILED,
    TEMPORARILY_UNAVAILABLE
}

/**
 * Self-describing metadata for each music provider shown in Provider Status & Admin UI.
 */
data class ProviderDescriptor(
    val providerId: String,
    val displayName: String,
    val availability: ProviderAvailability,
    val playbackMethod: PlaybackMethod,
    val deliversFullLength: Boolean,
    val downloadPermitted: Boolean,
    val requiresCredentials: Boolean,
    val licensingNotes: String,
    val statusDetail: String,
    val latencyMs: Long = 0L,
    val checkedAtEpochMs: Long = System.currentTimeMillis()
)

/**
 * Normalized track wrapper carrying provider provenance, playback method, and availability.
 */
data class ProviderTrackResult(
    val sourceId: String,
    val providerId: String,
    val providerName: String,
    val track: VybesTrack,
    val playbackMethod: PlaybackMethod,
    val playable: Boolean,
    val unavailabilityReason: String? = null,
    val usageRestrictions: String = "",
    val alternateSources: List<String> = emptyList()
)

/**
 * Provider-level search response across Songs, Artists, Albums, and Playlists.
 */
data class ProviderSearchBatch(
    val providerId: String,
    val providerName: String,
    val songs: List<ProviderTrackResult> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val playlists: List<VybesPlaylist> = emptyList(),
    val error: String? = null
)

/**
 * Resolved authorized stream ready for Media3 ExoPlayer or official YouTube handoff.
 */
data class StreamResolution(
    val trackId: String,
    val providerId: String,
    val providerName: String,
    val playbackMethod: PlaybackMethod,
    val primaryUrl: String,
    val fallbackUrls: List<String> = emptyList(),
    val qualityUrls: Map<String, String> = emptyMap(),
    val activeQualityTier: String = "AUTO",
    val playable: Boolean = false,
    val expiresAtEpochMs: Long? = null,
    val notice: String? = null
)

/**
 * Normalized radio station model used across VYBES Music Home & Discovery without leaking provider JSON.
 */
data class MusicRadioStation(
    val id: String,
    val providerId: String,
    val providerName: String,
    val name: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val language: String = ""
)

/**
 * Normalized podcast show model for VYBES Music discovery shelves.
 */
data class MusicPodcastShow(
    val id: String,
    val providerId: String,
    val providerName: String,
    val title: String,
    val publisher: String = "",
    val artworkUrl: String = "",
    val language: String = "",
    val token: String = ""
)

/**
 * Normalized podcast show details with episodes list.
 */
data class MusicPodcastDetails(
    val podcast: MusicPodcastShow,
    val description: String = "",
    val episodes: List<ProviderTrackResult> = emptyList()
)

/**
 * Normalized lyrics payload returned by a music provider (supports plain, synced LRC, copyright & attribution).
 */
data class ProviderLyricsPayload(
    val trackId: String,
    val available: Boolean,
    val plainLyrics: String = "",
    val syncedLyrics: String = "",
    val copyright: String = "",
    val snippet: String = "",
    val attribution: String = "",
    val language: String = ""
)

/**
 * Normalized artist discography response (details + top tracks + albums + latest releases).
 */
data class ProviderArtistDiscography(
    val artist: MusicArtist,
    val topTracks: List<ProviderTrackResult> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val latestReleases: List<MusicAlbum> = emptyList()
)

/**
 * Normalized playlist detail response (playlist metadata + resolved tracks).
 */
data class ProviderPlaylistDetails(
    val playlist: VybesPlaylist,
    val tracks: List<ProviderTrackResult> = emptyList()
)

/**
 * Normalized home / launch discovery bundle from providers supporting curated home feeds.
 */
data class ProviderHomeBundle(
    val providerId: String,
    val trendingSongs: List<ProviderTrackResult> = emptyList(),
    val popularSongs: List<ProviderTrackResult> = emptyList(),
    val newReleases: List<MusicAlbum> = emptyList(),
    val charts: List<VybesPlaylist> = emptyList(),
    val featuredPlaylists: List<VybesPlaylist> = emptyList(),
    val recommendedAlbums: List<MusicAlbum> = emptyList(),
    val popularArtists: List<MusicArtist> = emptyList(),
    val radioStations: List<MusicRadioStation> = emptyList(),
    val podcasts: List<MusicPodcastShow> = emptyList(),
    val error: String? = null
)

/**
 * TTL-bounded cache entry for resolved authorized audio streams (inspired by Beatly CachedStream).
 */
data class CachedStreamEntry(
    val resolution: StreamResolution,
    val cachedAtEpochMs: Long = System.currentTimeMillis(),
    val ttlMs: Long = DEFAULT_TTL_MS
) {
    fun isValid(nowEpochMs: Long = System.currentTimeMillis()): Boolean {
        if (!resolution.playable || resolution.primaryUrl.isBlank()) return false
        if (nowEpochMs - cachedAtEpochMs >= ttlMs) return false
        val signedExpiry = resolution.expiresAtEpochMs
        if (signedExpiry != null && nowEpochMs >= signedExpiry - EXPIRY_SAFETY_BUFFER_MS) return false
        return true
    }

    companion object {
        const val DEFAULT_TTL_MS: Long = 10 * 60_000L // 10 minutes
        const val EXPIRY_SAFETY_BUFFER_MS: Long = 30_000L
    }
}

/**
 * Common modular interface implemented by every music provider adapter.
 * Adding a new authorized music source requires ONLY implementing this interface
 * and registering it in [MusicProviderRegistry].
 */
interface MusicProviderAdapter {
    val providerId: String
    val displayName: String
    val deliversFullLength: Boolean
    val downloadPermitted: Boolean
    val requiresCredentials: Boolean
    val licensingNotes: String

    fun isConfigured(): Boolean
    fun supportsTrack(track: VybesTrack): Boolean

    suspend fun checkHealth(): ProviderDescriptor
    suspend fun search(query: String, limit: Int = 20): ProviderSearchBatch
    suspend fun fetchDiscoveryTracks(limit: Int = 20): List<ProviderTrackResult>
    suspend fun fetchArtistTracks(artistId: String, artistName: String = "", limit: Int = 25): List<ProviderTrackResult> = emptyList()
    suspend fun fetchAlbumTracks(albumId: String, albumTitle: String = "", limit: Int = 25): List<ProviderTrackResult> = emptyList()
    suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String = "AUTO",
        territoryIso: String = "GLOBAL"
    ): StreamResolution?
}

/**
 * Per-provider sliding-window rate limiter preventing upstream API floods during rapid typing or retries.
 */
class SlidingWindowRateLimiter(
    private val maxRequestsPerWindow: Int = 35,
    private val windowMs: Long = 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val buckets = ConcurrentHashMap<String, ArrayDeque<Long>>()

    fun tryAcquire(key: String): Boolean {
        val now = clockMs()
        val normalized = key.trim().lowercase(Locale.US).ifBlank { "default" }
        val deque = buckets.computeIfAbsent(normalized) { ArrayDeque() }
        synchronized(deque) {
            while (deque.isNotEmpty() && now - deque.first() >= windowMs) {
                deque.removeFirst()
            }
            if (deque.size >= maxRequestsPerWindow) return false
            deque.addLast(now)
            return true
        }
    }

    fun remainingQuota(key: String): Int {
        val now = clockMs()
        val normalized = key.trim().lowercase(Locale.US).ifBlank { "default" }
        val deque = buckets[normalized] ?: return maxRequestsPerWindow
        synchronized(deque) {
            while (deque.isNotEmpty() && now - deque.first() >= windowMs) {
                deque.removeFirst()
            }
            return (maxRequestsPerWindow - deque.size).coerceAtLeast(0)
        }
    }

    fun reset(key: String? = null) {
        if (key == null) buckets.clear() else buckets.remove(key.trim().lowercase(Locale.US))
    }
}

/**
 * Security validator for audio stream URLs, signed CDN token expirations, and rights enforcement.
 * Strictly blocks cleartext HTTP, javascript:, file://, loopback/SSRF targets, expired signed URLs,
 * and known 30-second preview-only endpoints.
 */
object StreamSecurityGuard {

    data class ValidationOutcome(
        val valid: Boolean,
        val expired: Boolean = false,
        val expiresAtEpochMs: Long? = null,
        val reason: String? = null
    )

    private val safeOriginalIdRegex = Regex("^[a-zA-Z0-9_\\-]{3,64}$")

    private val disallowedScrapingDomains = setOf(
        "saavn.dev",
        "jiosaavn-api-privatecvc2.vercel.app",
        "api.piped.private.coffee",
        "pipedapi.adminforge.de",
        "pipedapi.kavin.rocks",
        "pipedapi.r4fo.com",
        "inv.nadeko.net",
        "invidious.nerdvpn.de",
        "iv.ggtyler.dev",
        "yewtu.be"
    )

    private val disallowedScrapingHostTokens = listOf(
        "saavn.dev",
        "jiosaavn-api",
        "pipedapi",
        "invidious",
        "yewtu.be"
    )

    fun isUnauthorizedScrapingHost(url: String): Boolean {
        val host = runCatching { URI(url.trim()).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
        if (host.isBlank()) return false
        return disallowedScrapingDomains.any { host == it || host.endsWith(".$it") } ||
            disallowedScrapingHostTokens.any { token -> host.contains(token) }
    }

    fun validateStreamUrl(
        url: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ValidationOutcome {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            return ValidationOutcome(valid = false, reason = "Empty audio stream URL")
        }
        if (trimmed.startsWith("vybes://original/")) {
            val id = trimmed.removePrefix("vybes://original/")
            return if (safeOriginalIdRegex.matches(id)) {
                ValidationOutcome(valid = true)
            } else {
                ValidationOutcome(valid = false, reason = "Invalid VYBES original track identifier")
            }
        }
        if (trimmed.startsWith("content://")) {
            return if (MediaUtils.isSafeContentUri(trimmed)) {
                ValidationOutcome(valid = true)
            } else {
                ValidationOutcome(valid = false, reason = "Blocked unsafe content URI")
            }
        }
        if (isUnauthorizedScrapingHost(trimmed)) {
            return ValidationOutcome(valid = false, reason = "Blocked unauthorized third-party extraction host")
        }
        if (VybesTrack.isKnownPreviewStreamUrl(trimmed)) {
            return ValidationOutcome(valid = false, reason = "Blocked 30-second preview-only audio URL")
        }
        if (!MediaUtils.isSafeExternalUrl(trimmed)) {
            return ValidationOutcome(valid = false, reason = "Blocked non-HTTPS or unsafe stream URL")
        }

        val queryParams = parseQueryParams(trimmed)
        val expiresAt = extractExpirationEpochMs(queryParams)
        if (expiresAt != null && expiresAt <= nowEpochMs) {
            return ValidationOutcome(
                valid = false,
                expired = true,
                expiresAtEpochMs = expiresAt,
                reason = "Signed stream URL has expired"
            )
        }
        return ValidationOutcome(valid = true, expiresAtEpochMs = expiresAt)
    }

    fun evaluateTrackRights(track: VybesTrack, territoryIso: String = "GLOBAL"): Boolean {
        if (track.isPreviewOnly() || track.takedownActive || !track.streamingAllowed) return false
        return VybesRightsEngine.evaluatePlayability(track, userTerritory = territoryIso).playable
    }

    internal fun parseQueryParams(url: String): Map<String, String> {
        val raw = runCatching { URI(url).rawQuery }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        raw.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }
                    .getOrDefault(pair.substring(0, idx))
                    .lowercase(Locale.US)
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }
                    .getOrDefault(pair.substring(idx + 1))
                out[k] = v
            }
        }
        return out
    }

    internal fun extractExpirationEpochMs(params: Map<String, String>): Long? {
        val direct = params["exp"] ?: params["expires"]
        if (direct != null) {
            val parsed = direct.toLongOrNull()
            if (parsed != null && parsed > 0L) {
                return if (parsed < 10_000_000_000L) parsed * 1_000L else parsed
            }
        }
        val amzDate = params["x-amz-date"]
        val amzExpires = params["x-amz-expires"]?.toLongOrNull()
        if (!amzDate.isNullOrBlank() && amzExpires != null && amzExpires >= 0L) {
            val fmt = SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val signedMs = runCatching { fmt.parse(amzDate)?.time }.getOrNull()
            if (signedMs != null) return signedMs + amzExpires * 1_000L
        }
        return null
    }
}

/**
 * Safely reads optional secrets injected via Secrets Gradle Plugin into BuildConfig
 * without throwing when a secret is unset or uses a template placeholder.
 */
internal fun readOptionalMusicSecret(fieldName: String): String = runCatching {
    val clazz = Class.forName("com.example.BuildConfig")
    val raw = (clazz.getField(fieldName).get(null) as? String)?.trim().orEmpty()
    if (raw.isBlank() ||
        raw.equals("null", ignoreCase = true) ||
        raw.startsWith("YOUR_", ignoreCase = true) ||
        raw.startsWith("REPLACE_", ignoreCase = true) ||
        raw.endsWith("_DEFAULT_VALUE", ignoreCase = true)
    ) {
        ""
    } else {
        raw
    }
}.getOrDefault("")

internal fun normalizeTrackMatchKey(title: String, artist: String): String {
    fun clean(raw: String): String = raw.lowercase(Locale.US)
        .replace(Regex("\\(.*?\\)|\\[.*?]"), "")
        .replace(Regex("\\b(feat|ft|official|audio|video|lyrics|hq|hd|remix|version)\\b"), "")
        .replace(Regex("[^a-z0-9]"), "")
        .trim()
    return "${clean(title)}|${clean(artist)}"
}
