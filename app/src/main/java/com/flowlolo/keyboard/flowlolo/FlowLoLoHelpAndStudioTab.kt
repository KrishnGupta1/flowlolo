package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.flowlolo.keyboard.latin.BuildConfig
import com.flowlolo.keyboard.latin.common.Links
import kotlinx.coroutines.launch

@Composable
fun FlowLoLoHelpTab(
    setupState: SetupState,
    settings: FlowLoLoSettings
) {
    val context = LocalContext.current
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

    val hasIncompleteSetup = !setupState.enabledInSystem ||
        !setupState.selectedAsCurrent ||
        !setupState.micGranted ||
        !setupState.notificationsGranted
    var diagnosticsExpanded by remember { mutableStateOf(hasIncompleteSetup || latestCrashReport != null) }
    var manualExpanded by remember { mutableStateOf(false) }
    var ramGuideExpanded by remember { mutableStateOf(false) }
    var licensesExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1) Collapsible Cross-App System Diagnostics (expanded automatically if setup incomplete)
        val diagSubtitle = when {
            hasIncompleteSetup -> "Setup check incomplete · tap to inspect"
            latestCrashReport != null -> "All checks ready · crash report captured"
            else -> "All system checks passing"
        }
        HelpAccordionCard(
            title = "Cross-App System Diagnostics",
            subtitle = diagSubtitle,
            expanded = diagnosticsExpanded,
            onToggle = { diagnosticsExpanded = !diagnosticsExpanded }
        ) {
            DiagLine("Keyboard Enabled in Android Settings", setupState.enabledInSystem)
            DiagLine("Active Default Keyboard = FlowLoLo", setupState.selectedAsCurrent)
            DiagLine("Microphone Permission (RECORD_AUDIO)", setupState.micGranted)
            DiagLine("Android Notifications Allowed", setupState.notificationsGranted)
            DiagLine("Active Speech Engine (${settings.speechProvider.label})", true)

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
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2) Collapsible Complete User Manual
        HelpAccordionCard(
            title = "FlowLoLo Complete User Manual",
            subtitle = "Voice Mic, Fix & Trans, Read Aloud, Draw, Rich Media & Clipboard",
            expanded = manualExpanded,
            onToggle = { manualExpanded = !manualExpanded }
        ) {
            ManualBullet("Top Violet Mic (AI Voice)", "Speak Hindi, Hinglish, or English — cleans fillers, fixes grammar, or translates per your Speak-In / Write-As rules.")
            ManualBullet("Hold ',' or '.' -> Live Voice", "Instant continuous Android live typing as you speak — zero download & zero AI rewrite.")
            ManualBullet("Fix & Trans", "1-tap grammar cleanup or instant English <-> Hinglish <-> Devanagari translation of selected or typed text.")
            ManualBullet("Read Aloud (Speaker)", "Speaks selected or typed text using natural Female or Male studio voices (set in Settings -> Read Aloud).")
            ManualBullet("Draw & Signature Pad (Pen)", "Sketch doodles or save up to 6 reusable crisp PNG signatures and send straight into chats.")
            ManualBullet("Search & Ask AI (Magnifier)", "Type right on your keyboard to ask AI or jump to Bing, Google, and YouTube.")
            ManualBullet("5-Tab Rich Media Picker", "Browse Emoji, Kaomoji (:-)), Emoji Art, Stickers & animated Noto GIFs, with grapheme-safe backspace.")
            ManualBullet("2-Column Clipboard & Floating Mode", "Pin clips, search history, open the 50/50 split preview modal, or drag/resize Floating & One-Handed modes.")
        }

        // 3) Collapsible Offline Pack & RAM Guide
        HelpAccordionCard(
            title = "Offline Pack & RAM Guide",
            subtitle = "Recommended Whisper, Moonshine, Kokoro, Supertonic, Kitten & Piper models",
            expanded = ramGuideExpanded,
            onToggle = { ramGuideExpanded = !ramGuideExpanded }
        ) {
            ManualBullet("3–4 GB RAM phones", "Use Whisper Tiny or Moonshine Tiny + Kitten Nano EN (31 MB) or Piper Hindi/EN voices (21 MB).")
            ManualBullet("6–8 GB+ RAM phones", "Whisper Base + Kokoro 82M Studio (Hindi + EN) or Supertonic Studio run smoothly offline.")
            ManualBullet("Any RAM with Internet", "Free Groq Whisper v3 Turbo, OpenRouter, or Gemini Live require 0 MB of local model storage.")
        }

        // 4) Creator Templates & Active AI Mode Card
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Creator Templates & Active AI Mode", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "Manage custom folders, voice triggers & active AI rules powering Fix, Translate, Ask AI & Voice.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = {
                        runCatching { context.startActivity(Intent(context, FlowLoLoTemplatesActivity::class.java)) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                ) {
                    Text("Open Templates & Active AI Mode", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
        }

        // 5) About FlowLoLo + Community + Collapsible Open Source Licenses (all 3 root licenses)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("About FlowLoLo", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            "FlowLoLo · ${BuildConfig.VERSION_NAME}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    "Privacy-first Hindi, Hinglish & English AI keyboard with offline Whisper/Kokoro/Supertonic/Piper voice packs, BYOK cloud AI, 2-column clipboard, and rich media.",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Links.FLOWLOLO_GITHUB)))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minWidth = 1.dp, minHeight = 44.dp)
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("GitHub", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FlowLoLoConfig.RK_WHATSAPP_GROUP_URL)))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1.35f)
                            .defaultMinSize(minWidth = 1.dp, minHeight = 44.dp)
                    ) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("WhatsApp Community", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { licensesExpanded = !licensesExpanded }
                            .heightIn(min = 44.dp)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Open Source Licenses", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(
                                "GPL v3.0 · Apache 2.0 · CC-BY-SA-4.0",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (licensesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (licensesExpanded) "Collapse Open Source Licenses" else "Expand Open Source Licenses",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = licensesExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "FlowLoLo is free and open-source software covering three root license files in the repository:",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Attributions: HeliBoard (AOSP / OpenBoard fork, GPL-3.0-only), Sherpa-ONNX (Apache-2.0), Piper TTS (MIT), and Noto Emoji (Apache-2.0 / CC-BY-4.0).",
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            listOf(
                                "GNU GPL v3.0 (LICENSE)" to Links.FLOWLOLO_LICENSE,
                                "Apache License 2.0 (LICENSE-Apache-2.0)" to Links.FLOWLOLO_APACHE_LICENSE,
                                "CC-BY-SA-4.0 (LICENSE-CC-BY-SA-4.0)" to Links.FLOWLOLO_CC_BY_SA_LICENSE
                            ).forEach { (label, url) ->
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(label, fontSize = 11.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun HelpAccordionCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        subtitle,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    content()
                }
            }
        }
    }
}

