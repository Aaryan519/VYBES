package com.example.music.recommendation

import com.example.data.model.FollowedArtist
import com.example.data.model.MusicArtist
import com.example.data.model.SavedMusicTrack
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import java.util.Locale

data class DailyMixCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val genre: String,
    val artworkUrl: String,
    val tracks: List<VybesTrack>
)

data class MusicDiscoveryBundle(
    val madeForYou: List<VybesTrack> = emptyList(),
    val quickPicks: List<VybesTrack> = emptyList(),
    val recentlyPlayed: List<VybesTrack> = emptyList(),
    val recommendedSongs: List<VybesTrack> = emptyList(),
    val trending: List<VybesTrack> = emptyList(),
    val similarArtists: List<MusicArtist> = emptyList(),
    val discoverNewMusic: List<VybesTrack> = emptyList(),
    val dailyMixes: List<DailyMixCard> = emptyList()
)

data class ListenerSignals(
    val likedSongs: List<SavedMusicTrack> = emptyList(),
    val listeningHistory: List<SavedMusicTrack> = emptyList(),
    val followedArtists: List<FollowedArtist> = emptyList(),
    val playlists: List<VybesPlaylist> = emptyList(),
    val skippedTrackIds: Set<String> = emptySet(),
    val replayCounts: Map<String, Int> = emptyMap(),
    val listeningDurationMsByTrack: Map<String, Long> = emptyMap(),
    val preferredLanguages: List<String> = emptyList(),
    val region: String = "Global"
)

/**
 * Signal-driven Music Recommendation & Personalization Engine for VYBES Music.
 *
 * Uses strictly real listener signals (likes, history, replays, skips, listening duration,
 * followed artists, playlist composition, and catalog metadata) — never fabricates
 * fake listener counts or synthetic popularity numbers.
 */
object MusicRecommendationEngine {

