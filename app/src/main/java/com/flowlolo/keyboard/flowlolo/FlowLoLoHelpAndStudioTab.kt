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
                val latestCrashReport = remember { com.flowlolo.keyboard.latin.define.DebugFlags.readLatestCrashSummary(context) }
                if (latestCrashReport != null) {
                    OutlinedButton(
                        onClick = {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "FlowLoLo Crash Report")
                                putExtra(Intent.EXTRA_TEXT, latestCrashReport)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(share, "Share Crash Report"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Share Latest Crash Report")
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
    var letterText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        runtime.setCustomCommitCallback { dictated ->
            letterText = if (letterText.isBlank()) dictated else "$letterText $dictated"
        }
        onDispose {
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            "Tap mic, speak naturally in Hindi, Hinglish or English.",
                            fontSize = 12.sp,
                            color = Color(0xFF6B5B4E)
                        )
                    }
                    OutlinedButton(onClick = onDismiss) { Text("Close") }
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

                if (ui.errorBanner != null || ui.statusBanner != null) {
                    Text(
                        ui.errorBanner ?: ui.statusBanner.orEmpty(),
                        fontSize = 12.sp,
                        color = if (ui.errorBanner != null) Color(0xFF991B1B) else Color(0xFF46745D)
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val listening = ui.phase == DictationUiPhase.LISTENING
                    Button(
                        onClick = { runtime.onAiMicTapped() },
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
                            contentDescription = "Mic",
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
                                if (letterText.isNotBlank()) {
                                    scope.launch {
                                        val settings = FlowLoLoPrefs.snapshot.value
                                        val router = runtime.buildRouter(settings)
                                        when (val res = router.llm?.fixGrammar(letterText, settings.voiceStyle)) {
                                            is EngineResult.Success -> letterText = res.value
                                            is EngineResult.Failure -> Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                            else -> letterText = TranscriptGuards.cleanDeterministically(letterText, true, emptyList())
                                        }
                                    }
                                }
                            },
                            contentPadding = actionPad,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Polish", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }

                        FilledTonalButton(
                            onClick = {
                                if (letterText.isNotBlank()) {
                                    val hasDev = letterText.any { it in '\u0900'..'\u097F' }
                                    letterText = if (hasDev) TranscriptGuards.devanagariToRoman(letterText) else letterText
                                    scope.launch {
                                        val router = runtime.buildRouter(FlowLoLoPrefs.snapshot.value)
                                        val res = router.llm?.translate(letterText, if (hasDev) "English" else "Hinglish Roman")
                                        if (res is EngineResult.Success) letterText = res.value
                                    }
                                }
                            },
                            contentPadding = actionPad,
                            modifier = Modifier.weight(1.15f)
                        ) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Translate", fontSize = 11.sp, maxLines = 1, softWrap = false)
                        }

                        FilledTonalButton(
                            onClick = {
                                if (ui.phase == DictationUiPhase.SPEAKING) runtime.stopSpeech()
                                else if (letterText.isNotBlank()) runtime.speakText(letterText)
                            },
                            contentPadding = actionPad,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(14.dp))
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
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Paper Studio Note", letterText))
                                Toast.makeText(context, "Copied note", Toast.LENGTH_SHORT).show()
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
