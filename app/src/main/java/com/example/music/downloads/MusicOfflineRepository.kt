package com.example.music.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.AuthorizedStudioAudioGenerator
import com.example.data.MediaUtils
import com.example.data.model.OfflineStorageSummary
import com.example.data.model.VybesTrack
import com.example.music.playback.AudioProcessingPipeline
import com.example.music.provider.StreamSecurityGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

enum class DownloadStatus(val label: String) {
    IDLE("Not Downloaded"),
    QUEUED("Queued"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Downloaded"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    BLOCKED_UNLICENSED("Download Restricted")
}

data class DownloadTaskState(
    val trackId: String,
    val title: String,
    val artistName: String,
    val albumTitle: String = "",
    val artworkUrl: String = "",
    val durationMs: Long = 0L,
    val status: DownloadStatus = DownloadStatus.IDLE,
    val progressPercent: Int = 0,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val qualityTier: String = "HIGH_256",
    val localFilePath: String = "",
    val sha256Checksum: String = "",
    val licenseType: String = "",
    val errorMessage: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

data class OfflineDownloadSettings(
    val autoDownloadLiked: Boolean = false,
    val wifiOnly: Boolean = true,
    val downloadQuality: String = "HIGH_256"
)

data class DownloadEligibility(
    val allowed: Boolean,
    val reason: String
)

/**
 * Beatly-inspired Offline Downloads Repository for VYBES Music.
 *
 * Security & Licensing Guarantees:
 * - Strictly blocks downloads unless `track.downloadAllowed && track.rightsVerified && !track.takedownActive && !track.isPreviewOnly()`
 * - Strictly blocks YouTube / unauthorized extraction / non-HTTPS URLs
 * - Stores files strictly in app-private storage (`filesDir/vybes_offline_audio`) — zero broad storage permissions
 * - Supports pause, HTTP `Range` resume, cancel, delete, clear all, SHA-256 verification, Wi-Fi-only guard, and stale `.part` cleanup.
 */
class MusicOfflineRepository(
    private val context: Context?,
    private val scope: CoroutineScope,
    private val rootDirOverride: File? = null
) {
    private val _downloads = MutableStateFlow<Map<String, DownloadTaskState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadTaskState>> = _downloads.asStateFlow()

    private val _settings = MutableStateFlow(OfflineDownloadSettings())
    val settings: StateFlow<OfflineDownloadSettings> = _settings.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedTrackIds = ConcurrentHashMap.newKeySet<String>()

    private fun audioStorageDir(): File? {
        val base = rootDirOverride ?: context?.filesDir ?: return null
        return File(base, OFFLINE_DIR_NAME).apply { mkdirs() }
    }

    private fun indexFile(): File? = audioStorageDir()?.let { File(it, INDEX_FILE_NAME) }

    fun canDownload(track: VybesTrack): DownloadEligibility {
        if (track.takedownActive) {
            return DownloadEligibility(false, "Track is unavailable due to an active rights takedown.")
        }
        if (track.audioProvider == "YOUTUBE_OFFICIAL_API" || track.id.startsWith("yt_track_")) {
            return DownloadEligibility(false, "YouTube tracks cannot be downloaded offline under YouTube Terms of Service.")
        }
        if (track.isPreviewOnly()) {
            return DownloadEligibility(false, "Preview-only clips are not eligible for offline download.")
        }
        if (!track.downloadAllowed || !track.rightsVerified) {
            return DownloadEligibility(false, "This track's license permits streaming only (offline download disabled).")
        }
        val streamUrl = track.primaryStreamUrl()
        val check = StreamSecurityGuard.validateStreamUrl(streamUrl)
        if (!check.valid) {
            return DownloadEligibility(false, check.reason ?: "Blocked invalid stream URL for download.")
        }
        return DownloadEligibility(true, "Licensed for offline listening")
    }

    suspend fun loadInitialIndex() = withContext(Dispatchers.IO) {
        val idx = indexFile() ?: return@withContext
        if (!idx.exists()) return@withContext
        runCatching {
            val root = JSONObject(idx.readText())
            root.optJSONObject("settings")?.let { s ->
                _settings.value = OfflineDownloadSettings(
                    autoDownloadLiked = s.optBoolean("autoDownloadLiked", false),
                    wifiOnly = s.optBoolean("wifiOnly", true),
                    downloadQuality = s.optString("downloadQuality", "HIGH_256").ifBlank { "HIGH_256" }
                )
            }
            val arr = root.optJSONArray("items") ?: JSONArray()
            val loaded = LinkedHashMap<String, DownloadTaskState>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val trackId = o.optString("trackId")
                if (trackId.isBlank()) continue
                val status = runCatching { DownloadStatus.valueOf(o.optString("status", "IDLE")) }
                    .getOrDefault(DownloadStatus.IDLE)
                val localPath = o.optString("localFilePath")
                val resolvedStatus = when {
                    status == DownloadStatus.COMPLETED && (localPath.isBlank() || !File(localPath).exists()) -> DownloadStatus.FAILED
                    status == DownloadStatus.DOWNLOADING || status == DownloadStatus.QUEUED -> DownloadStatus.PAUSED
                    else -> status
                }
                loaded[trackId] = DownloadTaskState(
                    trackId = trackId,
                    title = o.optString("title"),
                    artistName = o.optString("artistName"),
                    albumTitle = o.optString("albumTitle"),
                    artworkUrl = o.optString("artworkUrl"),
                    durationMs = o.optLong("durationMs", 0L),
                    status = resolvedStatus,
                    progressPercent = o.optInt("progressPercent", 0),
                    bytesDownloaded = o.optLong("bytesDownloaded", 0L),
                    totalBytes = o.optLong("totalBytes", 0L),
                    qualityTier = o.optString("qualityTier", "HIGH_256"),
                    localFilePath = localPath,
                    sha256Checksum = o.optString("sha256Checksum"),
                    licenseType = o.optString("licenseType"),
                    errorMessage = o.optString("errorMessage").takeIf { it.isNotBlank() },
                    updatedAtEpochMs = o.optLong("updatedAtEpochMs", System.currentTimeMillis())
                )
            }
            _downloads.value = loaded
        }
    }

    suspend fun cleanupStaleTempFiles(): Int = withContext(Dispatchers.IO) {
        val dir = audioStorageDir() ?: return@withContext 0
        val pausedOrActiveNames = _downloads.value.values
            .filter { it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.DOWNLOADING }
            .map { "${safeFileBaseName(it.trackId)}.part" }
            .toSet()
        var removed = 0
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part") && file.name !in pausedOrActiveNames) {
                if (file.delete()) removed++
            }
        }
        removed
    }

    fun updateSettings(newSettings: OfflineDownloadSettings) {
        _settings.value = newSettings
        scope.launch(Dispatchers.IO) { persistIndex() }
    }

    fun isOnUnmeteredWifi(): Boolean {
        val ctx = context ?: return true
        return runCatching {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@runCatching true
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }.getOrDefault(true)
    }

    fun startDownload(
        track: VybesTrack,
        resolvedUrl: String = track.resolvedStreamUrlForQuality(_settings.value.downloadQuality),
        qualityTier: String = _settings.value.downloadQuality
    ): DownloadEligibility {
        val eligibility = canDownload(track)
        if (!eligibility.allowed) {
            upsertTask(
                DownloadTaskState(
                    trackId = track.id,
                    title = track.title,
                    artistName = track.artistName,
                    albumTitle = track.albumTitle,
                    artworkUrl = track.artworkUrl,
                    durationMs = track.durationMs,
                    status = DownloadStatus.BLOCKED_UNLICENSED,
                    qualityTier = qualityTier,
                    licenseType = track.licenseType,
                    errorMessage = eligibility.reason
                )
            )
            return eligibility
        }

        if (_settings.value.wifiOnly && !track.isOriginalCatalogTrack() && !isOnUnmeteredWifi()) {
            val msg = "Paused — Wi-Fi-only downloads enabled in settings."
            upsertTask(
                DownloadTaskState(
                    trackId = track.id,
                    title = track.title,
                    artistName = track.artistName,
                    albumTitle = track.albumTitle,
                    artworkUrl = track.artworkUrl,
                    durationMs = track.durationMs,
                    status = DownloadStatus.PAUSED,
                    qualityTier = qualityTier,
                    licenseType = track.licenseType,
                    errorMessage = msg
                )
            )
            return DownloadEligibility(false, msg)
        }

        val urlToFetch = resolvedUrl.ifBlank { track.primaryStreamUrl() }
        val urlCheck = StreamSecurityGuard.validateStreamUrl(urlToFetch)
        if (!urlCheck.valid) {
            return DownloadEligibility(false, urlCheck.reason ?: "Blocked invalid download URL")
        }

        pausedTrackIds.remove(track.id)
        activeJobs[track.id]?.cancel()
        val existingBytes = tempFileFor(track.id)?.takeIf { it.exists() }?.length() ?: 0L

        upsertTask(
            DownloadTaskState(
                trackId = track.id,
                title = track.title,
                artistName = track.artistName,
                albumTitle = track.albumTitle,
                artworkUrl = track.artworkUrl,
                durationMs = track.durationMs,
                status = DownloadStatus.QUEUED,
                bytesDownloaded = existingBytes,
                qualityTier = qualityTier,
                licenseType = track.licenseType
            )
        )

        val job = scope.launch(Dispatchers.IO) {
            executeDownload(track, urlToFetch, qualityTier)
        }
        activeJobs[track.id] = job
        return eligibility
    }

    fun pauseDownload(trackId: String) {
        pausedTrackIds.add(trackId)
        activeJobs.remove(trackId)?.cancel()
        val existing = _downloads.value[trackId] ?: return
        if (existing.status == DownloadStatus.DOWNLOADING || existing.status == DownloadStatus.QUEUED) {
            upsertTask(existing.copy(status = DownloadStatus.PAUSED, errorMessage = null, updatedAtEpochMs = System.currentTimeMillis()))
            scope.launch(Dispatchers.IO) { persistIndex() }
        }
    }

    fun resumeDownload(track: VybesTrack, resolvedUrl: String = track.primaryStreamUrl()): DownloadEligibility {
        pausedTrackIds.remove(track.id)
        return startDownload(track, resolvedUrl, _downloads.value[track.id]?.qualityTier ?: _settings.value.downloadQuality)
    }

    fun cancelDownload(trackId: String) {
        pausedTrackIds.remove(trackId)
        activeJobs.remove(trackId)?.cancel()
        scope.launch(Dispatchers.IO) {
            tempFileFor(trackId)?.delete()
            finalFileFor(trackId)?.delete()
            _downloads.update { it - trackId }
            persistIndex()
        }
    }

    fun removeDownload(trackId: String) {
        cancelDownload(trackId)
    }

    fun clearAllDownloads() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        pausedTrackIds.clear()
        _downloads.value = emptyMap()
        scope.launch(Dispatchers.IO) {
            audioStorageDir()?.listFiles()?.forEach { file ->
                if (file.name != INDEX_FILE_NAME) file.delete()
            }
            persistIndex()
        }
    }

    suspend fun verifyOfflineIntegrity(trackId: String): Boolean = withContext(Dispatchers.IO) {
        val entry = _downloads.value[trackId] ?: return@withContext false
        if (entry.status != DownloadStatus.COMPLETED || entry.localFilePath.isBlank()) return@withContext false
        val file = File(entry.localFilePath)
        if (!file.exists() || file.length() <= 0L) return@withContext false
        if (entry.sha256Checksum.isBlank()) return@withContext true
        val actual = AudioProcessingPipeline.sha256FileHex(file)
        actual.equals(entry.sha256Checksum, ignoreCase = true)
    }

    fun resolvePlayableLocalFile(trackId: String): String? {
        val entry = _downloads.value[trackId] ?: return null
        if (entry.status != DownloadStatus.COMPLETED || entry.localFilePath.isBlank()) return null
        val file = File(entry.localFilePath)
        return if (file.exists() && file.length() > 0L) file.absolutePath else null
    }

    fun getStorageSummary(): OfflineStorageSummary {
        val all = _downloads.value.values
        val completed = all.filter { it.status == DownloadStatus.COMPLETED }
        val paused = all.count { it.status == DownloadStatus.PAUSED }
        val bytes = completed.sumOf { task ->
            val f = task.localFilePath.takeIf { it.isNotBlank() }?.let(::File)
            if (f != null && f.exists()) f.length() else task.totalBytes.coerceAtLeast(task.bytesDownloaded)
        }
        return OfflineStorageSummary(
            downloadedTrackCount = completed.size,
            totalBytesUsed = bytes,
            verifiedTrackCount = completed.count { it.sha256Checksum.isNotBlank() },
            pausedTrackCount = paused
        )
    }

    private suspend fun executeDownload(track: VybesTrack, streamUrl: String, qualityTier: String) {
        val dir = audioStorageDir()
        if (dir == null) {
            upsertTask(
                (_downloads.value[track.id] ?: DownloadTaskState(track.id, track.title, track.artistName))
                    .copy(status = DownloadStatus.FAILED, errorMessage = "Offline storage directory unavailable")
            )
            return
        }
        val partFile = tempFileFor(track.id) ?: return
        val destFile = finalFileFor(track.id) ?: return

        try {
            // Case 1: VYBES Studio Original track (materialize studio WAV cleanly into offline storage)
            if (streamUrl.startsWith("vybes://original/") && context != null) {
                val origId = streamUrl.removePrefix("vybes://original/")
                upsertTask(
                    (_downloads.value[track.id] ?: DownloadTaskState(track.id, track.title, track.artistName))
                        .copy(status = DownloadStatus.DOWNLOADING, progressPercent = 25)
                )
                val sourceWav = AuthorizedStudioAudioGenerator.ensureAudioFile(context.applicationContext.cacheDir, origId)
                sourceWav.copyTo(destFile, overwrite = true)
                val hash = AudioProcessingPipeline.sha256FileHex(destFile)
                val size = destFile.length()
                upsertTask(
                    DownloadTaskState(
                        trackId = track.id,
                        title = track.title,
                        artistName = track.artistName,
                        albumTitle = track.albumTitle,
                        artworkUrl = track.artworkUrl,
                        durationMs = track.durationMs,
                        status = DownloadStatus.COMPLETED,
                        progressPercent = 100,
                        bytesDownloaded = size,
                        totalBytes = size,
                        qualityTier = qualityTier,
                        localFilePath = destFile.absolutePath,
                        sha256Checksum = hash,
                        licenseType = track.licenseType
                    )
                )
                persistIndex()
                return
            }

            // Case 2: Authorized HTTPS audio download with HTTP Range resume support
            val resumeOffset = if (partFile.exists()) partFile.length() else 0L
            val headers = buildMap {
                put("User-Agent", "VybesMusicAndroid/4.0 (OfflineDownload)")
                if (resumeOffset > 0L) put("Range", "bytes=$resumeOffset-")
            }
            val conn = MediaUtils.openSafeHttpsConnection(
                initialUrl = streamUrl,
                connectTimeoutMs = 10_000,
                readTimeoutMs = 20_000,
                headers = headers
            ) ?: throw IllegalStateException("Unable to open secure HTTPS connection")

            try {
                val code = conn.responseCode
                if (code !in listOf(200, 206)) {
                    throw IllegalStateException("Server returned HTTP $code")
                }
                val isResumed = code == 206 && resumeOffset > 0L
                val startBytes = if (isResumed) resumeOffset else 0L
                val contentLength = conn.contentLengthLong
                val totalBytes = if (contentLength > 0L) startBytes + contentLength else 0L
                if (totalBytes > MAX_SINGLE_DOWNLOAD_BYTES) {
                    throw IllegalStateException("Audio file exceeds 120 MB safety limit")
                }

                var downloaded = startBytes
                var lastEmitMs = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(partFile, isResumed).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (track.id in pausedTrackIds) {
                                upsertTask(
                                    (_downloads.value[track.id] ?: DownloadTaskState(track.id, track.title, track.artistName)).copy(
                                        status = DownloadStatus.PAUSED,
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalBytes,
                                        progressPercent = computePercent(downloaded, totalBytes)
                                    )
                                )
                                persistIndex()
                                return
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (downloaded > MAX_SINGLE_DOWNLOAD_BYTES) {
                                throw IllegalStateException("Audio file exceeded 120 MB safety limit")
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 200L) {
                                lastEmitMs = now
                                upsertTask(
                                    DownloadTaskState(
                                        trackId = track.id,
                                        title = track.title,
                                        artistName = track.artistName,
                                        albumTitle = track.albumTitle,
                                        artworkUrl = track.artworkUrl,
                                        durationMs = track.durationMs,
                                        status = DownloadStatus.DOWNLOADING,
                                        progressPercent = computePercent(downloaded, totalBytes),
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalBytes,
                                        qualityTier = qualityTier,
                                        licenseType = track.licenseType,
                                        updatedAtEpochMs = now
                                    )
                                )
                            }
                        }
                    }
                }

                if (destFile.exists()) destFile.delete()
                if (!partFile.renameTo(destFile)) {
                    partFile.copyTo(destFile, overwrite = true)
                    partFile.delete()
                }
                val checksum = AudioProcessingPipeline.sha256FileHex(destFile)
                val finalSize = destFile.length()
                upsertTask(
                    DownloadTaskState(
                        trackId = track.id,
                        title = track.title,
                        artistName = track.artistName,
                        albumTitle = track.albumTitle,
                        artworkUrl = track.artworkUrl,
                        durationMs = track.durationMs,
                        status = DownloadStatus.COMPLETED,
                        progressPercent = 100,
                        bytesDownloaded = finalSize,
                        totalBytes = finalSize,
                        qualityTier = qualityTier,
                        localFilePath = destFile.absolutePath,
                        sha256Checksum = checksum,
                        licenseType = track.licenseType
                    )
                )
                persistIndex()
            } finally {
                conn.disconnect()
            }
        } catch (ce: CancellationException) {
            if (track.id !in pausedTrackIds) {
                throw ce
            }
        } catch (e: Exception) {
            upsertTask(
                (_downloads.value[track.id] ?: DownloadTaskState(track.id, track.title, track.artistName)).copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = e.message ?: "Download failed",
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            )
            persistIndex()
        } finally {
            activeJobs.remove(track.id)
        }
    }

    /**
     * Test/JVM helper to register a verified completed local file into the offline index.
     */
    internal suspend fun recordCompletedLocalFileForTest(track: VybesTrack, audioBytes: ByteArray): DownloadTaskState =
        withContext(Dispatchers.IO) {
            val dest = finalFileFor(track.id) ?: throw IllegalStateException("No storage dir")
            dest.writeBytes(audioBytes)
            val hash = AudioProcessingPipeline.sha256FileHex(dest)
            val task = DownloadTaskState(
                trackId = track.id,
                title = track.title,
                artistName = track.artistName,
                albumTitle = track.albumTitle,
                artworkUrl = track.artworkUrl,
                durationMs = track.durationMs,
                status = DownloadStatus.COMPLETED,
                progressPercent = 100,
                bytesDownloaded = dest.length(),
                totalBytes = dest.length(),
                qualityTier = _settings.value.downloadQuality,
                localFilePath = dest.absolutePath,
                sha256Checksum = hash,
                licenseType = track.licenseType
            )
            upsertTask(task)
            persistIndex()
            task
        }

    private fun upsertTask(task: DownloadTaskState) {
        _downloads.update { it + (task.trackId to task) }
    }

    private fun computePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return if (downloaded > 0L) 50 else 0
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
    }

    private fun safeFileBaseName(trackId: String): String =
        trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80).ifBlank { "track" }

    private fun tempFileFor(trackId: String): File? =
        audioStorageDir()?.let { File(it, "${safeFileBaseName(trackId)}.part") }

    private fun finalFileFor(trackId: String): File? =
        audioStorageDir()?.let { File(it, "${safeFileBaseName(trackId)}.audio") }

    fun safeFileForTrack(trackId: String): File {
        val dir = audioStorageDir() ?: File(System.getProperty("java.io.tmpdir"), "vybes_offline_audio").apply { mkdirs() }
        val target = File(dir, "${safeFileBaseName(trackId)}.audio")
        val baseCanonical = dir.canonicalPath.trimEnd(File.separatorChar) + File.separator
        require(target.canonicalPath.startsWith(baseCanonical)) { "Path escapes offline audio directory" }
        return target
    }

    private fun persistIndex() {
        val idx = indexFile() ?: return
        runCatching {
            val root = JSONObject().apply {
                put("settings", JSONObject().apply {
                    put("autoDownloadLiked", _settings.value.autoDownloadLiked)
                    put("wifiOnly", _settings.value.wifiOnly)
                    put("downloadQuality", _settings.value.downloadQuality)
                })
                put("items", JSONArray().apply {
                    _downloads.value.values.forEach { t ->
                        put(JSONObject().apply {
                            put("trackId", t.trackId)
                            put("title", t.title)
                            put("artistName", t.artistName)
                            put("albumTitle", t.albumTitle)
                            put("artworkUrl", t.artworkUrl)
                            put("durationMs", t.durationMs)
                            put("status", t.status.name)
                            put("progressPercent", t.progressPercent)
                            put("bytesDownloaded", t.bytesDownloaded)
                            put("totalBytes", t.totalBytes)
                            put("qualityTier", t.qualityTier)
                            put("localFilePath", t.localFilePath)
                            put("sha256Checksum", t.sha256Checksum)
                            put("licenseType", t.licenseType)
                            put("errorMessage", t.errorMessage.orEmpty())
                            put("updatedAtEpochMs", t.updatedAtEpochMs)
                        })
                    }
                })
            }
            val tmp = File(idx.parentFile, "$INDEX_FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(idx)) {
                tmp.copyTo(idx, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val OFFLINE_DIR_NAME = "vybes_offline_audio"
        private const val INDEX_FILE_NAME = "offline_downloads_index.json"
        private const val MAX_SINGLE_DOWNLOAD_BYTES = 120L * 1024L * 1024L
    }
}
