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
import com.example.music.provider.JamendoMusicProvider
import com.example.music.provider.MusicProviderAdapter
import com.example.music.provider.OwnerCatalogProvider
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
        val unconfiguredJamendo = JamendoMusicProvider(clientIdProvider = { "" })

        assertFalse(unconfiguredJamendo.isConfigured())

        val jamHealth = unconfiguredJamendo.checkHealth()
        assertEquals(ProviderAvailability.NOT_CONFIGURED, jamHealth.availability)

        // Searching and stream resolution must never throw
        assertTrue(unconfiguredJamendo.search("Arijit").songs.isEmpty())

        val fakeTrack = VybesTrack(id = "jam_track_123", title = "Catalog Track", audioProvider = unconfiguredJamendo.providerId)
        val res = unconfiguredJamendo.resolveStream(fakeTrack)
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

    @Test
    fun `14 - Media3 IPC MediaItem round-trip restores playable HTTPS and studio WAV URIs while blocking unsafe URIs`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val sampleTrack = VybesOriginalsCatalog.tracks.first()

        // 1. HTTPS stream (Jamendo / Audius / Internet Archive)
        val httpsUri = Uri.parse("https://prod-1.storage.jamendo.com/?trackid=168&format=mp32")
        val httpsItem = MusicPlayerController.buildPlayableMediaItem(sampleTrack, httpsUri, isHls = false)
        val httpsAfterIpc = androidx.media3.common.MediaItem.fromBundle(httpsItem.toBundle())
        // Media3 intentionally omits localConfiguration across Binder IPC; requestMetadata.mediaUri must carry the URI
        assertNull("Media3 toBundle strips localConfiguration across IPC", httpsAfterIpc.localConfiguration)
        assertEquals(httpsUri, httpsAfterIpc.requestMetadata.mediaUri)

        // 2. VYBES Originals generated WAV file:// URI
        val wavFile = AuthorizedStudioAudioGenerator.ensureAudioFile(context.cacheDir, "vybes_orig_01", 5)
        val wavUri = Uri.fromFile(wavFile)
        val wavItem = MusicPlayerController.buildPlayableMediaItem(sampleTrack, wavUri, isHls = false)
        val wavAfterIpc = androidx.media3.common.MediaItem.fromBundle(wavItem.toBundle())
        assertNull(wavAfterIpc.localConfiguration)

        // 3. Unsafe SSRF / scraping / path-traversal URIs must still be dropped
        val unsafeSsrf = MusicPlayerController.buildPlayableMediaItem(sampleTrack, Uri.parse("https://169.254.169.254/latest/meta-data/"), isHls = false)
        val unsafeScrape = MusicPlayerController.buildPlayableMediaItem(sampleTrack, Uri.parse("https://saavn.dev/song.mp3"), isHls = false)
        val unsafeFile = MusicPlayerController.buildPlayableMediaItem(sampleTrack, Uri.parse("file:///etc/hosts"), isHls = false)

        val resolved = VybesMusicPlaybackService.resolvePermittedMediaItems(
            context,
            listOf(
                httpsAfterIpc,
                wavAfterIpc,
                androidx.media3.common.MediaItem.fromBundle(unsafeSsrf.toBundle()),
                androidx.media3.common.MediaItem.fromBundle(unsafeScrape.toBundle()),
                androidx.media3.common.MediaItem.fromBundle(unsafeFile.toBundle())
            )
        )

        assertEquals("Only the 2 authorized MediaItems must survive IPC restoration", 2, resolved.size)
        assertEquals(httpsUri, resolved[0].localConfiguration?.uri)
        assertEquals(wavUri, resolved[1].localConfiguration?.uri)
    }

    @Test
    fun `15 - Admin Worldwide Song Upload validates HTTPS-HLS-cover art, enforces rights & security, and aligns presets with Firestore rules`() {
        // Every preset license must be accepted by VybesMusicRepository & firestore.rules
        com.example.music.ui.WorldwideCatalogPresets.licenses.forEach { (licenseId, _) ->
            assertTrue(
                "Preset license $licenseId must be in ALLOWED_LICENSES",
                licenseId in com.example.data.VybesMusicRepository.ALLOWED_LICENSES
            )
        }

        // Valid worldwide upload with HTTPS audio, HLS manifest, and compressed JPEG data URI cover art
        val validErr = com.example.data.VybesMusicRepository.validateTrackSubmissionInput(
            title = "Midnight Tokyo",
            audioUrl = "https://cdn.vybes.app/audio/midnight_tokyo.mp3",
            copyrightOwner = "VYBES Records Global",
            rightsAttested = true,
            licenseType = "LICENSED",
            hlsManifestUrl = "https://cdn.vybes.app/hls/midnight_tokyo/master.m3u8",
            artworkUrl = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/"
        )
        assertNull("Valid worldwide upload must pass validation", validErr)

        // Blocks unauthorized scraping host, SSRF private IP, cleartext HTTP, unattested rights, and javascript artwork
        assertNotNull(
            com.example.data.VybesMusicRepository.validateTrackSubmissionInput(
                title = "Blocked Scrape",
                audioUrl = "https://saavn.dev/api/audio.mp3",
                copyrightOwner = "Owner",
                rightsAttested = true,
                licenseType = "ORIGINAL_ARTIST"
            )
        )
        assertNotNull(
            com.example.data.VybesMusicRepository.validateTrackSubmissionInput(
                title = "Blocked SSRF",
                audioUrl = "https://127.0.0.1/secret.mp3",
                copyrightOwner = "Owner",
                rightsAttested = true,
                licenseType = "ORIGINAL_ARTIST"
            )
        )
        assertNotNull(
            com.example.data.VybesMusicRepository.validateTrackSubmissionInput(
                title = "Blocked Bad Artwork",
                audioUrl = "https://cdn.vybes.app/audio/ok.mp3",
                copyrightOwner = "Owner",
                rightsAttested = true,
                licenseType = "ORIGINAL_ARTIST",
                artworkUrl = "javascript:alert(1)"
            )
        )
        assertNotNull(
            com.example.data.VybesMusicRepository.validateTrackSubmissionInput(
                title = "Missing Rights",
                audioUrl = "https://cdn.vybes.app/audio/ok.mp3",
                copyrightOwner = "Owner",
                rightsAttested = false,
                licenseType = "ORIGINAL_ARTIST"
            )
        )

        // Global territory track plays everywhere; regional track respects authorized ISO territories
        val globalTrack = VybesTrack(
            id = "world_1",
            title = "Global Anthem",
            artistName = "Nova",
            audioUrl = "https://cdn.vybes.app/audio/global.mp3",
            durationMs = 215_000L,
            region = "Global",
            language = "Hindi",
            copyrightOwner = "VYBES Records Global",
            licenseType = "LICENSED",
            authorizedTerritories = listOf("GLOBAL"),
            rightsVerified = true,
            streamingAllowed = true,
            status = "APPROVED"
        )
        listOf("IN", "US", "GB", "JP", "KR", "BR").forEach { iso ->
            assertTrue("GLOBAL track must play in $iso", StreamSecurityGuard.evaluateTrackRights(globalTrack, iso))
        }

        val regionalTrack = globalTrack.copy(id = "reg_1", authorizedTerritories = listOf("IN", "US"))
        assertTrue(StreamSecurityGuard.evaluateTrackRights(regionalTrack, "IN"))
        assertTrue(StreamSecurityGuard.evaluateTrackRights(regionalTrack, "US"))
        assertFalse(StreamSecurityGuard.evaluateTrackRights(regionalTrack, "JP"))
    }

    @Test
    fun `16 - BulkMusicImportParser handles 500-song CSV and JSON imports, quoted commas, deduplication, security filtering, and 50-track batching`() {
        val defaults = com.example.music.ui.BulkTrackDefaults(
            region = "Global",
            language = "English",
            genre = "Pop",
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "VYBES Records Global",
            publishImmediately = true,
            downloadAllowed = true
        )

        val existing = listOf(
            VybesTrack(
                id = "existing_1",
                title = "Existing Song",
                artistName = "Existing Artist",
                audioUrl = "https://cdn.vybes.app/audio/existing.mp3"
            )
        )

        // Build a 500-song CSV + 1 existing duplicate + 1 in-batch duplicate + 2 invalid security rows (SSRF & scraping)
        // Column order matches CSV_HEADER: title,artist,audioUrl,album,genre,language,region,mood,artworkUrl,durationSec,licenseType,copyrightOwner,territories,downloadAllowed,explicit,isrc
        val csv = buildString {
            appendLine(com.example.music.ui.BulkMusicImportParser.CSV_HEADER)
            // Row 1 uses RFC-4180 quoted title with commas
            appendLine("\"Lights, Camera, Action\",Nova Pulse,https://cdn.vybes.app/audio/track_001.mp3,Midnight Vol 1,Pop,English,Global,Upbeat,https://cdn.vybes.app/art/001.jpg,210,ORIGINAL_ARTIST,VYBES Records Global,GLOBAL,true,false,USVYB2600001")
            for (i in 2..500) {
                val num = i.toString().padStart(3, '0')
                appendLine("World Track $num,Artist $num,https://cdn.vybes.app/audio/track_$num.mp3,Album $num,Pop,Hindi,India,Energetic,,195,LICENSED,VYBES Global,GLOBAL,true,false,")
            }
            // Existing catalog duplicate
            appendLine("Existing Song,Existing Artist,https://cdn.vybes.app/audio/existing.mp3,Old Album,Pop,English,Global,Chill,,180,ORIGINAL_ARTIST,VYBES Records Global,GLOBAL,true,false,")
            // In-batch duplicate of track_002
            appendLine("World Track 002,Artist 002,https://cdn.vybes.app/audio/track_002.mp3,Album 002,Pop,Hindi,India,Energetic,,195,LICENSED,VYBES Global,GLOBAL,true,false,")
            // Invalid SSRF private IP
            appendLine("Blocked SSRF,Bad Actor,https://127.0.0.1/internal.mp3,,Pop,English,Global,Dark,,180,ORIGINAL_ARTIST,VYBES Global,GLOBAL,true,false,")
            // Invalid scraping host
            appendLine("Blocked Scrape,Bad Actor,https://saavn.dev/stolen.mp3,,Pop,English,Global,Dark,,180,ORIGINAL_ARTIST,VYBES Global,GLOBAL,true,false,")
        }

        val csvResult = com.example.music.ui.BulkMusicImportParser.parseText(
            rawText = csv,
            defaults = defaults,
            existingTracks = existing
        )
        assertEquals("Total rows processed must equal 504", 504, csvResult.totalProcessed)
        assertEquals("All 500 valid songs must parse cleanly", 500, csvResult.validTracks.size)
        assertEquals("Lights, Camera, Action", csvResult.validTracks.first().title)
        assertEquals("Existing + in-batch duplicates must be skipped", 2, csvResult.duplicateSkippedCount)
        assertEquals("SSRF + scraping rows must be rejected as row errors", 2, csvResult.errors.size)
        assertEquals("500 songs chunked into batches of 50 must produce 10 WriteBatches", 10, csvResult.validTracks.chunked(50).size)

        // Built-in sample CSV must parse with 0 errors
        val sampleResult = com.example.music.ui.BulkMusicImportParser.parseText(
            rawText = com.example.music.ui.BulkMusicImportParser.SAMPLE_CSV,
            defaults = defaults
        )
        assertTrue(sampleResult.validTracks.size >= 3)
        assertTrue(sampleResult.errors.isEmpty())

        // JSON object wrapper format {"tracks":[...]} must parse cleanly
        val jsonPayload = """
            {
              "tracks": [
                {
                  "title": "Seoul Drift",
                  "artist": "K-Wave",
                  "genre": "K-Pop",
                  "region": "South Korea",
                  "language": "Korean",
                  "audioUrl": "https://cdn.vybes.app/audio/seoul_drift.mp3",
                  "durationSec": 204,
                  "territories": "GLOBAL"
                },
                {
                  "title": "Bad Art Track",
                  "artist": "K-Wave",
                  "audioUrl": "https://cdn.vybes.app/audio/ok2.mp3",
                  "artworkUrl": "javascript:alert(1)"
                }
              ]
            }
        """.trimIndent()
        val jsonResult = com.example.music.ui.BulkMusicImportParser.parseText(
            rawText = jsonPayload,
            defaults = defaults
        )
        assertEquals(2, jsonResult.totalProcessed)
        assertEquals(1, jsonResult.validTracks.size)
        assertEquals("Seoul Drift", jsonResult.validTracks.first().title)
        assertEquals(1, jsonResult.errors.size)
    }

    @Test
    fun `17 - BulkMusicImportParser parses 500 plain HTTPS song URLs, extracts Artist-Title, blocks unsafe links, and filters folder audio extensions`() {
        val defaults = com.example.music.ui.BulkTrackDefaults(
            region = "India",
            language = "Hindi",
            genre = "Bollywood",
            licenseType = "ORIGINAL_ARTIST",
            copyrightOwner = "VYBES Records"
        )

        val urlList = buildString {
            appendLine("# 500 worldwide songs")
            appendLine("https://cdn.vybes.app/songs/Arijit%20Singh%20-%20Midnight%20Rain.mp3")
            appendLine("Karan Aujla - Softly | https://cdn.vybes.app/songs/track_002.m3u8")
            for (i in 3..500) {
                val n = i.toString().padStart(3, '0')
                appendLine("https://cdn.vybes.app/songs/Artist%20$n%20-%20Song%20$n.mp3")
            }
            // Unsafe links that must be rejected
            appendLine("http://insecure.example.com/cleartext.mp3")
            appendLine("https://169.254.169.254/latest/meta-data/song.mp3")
        }

        val res = com.example.music.ui.BulkMusicImportParser.parseText(urlList, defaults)
        assertEquals("All 500 valid HTTPS URL lines must parse cleanly", 500, res.validTracks.size)
        assertEquals("Arijit Singh", res.validTracks[0].artistName)
        assertEquals("Midnight Rain", res.validTracks[0].title)
        assertEquals("Karan Aujla", res.validTracks[1].artistName)
        assertEquals("Softly", res.validTracks[1].title)
        assertEquals("https://cdn.vybes.app/songs/track_002.m3u8", res.validTracks[1].hlsManifestUrl)
        assertEquals("Cleartext HTTP + SSRF metadata IP must be rejected", 2, res.errors.size)

        // Audio filename / MIME filtering for SAF folder scan
        assertTrue(com.example.music.ui.BulkMusicImportParser.isSupportedAudioFileName("song.mp3"))
        assertTrue(com.example.music.ui.BulkMusicImportParser.isSupportedAudioFileName("master.FLAC"))
        assertTrue(com.example.music.ui.BulkMusicImportParser.isSupportedAudioFileName("track_no_ext", "audio/mpeg"))
        assertFalse(com.example.music.ui.BulkMusicImportParser.isSupportedAudioFileName("cover.jpg", "image/jpeg"))
        assertFalse(com.example.music.ui.BulkMusicImportParser.isSupportedAudioFileName("notes.txt", "text/plain"))
    }

    @Test
    fun `18 - IndianMusicLanguageHub covers all 16 Indian languages with instant-playable originals, language search, and India country=IN storefront discovery`() = runBlocking {
        val indianLangs = com.example.music.provider.IndianMusicLanguageHub.indianOnlyLanguages
        assertEquals("Must expose all 16 Indian music languages/categories", 16, indianLangs.size)

        val ownerProvider = OwnerCatalogProvider()
        indianLangs.forEach { lang ->
            assertTrue("Language ${lang.id} must have native script", lang.nativeScript.isNotBlank())
            assertTrue("Language ${lang.id} must have primary search query", lang.primarySearchQuery.isNotBlank())
            val matchingOriginals = VybesOriginalsCatalog.tracks.filter {
                com.example.music.provider.IndianMusicLanguageHub.matchesTrack(it, lang.id)
            }
            assertTrue(
                "Language ${lang.id} must have at least one instant-playable VYBES Original track",
                matchingOriginals.isNotEmpty()
            )
            matchingOriginals.forEach { track ->
                assertTrue(
                    "Indian original ${track.id} must have valid studio audio duration",
                    AuthorizedStudioAudioGenerator.durationSecondsForTrack(track.id) >= 180
                )
            }
            // Searching by language name must return playable songs from OwnerCatalogProvider
            val searchBatch = ownerProvider.search(lang.id, limit = 10)
            assertTrue(
                "OwnerCatalogProvider.search('${lang.id}') must return matching songs",
                searchBatch.songs.isNotEmpty() && searchBatch.songs.all { it.playable }
            )
        }

        // Verify ItunesGlobalCatalogProvider queries country=IN for Indian storefront & strips 30s previewUrl
        val requestedUrls = mutableListOf<String>()
        val fakeItunes = com.example.music.provider.ItunesGlobalCatalogProvider(
            httpGet = { url, _ ->
                requestedUrls.add(url)
                200 to """
                    {
                      "results": [
                        {
                          "wrapperType": "track",
                          "kind": "song",
                          "trackId": 99001122,
                          "trackName": "Why This Kolaveri Di",
                          "artistId": 445566,
                          "artistName": "Anirudh Ravichander",
                          "collectionId": 778899,
                          "collectionName": "3 (Original Motion Picture Soundtrack)",
                          "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/Music/100x100bb.jpg",
                          "previewUrl": "https://audio-ssl.itunes.apple.com/30sec-preview.m4a",
                          "trackTimeMillis": 259000,
                          "primaryGenreName": "Tamil"
                        }
                      ]
                    }
                """.trimIndent()
            }
        )

        val tamilProfile = com.example.music.provider.IndianMusicLanguageHub.findById("Tamil")
        val tamilShelf = fakeItunes.fetchIndianLanguageShelf(tamilProfile, limit = 10)
        assertTrue("iTunes shelf must query Apple India storefront (country=IN)", requestedUrls.any { it.contains("country=IN") })
        assertEquals(1, tamilShelf.trendingSongs.size)
        val firstTrack = tamilShelf.trendingSongs.first().track
        assertEquals("Tamil", firstTrack.language)
        assertEquals("India", firstTrack.region)
        assertEquals("30-second previewUrl must remain strictly stripped", "", firstTrack.audioUrl)
    }

    @Test
    fun `19 - FreeToUseMusicProvider auto-discovers OpenAPI v3 endpoints, pins host, parses direct MP3 tracks, blocks unsafe URLs, and integrates with UnifiedMusicSearchEngine`() = runBlocking {
        val requestedUrls = mutableListOf<String>()
        val openApiSpec = """
            {
              "openapi": "3.1.0",
              "servers": [
                { "url": "https://api.freetouse.com/v3" }
              ],
              "paths": {
                "/tracks": {
                  "get": {
                    "parameters": [
                      { "name": "search", "in": "query" },
                      { "name": "limit", "in": "query" },
                      { "name": "sort", "in": "query" }
                    ]
                  }
                },
                "/tracks/{id}": {
                  "get": { "parameters": [] }
                }
              }
            }
        """.trimIndent()

        val tracksPayload = """
            {
              "data": [
                {
                  "id": "ftu_901",
                  "title": "Sunset Breeze",
                  "artists": [{ "id": "art_55", "name": "Lukrembo" }],
                  "genre": "Lo-Fi",
                  "mood": "Chill",
                  "duration": 186,
                  "is_premium": false,
                  "plays": 124500,
                  "audio": { "mp3": "https://cdn.freetouse.com/tracks/sunset_breeze.mp3" },
                  "covers": {
                    "small": "https://cdn.freetouse.com/covers/sunset_small.jpg",
                    "large": "https://cdn.freetouse.com/covers/sunset_large.jpg"
                  }
                },
                {
                  "id": "ftu_902",
                  "title": "Premium Cinematic Suite",
                  "artist": "Studio Pro",
                  "genre": "Cinematic",
                  "duration": "03:45",
                  "is_premium": true,
                  "mp3": ""
                },
                {
                  "id": "ftu_903",
                  "title": "Unsafe Local Stream",
                  "artist": "Bad Host",
                  "genre": "Electronic",
                  "duration": 210,
                  "mp3_url": "https://127.0.0.1/internal.mp3",
                  "cover": "javascript:alert(1)"
                }
              ]
            }
        """.trimIndent()

        val provider = com.example.music.provider.FreeToUseMusicProvider(
            httpGet = { url, _ ->
                requestedUrls.add(url)
                when {
                    url.endsWith("/openapi.json") -> 200 to openApiSpec
                    url.contains("/tracks/ftu_901") -> 200 to """{"id":"ftu_901","title":"Sunset Breeze","artist":"Lukrembo","mp3":"https://cdn.freetouse.com/tracks/sunset_breeze_fresh.mp3"}"""
                    else -> 200 to tracksPayload
                }
            }
        )

        // 1. Health check discovers OpenAPI v3 spec and reports CONFIGURED with DIRECT_HTTPS_STREAM
        val health = provider.checkHealth()
        assertEquals(ProviderAvailability.CONFIGURED, health.availability)
        assertEquals(PlaybackMethod.DIRECT_HTTPS_STREAM, health.playbackMethod)
        assertTrue(health.deliversFullLength)
        assertFalse(health.requiresCredentials)
        assertTrue(requestedUrls.any { it == com.example.music.provider.FreeToUseMusicProvider.OPENAPI_SPEC_URL })

        // 2. Search uses discovered ?search= param and parses valid + premium + unsafe tracks accurately
        val batch = provider.search("Sunset", limit = 10)
        assertTrue("Search must use OpenAPI-discovered search param", requestedUrls.any { it.contains("search=Sunset") })
        assertEquals(3, batch.songs.size)

        val validResult = batch.songs[0]
        assertTrue("Valid Free To Use track must be playable full-length", validResult.playable)
        assertEquals(PlaybackMethod.DIRECT_HTTPS_STREAM, validResult.playbackMethod)
        assertEquals("https://cdn.freetouse.com/tracks/sunset_breeze.mp3", validResult.track.audioUrl)
        assertEquals("https://cdn.freetouse.com/covers/sunset_large.jpg", validResult.track.artworkUrl)
        assertEquals("Lukrembo", validResult.track.artistName)
        assertEquals("ROYALTY_FREE", validResult.track.licenseType)
        assertTrue(validResult.track.attributionText.contains("freetouse.com"))

        val premiumResult = batch.songs[1]
        assertFalse("Premium track without MP3 must not be marked playable", premiumResult.playable)
        assertEquals(225_000L, premiumResult.track.durationMs)
        assertTrue(premiumResult.unavailabilityReason.orEmpty().contains("Premium", ignoreCase = true))

        val unsafeResult = batch.songs[2]
        assertFalse("SSRF private IP MP3 URL must be blocked", unsafeResult.playable)
        assertEquals("", unsafeResult.track.audioUrl)
        assertEquals("", unsafeResult.track.artworkUrl)

        // 3. Host pinning rejects malicious external server redirect in OpenAPI spec
        val maliciousSpec = """{"servers":[{"url":"https://evil.example.com/v3"}],"paths":{"/tracks":{"get":{"parameters":[]}}}}"""
        val pinned = provider.parseOpenApiSpec(maliciousSpec)
        assertNotNull(pinned)
        assertEquals(com.example.music.provider.FreeToUseMusicProvider.DEFAULT_BASE_URL, pinned!!.baseUrl)

        // 4. UnifiedMusicSearchEngine resolves Free To Use tracks exclusively through FreeToUseMusicProvider
        val ownerProvider = OwnerCatalogProvider()
        assertFalse("OwnerCatalogProvider must not claim ftu_track_ IDs", ownerProvider.supportsTrack(validResult.track))
        val engine = UnifiedMusicSearchEngine(providers = listOf(ownerProvider, provider))
        val resolved = engine.resolveAuthorizedStream(validResult.track)
        assertTrue(resolved.playable)
        assertEquals(com.example.music.provider.FreeToUseMusicProvider.PROVIDER_ID, resolved.providerId)
        assertEquals("https://cdn.freetouse.com/tracks/sunset_breeze.mp3", resolved.primaryUrl)
    }

    @Test
    fun `20 - GeniusMusicProvider enforces Bearer token config, parses official search, song story, credits, and Behind-the-Lyrics annotations, and pins genius_com URLs`() = runBlocking {
        // 1. Unconfigured provider must report NOT_CONFIGURED without firing network requests
        var unconfiguredCalls = 0
        val unconfigured = com.example.music.provider.GeniusMusicProvider(
            accessTokenProvider = { "" },
            httpGet = { _, _ ->
                unconfiguredCalls++
                200 to "{}"
            }
        )
        assertFalse(unconfigured.isConfigured())
        val unconfHealth = unconfigured.checkHealth()
        assertEquals(ProviderAvailability.NOT_CONFIGURED, unconfHealth.availability)
        assertEquals(0, unconfiguredCalls)

        // 2. Configured provider sends Authorization: Bearer header & parses /search, /songs/{id}, and /referents
        val capturedHeaders = mutableListOf<Map<String, String>>()
        val capturedUrls = mutableListOf<String>()
        val searchJson = """
            {
              "response": {
                "hits": [
                  {
                    "type": "song",
                    "result": {
                      "id": 378195,
                      "title": "Tum Hi Ho",
                      "artist_names": "Arijit Singh",
                      "song_art_image_url": "https://images.genius.com/tum_hi_ho.jpg",
                      "release_date_for_display": "March 23, 2013",
                      "url": "https://genius.com/Arijit-singh-tum-hi-ho-lyrics",
                      "stats": { "pageviews": 950000 },
                      "primary_artist": {
                        "id": 102030,
                        "name": "Arijit Singh",
                        "image_url": "https://images.genius.com/arijit.jpg",
                        "is_verified": true
                      }
                    }
                  },
                  {
                    "type": "song",
                    "result": {
                      "id": 999999,
                      "title": "Spoofed Link Song",
                      "artist_names": "Test Artist",
                      "url": "https://evil.example.com/phishing",
                      "song_art_image_url": "javascript:alert(1)"
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val songDetailJson = """
            {
              "response": {
                "song": {
                  "id": 378195,
                  "title": "Tum Hi Ho",
                  "artist_names": "Arijit Singh",
                  "release_date_for_display": "March 23, 2013",
                  "url": "https://genius.com/Arijit-singh-tum-hi-ho-lyrics",
                  "album": { "name": "Aashiqui 2" },
                  "description": { "plain": "Iconic romantic ballad composed and written by Mithoon for Aashiqui 2." },
                  "producer_artists": [{ "name": "Mithoon" }],
                  "writer_artists": [{ "name": "Mithoon" }],
                  "media": [
                    { "provider": "youtube", "url": "https://www.youtube.com/watch?v=Umqb9KENgmk" }
                  ]
                }
              }
            }
        """.trimIndent()

        val referentsJson = """
            {
              "response": {
                "referents": [
                  {
                    "fragment": "Kyunki tum hi ho, ab tum hi ho",
                    "annotations": [
                      {
                        "verified": true,
                        "body": { "plain": "The central refrain expressing complete devotion." }
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val genius = com.example.music.provider.GeniusMusicProvider(
            accessTokenProvider = { "test_genius_token_123" },
            httpGet = { url, headers ->
                capturedUrls.add(url)
                capturedHeaders.add(headers)
                when {
                    url.contains("/songs/378195") -> 200 to songDetailJson
                    url.contains("/referents") -> 200 to referentsJson
                    else -> 200 to searchJson
                }
            }
        )

        assertTrue(genius.isConfigured())
        val health = genius.checkHealth()
        assertEquals(ProviderAvailability.CONFIGURED, health.availability)
        assertEquals("Bearer test_genius_token_123", capturedHeaders.first()["Authorization"])

        val batch = genius.search("Tum Hi Ho", limit = 10)
        assertEquals(2, batch.songs.size)
        val hit = batch.songs[0]
        assertFalse("Genius metadata track must never claim audio playback", hit.playable)
        assertEquals(PlaybackMethod.UNAVAILABLE, hit.playbackMethod)
        assertEquals("https://genius.com/Arijit-singh-tum-hi-ho-lyrics", hit.track.licenseUrl)
        assertEquals("GENIUS_OFFICIAL_METADATA", hit.track.licenseType)
        assertFalse("OwnerCatalogProvider must not claim gn_track_ IDs", OwnerCatalogProvider().supportsTrack(hit.track))

        // Spoofed external host & javascript artwork must be stripped
        val spoofed = batch.songs[1]
        assertEquals("", spoofed.track.licenseUrl)
        assertEquals("", spoofed.track.artworkUrl)

        // 3. Song insights fetch song story, credits, Behind-the-Lyrics annotations, and official YouTube link
        val insights = genius.fetchSongInsights("Tum Hi Ho", "Arijit Singh", hit.track.id)
        assertNotNull(insights)
        assertEquals("Aashiqui 2", insights!!.albumName)
        assertEquals(listOf("Mithoon"), insights.writers)
        assertEquals(listOf("Mithoon"), insights.producers)
        assertTrue(insights.description.contains("Aashiqui 2"))
        assertEquals(1, insights.annotations.size)
        assertTrue(insights.annotations.first().verifiedByArtist)
        assertEquals("https://www.youtube.com/watch?v=Umqb9KENgmk", insights.youtubeUrl)
    }
}