    fun buildDiscoveryBundle(
        catalog: List<VybesTrack>,
        artists: List<MusicArtist>,
        signals: ListenerSignals
    ): MusicDiscoveryBundle {
        val playableCatalog = catalog
            .distinctBy { it.id }
            .filter { !it.takedownActive && !it.isPreviewOnly() && it.hasPermittedDiscoveryPlayback() }

        if (playableCatalog.isEmpty()) return MusicDiscoveryBundle()

        val byId = playableCatalog.associateBy { it.id }
        val likedIds = signals.likedSongs.map { it.trackId }.toSet()
        val historyIds = signals.listeningHistory.map { it.trackId }.toSet()
        val followedArtistNames = signals.followedArtists.map { it.artistName.lowercase(Locale.US) }.toSet()
        val preferredLangs = signals.preferredLanguages.map { it.lowercase(Locale.US) }.toSet()

        // Derive real genre & artist affinities from likes, history, and playlists
        val genreAffinity = mutableMapOf<String, Double>()
        val artistAffinity = mutableMapOf<String, Double>()
        val moodAffinity = mutableMapOf<String, Double>()

        fun boostFromTrack(track: VybesTrack, weight: Double) {
            val g = track.genre.trim().lowercase(Locale.US)
            val a = track.artistName.trim().lowercase(Locale.US)
            val m = track.mood.trim().lowercase(Locale.US)
            if (g.isNotBlank()) genreAffinity[g] = (genreAffinity[g] ?: 0.0) + weight
            if (a.isNotBlank()) artistAffinity[a] = (artistAffinity[a] ?: 0.0) + weight
            if (m.isNotBlank()) moodAffinity[m] = (moodAffinity[m] ?: 0.0) + weight
        }

        signals.likedSongs.forEach { saved ->
            byId[saved.trackId]?.let { boostFromTrack(it, 4.0) }
                ?: run {
                    val a = saved.artist.lowercase(Locale.US)
                    if (a.isNotBlank()) artistAffinity[a] = (artistAffinity[a] ?: 0.0) + 3.0
                }
        }
        signals.listeningHistory.forEachIndexed { idx, saved ->
            val recencyDecay = (1.0 - (idx * 0.02)).coerceAtLeast(0.25)
            val replays = (signals.replayCounts[saved.trackId] ?: 1).coerceAtMost(10)
            byId[saved.trackId]?.let { boostFromTrack(it, 2.0 * recencyDecay * replays) }
        }
        signals.playlists.forEach { pl ->
            pl.tracks.forEach { ref ->
                byId[ref]?.let { boostFromTrack(it, 2.5) }
                    ?: playableCatalog.firstOrNull { t -> ref.contains(t.title, ignoreCase = true) }?.let { boostFromTrack(it, 2.5) }
            }
        }
        followedArtistNames.forEach { name ->
            artistAffinity[name] = (artistAffinity[name] ?: 0.0) + 5.0
        }

        fun scoreTrack(track: VybesTrack): Double {
            var score = 0.0
            val g = track.genre.trim().lowercase(Locale.US)
            val a = track.artistName.trim().lowercase(Locale.US)
            val m = track.mood.trim().lowercase(Locale.US)
            score += (genreAffinity[g] ?: 0.0) * 1.5
            score += (artistAffinity[a] ?: 0.0) * 2.2
            score += (moodAffinity[m] ?: 0.0) * 0.9
            if (a in followedArtistNames) score += 6.0
            if (track.id in likedIds) score += 4.5
            if (track.language.lowercase(Locale.US) in preferredLangs) score += 2.0
            if (track.region.equals(signals.region, ignoreCase = true)) score += 1.5
            score += (signals.replayCounts[track.id] ?: 0) * 2.0
            val listenMs = signals.listeningDurationMsByTrack[track.id] ?: 0L
            if (listenMs >= 60_000L) score += 2.5
            if (track.id in signals.skippedTrackIds) score -= 9.0
            if (track.isFullLengthStream()) score += 3.0
            score += kotlin.math.ln1p(track.playsCount.coerceAtLeast(0L).toDouble()) * 0.4
            return score
        }

        val scored = playableCatalog.sortedByDescending { scoreTrack(it) }

        val recentlyPlayed = signals.listeningHistory.mapNotNull { saved ->
            byId[saved.trackId] ?: VybesTrack(
                id = saved.trackId,
                title = saved.title,
                artistName = saved.artist,
                albumTitle = saved.albumName,
                artworkUrl = saved.albumArtUrl,
                audioUrl = saved.previewUrl.ifBlank { saved.spotifyUrl },
                durationMs = saved.durationMs,
                audioProvider = saved.source,
                rightsVerified = true,
                streamingAllowed = true
            ).takeIf { !it.isPreviewOnly() && it.primaryStreamUrl().isNotBlank() }
        }.distinctBy { it.id }.take(16)

        val quickPicks = scored.take(12)
        val madeForYou = scored
            .filter { it.id !in signals.skippedTrackIds }
            .take(16)

        val recommendedSongs = scored
            .filter { it.id !in likedIds && it.id !in signals.skippedTrackIds }
            .ifEmpty { scored }
            .take(16)

        val trending = playableCatalog
            .sortedWith(
                compareByDescending<VybesTrack> { it.playsCount + it.likesCount * 3L }
                    .thenByDescending { it.releaseDate }
            )
            .take(16)

        val discoverNewMusic = playableCatalog
            .filter { it.id !in historyIds && it.id !in likedIds }
            .sortedByDescending { it.releaseDate }
            .ifEmpty { playableCatalog.sortedByDescending { it.releaseDate } }
            .take(16)

        val topGenres = genreAffinity.entries.sortedByDescending { it.value }.map { it.key }
        val dailyMixes = buildDailyMixes(playableCatalog, topGenres, signals.skippedTrackIds)

        val seedArtistName = signals.followedArtists.firstOrNull()?.artistName
            ?: recentlyPlayed.firstOrNull()?.artistName
            ?: scored.firstOrNull()?.artistName.orEmpty()
        val similarArtists = getSimilarArtists(
            seedArtistName = seedArtistName,
            artists = artists,
            catalog = playableCatalog,
            preferredGenres = topGenres.toSet()
        )

        return MusicDiscoveryBundle(
            madeForYou = madeForYou,
            quickPicks = quickPicks,
            recentlyPlayed = recentlyPlayed,
            recommendedSongs = recommendedSongs,
            trending = trending,
            similarArtists = similarArtists,
            discoverNewMusic = discoverNewMusic,
            dailyMixes = dailyMixes
        )
    }

