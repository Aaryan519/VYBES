package com.example.music.playback

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.VybesAudioQualityTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class AudioContainerFormat(
    val formatId: String,
    val mimeType: String,
    val lossless: Boolean
) {
    MP3("MP3", "audio/mpeg", false),
    WAV("WAV", "audio/wav", true),
    FLAC("FLAC", "audio/flac", true),
    AAC("AAC", "audio/aac", false),
    M4A("M4A", "audio/mp4", false),
    OGG_OPUS("OPUS/OGG", "audio/ogg", false),
    WMA("WMA", "audio/x-ms-wma", false)
}

data class AudioUploadValidationResult(
    val valid: Boolean,
    val detectedFormat: AudioContainerFormat? = null,
    val fileName: String = "",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val bitrateKbps: Int = 0,
    val sha256Checksum: String = "",
    val allowedQualities: List<String> = emptyList(),
    val hlsMasterPlaylist: String = "",
    val ffmpegCommandSpec: String = "",
    val extractedTitle: String = "",
    val extractedArtist: String = "",
    val errorReason: String? = null
)

/**
 * Audio Format Validation, Metadata Extraction, Non-Upscaling Quality Planner,
 * HLS Manifest Builder, and FFmpeg Transcoding Spec Pipeline.
 */
object AudioProcessingPipeline {

    const val MAX_AUDIO_UPLOAD_BYTES: Long = 100L * 1024L * 1024L // 100 MB cap

    fun detectFormatFromMagicBytes(header: ByteArray): AudioContainerFormat? {
        if (header.size < 4) return null
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF

        if (b0 == 0x66 && b1 == 0x4C && b2 == 0x61 && b3 == 0x43) return AudioContainerFormat.FLAC
        if (header.size >= 12 &&
            b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
            (header[8].toInt() and 0xFF) == 0x57 && (header[9].toInt() and 0xFF) == 0x41 &&
            (header[10].toInt() and 0xFF) == 0x56 && (header[11].toInt() and 0xFF) == 0x45
        ) return AudioContainerFormat.WAV
        if (b0 == 0x4F && b1 == 0x67 && b2 == 0x67 && b3 == 0x53) return AudioContainerFormat.OGG_OPUS
        if (header.size >= 12 &&
            (header[4].toInt() and 0xFF) == 0x66 && (header[5].toInt() and 0xFF) == 0x74 &&
            (header[6].toInt() and 0xFF) == 0x79 && (header[7].toInt() and 0xFF) == 0x70
        ) return AudioContainerFormat.M4A
        if (header.size >= 16 &&
            b0 == 0x30 && b1 == 0x26 && b2 == 0xB2 && b3 == 0x75 &&
            (header[4].toInt() and 0xFF) == 0x8E && (header[5].toInt() and 0xFF) == 0x66 &&
            (header[6].toInt() and 0xFF) == 0xCF && (header[7].toInt() and 0xFF) == 0x11
        ) return AudioContainerFormat.WMA
        if (b0 == 0x49 && b1 == 0x44 && b2 == 0x33) return AudioContainerFormat.MP3
        if (b0 == 0xFF && (b1 and 0xF6) == 0xF0) return AudioContainerFormat.AAC
        if (b0 == 0xFF && (b1 and 0xE0) == 0xE0 && (b1 and 0x06) != 0) return AudioContainerFormat.MP3
        return null
    }

