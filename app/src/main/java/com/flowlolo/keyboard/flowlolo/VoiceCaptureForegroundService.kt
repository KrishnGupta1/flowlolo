package com.flowlolo.keyboard.flowlolo

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.flowlolo.keyboard.latin.utils.Log

/**
 * Safe notification Stop-Mic action receiver usable without starting a ForegroundService
 * from inside an InputMethodService (avoids Android 14/15/16 ForegroundServiceDidNotStartInTimeException).
 */
class FlowLoLoStopMicReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Log.i("FlowLoLoStopMic", "Stop Mic requested via notification")
        VoiceCaptureForegroundService.onStopRequested?.invoke()
        FlowLoLoNotifications.cancel(context, FlowLoLoNotifications.NOTIF_ID_VOICE_SESSION)
        VoiceCaptureForegroundService.stopSafely(context)
    }
}

/**
 * Android 14/15/16 compliant microphone foreground service (kept strictly safe if invoked from Activity;
 * inside active IME windows, AudioRecord runs directly without risking background FGS crashes).
 */
class VoiceCaptureForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_CAPTURE -> {
                Log.i(TAG, "Stop capture requested from notification")
                onStopRequested?.invoke()
                stopSelfSafely()
                return START_NOT_STICKY
            }
            ACTION_START_CAPTURE, null -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "FlowLoLo Listening"
                val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE) ?: "Microphone active · Tap Stop to end"
                val notification = FlowLoLoNotifications.buildVoiceSessionNotification(this, title, subtitle)
                try {
                    val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    } else {
                        0
                    }
                    ServiceCompat.startForeground(
                        this,
                        FlowLoLoNotifications.NOTIF_ID_VOICE_SESSION,
                        notification,
                        fgsType
                    )
                    isRunning = true
                } catch (e: Exception) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                        Log.w(TAG, "Microphone FGS blocked in background", e)
                    } else {
                        Log.w(TAG, "Microphone FGS failed; falling back to notification only", e)
                    }
                    // On Android O+, must call startForeground before stopSelf if started via startForegroundService
                    // to prevent ForegroundServiceDidNotStartInTimeException killing the IME process!
                    runCatching {
                        val fallbackType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        } else 0
                        ServiceCompat.startForeground(
                            this,
                            FlowLoLoNotifications.NOTIF_ID_VOICE_SESSION,
                            notification,
                            fallbackType
                        )
                    }
                    isRunning = false
                    stopSelfSafely()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    private fun stopSelfSafely() {
        isRunning = false
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    companion object {
        private const val TAG = "VoiceCaptureFGS"
        const val ACTION_START_CAPTURE = "com.flowlolo.keyboard.action.START_VOICE_FGS"
        const val ACTION_STOP_CAPTURE = "com.flowlolo.keyboard.action.STOP_VOICE_FGS"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        fun showActiveMicNotificationSafely(context: Context, title: String, subtitle: String) {
            FlowLoLoNotifications.showVoiceSessionNotification(context, title, subtitle)
        }

        fun dismissActiveMicNotificationSafely(context: Context) {
            FlowLoLoNotifications.cancel(context, FlowLoLoNotifications.NOTIF_ID_VOICE_SESSION)
            if (isRunning) {
                runCatching {
                    context.stopService(Intent(context, VoiceCaptureForegroundService::class.java))
                }
                isRunning = false
            }
        }

        fun startSafely(context: Context, title: String, subtitle: String): Boolean {
            return runCatching {
                val intent = Intent(context, VoiceCaptureForegroundService::class.java).apply {
                    action = ACTION_START_CAPTURE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_SUBTITLE, subtitle)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrElse {
                Log.w(TAG, "Could not start VoiceCaptureForegroundService safely", it)
                false
            }
        }

        fun stopSafely(context: Context) {
            FlowLoLoNotifications.cancel(context, FlowLoLoNotifications.NOTIF_ID_VOICE_SESSION)
            runCatching {
                context.stopService(Intent(context, VoiceCaptureForegroundService::class.java))
            }
            isRunning = false
        }
    }
}
