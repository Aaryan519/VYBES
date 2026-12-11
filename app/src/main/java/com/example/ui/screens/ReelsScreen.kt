package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.VybesMediaImage
import com.example.data.model.UiState
import com.example.data.model.VybesPost
import com.example.ui.components.GradientAvatar
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RosePulse
import com.example.ui.theme.VybesGradients
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsScreen(
    viewModel: VybesMainViewModel,
    onBack: () -> Unit,
    onCreateReel: () -> Unit,
    onOpenProfile: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val postsState by viewModel.postsState.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val likedIds by viewModel.likedPostIds.collectAsStateWithLifecycle()
    val savedPosts by viewModel.savedPosts.collectAsStateWithLifecycle()
    val followingList by viewModel.followingList.collectAsStateWithLifecycle()

    val savedIds = remember(savedPosts) { savedPosts.map { it.postId }.toSet() }
    val followingIds = remember(followingList) { followingList.map { it.targetUserId }.toSet() }
    val profilesById = remember(profilesState) {
        (profilesState as? UiState.Success)?.data?.associateBy { it.userId } ?: emptyMap()
    }

    var selectedTag by remember { mutableStateOf("All") }
    var commentReel by remember { mutableStateOf<VybesPost?>(null) }

    val allReels = remember(postsState, selectedTag) {
        val list = (postsState as? UiState.Success)?.data
            ?.filter { it.mediaType == "REEL" || it.trackTitle.isNotBlank() }
            ?: emptyList()
        if (selectedTag == "All") list
        else list.filter { post ->
            post.hashtags.any { it.equals(selectedTag, ignoreCase = true) } ||
                post.caption.contains(selectedTag, ignoreCase = true) ||
                post.trackArtist.contains(selectedTag, ignoreCase = true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
    ) {
        if (allReels.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.Center
            ) {
                VybesEmptyState(
                    icon = Icons.Rounded.SlowMotionVideo,
                    title = "No Reels yet",
                    subtitle = "Create a vertical music reel with a VYBES MUSIC sound card to start the stream.",
                    actionLabel = "Create Reel",
                    onAction = onCreateReel
                )
            }
        } else {
            val pagerState = rememberPagerState(pageCount = { allReels.size })
            LaunchedEffect(pagerState.currentPage, allReels) {
                allReels.getOrNull(pagerState.currentPage)?.let { currentReel ->
                    viewModel.recordPostView(currentReel)
                }
            }
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { index ->
                val reel = allReels[index]
                val isLiked = likedIds.contains(reel.id)
                val isSaved = savedIds.contains(reel.id)
                val isFollowing = followingIds.contains(reel.authorId)
                val authorProfile = profilesById[reel.authorId]

                Box(modifier = Modifier.fillMaxSize()) {
                    VybesMediaImage(
                        url = reel.mediaUrl,
                        contentDescription = reel.caption,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        fallbackDrawable = R.drawable.img_community_electronic_1796054990247
                    )
                    Box(modifier = Modifier.fillMaxSize().background(VybesGradients.TopScrim))
                    Box(modifier = Modifier.fillMaxSize().background(VybesGradients.DarkScrim))

                    // Right-rail interaction column
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 14.dp, bottom = 120.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(onClick = { viewModel.toggleLike(reel) }) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = "Like reel",
                                    tint = if (isLiked) RosePulse else Color.White,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                            Text(reel.likesCount.toString(), style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(onClick = { commentReel = reel }) {
                                Icon(
                                    imageVector = Icons.Outlined.ChatBubbleOutline,
                                    contentDescription = "Comments",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(reel.commentsCount.toString(), style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = "Views",
                                tint = ElectricGreen,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(reel.viewsCount.toString(), style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                        IconButton(onClick = { viewModel.toggleBookmark(reel) }) {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "Save reel",
                                tint = if (isSaved) ElectricGreen else Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        IconButton(onClick = {
                            scope.launch { viewModel.repo.incrementPostShare(reel.id) }
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Watch @${reel.authorUsername}'s reel on VYBES: ${reel.caption}")
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "Share Reel"))
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share reel",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    // Bottom creator + music attribution overlay
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.82f)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, bottom = 26.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GradientAvatar(
                                avatarUrl = reel.authorAvatarUrl,
                                contentDescription = reel.authorUsername,
                                size = 40.dp,
                                modifier = Modifier.clickable { onOpenProfile(reel.authorId) }
                            )
                            Text(
                                text = "@${reel.authorUsername}",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onOpenProfile(reel.authorId) }
                            )
                            if (reel.authorVerified) VerifiedBadge(size = 15.dp)
                            if (reel.authorId != viewModel.currentUserId && authorProfile != null) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isFollowing) Color.White.copy(alpha = 0.16f) else NeonPurple,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                                    modifier = Modifier.clickable { viewModel.toggleFollow(authorProfile) }
                                ) {
                                    Text(
                                        text = if (isFollowing) "Following" else "Follow",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }

                        if (reel.caption.isNotBlank()) {
                            Text(
                                text = reel.caption,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                        }
                        if (reel.hashtags.isNotEmpty()) {
                            Text(
                                text = reel.hashtags.joinToString(" ") { "#$it" },
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricGreen
                            )
                        }
                        if (reel.trackTitle.isNotBlank()) {
                            VybesMusicTrackCard(
                                title = reel.trackTitle,
                                artist = reel.trackArtist,
                                albumArtUrl = reel.trackAlbumArt,
                                playing = true,
                                compact = true,
                                onPlayClick = {
                                    viewModel.playTrackInVybes(
                                        viewModel.findCatalogTrack(reel.trackTitle, reel.trackArtist, reel.trackSpotifyUrl)
                                    )
                                }
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.Black.copy(alpha = 0.45f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(16.dp))
                                    Text("Original Audio · @${reel.authorUsername}", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top Bar & Music Discovery Filter Chips
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                }
                Text(
                    text = "VYBES Reels",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(listOf("All", "HipHop", "Electronic", "Indie", "Pop", "Bollywood")) { tag ->
                    FilterChip(
                        selected = selectedTag == tag,
                        onClick = { selectedTag = tag },
                        label = { Text(tag) }
                    )
                }
            }
        }
    }

    commentReel?.let { reel ->
        val comments by viewModel.observeComments(reel.id).collectAsStateWithLifecycle(initialValue = emptyList())
        var input by remember { mutableStateOf("") }
        ModalBottomSheet(
            onDismissRequest = { commentReel = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Reel Comments (${comments.size})", style = MaterialTheme.typography.titleMedium)
                LazyColumn(
                    modifier = Modifier.height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(comments, key = { it.id }) { item ->
                        Column {
                            Text("@${item.authorUsername} · ${formatRelativeTime(item.createdAt)}", style = MaterialTheme.typography.labelLarge)
                            Text(item.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("Drop a comment…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        val me = myProfile ?: return@IconButton
                        if (input.isNotBlank()) {
                            scope.launch {
                                viewModel.repo.addComment(me, reel, input).onSuccess { input = "" }
                            }
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send", tint = ElectricGreen)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
