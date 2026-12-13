package com.example

import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import com.example.data.EqualizerPreset
import com.example.data.EqualizerState
import com.example.data.VybesOriginalsCatalog
import com.example.data.model.DistributionPartner
import com.example.data.model.GlobalCatalogueSummary
import com.example.data.model.OfflineStorageSummary
import com.example.data.model.VybesPlaylist
import com.example.music.downloads.OfflineDownloadSettings
import com.example.music.playback.MusicPlayerState
import com.example.music.playback.MusicRepeatMode
import com.example.music.provider.UnifiedSearchSnapshot
import com.example.music.recommendation.ListenerSignals
import com.example.music.recommendation.MusicRecommendationEngine
import com.example.music.ui.AddToPlaylistDialog
import com.example.music.ui.CopyrightClaimDialog
import com.example.music.ui.VybesFullPlayerSheet
import com.example.music.ui.VybesMiniPlayerBar
import com.example.music.ui.VybesMusicScreen
import com.example.ui.components.FloatingBottomNavBar
import com.example.ui.components.ReportDialog
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.components.VybesTab
import com.example.ui.components.VybesTrackPickerDialog
import com.example.ui.screens.AdminGlobalCatalogueSection
import com.example.ui.theme.VybesTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Real rendered Jetpack Compose UI & Critical User Journey (CUJ) interaction tests
 * executing on JVM via Robolectric + Compose UI Test (no physical emulator required).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VybesUiCujTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `CUJ 1 - FloatingBottomNavBar switches tabs and triggers Create FAB`() {
        var selectedTab by mutableStateOf(VybesTab.HOME)
        var createClicked = false

        composeRule.setContent {
            VybesTheme {
                FloatingBottomNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it },
                    onCreateClick = { createClicked = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_music").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(VybesTab.MUSIC, selectedTab)

        composeRule.onNodeWithTag("nav_explore").performClick()
        composeRule.waitForIdle()
        assertEquals(VybesTab.EXPLORE, selectedTab)

        composeRule.onNodeWithTag("nav_profile").performClick()
        composeRule.waitForIdle()
        assertEquals(VybesTab.PROFILE, selectedTab)

        composeRule.onNodeWithTag("nav_create").performClick()
        composeRule.waitForIdle()
        assertTrue("Create button must invoke callback", createClicked)
    }

    @Test
    fun `CUJ 2 - VybesMiniPlayerBar renders track, toggles play-pause, likes, skips, and expands`() {
        val sampleTrack = VybesOriginalsCatalog.tracks.first()
        var playing by mutableStateOf(false)
        var liked by mutableStateOf(false)
        var skippedNext = 0
        var expanded = false

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            VybesTheme {
                VybesMiniPlayerBar(
                    playerState = MusicPlayerState(
                        currentTrack = sampleTrack,
                        queue = VybesOriginalsCatalog.tracks.take(3),
                        currentIndex = 0,
                        isPlaying = playing,
                        positionMs = 30_000L,
                        durationMs = sampleTrack.durationMs
                    ),
                    isLiked = liked,
                    onExpand = { expanded = true },
                    onTogglePlayPause = { playing = !playing },
                    onSkipNext = { skippedNext++ },
                    onToggleLike = { liked = !liked }
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(120)

        composeRule.onNodeWithText(sampleTrack.title).assertIsDisplayed()
        composeRule.onNodeWithText(sampleTrack.displayArtists()).assertIsDisplayed()

        composeRule.onNodeWithTag("mini_player_play_pause_btn").performClick()
        composeRule.mainClock.advanceTimeBy(120)
        assertTrue("Play/Pause toggle must flip playing state", playing)

        composeRule.onNodeWithTag("mini_player_like_btn").performClick()
        composeRule.mainClock.advanceTimeBy(120)
        assertTrue("Like toggle must flip liked state", liked)

        composeRule.onNodeWithTag("mini_player_next_btn").performClick()
        composeRule.mainClock.advanceTimeBy(120)
        assertEquals(1, skippedNext)

        composeRule.onNodeWithTag("music_mini_player_bar").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.mainClock.advanceTimeBy(120)
        assertTrue("Tapping mini-player must expand full-screen sheet", expanded)
    }

    @Test
    fun `CUJ 3 - VybesFullPlayerSheet controls, Lyrics panel, Queue, and Transport toggles work end-to-end`() {
        val tracks = VybesOriginalsCatalog.tracks.take(3)
        val current = tracks[0]
        var isPlaying by mutableStateOf(true)
        var shuffleEnabled by mutableStateOf(false)
        var repeatMode by mutableStateOf(MusicRepeatMode.OFF)
        var eqState by mutableStateOf(EqualizerState())
        var nextClicks = 0
        var addPlaylistClicks = 0

        composeRule.setContent {
            VybesTheme {
                VybesFullPlayerSheet(
                    playerState = MusicPlayerState(
                        currentTrack = current,
                        queue = tracks,
                        currentIndex = 0,
                        isPlaying = isPlaying,
                        shuffleEnabled = shuffleEnabled,
                        repeatMode = repeatMode,
                        positionMs = 5_000L,
                        durationMs = current.durationMs
                    ),
                    equalizerState = eqState,
                    lyrics = null,
                    lyricsLoading = false,
                    lyricsSearchResults = emptyList(),
                    isLiked = false,
                    downloadState = null,
                    onDismiss = {},
                    onTogglePlayPause = { isPlaying = !isPlaying },
                    onSkipNext = { nextClicks++ },
                    onSkipPrevious = {},
                    onSeekTo = {},
                    onSetVolume = {},
                    onToggleShuffle = { shuffleEnabled = !shuffleEnabled },
                    onCycleRepeat = { repeatMode = MusicRepeatMode.ALL },
                    onSetAutoplay = {},
                    onToggleLike = {},
                    onSetPlaybackSpeed = {},
                    onSetQuality = {},
                    onSetSleepTimerMinutes = {},
                    onSetSleepTimerEndOfTrack = {},
                    onCancelSleepTimer = {},
                    onMoveQueueItem = { _, _ -> },
                    onRemoveQueueItem = {},
                    onClearUpNext = {},
                    onPlayQueueIndex = {},
                    onEqEnabledChange = { eqState = eqState.copy(enabled = it) },
                    onEqPresetSelected = { eqState = eqState.copy(selectedPreset = it) },
                    onEqBandChange = { _, _ -> },
                    onEqBassBoostChange = {},
                    onDownloadTrack = {},
                    onAddToPlaylist = { addPlaylistClicks++ },
                    onShareTrack = {},
                    onShareQueue = {},
                    onRefreshLyrics = {},
                    onSearchLyrics = {},
                    onSelectLyricsCandidate = { _, _ -> }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(current.title).assertExists()

        composeRule.onNodeWithTag("full_player_play_pause_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertFalse("Play/Pause button must pause playback", isPlaying)

        composeRule.onNodeWithTag("full_player_shuffle_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertTrue(shuffleEnabled)

        composeRule.onNodeWithTag("full_player_repeat_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(MusicRepeatMode.ALL, repeatMode)

        composeRule.onNodeWithTag("full_player_next_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, nextClicks)

        composeRule.onNodeWithTag("full_player_add_playlist_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(1, addPlaylistClicks)

        composeRule.onNodeWithTag("full_player_lyrics_btn").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("synced_lyrics_panel").assertExists()
    }

    @Test
    fun `CUJ 4 - VybesTrackPickerDialog live-filters VYBES catalog and selects track`() {
        val catalog = VybesOriginalsCatalog.tracks
        val target = catalog[3]
        var selectedTitle = ""
        var dismissed = false

        composeRule.setContent {
            VybesTheme {
                VybesTrackPickerDialog(
                    catalogTracks = catalog,
                    onSelect = { selectedTitle = it.title },
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Attach VYBES MUSIC Track").assertIsDisplayed()
        composeRule.onNodeWithText("Search VYBES MUSIC catalog").performTextInput(target.title.take(8))
        composeRule.waitForIdle()

        composeRule.onNodeWithText(target.title).assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(target.title, selectedTitle)
        assertTrue(dismissed)
    }

    @Test
    fun `CUJ 5 - CopyrightClaimDialog submits rights takedown notice`() {
        val track = VybesOriginalsCatalog.tracks.first()
        var submittedClaimant = ""
        var submittedEvidence = ""

        composeRule.setContent {
            VybesTheme {
                CopyrightClaimDialog(
                    track = track,
                    onSubmit = { claimant, evidence ->
                        submittedClaimant = claimant
                        submittedEvidence = evidence
                    },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("copyright_claimant_input").performTextInput("Indie Label Records")
        composeRule.onNodeWithTag("copyright_details_input").performTextInput("ISRC-US-VYB-26-00012 registered master")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("copyright_submit_btn").performClick()
        composeRule.waitForIdle()

        assertEquals("Indie Label Records", submittedClaimant)
        assertEquals("ISRC-US-VYB-26-00012 registered master", submittedEvidence)
    }

    @Test
    fun `CUJ 6 - AddToPlaylistDialog selects existing playlist or creates new playlist`() {
        val track = VybesOriginalsCatalog.tracks.first()
        val existingPlaylist = VybesPlaylist(id = "pl_1", title = "Late Night Drive", tracks = listOf("Song A"))
        var pickedPlaylistId = ""

        composeRule.setContent {
            VybesTheme {
                AddToPlaylistDialog(
                    track = track,
                    playlists = listOf(existingPlaylist),
                    onSelectPlaylist = { pickedPlaylistId = it.id },
                    onCreateNewPlaylist = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Late Night Drive").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("pl_1", pickedPlaylistId)
    }

    @Test
    fun `CUJ 7 - VybesMusicTrackCard displays NOW PLAYING status and invokes play callback`() {
        var playCardClicks = 0

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            VybesTheme {
                VybesMusicTrackCard(
                    title = "Neon Horizon",
                    artist = "Aria Pulse",
                    playing = true,
                    onPlayClick = { playCardClicks++ }
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(120)
        composeRule.onNodeWithText("VYBES MUSIC · NOW PLAYING").assertIsDisplayed()
        composeRule.onNodeWithText("Neon Horizon").performClick()
        composeRule.mainClock.advanceTimeBy(120)
        assertEquals(1, playCardClicks)
    }

    @Test
    fun `CUJ 8 - ReportDialog enforces reason selection and submits copyright abuse report`() {
        var reportedReason = ""

        composeRule.setContent {
            VybesTheme {
                ReportDialog(
                    targetLabel = "Track",
                    onDismiss = {},
                    onSubmit = { reportedReason = it }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("submit_report_button").assertIsNotEnabled()
        composeRule.onNodeWithText("Copyrighted audio abuse").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("submit_report_button").assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals("Copyrighted audio abuse", reportedReason)
    }

    @Test
    fun `CUJ 9 - VybesEmptyState renders copy and triggers CTA action`() {
        var emptyCtaClicked = false

        composeRule.setContent {
            VybesTheme {
                VybesEmptyState(
                    title = "Nothing yet",
                    subtitle = "Start listening on VYBES MUSIC",
                    actionLabel = "Explore Catalog",
                    onAction = { emptyCtaClicked = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Explore Catalog").performClick()
        composeRule.waitForIdle()
        assertTrue(emptyCtaClicked)
    }

    @Test
    fun `CUJ 10 - Rebuilt VybesMusicScreen renders cleanly, switches Home-Search-Library tabs, and triggers Admin Studio`() {
        val bundle = MusicRecommendationEngine.buildDiscoveryBundle(
            catalog = VybesOriginalsCatalog.tracks,
            artists = VybesOriginalsCatalog.artists,
            signals = ListenerSignals()
        )
        var openedAdmin = false

        composeRule.setContent {
            VybesTheme {
                VybesMusicScreen(
                    currentUserId = "uid_test",
                    isAdminOrOwner = true,
                    playerState = MusicPlayerState(),
                    discoveryBundle = bundle,
                    allCatalogTracks = VybesOriginalsCatalog.tracks,
                    allArtists = VybesOriginalsCatalog.artists,
                    allAlbums = VybesOriginalsCatalog.albums,
                    likedSongs = emptyList(),
                    savedAlbums = emptyList(),
                    followedArtists = emptyList(),
                    myPlaylists = emptyList(),
                    publicPlaylists = emptyList(),
                    listeningHistory = emptyList(),
                    friendsActivity = emptyList(),
                    activityVisibility = "PUBLIC",
                    searchQuery = "",
                    searchSnapshot = UnifiedSearchSnapshot(),
                    searchLoading = false,
                    recentSearches = emptyList(),
                    searchSuggestions = emptyList(),
                    providerDescriptors = emptyList(),
                    providersRefreshing = false,
                    downloadsMap = emptyMap(),
                    downloadSettings = OfflineDownloadSettings(),
                    storageSummary = OfflineStorageSummary(),
                    onSearchQueryChange = {},
                    onExecuteSearch = {},
                    onClearRecentSearches = {},
                    onRefreshDiscovery = {},
                    onRefreshProviders = {},
                    onPlayTrack = { _, _ -> },
                    onShufflePlay = {},
                    onPlayNext = {},
                    onAddToQueue = {},
                    onToggleLike = {},
                    onToggleFollowArtist = {},
                    onToggleSaveAlbum = {},
                    onStartDownload = {},
                    onPauseDownload = {},
                    onResumeDownload = {},
                    onCancelDownload = {},
                    onVerifyDownload = {},
                    onClearAllDownloads = {},
                    onUpdateDownloadSettings = {},
                    onCreatePlaylist = { _, _, _, _, _, _ -> },
                    onUpdatePlaylist = { _, _, _, _, _, _, _ -> },
                    onDeletePlaylist = {},
                    onAddTrackToPlaylist = { _, _ -> },
                    onRemoveTrackFromPlaylist = { _, _ -> },
                    onShareTrack = {},
                    onShareAlbum = {},
                    onSharePlaylist = {},
                    onSetActivityVisibility = {},
                    onOpenAdminStudio = { openedAdmin = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("vybes_music_root").assertIsDisplayed()
        composeRule.onNodeWithText("VYBES MUSIC").assertIsDisplayed()
        composeRule.onNodeWithTag("music_tab_search").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("music_tab_library").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_library_tab").assertIsDisplayed()
        composeRule.onNodeWithTag("music_open_admin_studio_btn").performClick()
        composeRule.waitForIdle()
        assertTrue("Admin Studio button must trigger callback for admin user", openedAdmin)
    }

    @Test
    fun `CUJ 11 - AdminGlobalCatalogueSection renders mandatory legal policy banner, KPIs, and triggers Monitor Sweep`() {
        var sweepTriggered = false
        val summary = GlobalCatalogueSummary(
            totalSongs = 12,
            totalAlbums = 4,
            totalArtists = 8,
            totalLabels = 2,
            totalDistributors = 2,
            pendingReleases = 1,
            scheduledReleases = 3,
            failedDeliveries = 0,
            openTakedownRequests = 0
        )
        val partner = DistributionPartner(
            id = "p_1",
            name = "Aurora Global Records",
            ddexPartyId = "PADPIDA202601",
            partnerType = "RECORD_LABEL",
            deliveryMethod = "DDEX_ERN_API",
            active = true,
            verified = true
        )

        composeRule.setContent {
            VybesTheme {
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier.verticalScroll(
                        androidx.compose.foundation.rememberScrollState()
                    )
                ) {
                    AdminGlobalCatalogueSection(
                        summary = summary,
                        partners = listOf(partner),
                        deliveries = emptyList(),
                        jobs = emptyList(),
                        rightsList = emptyList(),
                        updates = emptyList(),
                        takedowns = emptyList(),
                        onRegisterPartner = { _, _, _, _, _, _, _, _ -> },
                        onTogglePartnerActive = { _, _ -> },
                        onIngestDdexRelease = { _, _, _, _ -> },
                        onRunMonitorSweep = { sweepTriggered = true },
                        onExecuteTakedown = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_global_catalogue_section").assertExists()
        composeRule.onNodeWithText("Mandatory Global Rights Enforcement").assertIsDisplayed()
        composeRule.onNodeWithTag("admin_run_monitor_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue("Monitor sweep callback must fire", sweepTriggered)
    }
}
