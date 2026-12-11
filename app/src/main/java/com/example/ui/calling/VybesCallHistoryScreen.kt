package com.example.ui.calling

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.calling.CallHistoryEntry
import com.example.calling.CallMediaType
import com.example.calling.CallPrivacySettings
import com.example.calling.E2EEAssessment
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.ui.components.GradientAvatar
import com.example.ui.components.VybesEmptyState
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RosePulse
import com.example.ui.viewmodel.VybesMainViewModel

@Composable
fun VybesCallHistoryScreen(
    viewModel: VybesMainViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val history by viewModel.callHistory.collectAsStateWithLifecycle()
    val privacy by viewModel.callPrivacySettings.collectAsStateWithLifecycle()
    val profilesState by viewModel.profilesState.collectAsStateWithLifecycle()
    val profiles = remember(profilesState, viewModel.currentUserId) {
        (profilesState as? UiState.Success)?.data?.filter { it.userId != viewModel.currentUserId } ?: emptyList()
    }
    val profilesById = remember(profiles) { profiles.associateBy { it.userId } }

    var activeFilter by remember { mutableStateOf("ALL") }
    var showPrivacySection by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showNewGroupCallDialog by remember { mutableStateOf(false) }

    val filteredHistory = remember(history, activeFilter) {
        when (activeFilter) {
            "MISSED" -> history.filter { it.outcome == "MISSED" || it.outcome == "REJECTED" }
            "INCOMING" -> history.filter { it.direction == "INCOMING" }
            "OUTGOING" -> history.filter { it.direction == "OUTGOING" }
            "GROUP" -> history.filter { it.mode == "GROUP" }
            else -> history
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("call_history_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column {
                        Text("Calls & Privacy", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "${history.size} call records",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = { showNewGroupCallDialog = true },
                        modifier = Modifier.testTag("new_group_call_button")
                    ) {
                        Icon(Icons.Rounded.Groups, contentDescription = "Start group call", tint = ElectricGreen)
                    }
                    IconButton(
                        onClick = { showPrivacySection = !showPrivacySection },
                        modifier = Modifier.testTag("call_privacy_toggle_button")
                    ) {
                        Icon(
                            Icons.Rounded.PrivacyTip,
                            contentDescription = "Call privacy settings",
                            tint = if (showPrivacySection) NeonPurple else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (history.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.testTag("clear_call_history_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear call history", tint = RosePulse)
                        }
                    }
                }
            }

            if (showPrivacySection) {
                CallPrivacySettingsCard(
                    settings = privacy,
                    onSave = { updated -> viewModel.saveCallPrivacySettings(updated) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("ALL" to "All", "MISSED" to "Missed", "INCOMING" to "Incoming", "OUTGOING" to "Outgoing", "GROUP" to "Group").forEach { (key, label) ->
                    item(key = key) {
                        FilterChip(
                            selected = activeFilter == key,
                            onClick = { activeFilter = key },
                            label = { Text(label) }
                        )
                    }
                }
            }

            if (filteredHistory.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    VybesEmptyState(
                        title = "No call history yet",
                        subtitle = "Start a voice, video, or group call from Direct Messages or tap the Group Call button above."
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredHistory, key = { it.id }) { entry ->
                        CallHistoryRow(
                            entry = entry,
                            onVoiceCallback = {
                                val targets = entry.participantUids.filter { it != viewModel.currentUserId }.mapNotNull { profilesById[it] }
                                if (entry.mode == "GROUP" && targets.isNotEmpty()) {
                                    viewModel.startGroupCall(entry.conversationId.ifBlank { null }, entry.peerName, targets, CallMediaType.VOICE)
                                } else if (targets.isNotEmpty()) {
                                    viewModel.startDirectCall(entry.conversationId.ifBlank { null }, targets.first(), CallMediaType.VOICE)
                                }
                            },
                            onVideoCallback = {
                                val targets = entry.participantUids.filter { it != viewModel.currentUserId }.mapNotNull { profilesById[it] }
                                if (entry.mode == "GROUP" && targets.isNotEmpty()) {
                                    viewModel.startGroupCall(entry.conversationId.ifBlank { null }, entry.peerName, targets, CallMediaType.VIDEO)
                                } else if (targets.isNotEmpty()) {
                                    viewModel.startDirectCall(entry.conversationId.ifBlank { null }, targets.first(), CallMediaType.VIDEO)
                                }
                            },
                            onDelete = { viewModel.deleteCallHistoryEntry(entry.id) }
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear All Call History?") },
            text = { Text("This permanently deletes all ${history.size} call records from your account.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllCallHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RosePulse)
                ) { Text("Clear History") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") } }
        )
    }

    if (showNewGroupCallDialog) {
        GroupCallCreatorDialog(
            profiles = profiles,
            onDismiss = { showNewGroupCallDialog = false },
            onStartGroupCall = { title, selected, mediaType ->
                showNewGroupCallDialog = false
                viewModel.startGroupCall(null, title, selected, mediaType)
            }
        )
    }
}

@Composable
private fun CallHistoryRow(
    entry: CallHistoryEntry,
    onVoiceCallback: () -> Unit,
    onVideoCallback: () -> Unit,
    onDelete: () -> Unit
) {
    val isMissed = entry.outcome == "MISSED" || entry.outcome == "REJECTED"
    val directionIcon = when {
        isMissed -> Icons.AutoMirrored.Rounded.CallMissed
        entry.direction == "INCOMING" -> Icons.AutoMirrored.Rounded.CallReceived
        else -> Icons.AutoMirrored.Rounded.CallMade
    }
    val durationLabel = if (entry.durationSeconds > 0L) {
        "%02d:%02d".format(entry.durationSeconds / 60, entry.durationSeconds % 60)
    } else {
        entry.outcome.lowercase().replaceFirstChar { it.uppercase() }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GradientAvatar(entry.peerAvatarUrl, entry.peerName, size = 44.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.peerName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isMissed) RosePulse else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = directionIcon,
                        contentDescription = entry.direction,
                        tint = if (isMissed) RosePulse else ElectricGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = buildString {
                            append(if (entry.mode == "GROUP") "Group " else "")
                            append(if (entry.callType == "VIDEO") "Video" else "Voice")
                            append(" • $durationLabel • ${formatRelativeTime(entry.startedAt)}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onVoiceCallback) {
                Icon(Icons.Rounded.Call, contentDescription = "Voice call back", tint = ElectricGreen)
            }
            IconButton(onClick = onVideoCallback) {
                Icon(Icons.Rounded.Videocam, contentDescription = "Video call back", tint = NeonPurple)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete record", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CallPrivacySettingsCard(
    settings: CallPrivacySettings,
    onSave: (CallPrivacySettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val e2ee = remember { E2EEAssessment() }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Calling Privacy & Anti-Spam", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Who can call you", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("EVERYONE" to "Everyone", "FOLLOWERS" to "Followers", "CONTACTS_ONLY" to "Contacts", "NOBODY" to "Nobody").forEach { (value, label) ->
                    item(key = value) {
                        FilterChip(
                            selected = settings.allowCallsFrom == value,
                            onClick = { onSave(settings.copy(allowCallsFrom = value)) },
                            label = { Text(label) }
                        )
                    }
                }
            }

            PrivacySwitchRow("Silence Unknown Callers", "Suppress ringtone from non-followers", settings.silenceUnknownCallers) {
                onSave(settings.copy(silenceUnknownCallers = it))
            }
            PrivacySwitchRow("Always Relay Calls via TURN", "Hide IP address from direct peers (higher latency)", settings.relayCallsThroughTurn) {
                onSave(settings.copy(relayCallsThroughTurn = it))
            }
            PrivacySwitchRow("Allow Group Call Invitations", "Let friends invite you into group rooms", settings.allowGroupInvites) {
                onSave(settings.copy(allowGroupInvites = it))
            }
            PrivacySwitchRow("Anti-Spam Burst Protection", "Block repeated rapid incoming calls", settings.spamProtectionEnabled) {
                onSave(settings.copy(spamProtectionEnabled = it))
            }

            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = ElectricGreen, modifier = Modifier.size(16.dp))
                Text(e2ee.transportEncryption, style = MaterialTheme.typography.labelSmall, color = ElectricGreen, fontWeight = FontWeight.Bold)
            }
            Text(e2ee.summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PrivacySwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun GroupCallCreatorDialog(
    profiles: List<UserProfile>,
    onDismiss: () -> Unit,
    onStartGroupCall: (title: String, selected: List<UserProfile>, callType: CallMediaType) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var callType by remember { mutableStateOf(CallMediaType.VIDEO) }
    val selectedIds = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Group Call") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Room name (e.g. Late Night Studio)…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = callType == CallMediaType.VOICE,
                        onClick = { callType = CallMediaType.VOICE },
                        label = { Text("Voice Call") }
                    )
                    FilterChip(
                        selected = callType == CallMediaType.VIDEO,
                        onClick = { callType = CallMediaType.VIDEO },
                        label = { Text("Video Call") }
                    )
                }
                Text(
                    "Select participants (${selectedIds.size}/15):",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricGreen
                )
                if (profiles.isEmpty()) {
                    Text("No other signed-in VYBES users available yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(profiles, key = { it.userId }) { user ->
                            val checked = user.userId in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) selectedIds.remove(user.userId)
                                        else if (selectedIds.size < 15) selectedIds.add(user.userId)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        if (isChecked && selectedIds.size < 15 && !checked) selectedIds.add(user.userId)
                                        else if (!isChecked) selectedIds.remove(user.userId)
                                    }
                                )
                                GradientAvatar(user.avatarUrl, user.username, size = 32.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                enabled = selectedIds.isNotEmpty(),
                onClick = {
                    val chosen = profiles.filter { it.userId in selectedIds }
                    onStartGroupCall(title.ifBlank { "Group Call (${chosen.size + 1})" }, chosen, callType)
                },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = ObsidianBlack)
            ) { Text("Start Call", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
