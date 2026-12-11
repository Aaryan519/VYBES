package com.example.calling

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object VybesCallActionBus {
    data class CallNotificationAction(
        val action: String,
        val roomId: String
    )

    private val _actions = MutableSharedFlow<CallNotificationAction>(extraBufferCapacity = 16)
    val actions: SharedFlow<CallNotificationAction> = _actions.asSharedFlow()

    fun dispatch(action: String, roomId: String) {
        _actions.tryEmit(CallNotificationAction(action, roomId))
    }
}

class VybesCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return
        val roomId = intent.getStringExtra(VybesCallForegroundService.EXTRA_ROOM_ID).orEmpty()
        VybesCallActionBus.dispatch(action, roomId)
        if (action == VybesCallForegroundService.ACTION_DECLINE_CALL || action == VybesCallForegroundService.ACTION_END_CALL) {
            context?.let { VybesCallNotificationHelper.cancelIncomingNotification(it) }
        }
    }
}

object VybesCallNotificationHelper {
    const val CHANNEL_INCOMING = "vybes_calls_incoming"
    const val CHANNEL_ONGOING = "vybes_calls_ongoing"
    const val CHANNEL_EVENTS = "vybes_calls_events"

    const val NOTIF_ID_INCOMING = 4101
    const val NOTIF_ID_ONGOING = 4102
    const val NOTIF_ID_MISSED = 4103

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val incoming = NotificationChannel(
            CHANNEL_INCOMING,
            "Incoming Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming VYBES voice, video, and group calls"
            enableVibration(true)
            setShowBadge(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            "Active Calls",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Ongoing VYBES background voice, video, and screen-sharing calls"
            setShowBadge(false)
        }

        val events = NotificationChannel(
            CHANNEL_EVENTS,
            "Call Activity & Missed Calls",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Missed calls, call-ended summaries, and group call invitations"
        }

        nm.createNotificationChannel(incoming)
        nm.createNotificationChannel(ongoing)
        nm.createNotificationChannel(events)
    }

    fun buildDeepLinkIntent(context: Context, roomId: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("vybes://call/$roomId"), context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(VybesCallForegroundService.EXTRA_ROOM_ID, roomId)
        }

