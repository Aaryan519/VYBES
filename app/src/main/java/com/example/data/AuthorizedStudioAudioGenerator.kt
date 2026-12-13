package com.example.data

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Generates genuine full-length (2m, 3m, 4m, 5m, 10m+), royalty-free 16-bit stereo PCM WAV audio
 * for the authorized VYBES Originals catalog and automated full-length playback test suites.
 *
 * Uses multi-section musical arrangement (Intro -> Verse 1 -> Chorus -> Verse 2 -> Bridge ->
 * Final Chorus -> Outro) streamed directly to disk so even 10-minute (600s) compositions
 * generate quickly with minimal heap overhead and exact RIFF/WAVE duration headers.
 */
object AuthorizedStudioAudioGenerator {

    const val SAMPLE_RATE = 8000
    const val CHANNELS = 2
    const val BITS_PER_SAMPLE = 16
    private const val BYTES_PER_FRAME = CHANNELS * (BITS_PER_SAMPLE / 8)
    private const val BYTES_PER_SECOND = SAMPLE_RATE * BYTES_PER_FRAME

    data class CompositionSpec(
        val trackId: String,
        val bpm: Double,
        val chordRootsHz: List<Double>,
        val leadIntervals: List<Double>,
        val durationSeconds: Int = 180,
        val hasKick: Boolean = true,
        val synthBrightness: Double = 0.45
    )

