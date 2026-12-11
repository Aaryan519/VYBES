package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CommentsDisabled
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.MediaUtils
import com.example.data.VybesMediaImage
import com.example.data.model.StoryHighlight
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VybesPost
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import com.example.ui.theme.VybesGradients
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DoubleTapHeartOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(animationSpec = spring(dampingRatio = 0.45f, stiffness = 500f)) + fadeIn(),
        exit = scaleOut() + fadeOut(),
        modifier = modifier
    ) {
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = "Liked",
            tint = Color.White,
            modifier = Modifier.size(92.dp)
        )
    }
}

@Composable
fun SendPostToDmDialog(
    post: VybesPost,
    viewModel: VybesMainViewModel,
    onExternalShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val profiles = (profilesState as? UiState.Success)?.data?.filter { it.userId != viewModel.currentUserId } ?: emptyList()

    var query by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var sendingToUid by remember { mutableStateOf<String?>(null) }

    val filtered = remember(profiles, query) {
        if (query.isBlank()) profiles
        else profiles.filter {
            it.username.contains(query, ignoreCase = true) || it.displayName.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share Post") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search people to send in DM…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = { Text("Write a message (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Text(
                        "No users found yet. Share externally using the button below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.userId }) { user ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GradientAvatar(
                                    avatarUrl = user.avatarUrl,
                                    contentDescription = user.username,
                                    size = 40.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    enabled = sendingToUid == null,
                                    onClick = {
                                        val me = myProfile ?: return@Button
                                        sendingToUid = user.userId
                                        scope.launch {
                                            val convRes = viewModel.socialRepo.createOrGetConversation(me, listOf(user))
                                            convRes.onSuccess { convId ->
                                                val conv = com.example.data.model.Conversation(
                                                    id = convId,
                                                    participantUids = listOf(me.userId, user.userId).sorted(),
                                                    participantNames = listOf(me.username, user.username)
                                                )
                                                val msgBody = buildString {
                                                    if (note.isNotBlank()) append(note.trim()).append("\n")
                                                    append("Shared @${post.authorUsername}'s ${if (post.mediaType == "REEL") "reel" else "post"}")
                                                    if (post.caption.isNotBlank()) append(": \"${post.caption.take(120)}\"")
                                                }
                                                viewModel.socialRepo.sendDirectMessage(
                                                    conversation = conv,
                                                    sender = me,
                                                    text = msgBody,
                                                    mediaUrl = post.mediaUrl,
                                                    trackTitle = post.trackTitle,
                                                    trackArtist = post.trackArtist,
                                                    trackAlbumArt = post.trackAlbumArt,
                                                    trackSpotifyUrl = post.trackSpotifyUrl
                                                ).onSuccess {
                                                    viewModel.repo.incrementPostShare(post.id)
                                                    viewModel.showMessage("Sent to @${user.username}")
                                                    onDismiss()
                                                }.onFailure {
                                                    viewModel.showMessage(it.localizedMessage ?: "Couldn't send")
                                                }
                                            }.onFailure {
                                                viewModel.showMessage(it.localizedMessage ?: "Couldn't open chat")
                                            }
                                            sendingToUid = null
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(if (sendingToUid == user.userId) "Sending…" else "Send")
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
                OutlinedButton(
                    onClick = {
                        onExternalShare()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Share to Other Apps")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun EditPostDialog(
    post: VybesPost,
    onDismiss: () -> Unit,
    onSave: (caption: String, location: String) -> Unit
) {
    var caption by remember(post) { mutableStateOf(post.caption) }
    var location by remember(post) { mutableStateOf(post.location) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Post") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text("Caption & #hashtags") },
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("edit_post_caption_input")
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Location") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(caption, location) },
                modifier = Modifier.testTag("save_edit_post_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailSheet(
    post: VybesPost,
    viewModel: VybesMainViewModel,
    onOpenAuthor: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val likedIds by viewModel.likedPostIds.collectAsStateWithLifecycle()
    val savedPosts by viewModel.savedPosts.collectAsStateWithLifecycle()
    val comments by viewModel.observeComments(post.id).collectAsStateWithLifecycle(initialValue = emptyList())

    val isOwn = post.authorId == viewModel.currentUserId
    val isLiked = likedIds.contains(post.id)
    val isSaved = savedPosts.any { it.postId == post.id }

    var showHeartBurst by remember { mutableStateOf(false) }
    var commentText by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }
    var showSendDmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(post.id) {
        viewModel.recordPostView(post)
    }

    LaunchedEffect(showHeartBurst) {
        if (showHeartBurst) {
            delay(650)
            showHeartBurst = false
        }
    }

    if (showEditDialog) {
        EditPostDialog(
            post = post,
            onDismiss = { showEditDialog = false },
            onSave = { newCaption, newLoc ->
                showEditDialog = false
                scope.launch {
                    viewModel.repo.updatePostAsAuthor(
                        postId = post.id,
                        caption = newCaption,
                        location = newLoc
                    ).onSuccess { viewModel.showMessage("Post updated") }
                }
            }
        )
    }

    if (showSendDmDialog) {
        SendPostToDmDialog(
            post = post,
            viewModel = viewModel,
            onExternalShare = {
                scope.launch { viewModel.repo.incrementPostShare(post.id) }
                MediaUtils.shareText(context, "@${post.authorUsername} on VYBES: ${post.caption}")
            },
            onDismiss = { showSendDmDialog = false }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.clickable {
                            onDismiss()
                            onOpenAuthor(post.authorId)
                        }
                    ) {
                        GradientAvatar(post.authorAvatarUrl, post.authorUsername, size = 38.dp)
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("@${post.authorUsername}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                if (post.authorVerified) VerifiedBadge(size = 15.dp)
                                if (post.pinned) {
                                    Icon(Icons.Rounded.PushPin, contentDescription = "Pinned", tint = ElectricGreen, modifier = Modifier.size(14.dp))
                                }
                            }
                            Text(
                                text = post.location.ifBlank { formatRelativeTime(post.createdAt) },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .pointerInput(post.id, isLiked) {
                            detectTapGestures(
                                onDoubleTap = {
                                    showHeartBurst = true
                                    if (!isLiked) viewModel.toggleLike(post)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    VybesMediaImage(
                        url = post.mediaUrl.ifBlank { post.trackAlbumArt },
                        contentDescription = post.caption,
                        modifier = Modifier.fillMaxSize(),
                        fallbackDrawable = R.drawable.img_vybes_hero_1796054990654
                    )
                    DoubleTapHeartOverlay(visible = showHeartBurst)
                }
            }

            if (post.trackTitle.isNotBlank()) {
                item {
                    VybesMusicTrackCard(
                        title = post.trackTitle,
                        artist = post.trackArtist,
                        albumArtUrl = post.trackAlbumArt,
                        compact = true,
                        onPlayClick = {
                            viewModel.playTrackInVybes(
                                viewModel.findCatalogTrack(post.trackTitle, post.trackArtist, post.trackSpotifyUrl)
                            )
                        }
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.toggleLike(post) }) {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Like",
                                tint = if (isLiked) RosePulse else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (!post.hideLikeCount || isOwn) {
                            Text("${post.likesCount}", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = "Comments", modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("${post.commentsCount}", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(10.dp))
                        Text("${post.viewsCount} views", style = MaterialTheme.typography.labelMedium, color = ElectricGreen)
                        Spacer(Modifier.width(6.dp))
                        IconButton(onClick = { showSendDmDialog = true }) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send in DM")
                        }
                    }
                    IconButton(onClick = { viewModel.toggleBookmark(post) }) {
                        Icon(
                            imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = "Save",
                            tint = if (isSaved) ElectricGreen else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (post.caption.isNotBlank()) {
                item {
                    Text(
                        text = "@${post.authorUsername}  ${post.caption}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }

            // Author Instagram Post Controls
            if (isOwn) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Post Controls", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { showEditDialog = true },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Edit", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            viewModel.repo.updatePostAsAuthor(postId = post.id, pinned = !post.pinned)
                                                .onSuccess { viewModel.showMessage(if (post.pinned) "Unpinned from profile" else "Pinned to profile") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (post.pinned) "Unpin" else "Pin", maxLines = 1)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            viewModel.repo.updatePostAsAuthor(postId = post.id, hideLikeCount = !post.hideLikeCount)
                                                .onSuccess { viewModel.showMessage(if (post.hideLikeCount) "Like count visible" else "Like count hidden") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (post.hideLikeCount) "Show Likes" else "Hide Likes", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            viewModel.repo.updatePostAsAuthor(postId = post.id, commentsDisabled = !post.commentsDisabled)
                                                .onSuccess { viewModel.showMessage(if (post.commentsDisabled) "Comments turned on" else "Comments turned off") }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.CommentsDisabled, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (post.commentsDisabled) "Enable Cmt" else "No Cmt", maxLines = 1)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val isArchived = post.status == "ARCHIVED"
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val next = if (isArchived) "ACTIVE" else "ARCHIVED"
                                            viewModel.repo.updatePostAsAuthor(postId = post.id, status = next)
                                                .onSuccess {
                                                    viewModel.showMessage(if (isArchived) "Restored to profile" else "Moved to Archive")
                                                    onDismiss()
                                                }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(if (isArchived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (isArchived) "Restore" else "Archive", maxLines = 1)
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            viewModel.repo.deletePost(post.id).onSuccess {
                                                viewModel.showMessage("Post deleted")
                                                onDismiss()
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = RosePulse, contentColor = Color.White),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Delete", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Comments section
            item {
                Text(
                    text = if (post.commentsDisabled) "Comments are turned off" else "Comments (${comments.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            if (!post.commentsDisabled) {
                items(comments, key = { it.id }) { comment ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GradientAvatar(comment.authorAvatarUrl, comment.authorUsername, size = 30.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("@${comment.authorUsername} • ${formatRelativeTime(comment.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(comment.text, style = MaterialTheme.typography.bodySmall)
                        }
                        if (comment.authorId == viewModel.currentUserId) {
                            IconButton(
                                onClick = {
                                    scope.launch { viewModel.repo.deleteComment(post.id, comment.id) }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete comment", tint = RosePulse, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = commentText,
                            onValueChange = { commentText = it },
                            placeholder = { Text("Add a comment…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            val me = myProfile ?: return@IconButton
                            if (commentText.isNotBlank()) {
                                scope.launch {
                                    viewModel.repo.addComment(me, post, commentText).onSuccess { commentText = "" }
                                }
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Post comment", tint = ElectricGreen)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CloseFriendsDialog(
    viewModel: VybesMainViewModel,
    onDismiss: () -> Unit
) {
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val privateSettings by viewModel.privateSettings.collectAsStateWithLifecycle()
    val profiles = (profilesState as? UiState.Success)?.data?.filter { it.userId != viewModel.currentUserId } ?: emptyList()
    val closeFriends = privateSettings?.closeFriendUids?.toSet() ?: emptySet()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Star, contentDescription = null, tint = ElectricGreen)
                Text("Close Friends (${closeFriends.size})")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Share Close Friends stories and notes exclusively with your selected circle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (profiles.isEmpty()) {
                    Text("Follow or connect with other users to add them to Close Friends.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                        items(profiles, key = { it.userId }) { user ->
                            val isClose = closeFriends.contains(user.userId)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.toggleCloseFriend(user.userId) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GradientAvatar(user.avatarUrl, user.username, size = 38.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Checkbox(
                                    checked = isClose,
                                    onCheckedChange = { viewModel.toggleCloseFriend(user.userId) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun CreateHighlightDialog(
    viewModel: VybesMainViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()

    var title by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var coverUri by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                MediaUtils.uriToCompressedDataUri(context, uri)?.let { coverUri = it }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Story Highlight") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GradientAvatar(
                        avatarUrl = coverUri,
                        contentDescription = "Highlight cover",
                        size = 56.dp,
                        hasRing = true
                    )
                    OutlinedButton(
                        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pick Cover Photo")
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(30) },
                    label = { Text("Highlight Title (e.g. Concerts, Travel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("highlight_title_input")
                )
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it.take(240) },
                    label = { Text("Highlight Story Text") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && !saving,
                onClick = {
                    val me = myProfile ?: return@Button
                    saving = true
                    scope.launch {
                        val effectiveCover = coverUri.ifBlank { MediaUtils.PRESET_HERO }
                        viewModel.socialRepo.createHighlight(
                            owner = me,
                            title = title,
                            coverUrl = effectiveCover,
                            caption = caption,
                            mediaUrls = listOf(effectiveCover)
                        ).onSuccess {
                            viewModel.showMessage("Story Highlight added to profile")
                            onDismiss()
                        }.onFailure {
                            viewModel.showMessage(it.localizedMessage ?: "Couldn't create highlight")
                        }
                        saving = false
                    }
                },
                modifier = Modifier.testTag("create_highlight_submit")
            ) {
                Text("Add Highlight")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun HighlightViewerDialog(
    highlight: StoryHighlight,
    isOwner: Boolean,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            VybesMediaImage(
                url = highlight.coverUrl.ifBlank { highlight.mediaUrls.firstOrNull().orEmpty() },
                contentDescription = highlight.title,
                modifier = Modifier.fillMaxSize(),
                fallbackDrawable = R.drawable.img_vybes_hero_1796054990654
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VybesGradients.DarkScrim)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 42.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(highlight.title, style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Bold)
                    Text("@${highlight.ownerUsername} • Highlight", style = MaterialTheme.typography.labelSmall, color = ElectricGreen)
                }
                Row {
                    if (isOwner) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete highlight", tint = RosePulse)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close highlight", tint = Color.White)
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomStart)
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (highlight.caption.isNotBlank()) {
                    Text(highlight.caption, style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
                if (highlight.trackTitle.isNotBlank()) {
                    VybesMusicTrackCard(
                        title = highlight.trackTitle,
                        artist = highlight.trackArtist,
                        compact = true
                    )
                }
            }
        }
    }
}

@Composable
fun FollowersFollowingDialog(
    title: String,
    users: List<UserProfile>,
    followingIds: Set<String>,
    currentUserId: String,
    onToggleFollow: (UserProfile) -> Unit,
    onSelectUser: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$title (${users.size})") },
        text = {
            if (users.isEmpty()) {
                Text("No accounts to display yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 300.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(users, key = { it.userId }) { user ->
                        val isFollowing = followingIds.contains(user.userId)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onSelectUser(user.userId)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GradientAvatar(user.avatarUrl, user.username, size = 40.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(user.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (user.verified) VerifiedBadge(size = 14.dp)
                                }
                                Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (user.userId != currentUserId) {
                                OutlinedButton(
                                    onClick = { onToggleFollow(user) },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(if (isFollowing) "Following" else "Follow", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
