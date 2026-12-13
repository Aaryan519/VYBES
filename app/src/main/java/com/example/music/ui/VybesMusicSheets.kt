package com.example.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Conversation
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.provider.PlaybackMethod
import com.example.music.provider.ProviderArtistDiscography
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.ProviderDescriptor
import com.example.music.provider.ProviderLyricsPayload
import com.example.music.provider.ProviderTrackResult

@Composable
internal fun TrackDetailsSheetContent(
    track: VybesTrack,
    result: ProviderTrackResult?,
    isLiked: Boolean,
    authorizedMatchBusy: Boolean,
    onPlayNow: () -> Unit,
    onFindAuthorizedMatch: () -> Unit,
    onOpenOfficialYouTube: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onFetchLyricsPreview: (VybesTrack, (ProviderLyricsPayload?) -> Unit) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isPlayable = result?.playable ?: (track.primaryStreamUrl().isNotBlank() || track.isOriginalCatalogTrack())
    var lyricsLoading by remember(track.id) { mutableStateOf(false) }
    var lyricsPayload by remember(track.id) { mutableStateOf<ProviderLyricsPayload?>(null) }
    var showLyrics by remember(track.id) { mutableStateOf(false) }

    LaunchedEffect(track.id, showLyrics) {
        if (showLyrics && lyricsPayload == null && !lyricsLoading) {
            lyricsLoading = true
            onFetchLyricsPreview(track) { loaded ->
                lyricsPayload = loaded
                lyricsLoading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("music_track_details_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(track.artworkUrl, track.title, 68.dp, 14.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.displayArtists(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val albumMeta = buildString {
                    if (track.albumTitle.isNotBlank()) append(track.albumTitle)
                    if (track.durationMs > 0L) {
                        if (isNotEmpty()) append(" • ")
                        append(formatMusicTime(track.durationMs))
                    }
                }
                if (albumMeta.isNotBlank()) {
                    Text(
                        text = albumMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        }

        // Primary Playback CTAs
        if (isPlayable) {
            Button(
                onClick = onPlayNow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sheet_play_now_btn")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Play Full-Length in VYBES")
            }
        } else {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Global Catalog Match",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.primary
                    )
                    Text(
                        text = "Stream a free full-length authorized match in VYBES or open the official track on YouTube.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Button(
                        onClick = onOpenOfficialYouTube,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sheet_open_youtube_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Listen on Official YouTube")
                    }
                    FilledTonalButton(
                        onClick = onFindAuthorizedMatch,
                        enabled = !authorizedMatchBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sheet_authorized_match_btn")
                    ) {
                        if (authorizedMatchBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Finding Free Match...")
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Find Free In-App Match")
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))

        // Quick Action List
        SheetActionItem(
            icon = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            label = if (isLiked) "Remove from Liked Songs" else "Add to Liked Songs",
            onClick = onToggleLike
        )
        SheetActionItem(
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            label = "Add to Playlist",
            onClick = onAddToPlaylist
        )
        if (isPlayable) {
            SheetActionItem(
                icon = Icons.Rounded.SkipNext,
                label = "Play Next",
                onClick = onPlayNext
            )
            SheetActionItem(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                label = "Add to Queue",
                onClick = onAddToQueue
            )
            if (track.downloadAllowed && track.rightsVerified) {
                SheetActionItem(
                    icon = Icons.Rounded.Download,
                    label = "Download for Offline",
                    onClick = onDownload
                )
            }
        }
        SheetActionItem(
            icon = Icons.Rounded.Lyrics,
            label = if (showLyrics) "Hide Lyrics Preview" else "View Lyrics",
            onClick = { showLyrics = !showLyrics }
        )
        SheetActionItem(
            icon = Icons.Rounded.Share,
            label = "Share Track",
            onClick = onShare
        )

        if (showLyrics) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = cs.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    when {
                        lyricsLoading -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Loading lyrics via LRCLIB...", style = MaterialTheme.typography.bodySmall)
                        }
                        lyricsPayload != null && lyricsPayload!!.available -> {
                            val body = lyricsPayload!!.plainLyrics.ifBlank { lyricsPayload!!.syncedLyrics }
                            Text(
                                text = body.take(1800),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurface
                            )
                            if (lyricsPayload!!.attribution.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = lyricsPayload!!.attribution,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                        else -> Text(
                            text = "No lyrics found for this track yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun ArtistDetailSheetContent(
    artist: MusicArtist,
    discography: ProviderArtistDiscography?,
    fallbackTracks: List<VybesTrack>,
    isFollowed: Boolean,
    likedTrackIds: Set<String>,
    onToggleFollow: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onOpenTrackSheet: (VybesTrack, ProviderTrackResult?) -> Unit,
    onOpenAlbum: (MusicAlbum) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val topResults = remember(discography, fallbackTracks, artist.id) {
        val fromDisc = discography?.takeIf { it.artist.id == artist.id }?.topTracks.orEmpty()
        if (fromDisc.isNotEmpty()) fromDisc
        else fallbackTracks.map { t ->
            val canPlay = t.primaryStreamUrl().isNotBlank() || t.isOriginalCatalogTrack()
            ProviderTrackResult(
                sourceId = t.id,
                providerId = t.audioProvider,
                providerName = t.audioProvider.ifBlank { "VYBES" },
                track = t,
                playbackMethod = if (canPlay) PlaybackMethod.DIRECT_HTTPS_STREAM else PlaybackMethod.UNAVAILABLE,
                playable = canPlay
            )
        }
    }
    val albums = remember(discography, artist.id) {
        discography?.takeIf { it.artist.id == artist.id }?.albums.orEmpty()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "artist_hdr") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp)
            ) {
                MusicArtworkThumb(artist.avatarUrl, artist.name, 72.dp, 36.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (artist.genre.isNotBlank()) {
                        Text(
                            text = artist.genre,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                FilledTonalButton(onClick = onToggleFollow, shape = RoundedCornerShape(12.dp)) {
                    Text(if (isFollowed) "Following" else "Follow")
                }
            }
        }

        if (topResults.isEmpty()) {
            item(key = "artist_loading") {
                Row(
                    modifier = Modifier.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Loading artist top songs...", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            item(key = "artist_songs_hdr") {
                MusicSectionHeader(title = "Top Songs")
            }
            items(topResults.take(20), key = { "art_tr_${it.providerId}_${it.track.id}" }) { res ->
                MusicTrackRow(
                    track = res.track,
                    isPlaying = false,
                    isLiked = likedTrackIds.contains(res.track.id),
                    isGlobalCatalogOnly = !res.playable,
                    onClick = {
                        if (res.playable) {
                            onPlayTrack(res.track, topResults.filter { it.playable }.map { it.track })
                        } else {
                            onOpenTrackSheet(res.track, res)
                        }
                    },
                    onToggleLike = { onToggleLike(res.track) },
                    onMoreClick = { onOpenTrackSheet(res.track, res) }
                )
            }
        }

        if (albums.isNotEmpty()) {
            item(key = "artist_albums") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MusicSectionHeader(title = "Albums")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(albums, key = { "art_alb_${it.id}" }) { alb ->
                            MusicAlbumCard(album = alb, onClick = { onOpenAlbum(alb) })
                        }
                    }
                }
            }
        }

        item(key = "artist_sp") { Spacer(Modifier.height(18.dp)) }
    }
}

@Composable
internal fun AlbumDetailSheetContent(
    album: MusicAlbum,
    tracks: List<VybesTrack>,
    isSaved: Boolean,
    likedTrackIds: Set<String>,
    onToggleSave: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onOpenTrackSheet: (VybesTrack) -> Unit,
    onShare: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val playable = remember(tracks) { tracks.filter { it.primaryStreamUrl().isNotBlank() || it.isOriginalCatalogTrack() } }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "alb_hdr") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MusicArtworkThumb(album.artworkUrl, album.title, 76.dp, 14.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = album.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = album.artistName.ifBlank { "Various Artists" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onToggleSave) {
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isSaved) "Remove saved album" else "Save album",
                            tint = if (isSaved) cs.primary else cs.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share album")
                    }
                }
                if (playable.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onPlayTrack(playable.first(), playable) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Play")
                        }
                        OutlinedButton(
                            onClick = { onShufflePlay(playable) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Shuffle")
                        }
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "alb_loading") {
                Row(
                    modifier = Modifier.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Loading album tracks...", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            items(tracks, key = { "alb_tr_${it.id}" }) { tr ->
                val canPlay = tr.primaryStreamUrl().isNotBlank() || tr.isOriginalCatalogTrack()
                MusicTrackRow(
                    track = tr,
                    isPlaying = false,
                    isLiked = likedTrackIds.contains(tr.id),
                    isGlobalCatalogOnly = !canPlay,
                    onClick = {
                        if (canPlay) onPlayTrack(tr, playable) else onOpenTrackSheet(tr)
                    },
                    onToggleLike = { onToggleLike(tr) },
                    onMoreClick = { onOpenTrackSheet(tr) }
                )
            }
        }

        item(key = "alb_sp") { Spacer(Modifier.height(18.dp)) }
    }
}

