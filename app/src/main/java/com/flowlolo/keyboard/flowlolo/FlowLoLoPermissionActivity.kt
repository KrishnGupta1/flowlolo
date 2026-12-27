package com.flowlolo.keyboard.flowlolo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Transparent permission trampoline launched cleanly from the IME keyboard window
 * (since InputMethodService cannot show Android runtime permission dialogs itself).
 */
class FlowLoLoPermissionActivity : ComponentActivity() {

    private val requestPermsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val micGranted = results[Manifest.permission.RECORD_AUDIO]
                ?: (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED)
            if (micGranted) {
                Toast.makeText(this, "Mic enabled! Tap the violet mic key to speak.", Toast.LENGTH_SHORT).show()
                onPermissionsUpdated?.invoke(true)
            } else {
                val canAskAgain = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
                if (!canAskAgain) {
                    Toast.makeText(
                        this,
                        "Enable Microphone in App Settings for FlowLoLo voice typing.",
                        Toast.LENGTH_LONG
                    ).show()
                    runCatching {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", packageName, null)
                        })
                    }
                } else {
                    Toast.makeText(this, "Microphone permission is needed for voice typing.", Toast.LENGTH_SHORT).show()
                }
                onPermissionsUpdated?.invoke(false)
            }
            finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val requestNotif = intent?.getBooleanExtra(EXTRA_REQUEST_NOTIFICATIONS, true) ?: true
        val perms = buildList {
            if (ContextCompat.checkSelfPermission(this@FlowLoLoPermissionActivity, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (requestNotif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@FlowLoLoPermissionActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (perms.isEmpty()) {
            onPermissionsUpdated?.invoke(true)
            finish()
            return
        }
        requestPermsLauncher.launch(perms.toTypedArray())
    }

    companion object {
        const val EXTRA_REQUEST_NOTIFICATIONS = "extra_request_notifications"

        @Volatile
        var onPermissionsUpdated: ((micGranted: Boolean) -> Unit)? = null

        fun launch(context: Context, includeNotifications: Boolean = true) {
            val intent = Intent(context, FlowLoLoPermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_REQUEST_NOTIFICATIONS, includeNotifications)
            }
            context.startActivity(intent)
        }
    }
}
