package com.example.calling

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

enum class CallMode(val wireValue: String) {
    ONE_TO_ONE("ONE_TO_ONE"),
    GROUP("GROUP");

    companion object {
        fun fromWire(value: String): CallMode = entries.firstOrNull { it.wireValue == value } ?: ONE_TO_ONE
    }
}

enum class CallMediaType(val wireValue: String) {
    VOICE("VOICE"),
    VIDEO("VIDEO");

    companion object {
        fun fromWire(value: String): CallMediaType = entries.firstOrNull { it.wireValue == value } ?: VOICE
    }
}

enum class CallTransportMode(val wireValue: String, val displayLabel: String) {
    WEBRTC_P2P("WEBRTC_P2P", "WebRTC DTLS-SRTP"),
    LIVEKIT_SFU("LIVEKIT_SFU", "LiveKit SFU");

    companion object {
        fun fromWire(value: String): CallTransportMode = entries.firstOrNull { it.wireValue == value } ?: WEBRTC_P2P
    }
}

enum class CallConnectionState(val label: String) {
    IDLE("Idle"),
    RINGING("Ringing…"),
    CONNECTING("Connecting…"),
    CONNECTED("Connected"),
    RECONNECTING("Reconnecting…"),
    FAILED("Connection Failed"),
    ENDED("Call Ended")
}

enum class CallNetworkQuality(val label: String, val bars: Int) {
    EXCELLENT("Excellent", 4),
    GOOD("Good", 3),
    FAIR("Fair", 2),
    POOR("Poor", 1),
    DISCONNECTED("Offline", 0)
}

enum class AudioOutputRoute(val label: String) {
    EARPIECE("Earpiece"),
    SPEAKER("Speaker"),
    BLUETOOTH("Bluetooth"),
    WIRED_HEADSET("Headset")
}

enum class CallLayoutMode {
    SPEAKER,
    GRID
}

enum class AdaptiveVideoProfile(
    val width: Int,
    val height: Int,
    val fps: Int,
    val maxBitrateKbps: Int,
    val label: String
) {
    HD_720P(1280, 720, 30, 1800, "720p HD"),
    SD_480P(854, 480, 24, 900, "480p SD"),
    LOW_360P(640, 360, 18, 450, "360p Saver"),
    AUDIO_PRIORITY(320, 180, 12, 180, "180p Low-BW")
}

@Keep
@IgnoreExtraProperties
data class CallRoom(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val roomTitle: String = "",
    val mode: String = "ONE_TO_ONE",
    val callType: String = "VOICE",
    val transportMode: String = "WEBRTC_P2P",
    val hostId: String = "",
    val hostUsername: String = "",
    val hostAvatarUrl: String = "",
    val participantUids: List<String> = emptyList(),
    val participantNames: List<String> = emptyList(),
    val invitedUids: List<String> = emptyList(),
    val activeParticipantUids: List<String> = emptyList(),
    val mutedParticipantUids: List<String> = emptyList(),
    val screenSharingUid: String = "",
    val sfuRegion: String = "global-auto",
    val roomLocked: Boolean = false,
    val maxParticipants: Int = 16,
    val status: String = "RINGING",
    val durationSeconds: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val isGroupCall: Boolean get() = mode == CallMode.GROUP.wireValue || participantUids.size > 2
    val isVideoCall: Boolean get() = callType == CallMediaType.VIDEO.wireValue
}

