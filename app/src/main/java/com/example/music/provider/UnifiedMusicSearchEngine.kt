package com.example.music.provider

import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Combined multi-provider search snapshot with per-provider grouping, intelligent
 * duplicate merging, and explicit availability reporting.
 */
data class UnifiedSearchSnapshot(
    val query: String = "",
    val combinedSongs: List<ProviderTrackResult> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val playlists: List<VybesPlaylist> = emptyList(),
    val providerBatches: Map<String, ProviderSearchBatch> = emptyMap(),
    val playableCount: Int = 0,
    val unavailableCount: Int = 0,
    val failedProviders: List<String> = emptyList()
)

/**
 * Central Registry & Unified Multi-Provider Music Search + Stream Resolver Engine.
 *
 * Features:
 * - Parallel provider queries with strict per-provider timeout isolation (`withTimeoutOrNull`)
 * - Intelligent duplicate detection & metadata merging (title + artist + duration proximity + artwork richness + playback method priority)
 * - TTL-bounded stream URL caching (`CachedStreamEntry`) with automatic expiry refresh
 * - Never presents an unavailable/unlicensed track as playable
 */
class UnifiedMusicSearchEngine(
    val providers: List<MusicProviderAdapter>,
    private val providerTimeoutMs: Long = 8_000L
) {
    private val streamCache = ConcurrentHashMap<String, CachedStreamEntry>()

    suspend fun checkAllProvidersHealth(): List<ProviderDescriptor> = coroutineScope {
        providers.map { provider ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(providerTimeoutMs) {
                    runCatching { provider.checkHealth() }.getOrElse {
                        ProviderDescriptor(
                            providerId = provider.providerId,
                            displayName = provider.displayName,
                            availability = ProviderAvailability.TEMPORARILY_UNAVAILABLE,
                            playbackMethod = PlaybackMethod.UNAVAILABLE,
                            deliversFullLength = provider.deliversFullLength,
                            downloadPermitted = provider.downloadPermitted,
                            requiresCredentials = provider.requiresCredentials,
                            licensingNotes = provider.licensingNotes,
                            statusDetail = "Health check timed out."
                        )
                    }
                } ?: ProviderDescriptor(
                    providerId = provider.providerId,
                    displayName = provider.displayName,
                    availability = ProviderAvailability.TEMPORARILY_UNAVAILABLE,
                    playbackMethod = PlaybackMethod.UNAVAILABLE,
                    deliversFullLength = provider.deliversFullLength,
                    downloadPermitted = provider.downloadPermitted,
                    requiresCredentials = provider.requiresCredentials,
                    licensingNotes = provider.licensingNotes,
                    statusDetail = "Health check timed out."
                )
            }
        }.awaitAll()
    }

    /**
     * Queries all configured providers in parallel, merges duplicates intelligently across
     * Songs, Artists, Albums, and Playlists, and preserves provider-specific batches.
     */
    suspend fun searchAll(
        query: String,
        localPlaylists: List<VybesPlaylist> = emptyList(),
        limitPerProvider: Int = 20
    ): UnifiedSearchSnapshot = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext UnifiedSearchSnapshot()

        val configured = providers.filter { it.isConfigured() }
        val batches = coroutineScope {
            configured.map { provider ->
                async {
                    val outcome = withTimeoutOrNull(providerTimeoutMs) {
                        runCatching { provider.search(cleanQuery, limitPerProvider) }
                            .getOrElse { ProviderSearchBatch(provider.providerId, provider.displayName, error = it.localizedMessage) }
                    }
                    outcome ?: ProviderSearchBatch(provider.providerId, provider.displayName, error = "Timed out")
                }
            }.awaitAll()
        }

        val providerBatchMap = LinkedHashMap<String, ProviderSearchBatch>()
        val failed = mutableListOf<String>()
        val rawSongs = mutableListOf<ProviderTrackResult>()
        val rawArtists = mutableListOf<MusicArtist>()
        val rawAlbums = mutableListOf<MusicAlbum>()
        val rawPlaylists = mutableListOf<VybesPlaylist>()

        batches.forEach { batch ->
            providerBatchMap[batch.providerId] = batch
            if (!batch.error.isNullOrBlank()) failed.add(batch.providerName)
            rawSongs.addAll(batch.songs)
            rawArtists.addAll(batch.artists)
            rawAlbums.addAll(batch.albums)
            rawPlaylists.addAll(batch.playlists)
        }

        val qLower = cleanQuery.lowercase(Locale.US)
        val matchedPlaylists = (rawPlaylists + localPlaylists.filter { pl ->
            pl.title.lowercase(Locale.US).contains(qLower) ||
                pl.genre.lowercase(Locale.US).contains(qLower) ||
                pl.description.lowercase(Locale.US).contains(qLower)
        }).distinctBy { it.id }

        val mergedSongs = mergeDuplicateTracks(rawSongs, cleanQuery)
        val dedupArtists = rawArtists.distinctBy { it.name.lowercase(Locale.US).trim() }
        val dedupAlbums = rawAlbums.distinctBy { "${it.title.lowercase(Locale.US).trim()}|${it.artistName.lowercase(Locale.US).trim()}" }

        UnifiedSearchSnapshot(
            query = cleanQuery,
            combinedSongs = mergedSongs,
            artists = dedupArtists,
            albums = dedupAlbums,
            playlists = matchedPlaylists,
            providerBatches = providerBatchMap,
            playableCount = mergedSongs.count { it.playable },
            unavailableCount = mergedSongs.count { !it.playable },
            failedProviders = failed
        )
    }

    /**
     * Fetches discovery/trending tracks concurrently across all configured providers,
     * interleaving distinct tracks so no single provider dominates the feed.
     */
    suspend fun fetchUnifiedDiscovery(limitPerProvider: Int = 18): List<ProviderTrackResult> = withContext(Dispatchers.IO) {
        val configured = providers.filter { it.isConfigured() }
        val perProvider = coroutineScope {
            configured.map { provider ->
                async {
                    withTimeoutOrNull(providerTimeoutMs) {
                        runCatching { provider.fetchDiscoveryTracks(limitPerProvider) }.getOrDefault(emptyList())
                    }.orEmpty()
                }
            }.awaitAll()
        }
        val interleaved = interleaveDistinctTracks(perProvider)
        mergeDuplicateTracks(interleaved, queryHint = "")
    }

    suspend fun fetchArtistTracks(artist: MusicArtist, limit: Int = 25): List<ProviderTrackResult> = withContext(Dispatchers.IO) {
        val configured = providers.filter { it.isConfigured() }
        val results = coroutineScope {
            configured.map { provider ->
                async {
                    withTimeoutOrNull(providerTimeoutMs) {
                        runCatching { provider.fetchArtistTracks(artist.id, artist.name, limit) }.getOrDefault(emptyList())
                    }.orEmpty()
                }
            }.awaitAll().flatten()
        }
        mergeDuplicateTracks(results, artist.name)
    }

    suspend fun fetchAlbumTracks(album: MusicAlbum, limit: Int = 25): List<ProviderTrackResult> = withContext(Dispatchers.IO) {
        val configured = providers.filter { it.isConfigured() }
        val results = coroutineScope {
            configured.map { provider ->
                async {
                    withTimeoutOrNull(providerTimeoutMs) {
                        runCatching { provider.fetchAlbumTracks(album.id, album.title, limit) }.getOrDefault(emptyList())
                    }.orEmpty()
                }
            }.awaitAll().flatten()
        }
        mergeDuplicateTracks(results, album.title)
    }

    /**
     * Resolves an authorized playable stream using TTL cache + automatic provider fallback
     * + expired signed-URL refresh.
     */
    suspend fun resolveAuthorizedStream(
        track: VybesTrack,
        preferredQuality: String = "AUTO",
        territoryIso: String = "GLOBAL",
        bypassCache: Boolean = false
    ): StreamResolution {
        val cacheKey = "${track.id}|$preferredQuality|$territoryIso"
        if (!bypassCache) {
            val cached = streamCache[cacheKey]
            if (cached != null && cached.isValid()) {
                return cached.resolution
            }
        }
        for (provider in providers) {
            if (provider.supportsTrack(track)) {
                val resolved = runCatching {
                    provider.resolveStream(track, preferredQuality, territoryIso)
                }.getOrNull()
                if (resolved != null) {
                    if (resolved.playable && resolved.primaryUrl.isNotBlank()) {
                        streamCache[cacheKey] = CachedStreamEntry(resolved)
                    }
                    return resolved
                }
            }
        }
        return StreamResolution(
            trackId = track.id,
            providerId = "UNRESOLVED",
            providerName = "Unavailable",
            playbackMethod = PlaybackMethod.UNAVAILABLE,
            primaryUrl = "",
            playable = false,
            notice = "No authorized full-length stream is available for this track."
        )
    }

    fun invalidateCachedStream(trackId: String) {
        streamCache.keys.removeAll { it.startsWith("$trackId|") }
    }

    /**
     * Generates live search suggestions from recent queries, catalog tracks, artists, and genres.
     */
    fun suggestQueries(
        partialQuery: String,
        tracks: List<VybesTrack>,
        artists: List<MusicArtist>,
        recentSearches: List<String>,
        limit: Int = 8
    ): List<String> {
        val q = partialQuery.trim().lowercase(Locale.US)
        if (q.isBlank()) return recentSearches.take(limit)
        val suggestions = LinkedHashSet<String>()
        recentSearches.filter { it.lowercase(Locale.US).contains(q) }.forEach { suggestions.add(it) }
        artists.filter { it.name.lowercase(Locale.US).contains(q) }.forEach { suggestions.add(it.name) }
        tracks.filter { it.title.lowercase(Locale.US).contains(q) }.forEach { suggestions.add(it.title) }
        tracks.mapNotNull { it.genre.takeIf { g -> g.isNotBlank() && g.lowercase(Locale.US).contains(q) } }
            .forEach { suggestions.add(it) }
        return suggestions.take(limit)
    }

    companion object {
        /**
         * Interleaves tracks from multiple providers round-robin (inspired by Beatly interleaveDistinctTracks)
         * so discovery feeds remain diverse across sources.
         */
        fun interleaveDistinctTracks(buckets: List<List<ProviderTrackResult>>): List<ProviderTrackResult> {
            val maxLen = buckets.maxOfOrNull { it.size } ?: 0
            val out = mutableListOf<ProviderTrackResult>()
            for (idx in 0 until maxLen) {
                for (bucket in buckets) {
                    if (idx < bucket.size) out.add(bucket[idx])
                }
            }
            return out
        }

        /**
         * Intelligent duplicate detection & metadata merging:
         * Matches normalized title + artist + duration proximity (<= 8s when both known),
         * selects the highest-priority playable source, and merges richest artwork/album/duration metadata.
         */
        fun mergeDuplicateTracks(
            candidates: List<ProviderTrackResult>,
            queryHint: String = ""
        ): List<ProviderTrackResult> {
            val grouped = LinkedHashMap<String, MutableList<ProviderTrackResult>>()
            for (item in candidates) {
                val baseKey = normalizeTrackMatchKey(item.track.title, item.track.artistName)
                val existingBucket = grouped[baseKey]
                if (existingBucket == null) {
                    grouped[baseKey] = mutableListOf(item)
                } else {
                    val durationMatches = existingBucket.any { other ->
                        val d1 = other.track.durationMs
                        val d2 = item.track.durationMs
                        d1 <= 0L || d2 <= 0L || abs(d1 - d2) <= 8_000L
                    }
                    if (durationMatches) {
                        existingBucket.add(item)
                    } else {
                        grouped["$baseKey|${item.track.durationMs / 10_000L}"] = mutableListOf(item)
                    }
                }
            }

            val qLower = queryHint.trim().lowercase(Locale.US)
            val qTokens = tokenizeForRelevance(qLower)
            return grouped.values.map { duplicates ->
                val sorted = duplicates.sortedByDescending { rankPlaybackCandidate(it) }
                val primary = sorted.first()
                val bestArtwork = sorted.firstNotNullOfOrNull { it.track.artworkUrl.takeIf { u -> u.isNotBlank() } }
                    ?: primary.track.artworkUrl
                val bestAlbum = sorted.firstNotNullOfOrNull {
                    it.track.albumTitle.takeIf { a -> a.isNotBlank() && !a.equals("Single", true) }
                } ?: primary.track.albumTitle
                val bestDuration = sorted.firstNotNullOfOrNull { it.track.durationMs.takeIf { d -> d > 35_000L } }
                    ?: primary.track.durationMs
                val altProviders = sorted.drop(1).map { it.providerName }.distinct()
                primary.copy(
                    track = primary.track.copy(
                        artworkUrl = bestArtwork,
                        albumTitle = bestAlbum,
                        durationMs = bestDuration
                    ),
                    alternateSources = altProviders
                )
            }.sortedByDescending { result ->
                var score = rankPlaybackCandidate(result)
                if (qLower.isNotBlank()) {
                    val t = result.track.title.lowercase(Locale.US)
                    val a = result.track.artistName.lowercase(Locale.US)
                    val combined = "$t $a"
                    score += when {
                        t == qLower || a == qLower -> 320
                        t.startsWith(qLower) || a.startsWith(qLower) -> 220
                        t.contains(qLower) || a.contains(qLower) -> 160
                        else -> 0
                    }
                    if (qTokens.isNotEmpty()) {
                        val candidateTokens = tokenizeForRelevance(combined)
                        val matchedCount = qTokens.count { qt ->
                            candidateTokens.any { ct ->
                                ct == qt || ct.startsWith(qt) || qt.startsWith(ct) ||
                                    (qt.length >= 4 && ct.length >= 4 && phoneticSkeleton(ct) == phoneticSkeleton(qt))
                            }
                        }
                        if (matchedCount == qTokens.size) {
                            score += 180
                        } else if (matchedCount > 0) {
                            score += (matchedCount * 90) / qTokens.size
                        }
                    }
                }
                score
            }
        }

        private fun tokenizeForRelevance(raw: String): List<String> =
            raw.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .split(Regex("\\s+"))
                .filter { it.length >= 2 }
                .distinct()

        /** Collapses repeated vowels/consonants so Indian/transliterated spellings like "akhiya"/"akhiyaan" and "gulab"/"gulaab" match. */
        private fun phoneticSkeleton(token: String): String =
            token.replace(Regex("(.)\\1+"), "$1")
                .replace("aa", "a")
                .replace("ee", "i")
                .replace("oo", "u")

        private fun rankPlaybackCandidate(item: ProviderTrackResult): Int {
            var score = when {
                !item.playable -> 0
                item.playbackMethod == PlaybackMethod.HLS_ADAPTIVE -> 100
                item.playbackMethod == PlaybackMethod.STUDIO_ORIGINAL -> 95
                item.playbackMethod == PlaybackMethod.DIRECT_HTTPS_STREAM -> 90
                item.playbackMethod == PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF -> 55
                else -> 0
            }
            if (item.track.artworkUrl.isNotBlank()) score += 8
            if (item.track.durationMs > 35_000L) score += 5
            if (item.track.downloadAllowed) score += 4
            return score
        }
    }
}
