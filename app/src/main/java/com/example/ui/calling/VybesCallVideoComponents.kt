package com.example.ui.calling

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.calling.CallConnectionState
import com.example.calling.CallRoom
import com.example.calling.VybesCallingUiState
import com.example.ui.components.GradientAvatar
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RosePulse
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

/**
 * Hardware-accelerated WebRTC SurfaceViewRenderer bound directly to a live VideoTrack.
 */
@Composable
fun WebRtcVideoSurface(
    videoTrack: VideoTrack?,
    eglContext: EglBase.Context?,
    mirror: Boolean = false,
    zOrderMediaOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    if (videoTrack == null || eglContext == null) {
        Box(modifier = modifier.background(Color(0xFF0E0B1A)))
        return
    }
    val renderer = remember(eglContext, zOrderMediaOverlay) {
        SurfaceViewRenderer(context).apply {
            runCatching {
                init(eglContext, null)
                setEnableHardwareScaler(true)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setZOrderMediaOverlay(zOrderMediaOverlay)
            }
        }
    }

    DisposableEffect(renderer, videoTrack, mirror) {
        runCatching {
            renderer.setMirror(mirror)
            videoTrack.addSink(renderer)
        }
        onDispose {
            runCatching { videoTrack.removeSink(renderer) }
        }
    }

    DisposableEffect(renderer) {
        onDispose {
            runCatching { renderer.release() }
        }
    }

    AndroidView(
        factory = { renderer },
        modifier = modifier
    )
}

/**
 * Instagram-inspired Full-Screen Incoming Voice / Video / Group Call Screen.
 */
@Composable
fun VybesIncomingCallScreen(
    room: CallRoom,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pulse by rememberInfiniteTransition(label = "incoming_pulse").animateFloat(
        initialValue = 0.96f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "avatar_ring"
    )
    val callLabel = when {
        room.isGroupCall && room.isVideoCall -> "Incoming Group Video Call"
        room.isGroupCall -> "Incoming Group Voice Call"
        room.isVideoCall -> "Incoming VYBES Video Call"
        else -> "Incoming VYBES Voice Call"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1A1038), ObsidianBlack, Color(0xFF091B15))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("vybes_incoming_call_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.1f),
                    border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (room.isGroupCall) Icons.Rounded.Groups else if (room.isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                            contentDescription = null,
                            tint = ElectricGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = callLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = if (room.isGroupCall) room.roomTitle else "@${room.hostUsername}",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (room.isGroupCall) {
                    Text(
                        text = "${room.participantUids.size} participants • Hosted by @${room.hostUsername}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(14.dp))
                    Text(
                        text = "DTLS-SRTP Encrypted WebRTC",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                }
            }

            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(174.dp)
                        .scale(pulse)
                        .clip(CircleShape)
                        .background(ElectricGreen.copy(alpha = 0.14f))
                )
                GradientAvatar(
                    avatarUrl = room.hostAvatarUrl,
                    contentDescription = room.hostUsername,
                    size = 136.dp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = RosePulse,
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .size(68.dp)
                            .clickable(onClick = onDecline)
                            .testTag("decline_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.CallEnd, contentDescription = "Decline call", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }
                    Text("Decline", style = MaterialTheme.typography.labelLarge, color = Color.White)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = ElectricGreen,
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .size(68.dp)
                            .clickable(onClick = onAccept)
                            .testTag("accept_call_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (room.isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                contentDescription = "Accept call",
                                tint = ObsidianBlack,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Text("Accept", style = MaterialTheme.typography.labelLarge, color = ElectricGreen, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Persistent floating call mini-player displayed while navigating VYBES during an active call.
 */
@Composable
fun VybesCallMiniPlayer(
    state: VybesCallingUiState,
    onRestore: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val room = state.activeRoom ?: return
    val m = state.elapsedSeconds / 60
    val s = state.elapsedSeconds % 60
    val timerText = if (state.connectionState == CallConnectionState.CONNECTED) {
        "%02d:%02d".format(m, s)
    } else {
        state.connectionState.label
    }

    Surface(
        onClick = onRestore,
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF141126),
        border = BorderStroke(
            1.5.dp,
            Brush.horizontalGradient(listOf(ElectricGreen, NeonPurple))
        ),
        shadowElevation = 14.dp,
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("vybes_call_mini_player")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(ElectricGreen.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        state.isScreenSharing -> Icons.Rounded.ScreenShare
                        room.isGroupCall -> Icons.Rounded.Groups
                        room.isVideoCall -> Icons.Rounded.Videocam
                        else -> Icons.Rounded.Call
                    },
                    contentDescription = "Return to call",
                    tint = ElectricGreen,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = room.roomTitle.ifBlank { "@${room.hostUsername}" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(timerText)
                        if (room.isGroupCall) append(" • ${room.activeParticipantUids.size.coerceAtLeast(1)} in call")
                        if (state.isScreenSharing) append(" • Sharing")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleMute,
                modifier = Modifier.testTag("call_mini_mute_button")
            ) {
                Icon(
                    imageVector = if (state.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = if (state.isMuted) "Unmute" else "Mute",
                    tint = if (state.isMuted) RosePulse else Color.White
                )
            }

            IconButton(
                onClick = onRestore,
                modifier = Modifier.testTag("call_mini_expand_button")
            ) {
                Icon(Icons.Rounded.OpenInFull, contentDescription = "Expand call", tint = Color.White)
            }

            Surface(
                shape = CircleShape,
                color = RosePulse,
                modifier = Modifier
                    .size(38.dp)
                    .clickable(onClick = onEndCall)
                    .testTag("call_mini_end_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
