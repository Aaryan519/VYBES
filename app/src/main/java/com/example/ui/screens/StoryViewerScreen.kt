package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.data.model.UiState
import com.example.ui.theme.RosePulse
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.VybesMediaImage
import com.example.data.model.VybesStory
import com.example.ui.components.GradientAvatar
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.VybesGradients
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StoryViewerScreen(
    stories: List<VybesStory>,
    initialStoryId: String,
    viewModel: VybesMainViewModel,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val scope = rememberCoroutineScope()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val allProfiles = (profilesState as? UiState.Success)?.data ?: emptyList()
    val initialIndex = remember(stories, initialStoryId) {
        stories.indexOfFirst { it.id == initialStoryId }.coerceAtLeast(0)
    }
    var currentIndex by remember { mutableIntStateOf(initialIndex) }
    var replyText by remember { mutableStateOf("") }
    var progressTarget by remember(currentIndex) { mutableStateOf(0f) }
    var showViewersDialog by remember { mutableStateOf(false) }

    val story = stories.getOrNull(currentIndex)
    if (story == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 6000, easing = LinearEasing),
        label = "storyProgress"
    )

    LaunchedEffect(story.id) {
        progressTarget = 1f
        viewModel.repo.markStoryViewed(story)
        delay(6000)
        if (currentIndex < stories.lastIndex) {
            currentIndex += 1
        } else {
            onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        VybesMediaImage(
            url = story.mediaUrl,
            contentDescription = story.overlayText.ifBlank { "Story" },
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            fallbackDrawable = R.drawable.img_vybes_hero_1796054990654
        )
        Box(modifier = Modifier.fillMaxSize().background(VybesGradients.TopScrim))
        Box(modifier = Modifier.fillMaxSize().background(VybesGradients.DarkScrim))

        // Left / Right Tap Zones
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable {
                        if (currentIndex > 0) currentIndex -= 1
                    }
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable {
                        if (currentIndex < stories.lastIndex) currentIndex += 1 else onClose()
                    }
            )
        }

        // Top Progress & Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                stories.forEachIndexed { idx, _ ->
                    val value = when {
                        idx < currentIndex -> 1f
                        idx == currentIndex -> animatedProgress
                        else -> 0f
                    }
                    LinearProgressIndicator(
                        progress = { value },
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = ElectricGreen,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GradientAvatar(
                        avatarUrl = story.authorAvatarUrl,
                        contentDescription = story.authorUsername,
                        size = 38.dp
                    )
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "@${story.authorUsername}",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            if (story.visibility == "CLOSE_FRIENDS") {
                                Surface(shape = RoundedCornerShape(50), color = ElectricGreen) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Icon(Icons.Rounded.Star, contentDescription = null, tint = Color.Black, modifier = Modifier.size(11.dp))
                                        Text("Close Friends", style = MaterialTheme.typography.labelSmall, color = Color.Black)
                                    }
                                }
                            }
                        }
                        Text(
                            text = "${formatRelativeTime(story.createdAt)} · ${story.visibility}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (story.authorId == viewModel.currentUserId) {
                        IconButton(onClick = {
                            val me = myProfile ?: return@IconButton
                            scope.launch {
                                viewModel.socialRepo.createHighlight(
                                    owner = me,
                                    title = story.stickerTag.ifBlank { story.overlayText.take(20) }.ifBlank { "Highlight" },
                                    coverUrl = story.mediaUrl,
                                    caption = story.overlayText,
                                    mediaUrls = listOfNotNull(story.mediaUrl.takeIf { it.isNotBlank() }),
                                    trackTitle = story.trackTitle,
                                    trackArtist = story.trackArtist,
                                    trackSpotifyUrl = story.trackSpotifyUrl
                                ).onSuccess {
                                    viewModel.showMessage("Saved to Profile Story Highlights")
                                }
                            }
                        }) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Save to Highlight", tint = ElectricGreen)
                        }
                        IconButton(onClick = {
                            scope.launch {
                                viewModel.repo.deleteStory(story.id).onSuccess {
                                    viewModel.showMessage("Story deleted")
                                    onClose()
                                }
                            }
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete story", tint = RosePulse)
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close story", tint = Color.White)
                    }
                }
            }
        }

        // Center Overlay Text & Sticker
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (story.stickerTag.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = NeonPurple.copy(alpha = 0.85f)
                ) {
                    Text(
                        text = story.stickerTag,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
            if (story.overlayText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = story.overlayText,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Bottom Music Card, Viewer Stats, Reactions & Reply
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (story.trackTitle.isNotBlank()) {
                VybesMusicTrackCard(
                    title = story.trackTitle,
                    artist = story.trackArtist,
                    albumArtUrl = story.trackAlbumArt,
                    playing = true,
                    compact = true,
                    onPlayClick = {
                        viewModel.playTrackInVybes(
                            viewModel.findCatalogTrack(story.trackTitle, story.trackArtist, story.trackSpotifyUrl)
                        )
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showViewersDialog = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Rounded.Visibility, contentDescription = "Viewers", tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                        text = "${story.viewerUids.size} views · ${story.reactionsCount} vibes",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("🔥", "💜", "🎧", "⚡").forEach { emoji ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.clickable {
                                val me = myProfile ?: return@clickable
                                scope.launch {
                                    viewModel.repo.reactToStory(me, story, emoji).onSuccess {
                                        viewModel.showMessage("Sent $emoji reaction")
                                    }
                                }
                            }
                        ) {
                            Text(emoji, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    placeholder = { Text("Reply to @${story.authorUsername}…", color = Color(0xFFCBD5E1)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = ElectricGreen,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        val me = myProfile ?: return@IconButton
                        val clean = replyText.trim()
                        if (clean.isNotBlank()) {
                            scope.launch {
                                viewModel.repo.reactToStory(me, story, "💬 $clean").onSuccess {
                                    replyText = ""
                                    viewModel.showMessage("Reply sent to @${story.authorUsername}")
                                }
                            }
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send reply", tint = ElectricGreen)
                }
            }
        }

        if (showViewersDialog) {
            val viewerProfiles = story.viewerUids.mapNotNull { uid -> allProfiles.firstOrNull { it.userId == uid } }
            AlertDialog(
                onDismissRequest = { showViewersDialog = false },
                title = { Text("Story Viewers (${story.viewerUids.size})") },
                text = {
                    if (viewerProfiles.isEmpty()) {
                        Text("No viewers recorded yet.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            viewerProfiles.forEach { viewer ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    GradientAvatar(viewer.avatarUrl, viewer.username, size = 34.dp)
                                    Column {
                                        Text(viewer.displayName, style = MaterialTheme.typography.titleSmall)
                                        Text("@${viewer.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showViewersDialog = false }) { Text("Close") }
                }
            )
        }
    }
}