@Composable
internal fun PlaylistDetailSheetContent(
    playlist: VybesPlaylist,
    tracks: List<VybesTrack>,
    isOwner: Boolean,
    likedTrackIds: Set<String>,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onToggleLike: (VybesTrack) -> Unit,
    onOpenTrackSheet: (VybesTrack) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onEditPlaylist: () -> Unit,
    onDeletePlaylist: () -> Unit,
    onShare: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val playable = remember(tracks) { tracks.filter { it.primaryStreamUrl().isNotBlank() || it.isOriginalCatalogTrack() } }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 560.dp)
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "pl_hdr") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MusicArtworkThumb(playlist.coverUrl, playlist.title, 72.dp, 14.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (playlist.description.isNotBlank()) {
                            Text(
                                text = playlist.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (isOwner) {
                        IconButton(onClick = onEditPlaylist) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit playlist")
                        }
                        IconButton(onClick = onDeletePlaylist) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete playlist", tint = cs.error)
                        }
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share playlist")
                    }
                }
                if (playable.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onPlayTrack(playable.first(), playable) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Play")
                        }
                        OutlinedButton(
                            onClick = { onShufflePlay(playable) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Shuffle")
                        }
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            item(key = "pl_empty_tr") {
                Text(
                    text = "No tracks loaded in this playlist yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        } else {
            items(tracks, key = { "pl_tr_${it.id}" }) { tr ->
                val canPlay = tr.primaryStreamUrl().isNotBlank() || tr.isOriginalCatalogTrack()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MusicTrackRow(
                        track = tr,
                        isPlaying = false,
                        isLiked = likedTrackIds.contains(tr.id),
                        isGlobalCatalogOnly = !canPlay,
                        onClick = {
                            if (canPlay) onPlayTrack(tr, playable) else onOpenTrackSheet(tr)
                        },
                        onToggleLike = { onToggleLike(tr) },
                        onMoreClick = { onOpenTrackSheet(tr) },
                        modifier = Modifier.weight(1f)
                    )
                    if (isOwner) {
                        IconButton(onClick = { onRemoveTrack(tr.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove from playlist", tint = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item(key = "pl_sp") { Spacer(Modifier.height(18.dp)) }
    }
}

@Composable
internal fun PlaylistEditorDialog(
    initialPlaylist: VybesPlaylist?,
    onDismiss: () -> Unit,
    onSave: (title: String, desc: String, genre: String, coverUrl: String, isPublic: Boolean, collab: Boolean) -> Unit
) {
    var title by remember { mutableStateOf(initialPlaylist?.title.orEmpty()) }
    var description by remember { mutableStateOf(initialPlaylist?.description.orEmpty()) }
    var genre by remember { mutableStateOf(initialPlaylist?.genre?.ifBlank { "Mixed" } ?: "Mixed") }
    var coverUrl by remember { mutableStateOf(initialPlaylist?.coverUrl.orEmpty()) }
    var isPublic by remember { mutableStateOf(initialPlaylist?.visibility != "PRIVATE") }
    var collaborative by remember { mutableStateOf(initialPlaylist?.collaborative == true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialPlaylist == null) "Create Playlist" else "Edit Playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = genre,
                    onValueChange = { genre = it },
                    label = { Text("Genre / Vibe") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = coverUrl,
                    onValueChange = { coverUrl = it },
                    label = { Text("Cover Image HTTPS URL (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Public Playlist", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Collaborative", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = collaborative, onCheckedChange = { collaborative = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = title.trim()
                    if (clean.isNotEmpty()) {
                        onSave(clean, description.trim(), genre.trim(), coverUrl.trim(), isPublic, collaborative)
                        onDismiss()
                    }
                },
                enabled = title.trim().isNotEmpty()
            ) {
                Text(if (initialPlaylist == null) "Create" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddToPlaylistDialog(
    track: VybesTrack,
    playlists: List<VybesPlaylist>,
    onSelectPlaylist: (VybesPlaylist) -> Unit,
    onCreateNewPlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var quickName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add \"${track.title}\" to Playlist", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (playlists.isEmpty()) {
                    Text(
                        text = "No playlists yet — create one below to add this track immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    playlists.take(6).forEach { pl ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectPlaylist(pl)
                                    onDismiss()
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MusicArtworkThumb(pl.coverUrl, pl.title, 40.dp, 8.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${pl.tracks.size} tracks", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = quickName,
                    onValueChange = { quickName = it },
                    label = { Text("Or create new playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = quickName.trim()
                    if (clean.isNotEmpty()) {
                        onCreateNewPlaylist(clean)
                        onDismiss()
                    }
                },
                enabled = quickName.trim().isNotEmpty()
            ) {
                Text("Create & Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

/**
 * Shared Music Source Status sheet used by both VYBES Music and AdminGlobalCatalogueSection.
 */
@Composable
fun ProviderStatusSheetContent(
    descriptors: List<ProviderDescriptor>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("music_provider_status_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Music Sources",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Free authorized streaming & global catalog health",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
            IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                if (isRefreshing) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh music sources")
                }
            }
        }

        if (descriptors.isEmpty()) {
            Text(
                text = "Checking active music sources...",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
        } else {
            descriptors.forEach { d ->
                val isOk = d.availability == ProviderAvailability.CONFIGURED
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        if (isOk) cs.secondary.copy(alpha = 0.45f) else cs.outlineVariant.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = d.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val statusLabel = when (d.availability) {
                                    ProviderAvailability.CONFIGURED -> "Active"
                                    ProviderAvailability.NOT_CONFIGURED -> "Not Configured"
                                    ProviderAvailability.AUTH_FAILED -> "Auth Error"
                                    ProviderAvailability.TEMPORARILY_UNAVAILABLE -> "Temporarily Unavailable"
                                }
                                Icon(
                                    imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                                    contentDescription = statusLabel,
                                    tint = if (isOk) cs.secondary else cs.tertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isOk) cs.secondary else cs.tertiary
                                )
                            }
                        }
                        if (d.statusDetail.isNotBlank()) {
                            Text(
                                text = d.statusDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                        val meta = buildString {
                            append(if (d.deliversFullLength) "Full-Length Stream" else "Global Catalog Metadata")
                            if (d.downloadPermitted) append(" • Offline Allowed")
                            if (d.latencyMs > 0L) append(" • ${d.latencyMs}ms")
                        }
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.primary
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
fun ShareMusicSheetContent(
    track: VybesTrack,
    conversations: List<Conversation>,
    onShareToFeedPost: (VybesTrack, String) -> Unit,
    onSendToConversation: (Conversation, VybesTrack) -> Unit,
    onSystemShare: (VybesTrack) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var caption by remember(track.id) { mutableStateOf("Listening to ${track.title} by ${track.displayArtists()} on VYBES MUSIC") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("music_share_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(track.artworkUrl, track.title, 56.dp, 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Share Track", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "${track.title} • ${track.displayArtists()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        OutlinedTextField(
            value = caption,
            onValueChange = { caption = it },
            label = { Text("VYBES Feed Caption") },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    onShareToFeedPost(track, caption.trim())
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("Post to Feed")
            }
            OutlinedButton(
                onClick = {
                    onSystemShare(track)
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share Link")
            }
        }

        if (conversations.isNotEmpty()) {
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
            Text("Send to Chat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            conversations.take(8).forEach { convo ->
                val label = convo.title.ifBlank { convo.participantNames.joinToString(", ").ifBlank { "Direct Chat" } }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSendToConversation(convo, track)
                            onDismiss()
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceContainerLow
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("Send", style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
fun CopyrightClaimDialog(
    track: VybesTrack,
    onSubmit: (claimant: String, details: String) -> Unit,
    onDismiss: () -> Unit
) {
    var claimant by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report Rights / Copyright Issue") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Track: ${track.title} — ${track.displayArtists()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = claimant,
                    onValueChange = { claimant = it },
                    label = { Text("Rights Holder / Claimant Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("copyright_claimant_input")
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Claim Details & Evidence") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("copyright_details_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (claimant.trim().isNotEmpty() && details.trim().isNotEmpty()) {
                        onSubmit(claimant.trim(), details.trim())
                        onDismiss()
                    }
                },
                enabled = claimant.trim().isNotEmpty() && details.trim().isNotEmpty(),
                modifier = Modifier.testTag("copyright_submit_btn")
            ) {
                Text("Submit Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
