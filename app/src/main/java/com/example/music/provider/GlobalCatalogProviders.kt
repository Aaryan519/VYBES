package com.example.music.provider

import com.example.data.MediaUtils
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * 6. Official Apple iTunes Global Music Catalog Provider (`itunes.apple.com`).
 *
 * Zero API key required. Covers virtually every Bollywood, Hindi, Punjabi, Regional, English,
 * Pop, Hip-Hop, K-Pop, and international song, album, and artist worldwide with 600x600 artwork.
 *
 * Licensing safeguard: Strictly ignores iTunes 30-second `previewUrl` clips so VYBES never
 * mislabels a 30-second preview as a full-length song. Exposes verified catalog metadata with
 * one-tap authorized match lookup, full lyrics, and official player handoff.
 */
class ItunesGlobalCatalogProvider(
    private val httpGet: suspend (url: String, headers: Map<String, String>) -> Pair<Int, String>? = { url, headers ->
        SafeProviderHttp.getJson(url = url, headers = headers)
    },
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 45, windowMs = 60_000L)
) : MusicProviderAdapter {

    override val providerId: String = PROVIDER_ID
    override val displayName: String = "Apple iTunes Global Catalog"
    override val deliversFullLength: Boolean = false
    override val downloadPermitted: Boolean = false
    override val requiresCredentials: Boolean = false
    override val licensingNotes: String =
        "Official Apple iTunes global music catalog (songs, artists, albums across all languages). " +
            "30-second previews are disabled; use Play Authorized Match or Official YouTube handoff for full playback."

    override fun isConfigured(): Boolean = true

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith(TRACK_ID_PREFIX) || track.audioProvider == providerId

    override suspend fun checkHealth(): ProviderDescriptor = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val resp = runCatching {
            httpGet("https://itunes.apple.com/search?term=music&entity=song&limit=1", emptyMap())
        }.getOrNull()
        val ok = resp != null && resp.first in 200..299 && resp.second.contains("\"results\"")
        ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = if (ok) ProviderAvailability.CONFIGURED else ProviderAvailability.TEMPORARILY_UNAVAILABLE,
            playbackMethod = PlaybackMethod.UNAVAILABLE,
            deliversFullLength = false,
            downloadPermitted = false,
            requiresCredentials = false,
            licensingNotes = licensingNotes,
            statusDetail = if (ok) {
                "Active — Worldwide song, artist & album discovery ready (zero API key)."
            } else {
                "Apple iTunes catalog temporarily unreachable."
            },
            latencyMs = (System.currentTimeMillis() - started).coerceAtLeast(1L)
        )
    }

    override suspend fun search(query: String, limit: Int): ProviderSearchBatch = withContext(Dispatchers.IO) {
        val cleanQ = query.trim()
        if (cleanQ.length < 2 || !rateLimiter.tryAcquire("${providerId}_search")) {
            return@withContext ProviderSearchBatch(providerId, displayName)
        }
        val safeLimit = limit.coerceIn(1, 35)
        val qEnc = encodeQuery(cleanQ)

        coroutineScope {
            // Query both Apple's India storefront (covering all Indian regional languages) and the global storefront in parallel
            val indiaSongsJob = async {
                runCatching {
                    httpGet("https://itunes.apple.com/search?term=$qEnc&country=IN&entity=song&limit=$safeLimit", emptyMap())
                }.getOrNull()
            }
            val globalSongsJob = async {
                runCatching {
                    httpGet("https://itunes.apple.com/search?term=$qEnc&entity=song&limit=${safeLimit.coerceAtMost(20)}", emptyMap())
                }.getOrNull()
            }
            val albumsJob = async {
                runCatching {
                    httpGet("https://itunes.apple.com/search?term=$qEnc&country=IN&entity=album&limit=${safeLimit.coerceAtMost(15)}", emptyMap())
                }.getOrNull()
            }
            val artistsJob = async {
                runCatching {
                    httpGet("https://itunes.apple.com/search?term=$qEnc&country=IN&entity=musicArtist&limit=${safeLimit.coerceAtMost(12)}", emptyMap())
                }.getOrNull()
            }

            val indiaSongsResp = indiaSongsJob.await()
            val globalSongsResp = globalSongsJob.await()
            val albumsResp = albumsJob.await()
            val artistsResp = artistsJob.await()

            if (indiaSongsResp == null && globalSongsResp == null && albumsResp == null && artistsResp == null) {
                return@coroutineScope ProviderSearchBatch(providerId, displayName, error = "iTunes catalog unreachable")
            }

            val indiaSongs = if (indiaSongsResp != null && indiaSongsResp.first in 200..299) {
                parseSongs(indiaSongsResp.second)
            } else {
                emptyList()
            }
            val globalSongs = if (globalSongsResp != null && globalSongsResp.first in 200..299) {
                parseSongs(globalSongsResp.second)
            } else {
                emptyList()
            }
            val songs = (indiaSongs + globalSongs)
                .distinctBy { it.track.id }
                .take(safeLimit)
            val albums = if (albumsResp != null && albumsResp.first in 200..299) {
                parseAlbums(albumsResp.second)
            } else {
                emptyList()
            }
            val parsedArtists = if (artistsResp != null && artistsResp.first in 200..299) {
                parseArtists(artistsResp.second, songs)
            } else {
                emptyList()
            }
            // Supplement artists from matched songs so artists always have artwork thumbnails
            val derivedArtists = songs.map { res ->
                MusicArtist(
                    id = res.track.artistId,
                    name = res.track.artistName,
                    avatarUrl = res.track.artworkUrl,
                    genre = res.track.genre,
                    verified = true
                )
            }
            val combinedArtists = (parsedArtists + derivedArtists)
                .distinctBy { it.name.lowercase(Locale.US).trim() }
                .take(15)

            ProviderSearchBatch(
                providerId = providerId,
                providerName = displayName,
                songs = songs,
                artists = combinedArtists,
                albums = albums
            )
        }
    }

    /**
     * Fetches live songs, artists, and albums for a specific Indian language (Hindi, Punjabi,
     * Tamil, Telugu, Malayalam, Kannada, Bengali, Marathi, Gujarati, Bhojpuri, Haryanvi, Odia,
     * Assamese, Rajasthani, Urdu/Sufi, Devotional/Classical) directly from Apple's India storefront.
     */
    suspend fun fetchIndianLanguageShelf(
        language: IndianLanguageProfile,
        limit: Int = 20
    ): ProviderHomeBundle = withContext(Dispatchers.IO) {
        if (!rateLimiter.tryAcquire("${providerId}_in_${language.id.lowercase(Locale.US)}")) {
            return@withContext ProviderHomeBundle(providerId = providerId)
        }
        val safeLimit = limit.coerceIn(6, 30)
        val primaryEnc = encodeQuery(language.primarySearchQuery)
        val secondaryTerm = language.featuredQueries.firstOrNull().orEmpty()
        val secondaryEnc = if (secondaryTerm.isNotBlank()) encodeQuery(secondaryTerm) else ""

        coroutineScope {
            val primaryJob = async {
                runCatching {
                    httpGet("https://itunes.apple.com/search?term=$primaryEnc&country=IN&entity=song&limit=$safeLimit", emptyMap())
                }.getOrNull()
            }
            val secondaryJob = async {
                if (secondaryEnc.isBlank()) null else runCatching {
                    httpGet("https://itunes.apple.com/search?term=$secondaryEnc&country=IN&entity=song&limit=${(safeLimit / 2).coerceAtLeast(8)}", emptyMap())
                }.getOrNull()
            }
            val albumsJob = async {
                runCatching {
                    httpGet("https://itunes.apple.com/search?term=$primaryEnc&country=IN&entity=album&limit=10", emptyMap())
                }.getOrNull()
            }

            val primaryResp = primaryJob.await()
            val secondaryResp = secondaryJob.await()
            val albumsResp = albumsJob.await()

            val tagLanguage = if (language.id == IndianMusicLanguageHub.ALL_ID) "" else language.id
            val primarySongs = if (primaryResp != null && primaryResp.first in 200..299) {
                parseSongs(primaryResp.second, languageHint = tagLanguage, regionHint = "India")
            } else emptyList()
            val secondarySongs = if (secondaryResp != null && secondaryResp.first in 200..299) {
                parseSongs(secondaryResp.second, languageHint = tagLanguage, regionHint = "India")
            } else emptyList()

            val combinedSongs = (primarySongs + secondarySongs)
                .distinctBy { it.track.id }
                .take(safeLimit)
            val albums = if (albumsResp != null && albumsResp.first in 200..299) {
                parseAlbums(albumsResp.second)
            } else emptyList()
            val artists = combinedSongs.map { res ->
                MusicArtist(
                    id = res.track.artistId,
                    name = res.track.artistName,
                    avatarUrl = res.track.artworkUrl,
                    genre = res.track.genre,
                    country = "India",
                    languages = if (tagLanguage.isNotBlank()) listOf(tagLanguage) else listOf("Hindi"),
                    verified = true
                )
            }.distinctBy { it.name.lowercase(Locale.US).trim() }.take(12)

            ProviderHomeBundle(
                providerId = providerId,
                trendingSongs = combinedSongs,
                popularArtists = artists,
                newReleases = albums
            )
        }
    }

    /**
     * Fetches a balanced multi-language India Top Hits bundle across Hindi, Punjabi, Tamil, and Telugu
     * for instant landing discovery in VYBES Music.
     */
    suspend fun fetchIndiaTopChartsBundle(limit: Int = 20): ProviderHomeBundle = withContext(Dispatchers.IO) {
        val coreLangs = listOf("Hindi", "Punjabi", "Tamil", "Telugu")
        coroutineScope {
            val shelves = coreLangs.map { langId ->
                async {
                    val profile = IndianMusicLanguageHub.findById(langId)
                    val qEnc = encodeQuery(profile.primarySearchQuery)
                    val resp = runCatching {
                        httpGet("https://itunes.apple.com/search?term=$qEnc&country=IN&entity=song&limit=8", emptyMap())
                    }.getOrNull()
                    if (resp != null && resp.first in 200..299) {
                        parseSongs(resp.second, languageHint = langId, regionHint = "India")
                    } else {
                        emptyList()
                    }
                }
            }.map { it.await() }

            val interleaved = UnifiedMusicSearchEngine.interleaveDistinctTracks(shelves).take(limit)
            val artists = interleaved.map { res ->
                MusicArtist(
                    id = res.track.artistId,
                    name = res.track.artistName,
                    avatarUrl = res.track.artworkUrl,
                    genre = res.track.genre,
                    country = "India",
                    languages = listOf(res.track.language.ifBlank { "Hindi" }),
                    verified = true
                )
            }.distinctBy { it.name.lowercase(Locale.US).trim() }.take(12)

            ProviderHomeBundle(
                providerId = providerId,
                trendingSongs = interleaved,
                popularArtists = artists
            )
        }
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> = emptyList()

    override suspend fun fetchArtistTracks(artistId: String, artistName: String, limit: Int): List<ProviderTrackResult> =
        withContext(Dispatchers.IO) {
            val rawId = artistId.removePrefix(ARTIST_ID_PREFIX).trim()
            if (rawId.isNotBlank() && rawId.all { it.isDigit() } && rateLimiter.tryAcquire("${providerId}_lookup")) {
                val resp = runCatching {
                    httpGet("https://itunes.apple.com/lookup?id=$rawId&entity=song&limit=${limit.coerceIn(1, 30)}", emptyMap())
                }.getOrNull()
                if (resp != null && resp.first in 200..299) {
                    val parsed = parseSongs(resp.second)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
            if (artistName.isNotBlank()) search(artistName, limit).songs else emptyList()
        }

    override suspend fun fetchAlbumTracks(albumId: String, albumTitle: String, limit: Int): List<ProviderTrackResult> =
        withContext(Dispatchers.IO) {
            val rawId = albumId.removePrefix(ALBUM_ID_PREFIX).trim()
            if (rawId.isNotBlank() && rawId.all { it.isDigit() } && rateLimiter.tryAcquire("${providerId}_lookup")) {
                val resp = runCatching {
                    httpGet("https://itunes.apple.com/lookup?id=$rawId&entity=song&limit=${limit.coerceIn(1, 50)}", emptyMap())
                }.getOrNull()
                if (resp != null && resp.first in 200..299) {
                    val parsed = parseSongs(resp.second)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
            if (albumTitle.isNotBlank()) search(albumTitle, limit).songs else emptyList()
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
            notice = "Catalog metadata via Apple iTunes — tap Play Authorized Match or Listen on YouTube."
        )
    }

    internal fun parseSongs(
        jsonText: String,
        languageHint: String = "",
        regionHint: String = ""
    ): List<ProviderTrackResult> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<ProviderTrackResult>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val wrapperType = item.optString("wrapperType").trim()
            val kind = item.optString("kind").trim()
            if (wrapperType.isNotBlank() && wrapperType != "track") continue
            if (kind.isNotBlank() && kind != "song" && kind != "music-video") continue
            val trackIdRaw = item.optLong("trackId", 0L)
            val title = item.optString("trackName").trim()
            if (trackIdRaw <= 0L || title.isBlank()) continue
            val artistIdRaw = item.optLong("artistId", 0L)
            val artistName = item.optString("artistName").trim().ifBlank { "Unknown Artist" }
            val collectionIdRaw = item.optLong("collectionId", 0L)
            val albumTitle = item.optString("collectionName").trim().ifBlank { "Single" }
            val artwork = upgradeItunesArtwork(item.optString("artworkUrl100").ifBlank { item.optString("artworkUrl60") })
            val durationMs = item.optLong("trackTimeMillis", 0L).coerceAtLeast(0L)
            val genre = item.optString("primaryGenreName").trim().ifBlank { "Music" }
            val releaseDate = item.optString("releaseDate").take(10)
            val explicit = item.optString("trackExplicitness").equals("explicit", ignoreCase = true)
            val viewUrl = MediaUtils.normalizeHttpsUrl(item.optString("trackViewUrl").trim())
            val resolvedLanguage = languageHint.ifBlank {
                if (genre.contains("Bollywood", ignoreCase = true) || genre.contains("Hindi", ignoreCase = true)) "Hindi"
                else if (genre.contains("Tamil", ignoreCase = true)) "Tamil"
                else if (genre.contains("Telugu", ignoreCase = true)) "Telugu"
                else if (genre.contains("Punjabi", ignoreCase = true)) "Punjabi"
                else if (genre.contains("Malayalam", ignoreCase = true)) "Malayalam"
                else if (genre.contains("Kannada", ignoreCase = true)) "Kannada"
                else if (genre.contains("Bengali", ignoreCase = true)) "Bengali"
                else if (genre.contains("Marathi", ignoreCase = true)) "Marathi"
                else if (genre.contains("Gujarati", ignoreCase = true)) "Gujarati"
                else if (genre.contains("Bhojpuri", ignoreCase = true)) "Bhojpuri"
                else ""
            }
            val resolvedRegion = regionHint.ifBlank {
                if (resolvedLanguage.isNotBlank() || genre.contains("Indian", ignoreCase = true)) "India" else "Global"
            }

            val track = VybesTrack(
                id = "$TRACK_ID_PREFIX$trackIdRaw",
                title = title,
                artistId = if (artistIdRaw > 0L) "$ARTIST_ID_PREFIX$artistIdRaw" else "${ARTIST_ID_PREFIX}${slug(artistName)}",
                artistName = artistName,
                albumId = if (collectionIdRaw > 0L) "$ALBUM_ID_PREFIX$collectionIdRaw" else "",
                albumTitle = albumTitle,
                genre = genre,
                language = resolvedLanguage.ifBlank { "Global" },
                region = resolvedRegion,
                country = resolvedRegion,
                artworkUrl = artwork,
                // Strictly scrub 30s previewUrl so VYBES never treats previews as full-length audio
                audioUrl = "",
                fullAudioUrl = "",
                streamType = VybesTrack.STREAM_TYPE_METADATA_ONLY,
                audioProvider = providerId,
                durationMs = durationMs,
                releaseDate = releaseDate,
                explicit = explicit,
                licenseType = "ITUNES_CATALOG_METADATA",
                licenseUrl = viewUrl,
                copyrightOwner = artistName,
                attributionText = "Global Catalog via Apple iTunes · $artistName",
                rightsVerified = false,
                streamingAllowed = false,
                downloadAllowed = false,
                status = "METADATA_ONLY"
            )
            out.add(
                ProviderTrackResult(
                    sourceId = trackIdRaw.toString(),
                    providerId = providerId,
                    providerName = displayName,
                    track = track,
                    playbackMethod = PlaybackMethod.UNAVAILABLE,
                    playable = false,
                    unavailabilityReason = "Global catalog match — tap Play Authorized Match or Listen on YouTube.",
                    usageRestrictions = "Official catalog metadata only (30-second previews disabled)."
                )
            )
        }
        return out
    }

    internal fun parseAlbums(jsonText: String): List<MusicAlbum> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<MusicAlbum>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val colId = item.optLong("collectionId", 0L)
            val title = item.optString("collectionName").trim()
            if (colId <= 0L || title.isBlank()) continue
            out.add(
                MusicAlbum(
                    id = "$ALBUM_ID_PREFIX$colId",
                    title = title,
                    artistName = item.optString("artistName").trim().ifBlank { "Various Artists" },
                    artworkUrl = upgradeItunesArtwork(item.optString("artworkUrl100")),
                    releaseDate = item.optString("releaseDate").take(10),
                    genre = item.optString("primaryGenreName").trim().ifBlank { "Album" }
                )
            )
        }
        return out
    }

    private fun parseArtists(jsonText: String, fallbackSongs: List<ProviderTrackResult>): List<MusicArtist> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("results") ?: return emptyList()
        val out = mutableListOf<MusicArtist>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val artId = item.optLong("artistId", 0L)
            val name = item.optString("artistName").trim()
            if (artId <= 0L || name.isBlank()) continue
            val matchingArt = fallbackSongs.firstOrNull {
                it.track.artistName.contains(name, ignoreCase = true) && it.track.artworkUrl.isNotBlank()
            }?.track?.artworkUrl.orEmpty()
            out.add(
                MusicArtist(
                    id = "$ARTIST_ID_PREFIX$artId",
                    name = name,
                    avatarUrl = matchingArt,
                    genre = item.optString("primaryGenreName").trim().ifBlank { "Music" },
                    verified = true
                )
            )
        }
        return out
    }

    private fun upgradeItunesArtwork(raw: String): String {
        val normalized = MediaUtils.normalizeHttpsUrl(raw.trim())
        if (normalized.isBlank()) return ""
        return normalized
            .replace("100x100bb", "600x600bb")
            .replace("60x60bb", "600x600bb")
    }

    private fun encodeQuery(q: String): String =
        runCatching { URLEncoder.encode(q, "UTF-8") }.getOrDefault(q)

    private fun slug(raw: String): String =
        raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_").take(36).ifBlank { "artist" }

    companion object {
        const val PROVIDER_ID = "ITUNES_GLOBAL_CATALOG"
        const val TRACK_ID_PREFIX = "it_track_"
        const val ALBUM_ID_PREFIX = "it_album_"
        const val ARTIST_ID_PREFIX = "it_artist_"
    }
}

