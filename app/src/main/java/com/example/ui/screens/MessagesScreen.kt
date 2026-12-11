package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MediaUtils
import com.example.data.VybesMediaImage
import com.example.data.model.Conversation
import com.example.data.model.DirectMessage
import com.example.data.model.VybesTrack
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.FilterChip
import com.example.calling.CallMediaType
import com.example.data.model.UserNote
import com.example.ui.calling.GroupCallCreatorDialog
import com.example.ui.components.GradientAvatar
import com.example.ui.components.VybesMusicTrackCard
import com.example.ui.components.VybesTrackPickerDialog
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RosePulse
import com.example.ui.viewmodel.VybesMainViewModel
import kotlinx.coroutines.launch

@Composable
fun MessagesScreen(
    viewModel: VybesMainViewModel,
    initialConversationId: String? = null,
    importedInstagramArchiveCount: Int = 0,
    onOpenInstagramArchive: () -> Unit = {},
    onOpenCallHistory: () -> Unit = {},
    onBack: () -> Unit
) {
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val activeNotes by viewModel.activeNotes.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val conversations = (conversationsState as? UiState.Success)?.data ?: emptyList()
    val profiles = (profilesState as? UiState.Success)?.data?.filter { it.userId != viewModel.currentUserId } ?: emptyList()
    val myNote = activeNotes.firstOrNull { it.userId == viewModel.currentUserId }
    val friendNotes = activeNotes.filter { it.userId != viewModel.currentUserId }

    var selectedConversationId by remember(initialConversationId) { mutableStateOf(initialConversationId) }
    var searchQuery by remember { mutableStateOf("") }
    var showNewChatDialog by remember { mutableStateOf(false) }
    var showNewGroupCallDialog by remember { mutableStateOf(false) }
    var showNoteComposer by remember { mutableStateOf(false) }
    var replyingNote by remember { mutableStateOf<UserNote?>(null) }

    val activeConversation = conversations.firstOrNull { it.id == selectedConversationId }

    if (activeConversation != null) {
        ChatRoomView(
            conversation = activeConversation,
            viewModel = viewModel,
            onBack = {
                selectedConversationId = null
                if (initialConversationId != null) onBack()
            }
        )
        return
    }

    BackHandler(onBack = onBack)

    val filtered = remember(conversations, searchQuery) {
        if (searchQuery.isBlank()) conversations
        else conversations.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.lastMessageText.contains(searchQuery, ignoreCase = true) ||
                it.participantNames.any { n -> n.contains(searchQuery, ignoreCase = true) }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text("Direct Messages", style = MaterialTheme.typography.titleLarge)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onOpenCallHistory,
                        modifier = Modifier.testTag("messages_call_history_button")
                    ) {
                        Icon(Icons.Rounded.Call, contentDescription = "Call History & Privacy", tint = ElectricGreen)
                    }
                    IconButton(
                        onClick = { showNewGroupCallDialog = true },
                        modifier = Modifier.testTag("messages_group_call_button")
                    ) {
                        Icon(Icons.Rounded.Groups, contentDescription = "Start Group Call", tint = NeonPurple)
                    }
                    IconButton(
                        onClick = { showNewChatDialog = true },
                        modifier = Modifier.testTag("new_chat_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "New Chat", tint = ElectricGreen)
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search conversations…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            )

            if (importedInstagramArchiveCount > 0) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenInstagramArchive)
                        .testTag("open_instagram_dm_archive_banner"),
                    shape = RoundedCornerShape(14.dp),
                    color = NeonPurple.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = NeonPurple, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Instagram Private Archive ($importedInstagramArchiveCount read-only conversations)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Instagram 24-Hour Notes Bubble Carousel
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "my_note_bubble") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(86.dp)
                            .clickable { showNoteComposer = true }
                            .testTag("your_note_bubble")
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, if (myNote != null) ElectricGreen.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = myNote?.let {
                                    if (it.trackTitle.isNotBlank()) "🎵 ${it.trackTitle}" else it.text
                                } ?: "Drop a Note…",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        GradientAvatar(
                            avatarUrl = myProfile?.avatarUrl.orEmpty(),
                            contentDescription = "Your note",
                            size = 54.dp,
                            hasRing = myNote != null
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("Your Note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                items(friendNotes, key = { it.userId }) { note ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(86.dp)
                            .clickable { replyingNote = note }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = NeonPurple.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = buildString {
                                    if (note.text.isNotBlank()) append(note.text)
                                    if (note.trackTitle.isNotBlank()) {
                                        if (isNotEmpty()) append(" · ")
                                        append("🎵 ${note.trackTitle}")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        GradientAvatar(
                            avatarUrl = note.avatarUrl,
                            contentDescription = note.username,
                            size = 54.dp,
                            hasRing = true
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("@${note.username}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.padding(16.dp)) {
                    VybesEmptyState(
                        icon = Icons.AutoMirrored.Rounded.Chat,
                        title = "No messages yet",
                        subtitle = "Start a 1-to-1 chat or group conversation and share VYBES MUSIC tracks in real time.",
                        actionLabel = "New Conversation",
                        onAction = { showNewChatDialog = true }
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.id }) { conv ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedConversationId = conv.id }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (conv.groupChat) NeonPurple.copy(alpha = 0.2f) else ElectricGreen.copy(alpha = 0.16f),
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (conv.groupChat) Icons.Rounded.Groups else Icons.AutoMirrored.Rounded.Chat,
                                            contentDescription = null,
                                            tint = if (conv.groupChat) NeonPurple else ElectricGreen
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(conv.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            formatRelativeTime(conv.updatedAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = if (conv.typingUid.isNotBlank() && conv.typingUid != viewModel.currentUserId) "typing…" else conv.lastMessageText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (conv.typingUid.isNotBlank() && conv.typingUid != viewModel.currentUserId) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewChatDialog) {
        var selectedUids by remember { mutableStateOf<Set<String>>(emptySet()) }
        var groupName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewChatDialog = false },
            title = { Text("New Chat or Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selectedUids.size > 1) {
                        OutlinedTextField(
                            value = groupName,
                            onValueChange = { groupName = it },
                            label = { Text("Group Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (profiles.isEmpty()) {
                        Text("No other Vybes users found yet. Invite friends to join!", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(modifier = Modifier.height(220.dp)) {
                            items(profiles, key = { it.userId }) { user ->
                                val checked = selectedUids.contains(user.userId)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedUids = if (checked) selectedUids - user.userId else selectedUids + user.userId
                                        }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = {
                                        selectedUids = if (it) selectedUids + user.userId else selectedUids - user.userId
                                    })
                                    Column {
                                        Text(user.displayName, style = MaterialTheme.typography.titleSmall)
                                        Text("@${user.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val me = myProfile ?: return@Button
                        val chosen = profiles.filter { selectedUids.contains(it.userId) }
                        scope.launch {
                            viewModel.socialRepo.createOrGetConversation(me, chosen, groupName)
                                .onSuccess { convId ->
                                    showNewChatDialog = false
                                    selectedConversationId = convId
                                }.onFailure { viewModel.showMessage(it.localizedMessage ?: "Unable to start chat") }
                        }
                    },
                    enabled = selectedUids.isNotEmpty()
                ) { Text("Start Chat") }
            },
            dismissButton = { TextButton(onClick = { showNewChatDialog = false }) { Text("Cancel") } }
        )
    }

    if (showNewGroupCallDialog) {
        GroupCallCreatorDialog(
            profiles = profiles,
            onStartGroupCall = { title, selected, mediaType ->
                showNewGroupCallDialog = false
                viewModel.startGroupCall(null, title, selected, mediaType)
            },
            onDismiss = { showNewGroupCallDialog = false }
        )
    }

    if (showNoteComposer) {
        var noteText by remember(myNote) { mutableStateOf(myNote?.text.orEmpty()) }
        var noteTrack by remember(myNote) { mutableStateOf(myNote?.trackTitle.orEmpty()) }
        var noteArtist by remember(myNote) { mutableStateOf(myNote?.trackArtist.orEmpty()) }
        var noteVis by remember(myNote) { mutableStateOf(myNote?.visibility ?: "FOLLOWERS") }
        AlertDialog(
            onDismissRequest = { showNoteComposer = false },
            title = { Text("24-Hour Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Share a quick thought or song with friends for 24 hours.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it.take(60) },
                        label = { Text("Share a thought (${noteText.length}/60)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("note_text_input")
                    )
                    OutlinedTextField(
                        value = noteTrack,
                        onValueChange = { noteTrack = it.take(100) },
                        label = { Text("Song title (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (noteTrack.isNotBlank()) {
                        OutlinedTextField(
                            value = noteArtist,
                            onValueChange = { noteArtist = it.take(100) },
                            label = { Text("Artist") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("FOLLOWERS" to "Followers", "CLOSE_FRIENDS" to "Close Friends").forEach { (k, lbl) ->
                            FilterChip(selected = noteVis == k, onClick = { noteVis = k }, label = { Text(lbl) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = noteText.isNotBlank() || noteTrack.isNotBlank(),
                    onClick = {
                        val me = myProfile ?: return@Button
                        scope.launch {
                            viewModel.socialRepo.upsertMyNote(
                                profile = me,
                                text = noteText,
                                visibility = noteVis,
                                trackTitle = noteTrack,
                                trackArtist = noteArtist
                            ).onSuccess {
                                viewModel.showMessage("Note live for 24h")
                                showNoteComposer = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("publish_note_button")
                ) { Text("Share Note") }
            },
            dismissButton = {
                Row {
                    if (myNote != null) {
                        TextButton(onClick = {
                            scope.launch {
                                viewModel.socialRepo.deleteMyNote().onSuccess {
                                    viewModel.showMessage("Note removed")
                                    showNoteComposer = false
                                }
                            }
                        }) { Text("Delete", color = RosePulse) }
                    }
                    TextButton(onClick = { showNoteComposer = false }) { Text("Cancel") }
                }
            }
        )
    }

    replyingNote?.let { note ->
        var quickReply by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { replyingNote = null },
            title = { Text("@${note.username}'s Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(note.text.ifBlank { "🎵 ${note.trackTitle} — ${note.trackArtist}" }, style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = quickReply,
                        onValueChange = { quickReply = it },
                        label = { Text("Reply in DM…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = quickReply.isNotBlank(),
                    onClick = {
                        val me = myProfile ?: return@Button
                        val targetProfile = profiles.firstOrNull { it.userId == note.userId } ?: UserProfile(
                            userId = note.userId,
                            username = note.username,
                            displayName = note.username,
                            avatarUrl = note.avatarUrl
                        )
                        scope.launch {
                            viewModel.socialRepo.createOrGetConversation(me, listOf(targetProfile)).onSuccess { convId ->
                                val conv = Conversation(
                                    id = convId,
                                    participantUids = listOf(me.userId, note.userId).sorted(),
                                    participantNames = listOf(me.username, note.username)
                                )
                                viewModel.socialRepo.sendDirectMessage(
                                    conversation = conv,
                                    sender = me,
                                    text = quickReply.trim(),
                                    replyToText = "Note: ${note.text.ifBlank { note.trackTitle }}"
                                ).onSuccess {
                                    replyingNote = null
                                    selectedConversationId = convId
                                }
                            }
                        }
                    }
                ) { Text("Send Reply") }
            },
            dismissButton = { TextButton(onClick = { replyingNote = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun ChatRoomView(
    conversation: Conversation,
    viewModel: VybesMainViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val catalogTracks by viewModel.catalogTracks.collectAsStateWithLifecycle()
    val messages by viewModel.observeDirectMessages(conversation.id).collectAsStateWithLifecycle(initialValue = emptyList())
    val messagingPaused = !appConfig.allowMessaging && !isAdmin

    val peerProfile = remember(profilesState, conversation, viewModel.currentUserId) {
        val peerUid = conversation.participantUids.firstOrNull { it != viewModel.currentUserId }.orEmpty()
        val found = (profilesState as? UiState.Success)?.data?.firstOrNull { it.userId == peerUid }
        found ?: if (peerUid.isNotBlank()) {
            UserProfile(
                userId = peerUid,
                username = conversation.participantNames.firstOrNull { it != myProfile?.username }.orEmpty().ifBlank { conversation.title },
                displayName = conversation.title
            )
        } else null
    }

    var inputText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<DirectMessage?>(null) }
    var attachedTrack by remember { mutableStateOf<VybesTrack?>(null) }
    var showTrackPicker by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val me = myProfile ?: return@rememberLauncherForActivityResult
            scope.launch {
                val compressed = MediaUtils.uriToCompressedDataUri(context, uri)
                if (compressed != null) {
                    viewModel.socialRepo.sendDirectMessage(
                        conversation = conversation,
                        sender = me,
                        text = "",
                        mediaUrl = compressed
                    )
                }
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Header with Instagram-style Voice & Video Call buttons
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(conversation.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (conversation.typingUid.isNotBlank() && conversation.typingUid != viewModel.currentUserId) {
                            "typing…"
                        } else {
                            conversation.participantNames.joinToString(", ") { "@$it" }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val groupTargets = remember(profilesState, conversation, viewModel.currentUserId) {
                    val byId = (profilesState as? UiState.Success)?.data?.associateBy { it.userId } ?: emptyMap()
                    conversation.participantUids
                        .filter { it != viewModel.currentUserId }
                        .map { uid ->
                            byId[uid] ?: UserProfile(userId = uid, username = uid.take(10), displayName = uid.take(10))
                        }
                }
                if ((peerProfile != null || groupTargets.isNotEmpty()) && !messagingPaused) {
                    IconButton(
                        onClick = {
                            if (conversation.groupChat && groupTargets.size > 1) {
                                viewModel.startGroupCall(conversation.id, conversation.title, groupTargets, CallMediaType.VOICE)
                            } else if (peerProfile != null) {
                                viewModel.startCall(conversation, peerProfile, "VOICE")
                            }
                        },
                        modifier = Modifier.testTag("start_voice_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = if (conversation.groupChat) "Group Voice Call" else "Voice Call",
                            tint = ElectricGreen
                        )
                    }
                    IconButton(
                        onClick = {
                            if (conversation.groupChat && groupTargets.size > 1) {
                                viewModel.startGroupCall(conversation.id, conversation.title, groupTargets, CallMediaType.VIDEO)
                            } else if (peerProfile != null) {
                                viewModel.startCall(conversation, peerProfile, "VIDEO")
                            }
                        },
                        modifier = Modifier.testTag("start_video_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = if (conversation.groupChat) "Group Video Call" else "Video Call",
                            tint = NeonPurple
                        )
                    }
                }
            }

            // Messages list
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isMine = msg.senderId == viewModel.currentUserId
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isMine) NeonPurple.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, if (isMine) NeonPurple.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier.widthIn(max = 290.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!isMine) {
                                    Text("@${msg.senderUsername}", style = MaterialTheme.typography.labelSmall, color = ElectricGreen)
                                }
                                if (msg.replyToText.isNotBlank()) {
                                    Surface(shape = RoundedCornerShape(8.dp), color = Color.Black.copy(alpha = 0.25f)) {
                                        Text(
                                            "Replying to: ${msg.replyToText}",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(6.dp),
                                            maxLines = 2
                                        )
                                    }
                                }
                                if (msg.mediaUrl.isNotBlank() && !msg.deleted) {
                                    VybesMediaImage(
                                        url = msg.mediaUrl,
                                        contentDescription = "Shared photo",
                                        modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp))
                                    )
                                }
                                if (msg.voiceNoteSeconds > 0 && !msg.deleted) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = ElectricGreen)
                                        Text("Voice Note · 0:${msg.voiceNoteSeconds.toString().padStart(2, '0')}", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                                if (msg.trackTitle.isNotBlank() && !msg.deleted) {
                                    VybesMusicTrackCard(
                                        title = msg.trackTitle,
                                        artist = msg.trackArtist,
                                        albumArtUrl = msg.trackAlbumArt,
                                        compact = true,
                                        onPlayClick = {
                                            viewModel.playTrackInVybes(
                                                viewModel.findCatalogTrack(msg.trackTitle, msg.trackArtist, msg.trackSpotifyUrl)
                                            )
                                        }
                                    )
                                }
                                if (msg.text.isNotBlank()) {
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontStyle = if (msg.deleted) FontStyle.Italic else FontStyle.Normal
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(formatRelativeTime(msg.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (isMine) {
                                            Icon(Icons.Rounded.DoneAll, contentDescription = "Read receipt", tint = ElectricGreen, modifier = Modifier.size(14.dp))
                                        }
                                        if (msg.reaction.isNotBlank()) {
                                            Text(msg.reaction, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    if (!msg.deleted) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                "❤️",
                                                modifier = Modifier.clickable {
                                                    scope.launch { viewModel.socialRepo.reactToMessage(conversation.id, msg.id, "❤️") }
                                                }
                                            )
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Reply,
                                                contentDescription = "Reply",
                                                modifier = Modifier.size(16.dp).clickable { replyTarget = msg }
                                            )
                                            if (isMine) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Delete,
                                                    contentDescription = "Delete message",
                                                    modifier = Modifier.size(16.dp).clickable {
                                                        scope.launch { viewModel.socialRepo.deleteMessageSoft(conversation.id, msg.id) }
                                                    }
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

            // Reply / Track Attachment Preview
            replyTarget?.let { target ->
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Replying to @${target.senderUsername}: ${target.text.take(40)}", style = MaterialTheme.typography.labelSmall)
                        IconButton(onClick = { replyTarget = null }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel reply", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            attachedTrack?.let { track ->
                Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    VybesMusicTrackCard(title = track.title, artist = track.artistName, albumArtUrl = track.artworkUrl, compact = true)
                }
            }

            // Composer Bar
            if (messagingPaused) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "Direct messaging is temporarily paused by the VYBES team.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Send photo")
                    }
                    IconButton(onClick = { showTrackPicker = true }) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = "Share VYBES MUSIC track", tint = ElectricGreen)
                    }
                    IconButton(onClick = {
                        val me = myProfile ?: return@IconButton
                        scope.launch {
                            viewModel.socialRepo.sendDirectMessage(conversation = conversation, sender = me, text = "", voiceNoteSeconds = 8L)
                        }
                    }) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Send quick voice note")
                    }
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = {
                            inputText = it
                            scope.launch { viewModel.socialRepo.setTypingStatus(conversation.id, it.isNotBlank()) }
                        },
                        placeholder = { Text("Message…") },
                        singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.weight(1f).testTag("dm_message_input")
                    )
                    IconButton(
                        onClick = {
                            val me = myProfile ?: return@IconButton
                            if (inputText.isNotBlank() || attachedTrack != null) {
                                scope.launch {
                                    viewModel.socialRepo.sendDirectMessage(
                                        conversation = conversation,
                                        sender = me,
                                        text = inputText,
                                        trackTitle = attachedTrack?.title.orEmpty(),
                                        trackArtist = attachedTrack?.artistName.orEmpty(),
                                        trackAlbumArt = attachedTrack?.artworkUrl.orEmpty(),
                                        trackSpotifyUrl = attachedTrack?.audioUrl.orEmpty(),
                                        replyToText = replyTarget?.text.orEmpty()
                                    ).onSuccess {
                                        inputText = ""
                                        attachedTrack = null
                                        replyTarget = null
                                    }
                                }
                            }
                        },
                        modifier = Modifier.testTag("dm_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send message", tint = ElectricGreen)
                    }
                }
            }
        }
    }

    if (showTrackPicker) {
        VybesTrackPickerDialog(
            catalogTracks = catalogTracks,
            onSelect = { attachedTrack = it },
            onDismiss = { showTrackPicker = false },
            onRemoteSearch = viewModel::searchTracksLiveForPicker
        )
    }
}
