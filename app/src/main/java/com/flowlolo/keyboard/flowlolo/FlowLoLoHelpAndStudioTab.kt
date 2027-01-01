package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

@Composable
fun FlowLoLoHelpTab(
    setupState: SetupState,
    settings: FlowLoLoSettings
) {
    val context = LocalContext.current
    val rkProfile = remember { BusinessProfile.load(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cross-App Reliability Diagnostic Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cross-App System Diagnostics", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                DiagLine("Keyboard Enabled in Android Settings", setupState.enabledInSystem)
                DiagLine("Active Default Keyboard = FlowLoLo", setupState.selectedAsCurrent)
                DiagLine("Microphone Permission (RECORD_AUDIO)", setupState.micGranted)
                DiagLine("Android Notifications Allowed", setupState.notificationsGranted)
                DiagLine("Active Speech Engine (${settings.speechProvider.label})", true)
                val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                var latestCrashReport by remember {
                    mutableStateOf(com.flowlolo.keyboard.latin.define.DebugFlags.readLatestCrashSummary(context))
                }
                DisposableEffect(lifecycleOwner) {
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                            latestCrashReport = com.flowlolo.keyboard.latin.define.DebugFlags.readLatestCrashSummary(context)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                val reportText = latestCrashReport
                if (reportText != null) {
                    Text(
                        text = reportText.take(600),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f))
                            .padding(8.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                runCatching {
                                    cm?.setPrimaryClip(ClipData.newPlainText("FlowLoLo Crash Report", reportText))
                                }
                                Toast.makeText(context, "Crash report copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Copy Report", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                        OutlinedButton(
                            onClick = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "FlowLoLo Crash Report")
                                    putExtra(Intent.EXTRA_TEXT, reportText)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(share, "Share Crash Report"))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Share Report", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
                Text(
                    "Note: Password & OTP boxes automatically lock voice & AI history on Android for security. Every chat, email, browser, and note app works normally.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // FlowLoLo User Manual (Every Button, Mode & Shortcut Explained Simply)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("FlowLoLo Complete User Manual", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("• Top Violet Mic (AI Voice): Speak Hindi, Hinglish, or English — cleans filler words, fixes grammar, or translates per your Speak-In / Write-As rule.", fontSize = 12.sp)
                Text("• Hold ',' or '.' -> Voice Mic (No-Download Live Voice): Instant continuous Android live typing as you speak — zero download & zero AI rewrite.", fontSize = 12.sp)
                Text("• Fix & Trans: 1-tap grammar/spelling cleanup or instant English <-> Hinglish <-> Devanagari translation of selected/typed text.", fontSize = 12.sp)
                Text("• Read Aloud (Speaker Icon): Speaks selected or typed text using natural Female or Male studio voices (set in Settings -> Read Aloud).", fontSize = 12.sp)
                Text("• Draw & Signature Pad (Pen Icon): Sketch doodles or save reusable transparent/crisp PNG signatures and send straight into chats.", fontSize = 12.sp)
                Text("• Search & Ask AI (Magnifier Icon): Type right on your keyboard to ask AI or jump to Bing, Google, and YouTube.", fontSize = 12.sp)
                Text("• Emojis, Kaomoji & GIFs: Search animated Noto GIFs, Emoticons (ツ), or Vibes straight from the emoji search bar and use ⌫ to cut/delete.", fontSize = 12.sp)
                Text("• Quick Clipboard Strip: Clipboard, Copy & Paste icons sit right beside your 3 word predictions for 1-tap clip pinning and paste.", fontSize = 12.sp)
            }
        }

        // Device RAM & Model Sizing Guide
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Offline Pack & RAM Guide", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("• 3–4 GB RAM phones: Use Whisper Tiny (42 MB) or Moonshine v2 + System TTS for fast, zero-lag dictation.", fontSize = 12.sp)
                Text("• 6–8 GB+ RAM phones: Whisper Base (85 MB) or Studio Piper Female/Male voices (~21–35 MB) work effortlessly offline.", fontSize = 12.sp)
                Text("• Any RAM with Internet: Free Groq Whisper v3 Turbo or Gemini Live (0 MB local model download).", fontSize = 12.sp)
            }
        }

        // Optional Creator Templates Toolkit
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Creator Templates Pack", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "10 quick reusable drafts for creator pitches, follow-ups, deliverables checklists & briefs.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { context.startActivity(Intent(context, FlowLoLoTemplatesActivity::class.java)) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Browse 10 Creator Voice Templates")
                }
            }
        }

        // Public Community Only (Zero emails or personal phone numbers)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Community & Updates", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Join our official FlowLoLo WhatsApp Community Group for tips, releases, and user support.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FlowLoLoConfig.RK_WHATSAPP_GROUP_URL)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Join WhatsApp Community Group") }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DiagLine(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) Color(0xFF16A34A) else Color(0xFFDC2626),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 12.sp)
    }
}

/**
 * Tactile Typewriter Paper & Ink Studio (inspired by NoType's warm stationery canvas):
 * Users can dictate directly onto stationery, polish with AI Fix, translate Hinglish/Hindi/English,
 * listen back with Read Aloud, and copy cleanly.
 */
