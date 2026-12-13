package com.example.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.EqualizerPreset
import com.example.data.EqualizerState
import com.example.data.MediaUtils
import com.example.data.model.VybesTrack
import com.example.music.downloads.DownloadStatus
import com.example.music.downloads.DownloadTaskState
import com.example.music.lyrics.LyricsSearchCandidate
import com.example.music.lyrics.MusicLyricsEngine
import com.example.music.lyrics.ResolvedMusicLyrics
import com.example.music.playback.MusicPlayerController
import com.example.music.playback.MusicPlayerState
import com.example.music.playback.MusicRepeatMode
import com.example.music.provider.GeniusSongInsights
import kotlinx.coroutines.launch

@Composable
fun MusicArtworkThumb(
    artworkUrl: String,
    contentDescription: String,
    size: Dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        val decodedDataBitmap = remember(artworkUrl) {
            if (artworkUrl.startsWith("data:image/", ignoreCase = true)) {
                com.example.data.MediaUtils.decodeDataUriToImageBitmap(artworkUrl)
            } else {
                null
            }
        }
        when {
            decodedDataBitmap != null -> {
                androidx.compose.foundation.Image(
                    bitmap = decodedDataBitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            artworkUrl.startsWith("https://") -> {
                AsyncImage(
                    model = artworkUrl,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.48f)
                )
            }
        }
    }
}

fun formatMusicTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

/**
 * Deterministic, animated artwork-tinted accent derived strictly from VYBES Material 3
 * colorScheme tokens so deep dark surfaces smoothly shift mood per track, album, or artist.
 */
@Composable
fun rememberArtworkAccentColor(seedKey: String): Color {
    val scheme = MaterialTheme.colorScheme
    val target = remember(seedKey, scheme) {
        val palette = listOf(
            scheme.primary,
            scheme.secondary,
            scheme.tertiary,
            scheme.primaryContainer,
            scheme.secondaryContainer
        )
        val idx = (seedKey.hashCode() and Int.MAX_VALUE) % palette.size
        palette[idx]
    }
    val animated by animateColorAsState(targetValue = target, label = "artwork_accent_color")
    return animated
}

fun Modifier.artworkRadialWash(
    accent: Color,
    background: Color,
    intensity: Float = 0.34f
): Modifier = drawBehind {
    drawRect(color = background)
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = intensity),
                accent.copy(alpha = intensity * 0.35f),
                Color.Transparent
            ),
            center = Offset(size.width * 0.5f, size.height * 0.18f),
            radius = size.maxDimension * 0.85f
        )
    )
}

/**
 * Persistent bottom mini-player docked above VYBES navigation bar while music is active.
 */