    /**
     * Plans adaptive bitrate ladder strictly WITHOUT upscaling above source quality.
     */
    fun planQualityLadder(format: AudioContainerFormat, sourceBitrateKbps: Int): List<String> {
        val tiers = mutableListOf(VybesAudioQualityTier.AUTO.id)
        if (format.lossless || sourceBitrateKbps >= 320) {
            tiers.addAll(
                listOf(
                    VybesAudioQualityTier.LOW_64.id,
                    VybesAudioQualityTier.STANDARD_128.id,
                    VybesAudioQualityTier.HIGH_256.id,
                    VybesAudioQualityTier.ULTRA_320.id,
                    VybesAudioQualityTier.ORIGINAL.id
                )
            )
            return tiers.distinct()
        }
        val effective = sourceBitrateKbps.coerceAtLeast(64)
        tiers.add(VybesAudioQualityTier.LOW_64.id)
        if (effective >= 128) tiers.add(VybesAudioQualityTier.STANDARD_128.id)
        if (effective >= 256) tiers.add(VybesAudioQualityTier.HIGH_256.id)
        if (effective >= 320) tiers.add(VybesAudioQualityTier.ULTRA_320.id)
        tiers.add(VybesAudioQualityTier.ORIGINAL.id)
        return tiers.distinct()
    }

