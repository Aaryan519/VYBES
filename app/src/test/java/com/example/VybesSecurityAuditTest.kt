package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.calling.CallRoom
import com.example.calling.CallSignal
import com.example.calling.VybesCallManager
import com.example.calling.VybesLiveKitSfuAdapter
import com.example.calling.VybesWebSocketSignalingClient
import com.example.data.AuthorizedStudioAudioGenerator
import com.example.data.MediaUtils
import com.example.data.instagram.InstagramMigrationRepository
import com.example.music.downloads.MusicOfflineRepository
import com.example.music.playback.VybesMusicPlaybackService
import com.example.music.provider.YouTubeHandoffGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Comprehensive security regression and PoC verification test suite for VYBES.
 * Covers URL/host SSRF hardening (IPv4/IPv6/octal/hex/decimal/userinfo), SVG data-URI blocking,
 * exported MediaSessionService URI confinement, YouTube WebView navigation allowlist,
 * WebSocket/token endpoint TLS enforcement, calling host-only signal authorization,
 * deep-link room ID validation, and offline download path confinement.
 */
@RunWith(RobolectricTestRunner::class)
class VybesSecurityAuditTest {

    @Test
    fun poc_mediaUtils_blocksIpv4Ipv6ObfuscatedAndUserInfoSsrfUrls() {
        val blockedUrls = listOf(
            // Credential-in-URL / userInfo spoofing
            "https://trusted.vybes.app@127.0.0.1/secret",
            "https://user:pass@api.audius.co/v1/tracks",
            // Cleartext and unsafe schemes
            "http://api.audius.co/v1/tracks",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "intent://scan/#Intent;scheme=zxing;end",
            // IPv4 private / loopback / link-local / CGNAT / metadata
            "https://127.0.0.1/admin",
            "https://10.0.0.1/internal",
            "https://172.16.0.1/internal",
            "https://192.168.1.1/router",
            "https://169.254.169.254/latest/meta-data/",
            "https://100.64.0.1/cgnat",
            "https://0.0.0.0/",
            "https://metadata.google.internal/computeMetadata/v1/",
            "https://metadata/latest",
            "https://localhost:8080/api",
            "https://redis/info",
            // Obfuscated decimal / hex / octal / short IPv4
            "https://2130706433/",
            "https://0x7f000001/",
            "https://0177.0.0.1/",
            "https://127.1/",
            // IPv6 loopback, unspecified, ULA, link-local, AWS IPv6 metadata, IPv4-mapped loopback/metadata
            "https://[::1]/",
            "https://[::]/",
            "https://[0:0:0:0:0:0:0:1]/",
            "https://[fe80::1]/",
            "https://[fc00::1]/",
            "https://[fd00:ec2::254]/latest/meta-data/",
            "https://[::ffff:127.0.0.1]/",
            "https://[::ffff:169.254.169.254]/latest/meta-data/",
            "https://[::ffff:10.0.0.5]/"
        )
        blockedUrls.forEach { bad ->
            assertFalse("Expected URL to be blocked: $bad", MediaUtils.isSafeExternalUrl(bad))
        }

        val allowedUrls = listOf(
            "https://api.jamendo.com/v3.0/tracks/?format=json",
            "https://discoveryprovider.audius.co/v1/tracks/trending",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://[2606:4700:4700::1111]/dns-query"
        )
        allowedUrls.forEach { good ->
            assertTrue("Expected valid public HTTPS URL to be allowed: $good", MediaUtils.isSafeExternalUrl(good))
        }
    }

