package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.KeyboardTheme
import com.flowlolo.keyboard.latin.settings.Defaults
import com.flowlolo.keyboard.latin.settings.Settings
import com.flowlolo.keyboard.latin.settings.createPrefKeyForBooleanSettings
import com.flowlolo.keyboard.latin.utils.prefs
import com.flowlolo.keyboard.settings.SettingsActivity
import kotlinx.coroutines.launch

@Composable
fun FlowLoLoSettingsTab(
    settings: FlowLoLoSettings,
    runtime: FlowLoLoEngineRuntime,
    setupState: SetupState,
    onRequestPermissions: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val secure = runtime.securePrefs
    val liveCatalog by LiveModelRegistry.catalog.collectAsState()
    var refreshingModels by remember { mutableStateOf(false) }
    var privacyExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (liveCatalog.lastRefreshedMs == 0L) {
            refreshingModels = true
            LiveModelRegistry.refreshAll(
                groqKey = secure.getApiKey(SecurePrefs.PROVIDER_GROQ),
                geminiKey = secure.getApiKey(SecurePrefs.PROVIDER_GEMINI),
                openRouterKey = secure.getApiKey(SecurePrefs.PROVIDER_OPENROUTER)
            )
            refreshingModels = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0) Live Model Catalog & Quick Guide
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dec 2026 Smart Model Hub", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(liveCatalog.statusNote, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "Each section below controls ONE job: Voice -> Text (hearing), Text AI (grammar & translate), or Read Aloud (voice output). Recommended options work fastest on free keys.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    enabled = !refreshingModels,
                    onClick = {
                        scope.launch {
                            refreshingModels = true
                            val snap = LiveModelRegistry.refreshAll(
                                groqKey = secure.getApiKey(SecurePrefs.PROVIDER_GROQ),
                                geminiKey = secure.getApiKey(SecurePrefs.PROVIDER_GEMINI),
                                openRouterKey = secure.getApiKey(SecurePrefs.PROVIDER_OPENROUTER)
                            )
                            refreshingModels = false
                            Toast.makeText(context, snap.statusNote, Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (refreshingModels) "Updating Live Catalogs..." else "Refresh Latest Free Models Live", fontSize = 12.sp)
                }
            }
        }

        // 1) Voice Speech Recognition (Voice -> Raw Text)
        SettingsCard(
            title = "1 · Speech-to-Text (Hearing Your Voice)",
            subtitle = "Converts spoken Hindi, Hinglish & English into text. Falls back cleanly if unconfigured."
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.SpeechProvider.entries.forEach { sp ->
                    SettingChoiceChip(sp.shortLabel, settings.speechProvider == sp) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(speechProvider = sp) } }
                    }
                }
            }

            when (settings.speechProvider) {
                FlowLoLoConfig.SpeechProvider.GROQ -> ModelDropdownSelector(
                    title = "Groq Whisper Model",
                    selectedId = settings.groqSttModel,
                    options = liveCatalog.groqStt,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(groqSttModel = m) } } }
                )
                FlowLoLoConfig.SpeechProvider.GEMINI_LIVE -> ModelDropdownSelector(
                    title = "Gemini Live Streaming Model",
                    selectedId = settings.geminiLiveModel,
                    options = liveCatalog.geminiLive,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(geminiLiveModel = m) } } }
                )
                FlowLoLoConfig.SpeechProvider.GEMINI_REST -> ModelDropdownSelector(
                    title = "Gemini Audio STT Model",
                    selectedId = settings.geminiSttModel,
                    options = liveCatalog.geminiStt,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(geminiSttModel = m) } } }
                )
                FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI -> ModelDropdownSelector(
                    title = "OpenRouter Free Audio Model",
                    selectedId = settings.openRouterAudioModel,
                    options = liveCatalog.openRouterAudio,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(openRouterAudioModel = m) } } }
                )
                FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER -> Text(
                    "Active offline pack: ${ModelCatalog.findById(settings.offlineWhisperId)?.displayName ?: settings.offlineWhisperId} (Manage downloads in Voice tab).",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM -> Text(
                    "Uses your phone's built-in Android voice recognizer — zero API keys or downloads needed.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowLoLoConfig.SpeechProvider.CUSTOM_OPENAI -> Text(
                    "Uses Custom Whisper endpoint configured in Section 4 below.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2) Text AI Engine (Grammar, Translate & Assistant)
        SettingsCard(
            title = "2 · Text AI (Grammar Fix, Translate & Assistant)",
            subtitle = "Polishes punctuation, translates Hinglish ↔ English ↔ Hindi & answers Assistant prompts."
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.LlmProvider.entries.forEach { lp ->
                    SettingChoiceChip(lp.label, settings.llmProvider == lp) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(llmProvider = lp) } }
                    }
                }
            }

            when (settings.llmProvider) {
                FlowLoLoConfig.LlmProvider.GROQ -> ModelDropdownSelector(
                    title = "Groq Text Model",
                    selectedId = settings.groqLlmModel,
                    options = liveCatalog.groqLlm,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(groqLlmModel = m) } } }
                )
                FlowLoLoConfig.LlmProvider.OPENROUTER -> ModelDropdownSelector(
                    title = "OpenRouter Free Text Model",
                    selectedId = settings.openRouterModel,
                    options = liveCatalog.openRouterLlm,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(openRouterModel = m) } } }
                )
                FlowLoLoConfig.LlmProvider.GEMINI -> ModelDropdownSelector(
                    title = "Google Gemini Text Model",
                    selectedId = settings.geminiModel,
                    options = liveCatalog.geminiLlm,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(geminiModel = m) } } }
                )
                FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI -> Text(
                    "Uses your Custom LLM endpoint in Section 4.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH -> Text(
                    "Runs 100% on-device regex grammar cleanup & Devanagari ↔ Hinglish conversion with zero network calls.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3) Voice Readback (TTS)
        SettingsCard(
            title = "3 · Voice Readback (Read Aloud)",
            subtitle = "Speaks replies or selected messages clearly when you tap Read."
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.TtsProvider.entries.forEach { tp ->
                    SettingChoiceChip(tp.label, settings.ttsProvider == tp) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(ttsProvider = tp) } }
                    }
                }
            }
            when (settings.ttsProvider) {
                FlowLoLoConfig.TtsProvider.GROQ_ORPHEUS -> ModelDropdownSelector(
                    title = "Groq Orpheus Voice",
                    selectedId = settings.groqTtsVoice,
                    options = AiCatalog.GROQ_TTS_VOICES,
                    onSelect = { v -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(groqTtsVoice = v) } } }
                )
                FlowLoLoConfig.TtsProvider.GEMINI_TTS -> ModelDropdownSelector(
                    title = "Gemini TTS Model",
                    selectedId = settings.geminiTtsModel,
                    options = liveCatalog.geminiTts,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(geminiTtsModel = m) } } }
                )
                FlowLoLoConfig.TtsProvider.OPENROUTER_TTS -> ModelDropdownSelector(
                    title = "OpenRouter Audio TTS",
                    selectedId = settings.openRouterTtsModel,
                    options = AiCatalog.OPENROUTER_TTS_MODELS,
                    onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(openRouterTtsModel = m) } } }
                )
                else -> Unit
            }
        }

        // 4) API Keys & Custom Endpoints (Keystore AES-256 Encrypted)
        SettingsCard(
            title = "4 · Free API Keys & Custom URLs (BYOK)",
            subtitle = "Saved inside Android Keystore encryption on this device only. Get a free key in 30 seconds."
        ) {
            ApiKeyCard(
                title = "Groq API Key (Free Ultra-Fast Whisper + GPT-OSS)",
                providerId = SecurePrefs.PROVIDER_GROQ,
                portalUrl = FlowLoLoConfig.GROQ_CONSOLE_URL,
                hint = "gsk_...",
                securePrefs = secure
            ) { key ->
                val res = OpenAiCompatClient.testEndpoint(
                    baseUrl = "https://api.groq.com/openai/v1",
                    apiKey = key,
                    model = settings.groqLlmModel
                )
                if (res is EngineResult.Success) {
                    LiveModelRegistry.refreshAll(key, secure.getApiKey(SecurePrefs.PROVIDER_GEMINI), secure.getApiKey(SecurePrefs.PROVIDER_OPENROUTER))
                }
                res
            }

            ApiKeyCard(
                title = "OpenRouter Key (Access Free Gemma 4 & Nemotron)",
                providerId = SecurePrefs.PROVIDER_OPENROUTER,
                portalUrl = FlowLoLoConfig.OPENROUTER_KEYS_URL,
                hint = "sk-or-v1-...",
                securePrefs = secure
            ) { key ->
                val res = OpenAiCompatClient.testEndpoint(
                    baseUrl = "https://openrouter.ai/api/v1",
                    apiKey = key,
                    model = settings.openRouterModel,
                    extraHeaders = mapOf("HTTP-Referer" to FlowLoLoConfig.RK_WEBSITE, "X-Title" to "FlowLoLo")
                )
                if (res is EngineResult.Success) {
                    LiveModelRegistry.refreshAll(secure.getApiKey(SecurePrefs.PROVIDER_GROQ), secure.getApiKey(SecurePrefs.PROVIDER_GEMINI), key)
                }
                res
            }

            ApiKeyCard(
                title = "Google AI Studio Key (Gemini Live & Transcribe)",
                providerId = SecurePrefs.PROVIDER_GEMINI,
                portalUrl = FlowLoLoConfig.GEMINI_KEYS_URL,
                hint = "AIza...",
                securePrefs = secure
            ) { key ->
                val res = GeminiRestClient.testConnection(apiKey = key, model = settings.geminiModel)
                if (res is EngineResult.Success) {
                    LiveModelRegistry.refreshAll(secure.getApiKey(SecurePrefs.PROVIDER_GROQ), key, secure.getApiKey(SecurePrefs.PROVIDER_OPENROUTER))
                }
                res
            }

            CustomEndpointCard(secure)
        }

        // 5) Keyboard Theme, Height & System Layouts
        SettingsCard(
            title = "5 · Keyboard Style, Size & Layouts",
            subtitle = "Applies live across the typing keyboard on all apps."
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.KeyboardThemePreset.entries.forEach { preset ->
                    SettingChoiceChip(preset.label, settings.themePreset == preset) {
                        scope.launch {
                            FlowLoLoPrefs.update(context) { it.copy(themePreset = preset) }
                            val lightName = if (preset == FlowLoLoConfig.KeyboardThemePreset.DEEP_INDIGO) {
                                KeyboardTheme.THEME_FLOWLOLO_INDIGO
                            } else {
                                KeyboardTheme.THEME_FLOWLOLO_MINT
                            }
                            val dayNight = preset == FlowLoLoConfig.KeyboardThemePreset.AUTO
                            context.prefs().edit {
                                putString(Settings.PREF_THEME_COLORS, lightName)
                                putString(Settings.PREF_THEME_COLORS_NIGHT, KeyboardTheme.THEME_FLOWLOLO_INDIGO)
                                putBoolean(Settings.PREF_THEME_DAY_NIGHT, dayNight)
                            }
                            KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        }
                    }
                }
            }

            Text("Keyboard Height", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.KeyboardHeightPreset.entries.forEach { h ->
                    SettingChoiceChip("${h.label} (${h.heightDp}dp)", settings.heightPreset == h) {
                        scope.launch {
                            FlowLoLoPrefs.update(context) { it.copy(heightPreset = h) }
                            val scale = h.heightDp.toFloat() / 300f
                            context.prefs().edit {
                                putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, 0, 2), scale)
                                putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, 2, 2), scale)
                            }
                            KeyboardSwitcher.getInstance().setThemeNeedsReload()
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = {
                    context.startActivity(
                        Intent(context, SettingsActivity::class.java).apply {
                            putExtra("show_welcome_wizard", false)
                        }
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Full Layouts, Gestures & Dictionaries")
            }
        }

        // 5b) SwiftKey-Grade Typing, Word Predictions & Key Feedback
        SettingsCard(
            title = "5b · Typing, Predictions & Key Feedback",
            subtitle = "Word & next-word predictions, Hinglish learning, number row, vibration and typing helpers."
        ) {
            val prefs = remember(context) { context.prefs() }
            var showSuggestions by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_SHOW_SUGGESTIONS, Defaults.PREF_SHOW_SUGGESTIONS))
            }
            var nextWordPred by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_BIGRAM_PREDICTIONS, Defaults.PREF_BIGRAM_PREDICTIONS))
            }
            var alwaysShowStrip by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, Defaults.PREF_ALWAYS_SHOW_SUGGESTIONS))
            }
            var autoCorrect by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_AUTO_CORRECTION, Defaults.PREF_AUTO_CORRECTION))
            }
            var addPersonalDict by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_ADD_TO_PERSONAL_DICTIONARY, Defaults.PREF_ADD_TO_PERSONAL_DICTIONARY))
            }
            var showNumberRow by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_SHOW_NUMBER_ROW, Defaults.PREF_SHOW_NUMBER_ROW))
            }
            var vibrateOn by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_VIBRATE_ON, Defaults.PREF_VIBRATE_ON))
            }
            var soundOn by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_SOUND_ON, Defaults.PREF_SOUND_ON))
            }
            var popupOn by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_POPUP_ON, Defaults.PREF_POPUP_ON))
            }
            var autoCap by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_AUTO_CAP, Defaults.PREF_AUTO_CAP))
            }
            var doubleSpacePeriod by remember {
                mutableStateOf(prefs.getBoolean(Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD, Defaults.PREF_KEY_USE_DOUBLE_SPACE_PERIOD))
            }
            var spaceSwipeCursor by remember {
                mutableStateOf(
                    prefs.getString(Settings.PREF_SPACE_HORIZONTAL_SWIPE, Defaults.PREF_SPACE_HORIZONTAL_SWIPE) ==
                        com.flowlolo.keyboard.keyboard.KeyboardActionListener.SwipeAction.MOVE_CURSOR.name
                )
            }

            SettingToggleRow(
                "Word & Next-Word Predictions",
                "Shows 3 live English + Hinglish suggestions and next-word predictions above keys.",
                showSuggestions && nextWordPred
            ) { enabled ->
                showSuggestions = enabled
                nextWordPred = enabled
                prefs.edit {
                    putBoolean(Settings.PREF_SHOW_SUGGESTIONS, enabled)
                    putBoolean(Settings.PREF_BIGRAM_PREDICTIONS, enabled)
                }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Show Predictions in Chat, Web & Search Apps",
                "Keeps predictions active even in Chrome, WebViews, AI chats and search bars.",
                alwaysShowStrip
            ) { enabled ->
                alwaysShowStrip = enabled
                prefs.edit {
                    putBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS, enabled)
                    putBoolean(Settings.PREF_ALWAYS_SHOW_SUGGESTIONS_EXCEPT_WEB_TEXT, !enabled)
                }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Smart Auto-Correction",
                "Automatically fixes obvious typos on Spacebar while protecting valid Hinglish words.",
                autoCorrect
            ) { enabled ->
                autoCorrect = enabled
                prefs.edit { putBoolean(Settings.PREF_AUTO_CORRECTION, enabled) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Learn My Personal Words",
                "Learns names and phrases you type cleanly (never learns in Incognito or Passwords).",
                addPersonalDict
            ) { enabled ->
                addPersonalDict = enabled
                prefs.edit { putBoolean(Settings.PREF_ADD_TO_PERSONAL_DICTIONARY, enabled) }
            }
            SettingToggleRow(
                "Show Number Row (1–0)",
                "Dedicated 1–0 row on top of letters just like SwiftKey / Gboard.",
                showNumberRow
            ) { enabled ->
                showNumberRow = enabled
                prefs.edit { putBoolean(Settings.PREF_SHOW_NUMBER_ROW, enabled) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Vibration on Keypress",
                "Tactile haptic feedback when tapping keys.",
                vibrateOn
            ) { enabled ->
                vibrateOn = enabled
                prefs.edit { putBoolean(Settings.PREF_VIBRATE_ON, enabled) }
            }
            SettingToggleRow(
                "Sound on Keypress",
                "Subtle tap click audio feedback on keypress.",
                soundOn
            ) { enabled ->
                soundOn = enabled
                prefs.edit { putBoolean(Settings.PREF_SOUND_ON, enabled) }
            }
            SettingToggleRow(
                "Key Popup Preview",
                "Shows zoomed letter bubble when pressing keys.",
                popupOn
            ) { enabled ->
                popupOn = enabled
                prefs.edit { putBoolean(Settings.PREF_POPUP_ON, enabled) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Auto-Capitalization",
                "Capitalizes the first letter of new sentences.",
                autoCap
            ) { enabled ->
                autoCap = enabled
                prefs.edit { putBoolean(Settings.PREF_AUTO_CAP, enabled) }
            }
            SettingToggleRow(
                "Double-Space Period ( . )",
                "Tap Space twice quickly to insert a period and space.",
                doubleSpacePeriod
            ) { enabled ->
                doubleSpacePeriod = enabled
                prefs.edit { putBoolean(Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD, enabled) }
            }
            SettingToggleRow(
                "Swipe Spacebar to Move Cursor",
                "Glide thumb left/right along Spacebar to position cursor precisely.",
                spaceSwipeCursor
            ) { enabled ->
                spaceSwipeCursor = enabled
                val action = if (enabled) {
                    com.flowlolo.keyboard.keyboard.KeyboardActionListener.SwipeAction.MOVE_CURSOR.name
                } else {
                    com.flowlolo.keyboard.keyboard.KeyboardActionListener.SwipeAction.NONE.name
                }
                prefs.edit { putString(Settings.PREF_SPACE_HORIZONTAL_SWIPE, action) }
            }
        }

        // 6) Network Controls & Strictly READ-ONLY Privacy Policy
        SettingsCard(
            title = "6 · Privacy, Offline & Safety",
            subtitle = "Zero telemetry. Official FlowLoLo privacy rules (read-only)."
        ) {
            SettingToggleRow(
                "Strict Offline Mode (Airplane-Safe)",
                "ON = Blocks all cloud API requests; runs only On-Device Whisper / System Voice & Local cleanup.",
                settings.offlineOnly
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(offlineOnly = v) } }
            }
            SettingToggleRow(
                "Download Offline Packs on Wi-Fi Only",
                "ON = Saves mobile data by pausing large model downloads when not on Wi-Fi.",
                settings.wifiOnlyDownloads
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(wifiOnlyDownloads = v) } }
            }
            SettingToggleRow(
                "Auto-Fallback If Cloud Fails or Limits",
                "ON = Switches automatically to on-device speech when internet drops or rate-limits hit.",
                settings.autoFallbackToOffline
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(autoFallbackToOffline = v) } }
            }
            SettingToggleRow(
                "Save Local Dictation History",
                "ON = Keeps recent dictations strictly inside your phone (never saved for passwords or incognito).",
                settings.saveRunHistory
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(saveRunHistory = v) } }
            }
            SettingToggleRow(
                "Learn My Personal Word Fixes Automatically",
                "ON = Remembers if you correct a name/brand after dictating so future typing matches your spelling.",
                settings.autoLearnCorrections
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(autoLearnCorrections = v) } }
            }

            if (!setupState.notificationsGranted) {
                OutlinedButton(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Allow Mic & Download Status Notifications", fontSize = 12.sp)
                }
            }

            // Strictly READ-ONLY Privacy Policy viewer (no editing UI)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { privacyExpanded = !privacyExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("FlowLoLo Privacy Policy (Official · Read-Only)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            if (privacyExpanded) "Tap to collapse" else "Tap to read privacy & password protection details",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }

                AnimatedVisibility(visible = privacyExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            FlowLoLoConfig.DEFAULT_PRIVACY_POLICY,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("FlowLoLo Privacy Policy", FlowLoLoConfig.DEFAULT_PRIVACY_POLICY))
                                    Toast.makeText(context, "Privacy policy copied", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${FlowLoLoConfig.RK_WEBSITE}privacy/"))) }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Web Policy", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    secure.clearAll()
                    runtime.runLogRepo.clearAll()
                    runtime.cooldowns.clearAll()
                    Toast.makeText(context, "All saved API keys and local dictation history wiped.", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Wipe Saved API Keys & History", fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ModelDropdownSelector(
    title: String,
    selectedId: String,
    options: List<ModelOption>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val currentOption = options.firstOrNull { it.id == selectedId }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                    .clickable { expanded = true }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            currentOption?.label ?: selectedId,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (currentOption != null) {
                            Text(
                                currentOption.badge,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        currentOption?.notes ?: "Model ID: $selectedId",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Choose model")
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.fillMaxWidth(0.86f)
            ) {
                options.forEach { opt ->
                    val isPicked = opt.id == selectedId
                    DropdownMenuItem(
                        text = {
                            Column(modifier = Modifier.padding(vertical = 2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (isPicked) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                    }
                                    Text(opt.label, fontWeight = if (isPicked) FontWeight.Bold else FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(opt.badge, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(opt.notes, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            }
                        },
                        onClick = {
                            expanded = false
                            onSelect(opt.id)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun SettingChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@Composable
private fun SettingToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ApiKeyCard(
    title: String,
    providerId: String,
    portalUrl: String,
    hint: String,
    securePrefs: SecurePrefs,
    onTest: suspend (String) -> EngineResult<Long>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var keyVal by remember { mutableStateOf(securePrefs.getApiKey(providerId).orEmpty()) }
    var visible by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        OutlinedTextField(
            value = keyVal,
            onValueChange = {
                keyVal = it
                securePrefs.putApiKey(providerId, it)
            },
            placeholder = { Text(hint) },
            singleLine = true,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle key visibility")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(portalUrl))) }
            }) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Get Free Key", fontSize = 11.sp)
            }
            Button(
                enabled = !testing && keyVal.isNotBlank(),
                onClick = {
                    testing = true
                    statusText = "Testing..."
                    scope.launch {
                        statusText = when (val res = onTest(keyVal.trim())) {
                            is EngineResult.Success -> "Connected ✓ (${res.value} ms)"
                            is EngineResult.Failure -> "Failed: ${res.message}"
                            EngineResult.NotConfigured -> "Enter API key first"
                            EngineResult.OfflineOnly -> "Strict Offline mode is active"
                        }
                        testing = false
                    }
                }
            ) {
                Text(if (testing) "..." else "Test Key", fontSize = 11.sp)
            }
            statusText?.let {
                Text(
                    it,
                    fontSize = 11.sp,
                    color = if (it.startsWith("Connected")) Color(0xFF16A34A) else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
private fun CustomEndpointCard(securePrefs: SecurePrefs) {
    val scope = rememberCoroutineScope()
    var baseUrl by remember { mutableStateOf(securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var model by remember { mutableStateOf(securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var apiKey by remember { mutableStateOf(securePrefs.getApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var headerLine by remember { mutableStateOf(securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var status by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Custom OpenAI-Compatible / Sarvam / Local Ollama URL", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AiCatalog.CUSTOM_PRESETS.forEach { preset ->
                SettingChoiceChip(preset.name, baseUrl == preset.endpoint) {
                    baseUrl = preset.endpoint
                    model = preset.model
                    securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM, preset.endpoint)
                    securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT, preset.endpoint)
                    securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_LLM, preset.model)
                }
            }
        }
        OutlinedTextField(
            value = baseUrl,
            onValueChange = {
                baseUrl = it
                securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM, it)
                securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT, it)
            },
            label = { Text("Base URL (e.g. https://api.sarvam.ai/v1)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = model,
            onValueChange = {
                model = it
                securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_LLM, it)
                securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_STT, it)
            },
            label = { Text("Model ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = {
                apiKey = it
                securePrefs.putApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM, it)
                securePrefs.putApiKey(SecurePrefs.PROVIDER_CUSTOM_STT, it)
            },
            label = { Text("Optional Bearer API Key") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = headerLine,
            onValueChange = {
                headerLine = it
                securePrefs.putCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM, it)
                securePrefs.putCustomHeader(SecurePrefs.PROVIDER_CUSTOM_STT, it)
            },
            label = { Text("Optional Header (e.g. api-subscription-key: xxx)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                enabled = baseUrl.isNotBlank(),
                onClick = {
                    status = "Testing..."
                    scope.launch {
                        val res = OpenAiCompatClient.testEndpoint(
                            baseUrl = baseUrl,
                            apiKey = apiKey,
                            model = model.ifBlank { "gpt-4o-mini" },
                            extraHeaders = OpenAiCompatClient.parseCustomHeaderMap(headerLine),
                            requireApiKey = false
                        )
                        status = when (res) {
                            is EngineResult.Success -> "Connected ✓ (${res.value} ms)"
                            is EngineResult.Failure -> "Error: ${res.message}"
                            else -> "Check URL"
                        }
                    }
                }
            ) { Text("Test Endpoint", fontSize = 11.sp) }
            status?.let { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
