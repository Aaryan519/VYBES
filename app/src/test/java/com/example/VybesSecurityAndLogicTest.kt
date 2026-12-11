package com.example

import com.example.data.MediaUtils
import com.example.music.provider.StreamSecurityGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VybesSecurityAndLogicTest {

    @Test
    fun `isSafeExternalUrl blocks dangerous schemes, spotify URIs, cleartext http, and private SSRF targets`() {
        val blocked = listOf(
            "",
            "   ",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "content://com.example.provider/secret",
            "intent://scan/#Intent;scheme=zxing;end",
            "spotify:track:1eyzqe2QqGZUmfcPZtrIyt",
            "spotify:playlist:37i9dQZF1DXcBWIGoYBM5M",
            "http://example.com/music",
            "https://localhost/admin",
            "https://127.0.0.1/internal",
            "https://0.0.0.0/status",
            "https://169.254.169.254/latest/meta-data/",
            "https://10.0.0.5/api",
            "https://192.168.1.1/router",
            "https://172.16.0.1/private",
            "https://172.31.255.254/private",
            "https://[::1]/loopback",
            "https://printer.local/config",
            "https://vybes.app/track/123\r\nX-Injected: true"
        )
        blocked.forEach { url ->
            assertFalse("Expected URL to be blocked: $url", MediaUtils.isSafeExternalUrl(url))
        }
    }

    @Test
    fun `isSafeExternalUrl allows valid public https URLs only`() {
        val allowed = listOf(
            "https://vybes.app/creator/alice",
            "https://cdn.vybesmusic.app/covers/neon_horizon.jpg",
            "https://172.32.0.1/public"
        )
        allowed.forEach { url ->
            assertTrue("Expected URL to be allowed: $url", MediaUtils.isSafeExternalUrl(url))
        }
    }

    @Test
    fun `isAllowedAudioStreamUrl allows VYBES Originals, SAF content URIs, and safe HTTPS while blocking SSRF and unsafe schemes`() {
        // Allowed
        assertTrue(StreamSecurityGuard.validateStreamUrl("vybes://original/vybes_orig_01").valid)
        assertTrue(StreamSecurityGuard.validateStreamUrl("https://cdn.vybesmusic.app/audio/neon_horizon.mp3").valid)

        // Blocked
        assertFalse(StreamSecurityGuard.validateStreamUrl("http://cdn.vybesmusic.app/audio/track.mp3").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("file:///sdcard/track.mp3").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("https://127.0.0.1/track.mp3").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("https://169.254.169.254/latest/meta-data/").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("https://192.168.1.1/track.mp3").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("spotify:track:123").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("javascript:alert(1)").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("vybes://original/../../etc/passwd").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("https://saavn.dev/api/songs").valid)
        assertFalse(StreamSecurityGuard.validateStreamUrl("").valid)
    }
}
