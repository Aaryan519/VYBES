package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.MediaUtils
import com.example.data.VybesMusicRepository
import com.example.data.VybesRepository
import com.example.data.VybesSocialRepository
import com.example.data.model.UiState
import com.example.data.model.VybesTrack
import com.example.ui.auth.AuthManager
import com.example.ui.auth.CompleteProfileSetupScreen
import com.example.ui.auth.VybesAuthAndOnboardingScreen
import com.example.ui.auth.VybesSplashScreen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import com.example.music.ui.AddToPlaylistDialog
import com.example.music.ui.CopyrightClaimDialog
import com.example.music.ui.MusicAdminStudioScreen
import com.example.music.ui.ShareMusicSheetContent
import com.example.music.ui.VybesFullPlayerSheet
import com.example.music.ui.VybesMiniPlayerBar
import com.example.music.ui.VybesMusicScreen
import com.example.ui.components.FloatingBottomNavBar
import com.example.ui.components.VybesTab
import com.example.calling.VybesCallActionBus
import com.example.calling.VybesCallForegroundService
import com.example.calling.VybesCallNotificationHelper
import com.example.ui.calling.VybesActiveCallScreen
import com.example.ui.calling.VybesCallHistoryScreen
import com.example.ui.calling.VybesCallMiniPlayer
import com.example.ui.calling.VybesIncomingCallScreen
import com.example.ui.screens.ActiveCallOverlay
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.CreateContentScreen
import com.example.ui.screens.CreateMode
import com.example.ui.screens.ExploreScreen
import com.example.ui.screens.HomeFeedScreen
import com.example.ui.screens.IncomingCallBanner
import com.example.ui.screens.InstagramIntegrationScreen
import com.example.ui.screens.MessagesScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ReelsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StoryViewerScreen
import com.example.ui.theme.VybesTheme
import com.example.ui.viewmodel.InstagramIntegrationViewModel
import com.example.ui.viewmodel.VybesMainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private sealed interface VybesOverlay {
    data class StoryViewer(val initialStoryId: String) : VybesOverlay
    data object Reels : VybesOverlay
    data class Create(val mode: CreateMode) : VybesOverlay
    data class Messages(val initialConversationId: String? = null) : VybesOverlay
    data object Notifications : VybesOverlay
    data class UserProfile(val userId: String) : VybesOverlay
    data object Settings : VybesOverlay
    data class InstagramIntegration(val initialTab: Int = 0) : VybesOverlay
    data object AdminDashboard : VybesOverlay
    data object CallHistory : VybesOverlay
    data object MusicAdminStudio : VybesOverlay
}

class MainActivity : ComponentActivity() {

    private val pendingCallRoomDeepLink = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingCallIntent(intent)

        setContent {
            VybesRootApp(
                pendingCallRoomDeepLink = pendingCallRoomDeepLink.asStateFlow(),
                onDeepLinkConsumed = { pendingCallRoomDeepLink.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingCallIntent(intent)
    }

    private fun handleIncomingCallIntent(intent: Intent?) {
        val data = intent?.data
        val roomFromUri = if (data?.scheme == "vybes" && data.host == "call") {
            data.lastPathSegment?.trim()?.takeIf { SAFE_CALL_ROOM_ID_REGEX.matches(it) }
        } else null
        val roomFromExtra = intent?.getStringExtra(VybesCallForegroundService.EXTRA_ROOM_ID)
            ?.trim()?.takeIf { SAFE_CALL_ROOM_ID_REGEX.matches(it) }
        val roomId = roomFromUri ?: roomFromExtra ?: return
        // External deep links only navigate/focus an already-authorized room; call-control actions
        // (accept/decline/mute/end) are exclusively handled by the unexported VybesCallActionReceiver.
        pendingCallRoomDeepLink.value = roomId
    }

    companion object {
        internal val SAFE_CALL_ROOM_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    }
}

@Composable
private fun VybesRootApp(
    pendingCallRoomDeepLink: StateFlow<String?>,
    onDeepLinkConsumed: () -> Unit
) {
    var showSplash by remember { mutableStateOf(true) }
    val currentUser by AuthManager.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    if (showSplash) {
        VybesTheme(darkTheme = true) {
            VybesSplashScreen(onFinished = { showSplash = false })
        }
        return
    }

    val uid = currentUser?.uid
    if (uid == null) {
        VybesTheme(darkTheme = true) {
            VybesAuthAndOnboardingScreen(
                onAuthSuccess = { /* AuthStateListener drives navigation automatically */ }
            )
        }
    } else {
        // Scope ViewModel & state strictly to the signed-in user ID so account switching never leaks state
        key(uid) {
            val appContext = LocalContext.current.applicationContext
            val viewModel: VybesMainViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        VybesMainViewModel(
                            appContext = appContext,
                            repo = VybesRepository(appContext),
                            socialRepo = VybesSocialRepository(appContext),
                            musicRepo = VybesMusicRepository(appContext),
                            currentUserId = uid
                        )
                    }
                }
            )
            val igViewModel: InstagramIntegrationViewModel = viewModel(
                key = "ig_$uid",
                factory = viewModelFactory {
                    initializer {
                        InstagramIntegrationViewModel(
                            appContext = appContext,
                            currentUserId = uid
                        )
                    }
                }
            )
            VybesAuthenticatedApp(
                viewModel = viewModel,
                igViewModel = igViewModel,
                pendingCallRoomDeepLink = pendingCallRoomDeepLink,
                onDeepLinkConsumed = onDeepLinkConsumed
            )
        }
    }
}

