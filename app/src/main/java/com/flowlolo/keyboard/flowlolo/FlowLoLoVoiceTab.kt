package com.flowlolo.keyboard.flowlolo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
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

@OptIn(ExperimentalLayoutApi::class)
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
    var newWord by remember { mutableStateOf("") }
    var heardInput by remember { mutableStateOf("") }
    var preferredInput by remember { mutableStateOf("") }

    val deviceRamMb = remember { ModelCatalog.deviceRamMb(context) }
    val storageMb = remember(refreshTick) { ModelCatalog.totalStorageUsedBytes(context) / 1_048_576L }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Paper Studio Callout
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFAF6EB)),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFFE6D9B8), RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenPaperStudio)
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.EditNote, contentDescription = null, tint = Color(0xFF5C4033), modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Paper & Ink Dictation Studio", fontWeight = FontWeight.Bold, color = Color(0xFF2C1E16))
                    Text("Write Hindi, Hinglish or RK drafts on calming typewriter paper & test read-aloud.", fontSize = 12.sp, color = Color(0xFF6E5749))
                }
            }
        }

        // Voice Language & Output Style (PRD Section 5)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Speak & Write Style", fontWeight = FontWeight.Bold, fontSize = 16.sp)

                Text("Speak-In Language", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowLoLoConfig.SpeakIn.entries.forEach { sp ->
                        ChoiceChip(sp.label, sp == settings.speakIn) {
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = sp) } }
                        }
                    }
                }

                Text("Write-As Output", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowLoLoConfig.WriteAs.entries.forEach { wa ->
                        ChoiceChip(wa.label, wa == settings.writeAs) {
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(writeAs = wa) } }
                        }
                    }
                }

                Text("Default Voice Tone", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowLoLoConfig.VoiceStyle.entries.forEach { vs ->
                        ChoiceChip(vs.label, vs == settings.voiceStyle) {
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceStyle = vs) } }
                        }
                    }
                }

                ToggleRow("Fix grammar as I speak", "Polish punctuation & clarity automatically", settings.fixGrammarAsISpeak) { v ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(fixGrammarAsISpeak = v) } }
                }
                ToggleRow("Remove filler words", "Clean um, uh, hmm hesitation noise", settings.removeFillers) { v ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(removeFillers = v) } }
                }
                ToggleRow("Hands-Free notification mic", "Keep listening smoothly with notification Stop control", settings.handsFreeFgsMode) { v ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(handsFreeFgsMode = v) } }
                }
                ToggleRow("Tactile mic chimes", "Soft start & completion acoustic cues", settings.typewriterSoundEnabled) { v ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(typewriterSoundEnabled = v) } }
                }

                Text("VAD Sensitivity (${(settings.vadSensitivity * 100).toInt()}%)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = settings.vadSensitivity,
                    onValueChange = { s ->
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(vadSensitivity = s) } }
                    },
                    valueRange = 0.25f..0.75f
                )
            }
        }

        // Offline Speech Models (Sherpa-ONNX v2.0.4 + Piper Hindi & English)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Offline Speech Models", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            "100% private on-device · Used: $storageMb MB · RAM: ${deviceRamMb / 1024} GB",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                ToggleRow("Wi-Fi only downloads", "Pause large speech downloads on mobile data", settings.wifiOnlyDownloads) { v ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(wifiOnlyDownloads = v) } }
                }

                Text("Dictation Models (Whisper · Moonshine · Dolphin)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                ModelCatalog.STT_MODELS.forEach { spec ->
                    ModelDownloadRow(
                        spec = spec,
                        isSelected = settings.offlineWhisperId == spec.id,
                        wifiOnly = settings.wifiOnlyDownloads,
                        deviceRamMb = deviceRamMb,
                        refreshKey = refreshTick,
                        onActivate = {
                            scope.launch {
                                FlowLoLoPrefs.update(context) {
                                    it.copy(
                                        offlineWhisperId = spec.id,
                                        speechProvider = FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER
                                    )
                                }
                            }
                        },
                        onChanged = { refreshTick++ }
                    )
                }

                Spacer(Modifier.height(4.dp))
                Text("Hindi & English Offline Voices (Piper TTS)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                ModelCatalog.TTS_MODELS.forEach { spec ->
                    ModelDownloadRow(
                        spec = spec,
                        isSelected = settings.offlinePiperId == spec.id,
                        wifiOnly = settings.wifiOnlyDownloads,
                        deviceRamMb = deviceRamMb,
                        refreshKey = refreshTick,
                        onActivate = {
                            scope.launch {
                                FlowLoLoPrefs.update(context) {
                                    it.copy(
                                        offlinePiperId = spec.id,
                                        ttsProvider = FlowLoLoConfig.TtsProvider.OFFLINE_PIPER
                                    )
                                }
                            }
                        },
                        onChanged = { refreshTick++ }
                    )
                }
            }
        }

        // Personal Dictionary & Auto-Learned Corrections (NoType inspiration)
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Personal Vocabulary & Smart Corrections", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Add brand/person names or `when heard -> replace with` pairs. FlowLoLo also auto-learns when you manually fix a dictated word twice.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newWord,
                        onValueChange = { newWord = it },
                        label = { Text("Boost name / brand") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(onClick = {
                        runtime.vocabStore.addBoostWord(newWord)
                        newWord = ""
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add")
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    vocabData.boostWords.forEach { w ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(w, fontSize = 12.sp)
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remove",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { runtime.vocabStore.removeBoostWord(w) }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = heardInput,
                        onValueChange = { heardInput = it },
                        label = { Text("If heard...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = preferredInput,
                        onValueChange = { preferredInput = it },
                        label = { Text("Write exact...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        runtime.vocabStore.addMapping(heardInput, preferredInput)
                        heardInput = ""
                        preferredInput = ""
                    },
                    enabled = heardInput.isNotBlank() && preferredInput.isNotBlank()
                ) {
                    Text("Save Auto-Replace Rule")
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
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ModelDownloadRow(
    spec: SpeechModelSpec,
    isSelected: Boolean,
    wifiOnly: Boolean,
    deviceRamMb: Int,
    refreshKey: Int,
    onActivate: () -> Unit,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val progressFlow = remember(spec.id) { ModelDownloadWorker.observeProgress(context, spec.id) }
    val workProg by progressFlow.collectAsState(initial = null)
    val installed = remember(spec.id, refreshKey, workProg?.state) {
        ModelCatalog.isInstalled(context, spec.id)
    }
    val running = workProg?.state == WorkInfo.State.RUNNING || workProg?.state == WorkInfo.State.ENQUEUED
    val lowRamWarn = deviceRamMb < spec.minDeviceRamMb

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(
                width = if (isSelected && installed) 1.5.dp else 1.dp,
                color = if (isSelected && installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(spec.displayName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text(
                    "${spec.sizeMb} MB · ${spec.languages}${if (spec.recommended) " · ★ Recommended" else ""}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(spec.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (lowRamWarn && !installed) {
                    Text(
                        "Needs ${spec.minDeviceRamMb} MB+ RAM for best speed",
                        fontSize = 10.sp,
                        color = Color(0xFFB45309)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            when {
                running -> {
                    OutlinedButton(onClick = { ModelDownloadWorker.cancelDownload(context, spec.id) }) {
                        Text("Cancel", fontSize = 11.sp)
                    }
                }
                installed -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilledTonalButton(onClick = onActivate) {
                            if (isSelected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Active", fontSize = 11.sp)
                            } else {
                                Text("Use", fontSize = 11.sp)
                            }
                        }
                        IconButton(onClick = {
                            ModelCatalog.deleteModel(context, spec.id)
                            onChanged()
                        }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete model", modifier = Modifier.size(18.dp))
                        }
                    }
                }
                else -> {
                    Button(onClick = { ModelDownloadWorker.enqueueDownload(context, spec.id, wifiOnly) }) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Get", fontSize = 11.sp)
                    }
                }
            }
        }
        if (running && workProg != null) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { (workProg!!.progressPercent / 100f).coerceIn(0.02f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "${workProg!!.downloadedMb} / ${workProg!!.totalMb} MB (${workProg!!.progressPercent}%)",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.primary
            )
        } else if (workProg?.state == WorkInfo.State.FAILED && !installed) {
            Text(
                workProg?.errorMessage ?: "Download interrupted — tap Get to resume.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
internal fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

@Composable
internal fun ToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
