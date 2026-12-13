package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.MediaUtils
import com.example.data.VybesMediaImage
import com.example.data.model.StoryHighlight
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import com.example.ui.components.CloseFriendsDialog
import com.example.ui.components.CreateHighlightDialog
import com.example.ui.components.FollowersFollowingDialog
import com.example.ui.components.GradientAvatar
import com.example.ui.components.HighlightViewerDialog
import com.example.ui.components.PostDetailSheet
import com.example.ui.components.ReportDialog
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.VybesGradients
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    viewModel: VybesMainViewModel,
    targetUserId: String? = null,
    onBack: (() -> Unit)? = null,
    onOpenSettings: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onOpenCreate: (CreateMode) -> Unit,
    onOpenMusicHub: () -> Unit,
    onOpenUserProfile: (String) -> Unit = {},
    onOpenAdminDashboard: () -> Unit = {},
    onOpenInstagramImport: () -> Unit = {}
) {
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val profileSyncError by viewModel.profileSyncError.collectAsStateWithLifecycle()
    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val postsState by viewModel.postsState.collectAsStateWithLifecycle()
    val savedPosts by viewModel.savedPosts.collectAsStateWithLifecycle()
    val playlistsState by viewModel.playlistsState.collectAsStateWithLifecycle()
    val followingList by viewModel.followingList.collectAsStateWithLifecycle()
    val likedSongs by viewModel.likedSongs.collectAsStateWithLifecycle()
    val musicHistory by viewModel.musicHistory.collectAsStateWithLifecycle()
    val followedArtists by viewModel.followedArtists.collectAsStateWithLifecycle()
    val allHighlights by viewModel.highlights.collectAsStateWithLifecycle()
    val archivedPosts by viewModel.archivedPosts.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val isAppOwner by viewModel.isAppOwner.collectAsStateWithLifecycle()

    val effectiveUid = targetUserId ?: viewModel.currentUserId
    val isOwnProfile = effectiveUid == viewModel.currentUserId

    LaunchedEffect(effectiveUid, myProfile?.userId) {
        if (!isOwnProfile && myProfile != null) {
            viewModel.recordProfileVisit(effectiveUid)
        }
    }

    val allProfiles = (profilesState as? UiState.Success)?.data ?: emptyList()
    val profile: UserProfile? = if (isOwnProfile) {
        myProfile ?: allProfiles.firstOrNull { it.userId == effectiveUid }
    } else {
        allProfiles.firstOrNull { it.userId == effectiveUid }
    }

    val allPosts = (postsState as? UiState.Success)?.data ?: emptyList()
    val userPosts = remember(allPosts, effectiveUid) {
        allPosts.filter { it.authorId == effectiveUid && it.mediaType != "REEL" }
            .sortedByDescending { it.pinned }
    }
    val userReels = remember(allPosts, effectiveUid) {
        allPosts.filter { it.authorId == effectiveUid && it.mediaType == "REEL" }
            .sortedByDescending { it.pinned }
    }
    val userHighlights = remember(allHighlights, effectiveUid) {
        allHighlights.filter { it.ownerId == effectiveUid }
    }
    val allPlaylists = (playlistsState as? UiState.Success)?.data ?: emptyList()
    val userPlaylists = remember(allPlaylists, effectiveUid) {
        allPlaylists.filter { it.ownerId == effectiveUid }
    }

    val followingIds = remember(followingList) { followingList.map { it.targetUserId }.toSet() }
    val isFollowing = followingIds.contains(effectiveUid)
    val isBlocked = privateSettings?.blockedUids?.contains(effectiveUid) == true
    val isPrivateRestricted = profile?.accountPrivate == true && !isOwnProfile && !isFollowing && !isAdmin

    val tabs = remember(isOwnProfile) {
        if (isOwnProfile) listOf("Posts", "Reels", "Saved", "Music", "Playlists")
        else listOf("Posts", "Reels", "Music", "Playlists")
    }
    var selectedTabIndex by remember(isOwnProfile) { mutableIntStateOf(0) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var selectedPostId by remember { mutableStateOf<String?>(null) }
    var showCreateHighlight by remember { mutableStateOf(false) }
    var activeHighlight by remember { mutableStateOf<StoryHighlight?>(null) }
    var showCloseFriendsDialog by remember { mutableStateOf(false) }
    var showArchiveDialog by remember { mutableStateOf(false) }
    var statsDialogMode by remember { mutableStateOf<String?>(null) }

    val selectedPost = remember(selectedPostId, allPosts, archivedPosts) {
        selectedPostId?.let { pid ->
            allPosts.firstOrNull { it.id == pid } ?: archivedPosts.firstOrNull { it.id == pid }
        }
    }

    if (selectedPost != null) {
        PostDetailSheet(
            post = selectedPost,
            viewModel = viewModel,
            onOpenAuthor = onOpenUserProfile,
            onDismiss = { selectedPostId = null }
        )
    }

    if (showCreateHighlight) {
        CreateHighlightDialog(
            viewModel = viewModel,
            onDismiss = { showCreateHighlight = false }
        )
    }

    activeHighlight?.let { hl ->
        HighlightViewerDialog(
            highlight = hl,
            isOwner = hl.ownerId == viewModel.currentUserId,
            onDelete = {
                scope.launch {
                    viewModel.socialRepo.deleteHighlight(hl.id).onSuccess {
                        viewModel.showMessage("Highlight deleted")
                    }
                }
                activeHighlight = null
            },
            onDismiss = { activeHighlight = null }
        )
    }

    if (showCloseFriendsDialog) {
        CloseFriendsDialog(
            viewModel = viewModel,
            onDismiss = { showCloseFriendsDialog = false }
        )
    }

    if (showArchiveDialog && isOwnProfile) {
        AlertDialog(
            onDismissRequest = { showArchiveDialog = false },
            title = { Text("Posts Archive (${archivedPosts.size})") },
            text = {
                if (archivedPosts.isEmpty()) {
                    Text(
                        "Posts you archive are hidden from your public profile and saved privately here. Tap any post's ⋯ menu to archive it.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        archivedPosts.take(12).forEach { archived ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showArchiveDialog = false
                                        selectedPostId = archived.id
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    VybesMediaImage(
                                        url = archived.mediaUrl.ifBlank { archived.trackAlbumArt },
                                        contentDescription = archived.caption,
                                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                                        fallbackDrawable = R.drawable.img_vybes_hero_1796054990654
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            archived.caption.ifBlank { "Archived ${archived.mediaType.lowercase()}" },
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "Tap to inspect or restore",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricGreen
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showArchiveDialog = false }) { Text("Done") }
            }
        )
    }

    statsDialogMode?.let { mode ->
        val listUsers = if (mode == "Following") {
            allProfiles.filter { followingIds.contains(it.userId) }
        } else {
            allProfiles.filter { it.userId != effectiveUid }.take((profile?.followersCount ?: 0L).coerceAtLeast(0L).toInt())
        }
        FollowersFollowingDialog(
            title = mode,
            users = listUsers,
            followingIds = followingIds,
            currentUserId = viewModel.currentUserId,
            onToggleFollow = { target -> viewModel.toggleFollow(target) },
            onSelectUser = { uid -> onOpenUserProfile(uid) },
            onDismiss = { statsDialogMode = null }
        )
    }

    if (showReportDialog && profile != null && myProfile != null) {
        ReportDialog(
            targetLabel = "@${profile.username}",
            onDismiss = { showReportDialog = false },
            onSubmit = { reason ->
                showReportDialog = false
                scope.launch {
                    viewModel.repo.submitReport(
                        myProfile = myProfile!!,
                        targetType = "USER",
                        targetId = profile.userId,
                        targetLabel = "@${profile.username}",
                        reason = reason
                    ).onSuccess {
                        viewModel.showMessage("Report submitted to moderators")
                    }.onFailure {
                        viewModel.showMessage(it.localizedMessage ?: "Report failed")
                    }
                }
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        if (profile == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (profileSyncError == null) {
                        CircularProgressIndicator(
                            color = NeonPurple,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    VybesEmptyState(
                        title = if (profileSyncError != null) "Profile Sync Issue" else "Loading Profile",
                        subtitle = profileSyncError ?: "Syncing profile details from Vybes Cloud…"
                    )
                    if (isOwnProfile) {
                        Button(
                            onClick = { viewModel.retryProfileSync() },
                            modifier = Modifier.testTag("retry_profile_sync_button")
                        ) {
                            Text("Retry Sync")
                        }
                    }
                    if (onBack != null) {
                        OutlinedButton(onClick = onBack) { Text("Go Back") }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (onBack != null) Modifier.navigationBarsPadding() else Modifier),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                // Cover + Top controls + Avatar
                item {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(185.dp)
                        ) {
                            VybesMediaImage(
                                url = profile.coverUrl,
                                contentDescription = "Profile cover",
                                modifier = Modifier.fillMaxSize(),
                                fallbackDrawable = R.drawable.img_music_banner_1796054986973
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(VybesGradients.DarkScrim)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (onBack != null) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.45f)
                                    ) {
                                        IconButton(
                                            onClick = onBack,
                                            modifier = Modifier.testTag("profile_back_button")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.ArrowBack,
                                                contentDescription = "Back",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.size(48.dp))
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.45f)
                                    ) {
                                        IconButton(
                                            onClick = {
                                                MediaUtils.shareText(
                                                    context,
                                                    "Check out @${profile.username} (${profile.displayName}) on VYBES — Your Life. Your Music. Your Vibe."
                                                )
                                            },
                                            modifier = Modifier.testTag("profile_share_button")
                                        ) {
                                            Icon(Icons.Rounded.Share, contentDescription = "Share profile", tint = Color.White)
                                        }
                                    }
                                    if (isOwnProfile) {
                                        if (isAdmin) {
                                            Surface(
                                                shape = CircleShape,
                                                color = NeonPurple.copy(alpha = 0.78f)
                                            ) {
                                                IconButton(
                                                    onClick = onOpenAdminDashboard,
                                                    modifier = Modifier.testTag("profile_admin_control_button")
                                                ) {
                                                    Icon(Icons.Rounded.AdminPanelSettings, contentDescription = "App Control Center", tint = ElectricGreen)
                                                }
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.45f)
                                        ) {
                                            IconButton(
                                                onClick = { showArchiveDialog = true },
                                                modifier = Modifier.testTag("profile_archive_button")
                                            ) {
                                                Icon(Icons.Rounded.Archive, contentDescription = "Posts Archive", tint = Color.White)
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.45f)
                                        ) {
                                            IconButton(
                                                onClick = { showCloseFriendsDialog = true },
                                                modifier = Modifier.testTag("profile_close_friends_button")
                                            ) {
                                                Icon(Icons.Rounded.Star, contentDescription = "Close Friends", tint = ElectricGreen)
                                            }
                                        }
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.45f)
                                        ) {
                                            IconButton(
                                                onClick = onOpenSettings,
                                                modifier = Modifier.testTag("profile_settings_button")
                                            ) {
                                                Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Color.White)
                                            }
                                        }
                                    } else {
                                        Box {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color.Black.copy(alpha = 0.45f)
                                            ) {
                                                IconButton(
                                                    onClick = { showOverflowMenu = true },
                                                    modifier = Modifier.testTag("profile_more_button")
                                                ) {
                                                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = Color.White)
                                                }
                                            }
                                            DropdownMenu(
                                                expanded = showOverflowMenu,
                                                onDismissRequest = { showOverflowMenu = false }
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(if (isBlocked) "Unblock Account" else "Block Account") },
                                                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        viewModel.blockUser(profile.userId)
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Report Account") },
                                                    leadingIcon = { Icon(Icons.Rounded.Flag, contentDescription = null) },
                                                    onClick = {
                                                        showOverflowMenu = false
                                                        showReportDialog = true
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 136.dp, start = 18.dp, end = 18.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            GradientAvatar(
                                avatarUrl = profile.avatarUrl,
                                contentDescription = profile.displayName,
                                size = 88.dp,
                                hasRing = true
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                ProfileStatPill(
                                    value = (userPosts.size + userReels.size).toString(),
                                    label = "Posts",
                                    onClick = if (isPrivateRestricted) null else ({ selectedTabIndex = 0 })
                                )
                                ProfileStatPill(
                                    value = profile.followersCount.toString(),
                                    label = "Followers",
                                    onClick = if (isPrivateRestricted) null else ({ statsDialogMode = "Followers" })
                                )
                                ProfileStatPill(
                                    value = profile.followingCount.toString(),
                                    label = "Following",
                                    onClick = if (isPrivateRestricted) null else ({ statsDialogMode = "Following" })
                                )
                            }
                        }
                    }
                }

                // Identity + Bio + Actions + Now Playing
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = profile.displayName.ifBlank { profile.username },
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (profile.verified) {
                                VerifiedBadge(size = 20.dp)
                            }
                            if (isOwnProfile && isAdmin) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = NeonPurple.copy(alpha = 0.22f),
                                    border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.65f)),
                                    modifier = Modifier.clickable(onClick = onOpenAdminDashboard)
                                ) {
                                    Text(
                                        text = if (isAppOwner) "OWNER" else "TEAM",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = ElectricGreen,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            if (profile.accountPrivate) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = "Private account",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = "@${profile.username}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        if (profile.bio.isNotBlank()) {
                            Text(
                                text = profile.bio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (profile.website.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.clickable {
                                    MediaUtils.openExternalUrl(context, profile.website)
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.Link,
                                    contentDescription = null,
                                    tint = ElectricGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = profile.website,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElectricGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (profile.favoriteGenres.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                profile.favoriteGenres.forEach { genre ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = genre,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Action buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isOwnProfile) {
                                Button(
                                    onClick = onOpenSettings,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("edit_profile_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Edit Profile")
                                }
                                OutlinedButton(
                                    onClick = { onOpenCreate(CreateMode.POST) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("profile_new_post_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("New Post")
                                }
                            } else {
                                Button(
                                    onClick = { viewModel.toggleFollow(profile) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("profile_follow_button"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = if (isFollowing) {
                                        ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        )
                                    } else {
                                        ButtonDefaults.buttonColors(containerColor = NeonPurple, contentColor = Color.White)
                                    }
                                ) {
                                    Text(if (isFollowing) "Following" else "Follow")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val me = myProfile ?: return@OutlinedButton
                                        scope.launch {
                                            viewModel.socialRepo.createOrGetConversation(me, listOf(profile))
                                                .onSuccess { convId -> onOpenConversation(convId) }
                                                .onFailure { viewModel.showMessage(it.localizedMessage ?: "Couldn't open chat") }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("profile_message_button"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Message")
                                }
                            }
                        }

                        if (isOwnProfile) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(onClick = onOpenInstagramImport)
                                    .testTag("profile_import_instagram_button"),
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.2.dp, ElectricGreen.copy(alpha = 0.65f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ElectricGreen.copy(alpha = 0.16f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FolderZip,
                                            contentDescription = "Import Instagram Account",
                                            tint = ElectricGreen,
                                            modifier = Modifier
                                                .padding(10.dp)
                                                .size(22.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "IMPORT INSTAGRAM ACCOUNT",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = ElectricGreen
                                        )
                                        Text(
                                            text = "Bring your Instagram memories, content and available account data to VYBES.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        // Live VYBES MUSIC Now Playing card
                        val showListening = !isPrivateRestricted && (
                            isOwnProfile ||
                                profile.listeningVisibility == "PUBLIC" ||
                                (profile.listeningVisibility == "FOLLOWERS" && isFollowing)
                            )

                        if (showListening && profile.nowPlayingTitle.isNotBlank()) {
                            VybesMusicTrackCard(
                                title = profile.nowPlayingTitle,
                                artist = profile.nowPlayingArtist,
                                albumArtUrl = profile.nowPlayingAlbumArt,
                                playing = profile.nowPlayingActive,
                                onPlayClick = {
                                    viewModel.playTrackInVybes(
                                        viewModel.findCatalogTrack(
                                            profile.nowPlayingTitle,
                                            profile.nowPlayingArtist,
                                            profile.nowPlayingSpotifyUrl
                                        )
                                    )
                                }
                            )
                        } else if (isOwnProfile) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onOpenMusicHub)
                                    .testTag("profile_open_vybes_music_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = ElectricGreen)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Open VYBES MUSIC to display Now Playing",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Stream originals, artist drops & playlists live on your profile",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = ElectricGreen)
                                }
                            }
                        }

                        // Instagram Story Highlights bar
                        if (!isPrivateRestricted && (isOwnProfile || userHighlights.isNotEmpty())) {
                            Spacer(Modifier.height(4.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isOwnProfile) {
                                    item(key = "add_highlight") {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(68.dp)
                                                .clickable { showCreateHighlight = true }
                                                .testTag("add_story_highlight_button")
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surfaceContainer,
                                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                                                modifier = Modifier.size(60.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Rounded.Add, contentDescription = "New Highlight", tint = ElectricGreen)
                                                }
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "New",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                                items(userHighlights, key = { it.id }) { hl ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(68.dp)
                                            .clickable { activeHighlight = hl }
                                            .testTag("highlight_circle_${hl.id}")
                                    ) {
                                        GradientAvatar(
                                            avatarUrl = hl.coverUrl,
                                            contentDescription = hl.title,
                                            size = 60.dp,
                                            hasRing = true
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = hl.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isPrivateRestricted) {
                    item(key = "private_account_gate") {
                        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            VybesEmptyState(
                                icon = Icons.Rounded.Lock,
                                title = "This Account is Private",
                                subtitle = "Follow @${profile.username} to view their posts, reels, highlights, and music activity."
                            )
                        }
                    }
                } else {
                // 5-Tab Bar: Posts, Reels, Saved (own), Music, Playlists
                item {
                    ScrollableTabRow(
                        selectedTabIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex),
                        edgePadding = 12.dp,
                        containerColor = MaterialTheme.colorScheme.background
                    ) {
                        tabs.forEachIndexed { idx, label ->
                            Tab(
                                selected = selectedTabIndex == idx,
                                onClick = { selectedTabIndex = idx },
                                text = { Text(label) },
                                icon = {
                                    val icon = when (label) {
                                        "Posts" -> Icons.Rounded.GridOn
                                        "Reels" -> Icons.Rounded.VideoLibrary
                                        "Saved" -> Icons.Rounded.Bookmark
                                        "Music" -> Icons.Rounded.MusicNote
                                        else -> Icons.Rounded.QueueMusic
                                    }
                                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                modifier = Modifier.testTag("profile_tab_${label.lowercase()}")
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                val activeTabName = tabs.getOrElse(selectedTabIndex) { "Posts" }
                when (activeTabName) {
                    "Posts" -> {
                        if (userPosts.isEmpty()) {
                            item {
                                Box(Modifier.padding(horizontal = 16.dp)) {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.GridOn,
                                        title = "No posts yet",
                                        subtitle = if (isOwnProfile) "Share a photo, carousel, or VYBES MUSIC track post." else "@${profile.username} hasn't posted yet.",
                                        actionLabel = if (isOwnProfile) "Create Post" else null,
                                        onAction = if (isOwnProfile) ({ onOpenCreate(CreateMode.POST) }) else null
                                    )
                                }
                            }
                        } else {
                            items(userPosts.chunked(3)) { rowPosts ->
                                ProfileMediaGridRow(
                                    posts = rowPosts,
                                    isReel = false,
                                    onPostClick = { clicked -> selectedPostId = clicked.id }
                                )
                            }
                        }
                    }

                    "Reels" -> {
                        if (userReels.isEmpty()) {
                            item {
                                Box(Modifier.padding(horizontal = 16.dp)) {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.VideoLibrary,
                                        title = "No reels yet",
                                        subtitle = if (isOwnProfile) "Create a vertical short-video reel with VYBES MUSIC audio attribution." else "No reels published yet.",
                                        actionLabel = if (isOwnProfile) "Create Reel" else null,
                                        onAction = if (isOwnProfile) ({ onOpenCreate(CreateMode.REEL) }) else null
                                    )
                                }
                            }
                        } else {
                            items(userReels.chunked(3)) { rowReels ->
                                ProfileMediaGridRow(
                                    posts = rowReels,
                                    isReel = true,
                                    onPostClick = { clicked -> selectedPostId = clicked.id }
                                )
                            }
                        }
                    }

                    "Saved" -> {
                        if (savedPosts.isEmpty()) {
                            item {
                                Box(Modifier.padding(horizontal = 16.dp)) {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.Bookmark,
                                        title = "No saved posts",
                                        subtitle = "Tap the bookmark icon on any post or reel to save it privately here."
                                    )
                                }
                            }
                        } else {
                            items(savedPosts, key = { it.id }) { saved ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 5.dp)
                                        .clickable {
                                            val match = allPosts.firstOrNull { it.id == saved.postId }
                                            if (match != null) {
                                                selectedPostId = match.id
                                            } else {
                                                viewModel.showMessage("Original post is no longer public")
                                            }
                                        },
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        VybesMediaImage(
                                            url = saved.mediaUrl,
                                            contentDescription = saved.caption,
                                            modifier = Modifier
                                                .size(58.dp)
                                                .clip(RoundedCornerShape(12.dp)),
                                            fallbackDrawable = R.drawable.img_vybes_hero_1796054990654
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("@${saved.authorUsername}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = saved.caption.ifBlank { "Saved post" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "Music" -> {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (isOwnProfile && (likedSongs.isNotEmpty() || musicHistory.isNotEmpty() || followedArtists.isNotEmpty())) {
                                    if (likedSongs.isNotEmpty()) {
                                        Text("VYBES Liked Songs (${likedSongs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        likedSongs.take(6).forEach { song ->
                                            VybesMusicTrackCard(
                                                title = song.title,
                                                artist = song.artist,
                                                albumArtUrl = song.albumArtUrl,
                                                compact = true,
                                                onPlayClick = {
                                                    viewModel.playTrackInVybes(
                                                        viewModel.findCatalogTrack(
                                                            song.title,
                                                            song.artist,
                                                            song.previewUrl.ifBlank { song.trackId },
                                                            song.albumArtUrl
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    }
                                    if (musicHistory.isNotEmpty()) {
                                        Text("Recently Played", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        musicHistory.take(5).forEach { entry ->
                                            VybesMusicTrackCard(
                                                title = entry.title,
                                                artist = entry.artist,
                                                albumArtUrl = entry.albumArtUrl,
                                                compact = true,
                                                onPlayClick = {
                                                    viewModel.playTrackInVybes(
                                                        viewModel.findCatalogTrack(
                                                            entry.title,
                                                            entry.artist,
                                                            entry.previewUrl.ifBlank { entry.trackId },
                                                            entry.albumArtUrl
                                                        )
                                                    )
                                                }
                                            )
                                        }
                                    }
                                    if (followedArtists.isNotEmpty()) {
                                        Text("Followed Artists (${followedArtists.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            followedArtists.take(10).forEach { artist ->
                                                Surface(
                                                    shape = RoundedCornerShape(50),
                                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                                    border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f)),
                                                    modifier = Modifier.clickable(onClick = onOpenMusicHub)
                                                ) {
                                                    Text(
                                                        text = artist.artistName,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else if (profile.favoriteTracks.isNotEmpty()) {
                                    Text("Favorite Tracks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    profile.favoriteTracks.forEach { label ->
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = ElectricGreen)
                                                Text(label, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                } else {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.MusicNote,
                                        title = "No VYBES MUSIC activity yet",
                                        subtitle = if (isOwnProfile) "Stream songs, follow artists, and like tracks in VYBES MUSIC to showcase your taste here." else "@${profile.username} hasn't shared music activity yet.",
                                        actionLabel = if (isOwnProfile) "Open VYBES MUSIC" else null,
                                        onAction = if (isOwnProfile) onOpenMusicHub else null
                                    )
                                }
                            }
                        }
                    }

                    "Playlists" -> {
                        if (userPlaylists.isEmpty()) {
                            item {
                                Box(Modifier.padding(horizontal = 16.dp)) {
                                    VybesEmptyState(
                                        icon = Icons.Rounded.QueueMusic,
                                        title = "No playlists yet",
                                        subtitle = if (isOwnProfile) "Create a public or collaborative playlist to share with friends." else "No public playlists shared yet.",
                                        actionLabel = if (isOwnProfile) "Create Playlist" else null,
                                        onAction = if (isOwnProfile) ({ onOpenCreate(CreateMode.PLAYLIST) }) else null
                                    )
                                }
                            }
                        } else {
                            items(userPlaylists, key = { it.id }) { pl ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 5.dp)
                                        .clickable {
                                            if (pl.tracks.isNotEmpty()) {
                                                viewModel.playPlaylist(pl)
                                            } else {
                                                onOpenMusicHub()
                                            }
                                        },
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        VybesMediaImage(
                                            url = pl.coverUrl,
                                            contentDescription = pl.title,
                                            modifier = Modifier
                                                .size(62.dp)
                                                .clip(RoundedCornerShape(12.dp)),
                                            fallbackDrawable = R.drawable.img_music_banner_1796054986973
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pl.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${pl.genre} • ${pl.tracks.size} tracks${if (pl.collaborative) " • Collaborative" else ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ElectricGreen
                                            )
                                            if (pl.description.isNotBlank()) {
                                                Text(
                                                    text = pl.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play playlist", tint = ElectricGreen)
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatPill(
    value: String,
    label: String,
    onClick: (() -> Unit)? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("profile_stat_${label.lowercase()}")
    ) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ProfileMediaGridRow(
    posts: List<VybesPost>,
    isReel: Boolean,
    onPostClick: (VybesPost) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        posts.forEach { post ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(if (isReel) 0.72f else 1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { onPostClick(post) }
                    .testTag("profile_post_tile_${post.id}")
            ) {
                VybesMediaImage(
                    url = post.mediaUrl.ifBlank { post.trackAlbumArt },
                    contentDescription = post.caption.ifBlank { post.trackTitle },
                    modifier = Modifier.fillMaxSize(),
                    fallbackDrawable = R.drawable.img_vybes_hero_1796054990654
                )
                if (post.pinned) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.7f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = ElectricGreen, modifier = Modifier.size(13.dp))
                    }
                }
                if (isReel) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text("${post.likesCount}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                } else if (post.trackTitle.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(13.dp))
                    }
                }
            }
        }
        repeat(3 - posts.size) {
            Spacer(Modifier.weight(1f))
        }
    }
}
