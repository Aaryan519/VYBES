package com.example.music.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.LaunchedEffect
import com.example.data.model.Conversation
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.provider.MusicPodcastDetails
import com.example.music.provider.ProviderArtistDiscography
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.ProviderDescriptor
import com.example.music.provider.ProviderLyricsPayload
import com.example.music.provider.ProviderTrackResult

/**
 * Provider Configuration & Live Health Status Sheet.
 * Explicitly shows CONFIGURED, NOT_CONFIGURED, AUTH_FAILED, and TEMPORARILY_UNAVAILABLE
 * states along with licensing and playback-method details.
 */
@Composable
fun ProviderStatusSheetContent(
    descriptors: List<ProviderDescriptor>,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("music_provider_status_sheet")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Music Source Status", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Authorized multi-provider configuration & live health", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh provider health")
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.fillMaxWidth().height(420.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(descriptors, key = { it.providerId }) { d ->
                val (badgeLabel, badgeColor, badgeIcon) = when (d.availability) {
                    ProviderAvailability.CONFIGURED -> Triple("Configured", MaterialTheme.colorScheme.secondary, Icons.Default.CheckCircle)
                    ProviderAvailability.NOT_CONFIGURED -> Triple("Not Configured", MaterialTheme.colorScheme.onSurfaceVariant, Icons.Default.HourglassEmpty)
                    ProviderAvailability.AUTH_FAILED -> Triple("Authentication Failed", MaterialTheme.colorScheme.error, Icons.Default.ErrorOutline)
                    ProviderAvailability.TEMPORARILY_UNAVAILABLE -> Triple("Temporarily Unavailable", MaterialTheme.colorScheme.tertiary, Icons.Default.WarningAmber)
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(d.displayName, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(badgeIcon, null, tint = badgeColor, modifier = Modifier.size(16.dp))
                                Text(badgeLabel, style = MaterialTheme.typography.labelMedium, color = badgeColor, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Text(d.statusDetail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            text = "${if (d.deliversFullLength) "Full-Length" else "Official Player Handoff"} • ${if (d.downloadPermitted) "Offline Permitted" else "Stream Only"} • ${d.playbackMethod.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(d.licensingNotes, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun ArtistDetailSheetContent(
    artist: MusicArtist,
    tracks: List<VybesTrack>,
    similarArtists: List<MusicArtist>,
    isFollowing: Boolean,
    onToggleFollow: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onSelectSimilarArtist: (MusicArtist) -> Unit,
    discography: ProviderArtistDiscography? = null,
    isLoadingMore: Boolean = false,
    onLoadMoreSongs: (Int) -> Unit = {},
    onLoadMoreAlbums: (Int) -> Unit = {},
    onSelectAlbum: (MusicAlbum) -> Unit = {},
    onInspectMetadataTrack: (VybesTrack) -> Unit = {}
) {
    val resolvedArtist = discography?.artist?.takeIf { it.name.isNotBlank() } ?: artist
    val combinedTracks = remember(tracks, discography) {
        val fromDisc = discography?.topTracks?.map { it.track }.orEmpty()
        (fromDisc + tracks).distinctBy { it.id }
    }
    val playableTracks = remember(combinedTracks) {
        combinedTracks.filter { it.streamingAllowed && it.rightsVerified && !it.isPreviewOnly() }
    }
    val artistAlbums = discography?.albums.orEmpty()
    val latestReleases = discography?.latestReleases.orEmpty()
    var songsPage by remember(artist.id) { mutableStateOf(1) }
    var albumsPage by remember(artist.id) { mutableStateOf(1) }
    var bioExpanded by remember(artist.id) { mutableStateOf(false) }

    val accent = rememberArtworkAccentColor(resolvedArtist.avatarUrl.ifBlank { resolvedArtist.name })
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .artworkRadialWash(accent = accent, background = surfaceBg, intensity = 0.28f)
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("artist_detail_sheet")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(resolvedArtist.avatarUrl, resolvedArtist.name, 74.dp, 37.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        resolvedArtist.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (resolvedArtist.verified) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = "Verified artist",
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                val followerLabel = if (resolvedArtist.followersCount > 0L) {
                    val count = resolvedArtist.followersCount
                    val fmt = when {
                        count >= 1_000_000L -> String.format("%.1fM followers", count / 1_000_000.0)
                        count >= 1_000L -> String.format("%.1fK followers", count / 1_000.0)
                        else -> "$count followers"
                    }
                    "$fmt • ${resolvedArtist.genre.ifBlank { "Artist" }}"
                } else {
                    "${resolvedArtist.genre.ifBlank { "Artist" }} • ${resolvedArtist.country}"
                }
                Text(followerLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onToggleFollow, modifier = Modifier.testTag("artist_follow_btn")) {
                Icon(Icons.Default.PersonAdd, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isFollowing) "Following" else "Follow")
            }
        }
        if (resolvedArtist.bio.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = resolvedArtist.bio,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (bioExpanded) 8 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { bioExpanded = !bioExpanded }
            )
        }
        Spacer(Modifier.height(12.dp))
        if (playableTracks.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onPlayTrack(playableTracks.first(), playableTracks) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play Top")
                }
                OutlinedButton(onClick = { onShufflePlay(playableTracks) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Shuffle, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Shuffle")
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().height(380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (latestReleases.isNotEmpty()) {
                item {
                    Text("Latest Releases", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(latestReleases, key = { "rel_${it.id}" }) { alb ->
                            Column(modifier = Modifier.width(116.dp).clickable { onSelectAlbum(alb) }) {
                                MusicArtworkThumb(alb.artworkUrl, alb.title, 116.dp, 12.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(alb.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(alb.releaseDate.take(4).ifBlank { "New" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "Top Songs (${combinedTracks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            items(combinedTracks, key = { it.id }) { t ->
                val isPlayable = t.streamingAllowed && t.rightsVerified && !t.isPreviewOnly()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            if (isPlayable) onPlayTrack(t, playableTracks.ifEmpty { listOf(t) })
                            else onInspectMetadataTrack(t)
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MusicArtworkThumb(t.artworkUrl, t.title, 44.dp, 8.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = buildString {
                                append(t.albumTitle.ifBlank { t.genre })
                                if (t.durationMs > 0L) append(" • ${formatMusicTime(t.durationMs)}")
                                if (!isPlayable) append(" • Catalog Match")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPlayable) MaterialTheme.colorScheme.onSurfaceVariant else accent
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = if (isPlayable) "Play ${t.title}" else "Inspect ${t.title}",
                        tint = if (isPlayable) accent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (resolvedArtist.id.startsWith("sp_artist_")) {
                item {
                    OutlinedButton(
                        onClick = {
                            onLoadMoreSongs(songsPage)
                            songsPage += 1
                        },
                        enabled = !isLoadingMore,
                        modifier = Modifier.fillMaxWidth().testTag("artist_load_more_songs_btn")
                    ) {
                        Text(if (isLoadingMore) "Loading more songs..." else "Load More Songs")
                    }
                }
            }

            if (artistAlbums.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Albums (${artistAlbums.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (resolvedArtist.id.startsWith("sp_artist_")) {
                            TextButton(
                                onClick = {
                                    onLoadMoreAlbums(albumsPage)
                                    albumsPage += 1
                                },
                                enabled = !isLoadingMore
                            ) {
                                Text("More")
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(artistAlbums, key = { "artalb_${it.id}" }) { alb ->
                            Column(modifier = Modifier.width(116.dp).clickable { onSelectAlbum(alb) }) {
                                MusicArtworkThumb(alb.artworkUrl, alb.title, 116.dp, 12.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(alb.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(alb.releaseDate.take(4), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (similarArtists.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("Similar Artists", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(similarArtists, key = { it.id }) { sim ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(76.dp).clickable { onSelectSimilarArtist(sim) }
                            ) {
                                MusicArtworkThumb(sim.avatarUrl, sim.name, 58.dp, 29.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(sim.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AlbumDetailSheetContent(
    album: MusicAlbum,
    tracks: List<VybesTrack>,
    isSaved: Boolean,
    onToggleSave: () -> Unit,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onShareAlbum: () -> Unit,
    onInspectMetadataTrack: (VybesTrack) -> Unit = {}
) {
    val accent = rememberArtworkAccentColor(album.artworkUrl.ifBlank { album.title })
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow
    val playableTracks = remember(tracks) {
        tracks.filter { it.streamingAllowed && it.rightsVerified && !it.isPreviewOnly() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .artworkRadialWash(accent = accent, background = surfaceBg, intensity = 0.28f)
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("album_detail_sheet")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(album.artworkUrl, album.title, 78.dp, 14.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(album.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${album.artistName} • ${album.releaseDate.take(4).ifBlank { album.genre }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onToggleSave) {
                Icon(if (isSaved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, contentDescription = "Save album")
            }
            IconButton(onClick = onShareAlbum) {
                Icon(Icons.Default.Share, contentDescription = "Share album")
            }
        }
        Spacer(Modifier.height(12.dp))
        if (playableTracks.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onPlayTrack(playableTracks.first(), playableTracks) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play Album")
                }
                OutlinedButton(onClick = { onShufflePlay(playableTracks) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Shuffle, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Shuffle")
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (tracks.isEmpty()) {
                item {
                    Text(
                        "Loading album tracklist or no authorized tracks indexed yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }
            itemsIndexed(tracks, key = { _, t -> t.id }) { idx, t ->
                val isPlayable = t.streamingAllowed && t.rightsVerified && !t.isPreviewOnly()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            if (isPlayable) onPlayTrack(t, playableTracks.ifEmpty { listOf(t) })
                            else onInspectMetadataTrack(t)
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${idx + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = if (isPlayable) t.artistName else "${t.artistName} • Catalog Metadata",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPlayable) MaterialTheme.colorScheme.onSurfaceVariant else accent
                        )
                    }
                    Text(formatMusicTime(t.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Track Details, Lyrics & Playable Authorized Match Handoff Sheet.
 * Presented when a listener selects a metadata-only track from `saavn_play` 1.2.0
 * so VYBES clearly communicates playback licensing and offers one-tap playable matching.
 */
@Composable
fun TrackMetadataDetailsSheetContent(
    track: VybesTrack,
    unavailabilityReason: String?,
    isLiked: Boolean,
    matchLookupBusy: Boolean,
    onFindAndPlayAuthorizedMatch: () -> Unit,
    onFetchLyrics: (VybesTrack, (ProviderLyricsPayload?) -> Unit) -> Unit,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit
) {
    val accent = rememberArtworkAccentColor(track.artworkUrl.ifBlank { "${track.title}|${track.artistName}" })
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow
    var lyricsPayload by remember(track.id) { mutableStateOf<ProviderLyricsPayload?>(null) }
    var loadingLyrics by remember(track.id) { mutableStateOf(false) }
    var lyricsRequested by remember(track.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .artworkRadialWash(accent = accent, background = surfaceBg, intensity = 0.30f)
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag("metadata_track_details_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(track.artworkUrl, track.title, 76.dp, 14.dp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.displayArtists(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (track.streamingAllowed && track.rightsVerified) "Full-Length Authorized" else "Metadata Only • Licensed Playback Required",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }

        if (!unavailabilityReason.isNullOrBlank()) {
            Text(
                text = unavailabilityReason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Catalog metadata details (album, language, duration, release year, quality tiers)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = listOfNotNull(
                        track.albumTitle.takeIf { it.isNotBlank() }?.let { "Album: $it" },
                        track.language.takeIf { it.isNotBlank() }?.let { "Language: $it" },
                        track.releaseDate.takeIf { it.isNotBlank() }?.let { "Released: ${it.take(10)}" },
                        track.durationMs.takeIf { it > 0L }?.let { "Duration: ${formatMusicTime(it)}" }
                    ).joinToString(" • ").ifBlank { "Source: ${track.audioProvider}" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (track.availableQualities.isNotEmpty()) {
                    Text(
                        text = "Catalog audio tiers: ${track.availableQualities.joinToString(" / ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (track.copyrightOwner.isNotBlank()) {
                    Text(
                        text = "Rights: ${track.copyrightOwner}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Primary CTA: Play Authorized Match + View Lyrics
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onFindAndPlayAuthorizedMatch,
                enabled = !matchLookupBusy,
                modifier = Modifier.weight(1f).testTag("metadata_play_authorized_match_btn")
            ) {
                if (matchLookupBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Matching...")
                } else {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play Authorized Match")
                }
            }
            OutlinedButton(
                onClick = {
                    lyricsRequested = true
                    loadingLyrics = true
                    onFetchLyrics(track) { payload ->
                        lyricsPayload = payload
                        loadingLyrics = false
                    }
                },
                modifier = Modifier.testTag("metadata_view_lyrics_btn")
            ) {
                Icon(Icons.Default.Lyrics, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Lyrics")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TextButton(onClick = onToggleLike) {
                Icon(if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isLiked) "Saved" else "Save")
            }
            TextButton(onClick = onAddToPlaylist) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Playlist")
            }
            TextButton(onClick = onShare) {
                Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share")
            }
        }

        if (lyricsRequested) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (loadingLyrics) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Loading verified lyrics...", style = MaterialTheme.typography.bodySmall)
                }
            } else if (lyricsPayload?.available == true) {
                val textBody = lyricsPayload?.plainLyrics.orEmpty().ifBlank { lyricsPayload?.syncedLyrics.orEmpty() }
                LazyColumn(modifier = Modifier.fillMaxWidth().height(180.dp)) {
                    item {
                        Text(textBody, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        if (lyricsPayload?.attribution?.isNotBlank() == true) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                lyricsPayload?.attribution.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Text(
                    "Lyrics are not currently available for this track.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun PodcastDetailSheetContent(
    details: MusicPodcastDetails?,
    isLoading: Boolean,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onInspectMetadataTrack: (VybesTrack) -> Unit
) {
    val podcast = details?.podcast
    val accent = rememberArtworkAccentColor(podcast?.artworkUrl.orEmpty().ifBlank { podcast?.title.orEmpty() })
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .artworkRadialWash(accent = accent, background = surfaceBg, intensity = 0.25f)
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("podcast_detail_sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isLoading && details == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Loading podcast show details...")
            }
        } else if (podcast != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MusicArtworkThumb(podcast.artworkUrl, podcast.title, 72.dp, 14.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Podcasts, null, tint = accent, modifier = Modifier.size(16.dp))
                        Text("PODCAST", style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = FontWeight.Bold)
                    }
                    Text(podcast.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(podcast.publisher.ifBlank { podcast.language.ifBlank { "Podcast Show" } }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (details.description.isNotBlank()) {
                Text(details.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            val episodes = details.episodes
            Text("Episodes (${episodes.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (episodes.isEmpty()) {
                    item {
                        Text(
                            "No episodes listed yet for this podcast show.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(episodes, key = { it.sourceId }) { ep ->
                    val t = ep.track
                    Surface(
                        onClick = {
                            if (ep.playable) onPlayTrack(t, episodes.filter { it.playable }.map { it.track })
                            else onInspectMetadataTrack(t)
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MusicArtworkThumb(t.artworkUrl.ifBlank { podcast.artworkUrl }, t.title, 44.dp, 8.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (ep.playable) formatMusicTime(t.durationMs) else "${formatMusicTime(t.durationMs)} • Catalog Metadata",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Default.PlayArrow, contentDescription = "Open episode", tint = accent)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CreateRadioStationDialog(
    onCreate: (name: String, language: String) -> Unit,
    onDismiss: () -> Unit
) {
    var stationName by remember { mutableStateOf("") }
    var selectedLang by remember { mutableStateOf("hindi") }
    val langs = remember { listOf("hindi", "english", "punjabi", "tamil", "telugu") }
    val presets = remember { listOf("Late Night Lofi", "Workout Energy", "Acoustic Chill", "Roadtrip Hits") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Radio, contentDescription = null) },
        title = { Text("Start Radio Station") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = stationName,
                    onValueChange = { stationName = it },
                    label = { Text("Mood, artist, or station name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_radio_name_input")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(presets) { p ->
                        FilterChip(
                            selected = stationName.equals(p, ignoreCase = true),
                            onClick = { stationName = p },
                            label = { Text(p) }
                        )
                    }
                }
                Text("Language", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(langs) { lang ->
                        FilterChip(
                            selected = selectedLang == lang,
                            onClick = { selectedLang = lang },
                            label = { Text(lang.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (stationName.trim().length >= 2) {
                        onCreate(stationName.trim(), selectedLang)
                        onDismiss()
                    }
                },
                enabled = stationName.trim().length >= 2,
                modifier = Modifier.testTag("create_radio_confirm_btn")
            ) {
                Text("Start Radio")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PlaylistDetailSheetContent(
    playlist: VybesPlaylist,
    tracks: List<VybesTrack>,
    isOwner: Boolean,
    onPlayTrack: (VybesTrack, List<VybesTrack>) -> Unit,
    onShufflePlay: (List<VybesTrack>) -> Unit,
    onReorderTracks: (List<String>) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onEditPlaylist: () -> Unit,
    onDeletePlaylist: () -> Unit,
    onSharePlaylist: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("playlist_detail_sheet")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(playlist.coverUrl, playlist.title, 70.dp, 14.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(playlist.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${if (playlist.collaborative) "Collaborative • " else ""}${tracks.size} tracks • by @${playlist.ownerUsername.ifBlank { "vybes" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onSharePlaylist) { Icon(Icons.Default.Share, contentDescription = "Share playlist") }
            if (isOwner) {
                IconButton(onClick = onEditPlaylist) { Icon(Icons.Default.Edit, contentDescription = "Edit playlist") }
                IconButton(onClick = onDeletePlaylist) { Icon(Icons.Default.Delete, contentDescription = "Delete playlist", tint = MaterialTheme.colorScheme.error) }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (tracks.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onPlayTrack(tracks.first(), tracks) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play All")
                }
                OutlinedButton(onClick = { onShufflePlay(tracks) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Shuffle, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Shuffle")
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(modifier = Modifier.fillMaxWidth().height(340.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(tracks, key = { idx, t -> "${t.id}_$idx" }) { idx, t ->
                Surface(
                    onClick = { onPlayTrack(t, tracks) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MusicArtworkThumb(t.artworkUrl, t.title, 42.dp, 8.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artistName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isOwner || playlist.collaborative) {
                            IconButton(onClick = {
                                if (idx > 0) {
                                    val ids = tracks.map { it.id }.toMutableList()
                                    val moved = ids.removeAt(idx)
                                    ids.add(idx - 1, moved)
                                    onReorderTracks(ids)
                                }
                            }) { Icon(Icons.Default.ArrowUpward, contentDescription = "Move track up", modifier = Modifier.size(18.dp)) }
                            IconButton(onClick = {
                                if (idx < tracks.lastIndex) {
                                    val ids = tracks.map { it.id }.toMutableList()
                                    val moved = ids.removeAt(idx)
                                    ids.add(idx + 1, moved)
                                    onReorderTracks(ids)
                                }
                            }) { Icon(Icons.Default.ArrowDownward, contentDescription = "Move track down", modifier = Modifier.size(18.dp)) }
                            IconButton(onClick = { onRemoveTrack(t.id) }) {
                                Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Remove track", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddToPlaylistDialog(
    track: VybesTrack,
    playlists: List<VybesPlaylist>,
    onSelectPlaylist: (VybesPlaylist) -> Unit,
    onCreateNewPlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var quickTitle by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add \"${track.title}\" to Playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quickTitle,
                        onValueChange = { quickTitle = it },
                        placeholder = { Text("New playlist name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        if (quickTitle.isNotBlank()) {
                            onCreateNewPlaylist(quickTitle.trim())
                            quickTitle = ""
                            onDismiss()
                        }
                    }) { Icon(Icons.Default.Add, contentDescription = "Create and add") }
                }
                HorizontalDivider()
                if (playlists.isEmpty()) {
                    Text("No playlists yet — create one above.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    playlists.take(8).forEach { pl ->
                        Surface(
                            onClick = {
                                onSelectPlaylist(pl)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(pl.title, fontWeight = FontWeight.SemiBold)
                                    Text("${pl.tracks.size} tracks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun PlaylistEditorDialog(
    existing: VybesPlaylist?,
    onSave: (title: String, description: String, genre: String, coverUrl: String, isPublic: Boolean, collaborative: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(existing?.id) { mutableStateOf(existing?.title.orEmpty()) }
    var description by remember(existing?.id) { mutableStateOf(existing?.description.orEmpty()) }
    var genre by remember(existing?.id) { mutableStateOf(existing?.genre?.ifBlank { "Electronic" } ?: "Electronic") }
    var coverUrl by remember(existing?.id) { mutableStateOf(existing?.coverUrl.orEmpty()) }
    var isPublic by remember(existing?.id) { mutableStateOf((existing?.visibility ?: "PUBLIC").equals("PUBLIC", ignoreCase = true)) }
    var collaborative by remember(existing?.id) { mutableStateOf(existing?.collaborative ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Create Playlist" else "Edit Playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Playlist Name") }, singleLine = true, modifier = Modifier.testTag("playlist_name_input"))
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, singleLine = true)
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true)
                OutlinedTextField(
                    value = coverUrl,
                    onValueChange = { coverUrl = it },
                    label = { Text("Artwork Cover URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.testTag("playlist_cover_url_input")
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Public Playlist")
                    Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Collaborative (Friends can edit)")
                    Switch(checked = collaborative, onCheckedChange = { collaborative = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        val safeCover = coverUrl.trim().takeIf { it.startsWith("https://") } ?: ""
                        onSave(title.trim(), description.trim(), genre.trim(), safeCover, isPublic, collaborative)
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("playlist_save_btn")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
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
    var postCaption by remember(track.id) { mutableStateOf("Listening to ${track.title} by ${track.displayArtists()} on VYBES Music") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("music_share_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MusicArtworkThumb(track.artworkUrl, track.title, 52.dp, 12.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Share Music", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${track.title} — ${track.displayArtists()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // 1. Share to VYBES Feed Post
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.DynamicFeed, null, tint = MaterialTheme.colorScheme.primary)
                    Text("Share to VYBES Feed", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = postCaption,
                    onValueChange = { postCaption = it },
                    label = { Text("Post Caption") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("share_music_post_caption_input")
                )
                Button(
                    onClick = {
                        onShareToFeedPost(track, postCaption.trim())
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("share_music_to_feed_btn")
                ) {
                    Text("Post Track to VYBES Feed")
                }
            }
        }

        // 2. Send directly inside VYBES Direct Messages
        Text("Send in VYBES Chat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (conversations.isEmpty()) {
            Text(
                text = "Start a conversation in VYBES Messages to send tracks directly to friends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(160.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(conversations.take(10), key = { it.id }) { convo ->
                    val label = convo.title.ifBlank { convo.participantNames.joinToString(", ").ifBlank { "VYBES Chat" } }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (convo.lastMessageText.isNotBlank()) {
                                    Text(convo.lastMessageText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Button(
                                onClick = {
                                    onSendToConversation(convo, track)
                                    onDismiss()
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("share_music_chat_${convo.id}")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Send")
                            }
                        }
                    }
                }
            }
        }

        // 3. System Share Sheet
        OutlinedButton(
            onClick = {
                onSystemShare(track)
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth().testTag("share_music_system_btn")
        ) {
            Icon(Icons.Default.Share, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Share Externally (System Sheet)")
        }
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
        title = { Text("Report Copyright / Rights Notice") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Track: ${track.title} — ${track.artistName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = claimant,
                    onValueChange = { claimant = it },
                    label = { Text("Rights Holder / Claimant") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("copyright_claimant_input")
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Details & Reference (ISRC / License)") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("copyright_details_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (claimant.isNotBlank() && details.isNotBlank()) {
                        onSubmit(claimant.trim(), details.trim())
                        onDismiss()
                    }
                },
                modifier = Modifier.testTag("copyright_submit_btn")
            ) { Text("Submit Notice") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
