package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.VybesMediaImage
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import com.example.data.model.VybesStory
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CommentsDisabled
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.components.DoubleTapHeartOverlay
import com.example.ui.components.EditPostDialog
import com.example.ui.components.GradientAvatar
import com.example.ui.components.ReportDialog
import com.example.ui.components.SendPostToDmDialog
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.VybesBrandMark
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeFeedScreen(
    viewModel: VybesMainViewModel,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenMessages: () -> Unit,
    onOpenReels: () -> Unit,
    onOpenStory: (VybesStory) -> Unit,
    onAddStoryClick: () -> Unit,
    onCreatePostClick: () -> Unit,
    onOpenUserProfile: (String) -> Unit,
    onOpenAdminDashboard: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val postsState by viewModel.postsState.collectAsStateWithLifecycle()
    val storiesState by viewModel.storiesState.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val followingList by viewModel.followingList.collectAsStateWithLifecycle()
    val likedIds by viewModel.likedPostIds.collectAsStateWithLifecycle()
    val savedPosts by viewModel.savedPosts.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()

    val unreadCount = remember(notificationsState) {
        (notificationsState as? UiState.Success)?.data?.count { !it.read } ?: 0
    }
    val followingIds = remember(followingList) { followingList.map { it.targetUserId }.toSet() }
    val savedIds = remember(savedPosts) { savedPosts.map { it.postId }.toSet() }
    val blockedUids = remember(privateSettings) { privateSettings?.blockedUids?.toSet() ?: emptySet() }
    val closeFriendUids = remember(privateSettings) { privateSettings?.closeFriendUids?.toSet() ?: emptySet() }
    val profilesById = remember(profilesState) {
        (profilesState as? UiState.Success)?.data?.associateBy { it.userId } ?: emptyMap()
    }

    var feedFilter by remember { mutableStateOf("ALL") }
    var visiblePageSize by remember { mutableIntStateOf(15) }
    var activeCommentPost by remember { mutableStateOf<VybesPost?>(null) }
    var reportingPost by remember { mutableStateOf<VybesPost?>(null) }
    var editingPost by remember { mutableStateOf<VybesPost?>(null) }
    var sharingDmPost by remember { mutableStateOf<VybesPost?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Top App Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            VybesBrandMark(compact = true)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = NeonPurple.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onOpenReels)
                        .testTag("home_reels_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SlowMotionVideo,
                            contentDescription = "Reels",
                            tint = NeonPurple,
                            modifier = Modifier.size(16.dp)
                        )
                        Text("Reels", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
                if (isAdmin) {
                    IconButton(
                        onClick = onOpenAdminDashboard,
                        modifier = Modifier.testTag("home_admin_control_button")
                    ) {
                        Icon(
                            Icons.Rounded.AdminPanelSettings,
                            contentDescription = "Owner & Team Control Center",
                            tint = ElectricGreen
                        )
                    }
                }
                IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("top_search_button")) {
                    Icon(Icons.Rounded.Search, contentDescription = "Search Vybes")
                }
                IconButton(onClick = onOpenNotifications, modifier = Modifier.testTag("top_notifications_button")) {
                    BadgedBox(
                        badge = {
                            if (unreadCount > 0) {
                                Badge(containerColor = RosePulse) { Text(unreadCount.coerceAtMost(99).toString()) }
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Notifications, contentDescription = "Notifications")
                    }
                }
                IconButton(onClick = onOpenMessages, modifier = Modifier.testTag("top_messages_button")) {
                    Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = "Direct Messages")
                }
            }
        }

        if (appConfig.maintenanceMode && isAdmin) {
            Surface(
                color = RosePulse.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, RosePulse.copy(alpha = 0.65f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable(onClick = onOpenAdminDashboard)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Construction, contentDescription = null, tint = RosePulse, modifier = Modifier.size(18.dp))
                    Text(
                        "Maintenance Mode Active (Admin Bypass) • Tap to manage",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (appConfig.announcementBanner.isNotBlank()) {
            Surface(
                color = NeonPurple.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.55f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("global_announcement_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Campaign, contentDescription = "Announcement", tint = ElectricGreen, modifier = Modifier.size(20.dp))
                    Text(
                        text = appConfig.announcementBanner,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Stories Carousel
            item(key = "stories_row") {
                val stories = (storiesState as? UiState.Success)?.data
                    ?.filterNot { blockedUids.contains(it.authorId) }
                    ?.filter { story ->
                        val authorPrivate = profilesById[story.authorId]?.accountPrivate == true
                        !authorPrivate || story.authorId == viewModel.currentUserId || followingIds.contains(story.authorId) || isAdmin
                    } ?: emptyList()
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "add_story") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(72.dp)
                                .clickable(onClick = onAddStoryClick)
                                .testTag("add_story_button")
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                GradientAvatar(
                                    avatarUrl = myProfile?.avatarUrl.orEmpty(),
                                    contentDescription = "Add your story",
                                    size = 64.dp,
                                    hasRing = false
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = ElectricGreen,
                                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.background),
                                    modifier = Modifier.size(22.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Add story",
                                            tint = Color.Black,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Your Story",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    items(stories, key = { it.id }) { story ->
                        val seen = story.viewerUids.contains(viewModel.currentUserId)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(72.dp)
                                .clickable { onOpenStory(story) }
                                .testTag("story_item_${story.id}")
                        ) {
                            GradientAvatar(
                                avatarUrl = story.authorAvatarUrl,
                                contentDescription = "${story.authorUsername}'s story",
                                size = 64.dp,
                                hasRing = true,
                                ringSeen = seen
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = story.authorUsername,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (seen) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Feed Filter Chips
            item(key = "feed_filters") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val chips = listOf(
                        "ALL" to "For You",
                        "FOLLOWING" to "Following",
                        "CLOSE_FRIENDS" to "Close Friends",
                        "MUSIC" to "Music Drops",
                        "REEL" to "Reels"
                    )
                    items(chips) { (key, label) ->
                        FilterChip(
                            selected = feedFilter == key,
                            onClick = { feedFilter = key },
                            label = { Text(label) }
                        )
                    }
                }
            }

            when (val state = postsState) {
                UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            VybesEmptyState(
                                icon = Icons.Rounded.Refresh,
                                title = "Unable to load feed",
                                subtitle = state.message
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    val filtered = state.data
                        .filterNot { blockedUids.contains(it.authorId) }
                        .filter { post ->
                            val authorPrivate = profilesById[post.authorId]?.accountPrivate == true
                            !authorPrivate || post.authorId == viewModel.currentUserId || followingIds.contains(post.authorId) || isAdmin
                        }
                        .filter { post ->
                            when (feedFilter) {
                                "FOLLOWING" -> post.authorId == viewModel.currentUserId || followingIds.contains(post.authorId)
                                "CLOSE_FRIENDS" -> post.authorId == viewModel.currentUserId || closeFriendUids.contains(post.authorId)
                                "MUSIC" -> post.trackTitle.isNotBlank() || post.mediaType == "MUSIC_POST" || post.mediaType == "PLAYLIST_POST"
                                "REEL" -> post.mediaType == "REEL"
                                else -> true
                            }
                        }

                    if (filtered.isEmpty()) {
                        item {
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                VybesEmptyState(
                                    title = "Your Vybes feed is ready",
                                    subtitle = "Drop your first photo, carousel, reel, or VYBES MUSIC track card to kick off the vibe.",
                                    actionLabel = "Create Post",
                                    onAction = onCreatePostClick
                                )
                            }
                        }
                    } else {
                        val pageItems = filtered.take(visiblePageSize)
                        items(pageItems, key = { it.id }) { post ->
                            val isLiked = likedIds.contains(post.id)
                            val isSaved = savedIds.contains(post.id)
                            val isFollowingAuthor = followingIds.contains(post.authorId)
                            val authorProfile = profilesById[post.authorId]
                            FeedPostCard(
                                post = post,
                                currentUserId = viewModel.currentUserId,
                                isLiked = isLiked,
                                isSaved = isSaved,
                                isFollowingAuthor = isFollowingAuthor,
                                onAuthorClick = { onOpenUserProfile(post.authorId) },
                                onFollowClick = {
                                    if (authorProfile != null) viewModel.toggleFollow(authorProfile)
                                },
                                onLikeClick = { viewModel.toggleLike(post) },
                                onCommentClick = { activeCommentPost = post },
                                onShareClick = { sharingDmPost = post },
                                onBookmarkClick = { viewModel.toggleBookmark(post) },
                                onReportClick = { reportingPost = post },
                                onEditClick = { editingPost = post },
                                onPinToggle = {
                                    scope.launch {
                                        viewModel.repo.updatePostAsAuthor(postId = post.id, pinned = !post.pinned)
                                            .onSuccess { viewModel.showMessage(if (post.pinned) "Unpinned from profile" else "Pinned to profile") }
                                    }
                                },
                                onHideLikesToggle = {
                                    scope.launch {
                                        viewModel.repo.updatePostAsAuthor(postId = post.id, hideLikeCount = !post.hideLikeCount)
                                            .onSuccess { viewModel.showMessage(if (post.hideLikeCount) "Like count shown" else "Like count hidden") }
                                    }
                                },
                                onToggleComments = {
                                    scope.launch {
                                        viewModel.repo.updatePostAsAuthor(postId = post.id, commentsDisabled = !post.commentsDisabled)
                                            .onSuccess { viewModel.showMessage(if (post.commentsDisabled) "Comments turned on" else "Comments turned off") }
                                    }
                                },
                                onArchiveClick = {
                                    scope.launch {
                                        viewModel.repo.updatePostAsAuthor(postId = post.id, status = "ARCHIVED")
                                            .onSuccess { viewModel.showMessage("Post archived. Restore anytime from Profile.") }
                                    }
                                },
                                onDeleteClick = {
                                    scope.launch {
                                        viewModel.repo.deletePost(post.id)
                                            .onSuccess { viewModel.showMessage("Post deleted") }
                                    }
                                },
                                onReelClick = onOpenReels,
                                onPostViewed = { viewModel.recordPostView(post) },
                                onPlayMusic = {
                                    viewModel.playTrackInVybes(
                                        viewModel.findCatalogTrack(post.trackTitle, post.trackArtist, post.trackSpotifyUrl)
                                    )
                                }
                            )
                        }

                        if (filtered.size > visiblePageSize) {
                            item(key = "load_more") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    OutlinedButton(onClick = { visiblePageSize += 15 }) {
                                        Text("Load More Posts")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Comments Bottom Sheet
    activeCommentPost?.let { post ->
        val comments by viewModel.observeComments(post.id).collectAsStateWithLifecycle(initialValue = emptyList())
        var commentText by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { activeCommentPost = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (post.commentsDisabled) "Comments are turned off" else "Comments (${comments.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                if (!post.commentsDisabled) {
                    if (comments.isEmpty()) {
                        Text(
                            "Be the first to comment on @${post.authorUsername}'s post.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.height(260.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(comments, key = { it.id }) { comment ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    GradientAvatar(
                                        avatarUrl = comment.authorAvatarUrl,
                                        contentDescription = comment.authorUsername,
                                        size = 34.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("@${comment.authorUsername}", style = MaterialTheme.typography.labelLarge)
                                            Text(
                                                formatRelativeTime(comment.createdAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(comment.text, style = MaterialTheme.typography.bodyMedium)
                                        TextButton(
                                            onClick = { commentText = "@${comment.authorUsername} " },
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text("Reply", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    if (comment.authorId == viewModel.currentUserId) {
                                        IconButton(
                                            onClick = { scope.launch { viewModel.repo.deleteComment(post.id, comment.id) } },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Delete comment", tint = RosePulse, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = commentText,
                            onValueChange = { commentText = it },
                            placeholder = { Text("Add a comment…") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("comment_input")
                        )
                        IconButton(
                            onClick = {
                                val me = myProfile ?: return@IconButton
                                val text = commentText.trim()
                                if (text.isNotBlank()) {
                                    scope.launch {
                                        viewModel.repo.addComment(me, post, text).onSuccess {
                                            commentText = ""
                                        }.onFailure {
                                            viewModel.showMessage(it.localizedMessage ?: "Failed to comment")
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.testTag("send_comment_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Post comment", tint = ElectricGreen)
                        }
                    }
                }
            }
        }
    }

    editingPost?.let { post ->
        EditPostDialog(
            post = post,
            onDismiss = { editingPost = null },
            onSave = { newCaption, newLocation ->
                editingPost = null
                scope.launch {
                    viewModel.repo.updatePostAsAuthor(postId = post.id, caption = newCaption, location = newLocation)
                        .onSuccess { viewModel.showMessage("Post updated") }
                }
            }
        )
    }

    sharingDmPost?.let { post ->
        SendPostToDmDialog(
            post = post,
            viewModel = viewModel,
            onExternalShare = {
                scope.launch { viewModel.repo.incrementPostShare(post.id) }
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        buildString {
                            append("@${post.authorUsername} on VYBES: ${post.caption}")
                            if (post.trackTitle.isNotBlank()) append("\n🎵 ${post.trackTitle} — ${post.trackArtist}")
                            if (post.trackSpotifyUrl.isNotBlank()) append("\n${post.trackSpotifyUrl}")
                        }
                    )
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share Vybes post"))
            },
            onDismiss = { sharingDmPost = null }
        )
    }

    reportingPost?.let { post ->
        ReportDialog(
            targetLabel = "@${post.authorUsername}'s post",
            onDismiss = { reportingPost = null },
            onSubmit = { reason ->
                val me = myProfile
                if (me != null) {
                    scope.launch {
                        viewModel.repo.submitReport(
                            myProfile = me,
                            targetType = if (post.mediaType == "REEL") "REEL" else "POST",
                            targetId = post.id,
                            targetLabel = "@${post.authorUsername}: ${post.caption.take(40)}",
                            reason = reason
                        ).onSuccess {
                            viewModel.showMessage("Report submitted to moderation team.")
                        }
                    }
                }
                reportingPost = null
            }
        )
    }
}

@Composable
private fun FeedPostCard(
    post: VybesPost,
    currentUserId: String,
    isLiked: Boolean,
    isSaved: Boolean,
    isFollowingAuthor: Boolean,
    onAuthorClick: () -> Unit,
    onFollowClick: () -> Unit,
    onLikeClick: () -> Unit,
    onCommentClick: () -> Unit,
    onShareClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    onReportClick: () -> Unit,
    onEditClick: () -> Unit,
    onPinToggle: () -> Unit,
    onHideLikesToggle: () -> Unit,
    onToggleComments: () -> Unit,
    onArchiveClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onReelClick: () -> Unit,
    onPostViewed: () -> Unit = {},
    onPlayMusic: () -> Unit = {}
) {
    val isOwn = post.authorId == currentUserId
    var menuExpanded by remember { mutableStateOf(false) }
    var showHeartBurst by remember { mutableStateOf(false) }

    LaunchedEffect(post.id) {
        onPostViewed()
    }

    LaunchedEffect(showHeartBurst) {
        if (showHeartBurst) {
            delay(650)
            showHeartBurst = false
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onAuthorClick),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GradientAvatar(
                        avatarUrl = post.authorAvatarUrl,
                        contentDescription = post.authorUsername,
                        size = 40.dp
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "@${post.authorUsername}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (post.authorVerified) VerifiedBadge(size = 15.dp)
                            if (post.pinned) {
                                Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = ElectricGreen, modifier = Modifier.size(13.dp))
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = formatRelativeTime(post.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (post.location.isNotBlank()) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = NeonPurple
                                )
                                Text(
                                    text = post.location,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isOwn) {
                        TextButton(
                            onClick = onFollowClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (isFollowingAuthor) "Following" else "Follow",
                                color = if (isFollowingAuthor) MaterialTheme.colorScheme.onSurfaceVariant else ElectricGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Post options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            if (isOwn) {
                                DropdownMenuItem(
                                    text = { Text("Edit Caption & Location") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = { menuExpanded = false; onEditClick() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (post.pinned) "Unpin from Profile" else "Pin to Profile") },
                                    leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                    onClick = { menuExpanded = false; onPinToggle() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (post.hideLikeCount) "Show Like Count" else "Hide Like Count") },
                                    leadingIcon = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                                    onClick = { menuExpanded = false; onHideLikesToggle() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (post.commentsDisabled) "Turn On Commenting" else "Turn Off Commenting") },
                                    leadingIcon = { Icon(Icons.Rounded.CommentsDisabled, contentDescription = null) },
                                    onClick = { menuExpanded = false; onToggleComments() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Archive Post") },
                                    leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                                    onClick = { menuExpanded = false; onArchiveClick() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete Post", color = RosePulse) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = RosePulse) },
                                    onClick = { menuExpanded = false; onDeleteClick() }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Share to Friend in DM") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null) },
                                    onClick = { menuExpanded = false; onShareClick() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Report Post", color = RosePulse) },
                                    leadingIcon = { Icon(Icons.Rounded.Flag, contentDescription = null, tint = RosePulse) },
                                    onClick = { menuExpanded = false; onReportClick() }
                                )
                            }
                        }
                    }
                }
            }

            // Media Section with Instagram Double-Tap Heart Animation
            val carousel = post.mediaUrls.ifEmpty { listOfNotNull(post.mediaUrl.takeIf { it.isNotBlank() }) }
            if (carousel.size > 1) {
                val pagerState = rememberPagerState(pageCount = { carousel.size })
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(18.dp))
                        .pointerInput(post.id, isLiked) {
                            detectTapGestures(
                                onDoubleTap = {
                                    showHeartBurst = true
                                    if (!isLiked) onLikeClick()
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { idx ->
                        VybesMediaImage(
                            url = carousel[idx],
                            contentDescription = "Post photo ${idx + 1}",
                            modifier = Modifier.fillMaxSize(),
                            fallbackDrawable = R.drawable.img_music_banner_1796054986973
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1}/${carousel.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    DoubleTapHeartOverlay(visible = showHeartBurst)
                }
            } else if (carousel.size == 1) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (post.mediaType == "REEL") 4f / 5f else 4f / 3f)
                        .clip(RoundedCornerShape(18.dp))
                        .pointerInput(post.id, isLiked) {
                            detectTapGestures(
                                onDoubleTap = {
                                    showHeartBurst = true
                                    if (!isLiked) onLikeClick()
                                },
                                onTap = {
                                    if (post.mediaType == "REEL") onReelClick()
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    VybesMediaImage(
                        url = carousel.first(),
                        contentDescription = post.caption,
                        modifier = Modifier.fillMaxSize(),
                        fallbackDrawable = R.drawable.img_music_banner_1796054986973
                    )
                    if (post.mediaType == "REEL") {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.55f),
                            modifier = Modifier.align(Alignment.Center).size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayCircle,
                                    contentDescription = "Watch Reel",
                                    tint = Color.White,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }
                    }
                    DoubleTapHeartOverlay(visible = showHeartBurst)
                }
            }

            // Attached VYBES MUSIC Track Card
            if (post.trackTitle.isNotBlank()) {
                VybesMusicTrackCard(
                    title = post.trackTitle,
                    artist = post.trackArtist,
                    albumArtUrl = post.trackAlbumArt,
                    compact = true,
                    onPlayClick = onPlayMusic
                )
            }

            // Caption & Hashtags
            if (post.caption.isNotBlank()) {
                Text(
                    text = post.caption,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (post.hashtags.isNotEmpty()) {
                Text(
                    text = post.hashtags.joinToString(" ") { "#$it" },
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonPurple
                )
            }

            // Action Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onLikeClick)
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                            .testTag("like_post_${post.id}")
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Like post",
                            tint = if (isLiked) RosePulse else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        if (!post.hideLikeCount || isOwn) {
                            Spacer(Modifier.width(4.dp))
                            Text(post.likesCount.toString(), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (!post.commentsDisabled) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onCommentClick)
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .testTag("comment_post_${post.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChatBubbleOutline,
                                contentDescription = "Comment",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(post.commentsCount.toString(), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onShareClick)
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send post",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(post.sharesCount.toString(), style = MaterialTheme.typography.labelLarge)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Visibility,
                            contentDescription = "Post views",
                            tint = ElectricGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(post.viewsCount.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(
                    onClick = onBookmarkClick,
                    modifier = Modifier.testTag("bookmark_post_${post.id}")
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = "Save post",
                        tint = if (isSaved) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
