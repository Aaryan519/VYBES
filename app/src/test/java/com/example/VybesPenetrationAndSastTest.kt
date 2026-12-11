package com.example

import com.example.data.MediaUtils
import com.example.data.VybesMusicRepository
import com.example.music.lyrics.MusicLyricsEngine
import com.example.music.provider.StreamSecurityGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Automated Static Application Security Testing (MobSF-equivalent SAST) &
 * OWASP Mobile Penetration / Fuzzing Suite for VYBES + VYBES MUSIC.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VybesPenetrationAndSastTest {

    private fun resolveAppModuleDir(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "src/main/AndroidManifest.xml").exists()) {
            cwd
        } else {
            File(cwd, "app")
        }
    }

    @Test
    fun `SAST 1 - AndroidManifest hardening, Play Policy least-privilege permissions, and zero Spotify residue`() {
        val appDir = resolveAppModuleDir()
        val manifestFile = File(appDir, "src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml must exist at ${manifestFile.absolutePath}", manifestFile.exists())
        val xml = manifestFile.readText()

        // 1. Backup & Transport Security hardening
        assertTrue("android:allowBackup must be explicitly false", xml.contains("android:allowBackup=\"false\""))
        assertTrue("networkSecurityConfig must be configured", xml.contains("android:networkSecurityConfig=\"@xml/network_security_config\""))
        assertFalse("usesCleartextTraffic must NEVER be true", xml.contains("android:usesCleartextTraffic=\"true\""))

        // 2. Google Play Policy prohibited broad storage permissions must be absent
        val prohibitedPermissions = listOf(
            "READ_EXTERNAL_STORAGE",
            "WRITE_EXTERNAL_STORAGE",
            "MANAGE_EXTERNAL_STORAGE",
            "READ_MEDIA_IMAGES",
            "READ_MEDIA_VIDEO",
            "READ_MEDIA_AUDIO",
            "QUERY_ALL_PACKAGES",
            "SYSTEM_ALERT_WINDOW",
            "REQUEST_INSTALL_PACKAGES"
        )
        prohibitedPermissions.forEach { perm ->
            assertFalse("Prohibited/excessive Play permission detected in manifest: $perm", xml.contains(perm))
        }

        // 3. Media3 Playback Service properly configured with mediaPlayback foreground service type
        assertTrue("VybesMusicPlaybackService must be registered", xml.contains("android:name=\".music.playback.VybesMusicPlaybackService\""))
        assertTrue("foregroundServiceType mediaPlayback must be set", xml.contains("android:foregroundServiceType=\"mediaPlayback\""))
        assertTrue("FOREGROUND_SERVICE_MEDIA_PLAYBACK must be declared", xml.contains("FOREGROUND_SERVICE_MEDIA_PLAYBACK"))

        // 4. Zero Spotify OAuth / deep-link / package query residue in manifest
        assertFalse("Spotify scheme/package must not appear in AndroidManifest.xml", xml.lowercase().contains("spotify"))
    }

    @Test
    fun `SAST 2 - Network security config blocks cleartext traffic`() {
        val appDir = resolveAppModuleDir()
        val nscFile = File(appDir, "src/main/res/xml/network_security_config.xml")
        assertTrue("network_security_config.xml must exist", nscFile.exists())
        val xml = nscFile.readText()
        assertTrue(
            "Base config must explicitly disable cleartext traffic",
            xml.contains("cleartextTrafficPermitted=\"false\"")
        )
    }

    @Test
    fun `SAST 3 - Source code secret scan, zero hardcoded credentials, zero Spotify SDK calls, zero unsafe WebView or DCL`() {
        val appDir = resolveAppModuleDir()
        val srcRoot = File(appDir, "src/main/java")
        assertTrue("Main Kotlin source directory must exist", srcRoot.exists())

        val secretPatterns = listOf(
            Regex("""AIza[0-9A-Za-z\-_]{35}"""),
            Regex("""sk_live_[0-9A-Za-z]{20,}"""),
            Regex("""ghp_[0-9A-Za-z]{20,}"""),
            Regex("""-----BEGIN (RSA |EC |)PRIVATE KEY-----"""),
            Regex("""SPOTIFY_CLIENT_SECRET""", RegexOption.IGNORE_CASE),
            Regex("""SPOTIFY_CLIENT_ID""", RegexOption.IGNORE_CASE)
        )
        val forbiddenApis = listOf(
            "DexClassLoader",
            "PathClassLoader",
            "Runtime.getRuntime().exec",
            "setJavaScriptEnabled(true)",
            "addJavascriptInterface",
            "MODE_WORLD_READABLE",
            "MODE_WORLD_WRITEABLE",
            "signInAnonymously",
            "api.spotify.com",
            "accounts.spotify.com"
        )

        val ktFiles = srcRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("Expected at least 15 Kotlin source files", ktFiles.size >= 15)

        ktFiles.forEach { file ->
            val content = file.readText()
            secretPatterns.forEach { pattern ->
                assertFalse(
                    "Hardcoded secret or Spotify credential pattern (${pattern.pattern}) in ${file.name}",
                    pattern.containsMatchIn(content)
                )
            }
            forbiddenApis.forEach { api ->
                assertFalse(
                    "Forbidden security/DCL/Spotify API ($api) detected in ${file.name}",
                    content.contains(api)
                )
            }
        }
    }

    @Test
    fun `PENTEST 1 - OWASP SSRF, CRLF, scheme smuggling, and path traversal fuzz matrix`() {
        val attackPayloads = listOf(
            // Scheme smuggling & XSS
            "javascript:alert(document.cookie)",
            "JAVASCRIPT:alert(1)",
            "vbscript:msgbox(1)",
            "data:text/html,<script>alert(1)</script>",
            "file:///data/data/com.aistudio.vybes.krmvpx/shared_prefs/auth.xml",
            "intent:#Intent;action=android.intent.action.VIEW;end",
            "spotify:track:1eyzqe2QqGZUmfcPZtrIyt",
            "spotify:album:abc",
            "tel:+15551234567",
            // Cleartext HTTP
            "http://cdn.vybesmusic.app/audio/song.mp3",
            "http://example.com",
            // Loopback & Cloud Metadata SSRF
            "https://localhost/admin",
            "https://LOCALHOST:8080/internal",
            "https://127.0.0.1/secret",
            "https://127.1.2.3/loopback",
            "https://0.0.0.0/",
            "https://[::1]/loopback",
            "https://169.254.169.254/latest/meta-data/iam/security-credentials/",
            "https://metadata.google.internal/computeMetadata/v1/",
            // RFC1918 Private Networks
            "https://10.0.0.1/internal",
            "https://10.255.255.254/internal",
            "https://172.16.0.1/internal",
            "https://172.24.12.8/internal",
            "https://172.31.255.254/internal",
            "https://192.168.0.1/router",
            "https://192.168.1.100:8443/api",
            "https://service.local/api",
            "https://db.internal/dump",
            // CRLF & Null-byte header injection
            "https://vybes.app/track\r\nSet-Cookie: admin=1",
            "https://vybes.app/track\nX-Forwarded-For: 127.0.0.1",
            "https://vybes.app/track\u0000.mp3",
            // Path traversal on internal vybes://original/ scheme
            "vybes://original/../../etc/passwd",
            "vybes://original/../shared_prefs/secrets",
            "vybes://original/track%2e%2e%2fpasswd",
            "vybes://original/a",
            "vybes://original/" + "a".repeat(120),
            "vybes://original/track;rm -rf /",
            "vybes://original/track\r\nInjected",
            "vybes://unknown/vybes_orig_01"
        )

        attackPayloads.forEach { payload ->
            assertFalse(
                "MediaUtils.isSafeExternalUrl must reject attack payload: $payload",
                MediaUtils.isSafeExternalUrl(payload)
            )
            assertFalse(
                "StreamSecurityGuard.validateStreamUrl must reject attack payload: $payload",
                StreamSecurityGuard.validateStreamUrl(payload).valid
            )
        }
    }

    @Test
    fun `PENTEST 2 - Track upload rights bypass, SQLi-XSS strings, and malformed LRC ReDoS resistance`() {
        // 1. Rights & license bypass attempts must all be rejected
        val badLicenses = listOf("", "PIRATED", "SPOTIFY_RIP", "YOUTUBE_DL", "ORIGINAL_ARTIST; DROP TABLE tracks;--")
        badLicenses.forEach { lic ->
            assertNotNull(
                "Invalid license must be rejected: $lic",
                VybesMusicRepository.validateTrackSubmissionInput(
                    title = "Valid Title",
                    audioUrl = "https://cdn.vybesmusic.app/audio/valid.mp3",
                    copyrightOwner = "Valid Owner",
                    rightsAttested = true,
                    licenseType = lic
                )
            )
        }

        // 2. Unattested rights must always be rejected
        assertNotNull(
            VybesMusicRepository.validateTrackSubmissionInput(
                title = "No Attestation",
                audioUrl = "https://cdn.vybesmusic.app/audio/valid.mp3",
                copyrightOwner = "Valid Owner",
                rightsAttested = false,
                licenseType = "ORIGINAL_ARTIST"
            )
        )

        // 3. ReDoS & memory-exhaustion resilience on VybesLyricsParser with 100KB adversarial input
        val startMs = System.currentTimeMillis()
        val adversarialLrc = buildString {
            repeat(500) {
                append("[99:99.99999999999999999999999999] ")
                append("A".repeat(180))
                append('\n')
            }
            append("[00:01.00] Valid lyric line\n")
            append("[malformed[[[[[[[[[[[[[[[[[[[[[[[[[[[[\n")
        }
        val parsed = MusicLyricsEngine.parseLrcLines(adversarialLrc)
        val elapsedMs = System.currentTimeMillis() - startMs

        assertTrue("LRC parser must resist ReDoS and complete under 1000ms (took ${elapsedMs}ms)", elapsedMs < 1000L)
        assertTrue("Parser should safely extract valid line without crashing", parsed.any { it.text == "Valid lyric line" })
        // Blank input returns empty list
        assertEquals(0, MusicLyricsEngine.parseLrcLines("").size)
    }
}
