package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.CallSession
import com.example.ui.components.GradientAvatar
import com.example.ui.theme.ElectricGreen
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RosePulse
import kotlinx.coroutines.delay

@Composable
fun IncomingCallBanner(
    call: CallSession,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVideo = call.callType == "VIDEO"
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("incoming_call_banner"),
        shape = RoundedCornerShape(22.dp),
        color = Color(0xFF151226),
        border = BorderStroke(1.5.dp, ElectricGreen),
        shadowElevation = 14.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GradientAvatar(
                avatarUrl = call.callerAvatarUrl,
                contentDescription = call.callerUsername,
                size = 48.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "@${call.callerUsername}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Text(
                    text = if (isVideo) "Incoming VYBES Video Call…" else "Incoming VYBES Voice Call…",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricGreen
                )
            }
            Surface(
                shape = CircleShape,
                color = RosePulse,
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onDecline)
                    .testTag("decline_call_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = "Decline call", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
            Surface(
                shape = CircleShape,
                color = ElectricGreen,
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onAccept)
                    .testTag("accept_call_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                        contentDescription = "Accept call",
                        tint = ObsidianBlack,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ActiveCallOverlay(
    call: CallSession,
    currentUserId: String,
    onEndCall: (durationSeconds: Long) -> Unit
) {
    BackHandler {
        // Prevent accidental dismiss; user ends call explicitly via End Call button
    }

    val context = LocalContext.current
    val isVideoCall = call.callType == "VIDEO"
    val isCaller = call.callerId == currentUserId
    val peerUsername = if (isCaller) call.calleeUsername else call.callerUsername
    val peerAvatar = if (isCaller) call.calleeAvatarUrl else call.callerAvatarUrl

    val requiredPermissions = remember(isVideoCall) {
        if (isVideoCall) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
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
    }

    LaunchedEffect(Unit) {
        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    var isMuted by remember { mutableStateOf(false) }
    var isSpeakerOn by remember { mutableStateOf(isVideoCall) }
    var isCameraEnabled by remember { mutableStateOf(isVideoCall) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var elapsedSeconds by remember(call.id) { mutableLongStateOf(0L) }

    // Configure real Android AudioManager for voice/video call audio routing
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    DisposableEffect(audioManager) {
        val previousMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
        val previousSpeaker = audioManager?.isSpeakerphoneOn ?: false
        val previousMute = audioManager?.isMicrophoneMute ?: false
        runCatching {
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager?.isSpeakerphoneOn = isVideoCall
            audioManager?.isMicrophoneMute = false
        }
        onDispose {
            runCatching {
                audioManager?.isMicrophoneMute = previousMute
                audioManager?.isSpeakerphoneOn = previousSpeaker
                audioManager?.mode = previousMode
            }
        }
    }

    LaunchedEffect(isMuted) {
        runCatching { audioManager?.isMicrophoneMute = isMuted }
    }

    LaunchedEffect(isSpeakerOn) {
        runCatching { audioManager?.isSpeakerphoneOn = isSpeakerOn }
    }

    // Live elapsed timer once connected (ACTIVE)
    LaunchedEffect(call.id, call.status) {
        if (call.status == "ACTIVE") {
            while (true) {
                delay(1000L)
                elapsedSeconds += 1L
            }
        }
    }

    // Auto-close if peer ended or declined
    LaunchedEffect(call.status) {
        if (call.status in listOf("ENDED", "DECLINED", "MISSED")) {
            delay(800L)
            onEndCall(elapsedSeconds)
        }
    }

    val pulse = rememberInfiniteTransition(label = "call_pulse").animateFloat(
        initialValue = 1f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "avatar_pulse"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF140D2A), ObsidianBlack, Color(0xFF0A1412))
                )
            )
            .testTag("active_call_overlay")
    ) {
        // Real live CameraX preview for Video Calls when camera permission is granted
        if (isVideoCall && isCameraEnabled && cameraGranted) {
            LiveCameraPreviewSurface(
                useFrontCamera = useFrontCamera,
                modifier = Modifier.fillMaxSize()
            )
            // Subtle readability scrim over live camera feed
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.55f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Call Info Header
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, ElectricGreen.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isVideoCall) Icons.Rounded.Videocam else Icons.Rounded.Call,
                            contentDescription = null,
                            tint = ElectricGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isVideoCall) "VYBES Video Call" else "VYBES Voice Call",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricGreen,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = "@$peerUsername",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                val statusLabel = when (call.status) {
                    "RINGING" -> if (isCaller) "Calling…" else "Connecting…"
                    "ACTIVE" -> {
                        val m = elapsedSeconds / 60
                        val s = elapsedSeconds % 60
                        "Connected • %02d:%02d".format(m, s)
                    }
                    "DECLINED" -> "Call declined"
                    "MISSED" -> "No answer"
                    else -> "Call ended"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (call.status == "ACTIVE") ElectricGreen else Color.White.copy(alpha = 0.8f)
                )
            }

            // Center Avatar (Voice Call or Camera Off) + Permission Prompt if denied
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (!isVideoCall || !isCameraEnabled || !cameraGranted) {
                    Box(
                        modifier = Modifier
                            .scale(if (call.status == "RINGING") pulse.value else 1f),
                        contentAlignment = Alignment.Center
                    ) {
                        GradientAvatar(
                            avatarUrl = peerAvatar,
                            contentDescription = peerUsername,
                            size = 132.dp
                        )
                    }
                }

                if (!micGranted || (isVideoCall && !cameraGranted)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, NeonPurple)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isVideoCall) {
                                    "Allow Camera & Microphone access for live video calling."
                                } else {
                                    "Allow Microphone access for voice calling."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = { permissionLauncher.launch(requiredPermissions) },
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricGreen, contentColor = ObsidianBlack),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Grant Permissions", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Bottom Instagram-Style Call Controls Dock
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.Black.copy(alpha = 0.62f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CallControlCircle(
                        icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        label = if (isMuted) "Unmute" else "Mute",
                        active = isMuted,
                        onClick = { isMuted = !isMuted }
                    )
                    CallControlCircle(
                        icon = Icons.Rounded.VolumeUp,
                        label = "Speaker",
                        active = isSpeakerOn,
                        onClick = { isSpeakerOn = !isSpeakerOn }
                    )
                    if (isVideoCall) {
                        CallControlCircle(
                            icon = if (isCameraEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                            label = if (isCameraEnabled) "Camera" else "Cam Off",
                            active = !isCameraEnabled,
                            onClick = { isCameraEnabled = !isCameraEnabled }
                        )
                        CallControlCircle(
                            icon = Icons.Rounded.Cameraswitch,
                            label = "Flip",
                            active = false,
                            onClick = { useFrontCamera = !useFrontCamera }
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = RosePulse,
                            modifier = Modifier
                                .size(56.dp)
                                .clickable { onEndCall(elapsedSeconds) }
                                .testTag("end_call_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.CallEnd, contentDescription = "End Call", tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                        Text("End", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControlCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            shape = CircleShape,
            color = if (active) Color.White else Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .size(52.dp)
                .clickable(onClick = onClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) ObsidianBlack else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
    }
}

@Composable
private fun LiveCameraPreviewSurface(
    useFrontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(useFrontCamera, lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        var providerRef: ProcessCameraProvider? = null
        cameraProviderFuture.addListener({
            runCatching {
                val cameraProvider = cameraProviderFuture.get()
                providerRef = cameraProvider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val selector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
            }
        }, executor)
        onDispose {
            runCatching { providerRef?.unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
