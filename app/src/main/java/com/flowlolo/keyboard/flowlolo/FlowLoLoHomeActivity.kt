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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.flowlolo.keyboard.settings.SettingsActivity

/**
 * Main FlowLoLo Companion App (4 bottom tabs: Home | Voice | Settings | Help).
 * Features gated 3-step onboarding, live diagnostics, offline Whisper/Piper downloads,
 * Groq/OpenRouter/Gemini/Custom BYOK setup, Creator Templates, and Paper & Ink Studio.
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
                var latestCrashReport by remember {
                    mutableStateOf(
                        runCatching {
                            com.flowlolo.keyboard.latin.define.DebugFlags.readLatestCrashSummary(this)
                        }.getOrNull()
                    )
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            setupState = runCatching { SetupStatus.readLive(this@FlowLoLoHomeActivity) }
                                .getOrDefault(setupState)
                            latestCrashReport = runCatching {
                                com.flowlolo.keyboard.latin.define.DebugFlags.readLatestCrashSummary(this@FlowLoLoHomeActivity)
                            }.getOrNull()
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
                    contentWindowInsets = WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                    ),
                    topBar = {
                        Surface(color = MaterialTheme.colorScheme.surface) {
                            Column(
                                modifier = Modifier.windowInsetsPadding(
                                    WindowInsets.statusBars
                                        .union(WindowInsets.displayCutout)
                                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 56.dp)
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF1E1B4B))
                                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                        ) {
                                            Text(
                                                text = "FlowLoLo",
                                                color = Color.White,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Text(
                                            text = "AI Keyboard",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            runCatching {
                                                startActivity(
                                                    Intent(
                                                        this@FlowLoLoHomeActivity,
                                                        SettingsActivity::class.java
                                                    )
                                                )
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = "Keyboard Settings",
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "KB Settings",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    },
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

                var crashDialogDismissed by remember { mutableStateOf(false) }
                if (showPaperStudio) {
                    PaperAndInkStudioDialog(
                        runtime = runtime,
                        onDismiss = { showPaperStudio = false }
                    )
                }

                val pendingCrash = latestCrashReport
                if (pendingCrash != null && !crashDialogDismissed) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { crashDialogDismissed = true },
                        title = { Text("FlowLoLo Crash Report Found") },
                        text = {
                            Text(
                                text = pendingCrash.take(900),
                                fontSize = 11.sp
                            )
                        },
                        confirmButton = {
                            FilledTonalButton(onClick = {
                                val cm = getSystemService(android.content.ClipboardManager::class.java)
                                runCatching {
                                    cm?.setPrimaryClip(
                                        android.content.ClipData.newPlainText(
                                            "FlowLoLo Crash Report",
                                            pendingCrash
                                        )
                                    )
                                }
                                android.widget.Toast.makeText(
                                    this@FlowLoLoHomeActivity,
                                    "Crash report copied",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                                crashDialogDismissed = true
                            }) {
                                Text("Copy Log")
                            }
                        },
                        dismissButton = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                androidx.compose.material3.TextButton(onClick = {
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "FlowLoLo Crash Report")
                                        putExtra(Intent.EXTRA_TEXT, pendingCrash)
                                    }
                                    runCatching { startActivity(Intent.createChooser(share, "Share Crash Report")) }
                                    crashDialogDismissed = true
                                }) {
                                    Text("Share")
                                }
                                androidx.compose.material3.TextButton(onClick = { crashDialogDismissed = true }) {
                                    Text("Dismiss")
                                }
                            }
                        }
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