@Composable
private fun ManualBullet(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("• $title", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Text(description, fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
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
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            "Paper & Ink Studio",
                            fontFamily = FontFamily.Serif,
                            fontSize = 23.sp,
                            letterSpacing = 0.2.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF2B2118)
                        )
                        Text(
                            "Tap mic, pick tone & language, speak until Done.",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = Color(0xFF6B5B4E)
                        )
                    }
                    OutlinedButton(
                        onClick = onDismiss,
                        border = BorderStroke(1.dp, Color(0xFFD6CBB8)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 42.dp)
                    ) {
                        Text(
                            "Close",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF2B2118),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Inline Tone & Language selector directly in Paper & Ink Studio
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                color = if (selected) Color(0xFF7C3AED) else Color(0xFFEFE9DC),
                                shape = RoundedCornerShape(10.dp),
                                border = if (selected) null else BorderStroke(1.dp, Color(0xFFD8CEBE)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp),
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
                                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                                ) {
                                    Text(
                                        label,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (selected) Color.White else Color(0xFF2B2118)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                color = if (selected) Color(0xFF7C3AED) else Color(0xFFEFE9DC),
                                shape = RoundedCornerShape(10.dp),
                                border = if (selected) null else BorderStroke(1.dp, Color(0xFFD8CEBE)),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 36.dp),
                                onClick = {
                                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = sp) } }
                                }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp)
                                ) {
                                    Text(
                                        shortLabel,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) Color.White else Color(0xFF2B2118)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = letterText,
                    onValueChange = { letterText = it },
                    placeholder = {
                        Text(
                            "Your words appear here with warm ink clarity...",
                            fontFamily = FontFamily.Serif,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                            color = Color(0xFF8C7D6B)
                        )
                    },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Serif,
                        fontSize = 17.sp,
                        lineHeight = 27.sp,
                        letterSpacing = 0.2.sp,
                        color = Color(0xFF1F1610)
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFFFFFDF8),
                        unfocusedContainerColor = Color(0xFFFFFDF8),
                        focusedBorderColor = Color(0xFF7C3AED),
                        unfocusedBorderColor = Color(0xFFD8CEBE),
                        cursorColor = Color(0xFF7C3AED),
                        focusedTextColor = Color(0xFF1F1610),
                        unfocusedTextColor = Color(0xFF1F1610)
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
                        color = if (listening) Color(0xFFFEF2F2) else Color(0xFFF5F3FF),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (listening) Color(0xFFFCA5A5) else Color(0xFFC4B5FD)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (processing) "Transcribing..." else "${ui.activeSttLabel.ifBlank { "Voice" }} · ${elapsedSec / 60}:${(elapsedSec % 60).toString().padStart(2, '0')} · level ${(audioLevel * 100).toInt()}%",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (listening) Color(0xFF991B1B) else Color(0xFF6D28D9),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Tap Stop to finish",
                                    fontSize = 11.sp,
                                    color = Color(0xFF6B5B4E),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            if (ui.livePartialText.isNotBlank()) {
                                Text(
                                    ui.livePartialText,
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = Color(0xFF1F1610),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                } else if (ui.errorBanner != null || studioNotice != null || ui.statusBanner != null) {
                    val isErr = ui.errorBanner != null
                    val bannerText = ui.errorBanner ?: studioNotice ?: ui.statusBanner.orEmpty()
                    Surface(
                        color = if (isErr) Color(0xFFFEF2F2) else Color(0xFFECFDF5),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isErr) Color(0xFFFCA5A5) else Color(0xFF86EFAC)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = bannerText,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (isErr) Color(0xFF991B1B) else Color(0xFF166534),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Button(
                        onClick = {
                            studioNotice = null
                            runtime.onAiMicTapped()
                        },
                        enabled = !processing,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (listening) Color(FlowLoLoConfig.COLOR_LISTENING_RED)
                            else Color(FlowLoLoConfig.COLOR_VIOLET),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.size(60.dp)
                    ) {
                        Icon(
                            if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (listening) "Stop Dictation" else "Start Dictation",
                            tint = Color.White,
                            modifier = Modifier.size(27.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val actionPad = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                        val actionColors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFFEDE6D6),
                            contentColor = Color(0xFF2B2118)
                        )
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
                            colors = actionColors,
                            contentPadding = actionPad,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minWidth = 1.dp, minHeight = 46.dp)
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                if (busyLabel == "Polish") "..." else "Polish",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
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
                            colors = actionColors,
                            contentPadding = actionPad,
                            modifier = Modifier
                                .weight(1.15f)
                                .defaultMinSize(minWidth = 1.dp, minHeight = 46.dp)
                        ) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                if (busyLabel == "Trans") "..." else "Translate",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                if (ui.phase == DictationUiPhase.SPEAKING) runtime.stopSpeech()
                                else if (letterText.isNotBlank()) runtime.speakText(letterText)
                                else studioNotice = "Write or dictate text first."
                            },
                            colors = actionColors,
                            contentPadding = actionPad,
                            modifier = Modifier
                                .weight(0.95f)
                                .defaultMinSize(minWidth = 1.dp, minHeight = 46.dp)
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
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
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
                            colors = actionColors,
                            contentPadding = actionPad,
                            modifier = Modifier
                                .weight(0.95f)
                                .defaultMinSize(minWidth = 1.dp, minHeight = 46.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "Copy",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