    fun generateHlsMasterPlaylist(trackId: String, variants: List<String>, cdnBase: String = ""): String {
        val safeId = trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "track" }
        val prefix = cdnBase.trimEnd('/')
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#EXT-X-VERSION:6")
        sb.appendLine("#EXT-X-INDEPENDENT-SEGMENTS")
        listOf(
            VybesAudioQualityTier.LOW_64.id to 64_000,
            VybesAudioQualityTier.STANDARD_128.id to 128_000,
            VybesAudioQualityTier.HIGH_256.id to 256_000,
            VybesAudioQualityTier.ULTRA_320.id to 320_000
        ).filter { it.first in variants }.forEach { (_, bps) ->
            val kbps = bps / 1000
            val path = if (prefix.isNotBlank()) "$prefix/$safeId/hls_${kbps}k/index.m3u8" else "hls_${kbps}k/index.m3u8"
            sb.appendLine("#EXT-X-STREAM-INF:BANDWIDTH=$bps,AVERAGE-BANDWIDTH=$bps,CODECS=\"mp4a.40.2\",NAME=\"${kbps}kbps\"")
            sb.appendLine(path)
        }
        return sb.toString().trimEnd()
    }

    fun buildFfmpegSpec(inputName: String, trackId: String, variants: List<String>): String {
        val safeIn = inputName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").ifBlank { "source.audio" }
        val safeId = trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "track" }
        val bitrates = listOfNotNull(
            64.takeIf { VybesAudioQualityTier.LOW_64.id in variants },
            128.takeIf { VybesAudioQualityTier.STANDARD_128.id in variants },
            256.takeIf { VybesAudioQualityTier.HIGH_256.id in variants },
            320.takeIf { VybesAudioQualityTier.ULTRA_320.id in variants }
        ).ifEmpty { listOf(128) }
        val outputs = bitrates.joinToString(" ") { kbps ->
            "-map 0:a:0 -c:a aac -b:a ${kbps}k -vn -hls_time 6 -hls_playlist_type vod " +
                "-hls_segment_filename out/$safeId/hls_${kbps}k/seg_%03d.ts out/$safeId/hls_${kbps}k/index.m3u8"
        }
        return "ffmpeg -y -i $safeIn -af loudnorm=I=-14:TP=-1.5:LRA=11 $outputs"
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun sha256FileHex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16_384)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun validateAudioBytes(
        bytes: ByteArray,
        fileName: String,
        declaredMime: String = "",
        reportedDurationMs: Long = 0L,
        reportedBitrateKbps: Int = 0,
        trackIdHint: String = "track"
    ): AudioUploadValidationResult {
        if (bytes.isEmpty()) return AudioUploadValidationResult(valid = false, errorReason = "Audio file is empty.")
        val size = bytes.size.toLong()
        if (size > MAX_AUDIO_UPLOAD_BYTES) {
            return AudioUploadValidationResult(valid = false, sizeBytes = size, errorReason = "File exceeds 100 MB audio upload limit.")
        }
        val detected = detectFormatFromMagicBytes(bytes)
            ?: return AudioUploadValidationResult(
                valid = false,
                sizeBytes = size,
                errorReason = "Unsupported or corrupted audio file signature. Supported: MP3, WAV, FLAC, AAC, M4A, OGG/Opus, WMA."
            )
        val cleanMime = declaredMime.trim().lowercase(Locale.US)
        if (cleanMime.isNotBlank() && !cleanMime.startsWith("audio/") && cleanMime != "application/ogg" && cleanMime != "application/octet-stream") {
            return AudioUploadValidationResult(valid = false, sizeBytes = size, errorReason = "Rejected non-audio MIME type ($cleanMime).")
        }
        val effBitrate = if (reportedBitrateKbps > 0) reportedBitrateKbps else if (detected.lossless) 1411 else 256
        val ladder = planQualityLadder(detected, effBitrate)
        return AudioUploadValidationResult(
            valid = true,
            detectedFormat = detected,
            fileName = fileName,
            sizeBytes = size,
            durationMs = reportedDurationMs.coerceAtLeast(0L),
            bitrateKbps = effBitrate,
            sha256Checksum = sha256Hex(bytes),
            allowedQualities = ladder,
            hlsMasterPlaylist = generateHlsMasterPlaylist(trackIdHint, ladder),
            ffmpegCommandSpec = buildFfmpegSpec(fileName, trackIdHint, ladder)
        )
    }

    suspend fun inspectLocalAudioUri(context: Context, uri: Uri, trackIdHint: String = "track"): AudioUploadValidationResult =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            var name = "audio_upload"
            var declaredSize = 0L
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getString(0)?.takeIf { it.isNotBlank() } ?: name
                        declaredSize = c.getLong(1)
                    }
                }
            }
            if (declaredSize > MAX_AUDIO_UPLOAD_BYTES) {
                return@withContext AudioUploadValidationResult(valid = false, fileName = name, sizeBytes = declaredSize, errorReason = "Audio file exceeds 100 MB limit.")
            }
            val header = ByteArray(64)
            var totalBytes = 0L
            val md = MessageDigest.getInstance("SHA-256")
            val opened = runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    val firstRead = input.read(header)
                    if (firstRead <= 0) return@use false
                    md.update(header, 0, firstRead)
                    totalBytes += firstRead
                    val buf = ByteArray(16_384)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        totalBytes += n
                        if (totalBytes > MAX_AUDIO_UPLOAD_BYTES) return@use false
                        md.update(buf, 0, n)
                    }
                    true
                } ?: false
            }.getOrDefault(false)
            if (!opened || totalBytes == 0L) {
                return@withContext AudioUploadValidationResult(valid = false, fileName = name, errorReason = "Unable to read audio file or file exceeds 100 MB.")
            }
            val detected = detectFormatFromMagicBytes(header)
                ?: return@withContext AudioUploadValidationResult(valid = false, fileName = name, sizeBytes = totalBytes, errorReason = "Invalid or unsupported audio magic-byte header.")

            var durationMs = 0L
            var bitrateKbps = 0
            var title = ""
            var artist = ""
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                bitrateKbps = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0) / 1000
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
            }
            runCatching { retriever.release() }

            val effBitrate = if (bitrateKbps > 0) bitrateKbps else if (detected.lossless) 1411 else 256
            val ladder = planQualityLadder(detected, effBitrate)
            val sha = md.digest().joinToString("") { "%02x".format(it) }
            AudioUploadValidationResult(
                valid = true,
                detectedFormat = detected,
                fileName = name,
                sizeBytes = totalBytes,
                durationMs = durationMs,
                bitrateKbps = effBitrate,
                sha256Checksum = sha,
                allowedQualities = ladder,
                hlsMasterPlaylist = generateHlsMasterPlaylist(trackIdHint, ladder),
                ffmpegCommandSpec = buildFfmpegSpec(name, trackIdHint, ladder),
                extractedTitle = title,
                extractedArtist = artist
            )
        }
}
