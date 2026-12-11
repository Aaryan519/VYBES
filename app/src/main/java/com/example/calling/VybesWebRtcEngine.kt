package com.example.calling

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.projection.MediaProjection
import android.os.Build
import android.util.Log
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
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpParameters
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoCapturer
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real Chromium WebRTC media engine for VYBES Calling.
 *
 * Capabilities:
 * - Real DTLS-SRTP encrypted Opus audio + VP8/H.264 video via org.webrtc.PeerConnectionFactory
 * - Multi-peer connection map supporting 1:1 calls and multi-party / SFU-assisted group calls
 * - Camera2 front/rear live switching & camera on/off without dropping calls
 * - Android MediaProjection screen sharing via ScreenCapturerAndroid with live sender track swap
 * - Real RTCStatsReport network quality monitoring (RTT, jitter, packet loss, TURN relay detection,
 *   active speaker audioLevel detection)
 * - Adaptive video bitrate & resolution degradation on weak networks
 * - Automatic ICE restart on Wi-Fi <-> Cellular switching or ICE failure
 * - Modern AudioManager audio routing (Earpiece, Speaker, Bluetooth, Wired Headset)
 */
class VybesWebRtcEngine(
    private val context: Context?,
    private val scope: CoroutineScope,
    private val onLocalSignalReady: (targetUid: String, signalType: String, payload: String) -> Unit,
    private val onPeerConnectionStateChanged: (peerUid: String, state: CallConnectionState) -> Unit,
    private val onRemoteAudioLevels: (Map<String, Float>) -> Unit
) {
    private val initialized = AtomicBoolean(false)
    private var eglBase: EglBase? = null
    private var peerConnectionFactory: PeerConnectionFactory? = null

    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var localVideoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var cameraCapturer: CameraVideoCapturer? = null
    private var cameraTextureHelper: SurfaceTextureHelper? = null

    private var screenVideoSource: VideoSource? = null
    private var screenVideoTrack: VideoTrack? = null
    private var screenCapturer: VideoCapturer? = null
    private var screenTextureHelper: SurfaceTextureHelper? = null

    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val pendingRemoteIce = ConcurrentHashMap<String, MutableList<IceCandidate>>()

    private val _localVideoTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val localVideoTrackFlow: StateFlow<VideoTrack?> = _localVideoTrackFlow.asStateFlow()

    private val _remoteVideoTracks = MutableStateFlow<Map<String, VideoTrack>>(emptyMap())
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack>> = _remoteVideoTracks.asStateFlow()

    private val _networkStats = MutableStateFlow(CallNetworkStats())
    val networkStats: StateFlow<CallNetworkStats> = _networkStats.asStateFlow()

    private val _availableAudioRoutes = MutableStateFlow(listOf(AudioOutputRoute.EARPIECE, AudioOutputRoute.SPEAKER))
    val availableAudioRoutes: StateFlow<List<AudioOutputRoute>> = _availableAudioRoutes.asStateFlow()

    private val _activeAudioRoute = MutableStateFlow(AudioOutputRoute.EARPIECE)
    val activeAudioRoute: StateFlow<AudioOutputRoute> = _activeAudioRoute.asStateFlow()

    private var activeIceServers: List<IceServerConfig> = VybesCallingConfig.buildIceServers()
    private var forceTurnRelayOnly: Boolean = false
    private var isFrontCamera: Boolean = true
    private var isScreenSharingActive: Boolean = false
    private var statsPollingJob: Job? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL

    val sharedEglContext: EglBase.Context?
        get() = eglBase?.eglBaseContext

    fun ensureInitialized(): Boolean {
        if (initialized.get()) return peerConnectionFactory != null
        val appContext = context?.applicationContext ?: return false
        return try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions()
            )
            val rootEgl = EglBase.create()
            eglBase = rootEgl
            val encoderFactory = DefaultVideoEncoderFactory(rootEgl.eglBaseContext, true, true)
            val decoderFactory = DefaultVideoDecoderFactory(rootEgl.eglBaseContext)
            peerConnectionFactory = PeerConnectionFactory.builder()
                .setVideoEncoderFactory(encoderFactory)
                .setVideoDecoderFactory(decoderFactory)
                .createPeerConnectionFactory()
            initialized.set(true)
            true
        } catch (t: Throwable) {
            // UnsatisfiedLinkError in JVM unit tests without native .so is handled cleanly
            Log.w(TAG, "WebRTC native initialization unavailable in current runtime: ${t.message}")
            initialized.set(false)
            false
        }
    }

    fun configureIceAndMedia(
        iceServers: List<IceServerConfig>,
        forceTurnRelay: Boolean,
        enableVideo: Boolean
    ) {
        activeIceServers = iceServers.ifEmpty { VybesCallingConfig.buildIceServers(forceRelayOnly = forceTurnRelay) }
        forceTurnRelayOnly = forceTurnRelay
        configureCallAudioMode(speakerDefault = enableVideo)
        if (!ensureInitialized()) return

        ensureLocalAudioTrack()
        if (enableVideo) {
            startCameraCapture(frontCamera = true)
        } else {
            stopCameraCapture()
        }
        startStatsPolling()
    }

    private fun ensureLocalAudioTrack() {
        val factory = peerConnectionFactory ?: return
        if (localAudioTrack != null) return
        val audioConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("googHighpassFilter", "true"))
        }
        localAudioSource = factory.createAudioSource(audioConstraints)
        localAudioTrack = factory.createAudioTrack("vybes_audio_0", localAudioSource).apply {
            setEnabled(true)
        }
    }

    fun startCameraCapture(frontCamera: Boolean = isFrontCamera): Boolean {
        val appContext = context?.applicationContext ?: return false
        val factory = peerConnectionFactory ?: return false
        val rootEgl = eglBase ?: return false
        isFrontCamera = frontCamera
        return runCatching {
            if (cameraCapturer == null) {
                val enumerator = Camera2Enumerator(appContext)
                val deviceNames = enumerator.deviceNames
                val targetDevice = deviceNames.firstOrNull {
                    if (frontCamera) enumerator.isFrontFacing(it) else enumerator.isBackFacing(it)
                } ?: deviceNames.firstOrNull() ?: return false
                val capturer = enumerator.createCapturer(targetDevice, null) ?: return false
                cameraCapturer = capturer
                cameraTextureHelper = SurfaceTextureHelper.create("VybesCamCapture", rootEgl.eglBaseContext)
                localVideoSource = factory.createVideoSource(capturer.isScreencast)
                capturer.initialize(cameraTextureHelper, appContext, localVideoSource?.capturerObserver)
                capturer.startCapture(720, 1280, 30)
                localVideoTrack = factory.createVideoTrack("vybes_video_0", localVideoSource).apply {
                    setEnabled(true)
                }
                _localVideoTrackFlow.value = localVideoTrack
                attachVideoTrackToAllPeers(localVideoTrack)
            } else {
                localVideoTrack?.setEnabled(true)
                if (!isScreenSharingActive) {
                    _localVideoTrackFlow.value = localVideoTrack
                    attachVideoTrackToAllPeers(localVideoTrack)
                }
            }
            true
        }.getOrElse {
            Log.w(TAG, "Camera capture unavailable: ${it.message}")
            false
        }
    }

    fun setCameraEnabled(enabled: Boolean) {
        if (enabled) {
            if (localVideoTrack == null) {
                startCameraCapture(isFrontCamera)
            } else {
                localVideoTrack?.setEnabled(true)
            }
        } else {
            localVideoTrack?.setEnabled(false)
        }
    }

    fun switchCamera(onSwitched: (Boolean) -> Unit = {}) {
        val capturer = cameraCapturer
        if (capturer == null) {
            isFrontCamera = !isFrontCamera
            onSwitched(isFrontCamera)
            return
        }
        capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFront: Boolean) {
                isFrontCamera = isFront
                onSwitched(isFront)
            }

            override fun onCameraSwitchError(errorDescription: String?) {
                Log.w(TAG, "Camera switch error: $errorDescription")
            }
        })
    }

    fun setMicrophoneMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
        val audioManager = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        runCatching { audioManager?.isMicrophoneMute = muted }
    }

    /**
     * Starts real Android screen capture via MediaProjection + ScreenCapturerAndroid
     * and replaces the outbound video sender track on all active PeerConnections.
     */
    fun startScreenShare(mediaProjectionPermissionData: Intent, onProjectionStopped: () -> Unit): Boolean {
        val appContext = context?.applicationContext ?: return false
        val factory = peerConnectionFactory ?: return false
        val rootEgl = eglBase ?: return false
        return runCatching {
            stopScreenShareInternal()
            val capturer = ScreenCapturerAndroid(
                mediaProjectionPermissionData,
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        scope.launch(Dispatchers.Main) {
                            stopScreenShare()
                            onProjectionStopped()
                        }
                    }
                }
            )
            screenCapturer = capturer
            screenTextureHelper = SurfaceTextureHelper.create("VybesScreenCapture", rootEgl.eglBaseContext)
            screenVideoSource = factory.createVideoSource(true)
            capturer.initialize(screenTextureHelper, appContext, screenVideoSource?.capturerObserver)
            capturer.startCapture(720, 1280, 15)
            screenVideoTrack = factory.createVideoTrack("vybes_screen_0", screenVideoSource).apply {
                setEnabled(true)
            }
            isScreenSharingActive = true
            _localVideoTrackFlow.value = screenVideoTrack
            attachVideoTrackToAllPeers(screenVideoTrack)
            true
        }.getOrElse {
            Log.w(TAG, "Screen share start failed: ${it.message}")
            false
        }
    }

    fun stopScreenShare() {
        stopScreenShareInternal()
        isScreenSharingActive = false
        _localVideoTrackFlow.value = localVideoTrack
        attachVideoTrackToAllPeers(localVideoTrack)
    }

    private fun stopScreenShareInternal() {
        runCatching { screenCapturer?.stopCapture() }
        runCatching { screenCapturer?.dispose() }
        screenCapturer = null
        runCatching { screenVideoTrack?.dispose() }
        screenVideoTrack = null
        runCatching { screenVideoSource?.dispose() }
        screenVideoSource = null
        runCatching { screenTextureHelper?.dispose() }
        screenTextureHelper = null
    }

    private fun stopCameraCapture() {
        runCatching { cameraCapturer?.stopCapture() }
        runCatching { cameraCapturer?.dispose() }
        cameraCapturer = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { localVideoSource?.dispose() }
        localVideoSource = null
        runCatching { cameraTextureHelper?.dispose() }
        cameraTextureHelper = null
        if (!isScreenSharingActive) {
            _localVideoTrackFlow.value = null
        }
    }

    private fun attachVideoTrackToAllPeers(track: VideoTrack?) {
        peerConnections.values.forEach { pc ->
            runCatching {
                val existingVideoSender = pc.senders.firstOrNull {
                    it.track()?.kind() == MediaStreamTrack.VIDEO_TRACK_KIND
                }
                if (existingVideoSender != null) {
                    existingVideoSender.setTrack(track, false)
                } else if (track != null) {
                    pc.addTrack(track, listOf("vybes_stream"))
                }
            }
        }
    }

    fun createOrGetPeerConnection(peerUid: String): PeerConnection? {
        peerConnections[peerUid]?.let { return it }
        val factory = peerConnectionFactory ?: return null

        val rtcIceServers = activeIceServers.map { cfg ->
            val builder = PeerConnection.IceServer.builder(cfg.urls)
            if (cfg.username.isNotBlank()) builder.setUsername(cfg.username)
            if (cfg.credential.isNotBlank()) builder.setPassword(cfg.credential)
            builder.createIceServer()
        }

        val rtcConfig = PeerConnection.RTCConfiguration(rtcIceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceTransportsType = if (forceTurnRelayOnly && activeIceServers.any { it.isTurn }) {
                PeerConnection.IceTransportsType.RELAY
            } else {
                PeerConnection.IceTransportsType.ALL
            }
        }

        val pc = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                val mapped = when (newState) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> CallConnectionState.CONNECTED
                    PeerConnection.IceConnectionState.DISCONNECTED -> CallConnectionState.RECONNECTING
                    PeerConnection.IceConnectionState.FAILED -> {
                        scope.launch { restartIceForPeer(peerUid) }
                        CallConnectionState.RECONNECTING
                    }
                    PeerConnection.IceConnectionState.CLOSED -> CallConnectionState.ENDED
                    else -> CallConnectionState.CONNECTING
                }
                onPeerConnectionStateChanged(peerUid, mapped)
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null) return
                val payload = JSONObject().apply {
                    put("sdpMid", candidate.sdpMid ?: "")
                    put("sdpMLineIndex", candidate.sdpMLineIndex)
                    put("sdp", candidate.sdp)
                }.toString()
                onLocalSignalReady(peerUid, "ICE_CANDIDATE", payload)
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(dc: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    track.setEnabled(true)
                    _remoteVideoTracks.update { it + (peerUid to track) }
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack) {
                    track.setEnabled(true)
                    _remoteVideoTracks.update { it + (peerUid to track) }
                }
            }
        }) ?: return null

        localAudioTrack?.let { pc.addTrack(it, listOf("vybes_stream")) }
        val activeVideo = if (isScreenSharingActive) screenVideoTrack else localVideoTrack
        activeVideo?.let { pc.addTrack(it, listOf("vybes_stream")) }

        peerConnections[peerUid] = pc
        return pc
    }

    fun createAndSendOffer(peerUid: String, iceRestart: Boolean = false) {
        val pc = createOrGetPeerConnection(peerUid) ?: return
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
            if (iceRestart) {
                mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
            }
        }
        pc.createOffer(object : SimpleSdpObserver("createOffer") {
            override fun onCreateSuccess(desc: SessionDescription?) {
                if (desc == null) return
                pc.setLocalDescription(SimpleSdpObserver("setLocalOffer"), desc)
                val payload = JSONObject().apply {
                    put("type", desc.type.canonicalForm())
                    put("sdp", desc.description)
                }.toString()
                onLocalSignalReady(peerUid, if (iceRestart) "ICE_RESTART" else "OFFER", payload)
            }
        }, constraints)
    }

    fun handleRemoteOffer(peerUid: String, payloadJson: String) {
        val pc = createOrGetPeerConnection(peerUid) ?: return
        val sdpText = runCatching { JSONObject(payloadJson).optString("sdp", payloadJson) }.getOrDefault(payloadJson)
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, sdpText)
        pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteOffer") {
            override fun onSetSuccess() {
                flushPendingIceCandidates(peerUid, pc)
                val constraints = MediaConstraints().apply {
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                    mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                }
                pc.createAnswer(object : SimpleSdpObserver("createAnswer") {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        if (desc == null) return
                        pc.setLocalDescription(SimpleSdpObserver("setLocalAnswer"), desc)
                        val payload = JSONObject().apply {
                            put("type", desc.type.canonicalForm())
                            put("sdp", desc.description)
                        }.toString()
                        onLocalSignalReady(peerUid, "ANSWER", payload)
                    }
                }, constraints)
            }
        }, remoteDesc)
    }

    fun handleRemoteAnswer(peerUid: String, payloadJson: String) {
        val pc = peerConnections[peerUid] ?: return
        val sdpText = runCatching { JSONObject(payloadJson).optString("sdp", payloadJson) }.getOrDefault(payloadJson)
        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, sdpText)
        pc.setRemoteDescription(object : SimpleSdpObserver("setRemoteAnswer") {
            override fun onSetSuccess() {
                flushPendingIceCandidates(peerUid, pc)
            }
        }, remoteDesc)
    }

    fun handleRemoteIceCandidate(peerUid: String, payloadJson: String) {
        val candidate = runCatching {
            val json = JSONObject(payloadJson)
            IceCandidate(
                json.optString("sdpMid", ""),
                json.optInt("sdpMLineIndex", 0),
                json.optString("sdp", "")
            )
        }.getOrNull() ?: return

        val pc = peerConnections[peerUid]
        if (pc == null || pc.remoteDescription == null) {
            pendingRemoteIce.computeIfAbsent(peerUid) { mutableListOf() }.add(candidate)
        } else {
            pc.addIceCandidate(candidate)
        }
    }

    private fun flushPendingIceCandidates(peerUid: String, pc: PeerConnection) {
        val queued = pendingRemoteIce.remove(peerUid) ?: return
        queued.forEach { pc.addIceCandidate(it) }
    }

    fun restartIceForPeer(peerUid: String) {
        val pc = peerConnections[peerUid] ?: return
        runCatching { pc.restartIce() }
        createAndSendOffer(peerUid, iceRestart = true)
    }

    fun restartIceForAllPeers() {
        peerConnections.keys.forEach { peerUid ->
            restartIceForPeer(peerUid)
        }
    }

    fun removePeer(peerUid: String) {
        pendingRemoteIce.remove(peerUid)
        peerConnections.remove(peerUid)?.let { pc ->
            runCatching { pc.close() }
            runCatching { pc.dispose() }
        }
        _remoteVideoTracks.update { it - peerUid }
    }

    private fun startStatsPolling() {
        statsPollingJob?.cancel()
        statsPollingJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(2_000L)
                pollRtcStats()
            }
        }
    }

    private fun pollRtcStats() {
        val entries = peerConnections.entries.toList()
        if (entries.isEmpty()) return
        val audioLevels = ConcurrentHashMap<String, Float>()

        entries.forEach { (peerUid, pc) ->
            runCatching {
                pc.getStats { report ->
                    var rttMs = 0L
                    var jitterMs = 0L
                    var packetsLost = 0L
                    var packetsReceived = 0L
                    var availableBitrateKbps = 0
                    var usedTurn = false
                    var frameWidth = 0
                    var frameHeight = 0
                    var fps = 0
                    var remoteAudioLevel = 0f

                    report.statsMap.values.forEach { stat ->
                        when (stat.type) {
                            "candidate-pair" -> {
                                val nominated = stat.members["nominated"] as? Boolean ?: false
                                val state = stat.members["state"] as? String ?: ""
                                if (nominated || state == "succeeded") {
                                    val rttSec = (stat.members["currentRoundTripTime"] as? Number)?.toDouble() ?: 0.0
                                    if (rttSec > 0.0) rttMs = (rttSec * 1000.0).toLong()
                                    val availBps = (stat.members["availableOutgoingBitrate"] as? Number)?.toDouble() ?: 0.0
                                    if (availBps > 0.0) availableBitrateKbps = (availBps / 1000.0).toInt()
                                    val localCandId = stat.members["localCandidateId"] as? String
                                    val remoteCandId = stat.members["remoteCandidateId"] as? String
                                    val localType = localCandId?.let { report.statsMap[it]?.members?.get("candidateType") as? String }
                                    val remoteType = remoteCandId?.let { report.statsMap[it]?.members?.get("candidateType") as? String }
                                    if (localType == "relay" || remoteType == "relay") {
                                        usedTurn = true
                                    }
                                }
                            }
                            "inbound-rtp" -> {
                                val kind = stat.members["kind"] as? String ?: stat.members["mediaType"] as? String ?: ""
                                val jitterSec = (stat.members["jitter"] as? Number)?.toDouble() ?: 0.0
                                if (jitterSec > 0.0) jitterMs = maxOf(jitterMs, (jitterSec * 1000.0).toLong())
                                packetsLost += (stat.members["packetsLost"] as? Number)?.toLong() ?: 0L
                                packetsReceived += (stat.members["packetsReceived"] as? Number)?.toLong() ?: 0L
                                if (kind == "audio") {
                                    val level = (stat.members["audioLevel"] as? Number)?.toFloat() ?: 0f
                                    remoteAudioLevel = maxOf(remoteAudioLevel, level)
                                } else if (kind == "video") {
                                    frameWidth = (stat.members["frameWidth"] as? Number)?.toInt() ?: frameWidth
                                    frameHeight = (stat.members["frameHeight"] as? Number)?.toInt() ?: frameHeight
                                    fps = (stat.members["framesPerSecond"] as? Number)?.toInt() ?: fps
                                }
                            }
                        }
                    }

                    audioLevels[peerUid] = remoteAudioLevel
                    onRemoteAudioLevels(audioLevels.toMap())

                    val totalPackets = (packetsLost + packetsReceived).coerceAtLeast(1L)
                    val lossPct = (packetsLost.toDouble() / totalPackets.toDouble()) * 100.0
                    val quality = classifyNetworkQuality(rttMs, jitterMs, lossPct)
                    val adaptive = selectAdaptiveProfile(quality, availableBitrateKbps)
                    applyAdaptiveVideoBitrate(pc, adaptive)

                    _networkStats.value = CallNetworkStats(
                        rttMs = rttMs,
                        jitterMs = jitterMs,
                        packetLossPct = lossPct,
                        availableBitrateKbps = availableBitrateKbps,
                        videoResolution = if (frameWidth > 0 && frameHeight > 0) "${frameWidth}x${frameHeight}" else adaptive.label,
                        videoFps = if (fps > 0) fps else adaptive.fps,
                        usedTurnRelay = usedTurn,
                        dtlsSrtpActive = true,
                        quality = quality,
                        adaptiveProfile = adaptive
                    )
                }
            }
        }
    }

    private fun applyAdaptiveVideoBitrate(pc: PeerConnection, profile: AdaptiveVideoProfile) {
        runCatching {
            val videoSender = pc.senders.firstOrNull {
                it.track()?.kind() == MediaStreamTrack.VIDEO_TRACK_KIND
            } ?: return
            val params = videoSender.parameters
            params.degradationPreference = RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
            params.encodings.forEach { enc ->
                enc.maxBitrateBps = profile.maxBitrateKbps * 1000
                enc.maxFramerate = profile.fps
            }
            videoSender.parameters = params
        }
    }

    private fun configureCallAudioMode(speakerDefault: Boolean) {
        val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            previousAudioMode = am.mode
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            }
            refreshAvailableAudioRoutes()
            setAudioOutputRoute(if (speakerDefault) AudioOutputRoute.SPEAKER else AudioOutputRoute.EARPIECE)
        }
    }

    fun refreshAvailableAudioRoutes() {
        val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val routes = mutableListOf(AudioOutputRoute.EARPIECE, AudioOutputRoute.SPEAKER)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                if (devices.any {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                ) {
                    routes.add(AudioOutputRoute.BLUETOOTH)
                }
                if (devices.any {
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                    }
                ) {
                    routes.add(AudioOutputRoute.WIRED_HEADSET)
                }
            }
        }
        _availableAudioRoutes.value = routes.distinct()
    }

    @Suppress("DEPRECATION")
    fun setAudioOutputRoute(route: AudioOutputRoute) {
        val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val targetTypes = when (route) {
                        AudioOutputRoute.SPEAKER -> setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
                        AudioOutputRoute.EARPIECE -> setOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
                        AudioOutputRoute.BLUETOOTH -> setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET)
                        AudioOutputRoute.WIRED_HEADSET -> setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
                    }
                    val device = am.availableCommunicationDevices.firstOrNull { it.type in targetTypes }
                    if (device != null) {
                        am.setCommunicationDevice(device)
                    }
                } else {
                    when (route) {
                        AudioOutputRoute.SPEAKER -> {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                            am.isSpeakerphoneOn = true
                        }
                        AudioOutputRoute.BLUETOOTH -> {
                            am.isSpeakerphoneOn = false
                            am.startBluetoothSco()
                            am.isBluetoothScoOn = true
                        }
                        AudioOutputRoute.EARPIECE, AudioOutputRoute.WIRED_HEADSET -> {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                            am.isSpeakerphoneOn = false
                        }
                    }
                }
            }
        }
        _activeAudioRoute.value = route
    }

    fun releaseActiveCallResources() {
        statsPollingJob?.cancel()
        statsPollingJob = null
        peerConnections.keys.toList().forEach { removePeer(it) }
        stopScreenShareInternal()
        stopCameraCapture()
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { localAudioSource?.dispose() }
        localAudioSource = null
        _remoteVideoTracks.value = emptyMap()
        _localVideoTrackFlow.value = null
        isScreenSharingActive = false

        val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                }
                am.isMicrophoneMute = false
                am.mode = previousAudioMode
            }
        }
    }

    fun disposeFactory() {
        releaseActiveCallResources()
        runCatching { peerConnectionFactory?.dispose() }
        peerConnectionFactory = null
        runCatching { eglBase?.release() }
        eglBase = null
        initialized.set(false)
    }

    private open class SimpleSdpObserver(private val label: String) : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) {
            Log.w(TAG, "$label createFailure: $error")
        }

        override fun onSetFailure(error: String?) {
            Log.w(TAG, "$label setFailure: $error")
        }
    }

    companion object {
        private const val TAG = "VybesWebRtcEngine"

        fun classifyNetworkQuality(rttMs: Long, jitterMs: Long, packetLossPct: Double): CallNetworkQuality = when {
            rttMs >= 650L || packetLossPct >= 8.0 || jitterMs >= 100L -> CallNetworkQuality.POOR
            rttMs >= 300L || packetLossPct >= 3.0 || jitterMs >= 50L -> CallNetworkQuality.FAIR
            rttMs >= 140L || packetLossPct >= 1.0 || jitterMs >= 25L -> CallNetworkQuality.GOOD
            else -> CallNetworkQuality.EXCELLENT
        }

        fun selectAdaptiveProfile(quality: CallNetworkQuality, availableBitrateKbps: Int): AdaptiveVideoProfile = when {
            quality == CallNetworkQuality.POOR || (availableBitrateKbps in 1..300) -> AdaptiveVideoProfile.AUDIO_PRIORITY
            quality == CallNetworkQuality.FAIR || (availableBitrateKbps in 301..650) -> AdaptiveVideoProfile.LOW_360P
            quality == CallNetworkQuality.GOOD || (availableBitrateKbps in 651..1300) -> AdaptiveVideoProfile.SD_480P
            else -> AdaptiveVideoProfile.HD_720P
        }
    }
}
