package com.flowlolo.keyboard.flowlolo

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Main FlowLoLo Companion App (4 bottom tabs: Home | Voice | Settings | Help).
 * Features gated 3-step onboarding, live diagnostics, offline Whisper/Piper downloads,
 * Groq/OpenRouter/Gemini/Custom BYOK setup, RK Business Mode, and Paper & Ink Studio.
 */
class FlowLoLoHomeActivity : ComponentActivity() {

    private var permissionCallback: (() -> Unit)? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissionCallback?.invoke()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        runCatching { enableEdgeToEdge() }
        super.onCreate(savedInstanceState)

        val runtime = FlowLoLoEngineRuntime.getInstance(this)
        runCatching { FlowLoLoNotifications.ensureChannels(this) }

        val initialTab = tabIndexFromIntent(intent)

        setContent {
            val settings by FlowLoLoPrefs.snapshot.collectAsState()
            val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val darkTheme = when (settings.themePreset) {
                FlowLoLoConfig.KeyboardThemePreset.MINT_GLASS -> false
                FlowLoLoConfig.KeyboardThemePreset.DEEP_INDIGO -> true
                FlowLoLoConfig.KeyboardThemePreset.AUTO -> systemDark
            }

            FlowLoLoTheme(darkTheme = darkTheme) {
                var selectedTab by remember { mutableIntStateOf(initialTab) }
                var setupState by remember {
                    mutableStateOf(
                        runCatching { SetupStatus.readLive(this) }
                            .getOrDefault(SetupState(enabledInSystem = false, selectedAsCurrent = false))
                    )
                }
                var showPaperStudio by remember { mutableStateOf(false) }

                val lifecycleOwner = LocalLifecycleOwner.current
                androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            setupState = runCatching { SetupStatus.readLive(this@FlowLoLoHomeActivity) }
                                .getOrDefault(setupState)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val requestPermissions = {
                    permissionCallback = {
                        setupState = SetupStatus.readLive(this@FlowLoLoHomeActivity)
                    }
                    val req = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    permissionLauncher.launch(req.toTypedArray())
                }

                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                icon = { Icon(Icons.Rounded.Home, contentDescription = "Home") },
                                label = { Text("Home") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                icon = { Icon(Icons.Rounded.Mic, contentDescription = "Voice") },
                                label = { Text("Voice") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
                                label = { Text("Settings") }
                            )
                            NavigationBarItem(
                                selected = selectedTab == 3,
                                onClick = { selectedTab = 3 },
                                icon = { Icon(Icons.Rounded.HelpOutline, contentDescription = "Help") },
                                label = { Text("Help") }
                            )
                        }
                    }
                ) { innerPadding ->
                    Box(modifier = Modifier.padding(innerPadding)) {
                        when (selectedTab) {
                            0 -> FlowLoLoHomeTab(
                                setupState = setupState,
                                settings = settings,
                                runtime = runtime,
                                onRequestPermissions = requestPermissions,
                                onOpenVoiceTab = { selectedTab = 1 },
                                onOpenSettingsTab = { selectedTab = 2 },
                                onOpenPaperStudio = { showPaperStudio = true }
                            )
                            1 -> FlowLoLoVoiceTab(
                                settings = settings,
                                runtime = runtime,
                                onOpenPaperStudio = { showPaperStudio = true }
                            )
                            2 -> FlowLoLoSettingsTab(
                                settings = settings,
                                runtime = runtime,
                                setupState = setupState,
                                onRequestPermissions = requestPermissions
                            )
                            else -> FlowLoLoHelpTab(
                                setupState = setupState,
                                settings = settings
                            )
                        }
                    }
                }

                if (showPaperStudio) {
                    PaperAndInkStudioDialog(
                        runtime = runtime,
                        onDismiss = { showPaperStudio = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun tabIndexFromIntent(intent: Intent?): Int = when (intent?.getStringExtra("tab")) {
        "voice" -> 1
        "settings" -> 2
        "help" -> 3
        else -> 0
    }
}