@Composable
fun VybesMiniPlayerBar(
    playerState: MusicPlayerState,
    isLiked: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playerState.currentTrack ?: return
    val progress = if (playerState.durationMs > 0L) {
        (playerState.positionMs.toFloat() / playerState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .clickable(onClick = onExpand)
            .testTag("music_mini_player_bar"),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicArtworkThumb(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.title,
                    size = 44.dp,
                    cornerRadius = 10.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = buildString {
                            append(track.displayArtists())
                            if (playerState.isOfflinePlayback) append(" • Offline")
                            else if (playerState.sleepTimer.active) append(" • ⏰ ${playerState.sleepTimer.formattedRemaining}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onToggleLike,
                    modifier = Modifier.testTag("mini_player_like_btn")
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isLiked) "Unlike song" else "Like song",
                        tint = if (isLiked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.testTag("mini_player_play_pause_btn")
                ) {
                    if (playerState.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier.testTag("mini_player_next_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next track",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        }
    }
}

/**
 * Full-screen Beatly-inspired Music Player Sheet with Seek, Volume, Repeat, Shuffle,
 * Queue, Synced Lyrics, Playback Speed, Sleep Timer, Hardware Equalizer, Quality,
 * Offline Download, Add to Playlist, and Share to VYBES.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VybesFullPlayerSheet(
    playerState: MusicPlayerState,
    equalizerState: EqualizerState,
    lyrics: ResolvedMusicLyrics?,
    lyricsLoading: Boolean,
    lyricsSearchResults: List<LyricsSearchCandidate>,
    isLiked: Boolean,
    downloadState: DownloadTaskState?,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetVolume: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetAutoplay: (Boolean) -> Unit,
    onToggleLike: () -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSetQuality: (String) -> Unit,
    onSetSleepTimerMinutes: (Int) -> Unit,
    onSetSleepTimerEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearUpNext: () -> Unit,
    onPlayQueueIndex: (VybesTrack) -> Unit,
    onEqEnabledChange: (Boolean) -> Unit,
    onEqPresetSelected: (EqualizerPreset) -> Unit,
    onEqBandChange: (Int, Int) -> Unit,
    onEqBassBoostChange: (Int) -> Unit,
    onDownloadTrack: (VybesTrack) -> Unit,
    onAddToPlaylist: (VybesTrack) -> Unit,
    onShareTrack: (VybesTrack) -> Unit,
    onShareQueue: (List<VybesTrack>) -> Unit,
    onRefreshLyrics: (VybesTrack) -> Unit,
    onSearchLyrics: (String) -> Unit,
    onSelectLyricsCandidate: (VybesTrack, LyricsSearchCandidate) -> Unit,
    onSaveQueueAsPlaylist: (String) -> Unit = {},
    onSetDataSavingMode: (Boolean) -> Unit = {},
    onResetEqualizer: () -> Unit = {},
    onRetryPlayback: () -> Unit = {}
) {
    val track = playerState.currentTrack ?: return
    var showLyricsPanel by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showEqSpeedSheet by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(playerState.positionMs.toFloat()) }

    LaunchedEffect(playerState.positionMs, isScrubbing) {
        if (!isScrubbing) scrubPositionMs = playerState.positionMs.toFloat()
    }

    BackHandler {
        if (showLyricsPanel) showLyricsPanel = false else onDismiss()
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("music_full_player_sheet"),
        color = MaterialTheme.colorScheme.background
    ) {
        if (showLyricsPanel) {
            SyncedLyricsPanel(
                track = track,
                positionMs = playerState.positionMs,
                isPlaying = playerState.isPlaying,
                lyrics = lyrics,
                isLoading = lyricsLoading,
                searchCandidates = lyricsSearchResults,
                onSeekTo = onSeekTo,
                onTogglePlayPause = onTogglePlayPause,
                onRetry = { onRefreshLyrics(track) },
                onSearchLyrics = onSearchLyrics,
                onApplyCandidate = { cand -> onSelectLyricsCandidate(track, cand) },
                onClose = { showLyricsPanel = false }
            )
        } else {
            val artworkAccent = rememberArtworkAccentColor(track.artworkUrl.ifBlank { "${track.title}|${track.artistName}" })
            val bgColor = MaterialTheme.colorScheme.background
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .artworkRadialWash(accent = artworkAccent, background = bgColor, intensity = 0.42f)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Top header bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("full_player_collapse_btn")
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Collapse player")
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (playerState.isOfflinePlayback) "PLAYING OFFLINE" else "NOW PLAYING",
                                style = MaterialTheme.typography.labelSmall,
                                letterSpacing = 1.2.sp,
                                color = artworkAccent
                            )
                            Text(
                                text = playerState.providerName.ifBlank { track.audioProvider.ifBlank { "VYBES Music" } },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = artworkAccent.copy(alpha = 0.16f),
                                modifier = Modifier.testTag("full_player_rights_badge")
                            ) {
                                Text(
                                    text = when {
                                        playerState.isOfflinePlayback -> "Offline Authorized • Full-Length"
                                        track.streamingAllowed && track.rightsVerified -> "Full-Length Authorized"
                                        else -> "Catalog Metadata"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = artworkAccent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onShareTrack(track) },
                            modifier = Modifier.testTag("full_player_share_btn")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Share track")
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Large Album Artwork with subtle dynamic accent border
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .border(1.5.dp, artworkAccent.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        if (track.artworkUrl.startsWith("https://")) {
                            AsyncImage(
                                model = track.artworkUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = track.title,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(92.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // Title + Artist + Like + Add Playlist
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    append(track.displayArtists())
                                    if (track.albumTitle.isNotBlank()) append(" • ${track.albumTitle}")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onAddToPlaylist(track) },
                            modifier = Modifier.testTag("full_player_add_playlist_btn")
                        ) {
                            Icon(Icons.Default.PlaylistAdd, contentDescription = "Add to playlist")
                        }
                        IconButton(
                            onClick = onToggleLike,
                            modifier = Modifier.testTag("full_player_like_btn")
                        ) {
                            Icon(
                                imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = if (isLiked) "Unlike" else "Like",
                                tint = if (isLiked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Status Notice Banner (e.g. sleep timer, reconnect, offline, YouTube handoff, retryable error)
                    AnimatedVisibility(visible = !playerState.statusNotice.isNullOrBlank()) {
                        val notice = playerState.statusNotice.orEmpty()
                        val showRetry = notice.contains("fail", ignoreCase = true) ||
                            notice.contains("error", ignoreCase = true) ||
                            notice.contains("unavailable", ignoreCase = true) ||
                            notice.contains("offline", ignoreCase = true) ||
                            notice.contains("retry", ignoreCase = true)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = notice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (showRetry) {
                                    TextButton(
                                        onClick = onRetryPlayback,
                                        modifier = Modifier.testTag("full_player_retry_btn")
                                    ) {
                                        Text("Retry")
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Seekable Progress Slider
                    val maxDur = playerState.durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(1L)
                    Slider(
                        value = scrubPositionMs.coerceIn(0f, maxDur.toFloat()),
                        onValueChange = {
                            isScrubbing = true
                            scrubPositionMs = it
                        },
                        onValueChangeFinished = {
                            isScrubbing = false
                            onSeekTo(scrubPositionMs.toLong())
                        },
                        valueRange = 0f..maxDur.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("full_player_seek_slider")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatMusicTime(scrubPositionMs.toLong()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatMusicTime(maxDur),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Primary Transport Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onToggleShuffle,
                            modifier = Modifier.testTag("full_player_shuffle_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (playerState.shuffleEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onSkipPrevious,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("full_player_prev_btn")
                        ) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
                        }
                        Surface(
                            onClick = onTogglePlayPause,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(68.dp)
                                .testTag("full_player_play_pause_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (playerState.isBuffering) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 3.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = if (playerState.isPlaying) "Pause" else "Play",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onSkipNext,
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("full_player_next_btn")
                        ) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
                        }
                        IconButton(
                            onClick = onCycleRepeat,
                            modifier = Modifier.testTag("full_player_repeat_btn")
                        ) {
                            val icon = if (playerState.repeatMode == MusicRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat
                            val tint = if (playerState.repeatMode != MusicRepeatMode.OFF) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                            Icon(icon, contentDescription = "Repeat mode: ${playerState.repeatMode.name}", tint = tint)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Volume Slider
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Volume",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = playerState.volume,
                            onValueChange = onSetVolume,
                            valueRange = 0f..1f,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("full_player_volume_slider")
                        )
                        Text(
                            text = "${(playerState.volume * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(38.dp),
                            textAlign = TextAlign.End
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Feature Action Chips Row (Lyrics, Queue, Speed/EQ, Sleep Timer, Quality, Download)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            AssistChip(
                                onClick = { showLyricsPanel = true },
                                label = { Text("Lyrics") },
                                leadingIcon = { Icon(Icons.Default.Lyrics, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("full_player_lyrics_btn")
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showQueueSheet = true },
                                label = { Text("Queue (${playerState.queue.size})") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("full_player_queue_btn")
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showEqSpeedSheet = true },
                                label = { Text("${playerState.playbackSpeed}x • EQ") },
                                leadingIcon = { Icon(Icons.Default.Equalizer, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("full_player_eq_speed_btn")
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showSleepTimerDialog = true },
                                label = {
                                    Text(
                                        if (playerState.sleepTimer.active) "Timer ${playerState.sleepTimer.formattedRemaining}"
                                        else "Sleep Timer"
                                    )
                                },
                                leadingIcon = { Icon(Icons.Default.Bedtime, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("full_player_sleep_timer_btn")
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showQualityDialog = true },
                                label = { Text(playerState.activeQualityTier) },
                                leadingIcon = { Icon(Icons.Default.HighQuality, null, modifier = Modifier.size(18.dp)) },
                                modifier = Modifier.testTag("full_player_quality_btn")
                            )
                        }
                        item {
                            val downloaded = downloadState?.status == DownloadStatus.COMPLETED
                            AssistChip(
                                onClick = { onDownloadTrack(track) },
                                label = {
                                    Text(
                                        when (downloadState?.status) {
                                            DownloadStatus.COMPLETED -> "Downloaded"
                                            DownloadStatus.DOWNLOADING -> "${downloadState.progressPercent}%"
                                            DownloadStatus.PAUSED -> "Paused"
                                            else -> if (track.downloadAllowed) "Download" else "Stream Only"
                                        }
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (downloaded) Icons.Default.DownloadDone else Icons.Default.Download,
                                        null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                modifier = Modifier.testTag("full_player_download_btn")
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // Inline Lyrics Preview Card
                    Surface(
                        onClick = { showLyricsPanel = true },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Lyrics",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Tap to expand",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            when {
                                lyricsLoading -> Text(
                                    text = "Loading synchronized lyrics...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                lyrics?.isInstrumental == true -> Text(
                                    text = "Instrumental track — no vocal lyrics.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                lyrics?.hasSyncedLyrics == true -> {
                                    val idx = MusicLyricsEngine.activeLineIndex(lyrics.syncedLines, playerState.positionMs).coerceAtLeast(0)
                                    val preview = lyrics.syncedLines.drop(idx).take(3).joinToString("\n") { it.text }
                                    Text(
                                        text = preview,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                lyrics?.hasPlainLyrics == true -> Text(
                                    text = lyrics.plainText.lines().take(3).joinToString("\n"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                else -> Text(
                                    text = lyrics?.error ?: "Tap to search LRCLIB lyrics for this song.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentState = playerState.sleepTimer,
            onSelectMinutes = {
                onSetSleepTimerMinutes(it)
                showSleepTimerDialog = false
            },
            onSelectEndOfTrack = {
                onSetSleepTimerEndOfTrack()
                showSleepTimerDialog = false
            },
            onCancelTimer = {
                onCancelSleepTimer()
                showSleepTimerDialog = false
            },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showQualityDialog) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = { Text("Audio Streaming Quality") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    playerState.availableQualities.forEach { tier ->
                        val selected = playerState.activeQualityTier == tier
                        Surface(
                            onClick = {
                                onSetQuality(tier)
                                showQualityDialog = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(tier, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                                if (selected) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) { Text("Close") }
            }
        )
    }

    if (showEqSpeedSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEqSpeedSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            EqualizerAndSpeedSheetContent(
                currentSpeed = playerState.playbackSpeed,
                dataSavingMode = playerState.dataSavingMode,
                equalizerState = equalizerState,
                onSelectSpeed = onSetPlaybackSpeed,
                onSetDataSavingMode = onSetDataSavingMode,
                onEqEnabledChange = onEqEnabledChange,
                onEqPresetSelected = onEqPresetSelected,
                onEqBandChange = onEqBandChange,
                onEqBassBoostChange = onEqBassBoostChange,
                onResetEqualizer = onResetEqualizer
            )
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            QueueManagerSheetContent(
                playerState = playerState,
                onPlayTrack = onPlayQueueIndex,
                onMoveItem = onMoveQueueItem,
                onRemoveItem = onRemoveQueueItem,
                onClearUpNext = onClearUpNext,
                onToggleAutoplay = onSetAutoplay,
                onShareQueue = { onShareQueue(playerState.queue) },
                onSaveQueueAsPlaylist = onSaveQueueAsPlaylist
            )
        }
    }
}

/**
 * Full-screen Beatly-inspired Synchronized Lyrics Panel.
 * Features: active line highlight, smooth auto-scroll, manual scroll detection + "Return to Sync",
 * S/M/L text size switcher, multilingual translation switcher, LRCLIB search bar, retry,
 * and honest Instrumental / Unavailable states.
 */
@Composable
fun SyncedLyricsPanel(
    track: VybesTrack,
    positionMs: Long,
    isPlaying: Boolean,
    lyrics: ResolvedMusicLyrics?,
    isLoading: Boolean,
    searchCandidates: List<LyricsSearchCandidate>,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onRetry: () -> Unit,
    onSearchLyrics: (String) -> Unit,
    onApplyCandidate: (LyricsSearchCandidate) -> Unit,
    onClose: () -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var autoSyncEnabled by remember { mutableStateOf(true) }
    var textSizeIndex by remember { mutableIntStateOf(1) } // 0 = S, 1 = M, 2 = L
    var selectedLanguage by remember(track.id) { mutableStateOf("Original") }
    var showSearchBox by remember { mutableStateOf(false) }
    var searchText by remember(track.id) { mutableStateOf("${MusicLyricsEngine.cleanTitle(track.title)} ${track.artistName}") }

    val syncedLines = lyrics?.syncedLines.orEmpty()
    val activeIdx = remember(syncedLines, positionMs) {
        MusicLyricsEngine.activeLineIndex(syncedLines, positionMs)
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && syncedLines.isNotEmpty()) {
            autoSyncEnabled = false
        }
    }

    LaunchedEffect(activeIdx, autoSyncEnabled) {
        if (autoSyncEnabled && activeIdx >= 0 && activeIdx < syncedLines.size) {
            runCatching { listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
        }
    }

    val fontSizeSp = when (textSizeIndex) {
        0 -> 17.sp
        2 -> 25.sp
        else -> 21.sp
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("synced_lyrics_panel")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artistName} • ${lyrics?.source?.label ?: "Lyrics"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { showSearchBox = !showSearchBox },
                modifier = Modifier.testTag("lyrics_search_toggle_btn")
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search lyrics")
            }
            IconButton(
                onClick = onRetry,
                modifier = Modifier.testTag("lyrics_retry_btn")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Retry lyrics")
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("lyrics_close_btn")
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close lyrics")
            }
        }

        // Controls row: Text size S/M/L + Languages + Play/Pause
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("S", "M", "L").forEachIndexed { idx, label ->
                FilterChip(
                    selected = textSizeIndex == idx,
                    onClick = { textSizeIndex = idx },
                    label = { Text(label) }
                )
            }
            Spacer(Modifier.weight(1f))
            if (!autoSyncEnabled && syncedLines.isNotEmpty()) {
                AssistChip(
                    onClick = {
                        autoSyncEnabled = true
                        if (activeIdx >= 0) {
                            scope.launch { listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
                        }
                    },
                    label = { Text("Return to Sync") },
                    leadingIcon = { Icon(Icons.Default.Sync, null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("lyrics_return_to_sync_btn")
                )
            }
            IconButton(onClick = onTogglePlayPause) {
                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "Play or pause")
            }
        }

        // Multilingual language switcher when translations exist
        val languages = lyrics?.availableLanguages.orEmpty()
        if (languages.size > 1) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                items(languages) { lang ->
                    FilterChip(
                        selected = selectedLanguage.equals(lang, ignoreCase = true),
                        onClick = { selectedLanguage = lang },
                        label = { Text(lang) },
                        leadingIcon = { Icon(Icons.Default.Translate, null, modifier = Modifier.size(14.dp)) }
                    )
                }
            }
        }

        // Manual LRCLIB Lyrics Search Bar
        AnimatedVisibility(visible = showSearchBox) {
            Column(modifier = Modifier.padding(bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        placeholder = { Text("Search LRCLIB lyrics...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("lyrics_search_input")
                    )
                    Button(onClick = { onSearchLyrics(searchText) }) {
                        Text("Find")
                    }
                }
                if (searchCandidates.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(searchCandidates) { cand ->
                            Surface(
                                onClick = {
                                    onApplyCandidate(cand)
                                    showSearchBox = false
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(cand.trackName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${cand.artistName} • ${if (cand.syncedLyrics.isNotBlank()) "Synced LRC" else "Plain"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Fetching verified lyrics...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                lyrics?.isInstrumental == true -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Instrumental Track", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Enjoy the music — no vocal lyrics.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                syncedLines.isNotEmpty() && selectedLanguage.equals("Original", ignoreCase = true) -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(syncedLines) { index, line ->
                            val isActive = index == activeIdx
                            val textColor by animateColorAsState(
                                targetValue = when {
                                    isActive -> MaterialTheme.colorScheme.onBackground
                                    index < activeIdx -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                                },
                                label = "lyricLineColor"
                            )
                            Text(
                                text = line.text,
                                fontSize = if (isActive) (fontSizeSp.value + 3f).sp else fontSizeSp,
                                lineHeight = (fontSizeSp.value + 10f).sp,
                                fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Medium,
                                color = textColor,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        autoSyncEnabled = true
                                        onSeekTo(line.timestampMs)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 6.dp)
                            )
                        }
                        val genius = lyrics?.geniusInsights
                        if (genius != null && genius.hasContent) {
                            item(key = "genius_insights_synced") {
                                Spacer(Modifier.height(12.dp))
                                GeniusInsightsCard(insights = genius)
                            }
                        }
                    }
                }
                lyrics?.hasPlainLyrics == true -> {
                    val body = lyrics.displayTextForLanguage(selectedLanguage)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 20.dp)
                    ) {
                        Text(
                            text = body,
                            fontSize = fontSizeSp,
                            lineHeight = (fontSizeSp.value + 10f).sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val genius = lyrics.geniusInsights
                        if (genius != null && genius.hasContent) {
                            Spacer(Modifier.height(20.dp))
                            GeniusInsightsCard(insights = genius)
                        }
                    }
                }
                else -> {
                    val genius = lyrics?.geniusInsights
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Lyrics, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (genius != null && genius.hasContent) "Song Story & Genius Lyrics" else "Lyrics Unavailable",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = lyrics?.error ?: "No synced LRCLIB lyrics found for this track yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onRetry) { Text("Retry") }
                            Button(onClick = { showSearchBox = true }) { Text("Search LRCLIB") }
                        }
                        if (genius != null && genius.hasContent) {
                            Spacer(Modifier.height(18.dp))
                            GeniusInsightsCard(insights = genius)
                        }
                    }
                }
            }
        }

        if (lyrics != null && lyrics.attribution.isNotBlank()) {
            Text(
                text = lyrics.attribution,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (lyrics != null && lyrics.copyright.isNotBlank()) {
            Text(
                text = "© ${lyrics.copyright}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun GeniusInsightsCard(insights: GeniusSongInsights) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("genius_insights_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Behind the Lyrics · Genius",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.primary
                )
                if (insights.releaseDate.isNotBlank()) {
                    Text(
                        text = insights.releaseDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }

            if (insights.description.isNotBlank()) {
                Text(
                    text = insights.description.take(420),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurface
                )
            }

            if (insights.writers.isNotEmpty() || insights.producers.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (insights.writers.isNotEmpty()) {
                        Text(
                            text = "Written by: ${insights.writers.take(5).joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                    if (insights.producers.isNotEmpty()) {
                        Text(
                            text = "Produced by: ${insights.producers.take(5).joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            if (insights.annotations.isNotEmpty()) {
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                insights.annotations.take(3).forEach { ann ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "“${ann.lyricFragment}”",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface
                        )
                        Text(
                            text = ann.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            if (insights.geniusPageUrl.isNotBlank()) {
                OutlinedButton(
                    onClick = { MediaUtils.openExternalUrl(context, insights.geniusPageUrl) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genius_open_lyrics_btn")
                ) {
                    Text("Open Full Lyrics on Genius", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun SleepTimerDialog(
    currentState: com.example.music.playback.SleepTimerState,
    onSelectMinutes: (Int) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    var customMinutesText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep Timer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (currentState.active) {
                    Text(
                        text = "Active: ${currentState.formattedRemaining}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                listOf(5, 10, 15, 30, 45, 60).chunked(3).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { mins ->
                            OutlinedButton(
                                onClick = { onSelectMinutes(mins) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                            ) {
                                Text("${mins}m")
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customMinutesText,
                        onValueChange = { input -> customMinutesText = input.filter { it.isDigit() }.take(3) },
                        label = { Text("Custom min (1-360)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("sleep_timer_custom_input")
                    )
                    Button(
                        onClick = {
                            val parsed = customMinutesText.toIntOrNull()
                            if (parsed != null && parsed in 1..360) {
                                onSelectMinutes(parsed)
                            }
                        },
                        enabled = (customMinutesText.toIntOrNull() ?: 0) in 1..360,
                        modifier = Modifier.testTag("sleep_timer_custom_set_btn")
                    ) {
                        Text("Set")
                    }
                }
                OutlinedButton(
                    onClick = onSelectEndOfTrack,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("End of current track")
                }
                if (currentState.active) {
                    TextButton(
                        onClick = onCancelTimer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Turn off timer", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
private fun EqualizerAndSpeedSheetContent(
    currentSpeed: Float,
    dataSavingMode: Boolean,
    equalizerState: EqualizerState,
    onSelectSpeed: (Float) -> Unit,
    onSetDataSavingMode: (Boolean) -> Unit,
    onEqEnabledChange: (Boolean) -> Unit,
    onEqPresetSelected: (EqualizerPreset) -> Unit,
    onEqBandChange: (Int, Int) -> Unit,
    onEqBassBoostChange: (Int) -> Unit,
    onResetEqualizer: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Playback Speed section
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Speed, null, tint = MaterialTheme.colorScheme.primary)
            Text("Playback Speed", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MusicPlayerController.PLAYBACK_SPEEDS) { spd ->
                FilterChip(
                    selected = kotlin.math.abs(currentSpeed - spd) < 0.01f,
                    onClick = { onSelectSpeed(spd) },
                    label = { Text("${spd}x") }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Data-Saving Mode toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Data-Saving Mode", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = "Caps audio streaming to Low (64 kbps) to reduce mobile data usage",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = dataSavingMode,
                onCheckedChange = onSetDataSavingMode,
                modifier = Modifier.testTag("music_data_saver_switch")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Hardware Equalizer section
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Equalizer, null, tint = MaterialTheme.colorScheme.primary)
                Text("Hardware Equalizer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onResetEqualizer,
                    modifier = Modifier.testTag("music_eq_reset_btn")
                ) {
                    Text("Reset")
                }
                Switch(checked = equalizerState.enabled, onCheckedChange = onEqEnabledChange)
            }
        }
        Text(
            text = equalizerState.hardwareStatusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EqualizerPreset.entries) { preset ->
                FilterChip(
                    selected = equalizerState.selectedPreset == preset,
                    onClick = { onEqPresetSelected(preset) },
                    label = { Text(preset.label) }
                )
            }
        }
        equalizerState.bandLabels.forEachIndexed { idx, label ->
            val level = equalizerState.bandLevelsMb.getOrElse(idx) { 0 }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, modifier = Modifier.width(58.dp), style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = level.toFloat(),
                    onValueChange = { onEqBandChange(idx, it.toInt()) },
                    valueRange = equalizerState.minBandLevelMb.toFloat()..equalizerState.maxBandLevelMb.toFloat(),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${level / 100}dB",
                    modifier = Modifier.width(46.dp),
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        if (equalizerState.bassBoostSupported || !equalizerState.hardwareAttached) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bass", modifier = Modifier.width(58.dp), style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = equalizerState.bassBoostStrength.toFloat(),
                    onValueChange = { onEqBassBoostChange(it.toInt()) },
                    valueRange = 0f..1000f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${equalizerState.bassBoostStrength / 10}%",
                    modifier = Modifier.width(46.dp),
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun QueueManagerSheetContent(
    playerState: MusicPlayerState,
    onPlayTrack: (VybesTrack) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearUpNext: () -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
    onShareQueue: () -> Unit,
    onSaveQueueAsPlaylist: (String) -> Unit
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("VYBES Queue Mix") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("queue_manager_sheet")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Play Queue (${playerState.queue.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row {
                if (playerState.queue.isNotEmpty()) {
                    TextButton(
                        onClick = { showSaveDialog = true },
                        modifier = Modifier.testTag("queue_save_playlist_btn")
                    ) { Text("Save") }
                }
                TextButton(onClick = onShareQueue) { Text("Share") }
                TextButton(onClick = onClearUpNext) { Text("Clear") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Autoplay Up Next", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("Automatically queue similar tracks when queue ends", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = playerState.autoplayEnabled, onCheckedChange = onToggleAutoplay)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (showSaveDialog) {
            AlertDialog(
                onDismissRequest = { showSaveDialog = false },
                title = { Text("Save Queue as Playlist") },
                text = {
                    OutlinedTextField(
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        label = { Text("Playlist Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("save_queue_playlist_name_input")
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (playlistName.isNotBlank()) {
                                onSaveQueueAsPlaylist(playlistName.trim())
                                showSaveDialog = false
                            }
                        },
                        modifier = Modifier.testTag("save_queue_playlist_confirm_btn")
                    ) { Text("Save Playlist") }
                },
                dismissButton = {
                    TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
                }
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(playerState.queue, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                val isCurrent = idx == playerState.currentIndex
                Surface(
                    onClick = { onPlayTrack(track) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MusicArtworkThumb(track.artworkUrl, track.title, 42.dp, 8.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = track.artistName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isCurrent) {
                            IconButton(onClick = { if (idx > 0) onMoveItem(idx, idx - 1) }) {
                                Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { if (idx < playerState.queue.lastIndex) onMoveItem(idx, idx + 1) }) {
                                Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onRemoveItem(idx) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove from queue", modifier = Modifier.size(18.dp))
                            }
                        } else {
                            Icon(Icons.Default.GraphicEq, contentDescription = "Now playing", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
