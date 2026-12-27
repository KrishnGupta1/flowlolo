package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.RecordVoiceOver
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
import androidx.compose.runtime.mutableIntStateOf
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
    var sandboxText by remember { mutableStateOf("") }
    var tourStep by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Brand Hero Header
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1B4B)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(FlowLoLoConfig.COLOR_VIOLET)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "FlowLoLo",
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Speak. It types. · English, Hindi & Hinglish AI Keyboard",
                            color = Color(0xFFC4B5FD),
                            fontSize = 12.sp
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroPill(if (setupState.voiceReady) "Keyboard + Mic Ready" else "Setup Needed", Color(0xFF312E81), Color.White)
                    HeroPill(settings.speechProvider.label, Color(0xFF3B0764), Color(0xFFF5F3FF))
                }
            }
        }

        // Gated 3-Step Setup Checklist (PDF Pages 12-13)
        if (!setupState.allDone || !setupState.micGranted || !setupState.notificationsGranted) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("3-Step System Keyboard Setup", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "Finish these three switches so FlowLoLo appears smoothly in WhatsApp, Instagram, Gmail, and Chrome.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )

                    SetupStepRow(
                        number = 1,
                        title = "Enable FlowLoLo Keyboard",
                        subtitle = "Turn on FlowLoLo in Android Input Methods.",
                        done = setupState.enabledInSystem,
                        enabled = true,
                        buttonLabel = if (setupState.enabledInSystem) "Enabled" else "Enable",
                        onClick = { SetupStatus.openSystemKeyboardEnableSettings(context) }
                    )

                    SetupStepRow(
                        number = 2,
                        title = "Switch to FlowLoLo",
                        subtitle = "Pick FlowLoLo as your active default keyboard.",
                        done = setupState.selectedAsCurrent,
                        enabled = setupState.enabledInSystem,
                        buttonLabel = if (setupState.selectedAsCurrent) "Active" else "Switch Now",
                        onClick = { SetupStatus.showSystemInputMethodPicker(context) }
                    )

                    SetupStepRow(
                        number = 3,
                        title = "Allow Mic & Notifications",
                        subtitle = "Needed for voice typing, progress bar & Stop mic button.",
                        done = setupState.micGranted && setupState.notificationsGranted,
                        enabled = true,
                        buttonLabel = if (setupState.micGranted && setupState.notificationsGranted) "Granted" else "Allow",
                        onClick = onRequestPermissions
                    )
                }
            }
        }

        // Optional 3-Card Quick Tour (First Run)
        AnimatedVisibility(visible = !settings.quickTourCompleted) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val titles = listOf(
                        "1/3 · One-Tap Violet Mic Everywhere",
                        "2/3 · Hinglish, Hindi & Voice Edits",
                        "3/3 · Free Cloud + 100% Offline Privacy"
                    )
                    val bodies = listOf(
                        "Tap the violet mic in any app, speak naturally, and FlowLoLo cleans fillers & punctuation before typing.",
                        "Select text in any app and tap Mic to rewrite it by voice, or toggle RK Business templates for instant agency drafts.",
                        "Use Groq or OpenRouter Free keys for ultra-fast responses, or download Whisper & Piper to work completely offline."
                    )
                    Text(titles[tourStep], fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(bodies[tourStep], fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (tourStep < 2) {
                            Button(onClick = { tourStep++ }) { Text("Next Tip") }
                        } else {
                            Button(onClick = {
                                scope.launch { FlowLoLoPrefs.update(context) { it.copy(quickTourCompleted = true) } }
                            }) { Text("Got It") }
                        }
                        OutlinedButton(onClick = {
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(quickTourCompleted = true) } }
                        }) { Text("Skip Tour") }
                    }
                }
            }
        }

        // Try FlowLoLo Right Here Sandbox (PDF Page 13)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("Try FlowLoLo Here", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                OutlinedTextField(
                    value = sandboxText,
                    onValueChange = { sandboxText = it },
                    placeholder = { Text("Tap here -> tap Violet Mic on FlowLoLo keyboard and speak Hindi/English...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onOpenPaperStudio, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paper Studio")
                    }
                    OutlinedButton(onClick = { SetupStatus.showSystemInputMethodPicker(context) }) {
                        Text("Switch IME")
                    }
                }
            }
        }

        // Live Dictation Stats + Business Mode Quick Toggle
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your Voice Impact", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Dictations", "${stats.totalDictations}", Modifier.weight(1f))
                    StatTile("Words", "${stats.totalWords}", Modifier.weight(1f))
                    StatTile("Saved", "${stats.estimatedMinutesSaved}m", Modifier.weight(1f))
                    StatTile("Avg Speed", if (stats.avgLatencyMs > 0) "${stats.avgLatencyMs}ms" else "--", Modifier.weight(1f))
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
                        Text("RK Influventa Media Business Mode", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("Voice-trigger 10 creator/brand agency drafts", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onOpenVoiceTab, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Models & Voice")
                    }
                    FilledTonalButton(onClick = onOpenSettingsTab, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("API Keys & AI")
                    }
                }
            }
        }

        // Local Dictation History (Run Log)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent Dictations", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (runLogs.isNotEmpty()) {
                        IconButton(onClick = { runtime.runLogRepo.clearAll() }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear history")
                        }
                    }
                }
                if (runLogs.isEmpty()) {
                    Text(
                        "No recent voice history yet (stays strictly on-device; passwords & incognito never recorded).",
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

        Spacer(Modifier.height(12.dp))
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