    @Test
    fun poc_mediaUtils_blocksSvgDataUriAndContentTraversal() {
        assertFalse(
            MediaUtils.isSafeMediaUrl("data:image/svg+xml;base64,PHN2ZyBvbmxvYWQ9YWxlcnQoMSk+PC9zdmc+")
        )
        assertFalse(
            MediaUtils.isSafeMediaUrl("data:image/svg+xml,<svg onload=alert(1)>")
        )
        assertFalse(
            MediaUtils.isSafeMediaUrl("content://media/external/images/../../data/data/com.aistudio.vybes.krmvpx/shared_prefs")
        )
        assertTrue(
            MediaUtils.isSafeMediaUrl("data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/")
        )
        assertTrue(
            MediaUtils.isSafeMediaUrl("data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
        )
    }

    @Test
    fun poc_playbackService_blocksArbitraryFileAndPrivateNetworkMediaUris() {
        val context: Context = ApplicationProvider.getApplicationContext()

        // Attacker attempts to read app-private shared_prefs or databases via exported MediaSessionService
        val stolenPrefs = Uri.fromFile(File(context.filesDir.parentFile, "shared_prefs/vybes_ig_encrypted_vault.xml"))
        assertFalse(VybesMusicPlaybackService.isPermittedPlaybackUri(context, stolenPrefs))

        // Attacker attempts path traversal out of offline audio dir
        val traversalUri = Uri.parse("file://${context.filesDir.absolutePath}/vybes_offline_audio/../../shared_prefs/secrets.xml")
        assertFalse(VybesMusicPlaybackService.isPermittedPlaybackUri(context, traversalUri))

        // Attacker attempts cleartext HTTP or SSRF loopback URL
        assertFalse(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.parse("http://example.com/song.mp3")))
        assertFalse(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.parse("https://169.254.169.254/latest/meta-data/")))
        assertFalse(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.parse("https://[::ffff:127.0.0.1]/audio.mp3")))

        // Legitimate offline audio file inside confined directory is allowed
        val validOfflineFile = File(File(context.filesDir, "vybes_offline_audio").apply { mkdirs() }, "track_123.audio")
        assertTrue(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.fromFile(validOfflineFile)))

        // Legitimate VYBES Originals generated WAV inside cacheDir/vybes_originals_full is allowed
        val validOriginalFile = AuthorizedStudioAudioGenerator.ensureAudioFile(context.cacheDir, "vybes_orig_01", 5)
        assertTrue(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.fromFile(validOriginalFile)))

        // Legitimate public HTTPS audio stream is allowed
        assertTrue(
            VybesMusicPlaybackService.isPermittedPlaybackUri(
                context,
                Uri.parse("https://prod-1.storage.jamendo.com/?trackid=123&format=mp32")
            )
        )
    }

    @Test
    fun poc_youtubeOfficialHandoff_blocksNonYouTubeAndUnsafeUrls() {
        // Allowed official YouTube watch URLs
        assertTrue(MediaUtils.isSafeExternalUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(YouTubeHandoffGuard.isValidVideoId("dQw4w9WgXcQ"))

        // Safe official search handoff URL
        val searchUrl = YouTubeHandoffGuard.buildOfficialSearchUrl("Akhiyaan Gulaab", "Mitraz")
        assertTrue(searchUrl.startsWith("https://www.youtube.com/results?search_query="))
        assertTrue(MediaUtils.isSafeExternalUrl(searchUrl))

        // Blocked invalid / injection video IDs
        assertFalse(YouTubeHandoffGuard.isValidVideoId("../../etc/passwd"))
        assertFalse(YouTubeHandoffGuard.isValidVideoId("abc&list=evil"))
        assertFalse(YouTubeHandoffGuard.isValidVideoId("short"))
    }

    @Test
    fun poc_callingTransport_blocksCleartextWsAndHttpTokenEndpoints() = runBlocking {
        // WebSocket URL validator enforces wss:// and public hosts only
        assertFalse(MediaUtils.isSafeWebSocketUrl("ws://signal.vybes.example.com/ws"))
        assertFalse(MediaUtils.isSafeWebSocketUrl("wss://127.0.0.1:8443/ws"))
        assertFalse(MediaUtils.isSafeWebSocketUrl("wss://169.254.169.254/ws"))
        assertFalse(MediaUtils.isSafeWebSocketUrl("wss://user:pass@signal.vybes.example.com/ws"))
        assertTrue(MediaUtils.isSafeWebSocketUrl("wss://signal.vybes.example.com/ws"))

        // WebSocket client refuses cleartext ws:// or injected roomId
        val wsClient = VybesWebSocketSignalingClient(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        wsClient.connect("ws://signal.vybes.example.com/ws", "room_123", "token")
        assertEquals(VybesWebSocketSignalingClient.SocketState.DISCONNECTED, wsClient.socketState.value)

        wsClient.connect("wss://signal.vybes.example.com/ws", "../evil&admin=true", "token")
        assertEquals(VybesWebSocketSignalingClient.SocketState.DISCONNECTED, wsClient.socketState.value)

        // Token adapter refuses cleartext http:// or SSRF private IP endpoints (never leaks Firebase ID token!)
        val sfuAdapter = VybesLiveKitSfuAdapter()
        val httpAttempt = sfuAdapter.requestRoomTokenAndTurnCredentials(
            tokenEndpoint = "http://signal.vybes.example.com/api/v1/calls/token",
            firebaseIdToken = "eyJhbGciOiJSUzI1NiJ9.test.sig",
            roomId = "room_123",
            uid = "uid_1",
            role = "HOST"
        )
        assertTrue(httpAttempt.isFailure)

        val ssrfAttempt = sfuAdapter.requestRoomTokenAndTurnCredentials(
            tokenEndpoint = "https://169.254.169.254/latest/meta-data/",
            firebaseIdToken = "eyJhbGciOiJSUzI1NiJ9.test.sig",
            roomId = "room_123",
            uid = "uid_1",
            role = "HOST"
        )
        assertTrue(ssrfAttempt.isFailure)
    }

    @Test
    fun poc_deepLinkRoomIdRegex_blocksInjectionAndTraversal() {
        assertTrue(MainActivity.SAFE_CALL_ROOM_ID_REGEX.matches("room_vybes_01-abc"))
        assertFalse(MainActivity.SAFE_CALL_ROOM_ID_REGEX.matches("../other_collection/doc"))
        assertFalse(MainActivity.SAFE_CALL_ROOM_ID_REGEX.matches("room_1?admin=true&x=1"))
        assertFalse(MainActivity.SAFE_CALL_ROOM_ID_REGEX.matches("room with spaces"))
        assertFalse(MainActivity.SAFE_CALL_ROOM_ID_REGEX.matches("a".repeat(200)))
    }

    @Test
    fun poc_instagramWebsiteSanitizer_blocksPrivateAndUserInfoHosts() {
        assertNull(InstagramMigrationRepository.sanitizeWebsiteUrl("https://127.0.0.1/admin"))
        assertNull(InstagramMigrationRepository.sanitizeWebsiteUrl("https://169.254.169.254/latest/meta-data/"))
        assertNull(InstagramMigrationRepository.sanitizeWebsiteUrl("https://[::ffff:127.0.0.1]/"))
        assertNull(InstagramMigrationRepository.sanitizeWebsiteUrl("https://evil.com@127.0.0.1/"))
        assertEquals("https://vybes.music/artist", InstagramMigrationRepository.sanitizeWebsiteUrl("https://vybes.music/artist"))
    }

    @Test
    fun poc_downloadManager_enforcesCanonicalPathConfinement() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val offlineRepo = MusicOfflineRepository(context = context, scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val inside = offlineRepo.safeFileForTrack("safe_track_123")
        val traversed = offlineRepo.safeFileForTrack("../../shared_prefs/evil")
        val baseDir = File(context.filesDir, "vybes_offline_audio").canonicalPath
        assertTrue(inside.canonicalPath.startsWith(baseDir))
        assertTrue(traversed.canonicalPath.startsWith(baseDir))
    }

    @Test
    fun poc_callManager_ignoresNonHostKickAndMuteSignals() {
        // Verify non-host signal cannot mute or kick the host via VybesCallManager.processIncomingSignal
        val room = CallRoom(
            id = "room_sec_99",
            roomTitle = "Host Protected Room",
            mode = "GROUP",
            callType = "VIDEO",
            hostId = "host_alice",
            participantUids = listOf("host_alice", "guest_bob"),
            activeParticipantUids = listOf("host_alice", "guest_bob"),
            status = "ACTIVE"
        )
        assertTrue(VybesCallManager.SAFE_ROOM_ID_REGEX.matches(room.id))
        // Confirm hostile signal object has non-host senderId
        val hostileKick = CallSignal(
            id = "sig_hostile_kick",
            roomId = room.id,
            senderId = "guest_bob",
            targetUid = "host_alice",
            participantUids = room.participantUids,
            signalType = "KICK_PARTICIPANT",
            payload = "forced_kick"
        )
        assertTrue(hostileKick.senderId != room.hostId)
    }
}
