package com.example.music.provider

import com.example.data.MediaUtils
import com.example.data.model.MusicArtist
import com.example.data.model.VybesTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

/**
 * 7. Free To Use Public Royalty-Free Music API v3 (`https://api.freetouse.com/v3`).
 *
 * Zero API key, no sign-up, and no usage cap. Delivers human-made, copyright-safe royalty-free
 * full-length tracks with direct HTTPS MP3 streams, multi-size cover art, genres, moods, and
 * attribution metadata.
 *
 * Auto-discovers exact v3 endpoints and query parameter names from the official OpenAPI spec
 * (`https://api.freetouse.com/v3/openapi.json`) with host pinning to `*.freetouse.com`, falling
 * back cleanly to standard v3 REST paths when the spec is temporarily unreachable.
 *
 * Security safeguards:
 * - Strictly pins discovered API base URLs to HTTPS `api.freetouse.com` / `*.freetouse.com`.
 * - Validates every audio stream URL via [StreamSecurityGuard.validateStreamUrl] (blocks HTTP,
 *   private/loopback SSRF IPs, 30s preview URLs, and unauthorized scraping hosts).
 * - Validates every cover image URL via [MediaUtils.isSafeExternalUrl].
 * - Never labels premium-locked tracks without a direct MP3 URL as playable.
 */