    fun buildIncomingCallNotification(
        context: Context,
        roomId: String,
        callerName: String,
        isVideo: Boolean,
        isGroup: Boolean
    ): Notification {
        ensureChannels(context)
        val openPending = PendingIntent.getActivity(
            context,
            roomId.hashCode(),
            buildDeepLinkIntent(context, roomId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val acceptPending = PendingIntent.getBroadcast(
            context,
            (roomId + "_accept").hashCode(),
            Intent(context, VybesCallActionReceiver::class.java).apply {
                action = VybesCallForegroundService.ACTION_ACCEPT_CALL
                putExtra(VybesCallForegroundService.EXTRA_ROOM_ID, roomId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val declinePending = PendingIntent.getBroadcast(
            context,
            (roomId + "_decline").hashCode(),
            Intent(context, VybesCallActionReceiver::class.java).apply {
                action = VybesCallForegroundService.ACTION_DECLINE_CALL
                putExtra(VybesCallForegroundService.EXTRA_ROOM_ID, roomId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val person = Person.Builder()
            .setName(callerName.ifBlank { "VYBES Caller" })
            .setImportant(true)
            .build()

        val subtitle = when {
            isGroup && isVideo -> "Incoming VYBES Group Video Call"
            isGroup -> "Incoming VYBES Group Voice Call"
            isVideo -> "Incoming VYBES Video Call"
            else -> "Incoming VYBES Voice Call"
        }

        return NotificationCompat.Builder(context, CHANNEL_INCOMING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(callerName.ifBlank { "VYBES Call" })
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(openPending)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person, declinePending, acceptPending))
            .build()
    }

    fun buildOngoingCallNotification(
        context: Context,
        roomId: String,
        title: String,
        isVideo: Boolean,
        isScreenSharing: Boolean,
        isMuted: Boolean
    ): Notification {
        ensureChannels(context)
        val openPending = PendingIntent.getActivity(
            context,
            (roomId + "_open").hashCode(),
            buildDeepLinkIntent(context, roomId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val endPending = PendingIntent.getBroadcast(
            context,
            (roomId + "_end").hashCode(),
            Intent(context, VybesCallActionReceiver::class.java).apply {
                action = VybesCallForegroundService.ACTION_END_CALL
                putExtra(VybesCallForegroundService.EXTRA_ROOM_ID, roomId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val mutePending = PendingIntent.getBroadcast(
            context,
            (roomId + "_mute").hashCode(),
            Intent(context, VybesCallActionReceiver::class.java).apply {
                action = VybesCallForegroundService.ACTION_TOGGLE_MUTE
                putExtra(VybesCallForegroundService.EXTRA_ROOM_ID, roomId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val person = Person.Builder()
            .setName(title.ifBlank { "VYBES Call" })
            .setImportant(true)
            .build()

        val statusText = buildString {
            append(if (isScreenSharing) "Screen sharing active" else if (isVideo) "Video call in progress" else "Voice call in progress")
            if (isMuted) append(" • Muted")
            append(" • Tap to return")
        }

        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title.ifBlank { "VYBES Call" })
            .setContentText(statusText)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setUsesChronometer(true)
            .setContentIntent(openPending)
            .addAction(0, if (isMuted) "Unmute" else "Mute", mutePending)
            .setStyle(NotificationCompat.CallStyle.forOngoingCall(person, endPending))
            .build()
    }

    fun postIncomingCallNotification(
        context: Context,
        roomId: String,
        callerName: String,
        isVideo: Boolean,
        isGroup: Boolean
    ): Boolean {
        if (!canPostNotifications(context)) return false
        return runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            nm.notify(NOTIF_ID_INCOMING, buildIncomingCallNotification(context, roomId, callerName, isVideo, isGroup))
            true
        }.getOrDefault(false)
    }

    fun cancelIncomingNotification(context: Context) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIF_ID_INCOMING)
        }
    }

    fun postMissedOrEndedNotification(
        context: Context,
        roomId: String,
        title: String,
        body: String
    ): Boolean {
        if (!canPostNotifications(context)) return false
        return runCatching {
            ensureChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            val openPending = PendingIntent.getActivity(
                context,
                (roomId + "_missed").hashCode(),
                buildDeepLinkIntent(context, roomId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_EVENTS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .build()
            nm.notify(NOTIF_ID_MISSED + (roomId.hashCode() and 0xFF), notification)
            true
        }.getOrDefault(false)
    }

    fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}

/**
 * Android Foreground Service keeping active WebRTC voice, video, and MediaProjection screen-sharing
 * calls alive reliably in the background across Android 14+/15+/16 devices.
 */
class VybesCallForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_OR_UPDATE, null -> {
                val roomId = intent?.getStringExtra(EXTRA_ROOM_ID).orEmpty()
                val title = intent?.getStringExtra(EXTRA_CALL_TITLE).orEmpty().ifBlank { "VYBES Call" }
                val isVideo = intent?.getBooleanExtra(EXTRA_IS_VIDEO, false) ?: false
                val isScreenSharing = intent?.getBooleanExtra(EXTRA_IS_SCREEN_SHARING, false) ?: false
                val isMuted = intent?.getBooleanExtra(EXTRA_IS_MUTED, false) ?: false
                val notification = VybesCallNotificationHelper.buildOngoingCallNotification(
                    context = this,
                    roomId = roomId,
                    title = title,
                    isVideo = isVideo,
                    isScreenSharing = isScreenSharing,
                    isMuted = isMuted
                )
                val fgsType = resolveSafeForegroundServiceTypes(this, isVideo, isScreenSharing)
                runCatching {
                    ServiceCompat.startForeground(
                        this,
                        VybesCallNotificationHelper.NOTIF_ID_ONGOING,
                        notification,
                        fgsType
                    )
                }.onFailure { e ->
                    Log.w(TAG, "Foreground service start guarded: ${e.message}")
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "VybesCallFgs"

        const val ACTION_START_OR_UPDATE = "com.example.calling.ACTION_START_OR_UPDATE"
        const val ACTION_STOP_SERVICE = "com.example.calling.ACTION_STOP_SERVICE"
        const val ACTION_ACCEPT_CALL = "com.example.calling.ACTION_ACCEPT_CALL"
        const val ACTION_DECLINE_CALL = "com.example.calling.ACTION_DECLINE_CALL"
        const val ACTION_END_CALL = "com.example.calling.ACTION_END_CALL"
        const val ACTION_TOGGLE_MUTE = "com.example.calling.ACTION_TOGGLE_MUTE"

        const val EXTRA_ROOM_ID = "extra_room_id"
        const val EXTRA_CALL_TITLE = "extra_call_title"
        const val EXTRA_IS_VIDEO = "extra_is_video"
        const val EXTRA_IS_SCREEN_SHARING = "extra_is_screen_sharing"
        const val EXTRA_IS_MUTED = "extra_is_muted"

        fun resolveSafeForegroundServiceTypes(
            context: Context,
            isVideo: Boolean,
            isScreenSharing: Boolean
        ): Int {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
            var types = 0
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (hasMic) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (isVideo && hasCam) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            }
            if (isScreenSharing) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            return types
        }

        fun startOrUpdate(
            context: Context,
            roomId: String,
            title: String,
            isVideo: Boolean,
            isScreenSharing: Boolean,
            isMuted: Boolean
        ) {
            val intent = Intent(context, VybesCallForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_ROOM_ID, roomId)
                putExtra(EXTRA_CALL_TITLE, title)
                putExtra(EXTRA_IS_VIDEO, isVideo)
                putExtra(EXTRA_IS_SCREEN_SHARING, isScreenSharing)
                putExtra(EXTRA_IS_MUTED, isMuted)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { e ->
                Log.w(TAG, "Unable to start call foreground service: ${e.message}")
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VybesCallForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }
    }
}
