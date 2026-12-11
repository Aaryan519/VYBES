package com.example.ui.calling

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.calling.AudioOutputRoute
import com.example.calling.CallConnectionState
import com.example.calling.CallLayoutMode
import com.example.calling.CallNetworkQuality
import com.example.calling.CallParticipantState
import com.example.calling.VybesCallManager
import com.example.data.model.UserProfile
import com.example.ui.components.GradientAvatar
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RosePulse

/**
 * Complete Instagram-inspired Active Call Experience supporting:
 * - 1:1 Voice & Video calls with live WebRTC SurfaceViewRenderer remote + PiP local feed
 * - Group Calls with Grid & Speaker layouts + Active Speaker detection highlight
 * - Live Screen Sharing via MediaProjectionManager
 * - Minimize to floating Mini-Player while navigating VYBES
 * - Network quality telemetry badge, DTLS-SRTP indicator, Participants/Invite & Host controls, and Abuse Reporting
 */
@Composable
fun VybesActiveCallScreen(
    callManager: VybesCallManager,
    allProfiles: List<UserProfile>,
    currentUserId: String
) {
    val state by callManager.uiState.collectAsStateWithLifecycle()
    val localVideoTrack by callManager.localVideoTrack.collectAsStateWithLifecycle()
    val remoteVideoTracks by callManager.remoteVideoTracks.collectAsStateWithLifecycle()
    val room = state.activeRoom ?: return

    val context = LocalContext.current
    val isHost = room.hostId == currentUserId

    // Back press minimizes call into the floating mini-player instead of hanging up
    BackHandler {
        callManager.setMinimized(true)
    }

    val requiredPermissions = remember(room.isVideoCall) {
        if (room.isVideoCall) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO)
    }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        micGranted = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        cameraGranted = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (cameraGranted && state.isCameraEnabled) {
            callManager.rtcEngine.startCameraCapture(state.isFrontCamera)
        }
    }

    LaunchedEffect(room.id) {
        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    // Real Android MediaProjection screen-sharing permission launcher
    val screenShareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) {
            callManager.startScreenShare(data)
        }
    }

    var showParticipantsDialog by remember { mutableStateOf(false) }
    var showNetworkDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showEndOptionsDialog by remember { mutableStateOf(false) }

    val formattedDuration = remember(state.elapsedSeconds, state.connectionState) {
        if (state.connectionState == CallConnectionState.CONNECTED || state.elapsedSeconds > 0L) {
            val m = state.elapsedSeconds / 60
            val s = state.elapsedSeconds % 60
            "%02d:%02d".format(m, s)
        } else {
            state.connectionState.label
        }
    }

    val qualityColor = when (state.networkStats.quality) {
        CallNetworkQuality.EXCELLENT, CallNetworkQuality.GOOD -> ElectricGreen
        CallNetworkQuality.FAIR -> AmberGlow
        CallNetworkQuality.POOR, CallNetworkQuality.DISCONNECTED -> RosePulse
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF140D2A), ObsidianBlack, Color(0xFF0A1412)))
            )
            .testTag("vybes_active_call_screen")
    ) {
        // 1. Primary Media Stage (1:1 Video / Remote Screen Share / Group Grid or Speaker)
        val eglContext = callManager.sharedEglContext
        if (room.isGroupCall) {
            GroupCallMediaStage(
                participants = state.participants,
                layoutMode = state.layoutMode,
                activeSpeakerUid = state.activeSpeakerUid,
                remoteScreenShareUid = state.remoteScreenShareUid,
                localVideoTrack = localVideoTrack,
                remoteVideoTracks = remoteVideoTracks,
                eglContext = eglContext,
                isFrontCamera = state.isFrontCamera,
                isLocalCameraOn = state.isCameraEnabled || state.isScreenSharing,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 86.dp, bottom = 128.dp, start = 12.dp, end = 12.dp)
            )
        } else {
            val peer = state.participants.firstOrNull { !it.isLocal }
            val remoteTrack = peer?.uid?.let { remoteVideoTracks[it] }
            if (remoteTrack != null && eglContext != null) {
                WebRtcVideoSurface(
                    videoTrack = remoteTrack,
                    eglContext = eglContext,
                    mirror = false,
                    modifier = Modifier.fillMaxSize()
                )
            } else if ((state.isCameraEnabled || state.isScreenSharing) && localVideoTrack != null && eglContext != null) {
                WebRtcVideoSurface(
                    videoTrack = localVideoTrack,
                    eglContext = eglContext,
                    mirror = state.isFrontCamera && !state.isScreenSharing,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Voice call / camera-off stage
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        GradientAvatar(
                            avatarUrl = peer?.avatarUrl ?: room.hostAvatarUrl,
                            contentDescription = peer?.username ?: room.roomTitle,
                            size = 138.dp
                        )
                        Text(
                            text = peer?.let { "@${it.username}" } ?: room.roomTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = if (state.isScreenSharing) "Sharing your screen…" else formattedDuration,
                            style = MaterialTheme.typography.bodyLarge,
                            color = ElectricGreen
                        )
                    }
                }
            }

            // Picture-in-Picture Local Preview for 1:1 Video when remote video is active
            if (remoteTrack != null && (state.isCameraEnabled || state.isScreenSharing) && localVideoTrack != null && eglContext != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, ElectricGreen.copy(alpha = 0.7f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 88.dp, end = 14.dp)
                        .size(width = 108.dp, height = 154.dp)
                ) {
                    WebRtcVideoSurface(
                        videoTrack = localVideoTrack,
                        eglContext = eglContext,
                        mirror = state.isFrontCamera && !state.isScreenSharing,
                        zOrderMediaOverlay = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Readability scrims for top & bottom controls
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(175.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
        )

        // 2. Top Call Header (Minimize, Title/Timer, Quality Badge, Layout/Participants/Report)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { callManager.setMinimized(true) },
                    modifier = Modifier.testTag("call_minimize_button")
                ) {
                    Icon(Icons.Rounded.CloseFullscreen, contentDescription = "Minimize to mini-player", tint = Color.White)
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = room.roomTitle.ifBlank { "@${room.hostUsername}" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showNetworkDialog = true }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                            .testTag("call_network_quality_badge")
                    ) {
                        Icon(
                            Icons.Rounded.SignalCellularAlt,
                            contentDescription = "Network quality",
                            tint = qualityColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "$formattedDuration • ${state.networkStats.quality.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = qualityColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (room.isGroupCall) {
                        IconButton(
                            onClick = { callManager.toggleLayoutMode() },
                            modifier = Modifier.testTag("call_layout_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (state.layoutMode == CallLayoutMode.GRID) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                                contentDescription = "Switch grid or speaker layout",
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(
                        onClick = { showParticipantsDialog = true },
                        modifier = Modifier.testTag("call_participants_button")
                    ) {
                        Icon(Icons.Rounded.Groups, contentDescription = "Participants and invites", tint = ElectricGreen)
                    }
                    IconButton(
                        onClick = { showReportDialog = true },
                        modifier = Modifier.testTag("call_report_button")
                    ) {
                        Icon(Icons.Rounded.Flag, contentDescription = "Report call abuse", tint = Color.White.copy(alpha = 0.78f))
                    }
                }
            }

            if (state.statusNotice != null || state.isScreenSharing || !micGranted) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, if (state.isScreenSharing) ElectricGreen else NeonPurple),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when {
                                !micGranted -> "Microphone permission required for live voice."
                                state.isScreenSharing -> "Screen sharing live to ${room.activeParticipantUids.size.coerceAtLeast(1)} participants"
                                else -> state.statusNotice.orEmpty()
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                        if (!micGranted) {
                            Text(
                                text = "Grant",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricGreen,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { permissionLauncher.launch(requiredPermissions) }
                            )
                        } else if (state.isScreenSharing) {
                            Text(
                                text = "Stop",
                                style = MaterialTheme.typography.labelSmall,
                                color = RosePulse,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { callManager.stopScreenShare() }
                            )
                        }
                    }
                }
            }
        }

        // 3. Bottom Instagram-Style Controls Dock
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = Color(0xCC120F22),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallDockButton(
                    icon = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = if (state.isMuted) "Unmute" else "Mute",
                    active = state.isMuted,
                    tag = "call_mute_button",
                    onClick = { callManager.toggleMute() }
                )

                CallDockButton(
                    icon = if (state.isCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                    label = if (state.isCameraEnabled) "Cam On" else "Cam Off",
                    active = !state.isCameraEnabled,
                    tag = "call_camera_button",
                    onClick = {
                        if (!cameraGranted) {
                            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                        } else {
                            callManager.toggleCamera()
                        }
                    }
                )

                if (state.isCameraEnabled) {
                    CallDockButton(
                        icon = Icons.Rounded.Cameraswitch,
                        label = "Flip",
                        active = false,
                        tag = "call_flip_camera_button",
                        onClick = { callManager.flipCamera() }
                    )
                }

                CallDockButton(
                    icon = if (state.isScreenSharing) Icons.Rounded.StopScreenShare else Icons.Rounded.ScreenShare,
                    label = if (state.isScreenSharing) "Stop" else "Share",
                    active = state.isScreenSharing,
                    tag = "call_screen_share_button",
                    onClick = {
                        if (state.isScreenSharing) {
                            callManager.stopScreenShare()
                        } else {
                            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                            if (mgr != null) {
                                screenShareLauncher.launch(mgr.createScreenCaptureIntent())
                            }
                        }
                    }
                )

                CallDockButton(
                    icon = when (state.audioRoute) {
                        AudioOutputRoute.SPEAKER -> Icons.Rounded.VolumeUp
                        AudioOutputRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                        AudioOutputRoute.WIRED_HEADSET -> Icons.Rounded.Headset
                        AudioOutputRoute.EARPIECE -> Icons.Rounded.PhoneInTalk
                    },
                    label = state.audioRoute.label,
                    active = state.audioRoute == AudioOutputRoute.SPEAKER,
                    tag = "call_audio_route_button",
                    onClick = { callManager.cycleAudioRoute() }
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = RosePulse,
                        modifier = Modifier
                            .size(54.dp)
                            .clickable {
                                if (room.isGroupCall && isHost && room.activeParticipantUids.size > 1) {
                                    showEndOptionsDialog = true
                                } else {
                                    callManager.leaveOrEndCurrentCall(forceEndForAll = !room.isGroupCall)
                                }
                            }
                            .testTag("end_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.CallEnd, contentDescription = "End Call", tint = Color.White, modifier = Modifier.size(26.dp))
                        }
                    }
                    Text("End", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }
        }
    }

    // Participants, Invite & Host Controls Dialog
    if (showParticipantsDialog) {
        val invitableFriends = remember(allProfiles, room.participantUids) {
            allProfiles.filter { it.userId != currentUserId && it.userId !in room.participantUids }.take(25)
        }
        AlertDialog(
            onDismissRequest = { showParticipantsDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Participants (${state.participants.size}/${room.maxParticipants})")
                    if (isHost) {
                        IconButton(onClick = { callManager.hostToggleRoomLock() }) {
                            Icon(
                                imageVector = if (room.roomLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = if (room.roomLocked) "Unlock room" else "Lock room",
                                tint = if (room.roomLocked) RosePulse else ElectricGreen
                            )
                        }
                    }
                }
            },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.participants, key = { it.uid }) { participant ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GradientAvatar(participant.avatarUrl, participant.username, size = 36.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "@${participant.username}${if (participant.isHost) " (Host)" else ""}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(if (participant.isJoined) "Connected" else "Invited")
                                        if (participant.isActiveSpeaker) append(" • Speaking")
                                        if (participant.isScreenSharing) append(" • Sharing Screen")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (participant.isActiveSpeaker) ElectricGreen else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isHost && !participant.isLocal) {
                                IconButton(
                                    onClick = { callManager.hostMuteParticipant(participant.uid, !participant.isMuted) }
                                ) {
                                    Icon(
                                        imageVector = if (participant.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                        contentDescription = if (participant.isMuted) "Unmute participant" else "Mute participant",
                                        tint = if (participant.isMuted) RosePulse else ElectricGreen
                                    )
                                }
                            }
                        }
                    }

                    if (isHost && invitableFriends.isNotEmpty() && room.participantUids.size < room.maxParticipants) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Text("Invite to Call", style = MaterialTheme.typography.labelLarge, color = ElectricGreen, fontWeight = FontWeight.Bold)
                        }
                        items(invitableFriends, key = { "inv_${it.userId}" }) { friend ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GradientAvatar(friend.avatarUrl, friend.username, size = 34.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(friend.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("@${friend.username}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { callManager.inviteParticipant(friend) }) {
                                    Icon(Icons.Rounded.PersonAdd, contentDescription = "Invite @${friend.username}", tint = ElectricGreen)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showParticipantsDialog = false }) { Text("Done") } }
        )
    }

    // Network Quality & Transport Encryption Diagnostics Dialog
    if (showNetworkDialog) {
        val stats = state.networkStats
        AlertDialog(
            onDismissRequest = { showNetworkDialog = false },
            title = { Text("Connection & Media Diagnostics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Signaling: ${state.signalingTransportLabel}", style = MaterialTheme.typography.bodySmall)
                    Text("Region: ${room.sfuRegion}", style = MaterialTheme.typography.bodySmall)
                    Text("Quality: ${stats.quality.label} (${stats.adaptiveProfile.label})", style = MaterialTheme.typography.bodySmall, color = qualityColor, fontWeight = FontWeight.Bold)
                    Text("RTT: ${stats.rttMs} ms  •  Jitter: ${stats.jitterMs} ms  •  Loss: ${"%.1f".format(stats.packetLossPct)}%", style = MaterialTheme.typography.bodySmall)
                    Text("Transport Relay: ${if (stats.usedTurnRelay) "TURN Relay Active" else "Direct STUN / ICE"}", style = MaterialTheme.typography.bodySmall)
                    Text("Security: ${state.e2eeAssessment.transportEncryption}", style = MaterialTheme.typography.bodySmall, color = ElectricGreen)
                    Text(state.e2eeAssessment.summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { showNetworkDialog = false }) { Text("Close") } }
        )
    }

    // Host Group Call End vs Leave Dialog
    if (showEndOptionsDialog) {
        AlertDialog(
            onDismissRequest = { showEndOptionsDialog = false },
            title = { Text("Leave or End Group Call?") },
            text = { Text("Leaving keeps the group call active for remaining participants. Ending closes the room for everyone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showEndOptionsDialog = false
                        callManager.leaveOrEndCurrentCall(forceEndForAll = true)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RosePulse)
                ) { Text("End for All") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showEndOptionsDialog = false
                        callManager.leaveOrEndCurrentCall(forceEndForAll = false)
                    }
                ) { Text("Leave Only") }
            }
        )
    }

    // Call Abuse / Spam Report Dialog
    if (showReportDialog) {
        val targetPeer = state.participants.firstOrNull { !it.isLocal }
        var selectedCategory by remember { mutableStateOf("SPAM_CALLS") }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { Text("Report Call Abuse") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Report spam calling, harassment, or unsafe media from @${targetPeer?.username ?: room.hostUsername}.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("SPAM_CALLS" to "Spam", "HARASSMENT" to "Harassment", "INAPPROPRIATE_VIDEO" to "Video").forEach { (code, label) ->
                            FilterChip(
                                selected = selectedCategory == code,
                                onClick = { selectedCategory = code },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it },
                        placeholder = { Text("Describe what happened…") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (targetPeer != null) {
                            callManager.reportParticipantAbuse(
                                reportedUid = targetPeer.uid,
                                reportedUsername = targetPeer.username,
                                category = selectedCategory,
                                details = details.ifBlank { "Reported during active call" }
                            )
                        }
                        showReportDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RosePulse)
                ) { Text("Submit Report") }
            },
            dismissButton = { TextButton(onClick = { showReportDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun GroupCallMediaStage(
    participants: List<CallParticipantState>,
    layoutMode: CallLayoutMode,
    activeSpeakerUid: String?,
    remoteScreenShareUid: String?,
    localVideoTrack: org.webrtc.VideoTrack?,
    remoteVideoTracks: Map<String, org.webrtc.VideoTrack>,
    eglContext: org.webrtc.EglBase.Context?,
    isFrontCamera: Boolean,
    isLocalCameraOn: Boolean,
    modifier: Modifier = Modifier
) {
    val spotlightUid = remoteScreenShareUid ?: activeSpeakerUid ?: participants.firstOrNull { !it.isLocal }?.uid ?: participants.firstOrNull()?.uid

    if (layoutMode == CallLayoutMode.SPEAKER || remoteScreenShareUid != null) {
        val spotlight = participants.firstOrNull { it.uid == spotlightUid } ?: participants.firstOrNull()
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (spotlight != null) {
                ParticipantVideoTile(
                    participant = spotlight,
                    videoTrack = if (spotlight.isLocal) (if (isLocalCameraOn) localVideoTrack else null) else remoteVideoTracks[spotlight.uid],
                    eglContext = eglContext,
                    mirror = spotlight.isLocal && isFrontCamera && !spotlight.isScreenSharing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
            val others = participants.filter { it.uid != spotlight?.uid }
            if (others.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    others.take(4).forEach { p ->
                        ParticipantVideoTile(
                            participant = p,
                            videoTrack = if (p.isLocal) (if (isLocalCameraOn) localVideoTrack else null) else remoteVideoTracks[p.uid],
                            eglContext = eglContext,
                            mirror = p.isLocal && isFrontCamera,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                        )
                    }
                }
            }
        }
    } else {
        val columns = if (participants.size <= 2) 1 else 2
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = modifier,
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(participants, key = { it.uid }) { participant ->
                ParticipantVideoTile(
                    participant = participant,
                    videoTrack = if (participant.isLocal) (if (isLocalCameraOn) localVideoTrack else null) else remoteVideoTracks[participant.uid],
                    eglContext = eglContext,
                    mirror = participant.isLocal && isFrontCamera && !participant.isScreenSharing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (columns == 1) 1.15f else 0.78f)
                )
            }
        }
    }
}

@Composable
private fun ParticipantVideoTile(
    participant: CallParticipantState,
    videoTrack: org.webrtc.VideoTrack?,
    eglContext: org.webrtc.EglBase.Context?,
    mirror: Boolean,
    modifier: Modifier = Modifier
) {
    val borderColor = when {
        participant.isScreenSharing -> NeonPurple
        participant.isActiveSpeaker -> ElectricGreen
        else -> Color.White.copy(alpha = 0.16f)
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF171329),
        border = BorderStroke(if (participant.isActiveSpeaker || participant.isScreenSharing) 2.dp else 1.dp, borderColor),
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (videoTrack != null && eglContext != null) {
                WebRtcVideoSurface(
                    videoTrack = videoTrack,
                    eglContext = eglContext,
                    mirror = mirror,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GradientAvatar(participant.avatarUrl, participant.username, size = 64.dp)
                    Text(
                        text = if (participant.isJoined) "@${participant.username}" else "Ringing @${participant.username}…",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (participant.isMuted) {
                        Icon(Icons.Rounded.MicOff, contentDescription = "Muted", tint = RosePulse, modifier = Modifier.size(13.dp))
                    }
                    Text(
                        text = buildString {
                            append(if (participant.isLocal) "You" else "@${participant.username}")
                            if (participant.isScreenSharing) append(" • Screen")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun CallDockButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            shape = CircleShape,
            color = if (active) Color.White else Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .size(48.dp)
                .clickable(onClick = onClick)
                .testTag(tag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) ObsidianBlack else Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1)
    }
}
