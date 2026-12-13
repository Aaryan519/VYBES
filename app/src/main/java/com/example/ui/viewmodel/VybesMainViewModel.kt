package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.calling.AdminCallMetricsSnapshot
import com.example.calling.CallAbuseReport
import com.example.calling.CallHistoryEntry
import com.example.calling.CallMediaType
import com.example.calling.CallPrivacySettings
import com.example.calling.CallRoom
import com.example.calling.CallTelemetryEvent
import com.example.calling.VybesCallManager
import com.example.calling.VybesFirestoreCallRepository
import com.example.calling.VybesCallingUiState
import com.example.data.EqualizerPreset
import com.example.data.EqualizerState
import com.example.data.MediaUtils
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.example.data.VybesGlobalCatalogueRepository
import com.example.data.VybesMusicRepository
import com.example.data.VybesOriginalsCatalog
import com.example.data.VybesRepository
import com.example.data.VybesSocialRepository
import com.example.data.model.AppControlConfig
import com.example.data.model.AudioProcessingJob
import com.example.data.model.CallSession
import com.example.data.model.CatalogueUpdate
import com.example.data.model.CommunityDiscussion
import com.example.data.model.Conversation
import com.example.data.model.CopyrightClaim
import com.example.data.model.DirectMessage
import com.example.data.model.FollowEdge
import com.example.data.model.FollowedArtist
import com.example.data.model.GlobalCatalogueSummary
import com.example.data.model.IngestionJob
import com.example.data.model.ListeningRoom
import com.example.data.model.LyricsSubmission
import com.example.data.model.ModerationReport
import com.example.data.model.MusicActivity
import com.example.data.model.MusicAlbum
import com.example.data.model.MusicArtist
import com.example.data.model.MusicAuditLog
import com.example.data.model.MusicCommunity
import com.example.data.model.MusicGenre
import com.example.data.model.MusicLabel
import com.example.data.model.MusicRights
import com.example.data.model.MusicSearchResult
import com.example.data.model.NotificationItem
import com.example.data.model.OfflineStorageSummary
import com.example.data.model.PostComment
import com.example.data.model.ProfileVisit
import com.example.data.model.ReleaseDelivery
import com.example.data.model.RoomMessage
import com.example.data.model.SavedAlbum
import com.example.data.model.SavedMusicTrack
import com.example.data.model.SavedPost
import com.example.data.model.StoryHighlight
import com.example.data.model.TakedownRequest
import com.example.data.model.TeamMember
import com.example.data.model.UiState
import com.example.data.model.UserNote
import com.example.data.model.UserPrivateSettings
import com.example.data.model.UserProfile
import com.example.data.model.VybesPlaylist
import com.example.data.model.VybesPost
import com.example.data.model.VybesStory
import com.example.data.model.VybesTrack
import com.example.data.model.DistributionPartner
import com.example.data.unwrapFirestoreError
import com.example.music.downloads.DownloadTaskState
import com.example.music.downloads.MusicOfflineRepository
import com.example.music.downloads.OfflineDownloadSettings
import com.example.music.lyrics.LyricsSearchCandidate
import com.example.music.lyrics.MusicLyricsEngine
import com.example.music.lyrics.ResolvedMusicLyrics
import com.example.music.playback.AudioProcessingPipeline
import com.example.music.playback.AudioUploadValidationResult
import com.example.music.playback.MusicPlayerController
import com.example.music.playback.MusicPlayerState
import com.example.music.provider.AudiusMusicProvider
import com.example.music.provider.DeezerGlobalCatalogProvider
import com.example.music.provider.FreeToUseMusicProvider
import com.example.music.provider.GeniusMusicProvider
import com.example.music.provider.InternetArchiveMusicProvider
import com.example.music.provider.ItunesGlobalCatalogProvider
import com.example.music.provider.JamendoMusicProvider
import com.example.music.provider.OwnerCatalogProvider
import com.example.music.provider.ProviderArtistDiscography
import com.example.music.provider.ProviderDescriptor
import com.example.music.provider.ProviderHomeBundle
import com.example.music.provider.ProviderLyricsPayload
import com.example.music.provider.StreamSecurityGuard
import com.example.music.provider.UnifiedMusicSearchEngine
import com.example.music.provider.UnifiedSearchSnapshot
import com.example.music.provider.YouTubeHandoffGuard
import com.example.music.recommendation.ListenerSignals
import com.example.music.recommendation.MusicDiscoveryBundle
import com.example.music.recommendation.MusicRecommendationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VybesMainViewModel(
    appContext: Context,
    val repo: VybesRepository,
    val socialRepo: VybesSocialRepository,
    val musicRepo: VybesMusicRepository,
    val currentUserId: String
) : ViewModel() {

    private companion object {
        const val TAG = "VybesMainVM"
        const val STOP_TIMEOUT_MS = 5000L
    }

    private val applicationContext: Context = appContext.applicationContext
    val globalCatalogueRepo = VybesGlobalCatalogueRepository(appContext)
    val lyricsEngine = MusicLyricsEngine(appContext)
    val offlineRepo = MusicOfflineRepository(appContext, viewModelScope)

    val callRepo = VybesFirestoreCallRepository(
        db = FirebaseFirestore.getInstance(
            appContext.applicationContext.getString(R.string.firestore_database_id)
        ),
        auth = Firebase.auth
    )

    val callManager = VybesCallManager(
        context = appContext.applicationContext,
        scope = viewModelScope,
        currentUserId = currentUserId,
        callRepo = callRepo,
        auth = Firebase.auth,
        onToast = { msg -> showMessage(msg) },
        onCallSummaryMessage = { conversationId, summary ->
            val me = myProfile.value ?: return@VybesCallManager
            val conv = (conversationsState.value as? UiState.Success)?.data
                ?.firstOrNull { it.id == conversationId } ?: return@VybesCallManager
            viewModelScope.launch {
                socialRepo.sendDirectMessage(conversation = conv, sender = me, text = summary)
            }
        }
    )

    val callingUiState: StateFlow<VybesCallingUiState> = callManager.uiState

    val myCallRooms: StateFlow<List<CallRoom>> = callRepo.observeMyCallRooms(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val callHistory: StateFlow<List<CallHistoryEntry>> = callRepo.observeCallHistory(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val callPrivacySettings: StateFlow<CallPrivacySettings> = callRepo.observeCallPrivacy(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(CallPrivacySettings(userId = currentUserId)) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            CallPrivacySettings(userId = currentUserId)
        )

    private val _skippedTrackIds = MutableStateFlow<Set<String>>(emptySet())
    val skippedTrackIds: StateFlow<Set<String>> = _skippedTrackIds.asStateFlow()

    private val _replayCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _listeningDurationMs = MutableStateFlow<Map<String, Long>>(emptyMap())

    private val ownerProvider = OwnerCatalogProvider(
        cloudTracksProvider = { cloudApprovedTracks.value },
        cloudArtistsProvider = { cloudArtists.value },
        cloudAlbumsProvider = { cloudAlbums.value }
    )
    val itunesGlobalProvider = ItunesGlobalCatalogProvider()
    val deezerGlobalProvider = DeezerGlobalCatalogProvider()
    val geniusOfficialProvider = GeniusMusicProvider()
    val musicSearchEngine = UnifiedMusicSearchEngine(
        providers = listOf(
            ownerProvider,
            FreeToUseMusicProvider(),
            AudiusMusicProvider(),
            JamendoMusicProvider(),
            InternetArchiveMusicProvider(),
            itunesGlobalProvider,
            deezerGlobalProvider,
            geniusOfficialProvider
        )
    )

    val audioPlayer = MusicPlayerController(
        context = appContext,
        scope = viewModelScope,
        resolveStream = { track, quality, bypassCache ->
            val territory = VybesOriginalsCatalog.countryToIsoCode(_selectedRegion.value)
            musicSearchEngine.resolveAuthorizedStream(
                track = track,
                preferredQuality = quality,
                territoryIso = territory,
                bypassCache = bypassCache
            )
        },
        resolveOfflinePath = { trackId -> offlineRepo.resolvePlayableLocalFile(trackId) },
        onTrackSkipped = { skippedId ->
            if (skippedId.isNotBlank()) _skippedTrackIds.update { it + skippedId }
        },
        onAutoplayRequested = { current, played ->
            MusicRecommendationEngine.getAutoplayUpNext(
                currentTrack = current,
                catalog = catalogTracks.value,
                playedIds = played,
                skippedIds = _skippedTrackIds.value
            )
        },
        onOfficialYouTubeHandoff = { track, url ->
            showMessage("Opening \"${track.title}\" in official YouTube player")
            MediaUtils.openExternalUrl(applicationContext, url)
        }
    )

    val playerState: StateFlow<MusicPlayerState> = audioPlayer.state
    val equalizerState: StateFlow<EqualizerState> = audioPlayer.equalizer.state
    val downloadsMap: StateFlow<Map<String, DownloadTaskState>> = offlineRepo.downloads
    val downloadSettings: StateFlow<OfflineDownloadSettings> = offlineRepo.settings

    private val _providerHealthReports = MutableStateFlow<List<ProviderDescriptor>>(emptyList())
    val providerHealthReports: StateFlow<List<ProviderDescriptor>> = _providerHealthReports.asStateFlow()

    private val _isCheckingProviders = MutableStateFlow(false)
    val isCheckingProviders: StateFlow<Boolean> = _isCheckingProviders.asStateFlow()

    private val _activeLyrics = MutableStateFlow<ResolvedMusicLyrics?>(null)
    val activeLyrics: StateFlow<ResolvedMusicLyrics?> = _activeLyrics.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    private val _lyricsSearchResults = MutableStateFlow<List<LyricsSearchCandidate>>(emptyList())
    val lyricsSearchResults: StateFlow<List<LyricsSearchCandidate>> = _lyricsSearchResults.asStateFlow()
    private var lyricsResolveJob: Job? = null

    private val _pendingLyricsSubmissionsAdmin = MutableStateFlow<List<LyricsSubmission>>(emptyList())
    val pendingLyricsSubmissionsAdmin: StateFlow<List<LyricsSubmission>> = _pendingLyricsSubmissionsAdmin.asStateFlow()

    private val seenPostIds = mutableSetOf<String>()
    private val visitedProfileIdsThisSession = mutableSetOf<String>()

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val root = error.unwrapFirestoreError()
                Log.w(TAG, "Stream error ($label)", root)
                emit(UiState.Error(root.message ?: "Unable to load $label"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    private val _profileSyncTrigger = MutableStateFlow(0)
    private val _profileSyncError = MutableStateFlow<String?>(null)
    val profileSyncError: StateFlow<String?> = _profileSyncError.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val myProfile: StateFlow<UserProfile?> = _profileSyncTrigger
        .flatMapLatest {
            repo.observeMyProfile(currentUserId)
                .onEach { profile ->
                    if (profile != null) {
                        _profileSyncError.value = null
                    }
                }
                .retryWhen { cause, attempt ->
                    val root = cause.unwrapFirestoreError()
                    val stillSignedIn = Firebase.auth.currentUser?.uid == currentUserId
                    if (stillSignedIn && attempt < 3L) {
                        Log.w(TAG, "Retrying myProfile listener (attempt ${attempt + 1})", root)
                        delay(800L * (attempt + 1))
                        true
                    } else {
                        if (stillSignedIn) {
                            _profileSyncError.value = root.localizedMessage ?: "Unable to sync profile from Vybes Cloud."
                        }
                        false
                    }
                }
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    if (Firebase.auth.currentUser?.uid == currentUserId) {
                        _profileSyncError.value = root.localizedMessage ?: "Unable to sync profile from Vybes Cloud."
                    }
                    emit(null)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val privateSettings: StateFlow<UserPrivateSettings?> = _profileSyncTrigger
        .flatMapLatest {
            repo.observePrivateSettings(currentUserId)
                .retryWhen { cause, attempt ->
                    val root = cause.unwrapFirestoreError()
                    val stillSignedIn = Firebase.auth.currentUser?.uid == currentUserId
                    if (stillSignedIn && attempt < 3L) {
                        Log.w(TAG, "Retrying privateSettings listener (attempt ${attempt + 1})", root)
                        delay(800L * (attempt + 1))
                        true
                    } else {
                        false
                    }
                }
                .catch { error -> error.unwrapFirestoreError(); emit(null) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val postsState: StateFlow<UiState<List<VybesPost>>> = repo.observeActivePosts().toUiState("feed")
    val storiesState: StateFlow<UiState<List<VybesStory>>> = repo.observeActiveStories().toUiState("stories")
    val profilesState: StateFlow<UiState<List<UserProfile>>> = repo.observeDiscoverableProfiles().toUiState("profiles")
    val playlistsState: StateFlow<UiState<List<VybesPlaylist>>> = socialRepo.observePublicPlaylists().toUiState("playlists")
    val communitiesState: StateFlow<UiState<List<MusicCommunity>>> = socialRepo.observeCommunities().toUiState("communities")
    val listeningRoomsState: StateFlow<UiState<List<ListeningRoom>>> = socialRepo.observeActiveListeningRooms().toUiState("listening rooms")
    val conversationsState: StateFlow<UiState<List<Conversation>>> = socialRepo.observeMyConversations(currentUserId).toUiState("conversations")
    val notificationsState: StateFlow<UiState<List<NotificationItem>>> = socialRepo.observeNotifications(currentUserId).toUiState("notifications")

    val followingList: StateFlow<List<FollowEdge>> = repo.observeMyFollowing(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val likedPostIds: StateFlow<Set<String>> = repo.observeMyLikedPostIds(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val savedPosts: StateFlow<List<SavedPost>> = repo.observeMySavedPosts(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val archivedPosts: StateFlow<List<VybesPost>> = repo.observeMyArchivedPosts(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val highlights: StateFlow<List<StoryHighlight>> = socialRepo.observeHighlights()
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val activeNotes: StateFlow<List<UserNote>> = socialRepo.observeActiveNotes()
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val likedSongs: StateFlow<List<SavedMusicTrack>> = socialRepo.observeMyLikedSongs(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val musicHistory: StateFlow<List<SavedMusicTrack>> = socialRepo.observeMyMusicHistory(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val myPlaylists: StateFlow<List<VybesPlaylist>> = musicRepo.observeMyPlaylists(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val followedArtists: StateFlow<List<FollowedArtist>> = musicRepo.observeFollowedArtists(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val savedAlbums: StateFlow<List<SavedAlbum>> = musicRepo.observeSavedAlbums(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    // --- REPLACEMENT VYBES MUSIC CATALOG (AUTHORIZED MULTI-PROVIDER + CLOUD + ORIGINALS) ---

    private val cloudApprovedTracks: StateFlow<List<VybesTrack>> = musicRepo.observeApprovedTracks()
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val _liveCatalogTracks = MutableStateFlow<List<VybesTrack>>(emptyList())
    private val _liveCatalogArtists = MutableStateFlow<List<MusicArtist>>(emptyList())
    private val _liveCatalogAlbums = MutableStateFlow<List<MusicAlbum>>(emptyList())
    private val _featuredPlaylists = MutableStateFlow<List<VybesPlaylist>>(emptyList())
    val featuredPlaylists: StateFlow<List<VybesPlaylist>> = _featuredPlaylists.asStateFlow()
    private val _globalChartsBundle = MutableStateFlow(ProviderHomeBundle(providerId = DeezerGlobalCatalogProvider.PROVIDER_ID))
    val globalChartsBundle: StateFlow<ProviderHomeBundle> = _globalChartsBundle.asStateFlow()
    private val _selectedIndianLanguage = MutableStateFlow(com.example.music.provider.IndianMusicLanguageHub.ALL_ID)
    val selectedIndianLanguage: StateFlow<String> = _selectedIndianLanguage.asStateFlow()
    private val _indianLanguageShelves = MutableStateFlow<Map<String, ProviderHomeBundle>>(emptyMap())
    val indianLanguageShelves: StateFlow<Map<String, ProviderHomeBundle>> = _indianLanguageShelves.asStateFlow()
    private val _isLoadingLanguageShelf = MutableStateFlow(false)
    val isLoadingLanguageShelf: StateFlow<Boolean> = _isLoadingLanguageShelf.asStateFlow()
    private var languageShelfJob: Job? = null
    private val _activeArtistDiscography = MutableStateFlow<ProviderArtistDiscography?>(null)
    val activeArtistDiscography: StateFlow<ProviderArtistDiscography?> = _activeArtistDiscography.asStateFlow()
    private val _authorizedMatchBusy = MutableStateFlow(false)
    val authorizedMatchBusy: StateFlow<Boolean> = _authorizedMatchBusy.asStateFlow()

    private val _isLoadingGlobalCatalog = MutableStateFlow(false)
    val isLoadingGlobalCatalog: StateFlow<Boolean> = _isLoadingGlobalCatalog.asStateFlow()

    private val _isSearchingMusic = MutableStateFlow(false)
    val isSearchingMusic: StateFlow<Boolean> = _isSearchingMusic.asStateFlow()

    private val _musicSearchQuery = MutableStateFlow("")
    val musicSearchQuery: StateFlow<String> = _musicSearchQuery.asStateFlow()

    private val _unifiedSearchSnapshot = MutableStateFlow(UnifiedSearchSnapshot())
    val unifiedSearchSnapshot: StateFlow<UnifiedSearchSnapshot> = _unifiedSearchSnapshot.asStateFlow()

    private val discoveredTracksCache = java.util.concurrent.ConcurrentHashMap<String, VybesTrack>()
    private var musicSearchJob: Job? = null

    val catalogTracks: StateFlow<List<VybesTrack>> = combine(cloudApprovedTracks, _liveCatalogTracks) { cloud, live ->
        (cloud + live + VybesOriginalsCatalog.tracks)
            .distinctBy { it.id }
            .filter { !it.isPreviewOnly() && !it.takedownActive && it.hasPermittedDiscoveryPlayback() }
    }.conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), VybesOriginalsCatalog.tracks)

    private val cloudArtists: StateFlow<List<MusicArtist>> = musicRepo.observeArtists()
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val catalogArtists: StateFlow<List<MusicArtist>> = combine(cloudArtists, _liveCatalogArtists) { cloud, live ->
        (cloud + live + VybesOriginalsCatalog.artists).distinctBy { it.name.lowercase() }
    }.conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), VybesOriginalsCatalog.artists)

    private val cloudAlbums: StateFlow<List<MusicAlbum>> = musicRepo.observeAlbums()
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val catalogAlbums: StateFlow<List<MusicAlbum>> = combine(cloudAlbums, _liveCatalogAlbums) { cloud, live ->
        (cloud + live + VybesOriginalsCatalog.albums).distinctBy { "${it.title.lowercase()}|${it.artistName.lowercase()}" }
    }.conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), VybesOriginalsCatalog.albums)

    val profileVisits: StateFlow<List<ProfileVisit>> = repo.observeMyProfileVisits(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val callSessions: StateFlow<List<CallSession>> = socialRepo.observeMyCallSessions(currentUserId)
        .catch { error -> error.unwrapFirestoreError(); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val recentSearches: StateFlow<List<String>> = musicRepo.observeRecentSearches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val appConfig: StateFlow<AppControlConfig> = repo.observeAppConfig()
        .catch { error -> error.unwrapFirestoreError(); emit(AppControlConfig()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AppControlConfig())

    private val _selectedRegion = MutableStateFlow("Global")
    val selectedRegion: StateFlow<String> = _selectedRegion.asStateFlow()

    val discoveryBundle: StateFlow<MusicDiscoveryBundle> = combine(
        combine(catalogTracks, catalogArtists, likedSongs, musicHistory, followedArtists) { tracks, artists, liked, hist, foll ->
            DiscoveryInputsA(tracks, artists, liked, hist, foll)
        },
        combine(myPlaylists, skippedTrackIds, _replayCounts, _listeningDurationMs, selectedRegion) { pls, skips, replays, durs, region ->
            DiscoveryInputsB(pls, skips, replays, durs, region)
        }
    ) { a, b ->
        MusicRecommendationEngine.buildDiscoveryBundle(
            catalog = a.tracks,
            artists = a.artists,
            signals = ListenerSignals(
                likedSongs = a.liked,
                listeningHistory = a.history,
                followedArtists = a.followed,
                playlists = b.playlists,
                skippedTrackIds = b.skipped,
                replayCounts = b.replays,
                listeningDurationMsByTrack = b.durations,
                region = b.region
            )
        )
    }.conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MusicDiscoveryBundle())

    private data class DiscoveryInputsA(
        val tracks: List<VybesTrack>,
        val artists: List<MusicArtist>,
        val liked: List<SavedMusicTrack>,
        val history: List<SavedMusicTrack>,
        val followed: List<FollowedArtist>
    )

    private data class DiscoveryInputsB(
        val playlists: List<VybesPlaylist>,
        val skipped: Set<String>,
        val replays: Map<String, Int>,
        val durations: Map<String, Long>,
        val region: String
    )

    private val _activeCallId = MutableStateFlow<String?>(null)
    val activeCallId: StateFlow<String?> = _activeCallId.asStateFlow()

    private val _isAppOwner = MutableStateFlow(repo.isAppOwner())
    val isAppOwner: StateFlow<Boolean> = _isAppOwner.asStateFlow()

    private val _isAdmin = MutableStateFlow(repo.isAppOwner())
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _userMusicRole = MutableStateFlow(if (repo.isAppOwner()) "OWNER" else "USER")
    val userMusicRole: StateFlow<String> = _userMusicRole.asStateFlow()

    @Volatile private var currentSearchLimitPerProvider: Int = 20

    private val _adminProfiles = MutableStateFlow<List<UserProfile>>(emptyList())
    val adminProfiles: StateFlow<List<UserProfile>> = _adminProfiles.asStateFlow()

    private val _adminReports = MutableStateFlow<List<ModerationReport>>(emptyList())
    val adminReports: StateFlow<List<ModerationReport>> = _adminReports.asStateFlow()

    private val _adminAllPosts = MutableStateFlow<List<VybesPost>>(emptyList())
    val adminAllPosts: StateFlow<List<VybesPost>> = _adminAllPosts.asStateFlow()

    private val _teamMembers = MutableStateFlow<List<TeamMember>>(emptyList())
    val teamMembers: StateFlow<List<TeamMember>> = _teamMembers.asStateFlow()

    private val _adminAllTracks = MutableStateFlow<List<VybesTrack>>(emptyList())
    val adminAllTracks: StateFlow<List<VybesTrack>> = _adminAllTracks.asStateFlow()

    private val _adminAllArtists = MutableStateFlow<List<MusicArtist>>(emptyList())
    val adminAllArtists: StateFlow<List<MusicArtist>> = _adminAllArtists.asStateFlow()

    private val _adminCopyrightClaims = MutableStateFlow<List<CopyrightClaim>>(emptyList())
    val adminCopyrightClaims: StateFlow<List<CopyrightClaim>> = _adminCopyrightClaims.asStateFlow()

    private val _musicGenres = MutableStateFlow<List<MusicGenre>>(emptyList())
    val musicGenres: StateFlow<List<MusicGenre>> = _musicGenres.asStateFlow()

    private val _audioProcessingJobs = MutableStateFlow<List<AudioProcessingJob>>(emptyList())
    val audioProcessingJobs: StateFlow<List<AudioProcessingJob>> = _audioProcessingJobs.asStateFlow()

    private val _musicAuditLogs = MutableStateFlow<List<MusicAuditLog>>(emptyList())
    val musicAuditLogs: StateFlow<List<MusicAuditLog>> = _musicAuditLogs.asStateFlow()

    private val _musicActivities = MutableStateFlow<List<MusicActivity>>(emptyList())
    val musicActivities: StateFlow<List<MusicActivity>> = _musicActivities.asStateFlow()

    private val _offlineStorageSummary = MutableStateFlow(OfflineStorageSummary())
    val offlineStorageSummary: StateFlow<OfflineStorageSummary> = _offlineStorageSummary.asStateFlow()

    private val _distributionPartners = MutableStateFlow<List<DistributionPartner>>(emptyList())
    val distributionPartners: StateFlow<List<DistributionPartner>> = _distributionPartners.asStateFlow()

    private val _musicLabels = MutableStateFlow<List<MusicLabel>>(emptyList())
    val musicLabels: StateFlow<List<MusicLabel>> = _musicLabels.asStateFlow()

    private val _releaseDeliveries = MutableStateFlow<List<ReleaseDelivery>>(emptyList())
    val releaseDeliveries: StateFlow<List<ReleaseDelivery>> = _releaseDeliveries.asStateFlow()

    private val _ingestionJobs = MutableStateFlow<List<IngestionJob>>(emptyList())
    val ingestionJobs: StateFlow<List<IngestionJob>> = _ingestionJobs.asStateFlow()

    private val _musicRightsList = MutableStateFlow<List<MusicRights>>(emptyList())
    val musicRightsList: StateFlow<List<MusicRights>> = _musicRightsList.asStateFlow()

    private val _catalogueUpdates = MutableStateFlow<List<CatalogueUpdate>>(emptyList())
    val catalogueUpdates: StateFlow<List<CatalogueUpdate>> = _catalogueUpdates.asStateFlow()

    private val _takedownRequests = MutableStateFlow<List<TakedownRequest>>(emptyList())
    val takedownRequests: StateFlow<List<TakedownRequest>> = _takedownRequests.asStateFlow()

    private val _adminCallRooms = MutableStateFlow<List<CallRoom>>(emptyList())
    private val _adminCallTelemetry = MutableStateFlow<List<CallTelemetryEvent>>(emptyList())
    private val _adminCallAbuseReports = MutableStateFlow<List<CallAbuseReport>>(emptyList())
    val adminCallAbuseReports: StateFlow<List<CallAbuseReport>> = _adminCallAbuseReports.asStateFlow()

    val adminCallMetrics: StateFlow<AdminCallMetricsSnapshot> = combine(
        _adminCallRooms,
        _adminCallTelemetry,
        _adminCallAbuseReports,
        _adminProfiles
    ) { rooms, telemetry, reports, profiles ->
        val onlineCount = profiles.count { !it.suspended && it.onlineVisible }
        VybesCallManager.computeAdminMetrics(
            allRooms = rooms,
            telemetry = telemetry,
            abuseReports = reports,
            onlineUsersCount = onlineCount
        )
    }.conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), AdminCallMetricsSnapshot())

    val globalCatalogueSummary: StateFlow<GlobalCatalogueSummary> = combine(
        combine(catalogTracks, adminAllTracks, catalogAlbums, catalogArtists, musicLabels) { pubT, admT, albs, arts, lbls ->
            SummaryPartA((admT + pubT).distinctBy { it.id }, albs, arts, lbls)
        },
        combine(distributionPartners, releaseDeliveries, musicRightsList, catalogueUpdates, takedownRequests) { parts, dlvs, rts, upds, tds ->
            SummaryPartB(parts, dlvs, rts, upds, tds)
        }
    ) { a, b ->
        VybesGlobalCatalogueRepository.computeSummary(
            allTracks = a.tracks,
            allAlbums = a.albums,
            allArtists = a.artists,
            labels = a.labels,
            partners = b.partners,
            deliveries = b.deliveries,
            rights = b.rights,
            updates = b.updates,
            takedowns = b.takedowns
        )
    }.conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), GlobalCatalogueSummary())

    private data class SummaryPartA(
        val tracks: List<VybesTrack>,
        val albums: List<MusicAlbum>,
        val artists: List<MusicArtist>,
        val labels: List<MusicLabel>
    )

    private data class SummaryPartB(
        val partners: List<DistributionPartner>,
        val deliveries: List<ReleaseDelivery>,
        val rights: List<MusicRights>,
        val updates: List<CatalogueUpdate>,
        val takedowns: List<TakedownRequest>
    )

    private val _musicSearchResults = MutableStateFlow(MusicSearchResult())
    val musicSearchResults: StateFlow<MusicSearchResult> = _musicSearchResults.asStateFlow()

    private val _musicSearchStatus = MutableStateFlow<String?>(null)
    val musicSearchStatus: StateFlow<String?> = _musicSearchStatus.asStateFlow()

    private val _remoteSearchSuggestions = MutableStateFlow<List<String>>(emptyList())
    val remoteSearchSuggestions: StateFlow<List<String>> = _remoteSearchSuggestions.asStateFlow()

    private val _hasMoreSearchResults = MutableStateFlow(false)
    val hasMoreSearchResults: StateFlow<Boolean> = _hasMoreSearchResults.asStateFlow()

    private val _isLoadingMoreSearch = MutableStateFlow(false)
    val isLoadingMoreSearch: StateFlow<Boolean> = _isLoadingMoreSearch.asStateFlow()

    private val _jamendoPlaylists = MutableStateFlow<List<VybesPlaylist>>(emptyList())
    val jamendoPlaylists: StateFlow<List<VybesPlaylist>> = _jamendoPlaylists.asStateFlow()

    @Volatile private var activeSearchQuery: String = ""
    @Volatile private var activeJamendoSearchOffset: Int = 0

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    @Volatile
    private var adminStreamsStarted = false

    /**
     * Starts full-collection admin Firestore snapshot streams lazily when Admin Dashboard opens
     * instead of opening 14 extra listeners during regular app cold start.
     */
    fun ensureAdminStreamsStarted() {
        if (adminStreamsStarted || !_isAdmin.value) return
        adminStreamsStarted = true
        viewModelScope.launch {
            launch { repo.observeAllProfilesAdmin().catch { it.unwrapFirestoreError() }.collect { _adminProfiles.value = it } }
            launch { repo.observeReportsAdmin().catch { it.unwrapFirestoreError() }.collect { _adminReports.value = it } }
            launch { repo.observeAllPostsAdmin().catch { it.unwrapFirestoreError() }.collect { _adminAllPosts.value = it } }
            launch { repo.observeTeamMembersAdmin().catch { it.unwrapFirestoreError() }.collect { _teamMembers.value = it } }
            launch { musicRepo.observeAllTracksAdmin().catch { it.unwrapFirestoreError() }.collect { _adminAllTracks.value = it } }
            launch { musicRepo.observeAllArtistsAdmin().catch { it.unwrapFirestoreError() }.collect { _adminAllArtists.value = it } }
            launch { musicRepo.observeCopyrightClaimsAdmin().catch { it.unwrapFirestoreError() }.collect { _adminCopyrightClaims.value = it } }
            launch { globalCatalogueRepo.observeDistributionPartnersAdmin().catch { it.unwrapFirestoreError() }.collect { _distributionPartners.value = it } }
            launch { globalCatalogueRepo.observeReleaseDeliveriesAdmin().catch { it.unwrapFirestoreError() }.collect { _releaseDeliveries.value = it } }
            launch { globalCatalogueRepo.observeIngestionJobsAdmin().catch { it.unwrapFirestoreError() }.collect { _ingestionJobs.value = it } }
            launch { globalCatalogueRepo.observeMusicRightsAdmin().catch { it.unwrapFirestoreError() }.collect { _musicRightsList.value = it } }
            launch { globalCatalogueRepo.observeCatalogueUpdatesAdmin().catch { it.unwrapFirestoreError() }.collect { _catalogueUpdates.value = it } }
            launch { globalCatalogueRepo.observeTakedownRequestsAdmin().catch { it.unwrapFirestoreError() }.collect { _takedownRequests.value = it } }
            launch { musicRepo.observePendingLyricsSubmissionsAdmin().catch { it.unwrapFirestoreError() }.collect { _pendingLyricsSubmissionsAdmin.value = it } }
            launch { callRepo.observeAdminActiveCallRooms().catch { it.unwrapFirestoreError() }.collect { _adminCallRooms.value = it } }
            launch { callRepo.observeAdminCallTelemetry().catch { it.unwrapFirestoreError() }.collect { _adminCallTelemetry.value = it } }
            launch { callRepo.observeAdminAbuseReports().catch { it.unwrapFirestoreError() }.collect { _adminCallAbuseReports.value = it } }
            launch { musicRepo.observeAudioProcessingJobsAdmin().catch { it.unwrapFirestoreError() }.collect { _audioProcessingJobs.value = it } }
            launch { musicRepo.observeMusicAuditLogsAdmin().catch { it.unwrapFirestoreError() }.collect { _musicAuditLogs.value = it } }
        }
    }

    init {
        viewModelScope.launch {
            ensureUserInitializedWithRetry()
            val owner = repo.isAppOwner()
            _isAppOwner.value = owner
            val role = repo.getUserAdminRole(currentUserId)
            _userMusicRole.value = role
            val admin = owner || role != "USER"
            _isAdmin.value = admin
            launch { globalCatalogueRepo.observeMusicLabels().catch { it.unwrapFirestoreError() }.collect { _musicLabels.value = it } }
            launch { musicRepo.observeMusicGenres().catch { it.unwrapFirestoreError() }.collect { _musicGenres.value = it } }
            launch { musicRepo.observeMusicActivities().catch { it.unwrapFirestoreError() }.collect { _musicActivities.value = it } }
            refreshOfflineStorageSummary()
        }
        viewModelScope.launch {
            playerState
                .map { it.currentTrack }
                .distinctUntilChanged { a, b ->
                    a?.id == b?.id && a?.title == b?.title && a?.lyricsLrc == b?.lyricsLrc
                }
                .collect { track ->
                    resolveLyricsForTrack(track, forceRefresh = false)
                }
        }
        // Defer background catalog sync, offline index load, & session restore past first MainActivity draw
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                offlineRepo.loadInitialIndex()
                offlineRepo.cleanupStaleTempFiles()
                _offlineStorageSummary.value = offlineRepo.getStorageSummary()
            }
            runCatching { audioPlayer.restoreSessionFromDisk(VybesOriginalsCatalog.tracks) }
            delay(200L)
            refreshProviderHealth()
            refreshGlobalMusicCatalog()
        }
        // Wire live user context and real-time call room state into the independent calling engine
        viewModelScope.launch {
            combine(myProfile, profilesState, privateSettings, callPrivacySettings) { profile, profUi, priv, callPriv ->
                val allProfiles = (profUi as? UiState.Success)?.data ?: emptyList()
                val blocked = priv?.blockedUids?.toSet() ?: emptySet()
                CallContextInputs(profile, allProfiles, blocked, callPriv)
            }.collect { ctx ->
                callManager.updateUserContext(
                    myProfile = ctx.profile,
                    profiles = ctx.profiles,
                    blockedUids = ctx.blockedUids,
                    callPrivacy = ctx.callPrivacy
                )
            }
        }
        viewModelScope.launch {
            myCallRooms.collect { rooms ->
                callManager.onMyCallRoomsUpdated(rooms)
            }
        }
    }

    private suspend fun ensureUserInitializedWithRetry() {
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            val res = repo.ensureUserInitialized()
            if (res.isSuccess) {
                _profileSyncError.value = null
                return
            }
            lastError = res.exceptionOrNull()
            if (attempt < 2) {
                delay(700L * (attempt + 1))
            }
        }
        if (lastError != null && myProfile.value == null) {
            _profileSyncError.value = lastError?.localizedMessage ?: "Unable to sync profile from Vybes Cloud."
        }
    }

    fun retryProfileSync() {
        viewModelScope.launch {
            _profileSyncError.value = null
            ensureUserInitializedWithRetry()
            _profileSyncTrigger.update { it + 1 }
        }
    }

    private data class CallContextInputs(
        val profile: UserProfile?,
        val profiles: List<UserProfile>,
        val blockedUids: Set<String>,
        val callPrivacy: CallPrivacySettings
    )

    fun refreshGlobalMusicCatalog(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _isLoadingGlobalCatalog.value = true
            try {
                val results = musicSearchEngine.fetchUnifiedDiscovery(limitPerProvider = 18)
                val tracks = results.filter { it.playable }.map { it.track }
                if (tracks.isNotEmpty()) {
                    tracks.forEach { discoveredTracksCache[it.id] = it }
                    _liveCatalogTracks.update { existing ->
                        (tracks + existing).distinctBy { it.id }
                    }
                    val derivedArtists = tracks.groupBy { it.artistName.trim() }
                        .filterKeys { it.isNotBlank() }
                        .map { (name, list) ->
                            val s = list.first()
                            MusicArtist(
                                id = s.artistId.ifBlank { "art_${name.lowercase().replace(Regex("[^a-z0-9]"), "_")}" },
                                name = name,
                                avatarUrl = s.artworkUrl,
                                genre = s.genre,
                                country = s.country,
                                verified = s.rightsVerified
                            )
                        }
                    _liveCatalogArtists.update { existing -> (derivedArtists + existing).distinctBy { it.name.lowercase() } }
                }

                // Hydrate live worldwide top charts AND live multi-language India Top Hits in parallel
                val charts = deezerGlobalProvider.fetchGlobalChartsBundle(limit = 15)
                if (charts.trendingSongs.isNotEmpty() || charts.popularArtists.isNotEmpty() || charts.featuredPlaylists.isNotEmpty()) {
                    _globalChartsBundle.value = charts
                    if (charts.featuredPlaylists.isNotEmpty()) {
                        _featuredPlaylists.value = charts.featuredPlaylists
                    }
                    if (charts.newReleases.isNotEmpty()) {
                        _liveCatalogAlbums.update { existing -> (charts.newReleases + existing).distinctBy { it.id } }
                    }
                    if (charts.popularArtists.isNotEmpty()) {
                        _liveCatalogArtists.update { existing ->
                            (charts.popularArtists + existing).distinctBy { it.name.lowercase() }
                        }
                    }
                }

                val indiaCharts = itunesGlobalProvider.fetchIndiaTopChartsBundle(limit = 20)
                if (indiaCharts.trendingSongs.isNotEmpty()) {
                    _indianLanguageShelves.update { current ->
                        current + (com.example.music.provider.IndianMusicLanguageHub.ALL_ID to indiaCharts)
                    }
                    if (indiaCharts.popularArtists.isNotEmpty()) {
                        _liveCatalogArtists.update { existing ->
                            (indiaCharts.popularArtists + existing).distinctBy { it.name.lowercase() }
                        }
                    }
                }
            } finally {
                _isLoadingGlobalCatalog.value = false
            }
        }
    }

    /**
     * Switches the active Indian language hub on VYBES Music Home and dynamically loads live
     * songs, artists, and albums for that language (cached per language for instant switching).
     */
    fun selectIndianLanguage(languageId: String, forceRefresh: Boolean = false) {
        val profile = com.example.music.provider.IndianMusicLanguageHub.findById(languageId)
        _selectedIndianLanguage.value = profile.id
        if (!forceRefresh && _indianLanguageShelves.value[profile.id]?.trendingSongs?.isNotEmpty() == true) {
            return
        }
        languageShelfJob?.cancel()
        languageShelfJob = viewModelScope.launch {
            _isLoadingLanguageShelf.value = true
            try {
                val bundle = if (profile.id == com.example.music.provider.IndianMusicLanguageHub.ALL_ID) {
                    itunesGlobalProvider.fetchIndiaTopChartsBundle(limit = 20)
                } else {
                    val itunesShelf = itunesGlobalProvider.fetchIndianLanguageShelf(profile, limit = 20)
                    val unifiedSnap = musicSearchEngine.searchAll(
                        query = profile.primarySearchQuery,
                        localPlaylists = myPlaylists.value,
                        limitPerProvider = 12
                    )
                    val playableMatches = unifiedSnap.combinedSongs.filter { it.playable }.map { res ->
                        res.copy(
                            track = res.track.copy(
                                language = if (res.track.language.isBlank() || res.track.language.equals("English", ignoreCase = true) || res.track.language.equals("Global", ignoreCase = true)) {
                                    profile.id
                                } else res.track.language,
                                region = "India",
                                country = "India"
                            )
                        )
                    }
                    if (playableMatches.isNotEmpty()) {
                        playableMatches.forEach { discoveredTracksCache[it.track.id] = it.track }
                        _liveCatalogTracks.update { existing ->
                            (playableMatches.map { it.track } + existing).distinctBy { it.id }
                        }
                    }
                    val mergedSongs = (playableMatches + itunesShelf.trendingSongs + unifiedSnap.combinedSongs)
                        .distinctBy { "${it.track.title.lowercase().trim()}|${it.track.artistName.lowercase().trim()}" }
                        .take(24)
                    val mergedArtists = (itunesShelf.popularArtists + unifiedSnap.artists)
                        .distinctBy { it.name.lowercase().trim() }
                        .take(14)
                    val mergedAlbums = (itunesShelf.newReleases + unifiedSnap.albums)
                        .distinctBy { it.id }
                        .take(12)
                    ProviderHomeBundle(
                        providerId = itunesGlobalProvider.providerId,
                        trendingSongs = mergedSongs,
                        popularArtists = mergedArtists,
                        newReleases = mergedAlbums
                    )
                }
                if (bundle.trendingSongs.isNotEmpty() || bundle.popularArtists.isNotEmpty()) {
                    _indianLanguageShelves.update { current -> current + (profile.id to bundle) }
                    if (bundle.popularArtists.isNotEmpty()) {
                        _liveCatalogArtists.update { existing ->
                            (bundle.popularArtists + existing).distinctBy { it.name.lowercase() }
                        }
                    }
                    if (bundle.newReleases.isNotEmpty()) {
                        _liveCatalogAlbums.update { existing ->
                            (bundle.newReleases + existing).distinctBy { it.id }
                        }
                    }
                }
            } finally {
                _isLoadingLanguageShelf.value = false
            }
        }
    }

    /**
     * Resolves a playable full-length authorized match (VYBES Originals, Audius, Jamendo, or official YouTube)
     * for a metadata-only track so listeners can play an authorized version in one tap.
     */
    fun findAndPlayAuthorizedMatch(track: VybesTrack) {
        if (_authorizedMatchBusy.value) return
        viewModelScope.launch {
            _authorizedMatchBusy.value = true
            try {
                val query = "${track.title} ${track.artistName}".trim()
                val localHit = (discoveredTracksCache.values + catalogTracks.value).firstOrNull { candidate ->
                    candidate.id != track.id &&
                        !candidate.isPreviewOnly() &&
                        candidate.streamingAllowed &&
                        candidate.rightsVerified &&
                        candidate.title.equals(track.title, ignoreCase = true)
                }
                if (localHit != null) {
                    playTrackInVybes(localHit)
                    showMessage("Playing authorized match: ${localHit.title} (${localHit.audioProvider})")
                    return@launch
                }
                val snap = musicSearchEngine.searchAll(query, localPlaylists = myPlaylists.value, limitPerProvider = 12)
                val bestPlayable = snap.combinedSongs.firstOrNull { it.playable }
                    ?: musicSearchEngine.searchAll(track.title, localPlaylists = myPlaylists.value, limitPerProvider = 10)
                        .combinedSongs.firstOrNull { it.playable }
                if (bestPlayable != null) {
                    discoveredTracksCache[bestPlayable.track.id] = bestPlayable.track
                    _liveCatalogTracks.update { existing -> (listOf(bestPlayable.track) + existing).distinctBy { it.id } }
                    playTrackInVybes(bestPlayable.track)
                    showMessage("Playing authorized match via ${bestPlayable.providerName}")
                } else {
                    showMessage("No in-app stream matched — tap Listen on YouTube to play \"${track.title}\" officially.")
                }
            } finally {
                _authorizedMatchBusy.value = false
            }
        }
    }

    /**
     * Opens a legal official YouTube search/watch handoff for any global catalog track.
     * Never scrapes or extracts raw audio streams.
     */
    fun openTrackInOfficialYouTube(track: VybesTrack) {
        val url = YouTubeHandoffGuard.buildOfficialSearchUrl(track.title, track.artistName)
        if (url.isBlank()) return
        showMessage("Opening \"${track.title}\" on Official YouTube")
        MediaUtils.openExternalUrl(applicationContext, url)
    }

    fun fetchTrackLyricsPreview(track: VybesTrack, onLoaded: (ProviderLyricsPayload?) -> Unit) {
        viewModelScope.launch {
            val resolved = lyricsEngine.resolveLyrics(track, forceRefresh = false)
            val payload = if (resolved.hasAnyLyrics) {
                ProviderLyricsPayload(
                    trackId = track.id,
                    available = true,
                    plainLyrics = resolved.plainText,
                    syncedLyrics = resolved.syncedLines.joinToString("\n") { it.text },
                    attribution = resolved.attribution
                )
            } else {
                null
            }
            onLoaded(payload)
        }
    }

    fun hydrateRemoteArtist(artist: MusicArtist) {
        viewModelScope.launch {
            _activeArtistDiscography.value = ProviderArtistDiscography(artist = artist)
            val fetched = musicSearchEngine.fetchArtistTracks(artist, limit = 25)
            val allTracks = fetched.map { it.track }
            _activeArtistDiscography.value = ProviderArtistDiscography(
                artist = artist,
                topTracks = fetched
            )
            if (allTracks.isNotEmpty()) {
                allTracks.forEach { discoveredTracksCache[it.id] = it }
                _liveCatalogTracks.update { existing -> (allTracks + existing).distinctBy { it.id } }
            }
        }
    }

    fun hydrateRemoteAlbum(album: MusicAlbum) {
        viewModelScope.launch {
            val fetched = musicSearchEngine.fetchAlbumTracks(album, limit = 25).map { it.track }
            if (fetched.isNotEmpty()) {
                fetched.forEach { discoveredTracksCache[it.id] = it }
                _liveCatalogTracks.update { existing -> (fetched + existing).distinctBy { it.id } }
            }
        }
    }

    fun hydrateRemotePlaylist(playlist: VybesPlaylist) {
        viewModelScope.launch {
            val details = if (playlist.id.startsWith(DeezerGlobalCatalogProvider.PLAYLIST_ID_PREFIX)) {
                deezerGlobalProvider.fetchPlaylistDetails(playlist.id, fallbackPlaylist = playlist)
            } else {
                null
            } ?: return@launch
            val tracks = details.tracks.map { it.track }
            tracks.forEach { discoveredTracksCache[it.id] = it }
            if (tracks.isNotEmpty()) {
                _liveCatalogTracks.update { existing -> (tracks + existing).distinctBy { it.id } }
            }
            _featuredPlaylists.update { list ->
                val updated = list.map { if (it.id == details.playlist.id) details.playlist else it }
                if (updated.any { it.id == details.playlist.id }) updated else listOf(details.playlist) + updated
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioPlayer.release()
        callManager.release()
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearMessage() {
        _snackbarMessage.value = null
    }

    // --- REPLACEMENT VYBES MUSIC ENGINE, PLAYER, LYRICS, DOWNLOADS & ADMIN STUDIO ---

    suspend fun searchTracksLiveForPicker(query: String): List<VybesTrack> {
        val q = query.trim()
        if (q.length < 2) return catalogTracks.value
        val snap = musicSearchEngine.searchAll(q, localPlaylists = myPlaylists.value, limitPerProvider = 12)
        val remoteTracks = snap.combinedSongs.filter { it.playable }.map { it.track }
        remoteTracks.forEach { discoveredTracksCache[it.id] = it }
        return (remoteTracks + catalogTracks.value.filter {
            it.title.contains(q, true) || it.artistName.contains(q, true)
        }).distinctBy { it.id }
    }

    fun findCatalogTrack(
        title: String,
        artist: String,
        urlOrId: String = "",
        fallbackArtUrl: String = ""
    ): VybesTrack {
        val searchPool = (discoveredTracksCache.values + catalogTracks.value).filter { !it.isPreviewOnly() }
        val matched = searchPool.firstOrNull {
            (urlOrId.isNotBlank() && (it.id == urlOrId || it.audioUrl == urlOrId)) ||
                (it.title.equals(title, ignoreCase = true) && it.artistName.equals(artist, ignoreCase = true))
        }
        if (matched != null) {
            return if (matched.artworkUrl.isBlank() && fallbackArtUrl.isNotBlank()) matched.copy(artworkUrl = fallbackArtUrl) else matched
        }
        val rawUrl = urlOrId.trim()
        val safeAudio = rawUrl.takeIf { StreamSecurityGuard.validateStreamUrl(it).valid }.orEmpty()
        val hasDirect = safeAudio.isNotBlank()
        return VybesTrack(
            id = rawUrl.ifBlank { "${title}_${artist}".lowercase().replace(Regex("[^a-z0-9]"), "_") },
            title = title.ifBlank { "VYBES Track" },
            artistName = artist.ifBlank { "VYBES Artist" },
            artworkUrl = fallbackArtUrl,
            audioUrl = safeAudio,
            fullAudioUrl = safeAudio,
            streamType = if (hasDirect) VybesTrack.STREAM_TYPE_FULL_LENGTH else VybesTrack.STREAM_TYPE_METADATA_ONLY,
            audioProvider = if (hasDirect) "VYBES_DIRECT_FULL" else "UNAVAILABLE",
            durationMs = if (hasDirect) 210_000L else 0L,
            streamingAllowed = hasDirect,
            rightsVerified = hasDirect,
            status = if (hasDirect) "APPROVED" else "UNAVAILABLE"
        )
    }

    fun playTrackInVybes(track: VybesTrack, queue: List<VybesTrack> = emptyList()) {
        if (track.isPreviewOnly()) {
            showMessage("30-second preview tracks are disabled. Play an authorized full-length song.")
            return
        }
        if (track.streamType == VybesTrack.STREAM_TYPE_METADATA_ONLY && !track.streamingAllowed && !track.id.startsWith("yt_track_")) {
            openTrackInOfficialYouTube(track)
            return
        }
        val baseQueue = if (queue.isNotEmpty()) queue else catalogTracks.value.ifEmpty { listOf(track) }
        val resolvedQueue = baseQueue.filter { !it.isPreviewOnly() && (it.streamingAllowed || it.id.startsWith("yt_track_")) }
            .ifEmpty { listOf(track) }
        audioPlayer.playTrack(track, resolvedQueue)
        recordPlaySignals(track)
    }

    fun playQueueInVybes(tracks: List<VybesTrack>, startIndex: Int = 0, shuffled: Boolean = false) {
        val playable = tracks.filter { !it.isPreviewOnly() }
        if (playable.isEmpty()) {
            showMessage("No playable tracks in this queue.")
            return
        }
        audioPlayer.playQueue(playable, startIndex.coerceIn(0, playable.lastIndex), shuffled)
        audioPlayer.state.value.currentTrack?.let { recordPlaySignals(it) }
    }

    private fun recordPlaySignals(track: VybesTrack) {
        _replayCounts.update { it + (track.id to ((it[track.id] ?: 0) + 1)) }
        _listeningDurationMs.update { it + (track.id to ((it[track.id] ?: 0L) + track.durationMs.coerceAtLeast(30_000L))) }
        viewModelScope.launch {
            val collectHistory = privateSettings.value?.collectListeningHistory ?: true
            if (collectHistory) {
                socialRepo.recordMusicPlay(track, source = track.audioProvider.ifBlank { "VYBES_MUSIC" })
            }
            musicRepo.incrementTrackPlay(track)
            val me = myProfile.value
            val vis = me?.listeningVisibility ?: "PUBLIC"
            if (me != null && vis != "PRIVATE") {
                musicRepo.publishMusicActivity(me, track, vis, me.listeningAllowedUids)
                repo.updateNowPlayingStatus(
                    spotifyConnected = true,
                    title = track.title,
                    artist = track.artistName,
                    albumArt = track.artworkUrl,
                    spotifyUrl = track.audioUrl,
                    active = true
                )
            }
        }
    }

    fun playNextTrack(track: VybesTrack) {
        audioPlayer.playNext(track)
        showMessage("\"${track.title}\" will play next")
    }

    fun addTrackToQueue(track: VybesTrack) {
        audioPlayer.addToQueue(track)
        showMessage("Added \"${track.title}\" to queue")
    }

    fun setMusicSearchQuery(query: String) {
        _musicSearchQuery.value = query
        if (query.isBlank()) {
            _unifiedSearchSnapshot.value = UnifiedSearchSnapshot()
            _musicSearchResults.value = MusicSearchResult()
            _isSearchingMusic.value = false
        }
    }

    fun searchVybesMusic(query: String) {
        _musicSearchQuery.value = query
        executeUnifiedMusicSearch(query)
    }

    fun executeUnifiedMusicSearch(query: String) {
        musicSearchJob?.cancel()
        val clean = query.trim()
        if (clean.length < 2) {
            _isSearchingMusic.value = false
            _hasMoreSearchResults.value = false
            return
        }
        currentSearchLimitPerProvider = 20
        musicSearchJob = viewModelScope.launch {
            _isSearchingMusic.value = true
            try {
                val allPls = ((playlistsState.value as? UiState.Success)?.data.orEmpty() + myPlaylists.value).distinctBy { it.id }
                val snap = musicSearchEngine.searchAll(clean, localPlaylists = allPls, limitPerProvider = currentSearchLimitPerProvider)
                snap.combinedSongs.forEach { discoveredTracksCache[it.track.id] = it.track }
                _unifiedSearchSnapshot.value = snap
                _hasMoreSearchResults.value = snap.combinedSongs.size >= 12
                _musicSearchResults.value = MusicSearchResult(
                    tracks = snap.combinedSongs.map { it.track },
                    artists = snap.artists,
                    albums = snap.albums,
                    playlists = snap.playlists
                )
                musicRepo.addRecentSearch(clean)
            } finally {
                _isSearchingMusic.value = false
            }
        }
    }

    fun loadMoreMusicSearch() {
        val clean = _musicSearchQuery.value.trim()
        if (clean.length < 2 || _isSearchingMusic.value) return
        currentSearchLimitPerProvider = (currentSearchLimitPerProvider + 20).coerceAtMost(80)
        musicSearchJob?.cancel()
        musicSearchJob = viewModelScope.launch {
            _isSearchingMusic.value = true
            try {
                val prevCount = _unifiedSearchSnapshot.value.combinedSongs.size
                val allPls = ((playlistsState.value as? UiState.Success)?.data.orEmpty() + myPlaylists.value).distinctBy { it.id }
                val snap = musicSearchEngine.searchAll(clean, localPlaylists = allPls, limitPerProvider = currentSearchLimitPerProvider)
                snap.combinedSongs.forEach { discoveredTracksCache[it.track.id] = it.track }
                _unifiedSearchSnapshot.value = snap
                _hasMoreSearchResults.value = snap.combinedSongs.size > prevCount && currentSearchLimitPerProvider < 80
                _musicSearchResults.value = MusicSearchResult(
                    tracks = snap.combinedSongs.map { it.track },
                    artists = snap.artists,
                    albums = snap.albums,
                    playlists = snap.playlists
                )
            } finally {
                _isSearchingMusic.value = false
            }
        }
    }

    fun suggestMusicSearchQueries(partial: String): List<String> =
        musicSearchEngine.suggestQueries(
            partialQuery = partial,
            tracks = catalogTracks.value,
            artists = catalogArtists.value,
            recentSearches = recentSearches.value
        )

    fun recordRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length >= 2) {
            viewModelScope.launch { musicRepo.addRecentSearch(clean) }
        }
    }

    fun playPlaylist(playlist: VybesPlaylist) {
        val catalog = catalogTracks.value
        val matched = playlist.tracks.mapNotNull { entry ->
            val clean = entry.trim()
            catalog.firstOrNull { t ->
                t.id == clean ||
                    "${t.title} — ${t.artistName}".equals(clean, ignoreCase = true) ||
                    "${t.title} - ${t.artistName}".equals(clean, ignoreCase = true) ||
                    t.title.equals(clean, ignoreCase = true)
            }
        }
        if (matched.isNotEmpty()) {
            playQueueInVybes(matched, startIndex = 0)
        } else {
            showMessage("No playable catalog tracks matched in \"${playlist.title}\"")
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { musicRepo.clearRecentSearches() }
    }

    fun refreshProviderHealth() {
        if (_isCheckingProviders.value) return
        viewModelScope.launch {
            _isCheckingProviders.value = true
            try {
                _providerHealthReports.value = musicSearchEngine.checkAllProvidersHealth()
            } finally {
                _isCheckingProviders.value = false
            }
        }
    }

    // --- LYRICS ENGINE ---

    private fun resolveLyricsForTrack(track: VybesTrack?, forceRefresh: Boolean) {
        lyricsResolveJob?.cancel()
        if (track == null) {
            _activeLyrics.value = null
            _lyricsLoading.value = false
            return
        }
        _lyricsLoading.value = true
        lyricsResolveJob = viewModelScope.launch {
            try {
                val officialDocJob = async { musicRepo.fetchOfficialTrackLyrics(track.id) }
                val geniusJob = async {
                    if (geniusOfficialProvider.isConfigured()) {
                        geniusOfficialProvider.fetchSongInsights(
                            title = track.title,
                            artistName = track.artistName,
                            trackId = track.id
                        )
                    } else {
                        null
                    }
                }
                val resolved = lyricsEngine.resolveLyrics(
                    track = track,
                    firestoreDoc = officialDocJob.await(),
                    forceRefresh = forceRefresh
                ).copy(geniusInsights = geniusJob.await())
                if (playerState.value.currentTrack?.id == track.id) {
                    _activeLyrics.value = resolved
                }
            } finally {
                _lyricsLoading.value = false
            }
        }
    }

    fun refreshActiveLyrics(track: VybesTrack? = playerState.value.currentTrack) {
        resolveLyricsForTrack(track, forceRefresh = true)
    }

    fun searchLyricsRemote(query: String) {
        viewModelScope.launch {
            _lyricsSearchResults.value = lyricsEngine.searchLyrics(query)
        }
    }

    fun selectLyricsCandidate(track: VybesTrack, candidate: LyricsSearchCandidate) {
        _activeLyrics.value = lyricsEngine.applyCandidate(track, candidate)
        showMessage("Loaded lyrics from LRCLIB")
    }

    // --- OFFLINE DOWNLOADS ---

    fun downloadTrackForOffline(track: VybesTrack) {
        viewModelScope.launch {
            val res = musicSearchEngine.resolveAuthorizedStream(
                track = track,
                preferredQuality = downloadSettings.value.downloadQuality,
                territoryIso = VybesOriginalsCatalog.countryToIsoCode(_selectedRegion.value)
            )
            val eligibility = offlineRepo.startDownload(track, resolvedUrl = res.primaryUrl.ifBlank { track.primaryStreamUrl() })
            showMessage(if (eligibility.allowed) "Downloading \"${track.title}\"..." else eligibility.reason)
            delay(400L)
            refreshOfflineStorageSummary()
        }
    }

    fun pauseOfflineDownload(trackId: String) {
        offlineRepo.pauseDownload(trackId)
        refreshOfflineStorageSummary()
    }

    fun resumeOfflineDownload(track: VybesTrack) {
        val el = offlineRepo.resumeDownload(track)
        if (!el.allowed) showMessage(el.reason)
        refreshOfflineStorageSummary()
    }

    fun cancelOrDeleteOfflineDownload(trackId: String) {
        offlineRepo.cancelDownload(trackId)
        viewModelScope.launch {
            delay(200L)
            refreshOfflineStorageSummary()
        }
    }

    fun verifyOfflineTrackIntegrity(trackId: String) {
        viewModelScope.launch {
            val ok = offlineRepo.verifyOfflineIntegrity(trackId)
            showMessage(if (ok) "SHA-256 offline checksum verified!" else "Offline file checksum mismatch — please re-download")
        }
    }

    fun clearAllOfflineDownloads() {
        offlineRepo.clearAllDownloads()
        viewModelScope.launch {
            delay(250L)
            refreshOfflineStorageSummary()
            showMessage("Cleared all offline music downloads")
        }
    }

    fun updateDownloadSettings(settings: OfflineDownloadSettings) {
        offlineRepo.updateSettings(settings)
        showMessage("Offline download settings updated")
    }

    fun refreshOfflineStorageSummary() {
        viewModelScope.launch(Dispatchers.IO) {
            _offlineStorageSummary.value = offlineRepo.getStorageSummary()
        }
    }

    // --- LIBRARY, PLAYLISTS & SOCIAL MUSIC SHARING ---

    fun toggleLikeSong(track: VybesTrack) {
        val safeKey = track.id.ifBlank { "${track.title}_${track.artistName}" }
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96)
        val isLiked = likedSongs.value.any {
            it.trackId == safeKey || (it.title.equals(track.title, true) && it.artist.equals(track.artistName, true))
        }
        viewModelScope.launch {
            socialRepo.toggleLikeSong(track, isLiked).onSuccess {
                showMessage(if (isLiked) "Removed from Liked Songs" else "Saved to Liked Songs")
                if (!isLiked && downloadSettings.value.autoDownloadLiked && track.downloadAllowed) {
                    downloadTrackForOffline(track)
                }
            }.onFailure {
                showMessage(it.localizedMessage ?: "Couldn't update Liked Songs")
            }
        }
    }

    fun toggleFollowArtist(artist: MusicArtist) {
        val isFollowing = followedArtists.value.any { it.artistId == artist.id || it.artistName.equals(artist.name, true) }
        viewModelScope.launch {
            musicRepo.toggleFollowArtist(artist, isFollowing).onSuccess {
                showMessage(if (isFollowing) "Unfollowed ${artist.name}" else "Following ${artist.name}")
            }
        }
    }

    fun toggleSaveAlbum(album: MusicAlbum) {
        val isSaved = savedAlbums.value.any { it.albumId == album.id }
        viewModelScope.launch {
            musicRepo.toggleSaveAlbum(album, isSaved).onSuccess {
                showMessage(if (isSaved) "Removed album from Library" else "Saved \"${album.title}\" to Library")
            }
        }
    }

    fun updateListeningPrivacy(visibility: String) {
        val me = myProfile.value ?: return
        viewModelScope.launch {
            repo.updateProfile(
                username = me.username,
                displayName = me.displayName,
                bio = me.bio,
                website = me.website,
                avatarUrl = me.avatarUrl,
                coverUrl = me.coverUrl,
                favoriteGenres = me.favoriteGenres,
                accountPrivate = me.accountPrivate,
                listeningVisibility = visibility,
                onlineVisible = me.onlineVisible
            )
            showMessage("Listening activity privacy set to $visibility")
        }
    }

    fun createVybesPlaylist(
        title: String,
        description: String,
        genre: String,
        coverUrl: String = "",
        visibility: String = "PUBLIC",
        collaborative: Boolean = false,
        tracks: List<String> = emptyList()
    ) {
        val me = myProfile.value ?: return
        viewModelScope.launch {
            musicRepo.createVybesPlaylist(me, title, description, genre, coverUrl, visibility, collaborative, tracks)
                .onSuccess { showMessage("Playlist \"$title\" created!") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't create playlist") }
        }
    }

    fun updateVybesPlaylist(
        playlistId: String,
        title: String? = null,
        description: String? = null,
        coverUrl: String? = null,
        genre: String? = null,
        visibility: String? = null,
        collaborative: Boolean? = null,
        tracks: List<String>? = null
    ) {
        viewModelScope.launch {
            musicRepo.updateVybesPlaylist(playlistId, title, description, coverUrl, genre, visibility, collaborative, tracks)
                .onSuccess { showMessage("Playlist updated") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't update playlist") }
        }
    }

    fun deleteVybesPlaylist(playlistId: String) {
        viewModelScope.launch {
            musicRepo.deleteVybesPlaylist(playlistId)
                .onSuccess { showMessage("Playlist deleted") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't delete playlist") }
        }
    }

    fun addTrackToPlaylist(playlist: VybesPlaylist, track: VybesTrack) {
        val entry = "${track.title} — ${track.artistName}"
        if (playlist.tracks.any { it.equals(entry, true) || it == track.id }) {
            showMessage("Already in ${playlist.title}")
            return
        }
        updateVybesPlaylist(playlistId = playlist.id, tracks = (playlist.tracks + entry).take(100))
    }

    fun addTrackToPlaylistById(playlistId: String, track: VybesTrack) {
        val pl = (myPlaylists.value + ((playlistsState.value as? UiState.Success)?.data.orEmpty())).firstOrNull { it.id == playlistId } ?: return
        addTrackToPlaylist(pl, track)
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        val pl = (myPlaylists.value + ((playlistsState.value as? UiState.Success)?.data.orEmpty())).firstOrNull { it.id == playlistId } ?: return
        val t = catalogTracks.value.firstOrNull { it.id == trackId }
        val updated = pl.tracks.filterNot { entry ->
            entry == trackId || (t != null && entry.equals("${t.title} — ${t.artistName}", true))
        }
        updateVybesPlaylist(playlistId = playlistId, tracks = updated)
    }

    fun reorderPlaylistTracks(playlistId: String, orderedTrackIds: List<String>) {
        val byId = catalogTracks.value.associateBy { it.id }
        val labels = orderedTrackIds.map { tid ->
            byId[tid]?.let { "${it.title} — ${it.artistName}" } ?: tid
        }
        updateVybesPlaylist(playlistId = playlistId, tracks = labels)
    }

    fun shareTrackToVybes(context: Context, track: VybesTrack) {
        MediaUtils.shareText(context, "Listening to \"${track.title}\" by ${track.artistName} on VYBES MUSIC!")
    }

    fun shareTrackToVybesPost(track: VybesTrack, caption: String) {
        val me = myProfile.value ?: return
        viewModelScope.launch {
            repo.createPost(
                author = me,
                mediaType = "MUSIC_POST",
                mediaUrl = track.artworkUrl,
                mediaUrls = emptyList(),
                videoUrl = "",
                caption = caption.ifBlank { "Listening to ${track.title} by ${track.displayArtists()} #VybesMusic" },
                location = "",
                trackTitle = track.title,
                trackArtist = track.displayArtists(),
                trackAlbumArt = track.artworkUrl,
                trackSpotifyUrl = track.primaryStreamUrl(),
                visibility = "PUBLIC"
            ).onSuccess {
                showMessage("Shared \"${track.title}\" to your VYBES feed!")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Couldn't post track to feed")
            }
        }
    }

    fun shareTrackToConversation(conversation: Conversation, track: VybesTrack) {
        val me = myProfile.value ?: return
        viewModelScope.launch {
            socialRepo.sendDirectMessage(
                conversation = conversation,
                sender = me,
                text = "Check out \"${track.title}\" by ${track.displayArtists()} on VYBES Music",
                trackTitle = track.title,
                trackArtist = track.displayArtists(),
                trackAlbumArt = track.artworkUrl,
                trackSpotifyUrl = track.primaryStreamUrl()
            ).onSuccess {
                showMessage("Sent \"${track.title}\" to ${conversation.title.ifBlank { "chat" }}!")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Couldn't send track to chat")
            }
        }
    }

    fun saveQueueAsPlaylist(name: String) {
        val queue = playerState.value.queue
        if (queue.isEmpty()) {
            showMessage("Queue is empty")
            return
        }
        val cover = queue.firstOrNull { it.artworkUrl.startsWith("https://") }?.artworkUrl.orEmpty()
        val genre = queue.firstOrNull { it.genre.isNotBlank() }?.genre ?: "Electronic"
        val labels = queue.map { "${it.title} — ${it.artistName}" }.distinct().take(100)
        createVybesPlaylist(
            title = name.trim().ifBlank { "VYBES Queue Mix" },
            description = "Saved from VYBES Music play queue (${labels.size} tracks)",
            genre = genre,
            coverUrl = cover,
            visibility = "PUBLIC",
            collaborative = false,
            tracks = labels
        )
    }

    fun clearListeningHistory() {
        viewModelScope.launch {
            socialRepo.clearListeningHistory()
                .onSuccess { count -> showMessage("Cleared $count songs from listening history") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't clear listening history") }
        }
    }

    fun shareAlbumToVybes(context: Context, album: MusicAlbum) {
        MediaUtils.shareText(context, "Check out the album \"${album.title}\" by ${album.artistName} on VYBES MUSIC!")
    }

    fun sharePlaylistToVybes(context: Context, playlist: VybesPlaylist) {
        MediaUtils.shareText(context, "Listen to \"${playlist.title}\" (${playlist.tracks.size} tracks) on VYBES MUSIC!")
    }

    fun shareQueueToVybes(context: Context, queue: List<VybesTrack>) {
        val summary = queue.take(5).joinToString(", ") { "${it.title} — ${it.artistName}" }
        MediaUtils.shareText(context, "My VYBES Music Queue: $summary")
    }

    // --- ADMIN-ONLY MUSIC STUDIO OPERATIONS ---

    fun adminUploadMusicTrack(
        title: String,
        artistName: String,
        albumTitle: String,
        genre: String,
        language: String,
        releaseDate: String,
        durationMs: Long,
        audioUrl: String,
        artworkUrl: String,
        downloadAllowed: Boolean,
        lyricsLrc: String,
        lyricsPlain: String,
        translationLang: String,
        translationText: String,
        inspection: AudioUploadValidationResult?
    ) {
        if (!_isAdmin.value) {
            showMessage("Admin authorization required: only VYBES admins can upload music.")
            return
        }
        val translations = if (translationLang.isNotBlank() && translationText.isNotBlank()) {
            mapOf(translationLang to translationText)
        } else emptyMap()
        val artist = MusicArtist(id = currentUserId, ownerUid = currentUserId, name = artistName, genre = genre)
        viewModelScope.launch {
            musicRepo.submitTrackRelease(
                artist = artist,
                title = title,
                albumId = "",
                albumTitle = albumTitle,
                artworkUrl = artworkUrl,
                audioUrl = audioUrl,
                durationMs = durationMs,
                genre = genre,
                mood = "Chill",
                region = "Global",
                lyricsLrc = lyricsLrc,
                lyricsAuthorized = lyricsLrc.isNotBlank() || lyricsPlain.isNotBlank(),
                licenseType = "ORIGINAL_ARTIST",
                copyrightOwner = artistName,
                rightsAttested = true,
                language = language,
                releaseDate = releaseDate,
                publishImmediately = true,
                downloadAllowed = downloadAllowed,
                lyricsPlain = lyricsPlain,
                lyricsTranslations = translations,
                processingReport = inspection,
                isAdminCaller = _isAdmin.value
            ).onSuccess {
                showMessage("Published \"$title\" to VYBES Music!")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Admin upload failed")
            }
        }
    }

    fun adminUploadWorldwideTrack(
        request: com.example.music.ui.WorldwideTrackUploadRequest,
        onComplete: (Result<String>) -> Unit = {}
    ) {
        if (!_isAdmin.value || _userMusicRole.value !in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")) {
            val err = SecurityException("Admin upload authorization required (Owner, Admin, or Music Admin).")
            showMessage(err.localizedMessage ?: "Unauthorized")
            onComplete(Result.failure(err))
            return
        }
        val translations = if (request.translationLang.isNotBlank() && request.translationText.isNotBlank()) {
            mapOf(request.translationLang to request.translationText)
        } else emptyMap()
        val artistSlug = request.artistName.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(48)
            .ifBlank { currentUserId }
        val artist = MusicArtist(
            id = "vybes_artist_$artistSlug",
            ownerUid = currentUserId,
            name = request.artistName.trim(),
            genre = request.genre,
            country = request.country
        )
        viewModelScope.launch {
            val result = musicRepo.submitTrackRelease(
                artist = artist,
                title = request.title,
                albumId = "",
                albumTitle = request.albumTitle,
                artworkUrl = request.artworkUrl,
                audioUrl = request.audioUrl,
                durationMs = request.durationMs,
                genre = request.genre,
                mood = request.mood,
                region = request.region,
                lyricsLrc = request.lyricsLrc,
                lyricsAuthorized = request.lyricsLrc.isNotBlank() || request.lyricsPlain.isNotBlank(),
                licenseType = request.licenseType,
                copyrightOwner = request.copyrightOwner.ifBlank { request.artistName },
                rightsAttested = request.rightsAttested,
                featuredArtists = request.featuredArtists,
                country = request.country,
                language = request.language,
                category = request.category,
                isrc = request.isrc,
                explicit = request.explicit,
                releaseDate = request.releaseDate,
                authorizedTerritories = request.authorizedTerritories.ifEmpty { listOf("GLOBAL") },
                publishImmediately = request.publishImmediately,
                downloadAllowed = request.downloadAllowed,
                lyricsPlain = request.lyricsPlain,
                lyricsTranslations = translations,
                processingReport = request.inspection,
                hlsManifestUrl = request.hlsManifestUrl,
                isAdminCaller = _isAdmin.value
            )
            result.onSuccess {
                showMessage(
                    if (request.publishImmediately) {
                        "Published \"${request.title}\" worldwide to VYBES Music!"
                    } else {
                        "Saved \"${request.title}\" as draft in VYBES Music."
                    }
                )
            }.onFailure {
                showMessage(it.localizedMessage ?: "Worldwide upload failed")
            }
            onComplete(result)
        }
    }

    private val _bulkUploadProgress = MutableStateFlow(com.example.music.ui.BulkUploadProgress())
    val bulkUploadProgress: StateFlow<com.example.music.ui.BulkUploadProgress> = _bulkUploadProgress.asStateFlow()
    private var bulkUploadJob: Job? = null

    fun cancelBulkMusicUpload() {
        bulkUploadJob?.cancel()
        bulkUploadJob = null
        _bulkUploadProgress.update {
            it.copy(
                inProgress = false,
                statusMessage = "Bulk upload cancelled (${it.uploadedCount} already published)."
            )
        }
    }

    fun adminBulkUploadWorldwideTracks(
        requests: List<com.example.music.ui.WorldwideTrackUploadRequest>,
        onComplete: (Result<VybesMusicRepository.BulkSubmitSummary>) -> Unit = {}
    ) {
        if (!_isAdmin.value || _userMusicRole.value !in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")) {
            val err = SecurityException("Admin upload authorization required (Owner, Admin, or Music Admin).")
            showMessage(err.localizedMessage ?: "Unauthorized")
            onComplete(Result.failure(err))
            return
        }
        if (requests.isEmpty()) {
            val err = IllegalArgumentException("No valid songs ready to upload.")
            showMessage(err.localizedMessage ?: "No valid songs")
            onComplete(Result.failure(err))
            return
        }
        bulkUploadJob?.cancel()
        val totalBatches = (requests.size + 49) / 50
        _bulkUploadProgress.value = com.example.music.ui.BulkUploadProgress(
            inProgress = true,
            totalTracks = requests.size,
            uploadedCount = 0,
            failedCount = 0,
            currentBatch = 0,
            totalBatches = totalBatches,
            statusMessage = "Starting upload of ${requests.size} songs in $totalBatches batches…"
        )
        bulkUploadJob = viewModelScope.launch {
            val result = musicRepo.bulkSubmitTrackReleases(
                requests = requests,
                isAdminCaller = _isAdmin.value,
                chunkSize = 50,
                onProgress = { uploaded, failed, batchIdx, totalB, status ->
                    _bulkUploadProgress.value = com.example.music.ui.BulkUploadProgress(
                        inProgress = true,
                        totalTracks = requests.size,
                        uploadedCount = uploaded,
                        failedCount = failed,
                        currentBatch = batchIdx,
                        totalBatches = totalB,
                        statusMessage = status
                    )
                }
            )
            result.onSuccess { summary ->
                val doneMsg = if (summary.failedCount == 0) {
                    "Published all ${summary.uploadedCount} songs worldwide to VYBES Music!"
                } else {
                    "Published ${summary.uploadedCount} songs (${summary.failedCount} failed)."
                }
                _bulkUploadProgress.update {
                    it.copy(
                        inProgress = false,
                        uploadedCount = summary.uploadedCount,
                        failedCount = summary.failedCount,
                        statusMessage = doneMsg,
                        lastError = summary.lastError
                    )
                }
                showMessage(doneMsg)
            }.onFailure { err ->
                val errMsg = err.localizedMessage ?: "Bulk upload failed"
                _bulkUploadProgress.update {
                    it.copy(
                        inProgress = false,
                        statusMessage = errMsg,
                        lastError = errMsg
                    )
                }
                showMessage(errMsg)
            }
            onComplete(result)
        }
    }

    fun adminUpdateTrackMetadata(
        trackId: String,
        title: String,
        artistName: String,
        albumTitle: String,
        genre: String,
        audioUrl: String,
        downloadAllowed: Boolean
    ) {
        if (!_isAdmin.value) return
        val canEditAudioAndRights = _userMusicRole.value in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")
        viewModelScope.launch {
            musicRepo.adminUpdateTrackMetadata(
                trackId = trackId,
                title = title,
                artistName = artistName,
                albumTitle = albumTitle,
                genre = genre,
                audioUrl = audioUrl,
                downloadAllowed = downloadAllowed,
                isAdminCaller = _isAdmin.value,
                includeAudioAndRights = canEditAudioAndRights
            )
                .onSuccess { showMessage("Updated \"$title\"") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't update track") }
        }
    }

    fun adminSaveOfficialLyrics(
        track: VybesTrack,
        lrc: String,
        plain: String,
        romanized: String,
        translationLang: String,
        translationText: String
    ) {
        if (!_isAdmin.value) return
        val translations = if (translationLang.isNotBlank() && translationText.isNotBlank()) {
            mapOf(translationLang to translationText)
        } else emptyMap()
        viewModelScope.launch {
            musicRepo.saveOfficialTrackLyrics(track, lrc, plain, romanized, translations, _isAdmin.value)
                .onSuccess {
                    showMessage("Official lyrics saved for \"${track.title}\"")
                    if (playerState.value.currentTrack?.id == track.id) refreshActiveLyrics(track)
                }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't save lyrics") }
        }
    }

    fun adminModerateLyricsSubmission(submission: LyricsSubmission, approve: Boolean, reviewerNotes: String = "") {
        if (!_isAdmin.value) return
        viewModelScope.launch {
            musicRepo.adminModerateLyricsSubmission(submission, approve, reviewerNotes, _isAdmin.value)
                .onSuccess { showMessage(if (approve) "Lyrics approved & published" else "Lyrics rejected") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't update lyrics submission") }
        }
    }

    fun adminSetTrackPublished(trackId: String, publish: Boolean) {
        if (_userMusicRole.value !in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")) {
            showMessage("Only Owner, Admin, or Music Admin can publish/unpublish tracks.")
            return
        }
        viewModelScope.launch {
            musicRepo.adminSetTrackPublishedState(trackId, publish, _isAdmin.value)
                .onSuccess { showMessage(if (publish) "Track published" else "Track unpublished") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't update publish status") }
        }
    }

    fun adminDeleteTrack(trackId: String, title: String = "") {
        if (_userMusicRole.value !in setOf("OWNER", "ADMIN")) {
            showMessage("Only Owner or Admin can permanently delete catalog tracks.")
            return
        }
        viewModelScope.launch {
            musicRepo.adminDeleteTrack(trackId, title, _isAdmin.value)
                .onSuccess { showMessage("Deleted track") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't delete track") }
        }
    }

    fun adminSaveMusicGenre(name: String, description: String = "", accentHex: String = "#7C3AED", featured: Boolean = false) {
        if (_userMusicRole.value !in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")) {
            showMessage("Only Owner, Admin, or Music Admin can manage genres.")
            return
        }
        viewModelScope.launch {
            musicRepo.adminSaveMusicGenre(name, description, accentHex, featured, _isAdmin.value)
                .onSuccess { showMessage("Saved genre \"$name\"") }
        }
    }

    fun adminCreateAlbumQuick(title: String, artistName: String, genre: String, releaseDate: String, artworkUrl: String) {
        if (_userMusicRole.value !in setOf("OWNER", "ADMIN", "MUSIC_ADMIN")) {
            showMessage("Only Owner, Admin, or Music Admin can create albums.")
            return
        }
        val artist = MusicArtist(id = currentUserId, ownerUid = currentUserId, name = artistName, genre = genre)
        viewModelScope.launch {
            musicRepo.createAlbum(artist, title, genre, "", artworkUrl, emptyList(), 0L, releaseDate, _isAdmin.value)
                .onSuccess { showMessage("Album \"$title\" created!") }
        }
    }

    fun assignMusicTeamRole(userIdentifier: String, role: String) {
        if (!_isAppOwner.value) {
            showMessage("Only the VYBES Owner can assign music team roles.")
            return
        }
        viewModelScope.launch {
            val target = repo.findUserProfileByIdentifier(userIdentifier)
            if (target == null) {
                showMessage("No VYBES user found for \"$userIdentifier\"")
                return@launch
            }
            repo.ownerAddTeamMember(target, role)
                .onSuccess { showMessage("Assigned $role to @${target.username}") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't assign role") }
        }
    }

    fun removeMusicTeamMember(userId: String) {
        if (!_isAppOwner.value) {
            showMessage("Only the VYBES Owner can remove team roles.")
            return
        }
        viewModelScope.launch {
            repo.ownerRemoveTeamMember(userId)
                .onSuccess { showMessage("Removed team member role") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't remove team member") }
        }
    }

    fun applyEqualizerPreset(preset: EqualizerPreset) = audioPlayer.equalizer.applyPreset(preset)
    fun setEqualizerBand(bandIndex: Int, levelMb: Int) = audioPlayer.equalizer.setBandLevel(bandIndex, levelMb)
    fun setBassBoost(strength: Int) = audioPlayer.equalizer.setBassBoostStrength(strength)
    fun setEqualizerEnabled(enabled: Boolean) = audioPlayer.equalizer.setEnabled(enabled)
    fun resetEqualizer() {
        audioPlayer.equalizer.applyPreset(EqualizerPreset.FLAT)
        audioPlayer.equalizer.setBassBoostStrength(0)
        showMessage("Equalizer reset to Flat")
    }
    fun setAudioQuality(qualityTier: String) = audioPlayer.setAudioQuality(qualityTier)
    fun setDataSavingMode(enabled: Boolean) = audioPlayer.setDataSavingMode(enabled)
    fun retryCurrentPlayback() = audioPlayer.retryCurrentTrack()
    fun setPlaybackSpeed(speed: Float) = audioPlayer.setPlaybackSpeed(speed)
    fun setSleepTimerMinutes(minutes: Int) = audioPlayer.setSleepTimerMinutes(minutes)
    fun setSleepTimerEndOfTrack() = audioPlayer.setSleepTimerEndOfTrack()
    fun cancelSleepTimer() = audioPlayer.cancelSleepTimer()

    fun submitCopyrightClaim(track: VybesTrack, claimantName: String, evidenceDetails: String) {
        val me = myProfile.value ?: return
        viewModelScope.launch {
            musicRepo.submitCopyrightClaim(me, track, claimantName, evidenceDetails)
                .onSuccess { showMessage("Copyright claim submitted to VYBES Trust & Safety") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't submit copyright claim") }
        }
    }

    fun adminModerateTrack(trackId: String, status: String, rightsVerified: Boolean) {
        viewModelScope.launch {
            musicRepo.adminModerateTrack(trackId, status, rightsVerified)
                .onSuccess { showMessage("Track status updated to $status") }
                .onFailure { showMessage(it.localizedMessage ?: "Moderation action failed") }
        }
    }

    fun adminUpdateArtistStatus(artistId: String, verified: Boolean? = null, suspended: Boolean? = null) {
        viewModelScope.launch {
            musicRepo.adminUpdateArtistStatus(artistId, verified = verified, suspended = suspended)
                .onSuccess { showMessage("Artist account updated") }
                .onFailure { showMessage(it.localizedMessage ?: "Artist update failed") }
        }
    }

    fun adminResolveCopyrightClaim(claim: CopyrightClaim, upholdTakedown: Boolean) {
        val currentStrikes = adminAllArtists.value.firstOrNull { it.id == claim.artistId }?.strikesCount ?: 0L
        viewModelScope.launch {
            musicRepo.adminResolveCopyrightClaim(claim, upholdTakedown, currentStrikes)
                .onSuccess {
                    showMessage(if (upholdTakedown) "Claim upheld — track taken down & artist strike recorded" else "Copyright claim dismissed")
                }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't resolve claim") }
        }
    }

    // --- GLOBAL DISTRIBUTION PARTNERS, DDEX INGESTION & CATALOGUE MONITOR ---

    fun adminRegisterDistributionPartner(
        name: String,
        ddexPartyId: String,
        partnerType: String,
        deliveryMethod: String,
        endpointOrHost: String,
        authorizedTerritories: List<String>,
        webhookSecret: String,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            globalCatalogueRepo.registerDistributionPartner(
                name = name,
                ddexPartyId = ddexPartyId,
                partnerType = partnerType,
                deliveryMethod = deliveryMethod,
                endpointOrHost = endpointOrHost,
                authorizedTerritories = authorizedTerritories,
                webhookSecret = webhookSecret
            ).onSuccess {
                showMessage("Distribution partner \"$name\" onboarded!")
                onComplete()
            }.onFailure {
                showMessage(it.localizedMessage ?: "Failed to onboard distribution partner")
            }
        }
    }

    fun adminTogglePartnerActive(partnerId: String, active: Boolean) {
        viewModelScope.launch {
            globalCatalogueRepo.togglePartnerActive(partnerId, active)
                .onSuccess { showMessage(if (active) "Partner activated" else "Partner paused") }
                .onFailure { showMessage(it.localizedMessage ?: "Unable to update partner") }
        }
    }

    fun adminIngestDdexRelease(
        partner: DistributionPartner,
        partnerSecret: String,
        rawDdexXml: String,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            globalCatalogueRepo.ingestDdexReleaseToCloud(
                partner = partner,
                partnerSecret = partnerSecret,
                rawDdexXml = rawDdexXml,
                signatureHeader = "",
                existingTracks = (adminAllTracks.value + catalogTracks.value).distinctBy { it.id },
                existingAlbums = catalogAlbums.value,
                existingArtists = (adminAllArtists.value + catalogArtists.value).distinctBy { it.id }
            ).onSuccess { outcome ->
                val msg = when (outcome.job.status) {
                    "PUBLISHED" -> "DDEX release published (${outcome.publishedTrackIds.size} track(s))"
                    "SCHEDULED" -> "DDEX release scheduled for future date (${outcome.scheduledTrackIds.size} track(s))"
                    "DUPLICATE_MERGED" -> "Duplicate release merged cleanly via CatalogueUpdate"
                    else -> "Ingestion ${outcome.job.status}: ${outcome.job.errorMessage}"
                }
                showMessage(msg)
                onComplete()
            }.onFailure {
                showMessage(it.localizedMessage ?: "DDEX ingestion failed")
            }
        }
    }

    fun adminRunCatalogueMonitorSweep() {
        viewModelScope.launch {
            globalCatalogueRepo.runCloudCatalogueMonitorSweep(
                tracks = (adminAllTracks.value + catalogTracks.value).distinctBy { it.id },
                rights = musicRightsList.value,
                takedowns = takedownRequests.value
            ).onSuccess { report ->
                showMessage(
                    "Monitor sweep complete: ${report.promotedScheduledCount} promoted, " +
                        "${report.expiredDisabledCount} expired, ${report.takedownsExecutedCount} takedowns."
                )
            }.onFailure {
                showMessage(it.localizedMessage ?: "Catalogue monitor sweep failed")
            }
        }
    }

    fun adminExecuteTakedown(request: TakedownRequest) {
        viewModelScope.launch {
            globalCatalogueRepo.executeTakedownNow(request)
                .onSuccess { showMessage("Takedown executed — track disabled immediately") }
                .onFailure { showMessage(it.localizedMessage ?: "Takedown execution failed") }
        }
    }

    fun toggleListeningHistoryPrivacy(enabled: Boolean) {
        viewModelScope.launch {
            repo.updatePrivateSettings(mapOf("collectListeningHistory" to enabled)).onSuccess {
                showMessage(
                    if (enabled) "Listening history personalization enabled"
                    else "Listening history paused for recommendations"
                )
            }
        }
    }

    // --- VOICE & VIDEO CALLING (REAL-TIME WEBRTC / SFU) ---

    fun startCall(conversation: Conversation, callee: UserProfile, callType: String) {
        val mediaType = if (callType.equals("VIDEO", ignoreCase = true)) CallMediaType.VIDEO else CallMediaType.VOICE
        startDirectCall(conversation.id, callee, mediaType)
    }

    private fun pauseMusicForCall() {
        if (audioPlayer.state.value.isPlaying) {
            audioPlayer.togglePlayPause()
        }
    }

    fun startDirectCall(conversationId: String?, callee: UserProfile, mediaType: CallMediaType) {
        if (!appConfig.value.allowMessaging && !isAdmin.value) {
            showMessage("Calling & messaging are temporarily paused by the app owner.")
            return
        }
        pauseMusicForCall()
        callManager.startOneToOneCall(conversationId, callee, mediaType)
    }

    fun startGroupCall(
        conversationId: String?,
        roomTitle: String,
        invitees: List<UserProfile>,
        mediaType: CallMediaType
    ) {
        if (!appConfig.value.allowMessaging && !isAdmin.value) {
            showMessage("Calling & messaging are temporarily paused by the app owner.")
            return
        }
        pauseMusicForCall()
        callManager.startGroupCall(
            conversationId = conversationId,
            roomTitle = roomTitle,
            invitees = invitees,
            callType = mediaType
        )
    }

    fun acceptIncomingCallRoom(room: CallRoom) {
        pauseMusicForCall()
        callManager.acceptIncomingCall(room)
    }

    fun declineIncomingCallRoom(room: CallRoom) {
        callManager.declineIncomingCall(room)
    }

    fun handleCallDeepLink(roomId: String) {
        if (roomId.isBlank()) return
        callManager.handleDeepLinkRoom(roomId, myCallRooms.value)
    }

    fun deleteCallHistoryEntry(entryId: String) {
        viewModelScope.launch {
            callRepo.deleteCallHistoryEntry(entryId)
                .onSuccess { showMessage("Call entry removed") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't delete call record") }
        }
    }

    fun clearAllCallHistory() {
        viewModelScope.launch {
            callRepo.clearAllCallHistory(callHistory.value)
                .onSuccess { showMessage("Call history cleared") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't clear call history") }
        }
    }

    fun saveCallPrivacySettings(settings: CallPrivacySettings) {
        viewModelScope.launch {
            callRepo.saveCallPrivacySettings(settings)
                .onSuccess { showMessage("Call privacy settings saved") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't save call privacy settings") }
        }
    }

    fun adminResolveCallAbuseReport(reportId: String, status: String) {
        viewModelScope.launch {
            callRepo.adminUpdateAbuseReportStatus(reportId, status)
                .onSuccess { showMessage("Call abuse report marked $status") }
                .onFailure { showMessage(it.localizedMessage ?: "Couldn't update abuse report") }
        }
    }

    fun acceptIncomingCall(call: CallSession) {
        _activeCallId.value = call.id
        viewModelScope.launch {
            socialRepo.updateCallSessionStatus(call.id, "ACTIVE", 0L)
        }
    }

    fun declineOrEndCall(call: CallSession, durationSeconds: Long, declined: Boolean = false) {
        val wasRinging = call.status == "RINGING"
        val finalStatus = when {
            declined -> "DECLINED"
            wasRinging && call.callerId == currentUserId -> "MISSED"
            else -> "ENDED"
        }
        if (_activeCallId.value == call.id) {
            _activeCallId.value = null
        }
        viewModelScope.launch {
            socialRepo.updateCallSessionStatus(call.id, finalStatus, durationSeconds)
            val me = myProfile.value ?: return@launch
            val conv = (conversationsState.value as? UiState.Success)?.data
                ?.firstOrNull { it.id == call.conversationId } ?: return@launch
            val icon = if (call.callType == "VIDEO") "📹" else "📞"
            val label = if (call.callType == "VIDEO") "Video call" else "Voice call"
            val summary = when (finalStatus) {
                "DECLINED" -> "$icon $label declined"
                "MISSED" -> "$icon Missed $label"
                else -> {
                    val mins = durationSeconds / 60
                    val secs = durationSeconds % 60
                    "$icon $label • %02d:%02d".format(mins, secs)
                }
            }
            socialRepo.sendDirectMessage(conversation = conv, sender = me, text = summary)
        }
    }

    // --- POST VIEWS & PROFILE VISITS ---

    fun recordPostView(post: VybesPost) {
        if (post.id.isBlank() || seenPostIds.contains(post.id)) return
        seenPostIds.add(post.id)
        viewModelScope.launch {
            repo.incrementPostView(post.id)
        }
    }

    fun recordProfileVisit(targetUserId: String) {
        val me = myProfile.value ?: return
        if (targetUserId.isBlank() || targetUserId == currentUserId) return
        if (visitedProfileIdsThisSession.contains(targetUserId)) return
        visitedProfileIdsThisSession.add(targetUserId)
        viewModelScope.launch {
            repo.recordProfileVisit(targetUserId, me)
        }
    }

    // --- SOCIAL STREAMS & ACTIONS ---

    fun observeComments(postId: String): Flow<List<PostComment>> =
        repo.observeComments(postId).catch { it.unwrapFirestoreError(); emit(emptyList()) }

    fun observeCommunityDiscussions(communityId: String): Flow<List<CommunityDiscussion>> =
        socialRepo.observeCommunityDiscussions(communityId).catch { it.unwrapFirestoreError(); emit(emptyList()) }

    fun observeRoomMessages(roomId: String): Flow<List<RoomMessage>> =
        socialRepo.observeRoomMessages(roomId).catch { it.unwrapFirestoreError(); emit(emptyList()) }

    fun observeDirectMessages(conversationId: String): Flow<List<DirectMessage>> =
        socialRepo.observeMessages(conversationId, currentUserId).catch { it.unwrapFirestoreError(); emit(emptyList()) }

    fun toggleLike(post: VybesPost) {
        val profile = myProfile.value ?: return
        val liked = likedPostIds.value.contains(post.id)
        viewModelScope.launch {
            repo.toggleLikePost(profile, post, liked).onFailure {
                showMessage(it.localizedMessage ?: "Couldn't update like")
            }
        }
    }

    fun toggleBookmark(post: VybesPost) {
        val saved = savedPosts.value.any { it.postId == post.id }
        viewModelScope.launch {
            repo.toggleBookmarkPost(post, saved).onSuccess {
                showMessage(if (saved) "Removed from Saved" else "Saved to your library")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Couldn't update bookmark")
            }
        }
    }

    fun toggleFollow(target: UserProfile) {
        val me = myProfile.value ?: return
        val isFollowing = followingList.value.any { it.targetUserId == target.userId }
        viewModelScope.launch {
            repo.toggleFollow(me, target, isFollowing).onSuccess {
                showMessage(if (isFollowing) "Unfollowed @${target.username}" else "Following @${target.username}")
            }.onFailure {
                showMessage(it.localizedMessage ?: "Couldn't update follow")
            }
        }
    }

    fun blockUser(targetUid: String) {
        val current = privateSettings.value?.blockedUids ?: emptyList()
        val updated = if (current.contains(targetUid)) current - targetUid else (current + targetUid).take(100)
        viewModelScope.launch {
            repo.updatePrivateSettings(mapOf("blockedUids" to updated)).onSuccess {
                showMessage(if (current.contains(targetUid)) "Account unblocked" else "Account blocked")
            }
        }
    }

    fun toggleCloseFriend(targetUid: String) {
        val current = privateSettings.value?.closeFriendUids ?: emptyList()
        val updated = if (current.contains(targetUid)) current - targetUid else (current + targetUid).take(100)
        viewModelScope.launch {
            repo.updatePrivateSettings(mapOf("closeFriendUids" to updated)).onSuccess {
                showMessage(if (current.contains(targetUid)) "Removed from Close Friends" else "Added to Close Friends")
            }
        }
    }
}
