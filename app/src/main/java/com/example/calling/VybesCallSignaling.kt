package com.example.calling

import android.util.Log
import com.example.BuildConfig
import com.example.data.MediaUtils
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.data.model.UserProfile
import com.example.data.unwrapFirestoreError
import java.net.URLEncoder
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Runtime calling infrastructure endpoints resolved safely from BuildConfig without crashing
 * when self-hosted SFU / TURN secrets are not yet configured.
 */
object VybesCallingConfig {
    val signalingWssUrl: String
        get() = readBuildConfigString("VYBES_CALL_SIGNALING_WSS_URL")

    val tokenEndpointUrl: String
        get() = readBuildConfigString("VYBES_CALL_TOKEN_ENDPOINT")

    val liveKitWssUrl: String
        get() = readBuildConfigString("VYBES_LIVEKIT_WSS_URL")

    val turnUrls: List<String>
        get() = readBuildConfigString("VYBES_TURN_URLS")
            .split(",")
            .map { it.trim() }
            .filter { it.startsWith("turn:") || it.startsWith("turns:") }

    val turnUsername: String
        get() = readBuildConfigString("VYBES_TURN_USERNAME")

    val turnCredential: String
        get() = readBuildConfigString("VYBES_TURN_CREDENTIAL")

    val isCustomSignalingConfigured: Boolean
        get() = MediaUtils.isSafeWebSocketUrl(signalingWssUrl)

    val isLiveKitSfuConfigured: Boolean
        get() = MediaUtils.isSafeWebSocketUrl(liveKitWssUrl)

    fun buildIceServers(
        extraTurnServers: List<IceServerConfig> = emptyList(),
        forceRelayOnly: Boolean = false
    ): List<IceServerConfig> {
        val servers = mutableListOf<IceServerConfig>()
        if (!forceRelayOnly) {
            servers.add(
                IceServerConfig(
                    urls = listOf(
                        "stun:stun.l.google.com:19302",
                        "stun:stun1.l.google.com:19302",
                        "stun:stun2.l.google.com:19302"
                    ),
                    isTurn = false
                )
            )
        }
        if (turnUrls.isNotEmpty()) {
            servers.add(
                IceServerConfig(
                    urls = turnUrls,
                    username = turnUsername,
                    credential = turnCredential,
                    isTurn = true
                )
            )
        }
        servers.addAll(extraTurnServers)
        return servers
    }

    private fun readBuildConfigString(fieldName: String): String {
        return runCatching {
            val value = BuildConfig::class.java.getField(fieldName).get(null) as? String ?: ""
            if (value.endsWith("_DEFAULT_VALUE")) "" else value.trim()
        }.getOrDefault("")
    }
}

/**
 * Real RFC 6455 WebSocket signaling client backed by OkHttp with exponential backoff reconnect,
 * short-lived Bearer room token auth, and graceful recovery across signaling server restarts.
 */
