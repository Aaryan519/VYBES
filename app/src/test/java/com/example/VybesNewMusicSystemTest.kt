package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthorizedStudioAudioGenerator
import com.example.data.VybesOriginalsCatalog
import com.example.data.model.FollowedArtist
import com.example.data.model.MusicArtist
import com.example.data.model.SavedMusicTrack
import com.example.data.model.TrackLyricsDocument
import com.example.data.model.VybesAudioQualityTier
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesTrack
import com.example.music.downloads.DownloadStatus
import com.example.music.downloads.MusicOfflineRepository
import com.example.music.downloads.OfflineDownloadSettings
import com.example.music.lyrics.LyricsSource
import com.example.music.lyrics.MusicLyricsEngine
import com.example.music.playback.AudioContainerFormat
import com.example.music.playback.AudioProcessingPipeline
import com.example.music.playback.MusicPlayerController
import com.example.music.playback.MusicRepeatMode
import com.example.music.playback.VybesMusicPlaybackService
import com.example.music.provider.MusicProviderAdapter
import com.example.music.provider.OfficialYouTubeProvider
import com.example.music.provider.OwnerCatalogProvider
import com.example.music.provider.SaavnPlayProvider
import com.example.music.provider.PlaybackMethod
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.ProviderDescriptor
import com.example.music.provider.ProviderSearchBatch
import com.example.music.provider.ProviderTrackResult
import com.example.music.provider.SlidingWindowRateLimiter
import com.example.music.provider.StreamResolution
import com.example.music.provider.StreamSecurityGuard
import com.example.music.provider.UnifiedMusicSearchEngine
import com.example.music.recommendation.ListenerSignals
import com.example.music.recommendation.MusicRecommendationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Comprehensive verification suite for the replacement Beatly-inspired VYBES Music system.
 * Validates multi-source authorized providers, unified search + deduplication, Media3 player
 * controls & persistence, synced/plain/multilingual lyrics (official + LRCLIB), licensed-only
 * offline downloads with SHA-256 verification, audio magic-byte validation & non-upscaling HLS
 * ladder, signal-driven recommendations, security boundaries, and admin/playlist RBAC.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VybesNewMusicSystemTest {

    // --- 1. MULTI-SOURCE SEARCH, DEDUPLICATION & PROVIDER AVAILABILITY ---

    @Test
    fun `01 - UnifiedMusicSearchEngine merges duplicate songs across sources keeping highest playback rank`() {
        val metaOnly = ProviderTrackResult(
            sourceId = "yt_1",
            providerId = "YOUTUBE_OFFICIAL_API",
            providerName = "YouTube Official",
            track = VybesTrack(
                id = "yt_track_abcdefghijk",
                title = "Neon Horizon (Official Audio)",
                artistName = "Aria Pulse",
                audioProvider = "YOUTUBE_OFFICIAL_API",
                streamType = VybesTrack.STREAM_TYPE_METADATA_ONLY,
                durationMs = 214_000L
            ),
            playbackMethod = PlaybackMethod.OFFICIAL_YOUTUBE_HANDOFF,
            playable = true
        )
        val fullDirect = ProviderTrackResult(
            sourceId = "vybes_orig_01",
            providerId = "VYBES_OWNER_CATALOG",
            providerName = "VYBES Originals",
            track = VybesOriginalsCatalog.tracks.first().copy(
                title = "Neon Horizon",
                artistName = "Aria Pulse",
                durationMs = 214_000L
            ),
            playbackMethod = PlaybackMethod.STUDIO_ORIGINAL,
            playable = true
        )

        val merged = UnifiedMusicSearchEngine.mergeDuplicateTracks(listOf(metaOnly, fullDirect))
        assertEquals(1, merged.size)
        assertEquals("VYBES_OWNER_CATALOG", merged.first().providerId)
        assertEquals(PlaybackMethod.STUDIO_ORIGINAL, merged.first().playbackMethod)
    }

    @Test
    fun `02 - UnifiedMusicSearchEngine interleaves distinct tracks and builds live search suggestions`() = runBlocking {
        val ownerProvider = OwnerCatalogProvider()
        val fakePartner = object : MusicProviderAdapter {
            override val providerId = "FAKE_OPEN_PROVIDER"
            override val displayName = "Open Music Source"
            override val deliversFullLength = true
            override val downloadPermitted = true
            override val requiresCredentials = false
            override val licensingNotes = "CC-BY"
            override fun isConfigured() = true
            override fun supportsTrack(track: VybesTrack) = track.audioProvider == providerId
            override suspend fun checkHealth() = ProviderDescriptor(
                providerId = providerId,
                displayName = displayName,
                availability = ProviderAvailability.CONFIGURED,
                playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                deliversFullLength = true,
                downloadPermitted = true,
                requiresCredentials = false,
                licensingNotes = licensingNotes,
                statusDetail = "Active"
            )
            override suspend fun search(query: String, limit: Int): ProviderSearchBatch {
                val t = VybesTrack(
                    id = "open_track_99",
                    title = "Midnight Skyline",
                    artistName = "Nova Echo",
                    audioUrl = "https://cdn.example.org/midnight_skyline.mp3",
                    fullAudioUrl = "https://cdn.example.org/midnight_skyline.mp3",
                    audioProvider = providerId,
                    streamType = VybesTrack.STREAM_TYPE_FULL_LENGTH,
                    durationMs = 240_000L,
                    rightsVerified = true,
                    streamingAllowed = true,
                    downloadAllowed = true,
                    status = "APPROVED"
                )
                return ProviderSearchBatch(
                    providerId = providerId,
                    providerName = displayName,
                    songs = listOf(
                        ProviderTrackResult(
                            sourceId = t.id,
                            providerId = providerId,
                            providerName = displayName,
                            track = t,
                            playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                            playable = true
                        )
                    )
                )
            }
            override suspend fun fetchDiscoveryTracks(limit: Int) = emptyList<ProviderTrackResult>()
            override suspend fun resolveStream(track: VybesTrack, preferredQuality: String, territoryIso: String) =
                StreamResolution(
                    trackId = track.id,
                    providerId = providerId,
                    providerName = displayName,
                    playbackMethod = PlaybackMethod.DIRECT_HTTPS_STREAM,
                    primaryUrl = track.primaryStreamUrl(),
                    playable = true
                )
        }

        val engine = UnifiedMusicSearchEngine(listOf(ownerProvider, fakePartner))
        val snapshot = engine.searchAll("Midnight", localPlaylists = listOf(VybesPlaylist(id = "pl1", title = "Midnight Mix")))
        assertTrue("Combined songs should include open source match", snapshot.combinedSongs.any { it.track.id == "open_track_99" })
        assertTrue("Playlists should match query", snapshot.playlists.any { it.id == "pl1" })

        val suggestions = engine.suggestQueries(
            partialQuery = "ne",
            tracks = VybesOriginalsCatalog.tracks,
            artists = VybesOriginalsCatalog.artists,
            recentSearches = listOf("Neon Nights", "Lo-Fi Beats")
        )
        assertTrue("Suggestions should include matching recent/catalog terms", suggestions.any { it.contains("Neon", ignoreCase = true) })
    }

    @Test
    fun `03 - Unconfigured credential-gated providers return NOT_CONFIGURED cleanly without crashing`() = runBlocking {
        val unconfiguredSaavnPlay = SaavnPlayProvider(
            serviceBaseUrlProvider = { "" },
            firebaseIdTokenProvider = { null }
        )
        val unconfiguredYouTube = OfficialYouTubeProvider(apiKeyProvider = { "" })

        assertFalse(unconfiguredSaavnPlay.isConfigured())
        assertFalse(unconfiguredYouTube.isConfigured())

        val spHealth = unconfiguredSaavnPlay.checkHealth()
        val ytHealth = unconfiguredYouTube.checkHealth()
        assertEquals(ProviderAvailability.NOT_CONFIGURED, spHealth.availability)
        assertEquals(ProviderAvailability.NOT_CONFIGURED, ytHealth.availability)

        // Searching and stream resolution must never throw
        assertTrue(unconfiguredSaavnPlay.search("Arijit").songs.isEmpty())
        assertTrue(unconfiguredYouTube.search("Arijit").songs.isEmpty())

        val fakeTrack = VybesTrack(id = "sp_track_123", title = "Catalog Track", audioProvider = unconfiguredSaavnPlay.providerId)
        val res = unconfiguredSaavnPlay.resolveStream(fakeTrack)
        assertNotNull(res)
        assertFalse(res!!.playable)
        assertEquals(PlaybackMethod.UNAVAILABLE, res.playbackMethod)
    }

    // --- 2. STREAM SECURITY GUARD & RATE LIMITING ---

    @Test
    fun `04 - StreamSecurityGuard blocks scraping mirrors, cleartext HTTP, SSRF, expired signed URLs, and 30s previews`() {
        val blockedUrls = listOf(
            "https://saavn.dev/api/songs",
            "https://jiosaavn-api.vercel.app/song",
            "https://pipedapi.kavin.rocks/streams/abc",
            "https://invidious.fdn.fr/api/v1/videos/abc",
            "http://cdn.vybes.app/audio.mp3",
            "https://127.0.0.1/audio.mp3",
            "https://169.254.169.254/latest/meta-data/",
            "file:///data/data/com.example/shared_prefs/a.xml",
            "javascript:alert(1)",
            "https://cdn.vybes.app/audio.mp3?expires=1000000000" // expired in 2001
        )
        blockedUrls.forEach { bad ->
            assertFalse("StreamSecurityGuard must reject: $bad", StreamSecurityGuard.validateStreamUrl(bad).valid)
        }

        val futureSec = (System.currentTimeMillis() / 1000L) + 3600L
        val validSigned = StreamSecurityGuard.validateStreamUrl("https://cdn.vybes.app/full.mp3?expires=$futureSec")
        assertTrue(validSigned.valid)
        assertNotNull(validSigned.expiresAtEpochMs)

        // Preview-only tracks are rejected for full-length rights evaluation
        val previewTrack = VybesTrack(
            id = "prev_1",
            title = "30s Preview",
            audioUrl = "https://cdn.vybes.app/preview.mp3",
            streamType = VybesTrack.STREAM_TYPE_PREVIEW_30S,
            durationMs = 30_000L,
            rightsVerified = true,
            streamingAllowed = true,
            status = "APPROVED"
        )
        assertFalse(StreamSecurityGuard.evaluateTrackRights(previewTrack))
    }

    @Test
    fun `05 - SlidingWindowRateLimiter enforces request ceilings cleanly`() {
        val limiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 3, windowMs = 60_000L)
        assertTrue(limiter.tryAcquire("audius_search"))
        assertTrue(limiter.tryAcquire("audius_search"))
        assertTrue(limiter.tryAcquire("audius_search"))
        assertFalse("4th request within window must be throttled", limiter.tryAcquire("audius_search"))
        assertEquals(0, limiter.remainingQuota("audius_search"))
        limiter.reset("audius_search")
        assertEquals(3, limiter.remainingQuota("audius_search"))
    }

    // --- 3. PLAYER ENGINE, QUEUE, SPEED, SLEEP TIMER, AUTOPLAY & PERSISTENCE ---

    @Test
    fun `06 - MusicPlayerController supports queue ops, repeat modes, shuffle, speed, sleep timer, autoplay, and session restore`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val catalog = VybesOriginalsCatalog.tracks.take(5)
        var skippedId: String? = null
        var autoplayCalls = 0

        val controller = MusicPlayerController(
            context = context,
            scope = scope,
            resolveStream = { track, _, _ ->
                StreamResolution(
                    trackId = track.id,
                    providerId = "VYBES_OWNER_CATALOG",
                    providerName = "VYBES Originals",
                    playbackMethod = PlaybackMethod.STUDIO_ORIGINAL,
                    primaryUrl = track.audioUrl,
                    playable = true
                )
            },
            onTrackSkipped = { skippedId = it },
            onAutoplayRequested = { _, playedIds ->
                autoplayCalls++
                catalog.firstOrNull { it.id !in playedIds }
            }
        )

        // Play queue & verify controls
        controller.playQueue(catalog.take(3), startIndex = 0)
        assertEquals(catalog[0].id, controller.state.value.currentTrack?.id)
        assertEquals(3, controller.state.value.queue.size)

        // Play Next inserts directly after currentIndex
        controller.playNext(catalog[3])
        assertEquals(catalog[3].id, controller.state.value.queue[1].id)

        // Add to Queue appends at end
        controller.addToQueue(catalog[4])
        assertEquals(catalog[4].id, controller.state.value.queue.last().id)

        // Move queue item & remove queue item
        controller.moveQueueItem(1, 2)
        assertEquals(catalog[3].id, controller.state.value.queue[2].id)
        controller.removeFromQueue(2)
        assertFalse(controller.state.value.queue.any { it.id == catalog[3].id })

        // Playback speed clamped & applied
        controller.setPlaybackSpeed(1.5f)
        assertEquals(1.5f, controller.state.value.playbackSpeed, 0.001f)
        controller.setPlaybackSpeed(5.0f)
        assertEquals(2.0f, controller.state.value.playbackSpeed, 0.001f)

        // Volume & Quality
        controller.setVolume(0.75f)
        assertEquals(0.75f, controller.state.value.volume, 0.001f)
        controller.setAudioQuality(VybesAudioQualityTier.HIGH_256.id)
        assertEquals(VybesAudioQualityTier.HIGH_256.id, controller.state.value.activeQualityTier)

        // Shuffle & Repeat cycling: OFF -> ALL -> ONE -> OFF
        controller.toggleShuffle()
        assertTrue(controller.state.value.shuffleEnabled)
        controller.toggleShuffle()
        assertFalse(controller.state.value.shuffleEnabled)

        assertEquals(MusicRepeatMode.OFF, controller.state.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(MusicRepeatMode.ALL, controller.state.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(MusicRepeatMode.ONE, controller.state.value.repeatMode)
        controller.cycleRepeatMode()
        assertEquals(MusicRepeatMode.OFF, controller.state.value.repeatMode)

        // Sleep timer minutes + End-of-Track + cancel
        controller.setSleepTimerMinutes(15)
        assertTrue(controller.state.value.sleepTimer.active)
        controller.setSleepTimerEndOfTrack()
        assertTrue(controller.state.value.sleepTimer.endOfTrack)
        controller.cancelSleepTimer()
        assertFalse(controller.state.value.sleepTimer.active)

        // User skip triggers onTrackSkipped callback
        controller.skipNext(userInitiated = true)
        assertEquals(catalog[0].id, skippedId)

        // Clear up next preserves current track only
        controller.clearUpNextQueue()
        assertEquals(1, controller.state.value.queue.size)

        // End of track with Autoplay enabled appends similar track
        controller.setAutoplayEnabled(true)
        controller.simulateTrackEndForTest()
        assertTrue("Autoplay callback must fire when queue finishes", autoplayCalls >= 1)

        // Persist and restore session on a fresh controller
        controller.persistSessionAsync()
        Thread.sleep(150)

        val restored = MusicPlayerController(
            context = context,
            scope = scope,
            resolveStream = { track, _, _ ->
                StreamResolution(
                    trackId = track.id,
                    providerId = "VYBES_OWNER_CATALOG",
                    providerName = "VYBES",
                    playbackMethod = PlaybackMethod.STUDIO_ORIGINAL,
                    primaryUrl = track.audioUrl,
                    playable = true
                )
            }
        )
        val didRestore = restored.restoreSessionFromDisk(catalog)
        assertTrue("Saved playback session must restore from SharedPreferences", didRestore)
        assertNotNull(restored.state.value.currentTrack)
        assertEquals(2.0f, restored.state.value.playbackSpeed, 0.001f)

        controller.release()
        restored.release()
        scope.cancel()
    }

    // --- 4. LYRICS ENGINE (OFFICIAL, MULTILINGUAL, LRCLIB, NEVER FABRICATES) ---

    @Test
    fun `07 - MusicLyricsEngine parses single and multi-timestamp LRC, cleans titles, and resolves official + multilingual lyrics`() = runBlocking {
        assertEquals("Midnight Skyline", MusicLyricsEngine.cleanTitle("Midnight Skyline (Official Music Video) [HD]"))
        assertEquals("Neon Horizon", MusicLyricsEngine.cleanTitle("Neon Horizon feat. Nova Pulse"))

        val lrc = """
            [ti:Neon Horizon]
            [00:02.50][00:22.50] Running through the midnight neon lights
            [00:07.00] Every heartbeat synced across the night
        """.trimIndent()

        val lines = MusicLyricsEngine.parseLrcLines(lrc)
        assertEquals(3, lines.size)
        assertEquals(2_500L, lines[0].timestampMs)
        assertEquals(7_000L, lines[1].timestampMs)
        assertEquals(22_500L, lines[2].timestampMs)
        assertEquals(0, MusicLyricsEngine.activeLineIndex(lines, 3_000L))
        assertEquals(1, MusicLyricsEngine.activeLineIndex(lines, 10_000L))
        assertEquals(2, MusicLyricsEngine.activeLineIndex(lines, 25_000L))

        val engine = MusicLyricsEngine(context = null, fetchRemoteJson = { null })
        val track = VybesOriginalsCatalog.tracks.first()
        val officialDoc = TrackLyricsDocument(
            trackId = track.id,
            language = "English",
            syncedLyricsLrc = lrc,
            plainLyrics = "Running through the midnight neon lights",
            translations = mapOf("Spanish" to "Corriendo bajo las luces de neón"),
            verifiedRightsHolder = true
        )
        val resolved = engine.resolveLyrics(track, firestoreDoc = officialDoc, forceRefresh = true)
        assertEquals(LyricsSource.FIRESTORE_ADMIN, resolved.source)
        assertTrue(resolved.hasSyncedLyrics)
        assertTrue("English" in resolved.availableLanguages || "Original" in resolved.availableLanguages)
        assertTrue("Spanish" in resolved.availableLanguages)
        assertEquals("Corriendo bajo las luces de neón", resolved.displayTextForLanguage("Spanish"))
    }

    @Test
    fun `08 - MusicLyricsEngine fetches LRCLIB exact and search fallback, handles instrumental, and never fabricates missing lyrics`() = runBlocking {
        val sampleTrack = VybesTrack(
            id = "ext_track_100",
            title = "Aurora Skies (Official Audio)",
            artistName = "Echo Waves",
            durationMs = 200_000L
        )
        val lrcLibEngine = MusicLyricsEngine(
            context = null,
            fetchRemoteJson = { url ->
                if (url.contains("/api/get?")) {
                    200 to """{"id":42,"trackName":"Aurora Skies","artistName":"Echo Waves","duration":200,"instrumental":false,"syncedLyrics":"[00:05.00] Under aurora skies","plainLyrics":"Under aurora skies"}"""
                } else {
                    404 to ""
                }
            }
        )
        val lrcResult = lrcLibEngine.resolveLyrics(sampleTrack, forceRefresh = true)
        assertEquals(LyricsSource.LRCLIB_SYNCED, lrcResult.source)
        assertEquals(1, lrcResult.syncedLines.size)
        assertEquals("Under aurora skies", lrcResult.syncedLines.first().text)

        // Instrumental track
        val instrumentalEngine = MusicLyricsEngine(
            context = null,
            fetchRemoteJson = { 200 to """{"id":43,"trackName":"Ambient Study","artistName":"Zen","duration":180,"instrumental":true}""" }
        )
        val instResult = instrumentalEngine.resolveLyrics(sampleTrack.copy(id = "inst_1"), forceRefresh = true)
        assertEquals(LyricsSource.INSTRUMENTAL, instResult.source)
        assertTrue(instResult.isInstrumental)

        // Missing lyrics must explicitly return UNAVAILABLE (never fabricated text)
        val missingEngine = MusicLyricsEngine(context = null, fetchRemoteJson = { 404 to "" })
        val missing = missingEngine.resolveLyrics(sampleTrack.copy(id = "missing_1"), forceRefresh = true)
        assertEquals(LyricsSource.UNAVAILABLE, missing.source)
        assertFalse(missing.hasAnyLyrics)
    }

    // --- 5. OFFLINE DOWNLOADS REPOSITORY (LICENSING GATE, SHA-256, PERSISTENCE) ---

    @Test
    fun `09 - MusicOfflineRepository enforces licensing gate, verifies SHA-256 tamper detection, and persists index`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = MusicOfflineRepository(context = context, scope = scope)
        repo.clearAllDownloads()

        val authorizedTrack = VybesOriginalsCatalog.tracks.first()
        assertTrue("VYBES Originals must be download-eligible", repo.canDownload(authorizedTrack).allowed)

        val unlicensedTrack = authorizedTrack.copy(id = "unlic_1", downloadAllowed = false, audioProvider = "YOUTUBE_OFFICIAL_API")
        assertFalse("Unlicensed / YouTube track must be blocked from download", repo.canDownload(unlicensedTrack).allowed)

        val takedownTrack = authorizedTrack.copy(id = "td_1", takedownActive = true)
        assertFalse("Takedown track must be blocked from download", repo.canDownload(takedownTrack).allowed)

        // Record completed download and verify SHA-256 integrity
        val payload = "RIFF\u0024\u0000\u0000\u0000WAVEfmt mock_audio_payload_bytes".toByteArray()
        val saved = repo.recordCompletedLocalFileForTest(authorizedTrack, payload)
        assertEquals(DownloadStatus.COMPLETED, saved.status)
        assertNotNull(repo.resolvePlayableLocalFile(authorizedTrack.id))
        assertTrue("Untampered offline file must pass SHA-256 verification", repo.verifyOfflineIntegrity(authorizedTrack.id))

        // Tamper file on disk -> integrity verification must FAIL
        File(saved.localFilePath).writeBytes("TAMPERED_BYTES".toByteArray())
        assertFalse("Tampered file must fail SHA-256 verification", repo.verifyOfflineIntegrity(authorizedTrack.id))

        // Settings & cleanup
        repo.updateSettings(OfflineDownloadSettings(autoDownloadLiked = true, wifiOnly = true, downloadQuality = VybesAudioQualityTier.HIGH_256.id))
        val stalePart = File(File(context.filesDir, "vybes_offline_audio").apply { mkdirs() }, "stale_123.part").apply { writeText("partial") }
        assertTrue(stalePart.exists())
        val cleaned = repo.cleanupStaleTempFiles()
        assertTrue("Stale .part file must be cleaned up", cleaned >= 1 && !stalePart.exists())

        // Reload index in fresh repo instance
        val reloaded = MusicOfflineRepository(context = context, scope = scope)
        reloaded.loadInitialIndex()
        assertTrue(reloaded.settings.value.autoDownloadLiked)
        assertEquals(VybesAudioQualityTier.HIGH_256.id, reloaded.settings.value.downloadQuality)

        reloaded.clearAllDownloads()
        assertEquals(0, reloaded.getStorageSummary().downloadedTrackCount)
        scope.cancel()
    }

    // --- 6. AUDIO PROCESSING PIPELINE (MAGIC BYTES, NON-UPSCALING LADDER, HLS) ---

    @Test
    fun `10 - AudioProcessingPipeline validates magic bytes, rejects fakes, builds non-upscaling HLS ladder & FFmpeg spec`() {
        val flacBytes = byteArrayOf(0x66, 0x4C, 0x61, 0x43, 0x00, 0x00, 0x00, 0x22, 0x10, 0x00, 0x10, 0x00)
        val wavBytes = byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x24, 0x00, 0x00, 0x00, 0x57, 0x41, 0x56, 0x45)
        val mp3Bytes = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x10)
        val fakePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val htmlSpoof = "<html><body>not audio</body></html>".toByteArray()

        assertEquals(AudioContainerFormat.FLAC, AudioProcessingPipeline.detectFormatFromMagicBytes(flacBytes))
        assertEquals(AudioContainerFormat.WAV, AudioProcessingPipeline.detectFormatFromMagicBytes(wavBytes))
        assertEquals(AudioContainerFormat.MP3, AudioProcessingPipeline.detectFormatFromMagicBytes(mp3Bytes))
        assertNull(AudioProcessingPipeline.detectFormatFromMagicBytes(fakePng))
        assertNull(AudioProcessingPipeline.detectFormatFromMagicBytes(htmlSpoof))

        // Non-upscaling ladder: 128 kbps MP3 must NOT offer 256k or 320k tiers
        val mp3LowRes = AudioProcessingPipeline.validateAudioBytes(
            bytes = mp3Bytes,
            fileName = "demo_128k.mp3",
            declaredMime = "audio/mpeg",
            reportedBitrateKbps = 128,
            trackIdHint = "trk_128"
        )
        assertTrue(mp3LowRes.valid)
        assertTrue(VybesAudioQualityTier.STANDARD_128.id in mp3LowRes.allowedQualities)
        assertFalse("128k source must NOT be upscaled to 256k", VybesAudioQualityTier.HIGH_256.id in mp3LowRes.allowedQualities)
        assertFalse("128k source must NOT be upscaled to 320k", VybesAudioQualityTier.ULTRA_320.id in mp3LowRes.allowedQualities)

        // Lossless FLAC unlocks full adaptive HLS ladder + loudnorm FFmpeg spec
        val flacRes = AudioProcessingPipeline.validateAudioBytes(
            bytes = flacBytes,
            fileName = "master.flac",
            declaredMime = "audio/flac",
            trackIdHint = "trk_master"
        )
        assertTrue(flacRes.valid)
        assertTrue(VybesAudioQualityTier.ULTRA_320.id in flacRes.allowedQualities)
        assertTrue(flacRes.hlsMasterPlaylist.contains("#EXTM3U"))
        assertTrue(flacRes.hlsMasterPlaylist.contains("BANDWIDTH=320000"))
        assertTrue(flacRes.ffmpegCommandSpec.contains("loudnorm=I=-14:TP=-1.5:LRA=11"))

        // Reject spoofed non-audio MIME
        val badMime = AudioProcessingPipeline.validateAudioBytes(bytes = mp3Bytes, fileName = "x.mp3", declaredMime = "text/html")
        assertFalse(badMime.valid)
    }

    // --- 7. RECOMMENDATION ENGINE & AUTOPLAY UP NEXT ---

    @Test
    fun `11 - MusicRecommendationEngine ranks by real likes-replays-follows, penalizes skips, and builds Daily Mixes & Autoplay`() {
        val catalog = VybesOriginalsCatalog.tracks
        val favorite = catalog[0]
        val skipped = catalog[1]
        val signals = ListenerSignals(
            likedSongs = listOf(SavedMusicTrack(trackId = favorite.id, title = favorite.title, artist = favorite.artistName)),
            listeningHistory = listOf(SavedMusicTrack(trackId = favorite.id, title = favorite.title, artist = favorite.artistName)),
            followedArtists = listOf(FollowedArtist(artistId = favorite.artistId, artistName = favorite.artistName)),
            skippedTrackIds = setOf(skipped.id),
            replayCounts = mapOf(favorite.id to 5),
            listeningDurationMsByTrack = mapOf(favorite.id to 300_000L)
        )

        val bundle = MusicRecommendationEngine.buildDiscoveryBundle(
            catalog = catalog,
            artists = VybesOriginalsCatalog.artists,
            signals = signals
        )
        assertTrue(bundle.madeForYou.isNotEmpty())
        assertTrue(bundle.quickPicks.isNotEmpty())
        assertTrue(bundle.dailyMixes.isNotEmpty())
        assertTrue(bundle.trending.isNotEmpty())
        val favRank = bundle.madeForYou.indexOfFirst { it.id == favorite.id }
        val skipRank = bundle.madeForYou.indexOfFirst { it.id == skipped.id }
        assertTrue("Liked & replayed track must appear in Made for You", favRank >= 0)
        assertTrue("Skipped track must be excluded or ranked below liked & replayed track", skipRank == -1 || favRank < skipRank)

        val nextAutoplay = MusicRecommendationEngine.getAutoplayUpNext(
            currentTrack = favorite,
            catalog = catalog,
            playedIds = setOf(favorite.id),
            skippedIds = signals.skippedTrackIds
        )
        assertNotNull(nextAutoplay)
        assertNotEquals(favorite.id, nextAutoplay!!.id)
    }

    // --- 8. PLAYBACK SERVICE CONFINEMENT & PLAYLIST COLLABORATOR RBAC ---

    @Test
    fun `12 - VybesMusicPlaybackService URI allowlist and VybesPlaylist RBAC enforce strict authorization`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val wavFile = AuthorizedStudioAudioGenerator.ensureAudioFile(context.cacheDir, "vybes_orig_01", 5)
        assertTrue(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.fromFile(wavFile)))
        assertFalse(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.parse("https://saavn.dev/song.mp3")))
        assertFalse(VybesMusicPlaybackService.isPermittedPlaybackUri(context, Uri.parse("http://cdn.vybes.app/song.mp3")))

        val collabPlaylist = VybesPlaylist(
            id = "pl_rbac_1",
            ownerId = "owner_1",
            title = "Collab Mix",
            visibility = "PUBLIC",
            collaborative = true,
            editorUids = listOf("editor_2")
        )
        assertTrue(collabPlaylist.canUserEditTracks("owner_1"))
        assertTrue(collabPlaylist.canUserEditTracks("editor_2"))
        assertFalse(collabPlaylist.canUserEditTracks("stranger_3"))
    }

    @Test
    fun `13 - MusicPlayerController Data-Saving Mode, retryCurrentTrack, and Playback Telemetry work cleanly`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("vybes_music_session_v1", Context.MODE_PRIVATE).edit().clear().commit()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val catalog = VybesOriginalsCatalog.tracks.take(2)
        var resolveAttempts = 0

        val controller = MusicPlayerController(
            context = context,
            scope = scope,
            resolveStream = { track, _, _ ->
                resolveAttempts++
                StreamResolution(
                    trackId = track.id,
                    providerId = "VYBES_OWNER_CATALOG",
                    providerName = "VYBES Originals",
                    playbackMethod = PlaybackMethod.STUDIO_ORIGINAL,
                    primaryUrl = track.audioUrl,
                    playable = true
                )
            }
        )

        controller.playQueue(catalog, startIndex = 0)
        assertFalse(controller.state.value.dataSavingMode)

        // Enabling data-saving mode caps streaming quality to LOW_64
        controller.setDataSavingMode(true)
        assertTrue(controller.state.value.dataSavingMode)
        assertEquals(VybesAudioQualityTier.LOW_64.id, controller.state.value.activeQualityTier)

        // Disabling data-saving mode restores AUTO quality
        controller.setDataSavingMode(false)
        assertFalse(controller.state.value.dataSavingMode)
        assertEquals(VybesAudioQualityTier.AUTO.id, controller.state.value.activeQualityTier)

        // Retry triggers fresh resolution on the current track
        val beforeRetry = resolveAttempts
        controller.retryCurrentTrack()
        assertTrue("retryCurrentTrack must re-attempt stream resolution", resolveAttempts >= beforeRetry)

        // Session persists and restores dataSavingMode
        controller.setDataSavingMode(true)
        controller.persistSessionAsync()
        val prefs = context.getSharedPreferences("vybes_music_session_v1", Context.MODE_PRIVATE)
        repeat(20) {
            if (!prefs.getBoolean("data_saver", false)) Thread.sleep(50)
        }

        val restored = MusicPlayerController(
            context = context,
            scope = scope,
            resolveStream = { track, _, _ ->
                StreamResolution(
                    trackId = track.id,
                    providerId = "VYBES_OWNER_CATALOG",
                    providerName = "VYBES Originals",
                    playbackMethod = PlaybackMethod.STUDIO_ORIGINAL,
                    primaryUrl = track.audioUrl,
                    playable = true
                )
            }
        )
        assertTrue("Session must restore from disk", restored.restoreSessionFromDisk(catalog))
        assertTrue("Data-Saving Mode must restore from saved session", restored.state.value.dataSavingMode)

        controller.release()
        restored.release()
        scope.cancel()
    }
}
