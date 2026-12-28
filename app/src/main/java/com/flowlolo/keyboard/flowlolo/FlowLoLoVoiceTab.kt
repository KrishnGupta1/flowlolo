package com.flowlolo.keyboard.flowlolo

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.WorkInfo
import kotlinx.coroutines.launch

@Composable
fun FlowLoLoVoiceTab(
    settings: FlowLoLoSettings,
    runtime: FlowLoLoEngineRuntime,
    onOpenPaperStudio: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vocabData by runtime.vocabStore.state.collectAsState()
    var refreshTick by remember { mutableIntStateOf(0) }
    var newBoostWord by remember { mutableStateOf("") }
    var mapHeard by remember { mutableStateOf("") }
    var mapPreferred by remember { mutableStateOf("") }

    val deviceRamMb = remember { ModelCatalog.deviceRamMb(context) }
    val storageMb = remember(refreshTick) { ModelCatalog.totalStorageUsedBytes(context) / 1_048_576L }
    val effectiveSpeech = remember(settings, refreshTick) { runtime.resolveEffectiveSpeechProvider(settings) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0) Clear Active Readiness Summary
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Active Voice Path: ${effectiveSpeech.label}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "Voice works out-of-the-box via Android System Speech, or download any Offline Whisper/Piper pack below for airplane-mode speed with zero internet.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1) Language, Script & Tone Card
        SectionCard(
            title = "Language & Script Behavior",
            subtitle = "Tell FlowLoLo what language you speak and how it should type it."
        ) {
            Text("I usually speak in", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            ChipRow(
                items = FlowLoLoConfig.SpeakIn.entries,
                selected = settings.speakIn,
                labelOf = { it.label },
                onSelect = { sp -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = sp) } } }
            )

            Text("Type text in my field as", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            ChipRow(
                items = FlowLoLoConfig.WriteAs.entries,
                selected = settings.writeAs,
                labelOf = { it.label },
                onSelect = { wa -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(writeAs = wa) } } }
            )

            Text("Tone / Polish style", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            ChipRow(
                items = FlowLoLoConfig.VoiceStyle.entries,
                selected = settings.voiceStyle,
                labelOf = { it.label },
                onSelect = { st -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceStyle = st) } } }
            )

            Text("Hindi typing layout", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            ChipRow(
                items = FlowLoLoConfig.HindiLayout.entries,
                selected = settings.hindiLayout,
                labelOf = { if (it == FlowLoLoConfig.HindiLayout.PHONETIC) "Phonetic (abc -> क)" else "InScript" },
                onSelect = { hl -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(hindiLayout = hl) } } }
            )
        }

        // 2) Voice Mode & Writing Comfort
        SectionCard(
            title = "Voice Mode & Writing Helpers",
            subtitle = "Every toggle includes what it controls on your keyboard."
        ) {
            ChipRow(
                items = FlowLoLoConfig.VoiceEngineMode.entries,
                selected = settings.voiceMode,
                labelOf = { mode ->
                    when (mode) {
                        FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT -> "Voice + Keyboard"
                        FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY -> "Voice-Only Pad"
                        FlowLoLoConfig.VoiceEngineMode.ASSISTANT -> "AI Reply Card"
                        FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK -> "Creator Templates"
                    }
                },
                onSelect = { m -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceMode = m) } } }
            )

            ToggleRow(
                "Smart Grammar & Punctuation Fix",
                "ON = Automatically adds commas, periods & capital letters after you speak.",
                settings.fixGrammarAsISpeak
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(fixGrammarAsISpeak = v) } }
            }
            ToggleRow(
                "Clean Filler Words (umm, uh, matlab)",
                "ON = Removes hesitation words automatically before typing.",
                settings.removeFillers
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(removeFillers = v) } }
            }
            ToggleRow(
                "Auto-Read Assistant Replies Aloud",
                "ON = Speaks AI answers through phone speaker using your chosen TTS engine.",
                settings.readRepliesAloud
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(readRepliesAloud = v) } }
            }
            ToggleRow(
                "Soft Typewriter Sound Cues",
                "ON = Plays a subtle chime when mic opens and finishes.",
                settings.typewriterSoundEnabled
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(typewriterSoundEnabled = v) } }
            }
            ToggleRow(
                "Show Active Listening Notification",
                "ON = Shows a persistent notification with a 1-tap Stop button while mic listens.",
                settings.handsFreeFgsMode
            ) { v ->
                scope.launch { FlowLoLoPrefs.update(context) { it.copy(handsFreeFgsMode = v) } }
            }

            Text("Mic Silence Detection Sensitivity: ${(settings.vadSensitivity * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Slider(
                value = settings.vadSensitivity,
                onValueChange = { v -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(vadSensitivity = v) } } },
                valueRange = 0.2f..0.9f
            )

            Text("Readback Volume Cap: ${(settings.ambientVolumeLimit * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Slider(
                value = settings.ambientVolumeLimit,
                onValueChange = { v -> scope.launch { FlowLoLoPrefs.update(context) { it.copy(ambientVolumeLimit = v) } } },
                valueRange = 0.3f..1.0f
            )
        }

        // 3) Offline Speech Models (Direct CDN + Resume + No Unpack Wait)
        SectionCard(
            title = "Offline Speech Packs (${storageMb} MB installed)",
            subtitle = "Phone RAM: ~${deviceRamMb / 1024} GB · Direct fast int8 CDN downloads with resume."
        ) {
            ModelCatalog.STT_MODELS.forEach { spec ->
                OfflineModelRow(
                    spec = spec,
                    isSelected = settings.offlineWhisperId == spec.id,
                    wifiOnly = settings.wifiOnlyDownloads,
                    deviceRamMb = deviceRamMb,
                    onSelect = {
                        scope.launch {
                            FlowLoLoPrefs.update(context) {
                                it.copy(
                                    offlineWhisperId = spec.id,
                                    speechProvider = FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER
                                )
                            }
                        }
                    },
                    onStateChanged = { refreshTick++ }
                )
            }
        }

        // 4) Offline Piper TTS Packs
        SectionCard(
            title = "Offline Read-Aloud Voices (Piper)",
            subtitle = "Speak replies cleanly even when your phone has zero internet."
        ) {
            ModelCatalog.TTS_MODELS.forEach { spec ->
                OfflineModelRow(
                    spec = spec,
                    isSelected = settings.offlinePiperId == spec.id,
                    wifiOnly = settings.wifiOnlyDownloads,
                    deviceRamMb = deviceRamMb,
                    onSelect = {
                        scope.launch {
                            FlowLoLoPrefs.update(context) {
                                it.copy(
                                    offlinePiperId = spec.id,
                                    ttsProvider = FlowLoLoConfig.TtsProvider.OFFLINE_PIPER
                                )
                            }
                        }
                    },
                    onStateChanged = { refreshTick++ }
                )
            }
        }

        // 5) Paper Studio Launcher
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Paper Note Studio", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Speak long notes, Hindi/English letters, and scripts in a distraction-free pad.", fontSize = 11.sp)
                }
                Button(onClick = onOpenPaperStudio) { Text("Open", fontSize = 12.sp) }
            }
        }

        // 6) Personal Vocabulary & Auto-Learned Corrections
        SectionCard(
            title = "Personal Dictionary (${vocabData.boostWords.size} words)",
            subtitle = "Names, Hinglish brands & spellings FlowLoLo prioritizes."
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newBoostWord,
                    onValueChange = { newBoostWord = it },
                    placeholder = { Text("Add name / Hinglish word") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    if (newBoostWord.isNotBlank()) {
                        runtime.vocabStore.addBoostWord(newBoostWord)
                        newBoostWord = ""
                    }
                }) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add")
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                vocabData.boostWords.forEach { word ->
                    Text(
                        text = "$word  ×",
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { runtime.vocabStore.removeBoostWord(word) }
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = mapHeard,
                    onValueChange = { mapHeard = it },
                    placeholder = { Text("Heard") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = mapPreferred,
                    onValueChange = { mapPreferred = it },
                    placeholder = { Text("Correct") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(onClick = {
                    if (mapHeard.isNotBlank() && mapPreferred.isNotBlank()) {
                        runtime.vocabStore.addMapping(mapHeard, mapPreferred)
                        mapHeard = ""
                        mapPreferred = ""
                    }
                }) { Text("Map") }
            }

            vocabData.mappings.forEach { m ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${m.heard}  →  ${m.preferred}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { runtime.vocabStore.removeMapping(m.heard) }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun OfflineModelRow(
    spec: SpeechModelSpec,
    isSelected: Boolean,
    wifiOnly: Boolean,
    deviceRamMb: Int,
    onSelect: () -> Unit,
    onStateChanged: () -> Unit
) {
    val context = LocalContext.current
    val progressFlow = remember(spec.id) { ModelDownloadWorker.observeProgress(context, spec.id) }
    val progress by progressFlow.collectAsState(initial = null)
    val installed = remember(spec.id, progress?.state) {
        ModelCatalog.isInstalled(context, spec.id)
    }

    LaunchedEffect(progress?.state) {
        if (progress?.state == WorkInfo.State.SUCCEEDED || progress?.state == WorkInfo.State.FAILED) {
            onStateChanged()
        }
    }

    val isDownloading = progress?.state == WorkInfo.State.RUNNING || progress?.state == WorkInfo.State.ENQUEUED
    val lowRamWarn = deviceRamMb in 1 until spec.minDeviceRamMb

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (isSelected && installed) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
            .border(
                1.dp,
                if (isSelected && installed) MaterialTheme.colorScheme.primary else Color.Transparent,
                RoundedCornerShape(14.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(spec.displayName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    if (spec.recommended) {
                        Text(
                            "REC",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(FlowLoLoConfig.COLOR_VIOLET))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    if (spec.format == ArchiveFormat.MULTI_FILE) {
                        Text(
                            "DIRECT CDN",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF065F46),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFFD1FAE5))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    "${spec.sizeMb} MB · ${spec.languages}${if (lowRamWarn) " · Heavy for ${deviceRamMb / 1024}GB RAM" else ""}",
                    fontSize = 11.sp,
                    color = if (lowRamWarn) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (installed) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = "Installed", tint = Color(0xFF16A34A), modifier = Modifier.size(20.dp))
            }
        }
        Text(spec.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (isDownloading) {
            val pct = (progress?.progressPercent ?: 0) / 100f
            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Downloading ${progress?.downloadedMb ?: 0} / ${spec.sizeMb} MB (${progress?.progressPercent ?: 0}%)",
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { ModelDownloadWorker.cancelDownload(context, spec.id) }) {
                    Text("Pause", fontSize = 11.sp)
                }
            }
        } else if (installed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onSelect, modifier = Modifier.weight(1f)) {
                    Text(if (isSelected) "Active ✓" else "Use This Pack", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = {
                        if (ModelCatalog.deleteModel(context, spec.id)) {
                            onStateChanged()
                            Toast.makeText(context, "Removed ${spec.displayName}", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                }
            }
        } else {
            Button(
                onClick = {
                    ModelDownloadWorker.enqueueDownload(context, spec.id, wifiOnly)
                    Toast.makeText(context, "Downloading ${spec.displayName}...", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Download (${spec.sizeMb} MB)", fontSize = 12.sp)
            }
        }
        if (progress?.state == WorkInfo.State.FAILED && !progress?.errorMessage.isNullOrBlank()) {
            Text("Retry needed: ${progress?.errorMessage}", fontSize = 10.sp, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SectionCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

@Composable
private fun <T> ChipRow(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items.forEach { item ->
            val active = item == selected
            Text(
                text = labelOf(item),
                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onSelect(item) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
