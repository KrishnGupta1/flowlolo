package com.flowlolo.keyboard.flowlolo

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.flowlolo.keyboard.latin.R

/**
 * FlowLoLo Android 8-16 Notification Manager.
 * Channels:
 * 1) flowlolo_downloads — Whisper/Piper model downloads with live progress & cancel
 * 2) flowlolo_voice_session — Active mic / Gemini Live / Hands-free session notification
 * 3) flowlolo_alerts — Mic/Setup/Fallback alerts (never noisy, user-controllable)
 */
object FlowLoLoNotifications {

    const val CHANNEL_DOWNLOADS = "flowlolo_downloads"
    const val CHANNEL_VOICE_SESSION = "flowlolo_voice_session"
    const val CHANNEL_ALERTS = "flowlolo_alerts"

    const val NOTIF_ID_VOICE_SESSION = 4101
    const val NOTIF_ID_ALERT_BASE = 4200
    const val NOTIF_ID_DOWNLOAD_BASE = 4300

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_DOWNLOADS,
                "Speech Model Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progress notifications for offline Whisper, VAD, and Piper TTS downloads"
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_VOICE_SESSION,
                "Active Voice Listening",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown while FlowLoLo microphone or Live Voice session is actively listening"
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_ALERTS,
                "FlowLoLo Assistant & Engine Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Important setup reminders, provider fallback notices, and model download completion alerts"
            }
        )
        nm.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun buildDownloadNotification(
        context: Context,
        title: String,
        subtitle: String,
        progressPercent: Int,
        indeterminate: Boolean,
        cancelIntent: PendingIntent?
    ): Notification {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            101,
            Intent(context, FlowLoLoHomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("tab", "voice")
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPercent.coerceIn(0, 100), indeterminate)
            .apply {
                if (cancelIntent != null) {
                    addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
                }
            }
            .build()
    }

    fun buildVoiceSessionNotification(
        context: Context,
        title: String,
        subtitle: String
    ): Notification {
        ensureChannels(context)
        val stopIntent = PendingIntent.getBroadcast(
            context,
            202,
            Intent(context, FlowLoLoStopMicReceiver::class.java).apply {
                action = VoiceCaptureForegroundService.ACTION_STOP_CAPTURE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL_VOICE_SESSION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "Stop Mic", stopIntent)
            .build()
    }

    fun showVoiceSessionNotification(context: Context, title: String, subtitle: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notif = buildVoiceSessionNotification(context, title, subtitle)
        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_VOICE_SESSION, notif)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; ignore safely.
        }
    }

    fun notifyAlert(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        openTab: String = "home"
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels(context)
        val tapIntent = PendingIntent.getActivity(
            context,
            notificationId,
            Intent(context, FlowLoLoHomeActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("tab", openTab)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(tapIntent)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notif)
        } catch (_: SecurityException) {
            // Permission revoked concurrently on Android 13+; fail safely without crashing IME.
        }
    }

    fun cancel(context: Context, notificationId: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId) }
    }
}