/**
 * 7. Official Deezer Public Global Catalog Provider (`api.deezer.com`).
 *
 * Zero API key required. Searches global songs, artists, albums, and curated playlists across
 * Bollywood, Hindi, Punjabi, Pop, Hip-Hop, Electronic, and international catalogs.
 *
 * Licensing safeguard: Strictly strips Deezer 30-second `preview` URLs so previews are never
 * presented as full-length audio.
 */
class DeezerGlobalCatalogProvider(
    private val httpGet: suspend (url: String, headers: Map<String, String>) -> Pair<Int, String>? = { url, headers ->
        SafeProviderHttp.getJson(url = url, headers = headers)
    },
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 45, windowMs = 60_000L)
) : MusicProviderAdapter {

    override val providerId: String = PROVIDER_ID
    override val displayName: String = "Deezer Global Catalog"
    override val deliversFullLength: Boolean = false
    override val downloadPermitted: Boolean = false
    override val requiresCredentials: Boolean = false
    override val licensingNotes: String =
        "Official Deezer public global catalog (songs, artists, albums, playlists). " +
            "30-second previews are disabled; use Play Authorized Match or Official YouTube handoff for full playback."

    override fun isConfigured(): Boolean = true

    override fun supportsTrack(track: VybesTrack): Boolean =
        track.id.startsWith(TRACK_ID_PREFIX) || track.audioProvider == providerId

    override suspend fun checkHealth(): ProviderDescriptor = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val resp = runCatching {
            httpGet("https://api.deezer.com/chart/0/tracks?limit=1", emptyMap())
        }.getOrNull()
        val ok = resp != null && resp.first in 200..299 && resp.second.contains("\"data\"")
        ProviderDescriptor(
            providerId = providerId,
            displayName = displayName,
            availability = if (ok) ProviderAvailability.CONFIGURED else ProviderAvailability.TEMPORARILY_UNAVAILABLE,
            playbackMethod = PlaybackMethod.UNAVAILABLE,
            deliversFullLength = false,
            downloadPermitted = false,
            requiresCredentials = false,
            licensingNotes = licensingNotes,
            statusDetail = if (ok) {
                "Active — Global tracks, artists, albums & playlists discovery ready (zero API key)."
            } else {
                "Deezer global catalog temporarily unreachable."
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
        val qEnc = encodeQuery(cleanQ)

        coroutineScope {
            val tracksJob = async {
                runCatching { httpGet("https://api.deezer.com/search/track?q=$qEnc&limit=$safeLimit", emptyMap()) }.getOrNull()
            }
            val artistsJob = async {
                runCatching { httpGet("https://api.deezer.com/search/artist?q=$qEnc&limit=${safeLimit.coerceAtMost(12)}", emptyMap()) }.getOrNull()
            }
            val albumsJob = async {
                runCatching { httpGet("https://api.deezer.com/search/album?q=$qEnc&limit=${safeLimit.coerceAtMost(12)}", emptyMap()) }.getOrNull()
            }
            val playlistsJob = async {
                runCatching { httpGet("https://api.deezer.com/search/playlist?q=$qEnc&limit=${safeLimit.coerceAtMost(10)}", emptyMap()) }.getOrNull()
            }

            val tracksResp = tracksJob.await()
            val artistsResp = artistsJob.await()
            val albumsResp = albumsJob.await()
            val playlistsResp = playlistsJob.await()

            if (tracksResp == null && artistsResp == null && albumsResp == null && playlistsResp == null) {
                return@coroutineScope ProviderSearchBatch(providerId, displayName, error = "Deezer catalog unreachable")
            }

            ProviderSearchBatch(
                providerId = providerId,
                providerName = displayName,
                songs = if (tracksResp != null && tracksResp.first in 200..299) parseTracks(tracksResp.second) else emptyList(),
                artists = if (artistsResp != null && artistsResp.first in 200..299) parseArtists(artistsResp.second) else emptyList(),
                albums = if (albumsResp != null && albumsResp.first in 200..299) parseAlbums(albumsResp.second) else emptyList(),
                playlists = if (playlistsResp != null && playlistsResp.first in 200..299) parsePlaylists(playlistsResp.second) else emptyList()
            )
        }
    }

    override suspend fun fetchDiscoveryTracks(limit: Int): List<ProviderTrackResult> = emptyList()

    /**
     * Fetches live worldwide charts (top tracks, top artists, top albums, curated playlists)
     * directly from Deezer's free public chart endpoints (zero API key required).
     */
    suspend fun fetchGlobalChartsBundle(limit: Int = 12): ProviderHomeBundle = withContext(Dispatchers.IO) {
        if (!rateLimiter.tryAcquire("${providerId}_charts")) {
            return@withContext ProviderHomeBundle(providerId = providerId)
        }
        val safeLimit = limit.coerceIn(4, 25)
        coroutineScope {
            val tracksJob = async {
                runCatching { httpGet("https://api.deezer.com/chart/0/tracks?limit=$safeLimit", emptyMap()) }.getOrNull()
            }
            val artistsJob = async {
                runCatching { httpGet("https://api.deezer.com/chart/0/artists?limit=${safeLimit.coerceAtMost(12)}", emptyMap()) }.getOrNull()
            }
            val albumsJob = async {
                runCatching { httpGet("https://api.deezer.com/chart/0/albums?limit=${safeLimit.coerceAtMost(12)}", emptyMap()) }.getOrNull()
            }
            val playlistsJob = async {
                runCatching { httpGet("https://api.deezer.com/chart/0/playlists?limit=${safeLimit.coerceAtMost(10)}", emptyMap()) }.getOrNull()
            }

            val tracksResp = tracksJob.await()
            val artistsResp = artistsJob.await()
            val albumsResp = albumsJob.await()
            val playlistsResp = playlistsJob.await()

            ProviderHomeBundle(
                providerId = providerId,
                trendingSongs = if (tracksResp != null && tracksResp.first in 200..299) parseTracks(tracksResp.second) else emptyList(),
                popularArtists = if (artistsResp != null && artistsResp.first in 200..299) parseArtists(artistsResp.second) else emptyList(),
                newReleases = if (albumsResp != null && albumsResp.first in 200..299) parseAlbums(albumsResp.second) else emptyList(),
                featuredPlaylists = if (playlistsResp != null && playlistsResp.first in 200..299) parsePlaylists(playlistsResp.second) else emptyList()
            )
        }
    }

    override suspend fun fetchArtistTracks(artistId: String, artistName: String, limit: Int): List<ProviderTrackResult> =
        withContext(Dispatchers.IO) {
            val rawId = artistId.removePrefix(ARTIST_ID_PREFIX).trim()
            if (rawId.isNotBlank() && rawId.all { it.isDigit() } && rateLimiter.tryAcquire("${providerId}_artist")) {
                val resp = runCatching {
                    httpGet("https://api.deezer.com/artist/$rawId/top?limit=${limit.coerceIn(1, 30)}", emptyMap())
                }.getOrNull()
                if (resp != null && resp.first in 200..299) {
                    val parsed = parseTracks(resp.second)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
            if (artistName.isNotBlank()) search(artistName, limit).songs else emptyList()
        }

    override suspend fun fetchAlbumTracks(albumId: String, albumTitle: String, limit: Int): List<ProviderTrackResult> =
        withContext(Dispatchers.IO) {
            val rawId = albumId.removePrefix(ALBUM_ID_PREFIX).trim()
            if (rawId.isNotBlank() && rawId.all { it.isDigit() } && rateLimiter.tryAcquire("${providerId}_album")) {
                val resp = runCatching {
                    httpGet("https://api.deezer.com/album/$rawId/tracks?limit=${limit.coerceIn(1, 50)}", emptyMap())
                }.getOrNull()
                if (resp != null && resp.first in 200..299) {
                    val parsed = parseTracks(resp.second, fallbackAlbumId = albumId, fallbackAlbumTitle = albumTitle)
                    if (parsed.isNotEmpty()) return@withContext parsed
                }
            }
            if (albumTitle.isNotBlank()) search(albumTitle, limit).songs else emptyList()
        }

    suspend fun fetchPlaylistDetails(playlistId: String, fallbackPlaylist: VybesPlaylist? = null): ProviderPlaylistDetails? =
        withContext(Dispatchers.IO) {
            val rawId = playlistId.removePrefix(PLAYLIST_ID_PREFIX).trim()
            if (rawId.isBlank() || !rawId.all { it.isDigit() }) return@withContext null
            val resp = runCatching {
                httpGet("https://api.deezer.com/playlist/$rawId/tracks?limit=35", emptyMap())
            }.getOrNull() ?: return@withContext null
            if (resp.first !in 200..299) return@withContext null
            val tracks = parseTracks(resp.second)
            val basePl = fallbackPlaylist ?: VybesPlaylist(
                id = "$PLAYLIST_ID_PREFIX$rawId",
                ownerId = providerId,
                ownerUsername = "deezer",
                title = "Deezer Playlist",
                genre = "Global",
                visibility = "PUBLIC"
            )
            ProviderPlaylistDetails(
                playlist = basePl.copy(tracks = tracks.map { it.track.id }),
                tracks = tracks
            )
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
            notice = "Catalog metadata via Deezer — tap Play Authorized Match or Listen on YouTube."
        )
    }

    internal fun parseTracks(
        jsonText: String,
        fallbackAlbumId: String = "",
        fallbackAlbumTitle: String = ""
    ): List<ProviderTrackResult> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<ProviderTrackResult>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawId = item.optLong("id", 0L)
            val title = item.optString("title").trim()
            if (rawId <= 0L || title.isBlank()) continue
            val artistObj = item.optJSONObject("artist")
            val artistIdRaw = artistObj?.optLong("id", 0L) ?: 0L
            val artistName = artistObj?.optString("name")?.trim().orEmpty().ifBlank { "Unknown Artist" }
            val albumObj = item.optJSONObject("album")
            val albumIdRaw = albumObj?.optLong("id", 0L) ?: 0L
            val albumTitle = albumObj?.optString("title")?.trim().orEmpty()
                .ifBlank { fallbackAlbumTitle.ifBlank { "Single" } }
            val artwork = MediaUtils.normalizeHttpsUrl(
                albumObj?.optString("cover_big")?.ifBlank { null }
                    ?: albumObj?.optString("cover_xl")?.ifBlank { null }
                    ?: albumObj?.optString("cover_medium")?.ifBlank { null }
                    ?: artistObj?.optString("picture_big").orEmpty()
            )
            val durationSec = item.optLong("duration", 0L).coerceAtLeast(0L)
            val explicit = item.optBoolean("explicit_lyrics", false)
            val link = MediaUtils.normalizeHttpsUrl(item.optString("link").trim())

            val track = VybesTrack(
                id = "$TRACK_ID_PREFIX$rawId",
                title = title,
                artistId = if (artistIdRaw > 0L) "$ARTIST_ID_PREFIX$artistIdRaw" else "${ARTIST_ID_PREFIX}$rawId",
                artistName = artistName,
                albumId = when {
                    albumIdRaw > 0L -> "$ALBUM_ID_PREFIX$albumIdRaw"
                    fallbackAlbumId.isNotBlank() -> fallbackAlbumId
                    else -> ""
                },
                albumTitle = albumTitle,
                genre = "Global",
                artworkUrl = artwork,
                // Strictly ignore Deezer 30s preview URL
                audioUrl = "",
                fullAudioUrl = "",
                streamType = VybesTrack.STREAM_TYPE_METADATA_ONLY,
                audioProvider = providerId,
                durationMs = durationSec * 1_000L,
                explicit = explicit,
                licenseType = "DEEZER_CATALOG_METADATA",
                licenseUrl = link,
                copyrightOwner = artistName,
                attributionText = "Global Catalog via Deezer · $artistName",
                rightsVerified = false,
                streamingAllowed = false,
                downloadAllowed = false,
                status = "METADATA_ONLY"
            )
            out.add(
                ProviderTrackResult(
                    sourceId = rawId.toString(),
                    providerId = providerId,
                    providerName = displayName,
                    track = track,
                    playbackMethod = PlaybackMethod.UNAVAILABLE,
                    playable = false,
                    unavailabilityReason = "Global catalog match — tap Play Authorized Match or Listen on YouTube.",
                    usageRestrictions = "Official catalog metadata only (30-second previews disabled)."
                )
            )
        }
        return out
    }

    internal fun parseArtists(jsonText: String): List<MusicArtist> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<MusicArtist>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawId = item.optLong("id", 0L)
            val name = item.optString("name").trim()
            if (rawId <= 0L || name.isBlank()) continue
            val avatar = MediaUtils.normalizeHttpsUrl(
                item.optString("picture_big").ifBlank { item.optString("picture_medium") }
            )
            out.add(
                MusicArtist(
                    id = "$ARTIST_ID_PREFIX$rawId",
                    name = name,
                    avatarUrl = avatar,
                    genre = "Global",
                    verified = true,
                    followersCount = item.optLong("nb_fan", 0L).coerceAtLeast(0L)
                )
            )
        }
        return out
    }

    internal fun parseAlbums(jsonText: String): List<MusicAlbum> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<MusicAlbum>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawId = item.optLong("id", 0L)
            val title = item.optString("title").trim()
            if (rawId <= 0L || title.isBlank()) continue
            val artistName = item.optJSONObject("artist")?.optString("name")?.trim().orEmpty().ifBlank { "Various Artists" }
            val cover = MediaUtils.normalizeHttpsUrl(
                item.optString("cover_big").ifBlank { item.optString("cover_medium") }
            )
            out.add(
                MusicAlbum(
                    id = "$ALBUM_ID_PREFIX$rawId",
                    title = title,
                    artistName = artistName,
                    artworkUrl = cover,
                    genre = "Album"
                )
            )
        }
        return out
    }

    internal fun parsePlaylists(jsonText: String): List<VybesPlaylist> {
        val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<VybesPlaylist>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val rawId = item.optLong("id", 0L)
            val title = item.optString("title").trim()
            if (rawId <= 0L || title.isBlank()) continue
            val cover = MediaUtils.normalizeHttpsUrl(
                item.optString("picture_big").ifBlank { item.optString("picture_medium") }
            )
            val creator = item.optJSONObject("user")?.optString("name")?.trim().orEmpty().ifBlank { "Deezer" }
            val nbTracks = item.optInt("nb_tracks", 0)
            out.add(
                VybesPlaylist(
                    id = "$PLAYLIST_ID_PREFIX$rawId",
                    ownerId = providerId,
                    ownerUsername = creator,
                    title = title,
                    description = if (nbTracks > 0) "$nbTracks tracks • Curated playlist" else "Global playlist",
                    genre = "Global",
                    coverUrl = cover,
                    visibility = "PUBLIC"
                )
            )
        }
        return out
    }

    private fun encodeQuery(q: String): String =
        runCatching { URLEncoder.encode(q, "UTF-8") }.getOrDefault(q)

    companion object {
        const val PROVIDER_ID = "DEEZER_GLOBAL_CATALOG"
        const val TRACK_ID_PREFIX = "dz_track_"
        const val ALBUM_ID_PREFIX = "dz_album_"
        const val ARTIST_ID_PREFIX = "dz_artist_"
        const val PLAYLIST_ID_PREFIX = "dz_playlist_"
    }
}
