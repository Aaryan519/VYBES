package com.example.music.playback

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.AuthorizedStudioAudioGenerator
import com.example.data.VybesEqualizerController
import com.example.data.model.VybesTrack
import com.example.music.provider.PlaybackMethod
import com.example.music.provider.StreamResolution
import com.example.music.provider.StreamSecurityGuard
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class MusicRepeatMode {
    OFF,
    ALL,
    ONE
}

data class SleepTimerState(
    val active: Boolean = false,
    val endOfTrack: Boolean = false,
    val remainingSeconds: Long = 0L
) {
    val formattedRemaining: String
        get() = when {
            !active -> "Off"
            endOfTrack -> "End of track"
            else -> {
                val mins = remainingSeconds / 60L
                val secs = remainingSeconds % 60L
                "%d:%02d".format(mins, secs)
            }
        }
}

data class PlaybackFailureRecord(
    val trackId: String,
    val trackTitle: String,
    val providerName: String,
    val errorReason: String,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

data class MusicPlaybackTelemetry(
    val playbackStarts: Int = 0,
    val lastStartupLatencyMs: Long = 0L,
    val avgStartupLatencyMs: Long = 0L,
    val bufferingCount: Int = 0,
    val failureCount: Int = 0,
    val recentFailures: List<PlaybackFailureRecord> = emptyList()
)

data class MusicPlayerState(
    val currentTrack: VybesTrack? = null,
    val queue: List<VybesTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: MusicRepeatMode = MusicRepeatMode.OFF,
    val autoplayEnabled: Boolean = true,
    val dataSavingMode: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1.0f,
    val playbackSpeed: Float = 1.0f,
    val activeQualityTier: String = "AUTO",
    val availableQualities: List<String> = listOf("AUTO", "LOW_64", "STANDARD_128", "HIGH_256", "ULTRA_320", "ORIGINAL"),
    val playbackMethod: PlaybackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
    val providerName: String = "",
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val networkInterrupted: Boolean = false,
    val isOfflinePlayback: Boolean = false,
    val statusNotice: String? = null,
    val telemetry: MusicPlaybackTelemetry = MusicPlaybackTelemetry()
)

/**
 * Beatly-inspired native Media3 Music Player Controller for VYBES Music.
 *
 * Features:
 * - Lazy MediaController binding (zero cold-start UI thread stall!)
 * - Full queue management: playTrack, playQueue, playNext, addToQueue, removeFromQueue, moveQueueItem, clearQueue
 * - Controls: play/pause, next, previous, seek, volume, repeat (OFF/ALL/ONE), shuffle
 * - Playback speed (0.5x – 2.0x) synced to ExoPlayer PlaybackParameters
 * - Sleep timer (minutes countdown + end-of-track stop + live countdown + cancel)
 * - Quality switching preserving exact playback position
 * - Hardware 5-band Equalizer integration via VybesEqualizerController
 * - Automatic offline local file priority + expired signed-URL refresh + backup mirror failover + network recovery
 * - Autoplay Up Next similar tracks when queue completes
 * - Background IO-threaded playback session persistence across app restarts
 */
class MusicPlayerController(
    private val context: Context?,
    private val scope: CoroutineScope,
    private val resolveStream: suspend (track: VybesTrack, quality: String, bypassCache: Boolean) -> StreamResolution,
    private val resolveOfflinePath: (trackId: String) -> String? = { null },
    private val onTrackSkipped: (String) -> Unit = {},
    private val onAutoplayRequested: (current: VybesTrack, playedIds: Set<String>) -> VybesTrack? = { _, _ -> null },
    private val onOfficialYouTubeHandoff: (VybesTrack, String) -> Unit = { _, _ -> }
) {
    private val _state = MutableStateFlow(MusicPlayerState())
    val state: StateFlow<MusicPlayerState> = _state.asStateFlow()

    val equalizer = VybesEqualizerController()

    private val prefs: SharedPreferences? by lazy {
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var fallbackExoPlayer: ExoPlayer? = null
    private var isConnectingController = false
    private var controllerConnectTimeoutJob: Job? = null
    private var pendingTrack: VybesTrack? = null
    private var pendingSeekMs: Long = 0L
    private var remainingMirrors: MutableList<String> = mutableListOf()
    private val refreshedIds = mutableSetOf<String>()
    private val sessionPlayedIds = mutableSetOf<String>()
    private var tickerJob: Job? = null
    private var prepareJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var sessionBridgeJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private fun activePlayer(): Player? {
        val ctrl = mediaController
        if (ctrl != null && ctrl.isConnected) return ctrl
        return fallbackExoPlayer
    }

    @Volatile private var prepareRequestedAtMs: Long = 0L
    private var totalStartupLatencyMs: Long = 0L

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update {
                it.copy(
                    isPlaying = isPlaying,
                    isBuffering = if (isPlaying) false else it.isBuffering,
                    networkInterrupted = if (isPlaying) false else it.networkInterrupted
                )
            }
            if (isPlaying) startTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _state.update {
                    it.copy(
                        isBuffering = true,
                        telemetry = it.telemetry.copy(bufferingCount = it.telemetry.bufferingCount + 1)
                    )
                }
                Player.STATE_READY -> {
                    val dur = activePlayer()?.duration?.takeIf { it > 0L } ?: _state.value.durationMs
                    val now = System.currentTimeMillis()
                    val startupMs = if (prepareRequestedAtMs > 0L) (now - prepareRequestedAtMs).coerceAtLeast(1L) else 0L
                    if (startupMs > 0L) {
                        prepareRequestedAtMs = 0L
                        totalStartupLatencyMs += startupMs
                    }
                    _state.update { cur ->
                        val starts = if (startupMs > 0L) cur.telemetry.playbackStarts + 1 else cur.telemetry.playbackStarts
                        val avg = if (starts > 0) totalStartupLatencyMs / starts else 0L
                        cur.copy(
                            isBuffering = false,
                            networkInterrupted = false,
                            durationMs = dur,
                            statusNotice = if (cur.statusNotice?.contains("Reconnecting") == true || cur.statusNotice?.contains("mirror") == true) null else cur.statusNotice,
                            telemetry = if (startupMs > 0L) cur.telemetry.copy(
                                playbackStarts = starts,
                                lastStartupLatencyMs = startupMs,
                                avgStartupLatencyMs = avg
                            ) else cur.telemetry
                        )
                    }
                }
                Player.STATE_ENDED -> onTrackCompleted()
                Player.STATE_IDLE -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val track = _state.value.currentTrack
            val resumeMs = (activePlayer()?.currentPosition?.takeIf { it > 0L } ?: _state.value.positionMs).coerceAtLeast(0L)
            if (track != null && remainingMirrors.isNotEmpty()) {
                val mirrorUrl = remainingMirrors.removeAt(0)
                _state.update { it.copy(isBuffering = true, statusNotice = "Switching to backup audio mirror...") }
                loadUriIntoController(track, Uri.parse(mirrorUrl), resumeMs, isHls = mirrorUrl.contains(".m3u8", true))
                return
            }
            if (track != null && track.id !in refreshedIds) {
                refreshedIds.add(track.id)
                _state.update { it.copy(isBuffering = true, statusNotice = "Refreshing expired stream URL...") }
                scope.launch {
                    val fresh = resolveStream(track, _state.value.activeQualityTier, true)
                    if (fresh.playable && fresh.primaryUrl.isNotBlank() && fresh.playbackMethod != PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF) {
                        remainingMirrors = fresh.fallbackUrls.toMutableList()
                        loadUriIntoController(track, Uri.parse(fresh.primaryUrl), resumeMs, fresh.playbackMethod == PlaybackMethod.HLS_ADAPTIVE)
                    } else {
                        markFailure(error)
                    }
                }
                return
            }
            markFailure(error)
        }
    }

    init {
        if (context != null) {
            val appCtx = context.applicationContext
            scope.launch(Dispatchers.Default) { registerNetworkRecovery(appCtx) }
            sessionBridgeJob = scope.launch {
                VybesMusicAudioBridge.audioSessionId.collect { id ->
                    if (id > 0) equalizer.attachToAudioSession(id)
                }
            }
        }
    }

    private fun markFailure(error: PlaybackException) {
        val isNet = error.errorCode in listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        )
        val reason = if (isNet) {
            "Network interrupted — playback will auto-resume when back online"
        } else {
            "Playback error (${error.errorCodeName})"
        }
        recordPlaybackFailure(_state.value.currentTrack, reason, isNet)
    }

    private fun recordPlaybackFailure(track: VybesTrack?, reason: String, isNetwork: Boolean) {
        val entry = PlaybackFailureRecord(
            trackId = track?.id.orEmpty(),
            trackTitle = track?.title.orEmpty().ifBlank { "Unknown Track" },
            providerName = track?.audioProvider.orEmpty().ifBlank { _state.value.providerName },
            errorReason = reason
        )
        _state.update { cur ->
            cur.copy(
                isPlaying = false,
                isBuffering = false,
                networkInterrupted = isNetwork,
                statusNotice = reason,
                telemetry = cur.telemetry.copy(
                    failureCount = cur.telemetry.failureCount + 1,
                    recentFailures = (listOf(entry) + cur.telemetry.recentFailures).take(25)
                )
            )
        }
    }

    private fun ensureControllerConnected(appContext: Context) {
        if (activePlayer() != null) return
        if (isConnectingController) return
        isConnectingController = true
        controllerConnectTimeoutJob?.cancel()
        controllerConnectTimeoutJob = scope.launch(Dispatchers.Main) {
            delay(3_000L)
            if (isConnectingController && activePlayer() == null) {
                Log.w(TAG, "MediaController connection timed out — switching to direct ExoPlayer fallback")
                isConnectingController = false
                activateFallbackPlayerAndFlush(appContext)
            }
        }
        runCatching {
            controllerFuture?.let { runCatching { MediaController.releaseFuture(it) } }
            val token = SessionToken(appContext, ComponentName(appContext, VybesMusicPlaybackService::class.java))
            val future = MediaController.Builder(appContext, token).buildAsync()
            controllerFuture = future
            future.addListener({
                controllerConnectTimeoutJob?.cancel()
                isConnectingController = false
                runCatching {
                    val ctrl = future.get()
                    val activeFallbackPos = fallbackExoPlayer?.let { fb ->
                        val shouldResume = fb.isPlaying || fb.playbackState == Player.STATE_BUFFERING
                        val pos = fb.currentPosition.coerceAtLeast(0L)
                        fb.removeListener(listener)
                        fb.release()
                        fallbackExoPlayer = null
                        if (shouldResume) pos else null
                    }
                    mediaController = ctrl
                    ctrl.addListener(listener)
                    ctrl.volume = _state.value.volume
                    ctrl.setPlaybackParameters(PlaybackParameters(_state.value.playbackSpeed))
                    val nextTrack = pendingTrack ?: if (activeFallbackPos != null) _state.value.currentTrack else null
                    val nextSeek = if (pendingTrack != null) pendingSeekMs else (activeFallbackPos ?: 0L)
                    pendingTrack = null
                    if (nextTrack != null) {
                        prepareAndPlay(nextTrack, nextSeek)
                    }
                }.onFailure { e ->
                    Log.w(TAG, "MediaController connection failed — using direct ExoPlayer fallback", e)
                    mediaController = null
                    activateFallbackPlayerAndFlush(appContext)
                }
            }, ContextCompat.getMainExecutor(appContext))
        }.onFailure { e ->
            Log.w(TAG, "MediaController builder failed — using direct ExoPlayer fallback", e)
            controllerConnectTimeoutJob?.cancel()
            isConnectingController = false
            activateFallbackPlayerAndFlush(appContext)
        }
    }

    @OptIn(UnstableApi::class)
    private fun activateFallbackPlayerAndFlush(appContext: Context) {
        runCatching {
            if (fallbackExoPlayer == null) {
                val player = VybesMusicPlaybackService.buildConfiguredExoPlayer(appContext)
                player.addListener(listener)
                player.volume = _state.value.volume
                player.setPlaybackParameters(PlaybackParameters(_state.value.playbackSpeed))
                runCatching { VybesMusicAudioBridge.publishSessionId(player.audioSessionId) }
                fallbackExoPlayer = player
            }
            pendingTrack?.let { next ->
                pendingTrack = null
                prepareAndPlay(next, pendingSeekMs)
            }
        }.onFailure { err ->
            Log.e(TAG, "Fallback ExoPlayer initialization failed", err)
            _state.update { it.copy(isBuffering = false, isPlaying = false, statusNotice = "Audio engine unavailable — tap Play to retry") }
        }
    }

    private fun registerNetworkRecovery(appContext: Context) {
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val cur = _state.value
                    if (cur.networkInterrupted && cur.currentTrack != null) {
                        scope.launch(Dispatchers.Main) {
                            _state.update { it.copy(statusNotice = "Network restored — resuming...", isBuffering = true) }
                            val player = activePlayer()
                            if (player != null) {
                                player.prepare()
                                player.seekTo(cur.positionMs)
                                player.play()
                            } else {
                                prepareAndPlay(cur.currentTrack, cur.positionMs)
                            }
                        }
                    }
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        }
    }

    fun playTrack(track: VybesTrack, queue: List<VybesTrack> = emptyList()) {
        val list = if (queue.isNotEmpty()) queue.distinctBy { it.id } else listOf(track)
        val idx = list.indexOfFirst { it.id == track.id }.let { if (it >= 0) it else 0 }
        val finalQueue = if (list.any { it.id == track.id }) list else listOf(track) + list
        startAt(finalQueue, idx)
    }

    fun playQueue(tracks: List<VybesTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val distinct = tracks.distinctBy { it.id }
        val ordered = if (shuffle) distinct.shuffled() else distinct
        _state.update { it.copy(shuffleEnabled = shuffle) }
        startAt(ordered, startIndex.coerceIn(0, ordered.lastIndex))
    }

    fun playNext(track: VybesTrack) {
        _state.update { cur ->
            val currentList = cur.queue.toMutableList()
            if (currentList.isEmpty()) {
                return@update cur.copy(queue = listOf(track))
            }
            val existingIdx = currentList.indexOfFirst { it.id == track.id }
            var curIdx = cur.currentIndex
            if (existingIdx >= 0 && existingIdx != curIdx) {
                currentList.removeAt(existingIdx)
                if (existingIdx < curIdx) curIdx--
            }
            val insertAt = (curIdx + 1).coerceIn(0, currentList.size)
            if (existingIdx != curIdx) {
                currentList.add(insertAt, track)
            }
            cur.copy(queue = currentList, currentIndex = curIdx)
        }
        persistSessionAsync()
    }

    fun addToQueue(track: VybesTrack) {
        _state.update { cur ->
            if (cur.queue.any { it.id == track.id }) cur
            else cur.copy(queue = cur.queue + track)
        }
        persistSessionAsync()
    }

    fun removeFromQueue(index: Int) {
        _state.update { cur ->
            if (index !in cur.queue.indices || index == cur.currentIndex) return@update cur
            val mutable = cur.queue.toMutableList()
            mutable.removeAt(index)
            val adjustedIdx = if (index < cur.currentIndex) cur.currentIndex - 1 else cur.currentIndex
            cur.copy(queue = mutable, currentIndex = adjustedIdx)
        }
        persistSessionAsync()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { cur ->
            if (fromIndex !in cur.queue.indices || toIndex !in cur.queue.indices || fromIndex == toIndex) return@update cur
            val mutable = cur.queue.toMutableList()
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            val activeId = cur.currentTrack?.id
            val newIdx = mutable.indexOfFirst { it.id == activeId }.let { if (it >= 0) it else cur.currentIndex }
            cur.copy(queue = mutable, currentIndex = newIdx)
        }
        persistSessionAsync()
    }

    fun clearUpNextQueue() {
        _state.update { cur ->
            val current = cur.currentTrack ?: return@update cur.copy(queue = emptyList(), currentIndex = -1)
            cur.copy(queue = listOf(current), currentIndex = 0)
        }
        persistSessionAsync()
    }

    fun togglePlayPause() {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        val player = activePlayer()
        if (player != null && player.mediaItemCount > 0) {
            if (player.isPlaying) player.pause() else player.play()
        } else if (context != null) {
            prepareAndPlay(track, cur.positionMs)
        } else {
            _state.update { it.copy(isPlaying = !it.isPlaying) }
        }
    }

    fun pause() {
        activePlayer()?.pause()
        _state.update { it.copy(isPlaying = false) }
    }

    fun seekTo(positionMs: Long) {
        val cur = _state.value
        val maxDur = cur.durationMs.coerceAtLeast(cur.currentTrack?.durationMs ?: 1L).coerceAtLeast(1L)
        val clamped = positionMs.coerceIn(0L, maxDur)
        runCatching {
            activePlayer()?.seekTo(clamped)
        }
        _state.update { it.copy(positionMs = clamped) }
        persistSessionAsync()
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        runCatching { activePlayer()?.volume = clamped }
        _state.update { it.copy(volume = clamped) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        runCatching {
            activePlayer()?.setPlaybackParameters(PlaybackParameters(clamped))
        }
        _state.update { it.copy(playbackSpeed = clamped) }
        persistSessionAsync()
    }

    fun setAudioQuality(qualityTier: String) {
        val normalized = qualityTier.uppercase().takeIf {
            it in setOf("AUTO", "LOW_64", "STANDARD_128", "HIGH_256", "ULTRA_320", "ORIGINAL")
        } ?: "AUTO"
        val cur = _state.value
        val effective = if (cur.dataSavingMode && normalized in setOf("HIGH_256", "ULTRA_320", "ORIGINAL")) {
            "LOW_64"
        } else normalized
        _state.update { it.copy(activeQualityTier = effective) }
        val activeTrack = cur.currentTrack
        if (activeTrack != null && cur.isPlaying) {
            val resumePos = activePlayer()?.currentPosition?.takeIf { it > 0L } ?: cur.positionMs
            prepareAndPlay(activeTrack, resumePos)
        }
        persistSessionAsync()
    }

    fun setDataSavingMode(enabled: Boolean) {
        val cur = _state.value
        val nextQuality = if (enabled) "LOW_64" else if (cur.activeQualityTier == "LOW_64") "AUTO" else cur.activeQualityTier
        _state.update {
            it.copy(
                dataSavingMode = enabled,
                activeQualityTier = nextQuality,
                statusNotice = if (enabled) "Data-saving mode enabled (64 kbps stream cap)" else null
            )
        }
        val activeTrack = cur.currentTrack
        if (activeTrack != null && cur.isPlaying && !cur.isOfflinePlayback) {
            val resumePos = activePlayer()?.currentPosition?.takeIf { it > 0L } ?: cur.positionMs
            prepareAndPlay(activeTrack, resumePos)
        }
        persistSessionAsync()
    }

    fun retryCurrentTrack() {
        val track = _state.value.currentTrack ?: return
        val resumeMs = _state.value.positionMs.coerceAtLeast(0L)
        refreshedIds.remove(track.id)
        prepareAndPlay(track, resumeMs)
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
        persistSessionAsync()
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            MusicRepeatMode.OFF -> MusicRepeatMode.ALL
            MusicRepeatMode.ALL -> MusicRepeatMode.ONE
            MusicRepeatMode.ONE -> MusicRepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = next) }
        persistSessionAsync()
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        _state.update { it.copy(autoplayEnabled = enabled) }
    }

    fun skipNext(userInitiated: Boolean = true) {
        val cur = _state.value
        if (cur.queue.isEmpty()) return
        if (userInitiated && cur.currentTrack != null && cur.durationMs > 0L && cur.positionMs < (cur.durationMs * 0.25).toLong()) {
            onTrackSkipped(cur.currentTrack.id)
        }
        val nextIdx = when {
            !userInitiated && cur.repeatMode == MusicRepeatMode.ONE -> cur.currentIndex.coerceAtLeast(0)
            cur.shuffleEnabled && cur.queue.size > 1 -> cur.queue.indices.filter { it != cur.currentIndex }.random()
            cur.currentIndex + 1 < cur.queue.size -> cur.currentIndex + 1
            cur.repeatMode == MusicRepeatMode.ALL -> 0
            else -> {
                if (!userInitiated && cur.autoplayEnabled && cur.currentTrack != null) {
                    val autoNext = onAutoplayRequested(cur.currentTrack, sessionPlayedIds.toSet())
                    if (autoNext != null) {
                        val updatedQueue = (cur.queue + autoNext).distinctBy { it.id }
                        val idx = updatedQueue.indexOfFirst { it.id == autoNext.id }.coerceAtLeast(0)
                        startAt(updatedQueue, idx)
                        return
                    }
                }
                _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                return
            }
        }
        startAt(cur.queue, nextIdx)
    }

    fun skipPrevious() {
        val cur = _state.value
        if (cur.queue.isEmpty()) return
        if (cur.positionMs > 3_500L) {
            seekTo(0L)
            return
        }
        val prevIdx = when {
            cur.currentIndex - 1 >= 0 -> cur.currentIndex - 1
            cur.repeatMode == MusicRepeatMode.ALL -> cur.queue.lastIndex
            else -> 0
        }
        startAt(cur.queue, prevIdx)
    }

    // --- SLEEP TIMER (Beatly SleepTimerDialog parity) ---

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            cancelSleepTimer()
            return
        }
        val totalSeconds = minutes.coerceIn(1, 240) * 60L
        _state.update {
            it.copy(
                sleepTimer = SleepTimerState(active = true, endOfTrack = false, remainingSeconds = totalSeconds),
                statusNotice = "Sleep timer set for $minutes min"
            )
        }
        sleepTimerJob = scope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > 0L) {
                delay(1_000L)
                remaining--
                _state.update { it.copy(sleepTimer = SleepTimerState(active = true, endOfTrack = false, remainingSeconds = remaining)) }
            }
            if (isActive) {
                pause()
                _state.update {
                    it.copy(
                        sleepTimer = SleepTimerState(),
                        statusNotice = "Sleep timer ended — playback paused"
                    )
                }
            }
        }
    }

    fun setSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        _state.update {
            it.copy(
                sleepTimer = SleepTimerState(active = true, endOfTrack = true, remainingSeconds = 0L),
                statusNotice = "Playback will pause at end of this track"
            )
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update { it.copy(sleepTimer = SleepTimerState()) }
    }

    private fun onTrackCompleted() {
        if (_state.value.sleepTimer.active && _state.value.sleepTimer.endOfTrack) {
            pause()
            _state.update {
                it.copy(
                    sleepTimer = SleepTimerState(),
                    statusNotice = "Sleep timer paused playback at end of track"
                )
            }
            return
        }
        skipNext(userInitiated = false)
    }

    private fun startAt(queue: List<VybesTrack>, index: Int) {
        val track = queue.getOrNull(index) ?: return
        sessionPlayedIds.add(track.id)
        refreshedIds.remove(track.id)
        _state.update {
            it.copy(
                currentTrack = track,
                queue = queue,
                currentIndex = index,
                isPlaying = true,
                isBuffering = context != null,
                positionMs = 0L,
                durationMs = track.durationMs.coerceAtLeast(0L),
                availableQualities = track.availableQualities.ifEmpty {
                    listOf("AUTO", "LOW_64", "STANDARD_128", "HIGH_256", "ULTRA_320", "ORIGINAL")
                },
                statusNotice = null
            )
        }
        persistSessionAsync()
        if (context != null) {
            prepareAndPlay(track, seekMs = 0L)
        }
    }

    private fun prepareAndPlay(track: VybesTrack, seekMs: Long) {
        val appCtx = context?.applicationContext ?: return
        if (activePlayer() == null) {
            ensureControllerConnected(appCtx)
        }
        prepareRequestedAtMs = System.currentTimeMillis()
        prepareJob?.cancel()
        prepareJob = scope.launch {
            // 1. Check verified offline local audio copy first
            val offlinePath = withContext(Dispatchers.IO) { resolveOfflinePath(track.id) }
            if (!offlinePath.isNullOrBlank() && File(offlinePath).exists()) {
                _state.update {
                    it.copy(
                        isOfflinePlayback = true,
                        playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                        providerName = "Offline Verified Storage",
                        statusNotice = "Playing from verified offline storage"
                    )
                }
                val player = activePlayer()
                if (player == null) {
                    pendingTrack = track
                    pendingSeekMs = seekMs
                    ensureControllerConnected(appCtx)
                } else {
                    loadUriIntoController(track, Uri.fromFile(File(offlinePath)), seekMs, isHls = false)
                }
                return@launch
            }

            // 2. Resolve authorized stream from multi-source provider engine
            val resolution = resolveStream(track, _state.value.activeQualityTier, false)
            _state.update {
                it.copy(
                    isOfflinePlayback = false,
                    playbackMethod = resolution.playbackMethod,
                    providerName = resolution.providerName,
                    statusNotice = resolution.notice
                )
            }
            if (resolution.playbackMethod == PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF && resolution.primaryUrl.isNotBlank()) {
                _state.update { it.copy(isPlaying = false, isBuffering = false) }
                onOfficialYouTubeHandoff(track, resolution.primaryUrl)
                return@launch
            }
            if (!resolution.playable || resolution.primaryUrl.isBlank()) {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        statusNotice = resolution.notice ?: "This track has no authorized playable stream."
                    )
                }
                return@launch
            }
            remainingMirrors = resolution.fallbackUrls.toMutableList()

            val mediaUri: Uri = if (resolution.playbackMethod == PlaybackMethod.STUDIO_ORIGINAL) {
                val origId = resolution.primaryUrl.removePrefix("vybes://original/")
                val wavFile = withContext(Dispatchers.IO) {
                    AuthorizedStudioAudioGenerator.ensureAudioFile(appCtx.cacheDir, origId)
                }
                Uri.fromFile(wavFile)
            } else {
                Uri.parse(resolution.primaryUrl)
            }

            val player = activePlayer()
            if (player == null) {
                pendingTrack = track
                pendingSeekMs = seekMs
                ensureControllerConnected(appCtx)
                return@launch
            }
            loadUriIntoController(
                track = track,
                uri = mediaUri,
                seekMs = seekMs,
                isHls = resolution.playbackMethod == PlaybackMethod.HLS_ADAPTIVE || resolution.primaryUrl.contains(".m3u8", true)
            )
        }
    }

    private fun loadUriIntoController(track: VybesTrack, uri: Uri, seekMs: Long, isHls: Boolean) {
        val player = activePlayer() ?: return
        val mediaItem = buildPlayableMediaItem(track = track, uri = uri, isHls = isHls)
        player.setMediaItem(mediaItem)
        player.volume = _state.value.volume
        player.setPlaybackParameters(PlaybackParameters(_state.value.playbackSpeed))
        player.prepare()
        if (seekMs > 0L) player.seekTo(seekMs)
        player.play()
        startTicker()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val player = activePlayer()
                if (player != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }
                    if (!player.isPlaying) break
                } else {
                    break
                }
                delay(400L)
            }
        }
    }

    fun persistSessionAsync() {
        val cur = _state.value
        val track = cur.currentTrack ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                prefs?.edit()
                    ?.putString(KEY_TRACK_ID, track.id)
                    ?.putString(KEY_QUEUE_IDS, cur.queue.take(80).joinToString(",") { it.id })
                    ?.putLong(KEY_POSITION_MS, cur.positionMs)
                    ?.putBoolean(KEY_SHUFFLE, cur.shuffleEnabled)
                    ?.putString(KEY_REPEAT, cur.repeatMode.name)
                    ?.putString(KEY_QUALITY, cur.activeQualityTier)
                    ?.putFloat(KEY_SPEED, cur.playbackSpeed)
                    ?.putBoolean(KEY_DATA_SAVER, cur.dataSavingMode)
                    ?.commit()
            }
        }
    }

    suspend fun restoreSessionFromDisk(catalog: List<VybesTrack>): Boolean = withContext(Dispatchers.IO) {
        if (_state.value.currentTrack != null) return@withContext false
        val p = prefs ?: return@withContext false
        val savedId = p.getString(KEY_TRACK_ID, null)?.trim().orEmpty()
        if (savedId.isBlank()) return@withContext false
        val byId = catalog.associateBy { it.id }
        val track = byId[savedId] ?: return@withContext false
        val qIds = p.getString(KEY_QUEUE_IDS, "").orEmpty().split(',').mapNotNull { byId[it.trim()] }
        val restoredQueue = qIds.ifEmpty { listOf(track) }
        val idx = restoredQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        val pos = p.getLong(KEY_POSITION_MS, 0L).coerceIn(0L, track.durationMs.coerceAtLeast(1L))
        val shuffle = p.getBoolean(KEY_SHUFFLE, false)
        val repeat = runCatching { MusicRepeatMode.valueOf(p.getString(KEY_REPEAT, "OFF").orEmpty()) }.getOrDefault(MusicRepeatMode.OFF)
        val quality = p.getString(KEY_QUALITY, "AUTO").orEmpty().ifBlank { "AUTO" }
        val speed = p.getFloat(KEY_SPEED, 1.0f).coerceIn(0.5f, 2.0f)
        val dataSaver = p.getBoolean(KEY_DATA_SAVER, false)

        _state.update {
            it.copy(
                currentTrack = track,
                queue = restoredQueue,
                currentIndex = idx,
                isPlaying = false,
                isBuffering = false,
                positionMs = pos,
                durationMs = track.durationMs,
                shuffleEnabled = shuffle,
                repeatMode = repeat,
                activeQualityTier = quality,
                playbackSpeed = speed,
                dataSavingMode = dataSaver
            )
        }
        true
    }

    fun stopAndClear() {
        tickerJob?.cancel()
        prepareJob?.cancel()
        sleepTimerJob?.cancel()
        controllerConnectTimeoutJob?.cancel()
        remainingMirrors.clear()
        runCatching { prefs?.edit()?.clear()?.apply() }
        activePlayer()?.stop()
        activePlayer()?.clearMediaItems()
        _state.value = MusicPlayerState()
    }

    fun release() {
        tickerJob?.cancel()
        prepareJob?.cancel()
        sleepTimerJob?.cancel()
        sessionBridgeJob?.cancel()
        controllerConnectTimeoutJob?.cancel()
        equalizer.release()
        context?.applicationContext?.let { appCtx ->
            networkCallback?.let { cb ->
                runCatching {
                    (appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.unregisterNetworkCallback(cb)
                }
            }
        }
        networkCallback = null
        mediaController?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        fallbackExoPlayer?.removeListener(listener)
        fallbackExoPlayer?.release()
        fallbackExoPlayer = null
    }

    internal fun simulateTrackEndForTest() {
        onTrackCompleted()
    }

    companion object {
        private const val TAG = "MusicPlayerController"
        private const val PREFS_NAME = "vybes_music_session_v4"
        private const val KEY_TRACK_ID = "track_id"
        private const val KEY_QUEUE_IDS = "queue_ids"
        private const val KEY_POSITION_MS = "pos_ms"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_REPEAT = "repeat"
        private const val KEY_QUALITY = "quality"
        private const val KEY_SPEED = "speed"
        private const val KEY_DATA_SAVER = "data_saver"

        val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

        /**
         * Builds a Media3 MediaItem carrying BOTH localConfiguration.uri (for direct ExoPlayer)
         * AND requestMetadata.mediaUri (required to survive MediaController -> MediaSessionService IPC).
         */
        internal fun buildPlayableMediaItem(track: VybesTrack, uri: Uri, isHls: Boolean): MediaItem {
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artistName)
                .setAlbumTitle(track.albumTitle.ifBlank { "VYBES Music" })
                .apply {
                    if (track.artworkUrl.startsWith("https://")) {
                        setArtworkUri(Uri.parse(track.artworkUrl))
                    }
                }
                .build()
            val reqExtras = Bundle().apply {
                putBoolean(VybesMusicPlaybackService.EXTRA_IS_HLS, isHls)
            }
            val requestMetadata = MediaItem.RequestMetadata.Builder()
                .setMediaUri(uri)
                .setExtras(reqExtras)
                .build()
            val itemBuilder = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(uri)
                .setMediaMetadata(metadata)
                .setRequestMetadata(requestMetadata)
            if (isHls) {
                itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            return itemBuilder.build()
        }
    }
}
