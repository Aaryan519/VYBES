package com.example.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicActivity
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.downloads.DownloadTaskState
import com.example.music.playback.MusicPlayerState
import com.example.music.provider.IndianMusicLanguageHub
import com.example.music.provider.ProviderHomeBundle
import com.example.music.provider.ProviderTrackResult
import com.example.music.recommendation.MusicDiscoveryBundle
import java.util.Calendar
import java.util.Locale

private val QUICK_MOODS = listOf("All", "Romantic", "Energetic", "Chill", "Party", "Focus", "Folk", "Electronic", "Hip-Hop")

@Composable
internal fun VybesMusicHomeTab(
    userDisplayName: String,
    playerState: MusicPlayerState,
    discoveryBundle: MusicDiscoveryBundle,
    globalChartsBundle: ProviderHomeBundle,
    allCatalogTracks: List<VybesTrack>,
    allArtists: List<MusicArtist>,
    allAlbums: List<MusicAlbum>,
    featuredPlaylists: List<VybesPlaylist>,
    friendsActivity: List<MusicActivity>,
    likedTrackIds: Set<String>,
    downloadsMap: Map<String, DownloadTaskState>,
    isRefreshing: Boolean,
    onResumeCurrentTrack: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onOpenTrackSheet: (VybesTrack, ProviderTrackResult?) -> Unit,
    onOpenArtist: (MusicArtist) -> Unit,
    onOpenAlbum: (MusicAlbum) -> Unit,
    onOpenPlaylist: (VybesPlaylist) -> Unit,
    onQuickGlobalSearch: (String) -> Unit,
    onRefreshDiscovery: () -> Unit,
    isAdminOrOwner: Boolean = false,
    onOpenSingleUpload: () -> Unit = {},
    onOpenBulkUpload: () -> Unit = {},
    selectedIndianLanguage: String = IndianMusicLanguageHub.ALL_ID,
    indianLanguageShelves: Map<String, ProviderHomeBundle> = emptyMap(),
    isLoadingLanguageShelf: Boolean = false,
    onSelectIndianLanguage: (String) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    var selectedMood by rememberSaveable { mutableStateOf("All") }

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val activeLangProfile = remember(selectedIndianLanguage) {
        IndianMusicLanguageHub.findById(selectedIndianLanguage)
    }

    val activeLanguageBundle = remember(indianLanguageShelves, selectedIndianLanguage) {
        indianLanguageShelves[selectedIndianLanguage] ?: ProviderHomeBundle(providerId = "ITUNES_GLOBAL_CATALOG")
    }

    val languagePlayableTracks = remember(allCatalogTracks, selectedIndianLanguage) {
        if (selectedIndianLanguage == IndianMusicLanguageHub.ALL_ID) {
            allCatalogTracks.filter { it.country.equals("India", ignoreCase = true) || it.region.equals("India", ignoreCase = true) }
        } else {
            allCatalogTracks.filter { IndianMusicLanguageHub.matchesTrack(it, selectedIndianLanguage) }
        }
    }

    val playableCatalog = remember(allCatalogTracks, selectedMood, selectedIndianLanguage) {
        val langScoped = if (selectedIndianLanguage == IndianMusicLanguageHub.ALL_ID) {
            allCatalogTracks
        } else {
            allCatalogTracks.filter { IndianMusicLanguageHub.matchesTrack(it, selectedIndianLanguage) }
                .ifEmpty { allCatalogTracks }
        }
        if (selectedMood == "All") {
            langScoped
        } else {
            val filtered = langScoped.filter { t ->
                t.genre.contains(selectedMood, ignoreCase = true) ||
                    t.mood.contains(selectedMood, ignoreCase = true) ||
                    t.language.contains(selectedMood, ignoreCase = true) ||
                    t.title.contains(selectedMood, ignoreCase = true)
            }
            filtered.ifEmpty { langScoped }
        }
    }

    val instantTrending = remember(discoveryBundle.trending, playableCatalog, selectedMood, selectedIndianLanguage) {
        val base = if (selectedMood == "All" && selectedIndianLanguage == IndianMusicLanguageHub.ALL_ID && discoveryBundle.trending.isNotEmpty()) {
            (languagePlayableTracks + discoveryBundle.trending)
        } else {
            playableCatalog
        }
        base.distinctBy { it.id }.take(16)
    }

    val globalChartSongs = remember(globalChartsBundle.trendingSongs) {
        globalChartsBundle.trendingSongs.distinctBy { it.track.id }.take(10)
    }

    val showcaseArtists = remember(globalChartsBundle.popularArtists, allArtists) {
        (globalChartsBundle.popularArtists + allArtists)
            .distinctBy { it.name.lowercase() }
            .take(14)
    }

    val showcaseAlbums = remember(globalChartsBundle.newReleases, allAlbums) {
        (globalChartsBundle.newReleases + allAlbums)
            .distinctBy { it.id }
            .take(12)
    }

    val showcasePlaylists = remember(featuredPlaylists, globalChartsBundle.featuredPlaylists) {
        (featuredPlaylists + globalChartsBundle.featuredPlaylists)
            .distinctBy { it.id }
            .take(10)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("music_home_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (isRefreshing) {
            item(key = "home_loading_bar") {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                )
            }
        }

        // Greeting + Hero Card
        item(key = "home_hero") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val firstName = userDisplayName.trim().substringBefore(" ")
                Text(
                    text = if (firstName.isNotBlank()) "$greeting, $firstName" else greeting,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onBackground
                )

                if (isAdminOrOwner) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceContainerHigh,
                        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("music_home_admin_upload_banner")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudUpload,
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Upload Worldwide Songs",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface
                                    )
                                    Text(
                                        text = "Add 1 song or bulk import 500+ songs from a folder, CSV, JSON, or links.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onOpenBulkUpload,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("music_home_bulk_upload_btn")
                                ) {
                                    Text("Bulk Upload (500+)", maxLines = 1, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onOpenSingleUpload,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("music_home_single_upload_btn")
                                ) {
                                    Text("Single Song", maxLines = 1, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                val activeTrack = playerState.currentTrack
                if (activeTrack != null) {
                    val accent = rememberArtworkAccentColor(activeTrack.artworkUrl.ifBlank { activeTrack.title })
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onResumeCurrentTrack)
                            .testTag("music_home_resume_hero"),
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surfaceContainerHigh,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .artworkRadialWash(accent = accent, background = cs.surfaceContainerHigh, intensity = 0.25f)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MusicArtworkThumb(
                                artworkUrl = activeTrack.artworkUrl,
                                contentDescription = activeTrack.title,
                                size = 60.dp,
                                cornerRadius = 14.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (playerState.isPlaying) "NOW PLAYING" else "PICK UP WHERE YOU LEFT OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.primary
                                )
                                Text(
                                    text = activeTrack.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeTrack.displayArtists(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = cs.primary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onResumeCurrentTrack)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (playerState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (playerState.isPlaying) "Pause" else "Resume",
                                        tint = cs.onPrimary
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("music_home_shuffle_hero"),
                        shape = RoundedCornerShape(20.dp),
                        color = cs.surfaceContainerHigh,
                        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Instant Full-Length Radio",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "Ad-free studio originals & open independent tracks ready to stream now.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Button(
                                onClick = { if (allCatalogTracks.isNotEmpty()) onShufflePlay(allCatalogTracks) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("music_home_shuffle_btn")
                            ) {
                                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle")
                            }
                        }
                    }
                }
            }
        }

        // Indian Music by Language Hub (All 16 Indian Languages + Global)
        item(key = "home_indian_languages") {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("music_indian_language_hub")
            ) {
                MusicSectionHeader(
                    title = "Indian Music by Language",
                    subtitle = activeLangProfile.subtitle,
                    actionLabel = if (activeLangProfile.id == IndianMusicLanguageHub.ALL_ID) "Explore India" else "All ${activeLangProfile.label}",
                    onAction = { onQuickGlobalSearch(activeLangProfile.primarySearchQuery) }
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(IndianMusicLanguageHub.languages, key = { "lang_${it.id}" }) { lang ->
                        FilterChip(
                            selected = selectedIndianLanguage.equals(lang.id, ignoreCase = true),
                            onClick = { onSelectIndianLanguage(lang.id) },
                            label = {
                                Text(
                                    text = lang.chipLabel,
                                    fontWeight = if (selectedIndianLanguage.equals(lang.id, ignoreCase = true)) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier.testTag("music_lang_chip_${lang.id.lowercase(Locale.US)}")
                        )
                    }
                }
                if (isLoadingLanguageShelf) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }

        // Live Indian Language Shelf (Instant Playable + Live India Storefront Hits)
        val combinedLanguageResults = buildList {
            languagePlayableTracks.take(4).forEach { track ->
                add(
                    ProviderTrackResult(
                        sourceId = track.id,
                        providerId = track.audioProvider,
                        providerName = "VYBES Music",
                        track = track,
                        playbackMethod = com.example.music.provider.PlaybackMethod.STUDIO_ORIGINAL,
                        playable = true
                    )
                )
            }
            addAll(activeLanguageBundle.trendingSongs)
        }.distinctBy { "${it.track.title.lowercase(Locale.US).trim()}|${it.track.artistName.lowercase(Locale.US).trim()}" }
            .take(8)

        if (combinedLanguageResults.isNotEmpty()) {
            item(key = "home_indian_lang_shelf_header") {
                MusicSectionHeader(
                    title = if (activeLangProfile.id == IndianMusicLanguageHub.ALL_ID) {
                        "Top Indian Hits (Multi-Language)"
                    } else {
                        "Top ${activeLangProfile.label} Music (${activeLangProfile.nativeScript})"
                    },
                    subtitle = "Instant playable songs + live India catalog across languages",
                    actionLabel = "See More",
                    onAction = { onQuickGlobalSearch(activeLangProfile.primarySearchQuery) }
                )
            }
            items(
                items = combinedLanguageResults,
                key = { "in_lang_${activeLangProfile.id}_${it.providerId}_${it.track.id}" }
            ) { result ->
                val langBadge = if (result.playable) {
                    "Full-Length • ${result.track.language.ifBlank { activeLangProfile.label }}"
                } else {
                    "${result.track.language.ifBlank { "India" }} • Lyrics & Match"
                }
                MusicTrackRow(
                    track = result.track,
                    isPlaying = playerState.currentTrack?.id == result.track.id && playerState.isPlaying,
                    isLiked = likedTrackIds.contains(result.track.id),
                    downloadState = downloadsMap[result.track.id],
                    isGlobalCatalogOnly = !result.playable,
                    badgeLabel = langBadge,
                    onClick = {
                        if (result.playable) {
                            onPlayTrack(result.track, combinedLanguageResults.filter { it.playable }.map { it.track })
                        } else {
                            onOpenTrackSheet(result.track, result)
                        }
                    },
                    onToggleLike = { onToggleLike(result.track) },
                    onMoreClick = { onOpenTrackSheet(result.track, result) }
                )
            }
        }

        // Mood & Genre Pills
        item(key = "home_moods") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(QUICK_MOODS, key = { "mood_$it" }) { mood ->
                    FilterChip(
                        selected = selectedMood == mood,
                        onClick = { selectedMood = mood },
                        label = { Text(mood) }
                    )
                }
            }
        }

        // 1. Instant Full-Length Playable Shelf
        if (instantTrending.isNotEmpty()) {
            item(key = "home_instant_playable") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicSectionHeader(
                        title = "Stream Full-Length Now",
                        subtitle = "Instant in-app playback • VYBES Originals, Free To Use, Audius & Jamendo",
                        actionLabel = "Shuffle",
                        onAction = { onShufflePlay(instantTrending) }
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(instantTrending, key = { "instant_${it.id}" }) { track ->
                            MusicShelfTrackCard(
                                track = track,
                                badge = "Full-Length",
                                isGlobalOnly = false,
                                onClick = { onPlayTrack(track, instantTrending) }
                            )
                        }
                    }
                }
            }
        } else {
            item(key = "home_empty_catalog") {
                MusicEmptyStateCard(
                    icon = Icons.Rounded.LibraryMusic,
                    title = "Refreshing Music Catalog",
                    subtitle = "Pull fresh tracks from VYBES Originals, Free To Use, Audius, Jamendo & Global Charts.",
                    actionLabel = "Refresh",
                    onAction = onRefreshDiscovery
                )
            }
        }

        // 2. Live Global Top Charts (Deezer Zero-Key Charts)
        if (globalChartSongs.isNotEmpty()) {
            item(key = "home_global_charts_header") {
                MusicSectionHeader(
                    title = "Worldwide Top Charts",
                    subtitle = "Live global hits • Tap for lyrics, free match, or official YouTube",
                    actionLabel = "Search All",
                    onAction = { onQuickGlobalSearch("Top Hits") }
                )
            }
            items(
                items = globalChartSongs.take(6),
                key = { "chart_${it.providerId}_${it.track.id}" }
            ) { result ->
                MusicTrackRow(
                    track = result.track,
                    isPlaying = playerState.currentTrack?.id == result.track.id && playerState.isPlaying,
                    isLiked = likedTrackIds.contains(result.track.id),
                    downloadState = downloadsMap[result.track.id],
                    isGlobalCatalogOnly = !result.playable,
                    badgeLabel = if (result.playable) "Full-Length" else "Global Chart • Lyrics & YouTube",
                    onClick = {
                        if (result.playable) {
                            onPlayTrack(result.track, globalChartSongs.filter { it.playable }.map { it.track })
                        } else {
                            onOpenTrackSheet(result.track, result)
                        }
                    },
                    onToggleLike = { onToggleLike(result.track) },
                    onMoreClick = { onOpenTrackSheet(result.track, result) }
                )
            }
        }

        // 3. Daily Mixes
        if (discoveryBundle.dailyMixes.isNotEmpty()) {
            item(key = "home_daily_mixes") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicSectionHeader(
                        title = "Made For You",
                        subtitle = "Personalized mixes from your listening vibe"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(discoveryBundle.dailyMixes, key = { "mix_${it.id}" }) { mix ->
                            Surface(
                                modifier = Modifier
                                    .width(166.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (mix.tracks.isNotEmpty()) {
                                            onPlayTrack(mix.tracks.first(), mix.tracks)
                                        }
                                    },
                                shape = RoundedCornerShape(16.dp),
                                color = cs.surfaceContainerLow,
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    MusicArtworkThumb(
                                        artworkUrl = mix.artworkUrl,
                                        contentDescription = mix.title,
                                        size = 146.dp,
                                        cornerRadius = 12.dp
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = mix.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = mix.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Popular Artists
        if (showcaseArtists.isNotEmpty()) {
            item(key = "home_artists") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicSectionHeader(
                        title = "Popular Artists",
                        subtitle = "Explore top songs & discographies"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(showcaseArtists, key = { "artist_${it.id}" }) { artist ->
                            MusicArtistBubble(
                                artist = artist,
                                onClick = { onOpenArtist(artist) }
                            )
                        }
                    }
                }
            }
        }

        // 5. Curated Playlists
        if (showcasePlaylists.isNotEmpty()) {
            item(key = "home_playlists") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicSectionHeader(
                        title = "Curated Playlists",
                        subtitle = "Global collections & community picks"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(showcasePlaylists, key = { "pl_${it.id}" }) { pl ->
                            MusicPlaylistCard(
                                playlist = pl,
                                onClick = { onOpenPlaylist(pl) }
                            )
                        }
                    }
                }
            }
        }

        // 6. Featured Albums
        if (showcaseAlbums.isNotEmpty()) {
            item(key = "home_albums") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicSectionHeader(
                        title = "Albums & Releases",
                        subtitle = "Fresh releases & studio projects"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(showcaseAlbums, key = { "alb_${it.id}" }) { album ->
                            MusicAlbumCard(
                                album = album,
                                onClick = { onOpenAlbum(album) }
                            )
                        }
                    }
                }
            }
        }

        // 7. Friends Listening Now
        if (friendsActivity.isNotEmpty()) {
            item(key = "home_friends_activity") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MusicSectionHeader(
                        title = "Friends Listening Now",
                        subtitle = "Live activity from your VYBES circle"
                    )
                    friendsActivity.take(4).forEach { act ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    val match = allCatalogTracks.firstOrNull { it.id == act.trackId }
                                    if (match != null) {
                                        onPlayTrack(match, allCatalogTracks)
                                    } else {
                                        onQuickGlobalSearch(act.trackTitle)
                                    }
                                },
                            shape = RoundedCornerShape(14.dp),
                            color = cs.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicArtworkThumb(act.artworkUrl, act.trackTitle, 44.dp, 10.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = act.trackTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "@${act.username} • ${act.artistName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Headphones,
                                    contentDescription = "Friend listening",
                                    tint = cs.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