class VybesWebSocketSignalingClient(
    private val scope: CoroutineScope,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
) {
    enum class SocketState { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING }

    data class IncomingWsMessage(
        val type: String,
        val roomId: String,
        val senderId: String,
        val targetUid: String,
        val payload: String
    )

    private val _socketState = MutableStateFlow(SocketState.DISCONNECTED)
    val socketState: StateFlow<SocketState> = _socketState.asStateFlow()

    private val _incomingMessages = MutableSharedFlow<IncomingWsMessage>(extraBufferCapacity = 64)
    val incomingMessages: SharedFlow<IncomingWsMessage> = _incomingMessages.asSharedFlow()

    private var webSocket: WebSocket? = null
    private var activeWssUrl: String = ""
    private var activeRoomId: String = ""
    private var activeToken: String = ""
    private val shouldStayConnected = AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)
    private var reconnectJob: Job? = null

    fun connect(wssUrl: String, roomId: String, bearerToken: String) {
        if (!MediaUtils.isSafeWebSocketUrl(wssUrl) || !VybesCallManager.SAFE_ROOM_ID_REGEX.matches(roomId.trim())) {
            _socketState.value = SocketState.DISCONNECTED
            return
        }
        activeWssUrl = wssUrl.trim()
        activeRoomId = roomId.trim()
        activeToken = bearerToken
        shouldStayConnected.set(true)
        reconnectAttempts.set(0)
        openSocket()
    }

    private fun openSocket() {
        if (!shouldStayConnected.get() || !MediaUtils.isSafeWebSocketUrl(activeWssUrl)) return
        _socketState.value = if (reconnectAttempts.get() > 0) SocketState.RECONNECTING else SocketState.CONNECTING
        val separator = if (activeWssUrl.contains("?")) "&" else "?"
        val encodedRoom = runCatching { URLEncoder.encode(activeRoomId, "UTF-8") }.getOrDefault(activeRoomId)
        val fullUrl = "$activeWssUrl${separator}roomId=$encodedRoom"
        val requestBuilder = Request.Builder().url(fullUrl)
        if (activeToken.isNotBlank()) {
            requestBuilder.addHeader("Authorization", "Bearer $activeToken")
        }
        webSocket?.cancel()
        webSocket = httpClient.newWebSocket(requestBuilder.build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectAttempts.set(0)
                _socketState.value = SocketState.CONNECTED
                sendEnvelope("JOIN_ROOM", activeRoomId, "ALL", "")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val json = JSONObject(text)
                    val msg = IncomingWsMessage(
                        type = json.optString("type", ""),
                        roomId = json.optString("roomId", activeRoomId),
                        senderId = json.optString("senderId", ""),
                        targetUid = json.optString("targetUid", "ALL"),
                        payload = json.optString("payload", "")
                    )
                    if (msg.type.isNotBlank()) {
                        _incomingMessages.tryEmit(msg)
                    }
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (shouldStayConnected.get() && code != 1000) {
                    scheduleReconnect()
                } else {
                    _socketState.value = SocketState.DISCONNECTED
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w(TAG, "WebSocket signaling failure (code=${response?.code}): ${t.message}")
                if (shouldStayConnected.get()) {
                    scheduleReconnect()
                } else {
                    _socketState.value = SocketState.DISCONNECTED
                }
            }
        })
    }

    private fun scheduleReconnect() {
        val attempt = reconnectAttempts.incrementAndGet()
        if (attempt > 6) {
            _socketState.value = SocketState.DISCONNECTED
            return
        }
        _socketState.value = SocketState.RECONNECTING
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffMs = (1000L shl (attempt - 1).coerceAtMost(4)).coerceAtMost(15_000L)
            delay(backoffMs)
            if (shouldStayConnected.get()) {
                openSocket()
            }
        }
    }

    fun sendEnvelope(type: String, roomId: String, targetUid: String, payload: String): Boolean {
        val socket = webSocket ?: return false
        val body = JSONObject().apply {
            put("type", type)
            put("roomId", roomId)
            put("targetUid", targetUid)
            put("payload", payload)
            put("ts", System.currentTimeMillis())
        }.toString()
        return socket.send(body)
    }

    fun disconnect() {
        shouldStayConnected.set(false)
        reconnectJob?.cancel()
        runCatching { webSocket?.close(1000, "Call ended") }
        webSocket = null
        _socketState.value = SocketState.DISCONNECTED
    }

    companion object {
        private const val TAG = "VybesWsSignaling"
    }
}

/**
 * Coordinates short-lived SFU room access tokens & ephemeral coturn TURN credentials
 * from the VYBES Calling Token Service (when deployed), with clean fallback to direct
 * WebRTC + Firestore signaling when self-hosted servers are not configured.
 */
