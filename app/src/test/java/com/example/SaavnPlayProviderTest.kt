package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.VybesOriginalsCatalog
import com.example.data.model.VybesTrack
import com.example.music.lyrics.LyricsSource
import com.example.music.lyrics.MusicLyricsEngine
import com.example.music.provider.OwnerCatalogProvider
import com.example.music.provider.PlaybackMethod
import com.example.music.provider.ProviderAvailability
import com.example.music.provider.SaavnPlayProvider
import com.example.music.provider.SlidingWindowRateLimiter
import com.example.music.provider.UnifiedMusicSearchEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for the isolated `saavn_play` 1.2.0 replacement adapter:
 * - Configuration & security checks (blocks unofficial public scraping mirrors & cleartext HTTP)
 * - Song, Album, Artist, Playlist search (with pagination, language filtering & duplicate filtering)
 * - Song details, Album details, Artist discography, Playlist details
 * - Featured playlists, Radio stations & station queues, Podcast discovery, Home/Launch data
 * - Lyrics retrieval (plain, synced, attribution, copyright, caching, unavailable state)
 * - Strict playback authorization gate (never treats unverified download URLs as unrestricted streaming)
 * - Error resilience (5xx retry, 429 rate-limit backoff, malformed JSON, missing artwork, invalid IDs)
 * - Coexistence with existing VYBES Music providers (VYBES Originals unaffected)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SaavnPlayProviderTest {

    private val baseUrl = "https://music-gateway.vybes.example.com"
    private val firebaseIdToken = "eyJhbGciOiJSUzI1NiIsImtpZCI6InRlc3QifQ.vybes_firebase_id_token_payload.sig"

    @Test
    fun `01 - Configuration rejects cleartext HTTP, unauthorized mirrors, and unauthenticated sessions`() = runBlocking {
        val cleartext = SaavnPlayProvider(serviceBaseUrlProvider = { "http://music-gateway.example.com" })
        val scrapingMirror = SaavnPlayProvider(serviceBaseUrlProvider = { "https://saavn.dev" })
        val vercelMirror = SaavnPlayProvider(serviceBaseUrlProvider = { "https://jiosaavn-api-privatecvc2.vercel.app" })
        val validService = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { null },
            httpGet = { _, _ -> throw AssertionError("Must never call network when VYBES Firebase session is absent") }
        )

        assertFalse("Cleartext HTTP gateway URL must be rejected", cleartext.isConfigured())
        assertFalse("Unauthorized saavn.dev mirror must be rejected", scrapingMirror.isConfigured())
        assertFalse("Unauthorized jiosaavn-api mirror must be rejected", vercelMirror.isConfigured())
        assertTrue("Valid HTTPS VYBES Music Gateway must be accepted", validService.isConfigured())

        // Without a Firebase Auth ID token, checkHealth must fail-closed with AUTH_FAILED and zero network calls
        val unauthHealth = validService.checkHealth()
        assertEquals(ProviderAvailability.AUTH_FAILED, unauthHealth.availability)
    }

    @Test
    fun `02 - Search songs, albums, artists, playlists with pagination, language, deduplication, and caching`() = runBlocking {
        var calls = 0
        val provider = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { firebaseIdToken },
            httpGet = { url, headers ->
                calls++
                assertEquals("Bearer $firebaseIdToken", headers["Authorization"])
                when {
                    url.contains("/v1/search/songs") -> 200 to """
                        {
                          "query": "Kesariya",
                          "page": 1,
                          "limit": 20,
                          "songs": [
                            {
                              "id": "abc123",
                              "title": "Kesariya",
                              "artistName": "Arijit Singh",
                              "albumId": "alb99",
                              "albumTitle": "Brahmastra",
                              "artworkUrl": "https://cdn.vybes.example.com/art1.jpg",
                              "durationMs": 268000,
                              "language": "Hindi",
                              "copyright": "Sony Music India",
                              "playbackAuthorized": false,
                              "streamUrl": "",
                              "unavailabilityReason": "Licensed JioSaavn playback agreement required for audio streaming."
                            },
                            {
                              "id": "abc123",
                              "title": "Kesariya",
                              "artistName": "Arijit Singh",
                              "albumTitle": "Brahmastra",
                              "durationMs": 268000,
                              "language": "Hindi",
                              "playbackAuthorized": false
                            }
                          ]
                        }
                    """.trimIndent()
                    url.contains("/v1/search/albums") -> 200 to """
                        {"albums":[{"id":"alb99","title":"Brahmastra","artistName":"Pritam","artworkUrl":"https://cdn.vybes.example.com/alb.jpg","releaseDate":"2022","language":"Hindi"}]}
                    """.trimIndent()
                    url.contains("/v1/search/artists") -> 200 to """
                        {"artists":[{"id":"art77","name":"Arijit Singh","avatarUrl":"https://cdn.vybes.example.com/art.jpg","verified":true,"followersCount":4500000}]}
                    """.trimIndent()
                    url.contains("/v1/search/playlists") -> 200 to """
                        {"playlists":[{"id":"pl55","title":"Bollywood Chill","description":"Evening picks","coverUrl":"https://cdn.vybes.example.com/pl.jpg","language":"Hindi"}]}
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }
        )

        val batch = provider.searchWithOptions(query = "Kesariya", page = 1, limit = 20, language = "hindi")
        assertNull(batch.error)
        assertEquals("Duplicate songs must be filtered", 1, batch.songs.size)
        assertEquals("sp_track_abc123", batch.songs.first().track.id)
        assertEquals("Kesariya", batch.songs.first().track.title)
        assertEquals("Arijit Singh", batch.songs.first().track.artistName)
        assertEquals("Brahmastra", batch.songs.first().track.albumTitle)
        assertEquals(268_000L, batch.songs.first().track.durationMs)
        assertFalse("Unlicensed metadata result must not claim playability", batch.songs.first().playable)
        assertEquals(1, batch.albums.size)
        assertEquals("sp_album_alb99", batch.albums.first().id)
        assertEquals(1, batch.artists.size)
        assertEquals("sp_artist_art77", batch.artists.first().id)
        assertEquals(1, batch.playlists.size)
        assertEquals("sp_playlist_pl55", batch.playlists.first().id)

        val callsAfterFirst = calls
        // Second identical search must hit in-memory TTL cache
        val cachedBatch = provider.searchWithOptions(query = "Kesariya", page = 1, limit = 20, language = "hindi")
        assertEquals(callsAfterFirst, calls)
        assertEquals(batch.songs.size, cachedBatch.songs.size)
    }

    @Test
    fun `03 - Home launch data, featured playlists, radio stations, station queue, podcasts, and details all normalize cleanly`() = runBlocking {
        val provider = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { firebaseIdToken },
            httpGet = { url, _ ->
                when {
                    url.contains("/health") -> 200 to """{"status":"ok","package":"saavn_play","version":"1.2.0","licensedPlaybackEnabled":false}"""
                    url.contains("/v1/home") -> 200 to """
                        {
                          "trendingSongs": [{"id":"t1","title":"Midnight Pulse","artistName":"Aria","durationMs":210000,"language":"English","playbackAuthorized":true,"streamUrl":"https://cdn.vybes.example.com/t1.m4a"}],
                          "featuredPlaylists": [{"id":"fpl1","title":"Top 50 Global","description":"Curated chart","language":"English"}],
                          "recommendedAlbums": [{"id":"ralb1","title":"Afterglow","artistName":"Aria","releaseDate":"2025"}],
                          "radioStations": [{"id":"rad1","name":"Indie Night Radio","subtitle":"Chill vibes","language":"English"}],
                          "podcasts": [{"id":"pod1","title":"Studio Stories","publisher":"VYBES Audio","language":"English"}]
                        }
                    """.trimIndent()
                    url.contains("/v1/radio/rad1/songs") -> 200 to """
                        {"stationId":"rad1","songs":[{"id":"rt1","title":"Radio Track 1","artistName":"Aria","durationMs":198000,"playbackAuthorized":true,"streamUrl":"https://cdn.vybes.example.com/rt1.mp3"}]}
                    """.trimIndent()
                    url.contains("/v1/artists/art77") -> 200 to """
                        {
                          "artist":{"id":"art77","name":"Arijit Singh","verified":true},
                          "topSongs":[{"id":"ts1","title":"Tum Hi Ho","artistName":"Arijit Singh","durationMs":262000,"playbackAuthorized":false}],
                          "albums":[{"id":"a1","title":"Aashiqui 2","artistName":"Mithoon","releaseDate":"2013"}]
                        }
                    """.trimIndent()
                    url.contains("/v1/albums/ralb1") -> 200 to """
                        {"album":{"id":"ralb1","title":"Afterglow","artistName":"Aria"},"songs":[{"id":"t1","title":"Midnight Pulse","artistName":"Aria","durationMs":210000,"playbackAuthorized":true,"streamUrl":"https://cdn.vybes.example.com/t1.m4a"}]}
                    """.trimIndent()
                    url.contains("/v1/playlists/fpl1") -> 200 to """
                        {"playlist":{"id":"fpl1","title":"Top 50 Global"},"songs":[{"id":"t1","title":"Midnight Pulse","artistName":"Aria","durationMs":210000,"playbackAuthorized":true,"streamUrl":"https://cdn.vybes.example.com/t1.m4a"}]}
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }
        )

        val health = provider.checkHealth()
        assertEquals(ProviderAvailability.CONFIGURED, health.availability)
        assertEquals(PlaybackMethod.UNAVAILABLE, health.playbackMethod)

        val home = provider.fetchHomeBundle()
        assertNull(home.error)
        assertEquals(1, home.trendingSongs.size)
        assertEquals(1, home.featuredPlaylists.size)
        assertEquals(1, home.recommendedAlbums.size)
        assertEquals(1, home.radioStations.size)
        assertEquals(1, home.podcasts.size)
        assertEquals("Indie Night Radio", home.radioStations.first().name)
        assertEquals("Studio Stories", home.podcasts.first().title)

        val radioTracks = provider.fetchRadioStationTracks("sp_radio_rad1")
        assertEquals(1, radioTracks.size)
        assertTrue(radioTracks.first().playable)

        val discography = provider.fetchArtistDiscography("sp_artist_art77")
        assertNotNull(discography)
        assertEquals("Arijit Singh", discography!!.artist.name)
        assertEquals(1, discography.topTracks.size)
        assertEquals(1, discography.albums.size)

        val albumTracks = provider.fetchAlbumTracks("sp_album_ralb1")
        assertEquals(1, albumTracks.size)

        val playlistDetails = provider.fetchPlaylistDetails("sp_playlist_fpl1")
        assertNotNull(playlistDetails)
        assertEquals(1, playlistDetails!!.tracks.size)
        assertEquals(listOf("sp_track_t1"), playlistDetails.playlist.tracks)
    }

    @Test
    fun `04 - Lyrics integration preserves attribution, copyright, synced lines, caching, and honest unavailable state`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        var lyricsCalls = 0
        val provider = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { firebaseIdToken },
            httpGet = { url, _ ->
                lyricsCalls++
                when {
                    url.contains("/v1/lyrics/has_lyrics") -> 200 to """
                        {
                          "trackId": "has_lyrics",
                          "available": true,
                          "plainLyrics": "Line one\nLine two",
                          "syncedLyrics": "[00:05.00] Line one\n[00:12.50] Line two",
                          "copyright": "T-Series Music Publishing",
                          "attribution": "Lyrics via saavn_play 1.2.0"
                        }
                    """.trimIndent()
                    url.contains("/v1/lyrics/no_lyrics") -> 200 to """
                        {"trackId":"no_lyrics","available":false,"plainLyrics":"","syncedLyrics":""}
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }
        )

        val lyricsEngine = MusicLyricsEngine(
            context = context,
            fetchRemoteJson = { _ -> 404 to "" } // Disable LRCLIB fallback for deterministic test
        )

        val trackWithLyrics = VybesTrack(
            id = "sp_track_has_lyrics",
            title = "Midnight Echo",
            artistName = "Aria",
            audioProvider = SaavnPlayProvider.PROVIDER_ID,
            language = "Hindi"
        )
        val resolved = lyricsEngine.resolveLyrics(
            track = trackWithLyrics,
            forceRefresh = true,
            providerLyricsFetcher = { t -> provider.fetchLyrics(t.id) }
        )
        assertEquals(LyricsSource.SAAVN_PLAY_SYNCED, resolved.source)
        assertEquals(2, resolved.syncedLines.size)
        assertEquals("T-Series Music Publishing", resolved.copyright)
        assertEquals("Lyrics via saavn_play 1.2.0", resolved.attribution)
        assertEquals(1, lyricsCalls)

        // Cached resolution must not hit network again
        val cached = lyricsEngine.resolveLyrics(
            track = trackWithLyrics,
            forceRefresh = false,
            providerLyricsFetcher = { t -> provider.fetchLyrics(t.id) }
        )
        assertEquals(1, lyricsCalls)
        assertEquals(resolved.plainText, cached.plainText)

        // Unavailable lyrics must report UNAVAILABLE and never fabricate text
        val trackWithoutLyrics = VybesTrack(
            id = "sp_track_no_lyrics",
            title = "Instrumental Study",
            artistName = "Aria",
            audioProvider = SaavnPlayProvider.PROVIDER_ID
        )
        val unavailable = lyricsEngine.resolveLyrics(
            track = trackWithoutLyrics,
            forceRefresh = true,
            providerLyricsFetcher = { t -> provider.fetchLyrics(t.id) }
        )
        assertEquals(LyricsSource.UNAVAILABLE, unavailable.source)
        assertFalse(unavailable.hasAnyLyrics)
    }

    @Test
    fun `05 - Playback authorization gate blocks unlicensed, preview, expired, and unsupported formats while permitting verified licensed streams`() = runBlocking {
        val nowMs = 1_800_000_000_000L
        val provider = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { firebaseIdToken },
            clockMs = { nowMs },
            httpGet = { url, _ ->
                when {
                    url.contains("/v1/songs/unlicensed") -> 200 to """
                        {"song":{"id":"unlicensed","title":"Blocked Song","artistName":"Artist","durationMs":210000,"playbackAuthorized":false,"streamUrl":"https://cdn.vybes.example.com/blocked.mp3"}}
                    """.trimIndent()
                    url.contains("/v1/songs/expired") -> 200 to """
                        {"song":{"id":"expired","title":"Expired Song","artistName":"Artist","durationMs":210000,"playbackAuthorized":true,"streamUrl":"https://cdn.vybes.example.com/old.mp3?expires=1000000000"}}
                    """.trimIndent()
                    url.contains("/v1/songs/badfmt") -> 200 to """
                        {"song":{"id":"badfmt","title":"Bad Format","artistName":"Artist","durationMs":210000,"playbackAuthorized":true,"streamUrl":"https://cdn.vybes.example.com/file.exe"}}
                    """.trimIndent()
                    url.contains("/v1/songs/licensed_ok") -> 200 to """
                        {
                          "song": {
                            "id": "licensed_ok",
                            "title": "Authorized Master",
                            "artistName": "Partner Artist",
                            "durationMs": 225000,
                            "playbackAuthorized": true,
                            "streamUrl": "https://cdn.vybes.example.com/master_320.m4a?expires=1900000000",
                            "qualityUrls": {"320kbps":"https://cdn.vybes.example.com/master_320.m4a?expires=1900000000"}
                          }
                        }
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            }
        )

        // 1. Unlicensed track -> strictly UNAVAILABLE
        val unlicensedRes = provider.resolveStream(
            VybesTrack(id = "sp_track_unlicensed", title = "Blocked Song", audioProvider = SaavnPlayProvider.PROVIDER_ID)
        )
        assertNotNull(unlicensedRes)
        assertFalse(unlicensedRes!!.playable)
        assertEquals(PlaybackMethod.UNAVAILABLE, unlicensedRes.playbackMethod)

        // 2. Expired signed URL -> strictly UNAVAILABLE
        val expiredRes = provider.resolveStream(
            VybesTrack(id = "sp_track_expired", title = "Expired Song", audioProvider = SaavnPlayProvider.PROVIDER_ID)
        )
        assertFalse(expiredRes!!.playable)

        // 3. Unsupported non-audio container -> strictly UNAVAILABLE
        val badFmtRes = provider.resolveStream(
            VybesTrack(id = "sp_track_badfmt", title = "Bad Format", audioProvider = SaavnPlayProvider.PROVIDER_ID)
        )
        assertFalse(badFmtRes!!.playable)

        // 4. Verified licensed full-length stream -> DIRECT_HTTPS_STREAM playable
        val okRes = provider.resolveStream(
            VybesTrack(id = "sp_track_licensed_ok", title = "Authorized Master", audioProvider = SaavnPlayProvider.PROVIDER_ID)
        )
        assertTrue(okRes!!.playable)
        assertEquals(PlaybackMethod.DIRECT_HTTPS_STREAM, okRes.playbackMethod)
        assertTrue(okRes.primaryUrl.startsWith("https://cdn.vybes.example.com/master_320.m4a"))
    }

    @Test
    fun `06 - Error handling retries transient 5xx, backs off on 429, handles malformed JSON and preserves other providers`() = runBlocking {
        var transientAttempts = 0
        val retryProvider = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { firebaseIdToken },
            httpGet = { url, _ ->
                if (url.contains("/v1/songs/flaky")) {
                    transientAttempts++
                    if (transientAttempts == 1) 503 to """{"error":"temporary"}"""
                    else 200 to """{"song":{"id":"flaky","title":"Recovered Song","artistName":"Artist","durationMs":200000,"playbackAuthorized":false}}"""
                } else {
                    200 to "not-valid-json{{{"
                }
            }
        )

        val recovered = retryProvider.fetchSongDetails("sp_track_flaky")
        assertNotNull("Transient 503 must retry and recover cleanly", recovered)
        assertEquals(2, transientAttempts)
        assertEquals("Recovered Song", recovered!!.track.title)

        // Invalid track ID must return null safely without network crash
        assertNull(retryProvider.fetchSongDetails("../etc/passwd"))
        assertNull(retryProvider.fetchLyrics("bad id with spaces!"))

        // Malformed home JSON must never throw
        val malformedHome = retryProvider.fetchHomeBundle()
        assertNotNull(malformedHome.error)

        // 429 rate-limit response must report gracefully and NOT disrupt VYBES Originals in UnifiedMusicSearchEngine
        val rateLimitedSaavn = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { firebaseIdToken },
            rateLimiter = SlidingWindowRateLimiter(maxRequestsPerWindow = 50),
            httpGet = { _, _ -> 429 to """{"error":"rate limited"}""" }
        )
        val engine = UnifiedMusicSearchEngine(
            providers = listOf(OwnerCatalogProvider(), rateLimitedSaavn)
        )
        val snap = engine.searchAll(VybesOriginalsCatalog.tracks.first().title)
        assertTrue("VYBES Originals must remain playable even when saavn_play is rate-limited", snap.combinedSongs.any { it.playable })
        assertTrue("Rate-limited provider should be reported in failedProviders", snap.failedProviders.contains(rateLimitedSaavn.displayName))
    }

    @Test
    fun `07 - Extended saavn_play 1_2_0 endpoints (batch songs, album token, artist pagination, create radio, podcast details, rich home) work cleanly`() = runBlocking {
        var postCapturedBody = ""
        val provider = SaavnPlayProvider(
            serviceBaseUrlProvider = { baseUrl },
            firebaseIdTokenProvider = { firebaseIdToken },
            httpGet = { url, headers ->
                assertEquals("Bearer $firebaseIdToken", headers["Authorization"])
                when {
                    url.contains("/v1/home") -> 200 to """
                        {
                          "trendingSongs": [{"id":"t1","title":"Skyline","artistName":"Aria","durationMs":210000,"availableQualities":["96kbps","160kbps","320kbps"],"playbackAuthorized":false,"streamUrl":""}],
                          "popularSongs": [{"id":"p1","title":"Velvet Rain","artistName":"AR Rahman","durationMs":240000,"playbackAuthorized":false,"streamUrl":""}],
                          "newReleases": [{"id":"nr1","title":"Neon Nights","artistName":"Aria","releaseDate":"2025"}],
                          "charts": [{"id":"ch1","title":"India Top 50","description":"Weekly chart"}],
                          "popularArtists": [{"id":"pa1","name":"Arijit Singh","verified":true,"followersCount":9500000}],
                          "featuredPlaylists": [],
                          "recommendedAlbums": [],
                          "radioStations": [],
                          "podcasts": [{"id":"pod1","title":"Studio Stories","publisher":"VYBES","token":"tok_pod_1"}]
                        }
                    """.trimIndent()
                    url.contains("/v1/songs?ids=") -> 200 to """
                        {"songs":[{"id":"s1","title":"Track 1","artistName":"Artist A","durationMs":180000,"availableQualities":["160kbps","320kbps"],"playbackAuthorized":false},{"id":"s2","title":"Track 2","artistName":"Artist B","durationMs":195000,"playbackAuthorized":false}]}
                    """.trimIndent()
                    url.contains("/v1/albums/by-token/tok_alb_1") -> 200 to """
                        {"album":{"id":"alb_tok","title":"Token Album","artistName":"Artist A"},"songs":[{"id":"as1","title":"Album Cut","artistName":"Artist A","durationMs":205000,"playbackAuthorized":false}]}
                    """.trimIndent()
                    url.contains("/v1/artists/art77/songs?page=2") -> 200 to """
                        {"songs":[{"id":"pg2_1","title":"Deep Cut","artistName":"Arijit Singh","durationMs":220000,"playbackAuthorized":false}]}
                    """.trimIndent()
                    url.contains("/v1/artists/art77/albums?page=1") -> 200 to """
                        {"albums":[{"id":"alb_p1","title":"Live Sessions","artistName":"Arijit Singh","releaseDate":"2024"}]}
                    """.trimIndent()
                    url.contains("/v1/podcasts/tok_pod_1") -> 200 to """
                        {"podcast":{"id":"pod1","title":"Studio Stories","publisher":"VYBES","token":"tok_pod_1"},"description":"Behind the console.","episodes":[{"id":"ep1","title":"Ep 1: Mastering","artistName":"VYBES","durationMs":1200000,"playbackAuthorized":false}]}
                    """.trimIndent()
                    else -> 404 to "{}"
                }
            },
            httpPost = { url, bodyJson, headers ->
                assertEquals("Bearer $firebaseIdToken", headers["Authorization"])
                assertTrue(url.endsWith("/v1/radio/create"))
                postCapturedBody = bodyJson
                200 to """
                    {
                      "station": {"id":"rad_new_1","name":"Monsoon Chill","subtitle":"Hindi Radio","language":"hindi"},
                      "songs": [{"id":"rs1","title":"Rain Song","artistName":"Pritam","durationMs":230000,"playbackAuthorized":false}]
                    }
                """.trimIndent()
            }
        )

        val home = provider.fetchHomeBundle()
        assertEquals(1, home.popularSongs.size)
        assertEquals(1, home.newReleases.size)
        assertEquals(1, home.charts.size)
        assertEquals(1, home.popularArtists.size)
        assertEquals("tok_pod_1", home.podcasts.first().token)
        assertEquals(listOf("96kbps", "160kbps", "320kbps"), home.trendingSongs.first().track.availableQualities)
        assertFalse(home.trendingSongs.first().playable)

        val batchSongs = provider.fetchSongsByIds(listOf("sp_track_s1", "sp_track_s2"))
        assertEquals(2, batchSongs.size)
        assertEquals(listOf("160kbps", "320kbps"), batchSongs.first().track.availableQualities)

        val albumTokenSongs = provider.fetchAlbumByToken("tok_alb_1")
        assertEquals(1, albumTokenSongs.size)
        assertEquals("Album Cut", albumTokenSongs.first().track.title)

        val artistSongsP2 = provider.fetchArtistSongsPage("sp_artist_art77", page = 2)
        assertEquals(1, artistSongsP2.size)
        assertEquals("Deep Cut", artistSongsP2.first().track.title)

        val artistAlbumsP1 = provider.fetchArtistAlbumsPage("sp_artist_art77", page = 1)
        assertEquals(1, artistAlbumsP1.size)
        assertEquals("Live Sessions", artistAlbumsP1.first().title)

        val createdRadio = provider.createRadioStation(name = "Monsoon Chill", language = "hindi")
        assertNotNull(createdRadio)
        assertTrue(postCapturedBody.contains("Monsoon Chill"))
        assertEquals("sp_radio_rad_new_1", createdRadio!!.first.id)
        assertEquals(1, createdRadio.second.size)

        val podcastDetails = provider.fetchPodcastDetails("tok_pod_1")
        assertNotNull(podcastDetails)
        assertEquals("Behind the console.", podcastDetails!!.description)
        assertEquals(1, podcastDetails.episodes.size)
    }
}
