package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun FlowLoLoHomeTab(
    setupState: SetupState,
    settings: FlowLoLoSettings,
    runtime: FlowLoLoEngineRuntime,
    onRequestPermissions: () -> Unit,
    onOpenVoiceTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    onOpenPaperStudio: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val runLogs by runtime.runLogRepo.entries.collectAsState()
    val stats = remember(runLogs) { runtime.runLogRepo.computeStats(runLogs) }
    val effectiveSpeech = remember(settings) { runtime.resolveEffectiveSpeechProvider(settings) }
    var sandboxText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1) Modern Public-First Hero Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(FlowLoLoConfig.COLOR_INDIGO), Color(FlowLoLoConfig.COLOR_VIOLET))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "FlowLoLo ${com.flowlolo.keyboard.latin.BuildConfig.VERSION_NAME.substringBefore('-')}",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp
                        )
                        Text(
                            "Hindi, Hinglish & English voice + smart typing",
                            color = Color(0xFFE2E8F0),
                            fontSize = 12.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HeroPill("Mic: ${effectiveSpeech.shortLabel}", Color(0xFF16A34A).copy(alpha = 0.35f), Color.White)
                    HeroPill(
                        if (setupState.voiceReady) "Keyboard Ready ✓" else "3-Step Setup Below",
                        Color.White.copy(alpha = 0.16f),
                        Color.White
                    )
                    HeroPill(
                        if (settings.offlineOnly) "Offline Strict" else "Hybrid Smart",
                        Color.White.copy(alpha = 0.16f),
                        Color.White
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenPaperStudio,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(FlowLoLoConfig.COLOR_INDIGO)
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paper Studio", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onOpenVoiceTab,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Voice & Packs", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // 2) 3-Step Guided Setup Card (auto-collapses once all 3 steps complete)
        val allSetupDone = setupState.enabledInSystem && setupState.selectedAsCurrent && setupState.micGranted
        var expandSetupCard by androidx.compose.runtime.remember { mutableStateOf(!allSetupDone) }
        androidx.compose.runtime.LaunchedEffect(allSetupDone) {
            expandSetupCard = !allSetupDone
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (allSetupDone) Color(0xFF16A34A).copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline,
                    RoundedCornerShape(18.dp)
                )
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = if (allSetupDone) Color(0xFF16A34A) else MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (allSetupDone) "Setup Complete · FlowLoLo Active" else "Quick Phone Setup",
                            fontWeight = FontWeight.Bold,
                            fontSize = if (allSetupDone) 14.sp else 16.sp
                        )
                    }
                    if (allSetupDone) {
                        Text(
                            text = if (expandSetupCard) "Hide" else "Manage",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { expandSetupCard = !expandSetupCard }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                if (expandSetupCard) {
                    SetupStepRow(
                        number = 1,
                        title = "Enable FlowLoLo Keyboard",
                        subtitle = "Turn on FlowLoLo in Android On-Screen Keyboard settings",
                        done = setupState.enabledInSystem,
                        enabled = true,
                        buttonLabel = if (setupState.enabledInSystem) "Done" else "Enable"
                    ) {
                        SetupStatus.openSystemKeyboardEnableSettings(context)
                    }

                    SetupStepRow(
                        number = 2,
                        title = "Switch Input Method to FlowLoLo",
                        subtitle = "Choose FlowLoLo as your active typing & voice keyboard",
                        done = setupState.selectedAsCurrent,
                        enabled = setupState.enabledInSystem,
                        buttonLabel = if (setupState.selectedAsCurrent) "Active" else "Switch"
                    ) {
                        SetupStatus.showSystemInputMethodPicker(context)
                    }

                    SetupStepRow(
                        number = 3,
                        title = "Allow Microphone & Status Alerts",
                        subtitle = "Required so the Violet Mic captures your voice cleanly",
                        done = setupState.micGranted,
                        enabled = true,
                        buttonLabel = if (setupState.micGranted) "Granted" else "Grant Mic"
                    ) {
                        onRequestPermissions()
                    }
                }
            }
        }

        // 3) Instant Dictation Sandbox (Test keyboard & voice right here!)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Try Voice & Typing Here", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    "Tap inside -> tap the center Violet Mic -> say Hindi, Hinglish, or English.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = sandboxText,
                    onValueChange = { sandboxText = it },
                    placeholder = { Text("Example: \"Aaj sham 5 baje meeting confirm kar dena\"...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
                if (sandboxText.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(onClick = { sandboxText = "" }) { Text("Clear", fontSize = 12.sp) }
                    }
                }
            }
        }

        // 4) Dictation Stats + AI Engine Shortcuts + Optional Creator Toolkit
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your Voice Activity", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Dictations", "${stats.totalDictations}", Modifier.weight(1f))
                    StatTile("Words", "${stats.totalWords}", Modifier.weight(1f))
                    StatTile("Saved", "${stats.estimatedMinutesSaved}m", Modifier.weight(1f))
                    StatTile("Speed", if (stats.avgLatencyMs > 0) "${stats.avgLatencyMs}ms" else "--", Modifier.weight(1f))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onOpenVoiceTab, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Offline Packs")
                    }
                    FilledTonalButton(onClick = onOpenSettingsTab, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI & API Keys")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.WorkOutline, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Creator & Brand Templates Mode (Optional)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(
                            "Adds RK Influventa outreach & agency voice templates. Browse anytime in Templates.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                FlowLoLoPrefs.update(context) {
                                    it.copy(
                                        voiceMode = if (enabled) FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK
                                        else FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT
                                    )
                                }
                            }
                        }
                    )
                }

                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(Intent(context, FlowLoLoTemplatesActivity::class.java)) }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Browse Creator & Outreach Templates", fontSize = 12.sp)
                }
            }
        }

        // 5) Local Dictation History
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent On-Device Dictations", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (runLogs.isNotEmpty()) {
                        IconButton(onClick = { runtime.runLogRepo.clearAll() }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear history")
                        }
                    }
                }
                if (runLogs.isEmpty()) {
                    Text(
                        "No recent voice history yet. Stored strictly on your phone; passwords & incognito never saved.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    runLogs.take(6).forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.finalOutput, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${entry.sttEngine} · ${entry.latencyMs}ms · ${entry.wordCount} words",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("FlowLoLo Text", entry.finalOutput))
                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        KeyboardVisualShowcaseCard()

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun KeyboardVisualShowcaseCard() {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Keyboard Design & Visual Showcase", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                "Swipe sideways below to preview each keyboard zone clearly before typing.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShowcasePreviewTile(
                    title = "1 · Top Action Bar",
                    subtitle = "AI Fix, Trans, Violet AI Mic, Read, Draw PNG, Search & Tune",
                    badge = "38dp Slim",
                    isDark = false
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E6B4E))
                        Text("Fix", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                        Text("Tr", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A))
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF7C3AED)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                        }
                        Text("🔊", fontSize = 10.sp)
                        Text("✏️", fontSize = 10.sp)
                        Text("🔍", fontSize = 10.sp)
                    }
                }

                ShowcasePreviewTile(
                    title = "2 · Predictions + Quick Strip",
                    subtitle = "3 smart words plus instant Clipboard, Copy & Paste icons",
                    badge = "SwiftKey Row",
                    isDark = false
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFE3ECE6))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("You | Haan | Please", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = Color(0xFF0F172A))
                        Text("📋  📑  📥", fontSize = 10.sp)
                    }
                }

                ShowcasePreviewTile(
                    title = "3 · GIFs, Kaomoji & Draw Pad",
                    subtitle = "Search Noto animated GIFs, wide (ツ) kaomoji & sign PNGs",
                    badge = "Media + Draw",
                    isDark = true
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF1F2442))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🎬 GIFs   (づ｡◕‿‿◕｡)づ", fontSize = 9.sp, color = Color(0xFFF8FAFC))
                        Text("⌫", fontSize = 11.sp, color = Color(0xFFA78BFA))
                    }
                }

                ShowcasePreviewTile(
                    title = "4 · Dual Mic + Spacebar",
                    subtitle = "Hold '.' or ',' for zero-download Live Speech · FlowLoLo bar",
                    badge = "270dp Fit",
                    isDark = true
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF282E54))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(",🎙️", fontSize = 10.sp, color = Color(0xFFA78BFA))
                        Text("[   FlowLoLo   ]", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(".🎙️", fontSize = 10.sp, color = Color(0xFFA78BFA))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowcasePreviewTile(
    title: String,
    subtitle: String,
    badge: String,
    isDark: Boolean,
    previewContent: @Composable () -> Unit
) {
    val bg = if (isDark) Color(0xFF111426) else Color(0xFFEEF4F0)
    val fg = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val subFg = if (isDark) Color(0xFFA78BFA) else Color(0xFF2E6B4E)
    Column(
        modifier = Modifier
            .width(235.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = fg, modifier = Modifier.weight(1f))
            Text(
                badge,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(FlowLoLoConfig.COLOR_VIOLET))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        previewContent()
        Text(subtitle, fontSize = 10.sp, color = subFg, lineHeight = 14.sp)
    }
}

@Composable
private fun HeroPill(text: String, bg: Color, fg: Color) {
    Text(
        text = text,
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
private fun SetupStepRow(
    number: Int,
    title: String,
    subtitle: String,
    done: Boolean,
    enabled: Boolean,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (done) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(26.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (enabled) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center
            ) {
                Text("$number", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(
            onClick = onClick,
            enabled = enabled && !done,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (done) Color(0xFF16A34A) else MaterialTheme.colorScheme.primary
            )
        ) {
            Text(buttonLabel, fontSize = 11.sp)
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
        Text(label, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
