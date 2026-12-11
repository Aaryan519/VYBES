package com.example.data

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class EqualizerPreset(
    val label: String,
    val bandLevelsMb: List<Int>,
    val bassBoostStrength: Int
) {
    FLAT("Flat", listOf(0, 0, 0, 0, 0), 0),
    BASS_BOOST("Bass Boost", listOf(750, 450, 50, 0, 150), 700),
    POP("Pop", listOf(-100, 300, 500, 300, -100), 250),
    ROCK("Rock", listOf(500, 200, -150, 350, 550), 400),
    VOCAL("Vocal", listOf(-150, 100, 550, 450, 150), 100),
    ELECTRONIC("Electronic", listOf(600, 300, -100, 350, 550), 600),
    CUSTOM("Custom", listOf(0, 0, 0, 0, 0), 0)
}

data class EqualizerState(
    val enabled: Boolean = false,
    val hardwareAttached: Boolean = false,
    val bassBoostSupported: Boolean = false,
    val hardwareStatusMessage: String = "Hardware AudioFX not attached yet — requires supported device audio output.",
    val selectedPreset: EqualizerPreset = EqualizerPreset.FLAT,
    val bandLabels: List<String> = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz"),
    val bandLevelsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val minBandLevelMb: Int = -1500,
    val maxBandLevelMb: Int = 1500,
    val bassBoostStrength: Int = 0
)

/**
 * Hardware-backed Android AudioFX Equalizer & BassBoost controller attached to ExoPlayer's
 * audio session ID.
 *
 * Strictly reports real device support via [EqualizerState.hardwareAttached] and
 * [EqualizerState.bassBoostSupported] — never falsely presents unavailable hardware audio effects
 * as active DSP.
 */
class VybesEqualizerController {

    private val _state = MutableStateFlow(EqualizerState())
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var attachedSessionId: Int = -1

    fun attachToAudioSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == attachedSessionId) return
        releaseEffectsOnly()
        try {
            val eq = Equalizer(0, audioSessionId)
            val bands = eq.numberOfBands.toInt().coerceIn(1, 5)
            val range = eq.bandLevelRange
            val minMb = if (range != null && range.size >= 2) range[0].toInt() else -1500
            val maxMb = if (range != null && range.size >= 2) range[1].toInt() else 1500
            val labels = (0 until bands).map { idx ->
                val hz = runCatching { eq.getCenterFreq(idx.toShort()) / 1000 }.getOrDefault(1000)
                if (hz >= 1000) "${"%.1f".format(hz / 1000f)}kHz" else "${hz}Hz"
            }
            val bb = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
            val bbSupported = runCatching { bb != null && bb.strengthSupported }.getOrDefault(false)
            if (!bbSupported) {
                runCatching { bb?.release() }
            }
            equalizer = eq
            bassBoost = if (bbSupported) bb else null
            attachedSessionId = audioSessionId
            val statusMsg = if (bbSupported) {
                "Android Hardware AudioFX & Bass Boost active on session #$audioSessionId"
            } else {
                "Android Hardware Equalizer active (Bass Boost not supported by this device DSP)"
            }
            _state.update {
                it.copy(
                    hardwareAttached = true,
                    bassBoostSupported = bbSupported,
                    hardwareStatusMessage = statusMsg,
                    bandLabels = if (labels.size == 5) labels else it.bandLabels,
                    minBandLevelMb = minMb,
                    maxBandLevelMb = maxMb
                )
            }
            applyCurrentStateToHardware()
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Hardware AudioEffect unavailable on this device/session: ${e.message}")
            equalizer = null
            bassBoost = null
            attachedSessionId = -1
            _state.update {
                it.copy(
                    hardwareAttached = false,
                    bassBoostSupported = false,
                    hardwareStatusMessage = "Hardware Equalizer & Bass Boost are unavailable on this device or audio session."
                )
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
        applyCurrentStateToHardware()
    }

    fun applyPreset(preset: EqualizerPreset) {
        _state.update {
            it.copy(
                selectedPreset = preset,
                enabled = preset != EqualizerPreset.FLAT,
                bandLevelsMb = preset.bandLevelsMb,
                bassBoostStrength = if (it.hardwareAttached && !it.bassBoostSupported) 0 else preset.bassBoostStrength
            )
        }
        applyCurrentStateToHardware()
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val cur = _state.value
        if (bandIndex !in cur.bandLevelsMb.indices) return
        val clamped = levelMb.coerceIn(cur.minBandLevelMb, cur.maxBandLevelMb)
        val updated = cur.bandLevelsMb.toMutableList().apply { this[bandIndex] = clamped }
        _state.update {
            it.copy(
                selectedPreset = EqualizerPreset.CUSTOM,
                enabled = true,
                bandLevelsMb = updated
            )
        }
        applyCurrentStateToHardware()
    }

    fun setBassBoostStrength(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.update {
            it.copy(
                selectedPreset = EqualizerPreset.CUSTOM,
                enabled = true,
                bassBoostStrength = clamped
            )
        }
        applyCurrentStateToHardware()
    }

    fun resetFlat() {
        applyPreset(EqualizerPreset.FLAT)
    }

    private fun applyCurrentStateToHardware() {
        val s = _state.value
        val eq = equalizer
        if (eq != null) {
            runCatching {
                eq.enabled = s.enabled
                val bandCount = eq.numberOfBands.toInt()
                for (i in 0 until bandCount) {
                    val mb = s.bandLevelsMb.getOrElse(i) { 0 }
                        .coerceIn(s.minBandLevelMb, s.maxBandLevelMb)
                        .toShort()
                    eq.setBandLevel(i.toShort(), mb)
                }
            }
        }
        val bb = bassBoost
        if (bb != null && s.bassBoostSupported) {
            runCatching {
                bb.enabled = s.enabled && s.bassBoostStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(s.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
            }
        }
    }

    private fun releaseEffectsOnly() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
        attachedSessionId = -1
    }

    fun release() {
        releaseEffectsOnly()
        _state.update { it.copy(hardwareAttached = false, bassBoostSupported = false) }
    }

    companion object {
        private const val TAG = "VybesEqualizer"
    }
}
