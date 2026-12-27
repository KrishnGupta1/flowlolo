package com.flowlolo.keyboard.flowlolo

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.flowlolo.keyboard.keyboard.KeyboardSwitcher
import com.flowlolo.keyboard.keyboard.KeyboardTheme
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

    var privacyText by remember(settings.privacyPolicyMarkdown) { mutableStateOf(settings.privacyPolicyMarkdown) }
    var editingPrivacy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // SECTION 1: Speech Engine (STT) — Single-Active Toggle
        SettingsCard("1 · Speech Recognition (STT)", "One active engine converts voice into raw text.") {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.SpeechProvider.entries.forEach { p ->
                    ChoiceChip(p.label, settings.speechProvider == p) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(speechProvider = p) } }
                    }
                }
            }
            when (settings.speechProvider) {
                FlowLoLoConfig.SpeechProvider.GROQ -> {
                    Text("Groq STT Model", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiCatalog.GROQ_STT_MODELS.forEach { m ->
                            ChoiceChip("${m.label} (${m.badge})", settings.groqSttModel == m.id) {
                                scope.launch { FlowLoLoPrefs.update(context) { it.copy(groqSttModel = m.id) } }
                            }
                        }
                    }
                }
                FlowLoLoConfig.SpeechProvider.GEMINI_LIVE -> {
                    Text("Gemini Live WebSocket Model", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiCatalog.GEMINI_LIVE_MODELS.forEach { m ->
                            ChoiceChip("${m.label} (${m.badge})", settings.geminiLiveModel == m.id) {
                                scope.launch { FlowLoLoPrefs.update(context) { it.copy(geminiLiveModel = m.id) } }
                            }
                        }
                    }
                }
                FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI -> {
                    Text("OpenRouter Audio Model", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiCatalog.OPENROUTER_AUDIO_MODELS.forEach { m ->
                            ChoiceChip("${m.label} (${m.badge})", settings.openRouterAudioModel == m.id) {
                                scope.launch { FlowLoLoPrefs.update(context) { it.copy(openRouterAudioModel = m.id) } }
                            }
                        }
                    }
                }
                else -> {}
            }
        }

        // SECTION 2: AI Brain (LLM) — Single-Active Toggle
        SettingsCard("2 · AI Cleanup & Assistant (LLM)", "Fixes grammar, Hinglish/Hindi formatting, AI Fix & RK drafts.") {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.LlmProvider.entries.forEach { p ->
                    ChoiceChip(p.label, settings.llmProvider == p) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(llmProvider = p) } }
                    }
                }
            }
            val models = when (settings.llmProvider) {
                FlowLoLoConfig.LlmProvider.GROQ -> AiCatalog.GROQ_LLM_MODELS
                FlowLoLoConfig.LlmProvider.OPENROUTER -> AiCatalog.OPENROUTER_LLM_MODELS
                FlowLoLoConfig.LlmProvider.GEMINI -> AiCatalog.GEMINI_LLM_MODELS
                else -> emptyList()
            }
            if (models.isNotEmpty()) {
                val activeId = when (settings.llmProvider) {
                    FlowLoLoConfig.LlmProvider.GROQ -> settings.groqLlmModel
                    FlowLoLoConfig.LlmProvider.OPENROUTER -> settings.openRouterModel
                    FlowLoLoConfig.LlmProvider.GEMINI -> settings.geminiModel
                    else -> ""
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    models.forEach { m ->
                        ChoiceChip("${m.label} · ${m.badge}", activeId == m.id) {
                            scope.launch {
                                FlowLoLoPrefs.update(context) { cur ->
                                    when (settings.llmProvider) {
                                        FlowLoLoConfig.LlmProvider.GROQ -> cur.copy(groqLlmModel = m.id)
                                        FlowLoLoConfig.LlmProvider.OPENROUTER -> cur.copy(openRouterModel = m.id)
                                        FlowLoLoConfig.LlmProvider.GEMINI -> cur.copy(geminiModel = m.id)
                                        else -> cur
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // SECTION 3: Text-to-Speech (Read Aloud)
        SettingsCard("3 · Read Aloud Voice (TTS)", "Speaks replies or selected messages clearly.") {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.TtsProvider.entries.forEach { t ->
                    ChoiceChip(t.label, settings.ttsProvider == t) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(ttsProvider = t) } }
                    }
                }
            }
            if (settings.ttsProvider == FlowLoLoConfig.TtsProvider.GROQ_ORPHEUS) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiCatalog.GROQ_TTS_VOICES.forEach { v ->
                        ChoiceChip(v.label, settings.groqTtsVoice == v.id) {
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(groqTtsVoice = v.id) } }
                        }
                    }
                }
            } else if (settings.ttsProvider == FlowLoLoConfig.TtsProvider.GEMINI_TTS) {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiCatalog.GEMINI_TTS_MODELS.forEach { m ->
                        ChoiceChip(m.label, settings.geminiTtsModel == m.id) {
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(geminiTtsModel = m.id) } }
                        }
                    }
                }
            }
            OutlinedButton(onClick = { runtime.speakText("Namaste! FlowLoLo voice engine bilkul ready hai.") }) {
                Text("Test Voice Playback")
            }
        }

        // SECTION 4: API Keys (EncryptedSharedPreferences + Live Ping Test)
        SettingsCard("4 · API Keys & Custom URLs (BYOK)", "Encrypted with Android Keystore AES-256. Never shared.") {
            ApiKeyCard(
                title = "Groq (Fastest Free Tier · Whisper v3 + GPT-OSS/Qwen)",
                providerId = SecurePrefs.PROVIDER_GROQ,
                portalUrl = FlowLoLoConfig.GROQ_CONSOLE_URL,
                hint = "gsk_...",
                securePrefs = secure,
                onTest = { key ->
                    OpenAiCompatClient.testEndpoint("https://api.groq.com/openai/v1", key, settings.groqLlmModel)
                }
            )
            ApiKeyCard(
                title = "OpenRouter (:free LLMs + Nemotron Omni Audio)",
                providerId = SecurePrefs.PROVIDER_OPENROUTER,
                portalUrl = FlowLoLoConfig.OPENROUTER_KEYS_URL,
                hint = "sk-or-v1-...",
                securePrefs = secure,
                onTest = { key ->
                    OpenAiCompatClient.testEndpoint(
                        "https://openrouter.ai/api/v1",
                        key,
                        settings.openRouterModel,
                        mapOf("HTTP-Referer" to FlowLoLoConfig.RK_WEBSITE, "X-Title" to "FlowLoLo")
                    )
                }
            )
            ApiKeyCard(
                title = "Google Gemini & Gemini Live API",
                providerId = SecurePrefs.PROVIDER_GEMINI,
                portalUrl = FlowLoLoConfig.GEMINI_KEYS_URL,
                hint = "AIza...",
                securePrefs = secure,
                onTest = { key ->
                    GeminiRestClient.testConnection(key, settings.geminiModel)
                }
            )

            // Custom OpenAI-Compatible Endpoint (Sarvam AI, Ollama, vLLM, Self-hosted)
            CustomEndpointCard(securePrefs = secure)
        }

        // SECTION 5: Look & Feel + Advanced Keyboards
        SettingsCard("5 · Look, Height & Hindi Keyboard", "Switches live across the active system keyboard.") {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowLoLoConfig.KeyboardThemePreset.entries.forEach { preset ->
                    ChoiceChip(preset.label, settings.themePreset == preset) {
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
                    ChoiceChip("${h.label} (${h.heightDp}dp)", settings.heightPreset == h) {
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

            FilledTonalButton(onClick = {
                context.startActivity(
                    Intent(context, SettingsActivity::class.java).apply {
                        putExtra("show_welcome_wizard", false)
                    }
                )
            }) {
                Icon(Icons.Rounded.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Full Layouts, Gestures & Dictionaries")
            }
        }

        // SECTION 6: Network, Notifications & Editable Privacy Policy (PRD Section 6.5)
        SettingsCard("6 · Network, Notifications & Privacy", "Strict data control — editable policy.") {
            ToggleRow("Offline-only mode", "Block every online API request strictly", settings.offlineOnly) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(offlineOnly = v) } }
            }
            ToggleRow("Auto-fallback on timeout/429", "Drop smoothly to On-Device model when network drops", settings.autoFallbackToOffline) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(autoFallbackToOffline = v) } }
            }
            ToggleRow("Save local Run Log", "Tracks personal words & latency metrics only on phone", settings.saveRunHistory) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(saveRunHistory = v) } }
            }
            ToggleRow("Auto-learn repeated corrections", "Learns spelling when you manually fix a dictated word twice", settings.autoLearnCorrections) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(autoLearnCorrections = v) } }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRequestPermissions, modifier = Modifier.weight(1f)) {
                    Text(
                        if (setupState.notificationsGranted && setupState.micGranted) "Permissions OK ✓"
                        else "Allow Mic & Alerts"
                    )
                }
                OutlinedButton(onClick = { editingPrivacy = !editingPrivacy }) {
                    Text(if (editingPrivacy) "Done Editing" else "Privacy Policy")
                }
            }

            if (editingPrivacy) {
                OutlinedTextField(
                    value = privacyText,
                    onValueChange = { privacyText = it },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(privacyPolicyMarkdown = privacyText) } }
                        editingPrivacy = false
                        Toast.makeText(context, "Privacy policy saved", Toast.LENGTH_SHORT).show()
                    }) { Text("Save Policy") }
                    OutlinedButton(onClick = {
                        privacyText = FlowLoLoConfig.DEFAULT_PRIVACY_POLICY
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(privacyPolicyMarkdown = privacyText) } }
                    }) { Text("Reset Default") }
                }
            }

            OutlinedButton(
                onClick = {
                    secure.clearAll()
                    runtime.runLogRepo.clearAll()
                    runtime.cooldowns.clearAll()
                    Toast.makeText(context, "Cleared API keys & local logs", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Wipe Encrypted API Keys & Dictation History")
            }
        }
        Spacer(Modifier.height(12.dp))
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
                    Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "Toggle visibility")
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
                            EngineResult.OfflineOnly -> "Offline only active"
                        }
                        testing = false
                    }
                }
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (testing) "Testing..." else "Test", fontSize = 11.sp)
            }
        }
        statusText?.let {
            Text(
                text = it,
                fontSize = 11.sp,
                color = if (it.startsWith("Connected")) Color(0xFF16A34A) else MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun CustomEndpointCard(securePrefs: SecurePrefs) {
    val scope = rememberCoroutineScope()
    var baseUrl by remember { mutableStateOf(securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var model by remember { mutableStateOf(securePrefs.getModel(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var apiKey by remember { mutableStateOf(securePrefs.getApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var customHeader by remember { mutableStateOf(securePrefs.getCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM).orEmpty()) }
    var testStatus by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Custom OpenAI-Compatible Endpoint (Sarvam / Ollama / Self-Hosted)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AiCatalog.CUSTOM_PRESETS.forEach { preset ->
                ChoiceChip(preset.name, baseUrl == preset.endpoint) {
                    baseUrl = preset.endpoint
                    model = preset.model
                    securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM, baseUrl)
                    securePrefs.putEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT, baseUrl)
                    securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_LLM, model)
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = model,
                onValueChange = {
                    model = it
                    securePrefs.putModel(SecurePrefs.PROVIDER_CUSTOM_LLM, it)
                },
                label = { Text("Model ID") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    securePrefs.putApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM, it)
                    securePrefs.putApiKey(SecurePrefs.PROVIDER_CUSTOM_STT, it)
                },
                label = { Text("Optional Key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = customHeader,
            onValueChange = {
                customHeader = it
                securePrefs.putCustomHeader(SecurePrefs.PROVIDER_CUSTOM_LLM, it)
                securePrefs.putCustomHeader(SecurePrefs.PROVIDER_CUSTOM_STT, it)
            },
            label = { Text("Optional Header (Name: Value)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            enabled = baseUrl.isNotBlank() && model.isNotBlank(),
            onClick = {
                testStatus = "Connecting..."
                scope.launch {
                    val res = OpenAiCompatClient.testEndpoint(
                        baseUrl = baseUrl,
                        apiKey = apiKey,
                        model = model,
                        extraHeaders = OpenAiCompatClient.parseCustomHeaderMap(customHeader),
                        requireApiKey = false
                    )
                    testStatus = when (res) {
                        is EngineResult.Success -> "Connected ✓ (${res.value} ms)"
                        is EngineResult.Failure -> "Failed: ${res.message}"
                        else -> "Invalid config"
                    }
                }
            }
        ) { Text("Test Custom Endpoint") }
        testStatus?.let { Text(it, fontSize = 11.sp) }
    }
}