    private val specs: Map<String, CompositionSpec> = mapOf(
        "vybes_orig_01" to CompositionSpec("vybes_orig_01", 118.0, listOf(110.0, 146.83, 130.81, 98.0), listOf(2.0, 2.5, 3.0, 4.0), 214, true, 0.55), // 3:34
        "vybes_orig_02" to CompositionSpec("vybes_orig_02", 84.0, listOf(130.81, 110.0, 146.83, 123.47), listOf(1.5, 2.0, 2.25, 3.0), 162, true, 0.25), // 2:42
        "vybes_orig_03" to CompositionSpec("vybes_orig_03", 96.0, listOf(82.41, 98.0, 110.0, 73.42), listOf(2.0, 2.4, 3.0, 3.6), 198, true, 0.65), // 3:18
        "vybes_orig_04" to CompositionSpec("vybes_orig_04", 124.0, listOf(146.83, 164.81, 130.81, 110.0), listOf(2.0, 2.5, 3.0, 3.75), 186, true, 0.60), // 3:06
        "vybes_orig_05" to CompositionSpec("vybes_orig_05", 104.0, listOf(123.47, 146.83, 164.81, 110.0), listOf(2.0, 2.25, 2.5, 3.0), 248, true, 0.50), // 4:08
        "vybes_orig_06" to CompositionSpec("vybes_orig_06", 110.0, listOf(98.0, 130.81, 146.83, 110.0), listOf(1.5, 2.0, 2.5, 3.0), 205, true, 0.40), // 3:25
        "vybes_orig_07" to CompositionSpec("vybes_orig_07", 72.0, listOf(130.81, 164.81, 196.0, 146.83), listOf(2.0, 2.5, 3.0, 4.0), 310, false, 0.20), // 5:10
        "vybes_orig_08" to CompositionSpec("vybes_orig_08", 128.0, listOf(92.50, 110.0, 123.47, 82.41), listOf(2.0, 3.0, 3.5, 4.0), 174, true, 0.70), // 2:54
        "vybes_orig_09" to CompositionSpec("vybes_orig_09", 92.0, listOf(116.54, 138.59, 155.56, 103.83), listOf(1.5, 2.0, 2.5, 3.0), 264, false, 0.35), // 4:24
        "vybes_orig_10" to CompositionSpec("vybes_orig_10", 132.0, listOf(110.0, 123.47, 146.83, 98.0), listOf(2.0, 2.5, 3.0, 4.0), 226, true, 0.72), // 3:46
        "vybes_orig_11" to CompositionSpec("vybes_orig_11", 100.0, listOf(138.59, 164.81, 146.83, 123.47), listOf(2.0, 2.25, 3.0, 3.375), 255, true, 0.48), // 4:15
        "vybes_orig_12" to CompositionSpec("vybes_orig_12", 88.0, listOf(110.0, 130.81, 164.81, 146.83), listOf(1.5, 2.0, 2.5, 3.0), 192, false, 0.30), // 3:12
        "vybes_orig_in_01" to CompositionSpec("vybes_orig_in_01", 108.0, listOf(146.83, 164.81, 130.81, 110.0), listOf(2.0, 2.5, 3.0, 3.5), 204, true, 0.62), // Punjabi
        "vybes_orig_in_02" to CompositionSpec("vybes_orig_in_02", 96.0, listOf(130.81, 146.83, 164.81, 196.0), listOf(2.0, 2.25, 2.75, 3.0), 222, true, 0.42), // Tamil
        "vybes_orig_in_03" to CompositionSpec("vybes_orig_in_03", 114.0, listOf(123.47, 146.83, 164.81, 185.0), listOf(2.0, 2.5, 3.0, 3.75), 216, true, 0.56), // Telugu
        "vybes_orig_in_04" to CompositionSpec("vybes_orig_in_04", 82.0, listOf(130.81, 164.81, 146.83, 110.0), listOf(1.5, 2.0, 2.5, 3.0), 234, false, 0.28), // Malayalam
        "vybes_orig_in_05" to CompositionSpec("vybes_orig_in_05", 98.0, listOf(110.0, 130.81, 146.83, 164.81), listOf(2.0, 2.25, 3.0, 3.5), 208, true, 0.44), // Kannada
        "vybes_orig_in_06" to CompositionSpec("vybes_orig_in_06", 86.0, listOf(138.59, 155.56, 185.0, 146.83), listOf(1.5, 2.0, 2.5, 3.0), 228, false, 0.34), // Bengali
        "vybes_orig_in_07" to CompositionSpec("vybes_orig_in_07", 104.0, listOf(146.83, 185.0, 164.81, 130.81), listOf(2.0, 2.5, 3.0, 3.5), 212, true, 0.50), // Marathi
        "vybes_orig_in_08" to CompositionSpec("vybes_orig_in_08", 122.0, listOf(130.81, 164.81, 196.0, 146.83), listOf(2.0, 2.5, 3.0, 4.0), 198, true, 0.64), // Gujarati Garba
        "vybes_orig_in_09" to CompositionSpec("vybes_orig_in_09", 118.0, listOf(110.0, 146.83, 164.81, 130.81), listOf(2.0, 2.5, 3.0, 3.75), 196, true, 0.60), // Bhojpuri
        "vybes_orig_in_10" to CompositionSpec("vybes_orig_in_10", 126.0, listOf(98.0, 110.0, 130.81, 92.50), listOf(2.0, 2.4, 3.0, 3.6), 190, true, 0.68), // Haryanvi
        "vybes_orig_in_11" to CompositionSpec("vybes_orig_in_11", 90.0, listOf(130.81, 146.83, 196.0, 164.81), listOf(1.5, 2.0, 2.5, 3.0), 214, false, 0.36), // Odia
        "vybes_orig_in_12" to CompositionSpec("vybes_orig_in_12", 112.0, listOf(146.83, 164.81, 196.0, 130.81), listOf(2.0, 2.25, 3.0, 3.5), 206, true, 0.52), // Assamese Bihu
        "vybes_orig_in_13" to CompositionSpec("vybes_orig_in_13", 94.0, listOf(123.47, 138.59, 164.81, 110.0), listOf(1.5, 2.0, 2.66, 3.0), 224, true, 0.40), // Rajasthani
        "vybes_orig_in_14" to CompositionSpec("vybes_orig_in_14", 78.0, listOf(116.54, 138.59, 155.56, 130.81), listOf(1.5, 2.0, 2.5, 3.0), 246, false, 0.32), // Urdu & Sufi
        "vybes_orig_in_15" to CompositionSpec("vybes_orig_in_15", 70.0, listOf(130.81, 146.83, 185.0, 196.0), listOf(1.5, 2.0, 2.82, 3.0), 258, false, 0.24) // Raag Yaman Devotional
    )

    fun durationSecondsForTrack(trackId: String): Int =
        specs[trackId]?.durationSeconds ?: 180

