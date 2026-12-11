package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.VybesMediaImage
import com.example.data.model.NotificationItem
import com.example.data.model.ProfileVisit
import com.example.data.model.UiState
import com.example.ui.components.GradientAvatar
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CyberCyan
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.launch

@Composable
fun NotificationsScreen(
    viewModel: VybesMainViewModel,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenCallRoom: (String) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val scope = rememberCoroutineScope()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val profileVisits by viewModel.profileVisits.collectAsStateWithLifecycle()
    val postsState by viewModel.postsState.collectAsStateWithLifecycle()
    val storiesState by viewModel.storiesState.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()

    val notifications = (notificationsState as? UiState.Success)?.data ?: emptyList()
    val myPosts = remember(postsState, viewModel.currentUserId) {
        (postsState as? UiState.Success)?.data?.filter { it.authorId == viewModel.currentUserId } ?: emptyList()
    }
    val myStories = remember(storiesState, viewModel.currentUserId) {
        (storiesState as? UiState.Success)?.data?.filter { it.authorId == viewModel.currentUserId } ?: emptyList()
    }
    val profilesById = remember(profilesState) {
        (profilesState as? UiState.Success)?.data?.associateBy { it.userId } ?: emptyMap()
    }

    val totalProfileVisits = remember(profileVisits) { profileVisits.sumOf { it.visitCount } }
    val totalLikes = remember(myPosts) { myPosts.sumOf { it.likesCount } }
    val totalPostViews = remember(myPosts) { myPosts.sumOf { it.viewsCount } }
    val totalStoryViews = remember(myStories) { myStories.sumOf { it.viewerUids.size.toLong() } }
    val totalViews = totalPostViews + totalStoryViews

    var filter by remember { mutableStateOf("ALL") }

    val filtered = remember(notifications, filter) {
        when (filter) {
            "UNREAD" -> notifications.filter { !it.read }
            "VISITS" -> notifications.filter { it.type == "PROFILE_VISIT" }
            "LIKES_VIEWS" -> notifications.filter { it.type in listOf("LIKE", "STORY_REPLY") }
            "CALLS_SOCIAL" -> notifications.filter {
                it.type in listOf(
                    "VOICE_CALL", "VIDEO_CALL", "MISSED_CALL", "CALL_ENDED", "GROUP_CALL_INVITE",
                    "COMMENT", "FOLLOW", "MESSAGE"
                )
            }
            "MUSIC" -> notifications.filter { it.type in listOf("MUSIC_SHARE", "COMMUNITY", "PLAYLIST") }
            else -> notifications
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("notifications_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Activity & Insights",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Profile visits, likes, views, calls & music activity",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (notifications.any { !it.read }) {
                    TextButton(
                        onClick = {
                            scope.launch {
                                notifications.filter { !it.read }.forEach {
                                    viewModel.socialRepo.markNotificationRead(it.id)
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.MarkEmailRead, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark all")
                    }
                }
            }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Instagram-Style Real-Time Activity Insights Dashboard
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActivityInsightTile(
                            label = "Profile Visits",
                            value = totalProfileVisits.toString(),
                            sublabel = "${profileVisits.size} visitors",
                            icon = Icons.Rounded.Visibility,
                            accent = CyberCyan,
                            modifier = Modifier.weight(1f),
                            onClick = { filter = "VISITS" }
                        )
                        ActivityInsightTile(
                            label = "Total Likes",
                            value = totalLikes.toString(),
                            sublabel = "${myPosts.size} posts",
                            icon = Icons.Rounded.Favorite,
                            accent = RosePulse,
                            modifier = Modifier.weight(1f),
                            onClick = { filter = "LIKES_VIEWS" }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActivityInsightTile(
                            label = "Total Views",
                            value = totalViews.toString(),
                            sublabel = "$totalPostViews posts • $totalStoryViews stories",
                            icon = Icons.Rounded.RemoveRedEye,
                            accent = ElectricGreen,
                            modifier = Modifier.weight(1f),
                            onClick = { filter = "LIKES_VIEWS" }
                        )
                        ActivityInsightTile(
                            label = "Followers",
                            value = (myProfile?.followersCount ?: 0L).toString(),
                            sublabel = "${notifications.count { !it.read }} unread",
                            icon = Icons.Rounded.PersonAdd,
                            accent = NeonPurple,
                            modifier = Modifier.weight(1f),
                            onClick = { filter = "CALLS_SOCIAL" }
                        )
                    }
                }
            }

            // Filter Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chips = listOf(
                        "ALL" to "All",
                        "UNREAD" to "Unread (${notifications.count { !it.read }})",
                        "VISITS" to "Profile Visits (${profileVisits.size})",
                        "LIKES_VIEWS" to "Likes & Views",
                        "CALLS_SOCIAL" to "Calls & Social",
                        "MUSIC" to "Music"
                    )
                    items(chips) { (key, label) ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(label) }
                        )
                    }
                }
            }

            // Dedicated "Who Visited Your Profile" Section (on All or Visits)
            if (filter == "VISITS" || (filter == "ALL" && profileVisits.isNotEmpty())) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Who Visited Your Profile",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$totalProfileVisits total visits",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyberCyan
                        )
                    }
                }
                if (profileVisits.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No profile visitors recorded yet. Whenever someone opens your VYBES profile, you'll see who visited and how many times right here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                } else {
                    val visitsToShow = if (filter == "VISITS") profileVisits else profileVisits.take(4)
                    items(visitsToShow, key = { "visit_${it.visitorId}" }) { visit ->
                        ProfileVisitorCard(
                            visit = visit,
                            onOpenVisitor = { onOpenProfile(visit.visitorId) },
                            onDismissVisit = {
                                scope.launch { viewModel.repo.deleteProfileVisit(visit.visitorId) }
                            }
                        )
                    }
                }
            }

            // Dedicated "Likes & Views Breakdown" Section (Posts, Reels & Story Viewers)
            if (filter == "LIKES_VIEWS") {
                item {
                    Text(
                        text = "Your Posts & Reels Performance",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (myPosts.isEmpty()) {
                    item {
                        Text(
                            text = "Publish a post or reel to track exact likes, comments, shares, and views.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(myPosts, key = { "perf_${it.id}" }) { post ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                VybesMediaImage(
                                    url = post.mediaUrl.ifBlank { post.trackAlbumArt },
                                    contentDescription = post.caption,
                                    modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)),
                                    fallbackDrawable = R.drawable.img_vybes_hero_1796054990654
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = post.caption.ifBlank { if (post.mediaType == "REEL") "Music Reel" else "Photo Post" },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text("❤️ ${post.likesCount} likes", style = MaterialTheme.typography.labelMedium, color = RosePulse)
                                        Text("👁️ ${post.viewsCount} views", style = MaterialTheme.typography.labelMedium, color = ElectricGreen)
                                        Text("💬 ${post.commentsCount}", style = MaterialTheme.typography.labelMedium, color = CyberCyan)
                                    }
                                }
                            }
                        }
                    }
                }

                if (myStories.isNotEmpty()) {
                    item {
                        Text(
                            text = "Active Story Viewers",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    items(myStories, key = { "story_perf_${it.id}" }) { story ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = story.overlayText.ifBlank { "Your 24h Story" },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${story.viewerUids.size} views • ${story.reactionsCount} reactions",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricGreen
                                    )
                                }
                                if (story.viewerUids.isEmpty()) {
                                    Text("No viewers yet", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(story.viewerUids) { vUid ->
                                            val p = profilesById[vUid]
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                modifier = Modifier.clickable { onOpenProfile(vUid) }
                                            ) {
                                                Text(
                                                    text = "@${p?.username ?: vUid.take(8)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = CyberCyan,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Real-Time Notifications Feed
            if (filter != "VISITS") {
                item {
                    Text(
                        text = when (filter) {
                            "LIKES_VIEWS" -> "Who Liked & Reacted"
                            "CALLS_SOCIAL" -> "Calls, Comments & Follows"
                            "MUSIC" -> "Music Activity"
                            "UNREAD" -> "Unread Updates"
                            else -> "Recent Activity"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (filtered.isEmpty()) {
                    item {
                        VybesEmptyState(
                            icon = Icons.Rounded.Notifications,
                            title = "You're all caught up",
                            subtitle = "Profile visits, likes, views, voice/video calls, comments, and followers will show up here live."
                        )
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        NotificationRowCard(
                            item = item,
                            onClick = {
                                if (!item.read) {
                                    scope.launch { viewModel.socialRepo.markNotificationRead(item.id) }
                                }
                                if (item.type in listOf("VOICE_CALL", "VIDEO_CALL", "GROUP_CALL_INVITE") && item.targetId.isNotBlank()) {
                                    onOpenCallRoom(item.targetId)
                                } else {
                                    onOpenProfile(item.actorId)
                                }
                            }
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(32.dp)) }
        }
        }
    }
}

@Composable
private fun ActivityInsightTile(
    label: String,
    value: String,
    sublabel: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(shape = CircleShape, color = accent.copy(alpha = 0.16f), modifier = Modifier.size(34.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    }
                }
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ProfileVisitorCard(
    visit: ProfileVisit,
    onOpenVisitor: () -> Unit,
    onDismissVisit: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, CyberCyan.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenVisitor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GradientAvatar(
                avatarUrl = visit.visitorAvatarUrl,
                contentDescription = visit.visitorUsername,
                size = 44.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "@${visit.visitorUsername}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${visit.visitorDisplayName} • visited ${visit.visitCount} ${if (visit.visitCount == 1L) "time" else "times"} • ${formatRelativeTime(visit.lastVisitedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyberCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDismissVisit, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss visitor", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun NotificationRowCard(
    item: NotificationItem,
    onClick: () -> Unit
) {
    val (icon, tint) = when (item.type) {
        "LIKE" -> Icons.Rounded.Favorite to RosePulse
        "FOLLOW" -> Icons.Rounded.PersonAdd to ElectricGreen
        "COMMENT" -> Icons.AutoMirrored.Rounded.Chat to CyberCyan
        "STORY_REPLY" -> Icons.Rounded.AutoAwesome to NeonPurple
        "PROFILE_VISIT" -> Icons.Rounded.Visibility to CyberCyan
        "VOICE_CALL" -> Icons.Rounded.Call to ElectricGreen
        "VIDEO_CALL" -> Icons.Rounded.Videocam to NeonPurple
        "GROUP_CALL_INVITE" -> Icons.Rounded.Groups to ElectricGreen
        "MISSED_CALL" -> Icons.Rounded.Call to RosePulse
        "CALL_ENDED" -> Icons.Rounded.Call to CyberCyan
        "MUSIC_SHARE", "PLAYLIST" -> Icons.Rounded.GraphicEq to ElectricGreen
        "COMMUNITY" -> Icons.Rounded.Groups to AmberGlow
        else -> Icons.Rounded.Notifications to NeonPurple
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (!item.read) NeonPurple.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (!item.read) NeonPurple.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GradientAvatar(
                avatarUrl = item.actorAvatarUrl,
                contentDescription = item.actorUsername,
                size = 44.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (!item.read) FontWeight.SemiBold else FontWeight.Normal
                )
                Text(
                    text = formatRelativeTime(item.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
    }
}
