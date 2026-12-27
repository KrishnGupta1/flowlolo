package com.flowlolo.keyboard.flowlolo

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * In-IME FlowLoLo Compose Overlay (zero Popup/Dialog tokens -> crash-proof across all apps):
 * - 5-button top Action Toolbar (AI Fix, Translate, Center Violet Mic, TTS, Quick Settings)
 * - Transient Listening Panel with live RMS waveform, tone chips, and Red Stop
 * - Inline Quick Settings Drawer (PDF Page 10)
 * - Non-auto-sending Draft Preview Card for Assistant & RK Agency Templates
 * - Voice-Only compact panel with instant ABC return
 * - Inline Emoji Search strip (PDF Page 9)
 */
@Composable
fun FlowLoLoImeOverlay(
    runtime: FlowLoLoEngineRuntime,
    isDarkSurface: Boolean,
    isShowingEmojiView: Boolean,
    onInsertEmoji: (String) -> Unit,
    onSwitchVoiceOnlyUi: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by runtime.uiState.collectAsState()
    val settings by FlowLoLoPrefs.snapshot.collectAsState()

    val bgPanel = if (isDarkSurface) Color(0xFF1E1B4B) else Color(0xFFE5EEE6)
    val surfaceCard = if (isDarkSurface) Color(0xFF28245E) else Color(0xFFFFFFFF)
    val subtleCard = if (isDarkSurface) Color(0xFF332E70) else Color(0xFFF3F7F4)
    val borderCol = if (isDarkSurface) Color(0xFF443D92) else Color(0xFFD0DDD3)
    val textPrimary = if (isDarkSurface) Color(0xFFF5F3FF) else Color(0xFF1E293B)
    val textMuted = if (isDarkSurface) Color(0xFFC4B5FD) else Color(0xFF46745D)
    val violet = Color(FlowLoLoConfig.COLOR_VIOLET)
    val sageGreen = Color(FlowLoLoConfig.COLOR_HIGHLIGHT_GREEN)
    val listeningRed = Color(FlowLoLoConfig.COLOR_LISTENING_RED)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgPanel)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        // 1) Password / Privacy Restricted Guard Bar
        if (ui.isPasswordRestricted) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(surfaceCard)
                    .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = textMuted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Password field · Mic & AI learning paused for privacy",
                    color = textMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            return@Column
        }

        // 2) Mic Permission / Error / Status Alert Strip
        AnimatedVisibility(visible = ui.needsMicPermission || ui.errorBanner != null || ui.statusBanner != null) {
            val isError = ui.errorBanner != null || ui.needsMicPermission
            val pillBg = if (isError) Color(0xFFFEF2F2) else surfaceCard
            val pillBorder = if (isError) Color(0xFFFCA5A5) else borderCol
            val pillTextColor = if (isError) Color(0xFF991B1B) else textPrimary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(pillBg)
                    .border(1.dp, pillBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ui.errorBanner
                        ?: if (ui.needsMicPermission) "Allow Microphone permission to use FlowLoLo voice" else ui.statusBanner.orEmpty(),
                    color = pillTextColor,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (ui.needsMicPermission) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Grant Mic",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(violet)
                            .clickable { FlowLoLoPermissionActivity.launch(context) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = pillTextColor,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { runtime.clearBanners() }
                )
            }
        }

        // 3) Editable Draft Preview Card (Assistant & RK Business Templates — NEVER auto-sends!)
        AnimatedVisibility(visible = ui.pendingDraft != null) {
            ui.pendingDraft?.let { draft ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(surfaceCard)
                        .border(1.dp, violet.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            draft.title,
                            color = violet,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "Review before sending",
                            color = textMuted,
                            fontSize = 10.sp
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 110.dp)
                            .verticalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(8.dp))
                            .background(subtleCard)
                            .padding(8.dp)
                    ) {
                        Text(draft.content, color = textPrimary, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DraftActionButton("Insert", violet, Color.White) {
                            runtime.acceptDraftCard(replaceField = false)
                        }
                        DraftActionButton("Replace", sageGreen, Color.White) {
                            runtime.acceptDraftCard(replaceField = true)
                        }
                        DraftActionButton("Copy", subtleCard, textPrimary) {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("FlowLoLo Draft", draft.content))
                            runtime.dismissDraftCard()
                        }
                        Spacer(Modifier.weight(1f))
                        DraftActionButton("Discard", subtleCard, Color(0xFFB91C1C)) {
                            runtime.dismissDraftCard()
                        }
                    }
                }
            }
        }

        // 4) Inline Emoji Search Strip (active inside Emoji view or when toggled)
        AnimatedVisibility(visible = isShowingEmojiView || ui.emojiSearchVisible) {
            InlineEmojiSearchBar(
                surfaceCard = surfaceCard,
                subtleCard = subtleCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                onInsertEmoji = onInsertEmoji,
                onClose = { runtime.hideEmojiSearch() }
            )
        }

        // 5) Transient Listening / Processing Panel (PDF Pages 5-6)
        AnimatedVisibility(
            visible = ui.phase == DictationUiPhase.LISTENING || ui.phase == DictationUiPhase.PROCESSING,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            ListeningPanelInline(
                ui = ui,
                settings = settings,
                surfaceCard = surfaceCard,
                subtleCard = subtleCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                violet = violet,
                listeningRed = listeningRed,
                onCancel = { runtime.cancelActiveWork() },
                onStop = { runtime.stopAndProcessCapture() },
                onSelectStyle = { style ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceStyle = style) } }
                }
            )
        }

        // 6) Inline Quick Settings Drawer (PDF Page 10 — never uses PopupWindow)
        AnimatedVisibility(
            visible = ui.quickSettingsExpanded,
            enter = expandVertically(),
            exit = shrinkVertically()
        ) {
            QuickSettingsInlineDrawer(
                settings = settings,
                surfaceCard = surfaceCard,
                subtleCard = subtleCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                violet = violet,
                sageGreen = sageGreen,
                onSelectMode = { mode ->
                    scope.launch {
                        FlowLoLoPrefs.update(context) { it.copy(voiceMode = mode) }
                        onSwitchVoiceOnlyUi(mode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY)
                    }
                },
                onToggleFixGrammar = { enabled ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(fixGrammarAsISpeak = enabled) } }
                },
                onToggleReadAloud = { enabled ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(readRepliesAloud = enabled) } }
                },
                onSelectWriteAs = { writeAs ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(writeAs = writeAs) } }
                },
                onOpenAppSettings = {
                    runtime.closeQuickSettings()
                    context.startActivity(
                        Intent(context, FlowLoLoHomeActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            putExtra("tab", "settings")
                        }
                    )
                }
            )
        }

        // 7) Voice-Only Ergonomic Big Mic Panel when Voice-only mode hides QWERTY
        AnimatedVisibility(visible = settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY && ui.phase != DictationUiPhase.LISTENING) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(surfaceCard)
                    .border(1.dp, borderCol, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Voice-Only Mode", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "${settings.speechProvider.label} · ${settings.writeAs.label}",
                        color = textMuted,
                        fontSize = 11.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(violet)
                        .clickable { runtime.onMicTapped() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = "Speak", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(12.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(subtleCard)
                        .clickable {
                            scope.launch {
                                FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) }
                                onSwitchVoiceOnlyUi(false)
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = "ABC", tint = textPrimary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ABC", color = textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }

        // 8) 5-Button Top Action Toolbar (44dp height — AI Fix | Translate | MIC | TTS | Quick Settings)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(FlowLoLoConfig.TOOLBAR_HEIGHT_DP.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(surfaceCard)
                .border(1.dp, borderCol, RoundedCornerShape(12.dp))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ToolbarChipButton(
                icon = Icons.Rounded.AutoFixHigh,
                label = "AI Fix",
                tint = textPrimary,
                activeBg = Color.Transparent,
                onClick = { runtime.onAiFixTapped() }
            )
            ToolbarChipButton(
                icon = Icons.Rounded.Translate,
                label = "Translate",
                tint = textPrimary,
                activeBg = Color.Transparent,
                onClick = { runtime.onTranslateTapped() }
            )

            // Center Violet Mic / Red Stop Pill
            val micBg = when (ui.phase) {
                DictationUiPhase.LISTENING -> listeningRed
                DictationUiPhase.PROCESSING -> violet.copy(alpha = 0.8f)
                else -> violet
            }
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .width(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(micBg)
                    .clickable { runtime.onMicTapped() },
                contentAlignment = Alignment.Center
            ) {
                when (ui.phase) {
                    DictationUiPhase.LISTENING -> Icon(
                        Icons.Rounded.Stop,
                        contentDescription = "Stop",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    DictationUiPhase.PROCESSING -> CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    else -> Icon(
                        Icons.Rounded.Mic,
                        contentDescription = "Speak",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            ToolbarChipButton(
                icon = if (ui.phase == DictationUiPhase.SPEAKING) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                label = if (ui.phase == DictationUiPhase.SPEAKING) "Stop" else "Read",
                tint = if (ui.phase == DictationUiPhase.SPEAKING) listeningRed else textPrimary,
                activeBg = Color.Transparent,
                onClick = { runtime.onTtsTapped() }
            )
            ToolbarChipButton(
                icon = Icons.Rounded.Tune,
                label = if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK) "RK" else "Quick",
                tint = if (ui.quickSettingsExpanded) violet else textMuted,
                activeBg = if (ui.quickSettingsExpanded) violet.copy(alpha = 0.12f) else Color.Transparent,
                onClick = { runtime.toggleQuickSettings() }
            )
        }
    }
}

@Composable
private fun ToolbarChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    activeBg: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(activeBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListeningPanelInline(
    ui: FlowLoLoRuntimeUiState,
    settings: FlowLoLoSettings,
    surfaceCard: Color,
    subtleCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    violet: Color,
    listeningRed: Color,
    onCancel: () -> Unit,
    onStop: () -> Unit,
    onSelectStyle: (FlowLoLoConfig.VoiceStyle) -> Unit
) {
    var showStylePicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(subtleCard)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = textPrimary, modifier = Modifier.size(17.dp))
            }

            Text(
                text = "${settings.voiceStyle.label} ▾",
                color = textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .clickable { showStylePicker = !showStylePicker }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )

            val sec = (ui.elapsedMs / 1000L).toInt()
            Text(
                text = if (ui.phase == DictationUiPhase.PROCESSING) "Refining..." else String.format("%d:%02d", sec / 60, sec % 60),
                color = if (ui.phase == DictationUiPhase.PROCESSING) violet else textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(listeningRed)
                    .clickable(onClick = onStop)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("■ Stop", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Inline tone selector (zero PopupWindow)
        AnimatedVisibility(visible = showStylePicker) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowLoLoConfig.VoiceStyle.entries.forEach { st ->
                    val selected = st == settings.voiceStyle
                    Text(
                        text = st.label,
                        color = if (selected) Color.White else textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) violet else subtleCard)
                            .clickable {
                                onSelectStyle(st)
                                showStylePicker = false
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Animated RMS Waveform Bars
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            val weights = listOf(0.35f, 0.55f, 0.8f, 1.0f, 0.9f, 1.0f, 0.75f, 0.95f, 0.65f, 0.85f, 0.5f, 0.35f)
            weights.forEach { w ->
                val activeLevel = (0.18f + ui.audioLevel * 0.82f * w).coerceIn(0.18f, 1f)
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .height((32.dp * activeLevel).coerceAtLeast(6.dp))
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (ui.phase == DictationUiPhase.PROCESSING) violet.copy(alpha = 0.55f) else violet)
                )
            }
        }

        if (ui.livePartialText.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = ui.livePartialText,
                color = textPrimary,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusChip(ui.activeSttLabel, subtleCard, textMuted)
            StatusChip(ui.activeLlmLabel, subtleCard, textMuted)
            if (settings.offlineOnly) StatusChip("Offline Only", subtleCard, violet)
        }
    }
}

@Composable
private fun StatusChip(text: String, bg: Color, fg: Color) {
    if (text.isBlank()) return
    Text(
        text = text,
        color = fg,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    )
}

@Composable
private fun QuickSettingsInlineDrawer(
    settings: FlowLoLoSettings,
    surfaceCard: Color,
    subtleCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    violet: Color,
    sageGreen: Color,
    onSelectMode: (FlowLoLoConfig.VoiceEngineMode) -> Unit,
    onToggleFixGrammar: (Boolean) -> Unit,
    onToggleReadAloud: (Boolean) -> Unit,
    onSelectWriteAs: (FlowLoLoConfig.WriteAs) -> Unit,
    onOpenAppSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Quick Settings", color = textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowLoLoConfig.VoiceEngineMode.entries.forEach { m ->
                val sel = m == settings.voiceMode
                Text(
                    text = m.label,
                    color = if (sel) Color.White else textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (sel) violet else subtleCard)
                        .clickable { onSelectMode(m) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowLoLoConfig.WriteAs.entries.forEach { w ->
                val sel = w == settings.writeAs
                Text(
                    text = w.label,
                    color = if (sel) Color.White else textMuted,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (sel) sageGreen else subtleCard)
                        .clickable { onSelectWriteAs(w) }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Fix grammar as I speak", color = textPrimary, fontSize = 12.sp)
            Switch(checked = settings.fixGrammarAsISpeak, onCheckedChange = onToggleFixGrammar)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Read replies aloud", color = textPrimary, fontSize = 12.sp)
            Switch(checked = settings.readRepliesAloud, onCheckedChange = onToggleReadAloud)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(9.dp))
                .background(subtleCard)
                .clickable(onClick = onOpenAppSettings)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("All settings in app →", color = violet, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DraftActionButton(
    label: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

private data class EmojiEntry(val emoji: String, val keywords: String)

private val QUICK_EMOJI_CATALOG = listOf(
    EmojiEntry("😀", "smile happy grin face"),
    EmojiEntry("😂", "laugh funny lol haha"),
    EmojiEntry("🥹", "emotional touch cute smile"),
    EmojiEntry("❤️", "heart love red"),
    EmojiEntry("🔥", "fire lit hot trend"),
    EmojiEntry("🙏", "namaste please thank you pray"),
    EmojiEntry("👍", "thumbs up ok yes approve"),
    EmojiEntry("👏", "clap congrats applause"),
    EmojiEntry("🎉", "party celebrate congrats"),
    EmojiEntry("🚀", "rocket launch fast startup"),
    EmojiEntry("💡", "idea bulb smart tip"),
    EmojiEntry("✨", "sparkle magic clean ai"),
    EmojiEntry("📞", "phone call whatsapp contact"),
    EmojiEntry("💬", "chat message reply dm"),
    EmojiEntry("💰", "money rupee payment invoice"),
    EmojiEntry("📸", "camera reel instagram creator"),
    EmojiEntry("✅", "check done verified complete"),
    EmojiEntry("🇮🇳", "india bharat flag"),
    EmojiEntry("💼", "work business agency brief"),
    EmojiEntry("🙌", "celebrate hands yay")
)

@Composable
private fun InlineEmojiSearchBar(
    surfaceCard: Color,
    subtleCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    onInsertEmoji: (String) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) QUICK_EMOJI_CATALOG else QUICK_EMOJI_CATALOG.filter { it.keywords.contains(q) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = textMuted, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text("Filter emoji (love, fire, namaste, work...)", color = textMuted, fontSize = 12.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = textPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(textPrimary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = textMuted,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { query = "" }
                )
            } else {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = textMuted,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable(onClick = onClose)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filtered.forEach { entry ->
                Text(
                    text = entry.emoji,
                    fontSize = 20.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(subtleCard)
                        .clickable { onInsertEmoji(entry.emoji) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
