package com.example.calling

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.example.data.model.UserProfile
import com.google.firebase.auth.FirebaseAuth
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
import kotlinx.coroutines.tasks.await
import org.webrtc.EglBase
import org.webrtc.VideoTrack
import java.util.Collections

/**
 * Independent, modular real-time calling orchestrator for VYBES.
 *
 * Coordinates:
 * - 1:1 Voice & Video calling + Multi-party Group Calling (SFU-ready + live WebRTC fallback)
 * - Dual signaling: OkHttp WSS signaling server (when configured) + Firestore real-time WebRTC signaling
 * - Screen sharing (MediaProjection -> WebRTC ScreenCapturerAndroid)
 * - Background foreground service & CallStyle notifications + deep links
 * - Network switching & automatic ICE reconnection
 * - Security guardrails (rate limiting, anti-spam, blocked users, privacy, short-lived tokens, host controls)
 * - Call history, privacy settings, abuse reporting, and Admin Calling Monitor telemetry
 */
class VybesCallManager(
    private val context: Context?,
    private val scope: CoroutineScope,
    private val currentUserId: String,
    private val callRepo: VybesFirestoreCallRepository,
    private val auth: FirebaseAuth?,
    val securityGuard: VybesCallSecurityGuard = VybesCallSecurityGuard(),
    private val sfuAdapter: VybesLiveKitSfuAdapter = VybesLiveKitSfuAdapter(),
    private val onToast: (String) -> Unit = {},
    private val onCallSummaryMessage: (conversationId: String, summary: String) -> Unit = { _, _ -> }
) {
    private val _uiState = MutableStateFlow(VybesCallingUiState())
    val uiState: StateFlow<VybesCallingUiState> = _uiState.asStateFlow()

    val webSocketClient = VybesWebSocketSignalingClient(scope)

    val rtcEngine = VybesWebRtcEngine(
        context = context,
        scope = scope,
        onLocalSignalReady = { targetUid, signalType, payload ->
            sendSignalingMessage(targetUid, signalType, payload)
        },
        onPeerConnectionStateChanged = { peerUid, state ->
            handlePeerStateTransition(peerUid, state)
        },
        onRemoteAudioLevels = { levels ->
            handleAudioLevelUpdate(levels)
        }
    )

    val localVideoTrack: StateFlow<VideoTrack?> = rtcEngine.localVideoTrackFlow
    val remoteVideoTracks: StateFlow<Map<String, VideoTrack>> = rtcEngine.remoteVideoTracks
    val sharedEglContext: EglBase.Context? get() = rtcEngine.sharedEglContext

    private val processedSignalIds = Collections.synchronizedSet(mutableSetOf<String>())
    private var activeRoomObserverJob: Job? = null
    private var activeSignalsObserverJob: Job? = null
    private var wsMessagesJob: Job? = null
    private var timerJob: Job? = null
    private var ringingTimeoutJob: Job? = null
    private var statsCollectorJob: Job? = null
    private var notificationActionJob: Job? = null
    private var callInitiatedAtMs: Long = 0L
    private var activeRoomToken: RoomAccessToken? = null
    private var currentDirection: String = "OUTGOING"
    private var cachedProfilesById: Map<String, UserProfile> = emptyMap()
    private var cachedMyProfile: UserProfile? = null
    private var cachedBlockedUids: Set<String> = emptySet()
    private var cachedCallPrivacy: CallPrivacySettings = CallPrivacySettings(userId = currentUserId)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        startNotificationActionListener()
        startEngineStateBridge()
        scope.launch(Dispatchers.Default) {
            registerNetworkSwitchMonitor()
        }
    }

    fun updateUserContext(
        myProfile: UserProfile?,
        profiles: List<UserProfile>,
        blockedUids: Set<String>,
        callPrivacy: CallPrivacySettings
    ) {
        cachedMyProfile = myProfile
        cachedProfilesById = profiles.associateBy { it.userId }
        cachedBlockedUids = blockedUids
        cachedCallPrivacy = callPrivacy
        _uiState.value.activeRoom?.let { syncParticipantsFromRoom(it) }
    }

    /**
     * Feeds live CallRoom list from Firestore snapshot listener so incoming calls and group invites
     * appear instantly (both in-app and as system CallStyle notifications).
     */
    fun onMyCallRoomsUpdated(rooms: List<CallRoom>) {
        val activeId = _uiState.value.activeRoom?.id
        if (activeId != null) {
            val refreshed = rooms.firstOrNull { it.id == activeId }
            if (refreshed != null) {
                handleActiveRoomUpdate(refreshed)
            }
            return
        }

        val incoming = rooms.firstOrNull { room ->
            room.status == "RINGING" &&
                room.hostId != currentUserId &&
                currentUserId !in room.activeParticipantUids &&
                room.hostId !in cachedBlockedUids &&
                !(cachedCallPrivacy.allowCallsFrom == "NOBODY") &&
                !(room.isGroupCall && !cachedCallPrivacy.allowGroupInvites)
        }

        val prevIncomingId = _uiState.value.incomingRoom?.id
        _uiState.update { it.copy(incomingRoom = incoming) }

        if (incoming != null && incoming.id != prevIncomingId) {
            context?.let { ctx ->
                VybesCallNotificationHelper.postIncomingCallNotification(
                    context = ctx,
                    roomId = incoming.id,
                    callerName = if (incoming.isGroupCall) incoming.roomTitle else "@${incoming.hostUsername}",
                    isVideo = incoming.isVideoCall,
                    isGroup = incoming.isGroupCall
                )
            }
        } else if (incoming == null && prevIncomingId != null) {
            context?.let { VybesCallNotificationHelper.cancelIncomingNotification(it) }
        }
    }

    fun startOneToOneCall(
        conversationId: String?,
        callee: UserProfile,
        callType: CallMediaType
    ) {
        val host = cachedMyProfile ?: run {
            onToast("Profile is still loading — try again in a moment.")
            return
        }
        val decision = securityGuard.evaluateCallInitiation(
            callerUid = currentUserId,
            calleeUids = listOf(callee.userId),
            blockedByCallerUids = cachedBlockedUids,
            blockedCallerByCalleeUids = emptySet(),
            isGroupCall = false
        )
        if (!decision.allowed) {
            onToast(decision.reason)
            return
        }

        val transport = if (VybesCallingConfig.isLiveKitSfuConfigured) {
            CallTransportMode.LIVEKIT_SFU
        } else {
            CallTransportMode.WEBRTC_P2P
        }

        scope.launch {
            callInitiatedAtMs = System.currentTimeMillis()
            currentDirection = "OUTGOING"
            callRepo.createCallRoom(
                conversationId = conversationId,
                roomTitle = "@${callee.username}",
                mode = CallMode.ONE_TO_ONE,
                callType = callType,
                host = host,
                targets = listOf(callee),
                transportMode = transport,
                sfuRegion = resolvePreferredRegion()
            ).onSuccess { room ->
                activateCallSession(room, isIncomingAccept = false)
            }.onFailure { err ->
                onToast(err.localizedMessage ?: "Unable to start call")
            }
        }
    }

    fun startGroupCall(
        conversationId: String?,
        roomTitle: String,
        invitees: List<UserProfile>,
        callType: CallMediaType,
        maxParticipants: Int = 16
    ) {
        val host = cachedMyProfile ?: run {
            onToast("Profile is still loading — try again in a moment.")
            return
        }
        val decision = securityGuard.evaluateCallInitiation(
            callerUid = currentUserId,
            calleeUids = invitees.map { it.userId },
            blockedByCallerUids = cachedBlockedUids,
            blockedCallerByCalleeUids = emptySet(),
            isGroupCall = true,
            maxParticipants = maxParticipants
        )
        if (!decision.allowed) {
            onToast(decision.reason)
            return
        }

        val transport = if (VybesCallingConfig.isLiveKitSfuConfigured) {
            CallTransportMode.LIVEKIT_SFU
        } else {
            CallTransportMode.WEBRTC_P2P
        }

        scope.launch {
            callInitiatedAtMs = System.currentTimeMillis()
            currentDirection = "OUTGOING"
            callRepo.createCallRoom(
                conversationId = conversationId,
                roomTitle = roomTitle.ifBlank { "VYBES Group Call" },
                mode = CallMode.GROUP,
                callType = callType,
                host = host,
                targets = invitees,
                transportMode = transport,
                sfuRegion = resolvePreferredRegion(),
                maxParticipants = maxParticipants
            ).onSuccess { room ->
                activateCallSession(room, isIncomingAccept = false)
            }.onFailure { err ->
                onToast(err.localizedMessage ?: "Unable to create group call")
            }
        }
    }

    fun acceptIncomingCall(room: CallRoom) {
        val joinDecision = securityGuard.evaluateRoomJoin(currentUserId, room)
        if (!joinDecision.allowed) {
            onToast(joinDecision.reason)
            return
        }
        context?.let { VybesCallNotificationHelper.cancelIncomingNotification(it) }
        scope.launch {
            callInitiatedAtMs = System.currentTimeMillis()
            currentDirection = "INCOMING"
            callRepo.joinCallRoom(room).onSuccess {
                activateCallSession(
                    room.copy(
                        activeParticipantUids = (room.activeParticipantUids + currentUserId).distinct(),
                        status = "ACTIVE"
                    ),
                    isIncomingAccept = true
                )
            }.onFailure { err ->
                onToast(err.localizedMessage ?: "Couldn't join call")
            }
        }
    }

    fun declineIncomingCall(room: CallRoom) {
        context?.let { VybesCallNotificationHelper.cancelIncomingNotification(it) }
        _uiState.update { it.copy(incomingRoom = null) }
        scope.launch {
            callRepo.leaveOrEndCallRoom(room, durationSeconds = 0L, declined = true)
            callRepo.recordCallHistory(
                room = room,
                direction = "INCOMING",
                outcome = "REJECTED",
                durationSeconds = 0L,
                peerName = if (room.isGroupCall) room.roomTitle else "@${room.hostUsername}",
                peerAvatarUrl = room.hostAvatarUrl
            )
            if (room.conversationId.isNotBlank() && !room.isGroupCall) {
                val label = if (room.isVideoCall) "Video call" else "Voice call"
                onCallSummaryMessage(room.conversationId, "$label declined")
            }
        }
    }

    fun handleDeepLinkRoom(roomId: String, availableRooms: List<CallRoom>) {
        val cleanId = roomId.trim()
        if (!SAFE_ROOM_ID_REGEX.matches(cleanId)) return
        val active = _uiState.value.activeRoom
        if (active?.id == cleanId) {
            _uiState.update { it.copy(isMinimized = false) }
            return
        }
        val target = availableRooms.firstOrNull {
            it.id == cleanId && (currentUserId in it.participantUids || currentUserId in it.invitedUids || it.hostId == currentUserId)
        }
        if (target != null && target.status in listOf("RINGING", "ACTIVE")) {
            _uiState.update { it.copy(incomingRoom = target) }
        }
    }

    private suspend fun activateCallSession(room: CallRoom, isIncomingAccept: Boolean) {
        processedSignalIds.clear()
        val isVideo = room.isVideoCall

        // Fetch short-lived room token + ephemeral TURN credentials when backend token endpoint is configured
        var negotiatedIce = VybesCallingConfig.buildIceServers(forceRelayOnly = cachedCallPrivacy.relayCallsThroughTurn)
        var signalingLabel = "Firestore Real-Time WebRTC"

        if (VybesCallingConfig.tokenEndpointUrl.isNotBlank()) {
            val idToken = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token.orEmpty() }.getOrDefault("")
            if (idToken.isNotBlank()) {
                sfuAdapter.requestRoomTokenAndTurnCredentials(
                    tokenEndpoint = VybesCallingConfig.tokenEndpointUrl,
                    firebaseIdToken = idToken,
                    roomId = room.id,
                    uid = currentUserId,
                    role = if (room.hostId == currentUserId) "HOST" else "PARTICIPANT",
                    preferredRegion = room.sfuRegion
                ).onSuccess { bundle ->
                    activeRoomToken = bundle.accessToken
                    if (bundle.iceServers.isNotEmpty()) {
                        negotiatedIce = VybesCallingConfig.buildIceServers(
                            extraTurnServers = bundle.iceServers,
                            forceRelayOnly = cachedCallPrivacy.relayCallsThroughTurn
                        )
                    }
                    if (VybesCallingConfig.isCustomSignalingConfigured) {
                        webSocketClient.connect(VybesCallingConfig.signalingWssUrl, room.id, bundle.accessToken.token)
                        signalingLabel = if (bundle.sfuUrl.isNotBlank()) "WSS + LiveKit SFU (${bundle.region})" else "WSS Real-Time Signaling"
                    }
                }
            }
        } else if (VybesCallingConfig.isCustomSignalingConfigured) {
            val idToken = runCatching { auth?.currentUser?.getIdToken(false)?.await()?.token.orEmpty() }.getOrDefault("")
            webSocketClient.connect(VybesCallingConfig.signalingWssUrl, room.id, idToken)
            signalingLabel = "WSS Real-Time Signaling"
        }

        rtcEngine.configureIceAndMedia(
            iceServers = negotiatedIce,
            forceTurnRelay = cachedCallPrivacy.relayCallsThroughTurn,
            enableVideo = isVideo
        )

        _uiState.update {
            it.copy(
                activeRoom = room,
                incomingRoom = null,
                isMinimized = false,
                connectionState = if (isIncomingAccept) CallConnectionState.CONNECTING else CallConnectionState.RINGING,
                signalingTransportLabel = signalingLabel,
                isMuted = false,
                isCameraEnabled = isVideo,
                isFrontCamera = true,
                isScreenSharing = false,
                layoutMode = if (room.isGroupCall) CallLayoutMode.GRID else CallLayoutMode.SPEAKER,
                elapsedSeconds = 0L,
                reconnectAttempt = 0,
                statusNotice = null
            )
        }
        syncParticipantsFromRoom(room)
        updateForegroundService(room)

        startRoomObservers(room)
        startRingingTimeoutIfNeeded(room)

        // When accepting/joining an active room, initiate WebRTC offers to already-active peers
        if (isIncomingAccept) {
            room.activeParticipantUids
                .filter { it != currentUserId }
                .forEach { peerUid ->
                    rtcEngine.createAndSendOffer(peerUid)
                }
            startElapsedTimer()
        }
    }

    private fun startRoomObservers(room: CallRoom) {
        activeRoomObserverJob?.cancel()
        activeRoomObserverJob = scope.launch {
            callRepo.observeRoom(room.id).collect { updated ->
                if (updated != null) {
                    handleActiveRoomUpdate(updated)
                }
            }
        }

        activeSignalsObserverJob?.cancel()
        activeSignalsObserverJob = scope.launch {
            callRepo.observeRoomSignals(room.id, currentUserId).collect { signals ->
                signals.forEach { signal ->
                    processIncomingSignal(signal)
                }
            }
        }

        wsMessagesJob?.cancel()
        wsMessagesJob = scope.launch {
            webSocketClient.incomingMessages.collect { msg ->
                if (msg.roomId == room.id && msg.senderId != currentUserId) {
                    val synthetic = CallSignal(
                        id = "ws_${msg.type}_${msg.senderId}_${msg.payload.hashCode()}",
                        roomId = msg.roomId,
                        senderId = msg.senderId,
                        targetUid = msg.targetUid,
                        participantUids = room.participantUids,
                        signalType = msg.type,
                        payload = msg.payload
                    )
                    processIncomingSignal(synthetic)
                }
            }
        }
    }

    private fun handleActiveRoomUpdate(updated: CallRoom) {
        val previous = _uiState.value.activeRoom ?: return
        if (previous.id != updated.id) return

        // Enforce host remote mute immediately
        if (currentUserId in updated.mutedParticipantUids && !_uiState.value.isMuted) {
            rtcEngine.setMicrophoneMuted(true)
            _uiState.update { it.copy(isMuted = true, statusNotice = "Muted by call host") }
        }

        // Handle peers who joined or left gracefully without dropping other participants
        val prevPeers = previous.activeParticipantUids.filter { it != currentUserId }.toSet()
        val nextPeers = updated.activeParticipantUids.filter { it != currentUserId }.toSet()
        val leftPeers = prevPeers - nextPeers
        leftPeers.forEach { leftUid ->
            rtcEngine.removePeer(leftUid)
        }

        val newlyJoinedPeers = nextPeers - prevPeers
        if (newlyJoinedPeers.isNotEmpty() && previous.hostId == currentUserId) {
            newlyJoinedPeers.forEach { peerUid ->
                // Deterministic glare avoidance: lexicographically smaller UID sends offer
                if (currentUserId < peerUid) {
                    rtcEngine.createAndSendOffer(peerUid)
                }
            }
        }

        if (updated.status == "ACTIVE" && previous.status != "ACTIVE") {
            ringingTimeoutJob?.cancel()
            _uiState.update { it.copy(connectionState = CallConnectionState.CONNECTED) }
            startElapsedTimer()
            val setupMs = (System.currentTimeMillis() - callInitiatedAtMs).coerceAtLeast(0L)
            scope.launch {
                callRepo.recordTelemetry(updated, "SETUP_SUCCESS", setupLatencyMs = setupMs, stats = _uiState.value.networkStats)
            }
        }

        _uiState.update {
            it.copy(
                activeRoom = updated,
                remoteScreenShareUid = updated.screenSharingUid.takeIf { uid -> uid.isNotBlank() && uid != currentUserId }
            )
        }
        syncParticipantsFromRoom(updated)

        // Terminate locally if room ended/declined/missed or host removed this user
        if (updated.status in listOf("ENDED", "DECLINED", "MISSED") || currentUserId !in updated.participantUids) {
            val outcome = when (updated.status) {
                "DECLINED" -> "REJECTED"
                "MISSED" -> "MISSED"
                else -> "ENDED"
            }
            cleanupAfterCallEnded(updated, outcome = outcome, shouldWriteRoomUpdate = false)
        }
    }

    internal fun processIncomingSignal(signal: CallSignal) {
        val room = _uiState.value.activeRoom ?: return
        if (signal.senderId == currentUserId) return
        if (signal.senderId !in room.participantUids && signal.senderId != room.hostId) return
        if (signal.targetUid != "ALL" && signal.targetUid != currentUserId) return
        val key = signal.id.ifBlank { "${signal.senderId}_${signal.signalType}_${signal.payload.hashCode()}" }
        if (!processedSignalIds.add(key)) return

        when (signal.signalType) {
            "OFFER", "ICE_RESTART" -> rtcEngine.handleRemoteOffer(signal.senderId, signal.payload)
            "ANSWER" -> rtcEngine.handleRemoteAnswer(signal.senderId, signal.payload)
            "ICE_CANDIDATE" -> rtcEngine.handleRemoteIceCandidate(signal.senderId, signal.payload)
            "MUTE_REQUEST" -> {
                // Only the verified room host may remotely mute participants
                if (signal.senderId != room.hostId) return
                rtcEngine.setMicrophoneMuted(true)
                _uiState.update { it.copy(isMuted = true, statusNotice = "Host muted your microphone") }
            }
            "KICK_PARTICIPANT" -> {
                // Only the verified room host may remove participants from the call
                if (signal.senderId != room.hostId) return
                onToast("Removed from call by host")
                cleanupAfterCallEnded(room, outcome = "ENDED", shouldWriteRoomUpdate = false)
            }
            "SCREEN_SHARE_START" -> {
                _uiState.update {
                    it.copy(
                        remoteScreenShareUid = signal.senderId,
                        layoutMode = CallLayoutMode.SPEAKER,
                        statusNotice = "Screen sharing started"
                    )
                }
            }
            "SCREEN_SHARE_STOP" -> {
                if (_uiState.value.remoteScreenShareUid == signal.senderId || signal.senderId == room.hostId) {
                    _uiState.update {
                        it.copy(
                            remoteScreenShareUid = null,
                            statusNotice = "Screen sharing ended"
                        )
                    }
                }
            }
        }
    }

    private fun sendSignalingMessage(targetUid: String, signalType: String, payload: String) {
        val room = _uiState.value.activeRoom ?: return
        // Prefer low-latency WSS signaling when connected, with Firestore signaling as universal real-time delivery
        val sentOverWs = webSocketClient.socketState.value == VybesWebSocketSignalingClient.SocketState.CONNECTED &&
            webSocketClient.sendEnvelope(signalType, room.id, targetUid, payload)
        if (!sentOverWs) {
            scope.launch {
                callRepo.sendSignal(room, targetUid, signalType, payload)
            }
        }
    }

    private fun handlePeerStateTransition(peerUid: String, state: CallConnectionState) {
        _uiState.update { current ->
            val updatedParticipants = current.participants.map { p ->
                if (p.uid == peerUid) p.copy(connectionState = state) else p
            }
            val aggregateState = when {
                updatedParticipants.any { !it.isLocal && it.connectionState == CallConnectionState.CONNECTED } -> CallConnectionState.CONNECTED
                state == CallConnectionState.RECONNECTING -> CallConnectionState.RECONNECTING
                else -> current.connectionState
            }
            current.copy(
                connectionState = aggregateState,
                participants = updatedParticipants,
                reconnectAttempt = if (state == CallConnectionState.RECONNECTING) current.reconnectAttempt + 1 else 0
            )
        }
        val room = _uiState.value.activeRoom ?: return
        if (state == CallConnectionState.CONNECTED) {
            val stats = _uiState.value.networkStats
            scope.launch {
                callRepo.recordTelemetry(
                    room = room,
                    eventType = if (stats.usedTurnRelay) "TURN_FALLBACK" else "CONNECTED",
                    setupLatencyMs = (System.currentTimeMillis() - callInitiatedAtMs).coerceAtLeast(0L),
                    stats = stats
                )
            }
        }
    }

    private fun handleAudioLevelUpdate(levels: Map<String, Float>) {
        val loudest = levels.maxByOrNull { it.value }
        val activeSpeaker = loudest?.takeIf { it.value >= 0.08f }?.key
        _uiState.update { current ->
            current.copy(
                activeSpeakerUid = activeSpeaker,
                participants = current.participants.map { p ->
                    val lvl = levels[p.uid] ?: 0f
                    p.copy(audioLevel = lvl, isActiveSpeaker = p.uid == activeSpeaker)
                }
            )
        }
    }

    fun toggleMute() {
        val next = !_uiState.value.isMuted
        rtcEngine.setMicrophoneMuted(next)
        _uiState.update { it.copy(isMuted = next) }
        _uiState.value.activeRoom?.let { updateForegroundService(it) }
    }

    fun toggleCamera() {
        val next = !_uiState.value.isCameraEnabled
        rtcEngine.setCameraEnabled(next)
        _uiState.update { it.copy(isCameraEnabled = next) }
        _uiState.value.activeRoom?.let { updateForegroundService(it) }
    }

    fun flipCamera() {
        rtcEngine.switchCamera { front ->
            _uiState.update { it.copy(isFrontCamera = front) }
        }
    }

    fun setAudioRoute(route: AudioOutputRoute) {
        rtcEngine.setAudioOutputRoute(route)
    }

    fun cycleAudioRoute() {
        val routes = _uiState.value.availableAudioRoutes.ifEmpty { listOf(AudioOutputRoute.EARPIECE, AudioOutputRoute.SPEAKER) }
        val idx = routes.indexOf(_uiState.value.audioRoute).coerceAtLeast(0)
        setAudioRoute(routes[(idx + 1) % routes.size])
    }

    fun toggleLayoutMode() {
        _uiState.update {
            it.copy(layoutMode = if (it.layoutMode == CallLayoutMode.GRID) CallLayoutMode.SPEAKER else CallLayoutMode.GRID)
        }
    }

    fun setMinimized(minimized: Boolean) {
        _uiState.update { it.copy(isMinimized = minimized) }
    }

    fun startScreenShare(mediaProjectionData: Intent) {
        val room = _uiState.value.activeRoom ?: return
        // Upgrade foreground service to include MEDIA_PROJECTION before creating projection
        updateForegroundService(room, forceScreenShare = true)
        val started = rtcEngine.startScreenShare(mediaProjectionData) {
            stopScreenShare()
        }
        if (started) {
            _uiState.update { it.copy(isScreenSharing = true, statusNotice = "You are sharing your screen") }
            scope.launch {
                callRepo.updateScreenSharingUid(room, currentUserId)
                sendSignalingMessage("ALL", "SCREEN_SHARE_START", currentUserId)
            }
        } else {
            updateForegroundService(room, forceScreenShare = false)
            onToast("Screen sharing requires permission approval on a supported Android device.")
        }
    }

    fun stopScreenShare() {
        val room = _uiState.value.activeRoom
        rtcEngine.stopScreenShare()
        _uiState.update { it.copy(isScreenSharing = false, statusNotice = null) }
        if (room != null) {
            updateForegroundService(room, forceScreenShare = false)
            scope.launch {
                callRepo.updateScreenSharingUid(room, "")
                sendSignalingMessage("ALL", "SCREEN_SHARE_STOP", currentUserId)
            }
        }
    }

    fun inviteParticipant(target: UserProfile) {
        val room = _uiState.value.activeRoom ?: return
        val me = cachedMyProfile ?: return
        val decision = securityGuard.evaluateHostAction(currentUserId, room)
        if (!decision.allowed) {
            onToast(decision.reason)
            return
        }
        scope.launch {
            callRepo.inviteParticipantToGroupCall(room, me, target).onSuccess {
                onToast("Invited @${target.username} to the call")
            }.onFailure {
                onToast(it.localizedMessage ?: "Couldn't invite participant")
            }
        }
    }

    fun hostMuteParticipant(targetUid: String, mute: Boolean) {
        val room = _uiState.value.activeRoom ?: return
        val decision = securityGuard.evaluateHostAction(currentUserId, room)
        if (!decision.allowed) {
            onToast(decision.reason)
            return
        }
        scope.launch {
            callRepo.hostSetParticipantMuted(room, targetUid, mute).onSuccess {
                onToast(if (mute) "Participant muted" else "Participant unmuted")
            }
        }
    }

    fun hostToggleRoomLock() {
        val room = _uiState.value.activeRoom ?: return
        val decision = securityGuard.evaluateHostAction(currentUserId, room)
        if (!decision.allowed) {
            onToast(decision.reason)
            return
        }
        scope.launch {
            callRepo.hostToggleRoomLocked(room, !room.roomLocked).onSuccess {
                onToast(if (!room.roomLocked) "Room locked — no new joins" else "Room unlocked")
            }
        }
    }

    fun reportParticipantAbuse(reportedUid: String, reportedUsername: String, category: String, details: String) {
        val room = _uiState.value.activeRoom ?: return
        val me = cachedMyProfile ?: return
        scope.launch {
            callRepo.submitCallAbuseReport(me, room.id, reportedUid, reportedUsername, category, details).onSuccess {
                onToast("Call abuse report submitted to VYBES Safety Team")
            }.onFailure {
                onToast(it.localizedMessage ?: "Couldn't submit abuse report")
            }
        }
    }

    fun leaveOrEndCurrentCall(forceEndForAll: Boolean = false) {
        val room = _uiState.value.activeRoom ?: return
        val outcome = when {
            room.status == "RINGING" && room.hostId == currentUserId -> "MISSED"
            else -> "ANSWERED"
        }
        cleanupAfterCallEnded(room, outcome = outcome, shouldWriteRoomUpdate = true, forceEndForAll = forceEndForAll)
    }

    private fun cleanupAfterCallEnded(
        room: CallRoom,
        outcome: String,
        shouldWriteRoomUpdate: Boolean,
        forceEndForAll: Boolean = false
    ) {
        val duration = _uiState.value.elapsedSeconds
        val statsSnapshot = _uiState.value.networkStats
        activeRoomObserverJob?.cancel()
        activeSignalsObserverJob?.cancel()
        wsMessagesJob?.cancel()
        timerJob?.cancel()
        ringingTimeoutJob?.cancel()

        webSocketClient.disconnect()
        rtcEngine.releaseActiveCallResources()
        activeRoomToken = null
        context?.let {
            VybesCallForegroundService.stop(it)
            VybesCallNotificationHelper.cancelIncomingNotification(it)
        }

        _uiState.value = VybesCallingUiState()

        scope.launch {
            if (shouldWriteRoomUpdate) {
                callRepo.leaveOrEndCallRoom(
                    room = room,
                    durationSeconds = duration,
                    declined = outcome == "REJECTED",
                    forceEndForAll = forceEndForAll
                )
            }
            val peerName = resolveDisplayPeerName(room)
            val peerAvatar = resolveDisplayPeerAvatar(room)
            callRepo.recordCallHistory(
                room = room,
                direction = currentDirection,
                outcome = outcome,
                durationSeconds = duration,
                peerName = peerName,
                peerAvatarUrl = peerAvatar
            )
            callRepo.recordTelemetry(
                room = room,
                eventType = if (outcome == "FAILED") "SETUP_FAILED" else "ENDED",
                setupLatencyMs = 0L,
                stats = statsSnapshot
            )
            if (room.conversationId.isNotBlank()) {
                val label = if (room.isVideoCall) "Video call" else "Voice call"
                val summary = when (outcome) {
                    "MISSED" -> "Missed $label"
                    "REJECTED" -> "$label declined"
                    else -> {
                        val m = duration / 60
                        val s = duration % 60
                        "$label • %02d:%02d".format(m, s)
                    }
                }
                onCallSummaryMessage(room.conversationId, summary)
            }
        }
    }

    private fun startElapsedTimer() {
        if (timerJob?.isActive == true) return
        timerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1L) }
            }
        }
    }

    private fun startRingingTimeoutIfNeeded(room: CallRoom) {
        ringingTimeoutJob?.cancel()
        if (room.status != "RINGING") return
        ringingTimeoutJob = scope.launch {
            delay(45_000L)
            val current = _uiState.value.activeRoom
            if (current != null && current.id == room.id && current.status == "RINGING") {
                onToast("No answer — call marked as missed")
                cleanupAfterCallEnded(current, outcome = "MISSED", shouldWriteRoomUpdate = true, forceEndForAll = true)
            }
        }
    }

    private fun syncParticipantsFromRoom(room: CallRoom) {
        val list = room.participantUids.mapIndexed { idx, uid ->
            val profile = cachedProfilesById[uid]
            val fallbackName = room.participantNames.getOrNull(idx) ?: if (uid == room.hostId) room.hostUsername else "member"
            val isLocal = uid == currentUserId
            CallParticipantState(
                uid = uid,
                username = profile?.username ?: fallbackName,
                displayName = profile?.displayName ?: fallbackName,
                avatarUrl = profile?.avatarUrl ?: if (uid == room.hostId) room.hostAvatarUrl else "",
                isHost = uid == room.hostId,
                isLocal = isLocal,
                isJoined = uid in room.activeParticipantUids || isLocal,
                isMuted = if (isLocal) _uiState.value.isMuted else uid in room.mutedParticipantUids,
                isCameraOn = if (isLocal) _uiState.value.isCameraEnabled else (room.isVideoCall && remoteVideoTracks.value.containsKey(uid)),
                isScreenSharing = room.screenSharingUid == uid,
                connectionState = if (uid in room.activeParticipantUids || isLocal) CallConnectionState.CONNECTED else CallConnectionState.RINGING
            )
        }
        _uiState.update { it.copy(participants = list) }
    }

    private fun updateForegroundService(room: CallRoom, forceScreenShare: Boolean = _uiState.value.isScreenSharing) {
        val ctx = context ?: return
        VybesCallForegroundService.startOrUpdate(
            context = ctx,
            roomId = room.id,
            title = resolveDisplayPeerName(room),
            isVideo = room.isVideoCall,
            isScreenSharing = forceScreenShare,
            isMuted = _uiState.value.isMuted
        )
    }

    private fun resolveDisplayPeerName(room: CallRoom): String {
        if (room.isGroupCall) return room.roomTitle.ifBlank { "Group Call (${room.participantUids.size})" }
        val peerUid = room.participantUids.firstOrNull { it != currentUserId }
        val peerProfile = peerUid?.let { cachedProfilesById[it] }
        return when {
            peerProfile != null -> "@${peerProfile.username}"
            room.hostId != currentUserId -> "@${room.hostUsername}"
            else -> room.roomTitle.ifBlank { "VYBES Call" }
        }
    }

    private fun resolveDisplayPeerAvatar(room: CallRoom): String {
        val peerUid = room.participantUids.firstOrNull { it != currentUserId }
        return peerUid?.let { cachedProfilesById[it]?.avatarUrl }.orEmpty().ifBlank { room.hostAvatarUrl }
    }

    private fun resolvePreferredRegion(): String {
        val tz = java.util.TimeZone.getDefault().id.lowercase()
        return when {
            tz.startsWith("asia/kolkata") || tz.startsWith("asia/calcutta") || tz.startsWith("asia/mumbai") -> "ap-south-1"
            tz.startsWith("asia/") -> "ap-southeast-1"
            tz.startsWith("europe/") -> "eu-central-1"
            tz.startsWith("america/los_angeles") || tz.startsWith("america/vancouver") -> "us-west-2"
            tz.startsWith("america/") -> "us-east-1"
            else -> "global-auto"
        }
    }

    private fun startNotificationActionListener() {
        notificationActionJob?.cancel()
        notificationActionJob = scope.launch {
            VybesCallActionBus.actions.collect { evt ->
                when (evt.action) {
                    VybesCallForegroundService.ACTION_ACCEPT_CALL -> {
                        val incoming = _uiState.value.incomingRoom
                        if (incoming != null && (evt.roomId.isBlank() || incoming.id == evt.roomId)) {
                            acceptIncomingCall(incoming)
                        }
                    }
                    VybesCallForegroundService.ACTION_DECLINE_CALL -> {
                        val incoming = _uiState.value.incomingRoom
                        if (incoming != null && (evt.roomId.isBlank() || incoming.id == evt.roomId)) {
                            declineIncomingCall(incoming)
                        }
                    }
                    VybesCallForegroundService.ACTION_TOGGLE_MUTE -> {
                        if (_uiState.value.activeRoom != null) toggleMute()
                    }
                    VybesCallForegroundService.ACTION_END_CALL -> {
                        if (_uiState.value.activeRoom != null) leaveOrEndCurrentCall()
                    }
                }
            }
        }
    }

    private fun startEngineStateBridge() {
        statsCollectorJob?.cancel()
        statsCollectorJob = scope.launch {
            launch {
                rtcEngine.networkStats.collect { stats ->
                    _uiState.update { it.copy(networkStats = stats) }
                }
            }
            launch {
                rtcEngine.availableAudioRoutes.collect { routes ->
                    _uiState.update { it.copy(availableAudioRoutes = routes) }
                }
            }
            launch {
                rtcEngine.activeAudioRoute.collect { route ->
                    _uiState.update { it.copy(audioRoute = route) }
                }
            }
        }
    }

    private fun registerNetworkSwitchMonitor() {
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val activeRoom = _uiState.value.activeRoom ?: return
                if (_uiState.value.connectionState == CallConnectionState.RECONNECTING || _uiState.value.reconnectAttempt > 0) {
                    scope.launch {
                        _uiState.update { it.copy(statusNotice = "Network restored — reconnecting media…") }
                        rtcEngine.restartIceForAllPeers()
                        callRepo.recordTelemetry(activeRoom, "RECONNECTED", stats = _uiState.value.networkStats)
                    }
                }
            }

            override fun onLost(network: Network) {
                if (_uiState.value.activeRoom != null) {
                    _uiState.update {
                        it.copy(
                            connectionState = CallConnectionState.RECONNECTING,
                            statusNotice = "Network interrupted — automatic reconnection active…"
                        )
                    }
                }
            }
        }
        networkCallback = cb
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, cb)
        }.onFailure { e ->
            Log.w(TAG, "NetworkCallback registration skipped: ${e.message}")
        }
    }

    fun release() {
        notificationActionJob?.cancel()
        statsCollectorJob?.cancel()
        activeRoomObserverJob?.cancel()
        activeSignalsObserverJob?.cancel()
        wsMessagesJob?.cancel()
        timerJob?.cancel()
        ringingTimeoutJob?.cancel()
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        networkCallback?.let { cb -> runCatching { cm?.unregisterNetworkCallback(cb) } }
        networkCallback = null
        webSocketClient.disconnect()
        rtcEngine.disposeFactory()
    }

    companion object {
        private const val TAG = "VybesCallManager"
        internal val SAFE_ROOM_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

        /**
         * Aggregates real Firestore rooms + telemetry events + online profiles into the
         * Admin Calling Monitor dashboard snapshot.
         */
        fun computeAdminMetrics(
            allRooms: List<CallRoom>,
            telemetry: List<CallTelemetryEvent>,
            abuseReports: List<CallAbuseReport>,
            onlineUsersCount: Int,
            clusterCapacitySessions: Int = 100_000
        ): AdminCallMetricsSnapshot {
            val activeRooms = allRooms.filter { it.status in listOf("RINGING", "ACTIVE") }
            val activeVoice = activeRooms.count { !it.isVideoCall }
            val activeVideo = activeRooms.count { it.isVideoCall }
            val activeGroup = activeRooms.count { it.isGroupCall }
            val activeParticipants = activeRooms.sumOf { it.activeParticipantUids.size.coerceAtLeast(1) }

            val failedEvents = telemetry.filter { it.eventType in listOf("SETUP_FAILED", "ERROR") }
            val setupSamples = telemetry.filter { it.setupLatencyMs > 0L }
            val avgSetup = if (setupSamples.isNotEmpty()) setupSamples.map { it.setupLatencyMs }.average().toLong() else 0L
            val rttSamples = telemetry.filter { it.rttMs > 0L }
            val avgRtt = if (rttSamples.isNotEmpty()) rttSamples.map { it.rttMs }.average().toLong() else 0L
            val jitterSamples = telemetry.filter { it.jitterMs > 0L }
            val avgJitter = if (jitterSamples.isNotEmpty()) jitterSamples.map { it.jitterMs }.average().toLong() else 0L
            val avgLoss = if (telemetry.isNotEmpty()) telemetry.map { it.packetLossPct.toDouble() }.average() else 0.0
            val turnEvents = telemetry.count { it.usedTurnRelay }
            val turnRatePct = if (telemetry.isNotEmpty()) ((turnEvents * 100.0) / telemetry.size).toInt() else 0

            val regions = (activeRooms.map { it.sfuRegion.ifBlank { "global-auto" } } +
                telemetry.map { it.region.ifBlank { "global-auto" } })
                .distinct()
                .ifEmpty { listOf("us-east-1", "eu-central-1", "ap-south-1") }

            val regionalMetrics = regions.map { region ->
                val regActive = activeRooms.count { it.sfuRegion.ifBlank { "global-auto" } == region }
                val regEvents = telemetry.filter { it.region.ifBlank { "global-auto" } == region }
                val regSetup = regEvents.filter { it.setupLatencyMs > 0L }.map { it.setupLatencyMs }.average().takeIf { !it.isNaN() }?.toLong() ?: 0L
                val regRtt = regEvents.filter { it.rttMs > 0L }.map { it.rttMs }.average().takeIf { !it.isNaN() }?.toLong() ?: 0L
                val regTurnPct = if (regEvents.isNotEmpty()) ((regEvents.count { it.usedTurnRelay } * 100.0) / regEvents.size).toInt() else 0
                val regFailures = regEvents.count { it.eventType in listOf("SETUP_FAILED", "ERROR") }
                val status = when {
                    regEvents.isNotEmpty() && (regFailures * 100 / regEvents.size) >= 20 -> "DEGRADED"
                    regRtt >= 400L -> "HIGH_LATENCY"
                    else -> "HEALTHY"
                }
                RegionalCallMetric(region, regActive, regEvents.size, regSetup, regRtt, regTurnPct, status)
            }

            val failureRatePct = if (telemetry.isNotEmpty()) (failedEvents.size * 100) / telemetry.size else 0
            val mediaHealth = when {
                failureRatePct >= 15 -> "DEGRADED"
                VybesCallingConfig.isLiveKitSfuConfigured -> "SFU_OPERATIONAL"
                else -> "WEBRTC_P2P_ACTIVE"
            }
            val turnHealth = when {
                VybesCallingConfig.turnUrls.isEmpty() -> "STUN_ONLY_TURN_UNCONFIGURED"
                turnRatePct >= 80 -> "HIGH_RELAY_LOAD"
                else -> "OPERATIONAL"
            }
            val capacityPct = ((activeRooms.size.toDouble() / clusterCapacitySessions.coerceAtLeast(1).toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 100)

            return AdminCallMetricsSnapshot(
                activeCallsCount = activeRooms.size,
                activeVoiceCallsCount = activeVoice,
                activeVideoCallsCount = activeVideo,
                activeGroupCallsCount = activeGroup,
                onlineUsersCount = onlineUsersCount,
                totalActiveParticipants = activeParticipants,
                failedCallsCount = failedEvents.size,
                avgConnectionTimeMs = avgSetup,
                avgRttMs = avgRtt,
                avgJitterMs = avgJitter,
                avgPacketLossPct = avgLoss,
                turnFallbackRatePct = turnRatePct,
                mediaServerHealth = mediaHealth,
                turnPoolHealth = turnHealth,
                capacityUtilizationPct = capacityPct,
                regionalTraffic = regionalMetrics,
                recentErrors = failedEvents.take(20),
                openAbuseReportsCount = abuseReports.count { it.status == "OPEN" }
            )
        }
    }
}
