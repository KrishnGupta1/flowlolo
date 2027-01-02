package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolumeUp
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.util.Locale

fun formatSpeedLabel(avgLatencyMs: Long): String = when {
    avgLatencyMs <= 0L -> "--"
    avgLatencyMs < 1000L -> "${avgLatencyMs}ms"
    else -> String.format(Locale.US, "%.1fs", avgLatencyMs / 1000.0)
}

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
    val isDark = isDarkUiSurface()
    val runLogs by runtime.runLogRepo.entries.collectAsState()
    val templatesData by runtime.templatesRepo.state.collectAsState()
    val stats = remember(runLogs) { runtime.runLogRepo.computeStats(runLogs) }
    val effectiveSpeech = remember(settings) { runtime.resolveEffectiveSpeechProvider(settings) }
    val activeAiFolder = remember(
        settings.activeTemplateFolderId,
        settings.voiceMode,
        templatesData.folders,
        templatesData.activeFolderId
    ) {
        val preferredId = settings.activeTemplateFolderId?.takeIf { id ->
            templatesData.folders.any { it.id == id }
        } ?: templatesData.activeFolderId?.takeIf { id ->
            templatesData.folders.any { it.id == id }
        } ?: if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK) {
            templatesData.folders.firstOrNull { it.id == TemplatesRepository.RK_FOLDER_ID }?.id
        } else {
            null
        }
        templatesData.folders.firstOrNull { it.id == preferredId }
    }
    var sandboxText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    if (activeAiFolder != null) {
                        HeroPill(
                            "AI Mode: ${activeAiFolder.name}",
                            Color.White.copy(alpha = 0.22f),
                            Color.White
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenPaperStudio,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(FlowLoLoConfig.COLOR_INDIGO)
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Paper Studio", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onOpenVoiceTab,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.38f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Voice & Packs", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // 2) 3-Step Guided Setup Card (auto-collapses once all 3 steps complete)
        val allSetupDone = setupState.enabledInSystem && setupState.selectedAsCurrent && setupState.micGranted
        var expandSetupCard by remember { mutableStateOf(!allSetupDone) }
        LaunchedEffect(allSetupDone) {
            expandSetupCard = !allSetupDone
        }

        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.dp,
                    if (allSetupDone) Color(0xFF16A34A).copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline,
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
                            fontSize = if (allSetupDone) 14.sp else 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (allSetupDone) {
                        Text(
                            text = if (expandSetupCard) "Hide" else "Manage",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDark) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.primary,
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
                Text("Try Voice & Typing Here", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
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
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (sandboxText.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(onClick = { sandboxText = "" }) {
                            Text("Clear", fontSize = 12.sp, maxLines = 1, softWrap = false)
                        }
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
                Text("Your Voice Activity", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Dictations", "${stats.totalDictations}", Modifier.weight(1f))
                    StatTile("Words", "${stats.totalWords}", Modifier.weight(1f))
                    StatTile("Saved", "${stats.estimatedMinutesSaved}m", Modifier.weight(1f))
                    StatTile("Speed", formatSpeedLabel(stats.avgLatencyMs), Modifier.weight(1f))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onOpenVoiceTab,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Offline Packs", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(
                        onClick = onOpenSettingsTab,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("AI & API Keys", fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.WorkOutline,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFFA7F3D0) else MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (activeAiFolder != null) "Active AI Mode: ${activeAiFolder.name}"
                            else "Creator & Brand Templates Mode (Optional)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (activeAiFolder != null) {
                                "${activeAiFolder.templates.size} templates active · Powers Fix, Translate, Ask & Voice."
                            } else {
                                "Adds outreach, agency & custom voice folders. Browse anytime in Templates."
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = activeAiFolder != null || settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK,
                        onCheckedChange = { enabled ->
                            scope.launch {
                                if (enabled) {
                                    if (runtime.templatesRepo.getFolderById(TemplatesRepository.RK_FOLDER_ID) == null) {
                                        runtime.templatesRepo.restoreDefaultRkFolder()
                                    }
                                    runtime.templatesRepo.setActiveFolder(TemplatesRepository.RK_FOLDER_ID)
                                    FlowLoLoPrefs.update(context) {
                                        it.copy(
                                            voiceMode = FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK,
                                            activeTemplateFolderId = TemplatesRepository.RK_FOLDER_ID
                                        )
                                    }
                                } else {
                                    runtime.templatesRepo.setActiveFolder(null)
                                    FlowLoLoPrefs.update(context) {
                                        it.copy(
                                            voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT,
                                            activeTemplateFolderId = null
                                        )
                                    }
                                }
                            }
                        }
                    )
                }

                OutlinedButton(
                    onClick = {
                        runCatching { context.startActivity(Intent(context, FlowLoLoTemplatesActivity::class.java)) }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (isDark) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Browse & Customize Templates & Folders",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                    Text(
                        "Recent On-Device Dictations",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (runLogs.isNotEmpty()) {
                        IconButton(onClick = { runtime.runLogRepo.clearAll() }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Clear history",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                        key(entry.id) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        entry.finalOutput,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${entry.sttEngine} · ${formatSpeedLabel(entry.latencyMs)} · ${entry.wordCount} words",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("FlowLoLo Text", entry.finalOutput))
                                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { runtime.runLogRepo.deleteById(entry.id) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete dictation",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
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
            Text(
                "Keyboard Design & Visual Showcase",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Swipe sideways below to preview each v2.6 keyboard zone clearly.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1) Slim Top Action Bar
                ShowcasePreviewTile(
                    title = "1 · Slim Top Action Bar",
                    subtitle = "AI Fix, Translate, Violet Mic, Read, Draw, Search & Quick Settings",
                    badge = "38dp Slim",
                    isDark = false
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(10.dp))
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFEEF2F6))
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text("Auto", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = Color(0xFF334155), maxLines = 1, softWrap = false)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = Color(0xFF0F172A), modifier = Modifier.size(11.dp))
                            Text("Fix", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A), maxLines = 1, softWrap = false)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, tint = Color(0xFF0F172A), modifier = Modifier.size(11.dp))
                            Text("Tr", fontSize = 8.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0F172A), maxLines = 1, softWrap = false)
                        }
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF7C3AED)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                        }
                        Icon(Icons.Rounded.VolumeUp, contentDescription = null, tint = Color(0xFF0F172A), modifier = Modifier.size(13.dp))
                        Icon(Icons.Rounded.Draw, contentDescription = null, tint = Color(0xFF0F172A), modifier = Modifier.size(13.dp))
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = Color(0xFF0F172A), modifier = Modifier.size(13.dp))
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = Color(0xFF475569), modifier = Modifier.size(13.dp))
                    }
                }

                // 2) Predictions + Quick Strip
                ShowcasePreviewTile(
                    title = "2 · Predictions + Quick Strip",
                    subtitle = "3 live words plus 1-tap Clipboard, Copy & Paste icons",
                    badge = "SwiftKey Row",
                    isDark = false
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(10.dp))
                            .padding(horizontal = 7.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("You", fontSize = 9.sp, color = Color(0xFF475569), maxLines = 1, softWrap = false)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFEDE9FE))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("Haan", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E1065), maxLines = 1, softWrap = false)
                            }
                            Text("Please", fontSize = 9.sp, color = Color(0xFF475569), maxLines = 1, softWrap = false)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShowcaseMiniChip("Clip", false)
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFEEF2F6)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color(0xFF334155), modifier = Modifier.size(11.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF7C3AED)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                            }
                        }
                    }
                }

                // 3) 2-Column Clipboard & 50/50 Modal
                ShowcasePreviewTile(
                    title = "3 · 2-Column Clipboard & 50/50 Modal",
                    subtitle = "2-col clip cards, search & Paste/Pin/Web/Delete 50/50 modal preview",
                    badge = "2-Col + 50/50",
                    isDark = true
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShowcaseMiniChip("All", selected = true, isDark = true)
                            ShowcaseMiniChip("Pinned", selected = false, isDark = true)
                            Spacer(Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF1E2438))
                                    .border(0.75.dp, Color(0xFF334155), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Icon(Icons.Rounded.Search, contentDescription = null, tint = Color(0xFFCBD5E1), modifier = Modifier.size(9.dp))
                                    Text("Search", fontSize = 8.sp, color = Color(0xFFCBD5E1), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            // 2-col card preview
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFF1E2438))
                                        .border(0.75.dp, Color(0xFF7C3AED), RoundedCornerShape(7.dp))
                                        .padding(4.dp)
                                ) {
                                    Text("Note 📌", fontSize = 8.sp, color = Color(0xFFF8FAFC), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(Color(0xFF1E2438))
                                        .border(0.75.dp, Color(0xFF334155), RoundedCornerShape(7.dp))
                                        .padding(4.dp)
                                ) {
                                    Text("Clip ⋮", fontSize = 8.sp, color = Color(0xFFCBD5E1), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            // 50/50 modal preview
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF13182B))
                                    .border(0.75.dp, Color(0xFF334155), RoundedCornerShape(7.dp))
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Preview",
                                    fontSize = 7.sp,
                                    color = Color(0xFFCBD5E1),
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFF7C3AED))
                                            .padding(vertical = 1.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("Paste", fontSize = 7.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                                    }
                                    Text("Pin·Web·Del", fontSize = 6.sp, color = Color(0xFFCBD5E1), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                // 4) 5-Tab Rich Media & Draw Pad
                ShowcasePreviewTile(
                    title = "4 · 5-Tab Rich Media & Draw Pad",
                    subtitle = "Emoji | :-) | Art | Stickers | GIF tabs + Draw PNG preview",
                    badge = "5 Tabs + PNG",
                    isDark = true
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ShowcaseMiniChip("Emoji", selected = true, isDark = true)
                            ShowcaseMiniChip(":-)", selected = false, isDark = true)
                            ShowcaseMiniChip("Art", selected = false, isDark = true)
                            ShowcaseMiniChip("Stickers", selected = false, isDark = true)
                            ShowcaseMiniChip("GIF", selected = false, isDark = true)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1.25f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF13182B))
                                    .border(0.75.dp, Color(0xFF334155), RoundedCornerShape(7.dp))
                                    .padding(horizontal = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("😀 😂 ❤️ 🔥 🙏 ✨", fontSize = 11.sp, maxLines = 1, softWrap = false)
                            }
                            Row(
                                modifier = Modifier
                                    .weight(0.75f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Color(0xFF1E2438))
                                    .border(0.75.dp, Color(0xFF7C3AED), RoundedCornerShape(7.dp))
                                    .padding(horizontal = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Rounded.Draw, contentDescription = null, tint = Color(0xFFC4B5FD), modifier = Modifier.size(11.dp))
                                Text("Draw PNG", fontSize = 7.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF8FAFC), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                // 5) Floating, One-Handed & Voice Pad
                ShowcasePreviewTile(
                    title = "5 · Floating, One-Handed & Voice Pad",
                    subtitle = "Blue brackets resize/move + scrollable continuous Voice Pad",
                    badge = "Resize + Voice",
                    isDark = true
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Blue corner brackets resize/move preview
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF13182B))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val arm = 8.dp.toPx()
                                val sw = 2.dp.toPx()
                                val blue = Color(0xFF3B82F6)
                                val w = size.width
                                val h = size.height
                                // Top-left
                                drawLine(blue, Offset(0f, arm), Offset(0f, 0f), sw, StrokeCap.Round)
                                drawLine(blue, Offset(0f, 0f), Offset(arm, 0f), sw, StrokeCap.Round)
                                // Top-right
                                drawLine(blue, Offset(w - arm, 0f), Offset(w, 0f), sw, StrokeCap.Round)
                                drawLine(blue, Offset(w, 0f), Offset(w, arm), sw, StrokeCap.Round)
                                // Bottom-left
                                drawLine(blue, Offset(0f, h - arm), Offset(0f, h), sw, StrokeCap.Round)
                                drawLine(blue, Offset(0f, h), Offset(arm, h), sw, StrokeCap.Round)
                                // Bottom-right
                                drawLine(blue, Offset(w - arm, h), Offset(w, h), sw, StrokeCap.Round)
                                drawLine(blue, Offset(w, h), Offset(w, h - arm), sw, StrokeCap.Round)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(Color(0xFF2563EB))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("MOVE ✥", fontSize = 7.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
                            }
                        }

                        // Scrollable continuous Voice Pad preview
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1E2438))
                                .border(0.75.dp, Color(0xFF334155), RoundedCornerShape(8.dp))
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF7C3AED)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(9.dp))
                                }
                                Canvas(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(10.dp)
                                ) {
                                    val bars = floatArrayOf(0.4f, 0.85f, 0.55f, 1.0f, 0.7f, 0.45f)
                                    val gap = 2.dp.toPx()
                                    val bw = ((size.width - gap * (bars.size - 1)) / bars.size).coerceAtLeast(2f)
                                    bars.forEachIndexed { idx, frac ->
                                        val bh = size.height * frac
                                        drawRoundRect(
                                            color = Color(0xFFA78BFA),
                                            topLeft = Offset(idx * (bw + gap), (size.height - bh) / 2f),
                                            size = Size(bw, bh)
                                        )
                                    }
                                }
                            }
                            Text(
                                "Continuous Voice Pad",
                                fontSize = 7.sp,
                                color = Color(0xFFF8FAFC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowcaseMiniChip(label: String, selected: Boolean, isDark: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(chipContainerColor(selected, isDark))
            .border(0.75.dp, chipBorderColor(selected, isDark), RoundedCornerShape(6.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 7.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = chipTextColor(selected, isDark),
            maxLines = 1,
            softWrap = false
        )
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
    val bg = if (isDark) Color(0xFF0B0F1A) else Color(0xFFEFF3F8)
    val fg = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val subFg = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)
    val tileBorder = if (isDark) Color(0xFF334155) else Color(0xFFCBD5E1)
    Column(
        modifier = Modifier
            .width(276.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, tileBorder, RoundedCornerShape(14.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                badge,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF7C3AED))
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
        maxLines = 1,
        softWrap = false,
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
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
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
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onClick,
            enabled = enabled && !done,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (done) Color(0xFF16A34A) else MaterialTheme.colorScheme.primary,
                contentColor = Color.White
            )
        ) {
            Text(buttonLabel, fontSize = 11.sp, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val isDark = isDarkUiSurface()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = if (isDark) Color(0xFFC4B5FD) else MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}
