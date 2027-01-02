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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
import java.net.URI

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
    var clipboardVaultExpanded by remember { mutableStateOf(false) }
    var wipeTick by remember { mutableIntStateOf(0) }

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
        // Primary direct access to full Keyboard Settings (Languages, Layouts, Gestures, Advanced) & Clipboard Vault
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Keyboard Preferences", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            "Languages, key layout, theme, glide typing, clipboard & advanced options",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(context, SettingsActivity::class.java))
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("All Keyboard Settings", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = { clipboardVaultExpanded = !clipboardVaultExpanded },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clipboard", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
                AnimatedVisibility(visible = clipboardVaultExpanded) {
                    FlowLoLoClipboardCard()
                }
            }
        }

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
                        Text("AI Models & Presets", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(liveCatalog.statusNote, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    "Pick your Voice Input, Text AI, and Read Aloud engines below.",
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (refreshingModels) "Updating models..." else "Refresh Models", fontSize = 12.sp)
                }
            }
        }

        // 1) Voice Speech Recognition (Voice -> Raw Text)
        SettingsCard(
            title = "1 · Voice Input",
            subtitle = "Speech-to-text for Hindi, Hinglish & English"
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
                    "Active offline pack: ${ModelCatalog.findById(settings.offlineWhisperId)?.displayName ?: settings.offlineWhisperId} (Manage in Voice tab)",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM -> Text(
                    "Built-in Android speech recognition (no API key needed)",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowLoLoConfig.SpeechProvider.CUSTOM_OPENAI -> Text(
                    "Uses Custom Whisper endpoint from Section 4",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2) Text AI Engine (Grammar, Translate & Assistant)
        SettingsCard(
            title = "2 · Text AI & Translate",
            subtitle = "Grammar cleanup, Hinglish translation & quick AI commands"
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
                    "Uses Custom LLM endpoint from Section 4",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH -> Text(
                    "On-device punctuation cleanup and Hinglish conversion (offline)",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3) Voice Readback (TTS)
        SettingsCard(
            title = "3 · Read Aloud",
            subtitle = "Choose engine + natural Female or Male voice"
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.TtsProvider.entries.forEach { tp ->
                    SettingChoiceChip(tp.label, settings.ttsProvider == tp) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(ttsProvider = tp) } }
                    }
                }
            }
            Text("Voice Gender (Female / Male)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.TtsVoiceGender.entries.forEach { gender ->
                    SettingChoiceChip(gender.label, settings.ttsVoiceGender == gender) {
                        scope.launch {
                            FlowLoLoPrefs.update(context) { s ->
                                val nextPiper = when {
                                    gender == FlowLoLoConfig.TtsVoiceGender.FEMALE && (s.offlinePiperId.contains("_rohan") || s.offlinePiperId.contains("_pratham")) -> "piper_hi_priyamvada"
                                    gender == FlowLoLoConfig.TtsVoiceGender.FEMALE && s.offlinePiperId.contains("_lessac") -> "piper_en_cori_high"
                                    gender == FlowLoLoConfig.TtsVoiceGender.MALE && s.offlinePiperId.contains("_priyamvada") -> "piper_hi_rohan"
                                    gender == FlowLoLoConfig.TtsVoiceGender.MALE && (s.offlinePiperId.contains("_cori") || s.offlinePiperId.contains("_kristin")) -> "piper_en_lessac_high"
                                    else -> s.offlinePiperId
                                }
                                val nextGroqVoice = when {
                                    gender == FlowLoLoConfig.TtsVoiceGender.FEMALE && s.groqTtsVoice in listOf("troy", "daniel") -> "hannah"
                                    gender == FlowLoLoConfig.TtsVoiceGender.MALE && s.groqTtsVoice in listOf("hannah", "diana") -> "troy"
                                    else -> s.groqTtsVoice
                                }
                                s.copy(
                                    ttsVoiceGender = gender,
                                    offlinePiperId = nextPiper,
                                    groqTtsVoice = nextGroqVoice
                                )
                            }
                            FlowLoLoEngineRuntime.peekInstance()?.stopSpeech()
                        }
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
            title = "4 · API Keys & Custom Servers",
            subtitle = "AES-256 Android Keystore encrypted · zero cloud telemetry"
        ) {
            var selectedKeyTab by remember {
                mutableIntStateOf(
                    if (
                        settings.speechProvider == FlowLoLoConfig.SpeechProvider.CUSTOM_OPENAI ||
                        settings.llmProvider == FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI
                    ) 1 else 0
                )
            }
            val isDark = isDarkSettingsSurface()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isDark) Color(0xFF0E1322) else Color(0xFFF1F5F9))
                    .border(
                        1.dp,
                        if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1),
                        RoundedCornerShape(12.dp)
                    )
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Cloud Keys", "Custom OpenAI API").forEachIndexed { idx, tabLabel ->
                    val selected = selectedKeyTab == idx
                    Surface(
                        onClick = { selectedKeyTab = idx },
                        shape = RoundedCornerShape(9.dp),
                        color = settingsChipContainerColor(selected, isDark),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .then(
                                if (selected) Modifier
                                else Modifier.border(
                                    1.dp,
                                    settingsChipBorderColor(false, isDark),
                                    RoundedCornerShape(9.dp)
                                )
                            )
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = tabLabel,
                                color = settingsChipTextColor(selected, isDark),
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (selectedKeyTab == 0) {
                key(wipeTick) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                LiveModelRegistry.refreshAll(
                                    key,
                                    secure.getApiKey(SecurePrefs.PROVIDER_GEMINI),
                                    secure.getApiKey(SecurePrefs.PROVIDER_OPENROUTER)
                                )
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
                                extraHeaders = mapOf(
                                    "HTTP-Referer" to FlowLoLoConfig.APP_REFERER_URL,
                                    "X-Title" to "FlowLoLo"
                                )
                            )
                            if (res is EngineResult.Success) {
                                LiveModelRegistry.refreshAll(
                                    secure.getApiKey(SecurePrefs.PROVIDER_GROQ),
                                    secure.getApiKey(SecurePrefs.PROVIDER_GEMINI),
                                    key
                                )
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
                            val res = GeminiRestClient.testConnection(
                                apiKey = key,
                                model = settings.geminiModel
                            )
                            if (res is EngineResult.Success) {
                                LiveModelRegistry.refreshAll(
                                    secure.getApiKey(SecurePrefs.PROVIDER_GROQ),
                                    key,
                                    secure.getApiKey(SecurePrefs.PROVIDER_OPENROUTER)
                                )
                            }
                            res
                        }
                    }
                }
            } else {
                key(wipeTick) {
                    CustomEndpointCard(securePrefs = secure)
                }
            }
        }

        // 5) Keyboard Theme, Height & System Layouts
        SettingsCard(
            title = "5 · Keyboard Style, Size & Layouts",
            subtitle = "SwiftKey-balanced height · applies live on all apps."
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
                            val portraitScale = h.heightDp.toFloat() / FlowLoLoConfig.HEIGHT_NORMAL_DP.toFloat()
                            val landscapeScale = portraitScale.coerceAtMost(1.08f)
                            context.prefs().edit {
                                putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, 0, 2), portraitScale)
                                putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, 1, 2), landscapeScale)
                                putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, 2, 2), portraitScale)
                                putFloat(createPrefKeyForBooleanSettings(Settings.PREF_KEYBOARD_HEIGHT_SCALE_PREFIX, 3, 2), landscapeScale)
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
            subtitle = "Word suggestions, Hinglish learning, number row and haptics"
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
                "3 live English and Hinglish suggestions above keys",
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
                "Predictions in Web & Search Apps",
                "Keep suggestions active in Chrome, chats and search boxes",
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
                "Fix obvious typos on Space while keeping Hinglish words",
                autoCorrect
            ) { enabled ->
                autoCorrect = enabled
                prefs.edit { putBoolean(Settings.PREF_AUTO_CORRECTION, enabled) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Learn My Personal Words",
                "Save names and phrases you type locally",
                addPersonalDict
            ) { enabled ->
                addPersonalDict = enabled
                prefs.edit { putBoolean(Settings.PREF_ADD_TO_PERSONAL_DICTIONARY, enabled) }
            }
            SettingToggleRow(
                "Number Row (1–0)",
                "Dedicated number row above letters",
                showNumberRow
            ) { enabled ->
                showNumberRow = enabled
                prefs.edit { putBoolean(Settings.PREF_SHOW_NUMBER_ROW, enabled) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Vibration on Keypress",
                "Tactile haptic feedback while typing",
                vibrateOn
            ) { enabled ->
                vibrateOn = enabled
                prefs.edit { putBoolean(Settings.PREF_VIBRATE_ON, enabled) }
            }
            SettingToggleRow(
                "Sound on Keypress",
                "Key click sound while typing",
                soundOn
            ) { enabled ->
                soundOn = enabled
                prefs.edit { putBoolean(Settings.PREF_SOUND_ON, enabled) }
            }
            SettingToggleRow(
                "Key Popup Preview",
                "Show zoomed key bubble on tap",
                popupOn
            ) { enabled ->
                popupOn = enabled
                prefs.edit { putBoolean(Settings.PREF_POPUP_ON, enabled) }
                KeyboardSwitcher.getInstance().setThemeNeedsReload()
            }
            SettingToggleRow(
                "Auto-Capitalization",
                "Capitalize first letter of sentences",
                autoCap
            ) { enabled ->
                autoCap = enabled
                prefs.edit { putBoolean(Settings.PREF_AUTO_CAP, enabled) }
            }
            SettingToggleRow(
                "Double-Space Period ( . )",
                "Tap Space twice for a period",
                doubleSpacePeriod
            ) { enabled ->
                doubleSpacePeriod = enabled
                prefs.edit { putBoolean(Settings.PREF_KEY_USE_DOUBLE_SPACE_PERIOD, enabled) }
            }
            SettingToggleRow(
                "Spacebar Cursor Control",
                "Swipe left or right on Space to move cursor",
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

        // Templates & Active AI Mode shortcut
        SettingsCard(
            title = "Templates & Active AI Mode",
            subtitle = "Custom folders, voice triggers & active AI style across Fix, Translate & Voice"
        ) {
            FilledTonalButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(context, FlowLoLoTemplatesActivity::class.java))
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.FolderSpecial, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Templates & Active AI Mode",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 6) Network Controls & Strictly READ-ONLY Privacy Policy
        SettingsCard(
            title = "6 · Privacy, Offline & Safety",
            subtitle = "Zero tracking · read-only privacy policy"
        ) {
            SettingToggleRow(
                "Offline Only Mode",
                "Block all cloud calls and run on-device",
                settings.offlineOnly
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(offlineOnly = v) } }
            }
            SettingToggleRow(
                "Download Packs on Wi-Fi Only",
                "Pause large model downloads on mobile data",
                settings.wifiOnlyDownloads
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(wifiOnlyDownloads = v) } }
            }
            SettingToggleRow(
                "Offline Fallback on Errors",
                "Switch to local voice if cloud fails or hits limits",
                settings.autoFallbackToOffline
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(autoFallbackToOffline = v) } }
            }
            SettingToggleRow(
                "Save Dictation History",
                "Keep recent voice runs on this phone only",
                settings.saveRunHistory
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(saveRunHistory = v) } }
            }
            SettingToggleRow(
                "Learn My Word Corrections",
                "Remember manual spelling fixes after dictation",
                settings.autoLearnCorrections
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(autoLearnCorrections = v) } }
            }

            if (!setupState.notificationsGranted) {
                OutlinedButton(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Allow Mic & Download Notifications", fontSize = 12.sp)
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
                        Text("Privacy Policy (Read-Only)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(
                            if (privacyExpanded) "Tap to collapse" else "Tap to view privacy & password safety terms",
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
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("FlowLoLo Privacy Policy", FlowLoLoConfig.DEFAULT_PRIVACY_POLICY))
                                Toast.makeText(context, "Privacy policy copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Privacy Policy", fontSize = 12.sp)
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    secure.clearAll()
                    runtime.runLogRepo.clearAll()
                    runtime.cooldowns.clearAll()
                    wipeTick++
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
private fun isDarkSettingsSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

private fun settingsChipContainerColor(selected: Boolean, isDark: Boolean): Color = when {
    selected -> Color(0xFF7C3AED)
    isDark -> Color(0xFF1E2438)
    else -> Color(0xFFEEF2F6)
}

private fun settingsChipTextColor(selected: Boolean, isDark: Boolean): Color = when {
    selected -> Color(0xFFFFFFFF)
    isDark -> Color(0xFFCBD5E1)
    else -> Color(0xFF334155)
}

private fun settingsChipBorderColor(selected: Boolean, isDark: Boolean): Color = when {
    selected -> Color.Transparent
    isDark -> Color(0xFF334155)
    else -> Color(0xFFCBD5E1)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDropdownSelector(
    title: String,
    selectedId: String,
    options: List<ModelOption>,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val currentOption = options.firstOrNull { it.id == selectedId }
    val isDark = isDarkSettingsSurface()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                .clickable { expanded = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    currentOption?.label ?: selectedId,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    currentOption?.notes ?: "Model ID: $selectedId",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (currentOption != null) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        currentOption.badge,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Choose model", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (expanded) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { expanded = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { expanded = false },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    options.forEach { opt ->
                        val isPicked = opt.id == selectedId
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isPicked) {
                                Color(0xFF7C3AED).copy(alpha = if (isDark) 0.22f else 0.10f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .border(
                                    width = if (isPicked) 1.25.dp else 1.dp,
                                    color = if (isPicked) Color(0xFF7C3AED) else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    expanded = false
                                    onSelect(opt.id)
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isPicked) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = if (isDark) Color(0xFFC4B5FD) else Color(0xFF7C3AED),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        opt.label,
                                        fontWeight = if (isPicked) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        opt.notes,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = settingsChipContainerColor(isPicked, isDark),
                                    modifier = if (isPicked) Modifier else Modifier.border(
                                        1.dp,
                                        settingsChipBorderColor(false, isDark),
                                        RoundedCornerShape(8.dp)
                                    )
                                ) {
                                    Text(
                                        opt.badge,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = settingsChipTextColor(isPicked, isDark),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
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
    val isDark = isDarkSettingsSurface()
    val containerColor = settingsChipContainerColor(selected, isDark)
    val textColor = settingsChipTextColor(selected, isDark)
    val borderColor = settingsChipBorderColor(selected, isDark)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        modifier = Modifier
            .heightIn(min = 38.dp)
            .then(
                if (selected) Modifier
                else Modifier.border(1.dp, borderColor, RoundedCornerShape(10.dp))
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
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
    val isDark = isDarkSettingsSurface()
    var keyVal by remember { mutableStateOf(securePrefs.getApiKey(providerId).orEmpty()) }
    var visible by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusOk by remember { mutableStateOf<Boolean?>(null) }
    var testing by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 0.50f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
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
                    Icon(
                        if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = "Toggle key visibility"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(portalUrl))) }
                },
                modifier = Modifier.heightIn(min = 42.dp)
            ) {
                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Get Free Key", fontSize = 11.sp, maxLines = 1, softWrap = false)
            }
            Button(
                enabled = !testing && keyVal.isNotBlank(),
                onClick = {
                    testing = true
                    statusText = null
                    statusOk = null
                    scope.launch {
                        when (val res = onTest(keyVal.trim())) {
                            is EngineResult.Success -> {
                                statusOk = true
                                statusText = "Connected · ${res.value} ms"
                            }
                            is EngineResult.Failure -> {
                                statusOk = false
                                statusText = "Failed: ${res.message}"
                            }
                            EngineResult.NotConfigured -> {
                                statusOk = false
                                statusText = "Enter API key first"
                            }
                            EngineResult.OfflineOnly -> {
                                statusOk = false
                                statusText = "Strict Offline mode is active"
                            }
                        }
                        testing = false
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF7C3AED),
                    contentColor = Color.White
                ),
                modifier = Modifier.heightIn(min = 42.dp)
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (testing) "Testing..." else "Test Key", fontSize = 11.sp, maxLines = 1, softWrap = false)
            }
        }
        statusText?.let { msg ->
            StatusResultBanner(message = msg, isSuccess = statusOk == true, isDark = isDark)
        }
    }
}