    @Synchronized
    fun ensureAudioFile(
        cacheDir: File,
        trackId: String,
        durationSecondsOverride: Int? = null
    ): File {
        val dir = File(cacheDir, "vybes_originals_full").apply { mkdirs() }
        val baseSpec = specs[trackId] ?: specs.values.first()
        val effectiveSeconds = (durationSecondsOverride ?: baseSpec.durationSeconds).coerceIn(5, 900)
        val spec = baseSpec.copy(trackId = trackId, durationSeconds = effectiveSeconds)
        val safeId = trackId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "vybes_orig_01" }
        val file = File(dir, "${safeId}_${effectiveSeconds}s.wav")
        val baseCanonical = dir.canonicalPath.trimEnd(File.separatorChar) + File.separator
        if (!file.canonicalPath.startsWith(baseCanonical)) {
            throw SecurityException("Rejected generated audio path outside studio cache directory.")
        }
        val expectedBytes = 44L + (effectiveSeconds.toLong() * BYTES_PER_SECOND.toLong())
        if (file.exists() && file.length() == expectedBytes) return file

        val tmpFile = File(dir, "$safeId.${System.nanoTime()}.tmp")
        writeFullLengthWavFile(tmpFile, spec)
        if (!tmpFile.renameTo(file)) {
            tmpFile.copyTo(file, overwrite = true)
            tmpFile.delete()
        }
        return file
    }

    /**
     * Streams a complete, valid RIFF/WAVE 16-bit stereo PCM composition of arbitrary length
     * (e.g., 30s, 2m, 3m, 4m, 5m, 10m) directly to disk using pre-rendered evolving musical sections.
     */
    fun writeFullLengthWavFile(targetFile: File, spec: CompositionSpec) {
        val totalFrames = SAMPLE_RATE.toLong() * spec.durationSeconds.toLong()
        val dataSize = totalFrames * BYTES_PER_FRAME.toLong()
        val header = buildWavHeader(dataSize.toInt())

        // Pre-render 4 distinct 8-second musical sections (Intro/Verse, Chorus, Bridge, High-Energy Finale)
        val sectionSeconds = 8
        val sectionFrames = SAMPLE_RATE * sectionSeconds
        val verseSection = renderSectionPcm(spec, sectionFrames, energy = 0.72, octaveShift = 1.0, useKick = spec.hasKick)
        val chorusSection = renderSectionPcm(spec, sectionFrames, energy = 1.0, octaveShift = 1.0, useKick = true)
        val bridgeSection = renderSectionPcm(spec, sectionFrames, energy = 0.62, octaveShift = 1.25, useKick = false)
        val finaleSection = renderSectionPcm(spec, sectionFrames, energy = 1.05, octaveShift = 1.0, useKick = true)
        val arrangement = listOf(verseSection, verseSection, chorusSection, chorusSection, verseSection, bridgeSection, chorusSection, finaleSection)

        BufferedOutputStream(FileOutputStream(targetFile), 65_536).use { out ->
            out.write(header)
            var framesWritten = 0L
            var sectionIndex = 0
            while (framesWritten < totalFrames) {
                val section = arrangement[sectionIndex % arrangement.size]
                val remainingFrames = (totalFrames - framesWritten).toInt()
                val framesToWrite = min(remainingFrames, sectionFrames)
                val bytesToWrite = framesToWrite * BYTES_PER_FRAME
                if (framesWritten == 0L || framesWritten + framesToWrite >= totalFrames) {
                    // Apply smooth fade-in on first chunk and fade-out on final chunk
                    val copy = section.copyOf(bytesToWrite)
                    applyBoundaryFades(
                        pcm = copy,
                        chunkStartFrame = framesWritten,
                        chunkFrames = framesToWrite,
                        totalFrames = totalFrames
                    )
                    out.write(copy)
                } else {
                    out.write(section, 0, bytesToWrite)
                }
                framesWritten += framesToWrite
                sectionIndex++
            }
            out.flush()
        }
    }

    /**
     * Reads the RIFF/WAVE header of any WAV file and returns its exact playable duration in milliseconds.
     */
    fun parseWavDurationMs(file: File): Long {
        if (!file.exists() || file.length() < 44L) return 0L
        val header = ByteArray(44)
        FileInputStream(file).use { input ->
            if (input.read(header) < 44) return 0L
        }
        val riff = String(header, 0, 4, Charsets.US_ASCII)
        val wave = String(header, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return 0L
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val byteRate = bb.getInt(28).toLong()
        val dataSize = bb.getInt(40).toLong() and 0xFFFFFFFFL
        if (byteRate <= 0L) return 0L
        return (dataSize * 1000L) / byteRate
    }

    private fun buildWavHeader(dataSize: Int): ByteArray {
        val buffer = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1) // PCM
        buffer.putShort(CHANNELS.toShort())
        buffer.putInt(SAMPLE_RATE)
        buffer.putInt(BYTES_PER_SECOND)
        buffer.putShort(BYTES_PER_FRAME.toShort())
        buffer.putShort(BITS_PER_SAMPLE.toShort())
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        return buffer.array()
    }

    private fun renderSectionPcm(
        spec: CompositionSpec,
        sectionFrames: Int,
        energy: Double,
        octaveShift: Double,
        useKick: Boolean
    ): ByteArray {
        val bytes = ByteArray(sectionFrames * BYTES_PER_FRAME)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val beatDur = 60.0 / spec.bpm
        val barDur = beatDur * 4.0

        for (i in 0 until sectionFrames) {
            val t = i.toDouble() / SAMPLE_RATE.toDouble()
            val barIdx = (t / barDur).toInt()
            val root = spec.chordRootsHz[barIdx % spec.chordRootsHz.size] * octaveShift
            val beatPos = (t % beatDur) / beatDur
            val eighthIdx = (t / (beatDur * 0.5)).toInt()
            val eighthPos = (t % (beatDur * 0.5)) / (beatDur * 0.5)

            val bass = sin(2.0 * PI * root * t) * 0.26 * exp(-beatPos * 1.4)
            val pad1 = sin(2.0 * PI * (root * 2.0) * t) * 0.13
            val pad2 = sin(2.0 * PI * (root * 2.5) * t) * 0.11
            val pad3 = sin(2.0 * PI * (root * 3.0) * t) * 0.09

            val arpRatio = spec.leadIntervals[(eighthIdx + barIdx) % spec.leadIntervals.size]
            val arpFreq = root * arpRatio
            val arpEnv = exp(-eighthPos * 4.2)
            val arpL = sin(2.0 * PI * arpFreq * t) * 0.17 * spec.synthBrightness * arpEnv
            val arpR = sin(2.0 * PI * (arpFreq * 1.003) * t) * 0.17 * spec.synthBrightness * arpEnv

            val kick = if (useKick) {
                val kickFreq = 45.0 + 90.0 * exp(-beatPos * 16.0)
                sin(2.0 * PI * kickFreq * beatPos * beatDur) * 0.24 * exp(-beatPos * 9.5)
            } else 0.0

            val left = ((bass + pad1 + pad2 + pad3 + arpL + kick) * energy).coerceIn(-0.92, 0.92)
            val right = ((bass + pad1 + pad2 + pad3 + arpR + kick) * energy).coerceIn(-0.92, 0.92)

            buffer.putShort((left * Short.MAX_VALUE).toInt().toShort())
            buffer.putShort((right * Short.MAX_VALUE).toInt().toShort())
        }
        return bytes
    }

    private fun applyBoundaryFades(
        pcm: ByteArray,
        chunkStartFrame: Long,
        chunkFrames: Int,
        totalFrames: Long
    ) {
        val fadeInFrames = (SAMPLE_RATE * 0.5).toLong()
        val fadeOutFrames = (SAMPLE_RATE * 1.0).toLong()
        val buffer = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until chunkFrames) {
            val globalFrame = chunkStartFrame + i
            var gain = 1.0
            if (globalFrame < fadeInFrames) {
                gain = (globalFrame.toDouble() / fadeInFrames.toDouble()).coerceIn(0.0, 1.0)
            }
            val framesFromEnd = totalFrames - 1L - globalFrame
            if (framesFromEnd < fadeOutFrames) {
                gain *= (framesFromEnd.toDouble() / fadeOutFrames.toDouble()).coerceIn(0.0, 1.0)
            }
            if (gain < 0.999) {
                val offset = i * BYTES_PER_FRAME
                val l = (buffer.getShort(offset).toDouble() * gain).toInt().toShort()
                val r = (buffer.getShort(offset + 2).toDouble() * gain).toInt().toShort()
                buffer.putShort(offset, l)
                buffer.putShort(offset + 2, r)
            }
        }
    }
}