@Composable
private fun VybesAuthenticatedApp(
    viewModel: VybesMainViewModel,
    igViewModel: InstagramIntegrationViewModel,
    pendingCallRoomDeepLink: StateFlow<String?>,
    onDeepLinkConsumed: () -> Unit
) {
    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val scope = rememberCoroutineScope()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val storiesState by viewModel.storiesState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val isAppOwner by viewModel.isAppOwner.collectAsStateWithLifecycle()
    val likedSongs by viewModel.likedSongs.collectAsStateWithLifecycle()
    val myPlaylists by viewModel.myPlaylists.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val callSessions by viewModel.callSessions.collectAsStateWithLifecycle()
    val activeCallId by viewModel.activeCallId.collectAsStateWithLifecycle()
    val callingState by viewModel.callingUiState.collectAsStateWithLifecycle()
    val deepLinkRoomId by pendingCallRoomDeepLink.collectAsStateWithLifecycle()
    val allProfiles = remember(profilesState) {
        (profilesState as? UiState.Success)?.data ?: emptyList()
    }

    LaunchedEffect(deepLinkRoomId) {
        val roomId = deepLinkRoomId ?: return@LaunchedEffect
        viewModel.handleCallDeepLink(roomId)
        onDeepLinkConsumed()
    }

    val likedTrackKeys = remember(likedSongs) {
        buildSet {
            likedSongs.forEach {
                add(it.trackId)
                add("${it.title.lowercase()}|${it.artist.lowercase()}")
            }
        }
    }
    var showFullMusicPlayer by remember { mutableStateOf(false) }
    var addToPlaylistTarget by remember { mutableStateOf<VybesTrack?>(null) }
    var copyrightClaimTarget by remember { mutableStateOf<VybesTrack?>(null) }

    val activeCall = remember(callSessions, activeCallId) {
        activeCallId?.let { cid -> callSessions.firstOrNull { it.id == cid } }
    }
    val incomingCall = remember(callSessions, activeCallId, viewModel.currentUserId) {
        callSessions.firstOrNull {
            it.status == "RINGING" &&
                it.calleeId == viewModel.currentUserId &&
                it.id != activeCallId
        }
    }

    val darkTheme = (privateSettings?.themeMode ?: "DARK") != "LIGHT"
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearMessage()
    }

    var selectedTab by remember { mutableStateOf(VybesTab.HOME) }
    val overlayStack = remember { mutableStateListOf<VybesOverlay>() }

    fun pushOverlay(overlay: VybesOverlay) {
        overlayStack.add(overlay)
    }

    fun popOverlay() {
        if (overlayStack.isNotEmpty()) {
            overlayStack.removeAt(overlayStack.lastIndex)
        }
    }

    VybesTheme(darkTheme = darkTheme) {
        // 1. Suspended account enforcement (App Owner is immune)
        if (myProfile?.suspended == true && !isAppOwner) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text("Account Suspended", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Your VYBES account has been suspended by the moderation team. Contact the app owner if you believe this is a mistake.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = {
                            AuthManager.signOut(
                                credentialManager = credentialManager,
                                scope = scope,
                                onBeforeSignOut = { viewModel.audioPlayer.stopAndClear() }
                            )
                        }
                    ) {
                        Text("Sign Out")
                    }
                }
            }
            return@VybesTheme
        }

        // 2. Maintenance Mode enforcement (App Owner & Team bypass automatically)
        if (appConfig.maintenanceMode && !isAdmin) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Rounded.Construction, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text("VYBES Maintenance", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        appConfig.maintenanceMessage.ifBlank { "VYBES is currently undergoing scheduled maintenance. Please check back shortly." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = {
                            AuthManager.signOut(
                                credentialManager = credentialManager,
                                scope = scope,
                                onBeforeSignOut = { viewModel.audioPlayer.stopAndClear() }
                            )
                        }
                    ) {
                        Text("Sign Out")
                    }
                }
            }
            return@VybesTheme
        }

        val priv = privateSettings
        val activeProfile = myProfile
        val needsProfileSetup = priv != null &&
            activeProfile != null && (
                !priv.onboardingCompleted ||
                priv.dateOfBirth.isBlank() ||
                priv.gender.isBlank()
            )

        if (needsProfileSetup && priv != null && activeProfile != null) {
            CompleteProfileSetupScreen(
                initialProfile = activeProfile,
                initialDob = priv.dateOfBirth,
                initialGender = priv.gender,
                onCheckUsernameAvailable = { candidate ->
                    viewModel.repo.isUsernameAvailable(candidate, viewModel.currentUserId)
                },
                onSave = { username, displayName, bio, dob, gender, avatarUrl, genres ->
                    val current = myProfile ?: activeProfile
                    scope.launch {
                        val profileRes = viewModel.repo.updateProfile(
                            username = username,
                            displayName = displayName,
                            bio = bio,
                            website = current.website,
                            avatarUrl = avatarUrl,
                            coverUrl = null,
                            favoriteGenres = genres,
                            accountPrivate = current.accountPrivate,
                            listeningVisibility = current.listeningVisibility,
                            onlineVisible = current.onlineVisible
                        )
                        if (profileRes.isSuccess) {
                            viewModel.repo.updatePrivateSettings(
                                mapOf(
                                    "dateOfBirth" to dob.trim().take(32),
                                    "gender" to gender.trim().take(40),
                                    "onboardingCompleted" to true
                                )
                            ).onSuccess {
                                viewModel.showMessage("Welcome to VYBES, @$username!")
                            }
                        } else {
                            viewModel.showMessage(profileRes.exceptionOrNull()?.localizedMessage ?: "Couldn't save profile")
                        }
                    }
                }
            )
            return@VybesTheme
        }

        val activeOverlay = overlayStack.lastOrNull()

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                val fullCallVisible = activeCall != null || (callingState.activeRoom != null && !callingState.isMinimized)
                if (activeOverlay == null && !fullCallVisible) {
                    Column {
                        VybesMiniPlayerSlot(
                            viewModel = viewModel,
                            likedTrackKeys = likedTrackKeys,
                            onExpand = { showFullMusicPlayer = true }
                        )
                        FloatingBottomNavBar(
                            selectedTab = selectedTab,
                            onTabSelected = { tab -> selectedTab = tab },
                            onCreateClick = { pushOverlay(VybesOverlay.Create(CreateMode.POST)) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = innerPadding.calculateBottomPadding())
                ) {
                    Crossfade(targetState = selectedTab, label = "main_tabs") { tab ->
                    when (tab) {
                        VybesTab.HOME -> HomeFeedScreen(
                            viewModel = viewModel,
                            onOpenSearch = { selectedTab = VybesTab.EXPLORE },
                            onOpenNotifications = { pushOverlay(VybesOverlay.Notifications) },
                            onOpenMessages = { pushOverlay(VybesOverlay.Messages()) },
                            onOpenReels = { pushOverlay(VybesOverlay.Reels) },
                            onOpenStory = { story -> pushOverlay(VybesOverlay.StoryViewer(story.id)) },
                            onAddStoryClick = { pushOverlay(VybesOverlay.Create(CreateMode.STORY)) },
                            onCreatePostClick = { pushOverlay(VybesOverlay.Create(CreateMode.POST)) },
                            onOpenUserProfile = { targetUid ->
                                if (targetUid == viewModel.currentUserId) {
                                    selectedTab = VybesTab.PROFILE
                                } else {
                                    pushOverlay(VybesOverlay.UserProfile(targetUid))
                                }
                            },
                            onOpenAdminDashboard = { pushOverlay(VybesOverlay.AdminDashboard) }
                        )

                        VybesTab.EXPLORE -> ExploreScreen(
                            viewModel = viewModel,
                            onOpenProfile = { targetUid ->
                                if (targetUid == viewModel.currentUserId) {
                                    selectedTab = VybesTab.PROFILE
                                } else {
                                    pushOverlay(VybesOverlay.UserProfile(targetUid))
                                }
                            },
                            onOpenReels = { pushOverlay(VybesOverlay.Reels) },
                            onOpenMusicHub = { selectedTab = VybesTab.MUSIC }
                        )

                        VybesTab.CREATE -> {
                            // Handled via Create overlay; fallback displays Home
                            HomeFeedScreen(
                                viewModel = viewModel,
                                onOpenSearch = { selectedTab = VybesTab.EXPLORE },
                                onOpenNotifications = { pushOverlay(VybesOverlay.Notifications) },
                                onOpenMessages = { pushOverlay(VybesOverlay.Messages()) },
                                onOpenReels = { pushOverlay(VybesOverlay.Reels) },
                                onOpenStory = { story -> pushOverlay(VybesOverlay.StoryViewer(story.id)) },
                                onAddStoryClick = { pushOverlay(VybesOverlay.Create(CreateMode.STORY)) },
                                onCreatePostClick = { pushOverlay(VybesOverlay.Create(CreateMode.POST)) },
                                onOpenUserProfile = { targetUid -> pushOverlay(VybesOverlay.UserProfile(targetUid)) },
                                onOpenAdminDashboard = { pushOverlay(VybesOverlay.AdminDashboard) }
                            )
                        }

                        VybesTab.MUSIC -> VybesMusicTabSlot(
                            viewModel = viewModel,
                            isAdminOrOwner = isAdmin || isAppOwner,
                            onOpenAdminStudio = {
                                if (isAdmin || isAppOwner) {
                                    viewModel.ensureAdminStreamsStarted()
                                    pushOverlay(VybesOverlay.MusicAdminStudio)
                                }
                            }
                        )

                        VybesTab.PROFILE -> ProfileScreen(
                            viewModel = viewModel,
                            targetUserId = null,
                            onBack = null,
                            onOpenSettings = { pushOverlay(VybesOverlay.Settings) },
                            onOpenConversation = { convId -> pushOverlay(VybesOverlay.Messages(convId)) },
                            onOpenCreate = { mode -> pushOverlay(VybesOverlay.Create(mode)) },
                            onOpenMusicHub = { selectedTab = VybesTab.MUSIC },
                            onOpenUserProfile = { targetUid ->
                                if (targetUid == viewModel.currentUserId) {
                                    selectedTab = VybesTab.PROFILE
                                } else {
                                    pushOverlay(VybesOverlay.UserProfile(targetUid))
                                }
                            },
                            onOpenAdminDashboard = { pushOverlay(VybesOverlay.AdminDashboard) },
                            onOpenInstagramImport = { pushOverlay(VybesOverlay.InstagramIntegration()) }
                        )
                    }
                }
                }

                // Secondary / full-screen overlays with opaque surface and touch barrier
                if (activeOverlay != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            ),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        when (activeOverlay) {

                    is VybesOverlay.StoryViewer -> {
                        val stories = (storiesState as? UiState.Success)?.data ?: emptyList()
                        StoryViewerScreen(
                            stories = stories,
                            initialStoryId = activeOverlay.initialStoryId,
                            viewModel = viewModel,
                            onClose = { popOverlay() }
                        )
                    }

                    VybesOverlay.Reels -> ReelsScreen(
                        viewModel = viewModel,
                        onBack = { popOverlay() },
                        onCreateReel = { pushOverlay(VybesOverlay.Create(CreateMode.REEL)) },
                        onOpenProfile = { targetUid ->
                            if (targetUid == viewModel.currentUserId) {
                                overlayStack.clear()
                                selectedTab = VybesTab.PROFILE
                            } else {
                                pushOverlay(VybesOverlay.UserProfile(targetUid))
                            }
                        }
                    )

                    is VybesOverlay.Create -> CreateContentScreen(
                        viewModel = viewModel,
                        initialMode = activeOverlay.mode,
                        onClose = { popOverlay() }
                    )

                    is VybesOverlay.Messages -> {
                        val archivedCount by igViewModel.importedConversations.collectAsStateWithLifecycle()
                        MessagesScreen(
                            viewModel = viewModel,
                            initialConversationId = activeOverlay.initialConversationId,
                            importedInstagramArchiveCount = archivedCount.size,
                            onOpenInstagramArchive = { pushOverlay(VybesOverlay.InstagramIntegration(initialTab = 2)) },
                            onOpenCallHistory = { pushOverlay(VybesOverlay.CallHistory) },
                            onBack = { popOverlay() }
                        )
                    }

                    VybesOverlay.Notifications -> NotificationsScreen(
                        viewModel = viewModel,
                        onBack = { popOverlay() },
                        onOpenProfile = { targetUid ->
                            if (targetUid == viewModel.currentUserId) {
                                overlayStack.clear()
                                selectedTab = VybesTab.PROFILE
                            } else {
                                pushOverlay(VybesOverlay.UserProfile(targetUid))
                            }
                        },
                        onOpenCallRoom = { roomId ->
                            viewModel.handleCallDeepLink(roomId)
                        }
                    )

                    is VybesOverlay.UserProfile -> ProfileScreen(
                        viewModel = viewModel,
                        targetUserId = activeOverlay.userId,
                        onBack = { popOverlay() },
                        onOpenSettings = { pushOverlay(VybesOverlay.Settings) },
                        onOpenConversation = { convId -> pushOverlay(VybesOverlay.Messages(convId)) },
                        onOpenCreate = { mode -> pushOverlay(VybesOverlay.Create(mode)) },
                        onOpenMusicHub = {
                            overlayStack.clear()
                            selectedTab = VybesTab.MUSIC
                        },
                        onOpenUserProfile = { targetUid ->
                            if (targetUid == viewModel.currentUserId) {
                                overlayStack.clear()
                                selectedTab = VybesTab.PROFILE
                            } else if (targetUid != activeOverlay.userId) {
                                pushOverlay(VybesOverlay.UserProfile(targetUid))
                            }
                        },
                        onOpenInstagramImport = { pushOverlay(VybesOverlay.InstagramIntegration()) }
                    )

                    VybesOverlay.Settings -> SettingsScreen(
                        viewModel = viewModel,
                        onBack = { popOverlay() },
                        onOpenAdminDashboard = { pushOverlay(VybesOverlay.AdminDashboard) },
                        onOpenMusicHub = {
                            overlayStack.clear()
                            selectedTab = VybesTab.MUSIC
                        },
                        onOpenInstagramIntegration = { pushOverlay(VybesOverlay.InstagramIntegration()) },
                        onOpenCallHistory = { pushOverlay(VybesOverlay.CallHistory) }
                    )

                    is VybesOverlay.InstagramIntegration -> InstagramIntegrationScreen(
                        vybesViewModel = viewModel,
                        igViewModel = igViewModel,
                        initialTab = activeOverlay.initialTab,
                        onBack = { popOverlay() }
                    )

                    VybesOverlay.AdminDashboard -> AdminDashboardScreen(
                        viewModel = viewModel,
                        onBack = { popOverlay() }
                    )

                    VybesOverlay.CallHistory -> VybesCallHistoryScreen(
                        viewModel = viewModel,
                        onBack = { popOverlay() }
                    )

                    VybesOverlay.MusicAdminStudio -> MusicAdminStudioOverlaySlot(
                        viewModel = viewModel,
                        isAuthorizedAdmin = isAdmin || isAppOwner,
                        onBack = { popOverlay() }
                    )
                        }
                    }
                }

                // Advanced Real-Time WebRTC Incoming Call Screen (1:1 & Group)
                if (callingState.incomingRoom != null && callingState.activeRoom == null) {
                    val incomingRoom = callingState.incomingRoom!!
                    VybesIncomingCallScreen(
                        room = incomingRoom,
                        onAccept = { viewModel.acceptIncomingCallRoom(incomingRoom) },
                        onDecline = { viewModel.declineIncomingCallRoom(incomingRoom) }
                    )
                }

                // Floating Persistent Call Mini-Player while navigating VYBES
                if (callingState.activeRoom != null && callingState.isMinimized) {
                    VybesCallMiniPlayer(
                        state = callingState,
                        onRestore = { viewModel.callManager.setMinimized(false) },
                        onToggleMute = { viewModel.callManager.toggleMute() },
                        onEndCall = { viewModel.callManager.leaveOrEndCurrentCall() },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                // Full-Screen Active Real-Time WebRTC Voice / Video / Group Call
                if (callingState.activeRoom != null && !callingState.isMinimized) {
                    VybesActiveCallScreen(
                        callManager = viewModel.callManager,
                        allProfiles = allProfiles,
                        currentUserId = viewModel.currentUserId
                    )
                }

                // Legacy 1:1 call session fallback (backward compatibility)
                if (callingState.activeRoom == null && callingState.incomingRoom == null) {
                    if (incomingCall != null && activeCall == null) {
                        IncomingCallBanner(
                            call = incomingCall,
                            onAccept = { viewModel.acceptIncomingCall(incomingCall) },
                            onDecline = { viewModel.declineOrEndCall(incomingCall, 0L, declined = true) },
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                    if (activeCall != null) {
                        ActiveCallOverlay(
                            call = activeCall,
                            currentUserId = viewModel.currentUserId,
                            onEndCall = { seconds ->
                                viewModel.declineOrEndCall(activeCall, seconds, declined = false)
                            }
                        )
                    }
                }

                // Expandable Full-Screen VYBES MUSIC Player Sheet (isolated from root recompositions)
                if (showFullMusicPlayer) {
                    VybesFullMusicPlayerSlot(
                        viewModel = viewModel,
                        likedTrackKeys = likedTrackKeys,
                        onDismiss = { showFullMusicPlayer = false },
                        onAddToPlaylist = { t -> addToPlaylistTarget = t },
                        onReportCopyright = { t -> copyrightClaimTarget = t },
                        onOpenArtistLyricsPortal = {
                            showFullMusicPlayer = false
                            overlayStack.clear()
                            selectedTab = VybesTab.MUSIC
                            viewModel.showMessage("Open Artist Studio in VYBES MUSIC to submit or tap-to-sync lyrics")
                        }
                    )
                }

                addToPlaylistTarget?.let { track ->
                    AddToPlaylistDialog(
                        track = track,
                        playlists = myPlaylists,
                        onSelectPlaylist = { pl -> viewModel.addTrackToPlaylist(pl, track) },
                        onCreateNewPlaylist = { title ->
                            viewModel.createVybesPlaylist(
                                title = title,
                                description = "Curated on VYBES MUSIC",
                                genre = track.genre,
                                coverUrl = track.artworkUrl,
                                visibility = "PUBLIC",
                                collaborative = false,
                                tracks = listOf("${track.title} — ${track.artistName}")
                            )
                        },
                        onDismiss = { addToPlaylistTarget = null }
                    )
                }

                copyrightClaimTarget?.let { track ->
                    CopyrightClaimDialog(
                        track = track,
                        onSubmit = { claimant, details -> viewModel.submitCopyrightClaim(track, claimant, details) },
                        onDismiss = { copyrightClaimTarget = null }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VybesMusicTabSlot(
    viewModel: VybesMainViewModel,
    isAdminOrOwner: Boolean,
    onOpenAdminStudio: () -> Unit
) {
    val context = LocalContext.current
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val discoveryBundle by viewModel.discoveryBundle.collectAsStateWithLifecycle()
    val allCatalogTracks by viewModel.catalogTracks.collectAsStateWithLifecycle()
    val allArtists by viewModel.catalogArtists.collectAsStateWithLifecycle()
    val allAlbums by viewModel.catalogAlbums.collectAsStateWithLifecycle()
    val likedSongs by viewModel.likedSongs.collectAsStateWithLifecycle()
    val savedAlbums by viewModel.savedAlbums.collectAsStateWithLifecycle()
    val followedArtists by viewModel.followedArtists.collectAsStateWithLifecycle()
    val myPlaylists by viewModel.myPlaylists.collectAsStateWithLifecycle()
    val playlistsUiState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val conversationsUiState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val listeningHistory by viewModel.musicHistory.collectAsStateWithLifecycle()
    val friendsActivity by viewModel.musicActivities.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val searchQuery by viewModel.musicSearchQuery.collectAsStateWithLifecycle()
    val searchSnapshot by viewModel.unifiedSearchSnapshot.collectAsStateWithLifecycle()
    val searchLoading by viewModel.isSearchingMusic.collectAsStateWithLifecycle()
    val hasMoreSearch by viewModel.hasMoreSearchResults.collectAsStateWithLifecycle()
    val isRefreshingCatalog by viewModel.isLoadingGlobalCatalog.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val providerDescriptors by viewModel.providerHealthReports.collectAsStateWithLifecycle()
    val providersRefreshing by viewModel.isCheckingProviders.collectAsStateWithLifecycle()
    val downloadsMap by viewModel.downloadsMap.collectAsStateWithLifecycle()
    val downloadSettings by viewModel.downloadSettings.collectAsStateWithLifecycle()
    val storageSummary by viewModel.offlineStorageSummary.collectAsStateWithLifecycle()
    val featuredPlaylists by viewModel.featuredPlaylists.collectAsStateWithLifecycle()
    val radioStations by viewModel.radioStations.collectAsStateWithLifecycle()
    val podcastShows by viewModel.podcastShows.collectAsStateWithLifecycle()
    val saavnHomeBundle by viewModel.saavnHomeBundle.collectAsStateWithLifecycle()
    val activeArtistDiscography by viewModel.activeArtistDiscography.collectAsStateWithLifecycle()
    val artistPaginationLoading by viewModel.artistPaginationLoading.collectAsStateWithLifecycle()
    val activePodcastDetails by viewModel.activePodcastDetails.collectAsStateWithLifecycle()
    val podcastDetailsLoading by viewModel.podcastDetailsLoading.collectAsStateWithLifecycle()
    val authorizedMatchBusy by viewModel.authorizedMatchBusy.collectAsStateWithLifecycle()
    var shareTargetTrack by remember { mutableStateOf<VybesTrack?>(null) }

    val publicPlaylists = remember(playlistsUiState) {
        (playlistsUiState as? UiState.Success)?.data ?: emptyList()
    }
    val conversations = remember(conversationsUiState) {
        (conversationsUiState as? UiState.Success)?.data ?: emptyList()
    }
    val suggestions = remember(searchQuery, allCatalogTracks, allArtists, recentSearches) {
        viewModel.suggestMusicSearchQueries(searchQuery)
    }

    VybesMusicScreen(
        currentUserId = viewModel.currentUserId,
        isAdminOrOwner = isAdminOrOwner,
        playerState = playerState,
        discoveryBundle = discoveryBundle,
        allCatalogTracks = allCatalogTracks,
        allArtists = allArtists,
        allAlbums = allAlbums,
        likedSongs = likedSongs,
        savedAlbums = savedAlbums,
        followedArtists = followedArtists,
        myPlaylists = myPlaylists,
        publicPlaylists = publicPlaylists,
        listeningHistory = listeningHistory,
        friendsActivity = friendsActivity,
        activityVisibility = myProfile?.listeningVisibility ?: "PUBLIC",
        searchQuery = searchQuery,
        searchSnapshot = searchSnapshot,
        searchLoading = searchLoading,
        recentSearches = recentSearches,
        searchSuggestions = suggestions,
        providerDescriptors = providerDescriptors,
        providersRefreshing = providersRefreshing,
        downloadsMap = downloadsMap,
        downloadSettings = downloadSettings,
        storageSummary = storageSummary,
        onSearchQueryChange = viewModel::setMusicSearchQuery,
        onExecuteSearch = viewModel::executeUnifiedMusicSearch,
        onClearRecentSearches = viewModel::clearRecentSearches,
        onRefreshDiscovery = { viewModel.refreshGlobalMusicCatalog(forceRefresh = true) },
        onRefreshProviders = viewModel::refreshProviderHealth,
        onPlayTrack = viewModel::playTrackInVybes,
        onShufflePlay = { list -> viewModel.playQueueInVybes(list, startIndex = 0, shuffled = true) },
        onPlayNext = viewModel::playNextTrack,
        onAddToQueue = viewModel::addTrackToQueue,
        onToggleLike = viewModel::toggleLikeSong,
        onToggleFollowArtist = viewModel::toggleFollowArtist,
        onToggleSaveAlbum = viewModel::toggleSaveAlbum,
        onStartDownload = viewModel::downloadTrackForOffline,
        onPauseDownload = viewModel::pauseOfflineDownload,
        onResumeDownload = viewModel::resumeOfflineDownload,
        onCancelDownload = viewModel::cancelOrDeleteOfflineDownload,
        onVerifyDownload = viewModel::verifyOfflineTrackIntegrity,
        onClearAllDownloads = viewModel::clearAllOfflineDownloads,
        onUpdateDownloadSettings = viewModel::updateDownloadSettings,
        onCreatePlaylist = { title, desc, genre, isPublic, collab ->
            viewModel.createVybesPlaylist(
                title = title,
                description = desc,
                genre = genre,
                visibility = if (isPublic) "PUBLIC" else "PRIVATE",
                collaborative = collab
            )
        },
        onUpdatePlaylist = { id, title, desc, genre, isPublic, collab ->
            viewModel.updateVybesPlaylist(
                playlistId = id,
                title = title,
                description = desc,
                genre = genre,
                visibility = if (isPublic) "PUBLIC" else "PRIVATE",
                collaborative = collab
            )
        },
        onDeletePlaylist = viewModel::deleteVybesPlaylist,
        onAddTrackToPlaylist = viewModel::addTrackToPlaylistById,
        onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
        onReorderPlaylistTracks = viewModel::reorderPlaylistTracks,
        onShareTrack = { t -> shareTargetTrack = t },
        onShareAlbum = { a -> viewModel.shareAlbumToVybes(context, a) },
        onSharePlaylist = { p -> viewModel.sharePlaylistToVybes(context, p) },
        onSetActivityVisibility = viewModel::updateListeningPrivacy,
        onOpenAdminStudio = onOpenAdminStudio,
        userDisplayName = myProfile?.displayName?.ifBlank { myProfile?.username.orEmpty() }.orEmpty(),
        isRefreshingDiscovery = isRefreshingCatalog,
        hasMoreSearchResults = hasMoreSearch,
        onLoadMoreSearch = viewModel::loadMoreMusicSearch,
        onClearListeningHistory = viewModel::clearListeningHistory,
        onResumeCurrentTrack = { viewModel.audioPlayer.togglePlayPause() },
        featuredPlaylists = featuredPlaylists,
        radioStations = radioStations,
        podcastShows = podcastShows,
        onPlayRadioStation = viewModel::playRadioStation,
        onInspectArtist = viewModel::hydrateRemoteArtist,
        onInspectAlbum = viewModel::hydrateRemoteAlbum,
        onInspectPlaylist = viewModel::hydrateRemotePlaylist,
        saavnHomeBundle = saavnHomeBundle,
        activeArtistDiscography = activeArtistDiscography,
        artistPaginationLoading = artistPaginationLoading,
        activePodcastDetails = activePodcastDetails,
        podcastDetailsLoading = podcastDetailsLoading,
        authorizedMatchBusy = authorizedMatchBusy,
        onCreateRadioStation = viewModel::createAndPlayRadioStation,
        onInspectPodcast = viewModel::inspectPodcastShow,
        onDismissPodcastDetails = viewModel::clearPodcastDetails,
        onLoadMoreArtistSongs = viewModel::loadMoreArtistSongs,
        onLoadMoreArtistAlbums = viewModel::loadMoreArtistAlbums,
        onFindAndPlayAuthorizedMatch = viewModel::findAndPlayAuthorizedMatch,
        onFetchLyricsPreview = viewModel::fetchTrackLyricsPreview,
        onCreatePlaylistWithCover = { title, desc, genre, coverUrl, isPublic, collab ->
            viewModel.createVybesPlaylist(
                title = title,
                description = desc,
                genre = genre,
                coverUrl = coverUrl,
                visibility = if (isPublic) "PUBLIC" else "PRIVATE",
                collaborative = collab
            )
        },
        onUpdatePlaylistWithCover = { id, title, desc, genre, coverUrl, isPublic, collab ->
            viewModel.updateVybesPlaylist(
                playlistId = id,
                title = title,
                description = desc,
                coverUrl = coverUrl,
                genre = genre,
                visibility = if (isPublic) "PUBLIC" else "PRIVATE",
                collaborative = collab
            )
        }
    )

    shareTargetTrack?.let { tr ->
        ModalBottomSheet(
            onDismissRequest = { shareTargetTrack = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ShareMusicSheetContent(
                track = tr,
                conversations = conversations,
                onShareToFeedPost = viewModel::shareTrackToVybesPost,
                onSendToConversation = viewModel::shareTrackToConversation,
                onSystemShare = { track -> viewModel.shareTrackToVybes(context, track) },
                onDismiss = { shareTargetTrack = null }
            )
        }
    }
}

@Composable
private fun MusicAdminStudioOverlaySlot(
    viewModel: VybesMainViewModel,
    isAuthorizedAdmin: Boolean,
    onBack: () -> Unit
) {
    val adminTracks by viewModel.adminAllTracks.collectAsStateWithLifecycle()
    val catalogTracks by viewModel.catalogTracks.collectAsStateWithLifecycle()
    val albums by viewModel.catalogAlbums.collectAsStateWithLifecycle()
    val genres by viewModel.musicGenres.collectAsStateWithLifecycle()
    val jobs by viewModel.audioProcessingJobs.collectAsStateWithLifecycle()
    val logs by viewModel.musicAuditLogs.collectAsStateWithLifecycle()
    val userMusicRole by viewModel.userMusicRole.collectAsStateWithLifecycle()
    val teamMembers by viewModel.teamMembers.collectAsStateWithLifecycle()
    val providerDescriptors by viewModel.providerHealthReports.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    val mergedTracks = remember(adminTracks, catalogTracks) {
        (adminTracks + catalogTracks).distinctBy { it.id }
    }

    MusicAdminStudioScreen(
        isAuthorizedAdmin = isAuthorizedAdmin,
        tracks = mergedTracks,
        albums = albums,
        genres = genres,
        processingJobs = jobs,
        auditLogs = logs,
        onBack = onBack,
        onUploadTrack = viewModel::adminUploadMusicTrack,
        onUpdateTrackMetadata = viewModel::adminUpdateTrackMetadata,
        onPublishToggle = viewModel::adminSetTrackPublished,
        onDeleteTrack = { id -> viewModel.adminDeleteTrack(id) },
        onSaveLyrics = viewModel::adminSaveOfficialLyrics,
        onCreateAlbum = viewModel::adminCreateAlbumQuick,
        onSaveGenre = { name, desc -> viewModel.adminSaveMusicGenre(name, desc) },
        userMusicRole = userMusicRole,
        teamMembers = teamMembers,
        providerDescriptors = providerDescriptors,
        playbackTelemetry = playerState.telemetry,
        onAssignMusicRole = viewModel::assignMusicTeamRole,
        onRemoveMusicTeamMember = viewModel::removeMusicTeamMember,
        onRefreshProviders = viewModel::refreshProviderHealth
    )
}

@Composable
private fun VybesMiniPlayerSlot(
    viewModel: VybesMainViewModel,
    likedTrackKeys: Set<String>,
    onExpand: () -> Unit
) {
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val curTrack = playerState.currentTrack ?: return
    val safeKey = curTrack.id.ifBlank { "${curTrack.title}_${curTrack.artistName}" }
        .replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96)
    val isLiked = likedTrackKeys.contains(safeKey) ||
        likedTrackKeys.contains("${curTrack.title.lowercase()}|${curTrack.artistName.lowercase()}")
    VybesMiniPlayerBar(
        playerState = playerState,
        isLiked = isLiked,
        onExpand = onExpand,
        onTogglePlayPause = { viewModel.audioPlayer.togglePlayPause() },
        onSkipNext = { viewModel.audioPlayer.skipNext() },
        onToggleLike = { viewModel.toggleLikeSong(curTrack) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VybesFullMusicPlayerSlot(
    viewModel: VybesMainViewModel,
    likedTrackKeys: Set<String>,
    onDismiss: () -> Unit,
    onAddToPlaylist: (VybesTrack) -> Unit,
    onReportCopyright: (VybesTrack) -> Unit,
    onOpenArtistLyricsPortal: () -> Unit
) {
    val context = LocalContext.current
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val curTrack = playerState.currentTrack ?: return
    val equalizerState by viewModel.equalizerState.collectAsStateWithLifecycle()
    val activeLyrics by viewModel.activeLyrics.collectAsStateWithLifecycle()
    val lyricsLoading by viewModel.lyricsLoading.collectAsStateWithLifecycle()
    val lyricsSearchResults by viewModel.lyricsSearchResults.collectAsStateWithLifecycle()
    val downloadsMap by viewModel.downloadsMap.collectAsStateWithLifecycle()
    val conversationsUiState by viewModel.conversationsState.collectAsStateWithLifecycle()
    var shareTargetTrack by remember { mutableStateOf<VybesTrack?>(null) }

    val conversations = remember(conversationsUiState) {
        (conversationsUiState as? UiState.Success)?.data ?: emptyList()
    }

    val safeKey = curTrack.id.ifBlank { "${curTrack.title}_${curTrack.artistName}" }
        .replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(96)
    val isCurLiked = likedTrackKeys.contains(safeKey) ||
        likedTrackKeys.contains("${curTrack.title.lowercase()}|${curTrack.artistName.lowercase()}")

    VybesFullPlayerSheet(
        playerState = playerState,
        equalizerState = equalizerState,
        lyrics = activeLyrics,
        lyricsLoading = lyricsLoading,
        lyricsSearchResults = lyricsSearchResults,
        isLiked = isCurLiked,
        downloadState = downloadsMap[curTrack.id],
        onDismiss = onDismiss,
        onTogglePlayPause = { viewModel.audioPlayer.togglePlayPause() },
        onSkipNext = { viewModel.audioPlayer.skipNext() },
        onSkipPrevious = { viewModel.audioPlayer.skipPrevious() },
        onSeekTo = { ms -> viewModel.audioPlayer.seekTo(ms) },
        onSetVolume = { vol -> viewModel.audioPlayer.setVolume(vol) },
        onToggleShuffle = { viewModel.audioPlayer.toggleShuffle() },
        onCycleRepeat = { viewModel.audioPlayer.cycleRepeatMode() },
        onSetAutoplay = { enabled -> viewModel.audioPlayer.setAutoplayEnabled(enabled) },
        onToggleLike = { viewModel.toggleLikeSong(curTrack) },
        onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
        onSetQuality = viewModel::setAudioQuality,
        onSetSleepTimerMinutes = viewModel::setSleepTimerMinutes,
        onSetSleepTimerEndOfTrack = viewModel::setSleepTimerEndOfTrack,
        onCancelSleepTimer = viewModel::cancelSleepTimer,
        onMoveQueueItem = { from, to -> viewModel.audioPlayer.moveQueueItem(from, to) },
        onRemoveQueueItem = { idx -> viewModel.audioPlayer.removeFromQueue(idx) },
        onClearUpNext = { viewModel.audioPlayer.clearUpNextQueue() },
        onPlayQueueIndex = { track -> viewModel.playTrackInVybes(track, playerState.queue) },
        onEqEnabledChange = viewModel::setEqualizerEnabled,
        onEqPresetSelected = viewModel::applyEqualizerPreset,
        onEqBandChange = viewModel::setEqualizerBand,
        onEqBassBoostChange = viewModel::setBassBoost,
        onDownloadTrack = viewModel::downloadTrackForOffline,
        onAddToPlaylist = onAddToPlaylist,
        onShareTrack = { t -> shareTargetTrack = t },
        onShareQueue = { q -> viewModel.shareQueueToVybes(context, q) },
        onRefreshLyrics = viewModel::refreshActiveLyrics,
        onSearchLyrics = viewModel::searchLyricsRemote,
        onSelectLyricsCandidate = viewModel::selectLyricsCandidate,
        onSaveQueueAsPlaylist = viewModel::saveQueueAsPlaylist,
        onSetDataSavingMode = viewModel::setDataSavingMode,
        onResetEqualizer = viewModel::resetEqualizer,
        onRetryPlayback = viewModel::retryCurrentPlayback
    )

    shareTargetTrack?.let { tr ->
        ModalBottomSheet(
            onDismissRequest = { shareTargetTrack = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ShareMusicSheetContent(
                track = tr,
                conversations = conversations,
                onShareToFeedPost = viewModel::shareTrackToVybesPost,
                onSendToConversation = viewModel::shareTrackToConversation,
                onSystemShare = { track -> viewModel.shareTrackToVybes(context, track) },
                onDismiss = { shareTargetTrack = null }
            )
        }
    }
}