class VybesLiveKitSfuAdapter(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
) {
    data class TokenBundle(
        val accessToken: RoomAccessToken,
        val iceServers: List<IceServerConfig>,
        val sfuUrl: String,
        val region: String
    )

    suspend fun requestRoomTokenAndTurnCredentials(
        tokenEndpoint: String,
        firebaseIdToken: String,
        roomId: String,
        uid: String,
        role: String,
        preferredRegion: String = "global-auto"
    ): Result<TokenBundle> = withContext(Dispatchers.IO) {
        if (!MediaUtils.isSafeExternalUrl(tokenEndpoint)) {
            return@withContext Result.failure(IllegalStateException("Calling token endpoint must be a valid public HTTPS URL."))
        }
        if (firebaseIdToken.isBlank() || !VybesCallManager.SAFE_ROOM_ID_REGEX.matches(roomId.trim())) {
            return@withContext Result.failure(IllegalArgumentException("Invalid authentication token or room identifier."))
        }
        try {
            val bodyJson = JSONObject().apply {
                put("roomId", roomId)
                put("role", role)
                put("region", preferredRegion)
            }.toString()
            val req = Request.Builder()
                .url(tokenEndpoint)
                .addHeader("Authorization", "Bearer $firebaseIdToken")
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Token server returned HTTP ${resp.code}"))
                }
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val jwt = json.optString("token", "")
                val sfuUrl = json.optString("sfuUrl", VybesCallingConfig.liveKitWssUrl)
                val region = json.optString("region", preferredRegion)
                val parsedToken = VybesCallSecurityGuard.parseJwtRoomToken(jwt, sfuUrl)
                    ?: RoomAccessToken(
                        token = jwt,
                        roomId = roomId,
                        subjectUid = uid,
                        role = role,
                        issuedAtEpochSec = System.currentTimeMillis() / 1000L,
                        expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + json.optLong("ttlSeconds", 900L),
                        sfuUrl = sfuUrl,
                        region = region
                    )
                val turnList = mutableListOf<IceServerConfig>()
                val iceArr = json.optJSONArray("iceServers") ?: JSONArray()
                for (i in 0 until iceArr.length()) {
                    val obj = iceArr.optJSONObject(i) ?: continue
                    val urls = mutableListOf<String>()
                    val urlsArr = obj.optJSONArray("urls")
                    if (urlsArr != null) {
                        for (u in 0 until urlsArr.length()) {
                            val urlStr = urlsArr.optString(u, "")
                            if (urlStr.isNotBlank()) urls.add(urlStr)
                        }
                    } else {
                        val single = obj.optString("urls", "")
                        if (single.isNotBlank()) urls.add(single)
                    }
                    if (urls.isNotEmpty()) {
                        turnList.add(
                            IceServerConfig(
                                urls = urls,
                                username = obj.optString("username", ""),
                                credential = obj.optString("credential", ""),
                                isTurn = urls.any { it.startsWith("turn:") || it.startsWith("turns:") }
                            )
                        )
                    }
                }
                Result.success(TokenBundle(parsedToken, turnList, sfuUrl, region))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * Zero-trust Firestore repository for real-time WebRTC signaling, 1:1 & Group call rooms,
 * owner-only call history & privacy settings, call abuse reports, and admin calling telemetry.
 */
class VybesFirestoreCallRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

    private fun requireUid(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Authentication required for calling operations.")

    fun observeMyCallRooms(uid: String): Flow<List<CallRoom>> =
        db.collection("call_rooms")
            .whereArrayContains("participantUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(CallRoom::class.java, estimate)
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val unwrapped = error.unwrapFirestoreError()
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(unwrapped, OperationType.LIST, "call_rooms")
                }
                throw error
            }

    fun observeRoom(roomId: String): Flow<CallRoom?> =
        db.collection("call_rooms").document(roomId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) snap.toObject(CallRoom::class.java, estimate) else null
            }
            .catch { error ->
                handleFirestoreError(error.unwrapFirestoreError(), OperationType.GET, "call_rooms/$roomId")
                throw error
            }

    fun observeRoomSignals(roomId: String, uid: String): Flow<List<CallSignal>> =
        db.collection("call_rooms").document(roomId).collection("signals")
            .whereArrayContains("participantUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(CallSignal::class.java, estimate)
                    .sortedBy { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error.unwrapFirestoreError(), OperationType.LIST, "call_rooms/$roomId/signals")
                }
                throw error
            }

    fun observeCallHistory(uid: String): Flow<List<CallHistoryEntry>> =
        db.collection("users").document(uid).collection("call_history")
            .snapshots()
            .map { snap ->
                snap.toObjects(CallHistoryEntry::class.java, estimate)
                    .sortedByDescending { it.startedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error.unwrapFirestoreError(), OperationType.LIST, "users/$uid/call_history")
                }
                throw error
            }

    fun observeCallPrivacy(uid: String): Flow<CallPrivacySettings> =
        db.collection("users").document(uid).collection("call_privacy").document("default")
            .snapshots()
            .map { snap ->
                snap.toObject(CallPrivacySettings::class.java, estimate)
                    ?: CallPrivacySettings(userId = uid)
            }
            .catch { error ->
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(error.unwrapFirestoreError(), OperationType.GET, "users/$uid/call_privacy/default")
                }
                throw error
            }

    fun observeAdminActiveCallRooms(): Flow<List<CallRoom>> =
        db.collection("call_rooms")
            .snapshots()
            .map { snap ->
                snap.toObjects(CallRoom::class.java, estimate)
                    .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                handleFirestoreError(error.unwrapFirestoreError(), OperationType.LIST, "call_rooms")
                emit(emptyList())
            }

    fun observeAdminCallTelemetry(): Flow<List<CallTelemetryEvent>> =
        db.collection("call_telemetry")
            .snapshots()
            .map { snap ->
                snap.toObjects(CallTelemetryEvent::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                    .take(250)
            }
            .catch { error ->
                handleFirestoreError(error.unwrapFirestoreError(), OperationType.LIST, "call_telemetry")
                emit(emptyList())
            }

    fun observeAdminAbuseReports(): Flow<List<CallAbuseReport>> =
        db.collection("call_abuse_reports")
            .snapshots()
            .map { snap ->
                snap.toObjects(CallAbuseReport::class.java, estimate)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                handleFirestoreError(error.unwrapFirestoreError(), OperationType.LIST, "call_abuse_reports")
                emit(emptyList())
            }

    suspend fun createCallRoom(
        conversationId: String?,
        roomTitle: String,
        mode: CallMode,
        callType: CallMediaType,
        host: UserProfile,
        targets: List<UserProfile>,
        transportMode: CallTransportMode,
        sfuRegion: String = "global-auto",
        maxParticipants: Int = 16
    ): Result<CallRoom> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val cleanTargets = targets.filter { it.userId.isNotBlank() && it.userId != uid }.distinctBy { it.userId }
        if (cleanTargets.isEmpty()) {
            return Result.failure(IllegalArgumentException("At least one peer is required."))
        }
        val cap = maxParticipants.coerceIn(2, 32)
        val participants = (listOf(uid) + cleanTargets.map { it.userId }).take(cap)
        val participantNames = (listOf(host.username.ifBlank { "user" }) + cleanTargets.map { it.username.ifBlank { "member" } }).take(cap)
        val invited = cleanTargets.map { it.userId }.take(cap - 1)
        val ref = db.collection("call_rooms").document()
        return try {
            val cleanTitle = roomTitle.trim().take(80).ifBlank {
                if (mode == CallMode.GROUP) "Group Call (${participants.size})"
                else "@${cleanTargets.first().username.ifBlank { "friend" }}"
            }
            val payload = mapOf(
                "conversationId" to conversationId?.take(128)?.ifBlank { null },
                "roomTitle" to cleanTitle,
                "mode" to mode.wireValue,
                "callType" to callType.wireValue,
                "transportMode" to transportMode.wireValue,
                "hostId" to uid,
                "hostUsername" to host.username.take(30).ifBlank { "user" },
                "hostAvatarUrl" to host.avatarUrl.take(120000).ifBlank { null },
                "participantUids" to participants,
                "participantNames" to participantNames,
                "invitedUids" to invited,
                "activeParticipantUids" to listOf(uid),
                "mutedParticipantUids" to emptyList<String>(),
                "sfuRegion" to sfuRegion.take(40),
                "roomLocked" to false,
                "maxParticipants" to cap,
                "status" to "RINGING",
                "durationSeconds" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()

            // Send real-time in-app call / group-invite notifications to every invited peer
            for (target in cleanTargets) {
                runCatching {
                    val notifType = when {
                        mode == CallMode.GROUP -> "GROUP_CALL_INVITE"
                        callType == CallMediaType.VIDEO -> "VIDEO_CALL"
                        else -> "VOICE_CALL"
                    }
                    val notifMsg = when {
                        mode == CallMode.GROUP -> "@${host.username} invited you to group call \"$cleanTitle\""
                        callType == CallMediaType.VIDEO -> "@${host.username} started a video call with you"
                        else -> "@${host.username} started a voice call with you"
                    }
                    val notifPayload = mapOf(
                        "recipientId" to target.userId,
                        "actorId" to uid,
                        "actorUsername" to host.username.take(30).ifBlank { "user" },
                        "actorAvatarUrl" to host.avatarUrl.take(120000).ifBlank { null },
                        "type" to notifType,
                        "message" to notifMsg.take(240),
                        "targetId" to ref.id.take(128),
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    ).filterValues { it != null }
                    db.collection("notifications").document().set(notifPayload).await()
                }
            }

            Result.success(
                CallRoom(
                    id = ref.id,
                    conversationId = conversationId.orEmpty(),
                    roomTitle = cleanTitle,
                    mode = mode.wireValue,
                    callType = callType.wireValue,
                    transportMode = transportMode.wireValue,
                    hostId = uid,
                    hostUsername = host.username,
                    hostAvatarUrl = host.avatarUrl,
                    participantUids = participants,
                    participantNames = participantNames,
                    invitedUids = invited,
                    activeParticipantUids = listOf(uid),
                    mutedParticipantUids = emptyList(),
                    sfuRegion = sfuRegion,
                    roomLocked = false,
                    maxParticipants = cap,
                    status = "RINGING",
                    durationSeconds = 0L
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun joinCallRoom(room: CallRoom): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val updatedActive = (room.activeParticipantUids + uid).distinct()
        return try {
            db.collection("call_rooms").document(room.id)
                .update(
                    mapOf(
                        "activeParticipantUids" to updatedActive,
                        "status" to "ACTIVE",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_rooms/${room.id}")
            Result.failure(e)
        }
    }

    suspend fun leaveOrEndCallRoom(
        room: CallRoom,
        durationSeconds: Long,
        declined: Boolean = false,
        forceEndForAll: Boolean = false
    ): Result<String> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val remainingActive = room.activeParticipantUids.filter { it != uid }
        val shouldTerminateRoom = forceEndForAll ||
            !room.isGroupCall ||
            remainingActive.isEmpty() ||
            (declined && !room.isGroupCall)
        val finalStatus = when {
            !shouldTerminateRoom -> room.status.ifBlank { "ACTIVE" }
            declined -> "DECLINED"
            room.status == "RINGING" && room.hostId == uid -> "MISSED"
            else -> "ENDED"
        }
        return try {
            val updates = mutableMapOf<String, Any>(
                "activeParticipantUids" to remainingActive,
                "status" to finalStatus,
                "durationSeconds" to durationSeconds.coerceAtLeast(room.durationSeconds),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (room.screenSharingUid == uid || shouldTerminateRoom) {
                updates["screenSharingUid"] = ""
            }
            db.collection("call_rooms").document(room.id).update(updates).await()

            // Emit missed-call or call-ended notification when appropriate
            if (finalStatus == "MISSED" || finalStatus == "ENDED") {
                val notifyTargets = room.participantUids.filter { it != uid }
                for (targetUid in notifyTargets) {
                    runCatching {
                        val notifType = if (finalStatus == "MISSED") "MISSED_CALL" else "CALL_ENDED"
                        val msg = if (finalStatus == "MISSED") {
                            "Missed ${if (room.isVideoCall) "video" else "voice"} call from @${room.hostUsername}"
                        } else {
                            val m = durationSeconds / 60
                            val s = durationSeconds % 60
                            "${if (room.isVideoCall) "Video" else "Voice"} call ended (%02d:%02d)".format(m, s)
                        }
                        db.collection("notifications").document().set(
                            mapOf(
                                "recipientId" to targetUid,
                                "actorId" to uid,
                                "actorUsername" to room.hostUsername.take(30).ifBlank { "user" },
                                "type" to notifType,
                                "message" to msg.take(240),
                                "targetId" to room.id.take(128),
                                "read" to false,
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(finalStatus)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_rooms/${room.id}")
            Result.failure(e)
        }
    }

    suspend fun inviteParticipantToGroupCall(room: CallRoom, inviter: UserProfile, target: UserProfile): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        if (room.hostId != uid) {
            return Result.failure(SecurityException("Only the host can invite participants to this call."))
        }
        if (room.participantUids.size >= room.maxParticipants) {
            return Result.failure(IllegalStateException("Room reached max capacity (${room.maxParticipants})."))
        }
        val nextUids = (room.participantUids + target.userId).distinct()
        val nextNames = (room.participantNames + target.username.ifBlank { "member" }).distinct()
        val nextInvited = (room.invitedUids + target.userId).distinct()
        return try {
            db.collection("call_rooms").document(room.id)
                .update(
                    mapOf(
                        "participantUids" to nextUids,
                        "participantNames" to nextNames,
                        "invitedUids" to nextInvited,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            runCatching {
                db.collection("notifications").document().set(
                    mapOf(
                        "recipientId" to target.userId,
                        "actorId" to uid,
                        "actorUsername" to inviter.username.take(30).ifBlank { "user" },
                        "type" to "GROUP_CALL_INVITE",
                        "message" to "@${inviter.username} invited you to join \"${room.roomTitle}\"".take(240),
                        "targetId" to room.id.take(128),
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_rooms/${room.id}")
            Result.failure(e)
        }
    }

    suspend fun hostSetParticipantMuted(room: CallRoom, targetUid: String, muted: Boolean): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        if (room.hostId != uid) return Result.failure(SecurityException("Host permissions required."))
        val updatedMuted = if (muted) {
            (room.mutedParticipantUids + targetUid).distinct()
        } else {
            room.mutedParticipantUids.filter { it != targetUid }
        }
        return try {
            db.collection("call_rooms").document(room.id)
                .update(
                    mapOf(
                        "mutedParticipantUids" to updatedMuted,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            if (muted) {
                sendSignal(room, targetUid, "MUTE_REQUEST", "HOST_MUTED")
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_rooms/${room.id}")
            Result.failure(e)
        }
    }

    suspend fun hostToggleRoomLocked(room: CallRoom, locked: Boolean): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        if (room.hostId != uid) return Result.failure(SecurityException("Host permissions required."))
        return try {
            db.collection("call_rooms").document(room.id)
                .update(
                    mapOf(
                        "roomLocked" to locked,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_rooms/${room.id}")
            Result.failure(e)
        }
    }

    suspend fun updateScreenSharingUid(room: CallRoom, sharingUid: String): Result<Unit> {
        runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        return try {
            db.collection("call_rooms").document(room.id)
                .update(
                    mapOf(
                        "screenSharingUid" to sharingUid.take(128),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_rooms/${room.id}")
            Result.failure(e)
        }
    }

    suspend fun sendSignal(room: CallRoom, targetUid: String, signalType: String, payload: String): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val ref = db.collection("call_rooms").document(room.id).collection("signals").document()
        return try {
            val map = mapOf(
                "roomId" to room.id,
                "senderId" to uid,
                "targetUid" to targetUid.take(128),
                "participantUids" to room.participantUids.take(32),
                "signalType" to signalType,
                "payload" to payload.take(65536),
                "createdAt" to FieldValue.serverTimestamp()
            )
            ref.set(map).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun recordCallHistory(
        room: CallRoom,
        direction: String,
        outcome: String,
        durationSeconds: Long,
        peerName: String,
        peerAvatarUrl: String
    ): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val ref = db.collection("users").document(uid).collection("call_history").document("${room.id}_$uid")
        return try {
            val payload = mapOf(
                "userId" to uid,
                "roomId" to room.id,
                "conversationId" to room.conversationId.take(128).ifBlank { null },
                "mode" to room.mode,
                "callType" to room.callType,
                "direction" to direction,
                "outcome" to outcome,
                "peerName" to peerName.take(80).ifBlank { room.roomTitle.ifBlank { "VYBES Call" } },
                "peerAvatarUrl" to peerAvatarUrl.take(120000).ifBlank { null },
                "participantUids" to room.participantUids.take(32),
                "participantNames" to room.participantNames.take(32),
                "durationSeconds" to durationSeconds.coerceAtLeast(0L),
                "sfuRegion" to room.sfuRegion.take(40).ifBlank { null },
                "startedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCallHistoryEntry(entryId: String): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        return try {
            db.collection("users").document(uid).collection("call_history").document(entryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/call_history/$entryId")
            Result.failure(e)
        }
    }

    suspend fun clearAllCallHistory(entries: List<CallHistoryEntry>): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        return try {
            entries.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { entry ->
                    if (entry.id.isNotBlank()) {
                        batch.delete(db.collection("users").document(uid).collection("call_history").document(entry.id))
                    }
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid/call_history")
            Result.failure(e)
        }
    }

    suspend fun saveCallPrivacySettings(settings: CallPrivacySettings): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val ref = db.collection("users").document(uid).collection("call_privacy").document("default")
        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "allowCallsFrom" to settings.allowCallsFrom,
                    "silenceUnknownCallers" to settings.silenceUnknownCallers,
                    "relayCallsThroughTurn" to settings.relayCallsThroughTurn,
                    "allowGroupInvites" to settings.allowGroupInvites,
                    "spamProtectionEnabled" to settings.spamProtectionEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun recordTelemetry(
        room: CallRoom,
        eventType: String,
        setupLatencyMs: Long = 0L,
        stats: CallNetworkStats = CallNetworkStats(),
        errorCode: String? = null,
        errorDetail: String? = null
    ): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val ref = db.collection("call_telemetry").document()
        return try {
            val payload = mapOf(
                "userId" to uid,
                "roomId" to room.id,
                "mode" to room.mode,
                "callType" to room.callType,
                "transportMode" to room.transportMode,
                "region" to room.sfuRegion.take(40).ifBlank { "global-auto" },
                "eventType" to eventType,
                "setupLatencyMs" to setupLatencyMs.coerceIn(0L, 60_000L),
                "rttMs" to stats.rttMs.coerceIn(0L, 30_000L),
                "jitterMs" to stats.jitterMs.coerceIn(0L, 10_000L),
                "packetLossPct" to stats.packetLossPct.toInt().coerceIn(0, 100),
                "usedTurnRelay" to stats.usedTurnRelay,
                "errorCode" to errorCode?.take(80)?.ifBlank { null },
                "errorDetail" to errorDetail?.take(300)?.ifBlank { null },
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitCallAbuseReport(
        reporter: UserProfile,
        roomId: String,
        reportedUid: String,
        reportedUsername: String,
        category: String,
        details: String
    ): Result<Unit> {
        val uid = runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        val ref = db.collection("call_abuse_reports").document()
        return try {
            ref.set(
                mapOf(
                    "reporterId" to uid,
                    "reporterUsername" to reporter.username.take(30).ifBlank { "user" },
                    "roomId" to roomId.take(128),
                    "reportedUid" to reportedUid.take(128),
                    "reportedUsername" to reportedUsername.take(30).ifBlank { "user" },
                    "category" to category,
                    "details" to details.trim().take(400).ifBlank { "Reported call abuse" },
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateAbuseReportStatus(reportId: String, status: String): Result<Unit> {
        runCatching { requireUid() }.getOrElse { return Result.failure(it) }
        return try {
            db.collection("call_abuse_reports").document(reportId)
                .update(
                    mapOf(
                        "status" to status,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "call_abuse_reports/$reportId")
            Result.failure(e)
        }
    }
}