@Composable
private fun CustomEndpointCard(securePrefs: SecurePrefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDark = isDarkSettingsSurface()

    var savedPresets by remember { mutableStateOf(securePrefs.listCustomEndpointPresets()) }
    var activePresetId by remember { mutableStateOf<String?>(null) }
    var providerName by remember { mutableStateOf(securePrefs.getProviderName(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var baseUrl by remember { mutableStateOf(securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var apiKey by remember { mutableStateOf(securePrefs.getApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var apiKeyVisible by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var headerLine by remember { mutableStateOf(securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var testing by remember { mutableStateOf(false) }
    var statusOk by remember { mutableStateOf<Boolean?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.55f else 0.50f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Quick OpenAI-Compatible Presets",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AiCatalog.CUSTOM_PRESETS.forEach { preset ->
                    val isBuiltInSelected = activePresetId == null &&
                        baseUrl.trim().equals(preset.endpoint, ignoreCase = true) &&
                        (providerName.isBlank() || providerName.trim().equals(preset.name, ignoreCase = true))
                    SettingChoiceChip(preset.name, isBuiltInSelected) {
                        activePresetId = null
                        providerName = preset.name
                        baseUrl = preset.endpoint
                        model = preset.model
                        if (preset.defaultHeader.isNotBlank()) {
                            headerLine = preset.defaultHeader
                        }
                        securePrefs.putProviderName(SecurePrefs.PROVIDER_CUSTOM_LLM, preset.name)
                        securePrefs.putProviderName(SecurePrefs.PROVIDER_CUSTOM_STT, preset.name)
                        securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM, preset.endpoint)
                        securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT, preset.endpoint)
                        securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_LLM, preset.model)
                        securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_STT, preset.model)
                        statusMessage = null
                        statusOk = null
                    }
                }
            }
        }

        if (savedPresets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Saved Custom Presets (${savedPresets.size})",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    savedPresets.forEach { saved ->
                        val isSavedSelected = activePresetId == saved.id || (
                            activePresetId == null &&
                                baseUrl.trim() == saved.baseUrl &&
                                providerName.trim() == saved.name &&
                                model.trim() == saved.model
                            )
                        SavedPresetChip(
                            name = saved.name,
                            selected = isSavedSelected,
                            isDark = isDark,
                            onSelect = {
                                activePresetId = saved.id
                                providerName = saved.name
                                baseUrl = saved.baseUrl
                                apiKey = saved.apiKey
                                model = saved.model
                                headerLine = saved.headerLine
                                securePrefs.applyCustomEndpointPreset(saved)
                                statusMessage = null
                                statusOk = null
                            },
                            onDelete = {
                                securePrefs.deleteCustomEndpointPreset(saved.id)
                                savedPresets = securePrefs.listCustomEndpointPresets()
                                if (activePresetId == saved.id) {
                                    activePresetId = null
                                }
                                Toast.makeText(context, "Deleted preset \"${saved.name}\"", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = providerName,
            onValueChange = { next ->
                val currentSaved = savedPresets.firstOrNull { it.id == activePresetId }
                if (currentSaved != null && next.trim() != currentSaved.name) {
                    activePresetId = null
                }
                providerName = next
                securePrefs.putProviderName(SecurePrefs.PROVIDER_CUSTOM_LLM, next)
                securePrefs.putProviderName(SecurePrefs.PROVIDER_CUSTOM_STT, next)
            },
            label = { Text("Provider Name") },
            placeholder = { Text("e.g. My Groq, Sarvam Indic, Local Ollama") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { next ->
                baseUrl = next
                securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM, next)
                securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT, next)
            },
            label = { Text("Base URL") },
            placeholder = { Text("https://api.openai.com/v1 or http://127.0.0.1:11434/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { next ->
                apiKey = next
                securePrefs.putApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM, next)
                securePrefs.putApiKey(SecurePrefs.PROVIDER_CUSTOM_STT, next)
            },
            label = { Text("API Key") },
            placeholder = { Text("sk-... (optional for local Ollama)") },
            singleLine = true,
            visualTransformation = if (apiKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { apiKeyVisible = !apiKeyVisible }) {
                    Icon(
                        if (apiKeyVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (apiKeyVisible) "Hide API Key" else "Show API Key"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = model,
            onValueChange = { next ->
                model = next
                securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_LLM, next)
                securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_STT, next)
            },
            label = { Text("Model Name") },
            placeholder = { Text("e.g. gpt-4o-mini, sarvam-m, gemma4:latest") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = headerLine,
            onValueChange = { next ->
                headerLine = next
                securePrefs.putCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM, next)
                securePrefs.putCustomHeader(SecurePrefs.PROVIDER_CUSTOM_STT, next)
            },
            label = { Text("Optional Custom Header") },
            placeholder = { Text("e.g. api-subscription-key: xxx") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                enabled = !testing && baseUrl.isNotBlank(),
                onClick = {
                    val trimmedUrl = baseUrl.trim()
                    if (!isValidHttpEndpoint(trimmedUrl)) {
                        statusOk = false
                        statusMessage = "Enter a valid http:// or https:// Base URL first."
                        return@OutlinedButton
                    }
                    val derivedName = providerName.trim().ifBlank {
                        runCatching { URI(trimmedUrl).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Custom API"
                    }
                    val saved = securePrefs.saveCustomEndpointPreset(
                        name = derivedName,
                        baseUrl = trimmedUrl,
                        apiKey = apiKey,
                        model = model,
                        headerLine = headerLine,
                        id = activePresetId
                    )
                    if (saved != null) {
                        providerName = saved.name
                        activePresetId = saved.id
                        savedPresets = securePrefs.listCustomEndpointPresets()
                        statusOk = true
                        statusMessage = "Saved preset \"${saved.name}\" (AES-256 encrypted)"
                        Toast.makeText(context, "Saved preset \"${saved.name}\"", Toast.LENGTH_SHORT).show()
                    } else {
                        statusOk = false
                        statusMessage = "Unlock device storage to save encrypted presets."
                    }
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 1.dp, minHeight = 46.dp)
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Save Preset", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }

            Button(
                enabled = !testing && baseUrl.isNotBlank(),
                onClick = {
                    val trimmedUrl = baseUrl.trim()
                    if (!isValidHttpEndpoint(trimmedUrl)) {
                        statusOk = false
                        statusMessage = "Base URL must start with http:// or https://"
                        return@Button
                    }
                    testing = true
                    statusOk = null
                    statusMessage = null
                    scope.launch {
                        val res = OpenAiCompatClient.testEndpoint(
                            baseUrl = trimmedUrl,
                            apiKey = apiKey.trim(),
                            model = model.trim().ifBlank { "gpt-4o-mini" },
                            extraHeaders = OpenAiCompatClient.parseCustomHeaderMap(headerLine),
                            requireApiKey = false
                        )
                        when (res) {
                            is EngineResult.Success -> {
                                statusOk = true
                                statusMessage = "Connected · ${res.value} ms latency"
                            }
                            is EngineResult.Failure -> {
                                statusOk = false
                                statusMessage = if (res.code != null) {
                                    "HTTP ${res.code}: ${res.message}"
                                } else {
                                    res.message
                                }
                            }
                            EngineResult.NotConfigured -> {
                                statusOk = false
                                statusMessage = "Enter Base URL and API Key"
                            }
                            EngineResult.OfflineOnly -> {
                                statusOk = false
                                statusMessage = "Offline-Only mode is active"
                            }
                        }
                        testing = false
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF7C3AED),
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 1.dp, minHeight = 46.dp)
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (testing) "Testing..." else "Test Connection",
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        statusMessage?.let { msg ->
            StatusResultBanner(message = msg, isSuccess = statusOk == true, isDark = isDark)
        }
    }
}

@Composable
private fun SavedPresetChip(
    name: String,
    selected: Boolean,
    isDark: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    val containerColor = settingsChipContainerColor(selected, isDark)
    val textColor = settingsChipTextColor(selected, isDark)
    val borderColor = settingsChipBorderColor(selected, isDark)
    Surface(
        onClick = onSelect,
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        modifier = Modifier
            .heightIn(min = 38.dp)
            .then(
                if (selected) Modifier
                else Modifier.border(1.dp, borderColor, RoundedCornerShape(10.dp))
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 11.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
        ) {
            Text(
                text = name,
                color = textColor,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onDelete)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Delete $name",
                    tint = textColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusResultBanner(message: String, isSuccess: Boolean, isDark: Boolean) {
    val bg = when {
        isSuccess && isDark -> Color(0xFF0F2E1E)
        isSuccess -> Color(0xFFECFDF5)
        isDark -> Color(0xFF33141B)
        else -> Color(0xFFFEF2F2)
    }
    val border = if (isSuccess) Color(0xFF16A34A) else Color(0xFFDC2626)
    val fg = when {
        isSuccess && isDark -> Color(0xFF86EFAC)
        isSuccess -> Color(0xFF166534)
        isDark -> Color(0xFFFCA5A5)
        else -> Color(0xFF991B1B)
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, border.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = border,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                color = fg,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun isValidHttpEndpoint(url: String): Boolean {
    val lower = url.trim().lowercase()
    return (lower.startsWith("http://") || lower.startsWith("https://")) &&
        runCatching { URI(url.trim()).host }.getOrNull()?.isNotBlank() == true
}
