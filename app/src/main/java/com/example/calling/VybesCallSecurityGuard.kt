package com.example.calling

import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Security, privacy, anti-spam, and authorization guard for VYBES Calling.
 * Enforces:
 * - Authenticated caller verification
 * - Short-lived room access token validation & expiration
 * - Sliding-window rate limiting & spam-call burst protection
 * - Blocked-user and call-privacy policy enforcement
 * - Group participant capacity limits (configurable up to 32)
 */
class VybesCallSecurityGuard(
    private val maxCallsPerMinute: Int = 8,
    private val spamBurstThresholdPer5Min: Int = 15,
    private val defaultMaxGroupParticipants: Int = 16,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val callInitiationTimestamps = ConcurrentHashMap<String, MutableList<Long>>()
    private val targetCallTimestamps = ConcurrentHashMap<String, MutableList<Long>>()

    data class AccessDecision(
        val allowed: Boolean,
        val code: String,
        val reason: String
    )

    fun evaluateCallInitiation(
        callerUid: String,
        calleeUids: List<String>,
        blockedByCallerUids: Set<String>,
        blockedCallerByCalleeUids: Set<String>,
        calleePrivacy: CallPrivacySettings? = null,
        callerFollowsCallee: Boolean = true,
        isGroupCall: Boolean = false,
        maxParticipants: Int = defaultMaxGroupParticipants
    ): AccessDecision {
        if (callerUid.isBlank()) {
            return AccessDecision(false, "UNAUTHENTICATED", "Sign in with Google before starting a call.")
        }
        val cleanTargets = calleeUids.filter { it.isNotBlank() && it != callerUid }.distinct()
        if (cleanTargets.isEmpty()) {
            return AccessDecision(false, "INVALID_PARTICIPANTS", "Select at least one participant to call.")
        }
        val totalCount = cleanTargets.size + 1
        val cap = maxParticipants.coerceIn(2, 32)
        if (totalCount > cap) {
            return AccessDecision(false, "PARTICIPANT_LIMIT_EXCEEDED", "Group calls support up to $cap participants per room.")
        }
        if (cleanTargets.any { it in blockedByCallerUids }) {
            return AccessDecision(false, "USER_BLOCKED_BY_CALLER", "Unblock this user before placing a call.")
        }
        if (cleanTargets.any { it in blockedCallerByCalleeUids }) {
            return AccessDecision(false, "BLOCKED_BY_RECIPIENT", "This user is not accepting calls from your account.")
        }
        if (calleePrivacy != null) {
            if (isGroupCall && !calleePrivacy.allowGroupInvites) {
                return AccessDecision(false, "GROUP_INVITES_DISABLED", "Recipient has disabled group call invitations.")
            }
            when (calleePrivacy.allowCallsFrom) {
                "NOBODY" -> return AccessDecision(false, "CALLS_DISABLED", "Recipient has disabled incoming calls.")
                "FOLLOWERS", "CONTACTS_ONLY" -> if (!callerFollowsCallee) {
                    return AccessDecision(false, "PRIVACY_RESTRICTED", "Recipient only accepts calls from followers or contacts.")
                }
            }
        }

        // Sliding-window rate limiting
        val now = clockMs()
        val callerWindow = callInitiationTimestamps.computeIfAbsent(callerUid) { mutableListOf() }
        synchronized(callerWindow) {
            callerWindow.removeAll { now - it > 60_000L }
            if (callerWindow.size >= maxCallsPerMinute) {
                return AccessDecision(false, "RATE_LIMITED", "Too many call attempts. Please wait a minute and try again.")
            }
            callerWindow.add(now)
        }

        // Spam-call burst prevention against a specific recipient
        for (target in cleanTargets) {
            val pairKey = "$callerUid->$target"
            val pairWindow = targetCallTimestamps.computeIfAbsent(pairKey) { mutableListOf() }
            synchronized(pairWindow) {
                pairWindow.removeAll { now - it > 300_000L }
                if (pairWindow.size >= spamBurstThresholdPer5Min) {
                    return AccessDecision(false, "SPAM_BURST_BLOCKED", "Repeated call attempts temporarily restricted for anti-spam protection.")
                }
                pairWindow.add(now)
            }
        }

        return AccessDecision(true, "ALLOWED", "Authorized")
    }

    fun evaluateRoomJoin(
        uid: String,
        room: CallRoom,
        accessToken: RoomAccessToken? = null
    ): AccessDecision {
        if (uid.isBlank()) {
            return AccessDecision(false, "UNAUTHENTICATED", "Authentication required to join call.")
        }
        if (room.status in listOf("ENDED", "DECLINED", "MISSED")) {
            return AccessDecision(false, "ROOM_CLOSED", "This call has already ended.")
        }
        val isInvitedOrMember = uid in room.participantUids || uid in room.invitedUids || uid == room.hostId
        if (!isInvitedOrMember) {
            return AccessDecision(false, "UNAUTHORIZED_ROOM_ACCESS", "You are not authorized to join this call room.")
        }
        if (room.roomLocked && uid !in room.activeParticipantUids && uid != room.hostId) {
            return AccessDecision(false, "ROOM_LOCKED", "The host has locked this group call.")
        }
        if (room.activeParticipantUids.size >= room.maxParticipants && uid !in room.activeParticipantUids) {
            return AccessDecision(false, "ROOM_FULL", "This group call has reached its ${room.maxParticipants}-participant limit.")
        }
        if (accessToken != null) {
            val tokenCheck = validateRoomToken(accessToken, expectedRoomId = room.id, expectedUid = uid)
            if (!tokenCheck.allowed) return tokenCheck
        }
        return AccessDecision(true, "ALLOWED", "Room join authorized")
    }

    fun evaluateHostAction(actorUid: String, room: CallRoom, isAdmin: Boolean = false): AccessDecision {
        if (actorUid.isBlank()) {
            return AccessDecision(false, "UNAUTHENTICATED", "Authentication required.")
        }
        if (actorUid != room.hostId && !isAdmin) {
            return AccessDecision(false, "HOST_PERMISSION_REQUIRED", "Only the call host can perform this moderation action.")
        }
        return AccessDecision(true, "ALLOWED", "Host action authorized")
    }

    fun validateRoomToken(
        token: RoomAccessToken,
        expectedRoomId: String,
        expectedUid: String,
        nowEpochSec: Long = clockMs() / 1000L
    ): AccessDecision {
        if (token.token.isBlank()) {
            return AccessDecision(false, "MISSING_TOKEN", "Missing room access token.")
        }
        if (token.roomId != expectedRoomId || token.subjectUid != expectedUid) {
            return AccessDecision(false, "TOKEN_SCOPE_MISMATCH", "Room token does not match the requested room or user.")
        }
        if (token.isExpired(nowEpochSec)) {
            return AccessDecision(false, "TOKEN_EXPIRED", "Room access token expired. Requesting fresh token.")
        }
        if (token.expiresAtEpochSec - token.issuedAtEpochSec > 3600L) {
            return AccessDecision(false, "TOKEN_TTL_EXCESSIVE", "Room access tokens must be short-lived (<= 60 minutes).")
        }
        return AccessDecision(true, "TOKEN_VALID", "Valid short-lived room token")
    }

    fun resetRateLimitsForTesting() {
        callInitiationTimestamps.clear()
        targetCallTimestamps.clear()
    }

    companion object {
        /**
         * Parses a standard JWT room token payload without logging secrets and validates expiry.
         */
        fun parseJwtRoomToken(jwt: String, sfuUrl: String = ""): RoomAccessToken? {
            val parts = jwt.split(".")
            if (parts.size != 3) return null
            return runCatching {
                val decoded = String(
                    Base64.decode(parts[1], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
                    StandardCharsets.UTF_8
                )
                val json = JSONObject(decoded)
                val sub = json.optString("sub", "")
                val room = json.optString("room", json.optJSONObject("video")?.optString("room", "") ?: "")
                val role = json.optString("role", "PARTICIPANT")
                val iat = json.optLong("iat", 0L)
                val exp = json.optLong("exp", 0L)
                val region = json.optString("region", "global-auto")
                if (sub.isBlank() || room.isBlank() || exp <= 0L) return null
                RoomAccessToken(
                    token = jwt,
                    roomId = room,
                    subjectUid = sub,
                    role = role,
                    issuedAtEpochSec = iat,
                    expiresAtEpochSec = exp,
                    sfuUrl = sfuUrl,
                    region = region
                )
            }.getOrNull()
        }

        /**
         * Verifies HMAC-SHA256 JWT signature (used in tests and backend verification).
         */
        fun verifyHmacSha256Jwt(jwt: String, secret: String): Boolean {
            val parts = jwt.split(".")
            if (parts.size != 3 || secret.isBlank()) return false
            return runCatching {
                val signingInput = "${parts[0]}.${parts[1]}"
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
                val expectedSig = Base64.encodeToString(
                    mac.doFinal(signingInput.toByteArray(StandardCharsets.UTF_8)),
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
                constantTimeEquals(expectedSig, parts[2])
            }.getOrDefault(false)
        }

        private fun constantTimeEquals(a: String, b: String): Boolean {
            if (a.length != b.length) return false
            var diff = 0
            for (i in a.indices) {
                diff = diff or (a[i].code xor b[i].code)
            }
            return diff == 0
        }
    }
}