@Composable
fun PaperAndInkStudioDialog(
    runtime: FlowLoLoEngineRuntime,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by runtime.uiState.collectAsState()
    val settings by FlowLoLoPrefs.snapshot.collectAsState()
    val audioLevel by runtime.audioLevelFlow.collectAsState()
    val elapsedSec by runtime.elapsedSecondsFlow.collectAsState()
    var letterText by remember { mutableStateOf("") }
    var busyLabel by remember { mutableStateOf<String?>(null) }
    var studioNotice by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        runtime.setStudioSessionActive(true)
        runtime.setCustomCommitCallback { dictated ->
            val clean = dictated.trim()
            if (clean.isNotEmpty()) {
                letterText = if (letterText.isBlank()) clean else "$letterText $clean"
                studioNotice = null
            }
        }
        onDispose {
            runtime.setStudioSessionActive(false)
            runtime.setCustomCommitCallback(null)
            runtime.cancelActiveWork()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFFFAF6EB) // Warm typewriter paper
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Paper & Ink Studio",
                            fontFamily = FontFamily.Serif,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF2B2118)
                        )
                        Text(
                            "Tap mic, pick tone/language, speak until Done.",
                            fontSize = 12.sp,
                            color = Color(0xFF6B5B4E)
                        )
                    }
                    OutlinedButton(onClick = onDismiss) { Text("Close") }
                }

                // Inline Tone & Language selector directly in Paper & Ink Studio
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        Triple("Natural", FlowLoLoConfig.VoiceStyle.NEUTRAL, true),
                        Triple("Casual", FlowLoLoConfig.VoiceStyle.CASUAL, true),
                        Triple("Formal", FlowLoLoConfig.VoiceStyle.FORMAL, true),
                        Triple("Exact", settings.voiceStyle, false)
                    ).forEach { (label, style, fixGram) ->
                        val selected = if (!fixGram) !settings.fixGrammarAsISpeak else (settings.fixGrammarAsISpeak && settings.voiceStyle == style)
                        Surface(
                            color = if (selected) Color(0xFF7C3AED) else Color(0xFFEDE8DC),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    FlowLoLoPrefs.update(context) {
                                        it.copy(voiceStyle = style, fixGrammarAsISpeak = fixGram)
                                    }
                                }
                            }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    label,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.White else Color(0xFF2B2118)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowLoLoConfig.SpeakIn.entries.forEach { sp ->
                        val selected = settings.speakIn == sp
                        val shortLabel = when (sp) {
                            FlowLoLoConfig.SpeakIn.AUTO -> "Auto"
                            FlowLoLoConfig.SpeakIn.HINDI -> "Hi / Hing"
                            FlowLoLoConfig.SpeakIn.ENGLISH -> "English"
                        }
                        Surface(
                            color = if (selected) Color(0xFF1E1B4B) else Color(0xFFEDE8DC),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = sp) } }
                            }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(vertical = 7.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    shortLabel,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.Medium,
                                    color = if (selected) Color.White else Color(0xFF2B2118)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = letterText,
                    onValueChange = { letterText = it },
                    placeholder = { Text("Your words appear here with warm ink clarity...") },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontSize = 17.sp,
                        lineHeight = 25.sp,
                        color = Color(0xFF1F1610)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(14.dp)
                )

                val listening = ui.phase == DictationUiPhase.LISTENING
                val processing = ui.phase == DictationUiPhase.PROCESSING
                if (listening || processing) {
                    Surface(
                        color = Color(0xFFF3EFE6),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (processing) "Transcribing..." else "${ui.activeSttLabel.ifBlank { "Voice" }} · ${elapsedSec / 60}:${(elapsedSec % 60).toString().padStart(2, '0')} · level ${(audioLevel * 100).toInt()}%",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (listening) Color(0xFF991B1B) else Color(0xFF7C3AED)
                                )
                                Text(
                                    "Tap Stop to finish",
                                    fontSize = 11.sp,
                                    color = Color(0xFF6B5B4E)
                                )
                            }
                            if (ui.livePartialText.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    ui.livePartialText,
                                    fontSize = 13.sp,
                                    color = Color(0xFF1F1610),
                                    maxLines = 2
                                )
                            }
                        }
                    }
                } else if (ui.errorBanner != null || studioNotice != null || ui.statusBanner != null) {
                    Text(
                        ui.errorBanner ?: studioNotice ?: ui.statusBanner.orEmpty(),
                        fontSize = 12.sp,
                        color = if (ui.errorBanner != null) Color(0xFF991B1B) else Color(0xFF46745D)
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Button(
                        onClick = {
                            studioNotice = null
                            runtime.onAiMicTapped()
                        },
                        enabled = !processing,
                        shape = CircleShape,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (listening) Color(FlowLoLoConfig.COLOR_LISTENING_RED)
                            else Color(FlowLoLoConfig.COLOR_VIOLET)
                        ),
                        modifier = Modifier.size(58.dp)
                    ) {
                        Icon(
                            if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (listening) "Stop Dictation" else "Start Dictation",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val actionPad = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                        FilledTonalButton(
                            onClick = {
                                if (letterText.isBlank()) {
                                    studioNotice = "Speak or type text first."
                                    return@FilledTonalButton
                                }
                                busyLabel = "Polish"
                                studioNotice = null
                                scope.launch {
                                    val settingsNow = FlowLoLoPrefs.snapshot.value
                                    val router = runtime.buildRouter(settingsNow)
                                    val llm = router.llm
                                    if (llm != null && (llm.kind == EngineKind.OFFLINE || router.canUseOnline())) {
                                        when (val res = llm.fixGrammar(letterText, settingsNow.voiceStyle)) {
                                            is EngineResult.Success -> {
                                                letterText = TranscriptGuards.guardLlmCleanup(
                                                    letterText, res.value, settingsNow.removeFillers, runtime.vocabStore.state.value.mappings
                                                )
                                                studioNotice = "Polished (${settingsNow.voiceStyle.label})"
                                            }
                                            is EngineResult.Failure -> {
                                                letterText = TranscriptGuards.cleanDeterministically(letterText, true, runtime.vocabStore.state.value.mappings)
                                                studioNotice = "${res.message} — applied basic cleanup"
                                            }
                                            else -> {
                                                letterText = TranscriptGuards.cleanDeterministically(letterText, true, runtime.vocabStore.state.value.mappings)
                                                studioNotice = "Applied offline cleanup (add free API key for AI polish)"
                                            }
                                        }
                                    } else {
                                        letterText = TranscriptGuards.cleanDeterministically(letterText, true, runtime.vocabStore.state.value.mappings)
                                        studioNotice = "Applied offline cleanup"
                                    }
                                    busyLabel = null
                                }
                            },
                            enabled = busyLabel == null,
                            contentPadding = actionPad,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(if (busyLabel == "Polish") "..." else "Polish", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }

                        FilledTonalButton(
                            onClick = {
                                if (letterText.isBlank()) {
                                    studioNotice = "Speak or type text first."
                                    return@FilledTonalButton
                                }
                                val hasDev = letterText.any { it in '\u0900'..'\u097F' }
                                val target = if (hasDev) "natural English" else "Hinglish Roman"
                                busyLabel = "Trans"
                                studioNotice = null
                                scope.launch {
                                    val settingsNow = FlowLoLoPrefs.snapshot.value
                                    val router = runtime.buildRouter(settingsNow)
                                    val llm = router.llm
                                    if (llm != null && (llm.kind == EngineKind.OFFLINE || router.canUseOnline())) {
                                        when (val res = llm.translate(letterText, target)) {
                                            is EngineResult.Success -> {
                                                letterText = TranscriptGuards.stripReasoningBlocks(res.value).trim()
                                                studioNotice = "Translated -> $target"
                                            }
                                            is EngineResult.Failure -> {
                                                if (hasDev) {
                                                    letterText = TranscriptGuards.devanagariToRoman(letterText)
                                                    studioNotice = "Converted to Hinglish Roman (AI error: ${res.message})"
                                                } else {
                                                    studioNotice = res.message
                                                }
                                            }
                                            EngineResult.NotConfigured -> {
                                                if (hasDev) {
                                                    letterText = TranscriptGuards.devanagariToRoman(letterText)
                                                    studioNotice = "Converted to Hinglish (add API key for full translation)"
                                                } else {
                                                    studioNotice = "Add Groq, OpenRouter Free, or Gemini key in Voice tab to translate"
                                                }
                                            }
                                            EngineResult.OfflineOnly -> {
                                                if (hasDev) {
                                                    letterText = TranscriptGuards.devanagariToRoman(letterText)
                                                    studioNotice = "Offline transliteration -> Hinglish Roman"
                                                } else {
                                                    studioNotice = "Turn off Offline-Only mode to translate"
                                                }
                                            }
                                        }
                                    } else {
                                        if (hasDev) {
                                            letterText = TranscriptGuards.devanagariToRoman(letterText)
                                            studioNotice = "Converted to Hinglish Roman"
                                        } else {
                                            studioNotice = "Add Groq / OpenRouter / Gemini key for translation"
                                        }
                                    }
                                    busyLabel = null
                                }
                            },
                            enabled = busyLabel == null,
                            contentPadding = actionPad,
                            modifier = Modifier.weight(1.15f)
                        ) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(if (busyLabel == "Trans") "..." else "Translate", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }

                        FilledTonalButton(
                            onClick = {
                                if (ui.phase == DictationUiPhase.SPEAKING) runtime.stopSpeech()
                                else if (letterText.isNotBlank()) runtime.speakText(letterText)
                                else studioNotice = "Write or dictate text first."
                            },
                            contentPadding = actionPad,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (ui.phase == DictationUiPhase.SPEAKING) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                if (ui.phase == DictationUiPhase.SPEAKING) "Stop" else "Read",
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                if (letterText.isNotBlank()) {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Paper Studio Note", letterText))
                                    studioNotice = "Copied note"
                                    Toast.makeText(context, "Copied note", Toast.LENGTH_SHORT).show()
                                }
                            },
                            contentPadding = actionPad,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Copy", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}