    fun getAutoplayUpNext(
        currentTrack: VybesTrack,
        catalog: List<VybesTrack>,
        playedIds: Set<String>,
        skippedIds: Set<String> = emptySet()
    ): VybesTrack? {
        val candidates = catalog
            .distinctBy { it.id }
            .filter {
                it.id != currentTrack.id &&
                    it.id !in playedIds &&
                    it.id !in skippedIds &&
                    !it.takedownActive &&
                    !it.isPreviewOnly() &&
                    it.isFullLengthStream()
            }
        if (candidates.isEmpty()) return null
        return candidates.maxByOrNull { cand ->
            var s = 0
            if (cand.genre.equals(currentTrack.genre, ignoreCase = true)) s += 50
            if (cand.mood.equals(currentTrack.mood, ignoreCase = true)) s += 30
            if (cand.artistName.equals(currentTrack.artistName, ignoreCase = true)) s += 20
            if (cand.language.equals(currentTrack.language, ignoreCase = true)) s += 15
            s
        }
    }

    fun getSimilarArtists(
        seedArtistName: String,
        artists: List<MusicArtist>,
        catalog: List<VybesTrack>,
        preferredGenres: Set<String> = emptySet()
    ): List<MusicArtist> {
        val derivedFromCatalog = catalog
            .groupBy { it.artistName.trim() }
            .filterKeys { it.isNotBlank() }
            .map { (name, tracks) ->
                val sample = tracks.first()
                MusicArtist(
                    id = sample.artistId.ifBlank { "artist_${name.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "_")}" },
                    name = name,
                    avatarUrl = sample.artworkUrl,
                    genre = sample.genre,
                    country = sample.country,
                    verified = sample.rightsVerified
                )
            }
        val merged = (artists + derivedFromCatalog).distinctBy { it.name.lowercase(Locale.US) }
        val seedGenre = merged.firstOrNull { it.name.equals(seedArtistName, ignoreCase = true) }?.genre?.lowercase(Locale.US)
        return merged
            .filterNot { it.name.equals(seedArtistName, ignoreCase = true) }
            .sortedByDescending { artist ->
                var score = 0
                val g = artist.genre.lowercase(Locale.US)
                if (seedGenre != null && g == seedGenre) score += 50
                if (g in preferredGenres) score += 30
                if (artist.verified) score += 10
                score
            }
            .take(12)
    }

    private fun buildDailyMixes(
        catalog: List<VybesTrack>,
        topGenres: List<String>,
        skippedIds: Set<String>
    ): List<DailyMixCard> {
        val byGenre = catalog
            .filter { it.id !in skippedIds }
            .groupBy { it.genre.ifBlank { "Electronic" } }
            .filterValues { it.isNotEmpty() }

        val orderedGenres = buildList {
            topGenres.forEach { tg ->
                byGenre.keys.firstOrNull { it.equals(tg, ignoreCase = true) }?.let { add(it) }
            }
            byGenre.entries.sortedByDescending { it.value.size }.forEach { (g, _) ->
                if (g !in this) add(g)
            }
        }.take(4)

        return orderedGenres.mapIndexed { idx, genre ->
            val tracks = byGenre[genre].orEmpty().take(12)
            val leadArtists = tracks.map { it.artistName }.distinct().take(3).joinToString(" · ")
            DailyMixCard(
                id = "daily_mix_${idx + 1}",
                title = "Daily Mix ${idx + 1}",
                subtitle = "$genre • ${leadArtists.ifBlank { "VYBES Mix" }}",
                genre = genre,
                artworkUrl = tracks.firstOrNull { it.artworkUrl.startsWith("https://") }?.artworkUrl.orEmpty(),
                tracks = tracks
            )
        }
    }
}
