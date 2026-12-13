package com.example.music.playback

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.data.MediaUtils
import com.example.music.provider.StreamSecurityGuard
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Shared state bridge exposing the active ExoPlayer audioSessionId so
 * VybesEqualizerController binds Android hardware audio effects cleanly.
 */
object VybesMusicAudioBridge {
    private val _audioSessionId = MutableStateFlow(0)
    val audioSessionId: StateFlow<Int> = _audioSessionId.asStateFlow()

    internal fun publishSessionId(id: Int) {
        if (id > 0) _audioSessionId.value = id
    }
}

/**
 * Streaming HTTP & buffer configuration for VYBES Music full-length Media3 playback.
 */
data class MusicPlaybackConfig(
    val userAgent: String = "VybesMusicAndroid/4.0 (Media3)",
    val allowCrossProtocolRedirects: Boolean = true,
    val connectTimeoutMs: Int = 15_000,
    val readTimeoutMs: Int = 20_000,
    val minBufferMs: Int = 20_000,
    val maxBufferMs: Int = 60_000,
    val bufferForPlaybackMs: Int = 1_500,
    val bufferForPlaybackAfterRebufferMs: Int = 3_000
)

/**
 * Background Media3 MediaSessionService for VYBES Music (BeatlyPlaybackService-inspired).
 *
 * Provides:
 * - Background & lock-screen playback with Android media notification
 * - Bluetooth headset & wired media-button controls
 * - Automatic Android audio focus & incoming call interruption pause/resume
 * - Automatic headphone disconnect handling (`handleAudioBecomingNoisy = true`)
 * - HLS adaptive + HTTP Range (206) seeking + cross-protocol redirect support
 * - Strict URI allowlist blocking unsafe file/SSRF/unauthorized scraping URLs
 */
class VybesMusicPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = buildConfiguredExoPlayer(this)

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                VybesMusicAudioBridge.publishSessionId(audioSessionId)
            }
        })
        runCatching { VybesMusicAudioBridge.publishSessionId(player.audioSessionId) }
        exoPlayer = player

        val appCtx = applicationContext
        val callback = object : MediaSession.Callback {
            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                return Futures.immediateFuture(resolvePermittedMediaItems(appCtx, mediaItems))
            }
        }

        val builder = MediaSession.Builder(this, player)
            .setId("VybesMusicSession")
            .setCallback(callback)

        runCatching {
            val openAppIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                this,
                401,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.setSessionActivity(pendingIntent)
        }
        mediaSession = builder.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        try {
            super.onUpdateNotification(session, startInForegroundRequired)
        } catch (e: Throwable) {
            Log.w(TAG, "Skipped foreground notification start in restricted background state", e)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = exoPlayer
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VybesMusicService"
        const val EXTRA_IS_HLS = "vybes_is_hls"
        val DEFAULT_CONFIG = MusicPlaybackConfig()

        @OptIn(UnstableApi::class)
        internal fun buildConfiguredExoPlayer(context: Context): ExoPlayer {
            val config = DEFAULT_CONFIG
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

            val httpFactory = DefaultHttpDataSource.Factory()
                .setUserAgent(config.userAgent)
                .setAllowCrossProtocolRedirects(config.allowCrossProtocolRedirects)
                .setConnectTimeoutMs(config.connectTimeoutMs)
                .setReadTimeoutMs(config.readTimeoutMs)
                .setDefaultRequestProperties(mapOf("Accept" to "audio/*, application/vnd.apple.mpegurl, */*"))

            val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    config.minBufferMs,
                    config.maxBufferMs,
                    config.bufferForPlaybackMs,
                    config.bufferForPlaybackAfterRebufferMs
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            val wakeMode = if (ContextCompat.checkSelfPermission(context, Manifest.permission.WAKE_LOCK) == PackageManager.PERMISSION_GRANTED) {
                C.WAKE_MODE_NETWORK
            } else {
                C.WAKE_MODE_NONE
            }

            return ExoPlayer.Builder(context)
                .setMediaSourceFactory(mediaSourceFactory)
                .setLoadControl(loadControl)
                .setWakeMode(wakeMode)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .build()
        }

        /**
         * Media3 strips `MediaItem.localConfiguration` across MediaController -> MediaSession IPC.
         * Restores the URI from `requestMetadata.mediaUri`, enforces [isPermittedPlaybackUri], and
         * rebuilds the MediaItem with `setUri(uri)` so ExoPlayer receives a playable localConfiguration.
         */
        internal fun resolvePermittedMediaItems(
            context: Context,
            mediaItems: List<MediaItem>
        ): MutableList<MediaItem> {
            val allowed = mutableListOf<MediaItem>()
            for (item in mediaItems) {
                val uri = item.localConfiguration?.uri ?: item.requestMetadata.mediaUri ?: continue
                if (!isPermittedPlaybackUri(context, uri)) {
                    Log.w(TAG, "Blocked unpermitted playback URI scheme=${uri.scheme}")
                    continue
                }
                val isHls = item.requestMetadata.extras?.getBoolean(EXTRA_IS_HLS, false) == true ||
                    uri.toString().contains(".m3u8", ignoreCase = true)
                val rebuilt = item.buildUpon()
                    .setUri(uri)
                    .apply {
                        if (isHls) setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8)
                    }
                    .build()
                allowed.add(rebuilt)
            }
            return allowed
        }

        fun isPermittedPlaybackUri(context: Context, uri: Uri): Boolean {
            val scheme = uri.scheme?.lowercase() ?: return false
            return when (scheme) {
                "https" -> {
                    val raw = uri.toString()
                    MediaUtils.isSafeExternalUrl(raw) && !StreamSecurityGuard.isUnauthorizedScrapingHost(raw)
                }
                "content" -> MediaUtils.isSafeContentUri(uri.toString())
                "file" -> {
                    val path = uri.path ?: return false
                    runCatching {
                        val target = File(path).canonicalPath
                        val allowedDirs = listOf(
                            File(context.cacheDir, "vybes_originals").canonicalPath,
                            File(context.cacheDir, "vybes_originals_full").canonicalPath,
                            File(context.cacheDir, "vybes_audio_cache").canonicalPath,
                            File(context.filesDir, "vybes_offline_audio").canonicalPath
                        )
                        allowedDirs.any { dir -> target.startsWith("$dir${File.separator}") }
                    }.getOrDefault(false)
                }
                else -> false
            }
        }
    }
}