@Keep
@IgnoreExtraProperties
data class CallSignal(
    @DocumentId val id: String = "",
    val roomId: String = "",
    val senderId: String = "",
    val targetUid: String = "",
    val participantUids: List<String> = emptyList(),
    val signalType: String = "",
    val payload: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallHistoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomId: String = "",
    val conversationId: String = "",
    val mode: String = "ONE_TO_ONE",
    val callType: String = "VOICE",
    val direction: String = "OUTGOING",
    val outcome: String = "ENDED",
    val peerName: String = "",
    val peerAvatarUrl: String = "",
    val participantUids: List<String> = emptyList(),
    val participantNames: List<String> = emptyList(),
    val durationSeconds: Long = 0L,
    val sfuRegion: String = "global-auto",
    val startedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallPrivacySettings(
    @DocumentId val id: String = "default",
    val userId: String = "",
    val allowCallsFrom: String = "EVERYONE", // EVERYONE, FOLLOWERS, CONTACTS_ONLY, NOBODY
    val silenceUnknownCallers: Boolean = false,
    val relayCallsThroughTurn: Boolean = false,
    val allowGroupInvites: Boolean = true,
    val spamProtectionEnabled: Boolean = true,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallTelemetryEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomId: String = "",
    val mode: String = "ONE_TO_ONE",
    val callType: String = "VOICE",
    val transportMode: String = "WEBRTC_P2P",
    val region: String = "global-auto",
    val eventType: String = "CONNECTED",
    val setupLatencyMs: Long = 0L,
    val rttMs: Long = 0L,
    val jitterMs: Long = 0L,
    val packetLossPct: Int = 0,
    val usedTurnRelay: Boolean = false,
    val errorCode: String = "",
    val errorDetail: String = "",
    val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallAbuseReport(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val reporterUsername: String = "",
    val roomId: String = "",
    val reportedUid: String = "",
    val reportedUsername: String = "",
    val category: String = "SPAM_CALLS",
    val details: String = "",
    val status: String = "OPEN",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class CallParticipantState(
    val uid: String,
    val username: String,
    val displayName: String = username,
    val avatarUrl: String = "",
    val isHost: Boolean = false,
    val isLocal: Boolean = false,
    val isJoined: Boolean = false,
    val isMuted: Boolean = false,
    val isCameraOn: Boolean = false,
    val isScreenSharing: Boolean = false,
    val audioLevel: Float = 0f,
    val isActiveSpeaker: Boolean = false,
    val connectionState: CallConnectionState = CallConnectionState.CONNECTING
)

data class CallNetworkStats(
    val rttMs: Long = 0L,
    val jitterMs: Long = 0L,
    val packetLossPct: Double = 0.0,
    val availableBitrateKbps: Int = 0,
    val videoResolution: String = "",
    val videoFps: Int = 0,
    val usedTurnRelay: Boolean = false,
    val dtlsSrtpActive: Boolean = true,
    val quality: CallNetworkQuality = CallNetworkQuality.GOOD,
    val adaptiveProfile: AdaptiveVideoProfile = AdaptiveVideoProfile.HD_720P
)

data class RoomAccessToken(
    val token: String,
    val roomId: String,
    val subjectUid: String,
    val role: String, // HOST or PARTICIPANT
    val issuedAtEpochSec: Long,
    val expiresAtEpochSec: Long,
    val sfuUrl: String = "",
    val region: String = "global-auto"
) {
    fun isExpired(nowEpochSec: Long = System.currentTimeMillis() / 1000L): Boolean =
        nowEpochSec >= expiresAtEpochSec
}

data class IceServerConfig(
    val urls: List<String>,
    val username: String = "",
    val credential: String = "",
    val isTurn: Boolean = false
)

data class E2EEAssessment(
    val transportEncryption: String = "DTLS 1.2/1.3 + SRTP (AES-128-GCM / AES-256-GCM) Active",
    val trueEndToEndEncryptionEnabled: Boolean = false,
    val summary: String = "Media is encrypted in transit via WebRTC DTLS-SRTP. True multi-party E2EE (Insertable Streams + MLS key ratchet) is intentionally disabled when SFU server-side features (active-speaker audio levels, adaptive simulcast/SVC switching, or moderation) are active."
)

data class VybesCallingUiState(
    val activeRoom: CallRoom? = null,
    val incomingRoom: CallRoom? = null,
    val isMinimized: Boolean = false,
    val connectionState: CallConnectionState = CallConnectionState.IDLE,
    val signalingTransportLabel: String = "Firestore Real-Time WebRTC",
    val isMuted: Boolean = false,
    val isCameraEnabled: Boolean = false,
    val isFrontCamera: Boolean = true,
    val isScreenSharing: Boolean = false,
    val audioRoute: AudioOutputRoute = AudioOutputRoute.EARPIECE,
    val availableAudioRoutes: List<AudioOutputRoute> = listOf(AudioOutputRoute.EARPIECE, AudioOutputRoute.SPEAKER),
    val layoutMode: CallLayoutMode = CallLayoutMode.GRID,
    val elapsedSeconds: Long = 0L,
    val participants: List<CallParticipantState> = emptyList(),
    val activeSpeakerUid: String? = null,
    val remoteScreenShareUid: String? = null,
    val networkStats: CallNetworkStats = CallNetworkStats(),
    val reconnectAttempt: Int = 0,
    val statusNotice: String? = null,
    val e2eeAssessment: E2EEAssessment = E2EEAssessment()
)

data class RegionalCallMetric(
    val region: String,
    val activeRooms: Int,
    val totalEvents: Int,
    val avgSetupMs: Long,
    val avgRttMs: Long,
    val turnFallbackPct: Int,
    val healthStatus: String
)

data class AdminCallMetricsSnapshot(
    val activeCallsCount: Int = 0,
    val activeVoiceCallsCount: Int = 0,
    val activeVideoCallsCount: Int = 0,
    val activeGroupCallsCount: Int = 0,
    val onlineUsersCount: Int = 0,
    val totalActiveParticipants: Int = 0,
    val failedCallsCount: Int = 0,
    val avgConnectionTimeMs: Long = 0L,
    val avgRttMs: Long = 0L,
    val avgJitterMs: Long = 0L,
    val avgPacketLossPct: Double = 0.0,
    val turnFallbackRatePct: Int = 0,
    val mediaServerHealth: String = "OPERATIONAL",
    val turnPoolHealth: String = "OPERATIONAL",
    val capacityUtilizationPct: Int = 0,
    val regionalTraffic: List<RegionalCallMetric> = emptyList(),
    val recentErrors: List<CallTelemetryEvent> = emptyList(),
    val openAbuseReportsCount: Int = 0
)