class FreeToUseMusicProvider(
    private val httpGet: suspend (url: String, headers: Map<String, String>) -> Pair<Int, String>? = { url, headers ->
        SafeProviderHttp.getJson(url = url, headers = headers)
    },
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter(
        maxRequestsPerWindow = 40,
        windowMs = 60_000L
    )
) : MusicProviderAdapter {

    internal data class DiscoveredEndpoints(
        val baseUrl: String = DEFAULT_BASE_URL,
        val listPath: String = "/tracks",
        val searchPath: String = "/tracks",
        val searchQueryParam: String = "q",
        val limitParam: String = "limit",
        val sortParam: String? = "sort",
        val trackDetailPathTemplate: String = "/tracks/{id}",
        val discoveredFromOpenApi: Boolean = false
    )

    @Volatile
    private var cachedEndpoints: DiscoveredEndpoints? = null

    override val providerId: String = PROVIDER_ID
    override val displayName: String = "Free To Use Music API"
    override val deliversFullLength: Boolean = true
    override val downloadPermitted: Boolean = true
    override val requiresCredentials: Boolean = false
    override val licensingNotes: String =
        "Public zero-key royalty-free independent music library (freetouse.com/api). " +
            "Provides full-length human-made copyright-safe MP3 tracks with attribution. " +
            "Does not include copyrighted commercial label hits."

    override fun isConfigured(): Boolean = true

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith(TRACK_ID_PREFIX) || track.audioProvider == providerId

    override suspend fun checkHealth(): ProviderDescriptor = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val endpoints = resolveEndpoints()
        val listUrl = buildListUrl(endpoints, limit = 1)
        val resp = runCatching { httpGet(listUrl, emptyMap()) }.getOrNull()
        val ok = resp != null && resp.first in 200..299 && resp.second.isNotBlank()
        ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = if (ok) ProviderAvailability.CONFIGURED else ProviderAvailability.TEMPORARILY_UNAVAILABLE,
            playbackMethod = if (ok) PlaybackMethod.DIRECT_HTTPS_STREAM else PlaybackMethod.UNAVAILABLE,
            deliversFullLength = true,
            downloadPermitted = true,
            requiresCredentials = false,
            licensingNotes = licensingNotes,
            statusDetail = if (ok) {
                val mode = if (endpoints.discoveredFromOpenApi) "OpenAPI v3 synced" else "v3 REST active"
                "Active ($mode) — Full-length royalty-free direct MP3 streaming ready (zero API key)."
            } else {
                "Free To Use Music API temporarily unreachable."
            },
            latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch = withContext(Dispatchers.IO) {
        val cleanQ = query.trim()
        if (cleanQ.length < 2 || !rateLimiter.tryAcquire("${providerId}_search")) {
            return@withContext ProviderSearchBatch(providerId, displayName)
        }
        val safeLimit = limit.coerceIn(1, 30)
        val endpoints = resolveEndpoints()
        val encodedQ = encodeQuery(cleanQ)

        val candidateUrls = LinkedHashSet<String>().apply {
            add(buildSearchUrl(endpoints, encodedQ, safeLimit))
            val base = endpoints.baseUrl.trimEnd('/')
            add("$base/tracks?q=$encodedQ&limit=$safeLimit")
            add("$base/tracks?search=$encodedQ&limit=$safeLimit")
            add("$base/tracks/search?q=$encodedQ&limit=$safeLimit")
        }

        var hadHttpResponse = false
        var bestSongs: List<ProviderTrackResult> = emptyList()
        for (url in candidateUrls) {
            val resp = runCatching { httpGet(url, emptyMap()) }.getOrNull() ?: continue
            hadHttpResponse = true
            if (resp.first in 200..299 && resp.second.isNotBlank()) {
                val parsed = parseTracks(resp.second, safeLimit)
                if (parsed.isNotEmpty()) {
                    bestSongs = parsed
                    break
                }
            }
        }

        if (!hadHttpResponse) {
            return@withContext ProviderSearchBatch(
                providerId = providerId,
                providerName = displayName,
                error = "Free To Use Music API unreachable"
            )
        }

        val artists = bestSongs
            .filter { it.track.artistName.isNotBlank() && !it.track.artistName.equals("Unknown Artist", ignoreCase = true) }
            .distinctBy { it.track.artistName.lowercase(Locale.US) }
            .take(10)
            .map { result ->
                MusicArtist(
                    id = result.track.artistId.ifBlank { "${ARTIST_ID_PREFIX}${slugify(result.track.artistName)}" },
                    name = result.track.artistName,
                    genre = result.track.genre,
                    avatarUrl = result.track.artworkUrl,
                    bio = "Independent creator on Free To Use Music (freetouse.com)",
                    verified = true
                )
            }

        ProviderSearchBatch(
            providerId = providerId,
            providerName = displayName,
            songs = bestSongs,
            artists = artists
        )
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> = withContext(Dispatchers.IO) {
        if (!rateLimiter.tryAcquire("${providerId}_discovery")) return@withContext emptyList()
        val safeLimit = limit.coerceIn(1, 30)
        val endpoints = resolveEndpoints()

        val candidateUrls = LinkedHashSet<String>().apply {
            add(buildListUrl(endpoints, safeLimit))
            val base = endpoints.baseUrl.trimEnd('/')
            add("$base/tracks?limit=$safeLimit")
            add("$base/music?limit=$safeLimit")
        }

        for (url in candidateUrls) {
            val resp = runCatching { httpGet(url, emptyMap()) }.getOrNull() ?: continue
            if (resp.first in 200..299 && resp.second.isNotBlank()) {
                val parsed = parseTracks(resp.second, safeLimit)
                if (parsed.isNotEmpty()) return@withContext parsed
            }
        }
        emptyList()
    }

    override suspend fun fetchArtistTracks(artistId: String, artistName: String, limit: Int): List<ProviderTrackResult> {
        val q = artistName.trim()
        if (q.length < 2) return emptyList()
        return search(q, limit).songs.filter {
            it.track.artistName.contains(q, ignoreCase = true) ||
                it.track.artistId.equals(artistId, ignoreCase = true)
        }
    }

    override suspend fun resolveStream(
        track: VybesTrack,
        preferredQuality: String,
        territoryIso: String
    ): StreamResolution? = withContext(Dispatchers.IO) {
        if (!supportsTrack(track)) return@withContext null
        if (!StreamSecurityGuard.evaluateTrackRights(track, territoryIso)) {
            return@withContext StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.UNAVAILABLE,
                primaryUrl = "",
                playable = false,
                notice = "Track is currently restricted or requires a Free To Use license."
            )
        }

        val currentUrl = track.primaryStreamUrl()
        val currentValidation = StreamSecurityGuard.validateStreamUrl(currentUrl)
        if (currentValidation.valid) {
            return@withContext StreamResolution(
                trackId = track.id,
                providerId = providerId,
                providerName = displayName,
                playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                primaryUrl = currentUrl,
                activeQualityTier = "HIGH",
                playable = true,
                expiresAtEpochMs = currentValidation.expiresAtEpochMs
            )
        }

        // Attempt fresh metadata lookup from single-track endpoint if URL was missing or expired
        val rawId = track.id.removePrefix(TRACK_ID_PREFIX).trim()
        if (rawId.isNotBlank() && SAFE_ID_REGEX.matches(rawId)) {
            val endpoints = resolveEndpoints()
            val detailPath = endpoints.trackDetailPathTemplate.replace(Regex("\\{[^}]+}"), rawId)
            val detailUrl = joinUrl(endpoints.baseUrl, detailPath)
            val resp = runCatching { httpGet(detailUrl, emptyMap()) }.getOrNull()
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                val refreshed = parseTracks(resp.second, limit = 1).firstOrNull()
                val freshUrl = refreshed?.track?.primaryStreamUrl().orEmpty()
                val freshValidation = StreamSecurityGuard.validateStreamUrl(freshUrl)
                if (freshValidation.valid) {
                    return@withContext StreamResolution(
                        trackId = track.id,
                        providerId = providerId,
                        providerName = displayName,
                        playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                        primaryUrl = freshUrl,
                        activeQualityTier = "HIGH",
                        playable = true,
                        expiresAtEpochMs = freshValidation.expiresAtEpochMs
                    )
                }
            }
        }

        StreamResolution(
            trackId = track.id,
            providerId = providerId,
            providerName = displayName,
            playbackMethod = PlaybackMethod.UNAVAILABLE,
            primaryUrl = "",
            playable = false,
            notice = currentValidation.reason ?: "Free To Use direct MP3 stream is unavailable for this track."
        )
    }

    internal suspend fun resolveEndpoints(): DiscoveredEndpoints {
        cachedEndpoints?.let { return it }
        val discovered = runCatching {
            val resp = httpGet(OPENAPI_SPEC_URL, emptyMap())
            if (resp != null && resp.first in 200..299 && resp.second.isNotBlank()) {
                parseOpenApiSpec(resp.second)
            } else {
                null
            }
        }.getOrNull() ?: DiscoveredEndpoints()
        cachedEndpoints = discovered
        return discovered
    }

    internal fun parseOpenApiSpec(specJson: String): DiscoveredEndpoints? {
        val root = runCatching { JSONObject(specJson) }.getOrNull() ?: return null
        val paths = root.optJSONObject("paths") ?: return null

        var baseUrl = DEFAULT_BASE_URL
        val servers = root.optJSONArray("servers")
        if (servers != null && servers.length() > 0) {
            val rawServerUrl = servers.optJSONObject(0)?.optString("url", "")?.trim().orEmpty()
            val resolvedServer = when {
                rawServerUrl.startsWith("https://", ignoreCase = true) -> rawServerUrl.trimEnd('/')
                rawServerUrl.startsWith("/") -> "https://api.freetouse.com${rawServerUrl.trimEnd('/')}"
                else -> ""
            }
            if (resolvedServer.isNotBlank() && isAllowedFreeToUseBaseUrl(resolvedServer)) {
                baseUrl = resolvedServer
            }
        }

        var listPath: String? = null
        var searchPath: String? = null
        var searchParam: String? = null
        var limitParam: String? = null
        var sortParam: String? = null
        var detailPathTemplate: String? = null

        val pathKeys = paths.keys()
        val getPaths = mutableListOf<Pair<String, JSONObject>>()
        while (pathKeys.hasNext()) {
            val key = pathKeys.next()
            val getObj = paths.optJSONObject(key)?.optJSONObject("get") ?: continue
            getPaths.add(key to getObj)
        }

        for ((path, getObj) in getPaths) {
            val lowerPath = path.lowercase(Locale.US)
            val queryParams = extractQueryParamNames(getObj)
            val hasPathVariable = path.contains("{")

            if (!hasPathVariable && (lowerPath.contains("track") || lowerPath.contains("music") || lowerPath.contains("song"))) {
                val foundSearchParam = queryParams.firstOrNull { it in SEARCH_PARAM_CANDIDATES }
                if (foundSearchParam != null && (searchPath == null || lowerPath.contains("search"))) {
                    searchPath = path
                    searchParam = foundSearchParam
                    limitParam = queryParams.firstOrNull { it in LIMIT_PARAM_CANDIDATES } ?: limitParam
                }
                if (!lowerPath.contains("search") && !lowerPath.contains("similar") &&
                    (listPath == null || lowerPath.endsWith("/tracks") || lowerPath == "/tracks")
                ) {
                    listPath = path
                    sortParam = queryParams.firstOrNull { it in SORT_PARAM_CANDIDATES } ?: sortParam
                    limitParam = queryParams.firstOrNull { it in LIMIT_PARAM_CANDIDATES } ?: limitParam
                }
            } else if (!hasPathVariable && lowerPath.contains("search")) {
                val foundSearchParam = queryParams.firstOrNull { it in SEARCH_PARAM_CANDIDATES }
                if (searchPath == null && foundSearchParam != null) {
                    searchPath = path
                    searchParam = foundSearchParam
                    limitParam = queryParams.firstOrNull { it in LIMIT_PARAM_CANDIDATES } ?: limitParam
                }
            } else if (hasPathVariable && (lowerPath.contains("track") || lowerPath.contains("music")) && !lowerPath.contains("similar")) {
                val braceCount = path.count { it == '{' }
                if (braceCount == 1 && detailPathTemplate == null) {
                    detailPathTemplate = path
                }
            }
        }

        val resolvedList = listPath ?: "/tracks"
        return DiscoveredEndpoints(
            baseUrl = baseUrl,
            listPath = resolvedList,
            searchPath = searchPath ?: resolvedList,
            searchQueryParam = searchParam ?: "q",
            limitParam = limitParam ?: "limit",
            sortParam = sortParam,
            trackDetailPathTemplate = detailPathTemplate ?: "/tracks/{id}",
            discoveredFromOpenApi = true
        )
    }

    internal fun parseTracks(rawJson: String, limit: Int): List<ProviderTrackResult> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()

        val itemsArray: JSONArray = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            trimmed.startsWith("{") -> {
                val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
                extractTrackArray(root) ?: JSONArray().apply {
                    // Single-track detail response object (e.g. {"id":..., "title":...} or {"data": {"id":...}})
                    val single = root.optJSONObject("track")
                        ?: root.optJSONObject("data")
                        ?: root
                    if (single.has("title") || single.has("name") || single.has("id") || single.has("slug")) {
                        put(single)
                    }
                }
            }
            else -> return emptyList()
        }

        val results = mutableListOf<ProviderTrackResult>()
        val seenIds = HashSet<String>()
        for (i in 0 until itemsArray.length()) {
            if (results.size >= limit) break
            val item = itemsArray.optJSONObject(i) ?: continue
            val parsed = parseSingleTrack(item) ?: continue
            if (seenIds.add(parsed.track.id)) {
                results.add(parsed)
            }
        }
        return results
    }

    private fun parseSingleTrack(obj: JSONObject): ProviderTrackResult? {
        val rawId = firstNonBlank(
            obj.optString("id", ""),
            obj.optString("_id", ""),
            obj.optString("track_id", ""),
            obj.optString("uuid", ""),
            obj.optString("slug", "")
        )
        val title = firstNonBlank(
            obj.optString("title", ""),
            obj.optString("name", ""),
            obj.optString("track_title", "")
        )
        if (rawId.isBlank() || title.isBlank()) return null

        val (artistName, rawArtistId) = extractArtistInfo(obj)
        val audioUrl = extractValidatedAudioUrl(obj)
        val artworkUrl = extractValidatedArtworkUrl(obj)
        val durationSec = extractDurationSeconds(obj)
        val genre = extractFirstLabel(obj, listOf("genre", "genres", "category", "categories"), fallback = "Royalty-Free")
        val mood = extractFirstLabel(obj, listOf("mood", "moods", "use_case", "use_cases", "tags"), fallback = "Chill")
        val isPremium = obj.optBoolean("is_premium", false) ||
            obj.optBoolean("isPremium", false) ||
            obj.optBoolean("premium", false)
        val playCount = firstPositiveLong(
            obj.optLong("plays", 0L),
            obj.optLong("play_count", 0L),
            obj.optLong("plays_count", 0L),
            obj.optLong("downloads", 0L),
            obj.optLong("download_count", 0L)
        )
        val albumTitle = firstNonBlank(
            obj.optString("album", ""),
            obj.optJSONObject("album")?.optString("title", "").orEmpty(),
            "Free To Use Music"
        )

        val playable = audioUrl.isNotBlank()
        val safeTrackId = "$TRACK_ID_PREFIX${sanitizeId(rawId)}"
        val safeArtistId = if (rawArtistId.isNotBlank()) {
            "$ARTIST_ID_PREFIX${sanitizeId(rawArtistId)}"
        } else {
            "$ARTIST_ID_PREFIX${slugify(artistName)}"
        }
        val attribution = "Music track: $title by $artistName — Source: Free To Use Music (freetouse.com)"

        val track = VybesTrack(
            id = safeTrackId,
            title = title,
            artistId = safeArtistId,
            artistName = artistName,
            albumTitle = albumTitle,
            genre = genre,
            mood = mood,
            language = "Instrumental / Global",
            region = "Global",
            country = "Global",
            durationMs = durationSec.coerceIn(30, 3600) * 1_000L,
            artworkUrl = artworkUrl,
            audioUrl = audioUrl,
            fullAudioUrl = audioUrl,
            streamType = if (playable) VybesTrack.STREAM_TYPE_FULL_LENGTH else VybesTrack.STREAM_TYPE_METADATA_ONLY,
            audioProvider = providerId,
            licenseType = "ROYALTY_FREE",
            copyrightOwner = artistName,
            attributionText = attribution,
            rightsVerified = playable,
            streamingAllowed = playable,
            downloadAllowed = playable,
            status = if (playable) "APPROVED" else "METADATA_ONLY",
            playsCount = playCount
        )

        return ProviderTrackResult(
            sourceId = rawId,
            providerId = providerId,
            providerName = displayName,
            track = track,
            playbackMethod = if (playable) PlaybackMethod.DIRECT_HTTPS_STREAM else PlaybackMethod.UNAVAILABLE,
            playable = playable,
            unavailabilityReason = when {
                playable -> null
                isPremium -> "Premium track on Free To Use — requires a license on freetouse.com."
                else -> "No direct HTTPS MP3 link returned for this Free To Use track."
            },
            usageRestrictions = if (playable) {
                "Copyright-safe royalty-free track (freetouse.com). Credit artist when sharing."
            } else {
                "License required on freetouse.com."
            }
        )
    }

    private fun extractTrackArray(root: JSONObject): JSONArray? {
        val directKeys = listOf("tracks", "data", "items", "results", "music", "songs")
        for (key in directKeys) {
            val arr = root.optJSONArray(key)
            if (arr != null) return arr
        }
        val nestedData = root.optJSONObject("data")
        if (nestedData != null) {
            for (key in directKeys) {
                val arr = nestedData.optJSONArray(key)
                if (arr != null) return arr
            }
        }
        return null
    }

    private fun extractArtistInfo(obj: JSONObject): Pair<String, String> {
        val names = mutableListOf<String>()
        var firstId = ""

        val artistsArr = obj.optJSONArray("artists")
        if (artistsArr != null) {
            for (i in 0 until artistsArr.length()) {
                val el = artistsArr.opt(i)
                when (el) {
                    is JSONObject -> {
                        val n = firstNonBlank(el.optString("name", ""), el.optString("title", ""), el.optString("username", ""))
                        if (n.isNotBlank()) names.add(n)
                        if (firstId.isBlank()) {
                            firstId = firstNonBlank(el.optString("id", ""), el.optString("slug", ""))
                        }
                    }
                    is String -> if (el.isNotBlank()) names.add(el.trim())
                }
            }
        }
        if (names.isEmpty()) {
            val artistObj = obj.optJSONObject("artist")
            if (artistObj != null) {
                val n = firstNonBlank(artistObj.optString("name", ""), artistObj.optString("title", ""))
                if (n.isNotBlank()) names.add(n)
                firstId = firstNonBlank(artistObj.optString("id", ""), artistObj.optString("slug", ""))
            } else {
                val direct = firstNonBlank(
                    obj.optString("artist_name", ""),
                    obj.optString("artist", ""),
                    obj.optString("creator", ""),
                    obj.optString("author", "")
                )
                if (direct.isNotBlank()) names.add(direct)
            }
        }
        val joined = if (names.isEmpty()) "Free To Use Artist" else names.distinct().joinToString(", ")
        return joined to firstId
    }

    private fun extractValidatedAudioUrl(obj: JSONObject): String {
        val candidates = mutableListOf<String>()

        fun collectFrom(source: JSONObject) {
            for (key in AUDIO_STRING_KEYS) {
                val v = source.opt(key)
                when (v) {
                    is String -> if (v.isNotBlank()) candidates.add(v.trim())
                    is JSONObject -> {
                        for (nestedKey in AUDIO_NESTED_KEYS) {
                            val nested = v.optString(nestedKey, "").trim()
                            if (nested.isNotBlank()) candidates.add(nested)
                        }
                        val keys = v.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val str = v.optString(k, "").trim()
                            if (str.startsWith("https://", ignoreCase = true) && looksLikeAudioUrl(str)) {
                                candidates.add(str)
                            }
                        }
                    }
                }
            }
        }

        collectFrom(obj)
        for (containerKey in listOf("files", "media", "links", "downloads", "assets")) {
            obj.optJSONObject(containerKey)?.let { collectFrom(it) }
        }

        val validCandidates = candidates
            .distinct()
            .filter { url -> StreamSecurityGuard.validateStreamUrl(url).valid }

        // Prefer explicit audio file extensions / audio paths over generic web page URLs
        return validCandidates.firstOrNull { looksLikeAudioUrl(it) }
            ?: validCandidates.firstOrNull { !it.endsWith(".jpg", true) && !it.endsWith(".png", true) && !it.endsWith(".webp", true) }
            ?: ""
    }

    private fun extractValidatedArtworkUrl(obj: JSONObject): String {
        val candidates = mutableListOf<String>()
        for (key in ARTWORK_KEYS) {
            val value = obj.opt(key)
            when (value) {
                is String -> if (value.isNotBlank()) candidates.add(value.trim())
                is JSONObject -> {
                    for (sizeKey in ARTWORK_SIZE_PREFERENCE) {
                        val s = value.optString(sizeKey, "").trim()
                        if (s.isNotBlank()) candidates.add(s)
                    }
                    val itKeys = value.keys()
                    while (itKeys.hasNext()) {
                        val k = itKeys.next()
                        val s = value.optString(k, "").trim()
                        if (s.startsWith("https://", ignoreCase = true)) candidates.add(s)
                    }
                }
            }
        }
        return candidates.firstOrNull { MediaUtils.isSafeExternalUrl(it) }.orEmpty()
    }

    private fun extractDurationSeconds(obj: JSONObject): Int {
        val ms = obj.optLong("duration_ms", 0L).takeIf { it > 0L }
            ?: obj.optLong("durationMs", 0L).takeIf { it > 0L }
        if (ms != null) return (ms / 1000L).toInt().coerceIn(30, 3600)

        for (key in listOf("duration", "duration_sec", "duration_seconds", "length", "length_seconds", "time")) {
            val raw = obj.opt(key) ?: continue
            when (raw) {
                is Number -> {
                    val v = raw.toDouble()
                    if (v > 0) {
                        val sec = if (v > 3600.0) (v / 1000.0).toInt() else v.toInt()
                        if (sec > 0) return sec.coerceIn(30, 3600)
                    }
                }
                is String -> {
                    val s = raw.trim()
                    if (s.contains(":")) {
                        val parts = s.split(":").mapNotNull { it.trim().toIntOrNull() }
                        val sec = when (parts.size) {
                            2 -> parts[0] * 60 + parts[1]
                            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                            else -> 0
                        }
                        if (sec > 0) return sec.coerceIn(30, 3600)
                    } else {
                        val num = s.toDoubleOrNull()
                        if (num != null && num > 0) {
                            val sec = if (num > 3600.0) (num / 1000.0).toInt() else num.toInt()
                            if (sec > 0) return sec.coerceIn(30, 3600)
                        }
                    }
                }
            }
        }
        return 180
    }

    private fun extractFirstLabel(obj: JSONObject, keys: List<String>, fallback: String): String {
        for (key in keys) {
            val value = obj.opt(key) ?: continue
            when (value) {
                is String -> if (value.isNotBlank() && !value.equals("null", true)) return value.trim()
                is JSONObject -> {
                    val name = firstNonBlank(value.optString("name", ""), value.optString("title", ""), value.optString("label", ""))
                    if (name.isNotBlank()) return name
                }
                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        val el = value.opt(i)
                        val candidate = when (el) {
                            is String -> el.trim()
                            is JSONObject -> firstNonBlank(el.optString("name", ""), el.optString("title", ""), el.optString("label", ""))
                            else -> ""
                        }
                        if (candidate.isNotBlank()) return candidate
                    }
                }
            }
        }
        return fallback
    }

    private fun extractQueryParamNames(getObj: JSONObject): List<String> {
        val params = getObj.optJSONArray("parameters") ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until params.length()) {
            val p = params.optJSONObject(i) ?: continue
            val location = p.optString("in", "query").lowercase(Locale.US)
            val name = p.optString("name", "").trim()
            if (location == "query" && name.isNotBlank()) {
                out.add(name)
            }
        }
        return out
    }

    private fun buildSearchUrl(endpoints: DiscoveredEndpoints, encodedQuery: String, limit: Int): String {
        val base = joinUrl(endpoints.baseUrl, endpoints.searchPath)
        val sep = if (base.contains("?")) "&" else "?"
        return "$base$sep${endpoints.searchQueryParam}=$encodedQuery&${endpoints.limitParam}=$limit"
    }

    private fun buildListUrl(endpoints: DiscoveredEndpoints, limit: Int): String {
        val base = joinUrl(endpoints.baseUrl, endpoints.listPath)
        val sep = if (base.contains("?")) "&" else "?"
        return "$base$sep${endpoints.limitParam}=$limit"
    }

    private fun joinUrl(baseUrl: String, path: String): String {
        val cleanBase = baseUrl.trimEnd('/')
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "$cleanBase$cleanPath"
    }

    private fun looksLikeAudioUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US).substringBefore('?')
        return lower.endsWith(".mp3") ||
            lower.endsWith(".m4a") ||
            lower.endsWith(".aac") ||
            lower.endsWith(".ogg") ||
            lower.endsWith(".wav") ||
            lower.endsWith(".flac") ||
            lower.contains("/audio") ||
            lower.contains("/mp3") ||
            lower.contains("/stream") ||
            lower.contains("/download")
    }

    private fun isAllowedFreeToUseBaseUrl(url: String): Boolean {
        if (!MediaUtils.isSafeExternalUrl(url)) return false
        val host = runCatching { URI(url).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
        return host == "api.freetouse.com" || host == "freetouse.com" || host.endsWith(".freetouse.com")
    }

    private fun firstNonBlank(vararg values: String): String =
        values.firstOrNull { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.trim().orEmpty()

    private fun firstPositiveLong(vararg values: Long): Long =
        values.firstOrNull { it > 0L } ?: 0L

    private fun sanitizeId(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(64)

    private fun slugify(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "artist" }.take(48)

    private fun encodeQuery(raw: String): String =
        runCatching { URLEncoder.encode(raw, "UTF-8") }.getOrDefault(raw)

    companion object {
        const val PROVIDER_ID = "FREETOUSE_OPEN_API"
        const val TRACK_ID_PREFIX = "ftu_track_"
        const val ARTIST_ID_PREFIX = "ftu_artist_"
        const val DEFAULT_BASE_URL = "https://api.freetouse.com/v3"
        const val OPENAPI_SPEC_URL = "https://api.freetouse.com/v3/openapi.json"

        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,64}$")
        private val SEARCH_PARAM_CANDIDATES = listOf("q", "query", "search", "keyword", "term", "text")
        private val LIMIT_PARAM_CANDIDATES = listOf("limit", "per_page", "page_size", "size", "count")
        private val SORT_PARAM_CANDIDATES = listOf("sort", "sort_by", "order", "order_by")
        private val AUDIO_STRING_KEYS = listOf(
            "mp3", "mp3_url", "mp3Url", "audio", "audio_url", "audioUrl",
            "stream_url", "streamUrl", "download_url", "downloadUrl", "file_url", "fileUrl", "file"
        )
        private val AUDIO_NESTED_KEYS = listOf("mp3", "url", "href", "src", "high", "standard", "download", "stream")
        private val ARTWORK_KEYS = listOf(
            "covers", "cover", "cover_url", "coverUrl", "artwork", "artwork_url", "artworkUrl",
            "images", "image", "image_url", "thumbnail", "thumbnail_url"
        )
        private val ARTWORK_SIZE_PREFERENCE = listOf("large", "xl", "original", "500", "480", "400", "medium", "default", "small", "url")
    }
}
