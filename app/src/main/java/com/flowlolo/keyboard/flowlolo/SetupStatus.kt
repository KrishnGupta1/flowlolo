package com.flowlolo.keyboard.flowlolo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat

/**
 * Setup status — pure logic, JVM-testable (zero Android dependencies inside compute/isKeyboard*).
 * Plus Android helper for live IME, Mic, and Notification permission checks.
 */
data class SetupState(
    val enabledInSystem: Boolean,
    val selectedAsCurrent: Boolean,
    val micGranted: Boolean = false,
    val notificationsGranted: Boolean = false
) {
    val allDone: Boolean get() = enabledInSystem && selectedAsCurrent
    val voiceReady: Boolean get() = enabledInSystem && selectedAsCurrent && micGranted
}

object SetupStatus {

    /**
     * enabledInputMethods = Settings.Secure.ENABLED_INPUT_METHODS
     * Format: "pkg1/.ImeA:pkg2/.ImeB:..." (colon-separated ComponentNames)
     */
    fun isKeyboardEnabled(enabledInputMethods: String, packageName: String): Boolean {
        return enabledInputMethods.split(":").any { entry ->
            val pkg = entry.substringBefore("/").trim()
            pkg == packageName && entry.trim().contains("/")
        }
    }

    /**
     * defaultInputMethod = Settings.Secure.DEFAULT_INPUT_METHOD
     * Format: "pkg/.Ime" or null/blank if none.
     */
    fun isKeyboardSelected(defaultInputMethod: String?, packageName: String): Boolean {
        if (defaultInputMethod.isNullOrBlank()) return false
        return defaultInputMethod.substringBefore("/").trim() == packageName
    }

    fun compute(
        enabledInputMethods: String,
        defaultInputMethod: String?,
        packageName: String,
        micGranted: Boolean = false,
        notificationsGranted: Boolean = false
    ): SetupState = SetupState(
        enabledInSystem = isKeyboardEnabled(enabledInputMethods, packageName),
        selectedAsCurrent = isKeyboardSelected(defaultInputMethod, packageName),
        micGranted = micGranted,
        notificationsGranted = notificationsGranted
    )

    fun readLive(context: Context): SetupState {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val enabledViaImm = imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
        val enabledRaw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_INPUT_METHODS).orEmpty()
        }.getOrDefault("")
        val defaultRaw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull()

        val mic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val notif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val computed = compute(
            enabledInputMethods = enabledRaw,
            defaultInputMethod = defaultRaw,
            packageName = context.packageName,
            micGranted = mic,
            notificationsGranted = notif
        )
        return computed.copy(enabledInSystem = computed.enabledInSystem || enabledViaImm)
    }

    fun openSystemKeyboardEnableSettings(context: Context) {
        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun showSystemInputMethodPicker(context: Context) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showInputMethodPicker()
    }
}
