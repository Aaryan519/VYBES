package com.example.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.model.FollowedArtist
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.OfflineStorageSummary
import com.example.data.model.SavedAlbum
import com.example.data.model.SavedMusicTrack
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.downloads.DownloadStatus
import com.example.music.downloads.DownloadTaskState
import com.example.music.downloads.OfflineDownloadSettings
import com.example.music.playback.MusicPlayerState
import java.util.Locale

internal enum class LibrarySubTab(val label: String) {
    OVERVIEW("Overview"),
    LIKED("Liked"),
    PLAYLISTS("Playlists"),
    OFFLINE("Offline")
}

@Composable
internal fun VybesMusicLibraryTab(
    likedSongs: List<SavedMusicTrack>,
    savedAlbums: List<SavedAlbum>,
    followedArtists: List<FollowedArtist>,
    myPlaylists: List<VybesPlaylist>,
    publicPlaylists: List<VybesPlaylist>,
    listeningHistory: List<SavedMusicTrack>,
    allCatalogTracks: List<VybesTrack>,
    playerState: MusicPlayerState,
    activityVisibility: String,
    downloadsMap: Map<String, DownloadTaskState>,
    downloadSettings: OfflineDownloadSettings,
    storageSummary: OfflineStorageSummary,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onOpenTrackSheet: (VybesTrack) -> Unit,
    onOpenArtist: (MusicArtist) -> Unit,
    onOpenAlbum: (MusicAlbum) -> Unit,
    onOpenPlaylist: (VybesPlaylist) -> Unit,
    onOpenCreatePlaylist: () -> Unit,
    onSetActivityVisibility: (String) -> Unit,
    onClearListeningHistory: () -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (VybesTrack) -> Unit,
    onCancelDownload: (String) -> Unit,
    onVerifyDownload: (String) -> Unit,
    onClearAllDownloads: () -> Unit,
    onUpdateDownloadSettings: (OfflineDownloadSettings) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var subTab by rememberSaveable { mutableStateOf(LibrarySubTab.OVERVIEW) }

    val catalogById = remember(allCatalogTracks) { allCatalogTracks.associateBy { it.id } }
    val likedTrackIds = remember(likedSongs) { likedSongs.map { it.trackId.ifBlank { it.id } }.toSet() }

    val resolvedLikedTracks = remember(likedSongs, catalogById) {
        likedSongs.map { s ->
            val key = s.trackId.ifBlank { s.id }
            catalogById[key] ?: VybesTrack(
                id = key,
                title = s.title,
                artistName = s.artist,
                albumTitle = s.albumName,
                artworkUrl = s.albumArtUrl,
                durationMs = s.durationMs,
                audioProvider = s.source
            )
        }
    }

    val resolvedHistoryTracks = remember(listeningHistory, catalogById) {
        listeningHistory.map { s ->
            val key = s.trackId.ifBlank { s.id }
            catalogById[key] ?: VybesTrack(
                id = key,
                title = s.title,
                artistName = s.artist,
                albumTitle = s.albumName,
                artworkUrl = s.albumArtUrl,
                durationMs = s.durationMs,
                audioProvider = s.source
            )
        }
    }

    val downloadTasks = remember(downloadsMap) {
        downloadsMap.values.sortedByDescending { it.updatedAtEpochMs }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("music_library_tab")
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LibrarySubTab.entries, key = { "lib_${it.name}" }) { tab ->
                FilterChip(
                    selected = subTab == tab,
                    onClick = { subTab = tab },
                    label = {
                        val badge = when (tab) {
                            LibrarySubTab.LIKED -> if (likedSongs.isNotEmpty()) " (${likedSongs.size})" else ""
                            LibrarySubTab.PLAYLISTS -> if (myPlaylists.isNotEmpty()) " (${myPlaylists.size})" else ""
                            LibrarySubTab.OFFLINE -> if (storageSummary.downloadedTrackCount > 0) " (${storageSummary.downloadedTrackCount})" else ""
                            else -> ""
                        }
                        Text("${tab.label}$badge")
                    },
                    modifier = Modifier.testTag("music_lib_subtab_${tab.name.lowercase(Locale.US)}")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (subTab) {
                LibrarySubTab.OVERVIEW -> {
                    item(key = "lib_stats_row") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LibraryStatCard(
                                label = "Liked",
                                value = "${likedSongs.size}",
                                modifier = Modifier.weight(1f),
                                onClick = { subTab = LibrarySubTab.LIKED }
                            )
                            LibraryStatCard(
                                label = "Playlists",
                                value = "${myPlaylists.size}",
                                modifier = Modifier.weight(1f),
                                onClick = { subTab = LibrarySubTab.PLAYLISTS }
                            )
                            LibraryStatCard(
                                label = "Offline",
                                value = "${storageSummary.downloadedTrackCount}",
                                modifier = Modifier.weight(1f),
                                onClick = { subTab = LibrarySubTab.OFFLINE }
                            )
                        }
                    }

                    // Listening Activity Privacy
                    item(key = "lib_privacy") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Listening Activity Privacy",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("PUBLIC" to "Public", "FRIENDS" to "Friends", "PRIVATE" to "Private").forEach { (key, label) ->
                                        FilterChip(
                                            selected = activityVisibility.equals(key, ignoreCase = true),
                                            onClick = { onSetActivityVisibility(key) },
                                            label = { Text(label) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Followed Artists
                    if (followedArtists.isNotEmpty()) {
                        item(key = "lib_artists") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                MusicSectionHeader(title = "Followed Artists")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    items(followedArtists, key = { "fa_${it.artistId.ifBlank { it.id }}" }) { fa ->
                                        MusicArtistBubble(
                                            artist = MusicArtist(
                                                id = fa.artistId.ifBlank { fa.id },
                                                name = fa.artistName,
                                                avatarUrl = fa.artistAvatarUrl,
                                                genre = fa.genre,
                                                verified = true
                                            ),
                                            onClick = {
                                                onOpenArtist(
                                                    MusicArtist(
                                                        id = fa.artistId.ifBlank { fa.id },
                                                        name = fa.artistName,
                                                        avatarUrl = fa.artistAvatarUrl,
                                                        genre = fa.genre,
                                                        verified = true
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Saved Albums
                    if (savedAlbums.isNotEmpty()) {
                        item(key = "lib_albums") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                MusicSectionHeader(title = "Saved Albums")
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(savedAlbums, key = { "salb_${it.albumId.ifBlank { it.id }}" }) { sa ->
                                        MusicAlbumCard(
                                            album = MusicAlbum(
                                                id = sa.albumId.ifBlank { sa.id },
                                                title = sa.albumTitle,
                                                artistName = sa.artistName,
                                                artworkUrl = sa.artworkUrl
                                            ),
                                            onClick = {
                                                onOpenAlbum(
                                                    MusicAlbum(
                                                        id = sa.albumId.ifBlank { sa.id },
                                                        title = sa.albumTitle,
                                                        artistName = sa.artistName,
                                                        artworkUrl = sa.artworkUrl
                                                    )
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Recently Played
                    item(key = "lib_history_header") {
                        MusicSectionHeader(
                            title = "Recently Played",
                            actionLabel = if (resolvedHistoryTracks.isNotEmpty()) "Clear" else null,
                            onAction = if (resolvedHistoryTracks.isNotEmpty()) onClearListeningHistory else null
                        )
                    }
                    if (resolvedHistoryTracks.isEmpty()) {
                        item(key = "lib_history_empty") {
                            MusicEmptyStateCard(
                                icon = Icons.Rounded.History,
                                title = "No Listening History Yet",
                                subtitle = "Songs you play in VYBES Music appear here automatically."
                            )
                        }
                    } else {
                        items(
                            items = resolvedHistoryTracks.take(12),
                            key = { "hist_${it.id}" }
                        ) { track ->
                            MusicTrackRow(
                                track = track,
                                isPlaying = playerState.currentTrack?.id == track.id && playerState.isPlaying,
                                isLiked = likedTrackIds.contains(track.id),
                                downloadState = downloadsMap[track.id],
                                isGlobalCatalogOnly = track.primaryStreamUrl().isBlank() && !track.isOriginalCatalogTrack(),
                                onClick = {
                                    if (track.primaryStreamUrl().isNotBlank() || track.isOriginalCatalogTrack()) {
                                        onPlayTrack(track, resolvedHistoryTracks)
                                    } else {
                                        onOpenTrackSheet(track)
                                    }
                                },
                                onToggleLike = { onToggleLike(track) },
                                onMoreClick = { onOpenTrackSheet(track) }
                            )
                        }
                    }
                }

                LibrarySubTab.LIKED -> {
                    if (resolvedLikedTracks.isEmpty()) {
                        item(key = "liked_empty") {
                            MusicEmptyStateCard(
                                icon = Icons.Rounded.Favorite,
                                title = "No Liked Songs Yet",
                                subtitle = "Tap the heart on any song to build your personal VYBES collection."
                            )
                        }
                    } else {
                        item(key = "liked_actions") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val playableLiked = resolvedLikedTracks.filter {
                                    it.primaryStreamUrl().isNotBlank() || it.isOriginalCatalogTrack()
                                }
                                Button(
                                    onClick = { if (playableLiked.isNotEmpty()) onPlayTrack(playableLiked.first(), playableLiked) },
                                    enabled = playableLiked.isNotEmpty(),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play All")
                                }
                                OutlinedButton(
                                    onClick = { if (playableLiked.isNotEmpty()) onShufflePlay(playableLiked) },
                                    enabled = playableLiked.isNotEmpty(),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Shuffle")
                                }
                            }
                        }
                        items(resolvedLikedTracks, key = { "liked_${it.id}" }) { track ->
                            MusicTrackRow(
                                track = track,
                                isPlaying = playerState.currentTrack?.id == track.id && playerState.isPlaying,
                                isLiked = true,
                                downloadState = downloadsMap[track.id],
                                isGlobalCatalogOnly = track.primaryStreamUrl().isBlank() && !track.isOriginalCatalogTrack(),
                                onClick = {
                                    if (track.primaryStreamUrl().isNotBlank() || track.isOriginalCatalogTrack()) {
                                        onPlayTrack(track, resolvedLikedTracks)
                                    } else {
                                        onOpenTrackSheet(track)
                                    }
                                },
                                onToggleLike = { onToggleLike(track) },
                                onMoreClick = { onOpenTrackSheet(track) }
                            )
                        }
                    }
                }

                LibrarySubTab.PLAYLISTS -> {
                    item(key = "pl_create_btn") {
                        Button(
                            onClick = onOpenCreatePlaylist,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("music_create_playlist_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create New Playlist")
                        }
                    }

                    if (myPlaylists.isEmpty()) {
                        item(key = "pl_empty") {
                            MusicEmptyStateCard(
                                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                title = "No Personal Playlists",
                                subtitle = "Create custom public, private, or collaborative playlists synced with VYBES Cloud."
                            )
                        }
                    } else {
                        item(key = "pl_mine_header") {
                            MusicSectionHeader(title = "My Playlists")
                        }
                        items(myPlaylists, key = { "mypl_${it.id}" }) { pl ->
                            PlaylistListRow(playlist = pl, onClick = { onOpenPlaylist(pl) })
                        }
                    }

                    val otherPublic = publicPlaylists.filter { pub -> myPlaylists.none { it.id == pub.id } }
                    if (otherPublic.isNotEmpty()) {
                        item(key = "pl_pub_header") {
                            MusicSectionHeader(title = "Community Playlists")
                        }
                        items(otherPublic.take(12), key = { "pubpl_${it.id}" }) { pl ->
                            PlaylistListRow(playlist = pl, onClick = { onOpenPlaylist(pl) })
                        }
                    }
                }

                LibrarySubTab.OFFLINE -> {
                    item(key = "offline_summary") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "Offline Storage",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%d tracks • %.1f MB used • %d verified",
                                                storageSummary.downloadedTrackCount,
                                                storageSummary.totalMegabytes,
                                                storageSummary.verifiedTrackCount
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    if (downloadTasks.isNotEmpty()) {
                                        TextButton(onClick = onClearAllDownloads) {
                                            Text("Clear All", color = cs.error)
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Download over Wi-Fi only", style = MaterialTheme.typography.bodyMedium)
                                    Switch(
                                        checked = downloadSettings.wifiOnly,
                                        onCheckedChange = { onUpdateDownloadSettings(downloadSettings.copy(wifiOnly = it)) }
                                    )
                                }
                            }
                        }
                    }

                    if (downloadTasks.isEmpty()) {
                        item(key = "offline_empty") {
                            MusicEmptyStateCard(
                                icon = Icons.Rounded.DownloadDone,
                                title = "No Offline Downloads",
                                subtitle = "Download licensed VYBES Originals, Jamendo, or Internet Archive tracks for offline playback."
                            )
                        }
                    } else {
                        items(downloadTasks, key = { "dl_${it.trackId}" }) { task ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        MusicArtworkThumb(task.artworkUrl, task.title, 46.dp, 10.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = task.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${task.artistName} • ${task.status.name}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val matchTrack = catalogById[task.trackId] ?: VybesTrack(
                                            id = task.trackId,
                                            title = task.title,
                                            artistName = task.artistName,
                                            artworkUrl = task.artworkUrl,
                                            durationMs = task.durationMs,
                                            downloadAllowed = true,
                                            rightsVerified = true,
                                            streamingAllowed = true
                                        )
                                        when (task.status) {
                                            DownloadStatus.DOWNLOADING -> {
                                                IconButton(onClick = { onPauseDownload(task.trackId) }) {
                                                    Icon(Icons.Rounded.Pause, contentDescription = "Pause download")
                                                }
                                            }
                                            DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                                                IconButton(onClick = { onResumeDownload(matchTrack) }) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume download")
                                                }
                                            }
                                            DownloadStatus.COMPLETED -> {
                                                IconButton(onClick = { onPlayTrack(matchTrack, listOf(matchTrack)) }) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play offline track", tint = cs.primary)
                                                }
                                                IconButton(onClick = { onVerifyDownload(task.trackId) }) {
                                                    Icon(Icons.Rounded.VerifiedUser, contentDescription = "Verify integrity", tint = cs.secondary)
                                                }
                                            }
                                            else -> Unit
                                        }
                                        IconButton(onClick = { onCancelDownload(task.trackId) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove download", tint = cs.onSurfaceVariant)
                                        }
                                    }
                                    if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PAUSED) {
                                        LinearProgressIndicator(
                                            progress = { (task.progressPercent / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryStatCard(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = cs.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlaylistListRow(
    playlist: VybesPlaylist,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MusicArtworkThumb(playlist.coverUrl, playlist.title, 52.dp, 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${playlist.tracks.size} tracks • ${playlist.visibility.lowercase(Locale.US).replaceFirstChar { it.uppercase() }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
