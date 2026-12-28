package com.flowlolo.keyboard.flowlolo

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * FlowLoLo IME Compose Overlay Header:
 * - Sleek single-row 60fps Glassmorphic Voice & AI Action Bar (no duplicate toolbars).
 * - GPU Canvas live audio waveform (isolated StateFlow -> zero keyboard relayout lag).
 * - One-tap Language pill (Auto / En / Hinglish / हिन्दी), Fix, Translate, Violet Mic, Read, Clip, Hinglish Emoji & Quick Drawer.
 * - Functional Voice-Only Dictation Console with live partial preview, ABC restore, and mini Space/Backspace helpers.
 */
@Composable
fun FlowLoLoImeOverlay(
    runtime: FlowLoLoEngineRuntime,
    isDarkSurface: Boolean,
    isShowingEmojiView: Boolean,
    onInsertEmoji: (String) -> Unit,
    onSwitchVoiceOnlyUi: (Boolean) -> Unit,
    onOpenClipboard: () -> Unit = {},
    onOpenEmoji: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by runtime.uiState.collectAsState()
    val settings by FlowLoLoPrefs.snapshot.collectAsState()

    val bgPanel = if (isDarkSurface) Color(0xFF111426) else Color(0xFFEEF4F0)
    val surfaceCard = if (isDarkSurface) Color(0xFF1F2442) else Color(0xFFFFFFFF)
    val subtleCard = if (isDarkSurface) Color(0xFF282E54) else Color(0xFFE3ECE6)
    val borderCol = if (isDarkSurface) Color(0xFF3A4172) else Color(0xFFCDE0D4)
    val textPrimary = if (isDarkSurface) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textMuted = if (isDarkSurface) Color(0xFFA78BFA) else Color(0xFF2E6B4E)
    val violet = Color(FlowLoLoConfig.COLOR_VIOLET)
    val sageGreen = Color(FlowLoLoConfig.COLOR_HIGHLIGHT_GREEN)
    val listeningRed = Color(FlowLoLoConfig.COLOR_LISTENING_RED)

    val isVoiceOnly = settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY
    LaunchedEffect(isVoiceOnly) {
        onSwitchVoiceOnlyUi(isVoiceOnly)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgPanel)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        // 1) Password / Mic Permission Banner
        if (ui.isPasswordRestricted) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = textMuted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Password field · Mic & AI learning paused",
                    color = textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        } else if (ui.isIncognito) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = textMuted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Incognito active · Voice typing works (history not saved)",
                    color = textMuted,
                    fontSize = 11.sp
                )
            }
        }

        // 2) Error / Hardware Mute / Setup Action Banner
        val activeError = ui.errorBanner
        if (!activeError.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(listeningRed.copy(alpha = 0.14f))
                    .border(1.dp, listeningRed.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activeError,
                    color = if (isDarkSurface) Color(0xFFFCA5A5) else Color(0xFF991B1B),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                if (ui.needsMicPermission) {
                    ActionPillText("Grant", listeningRed, Color.White) {
                        FlowLoLoPermissionActivity.launch(context)
                    }
                    Spacer(Modifier.width(4.dp))
                } else if (activeError.contains("download", ignoreCase = true) || activeError.contains("key", ignoreCase = true)) {
                    ActionPillText("Setup", violet, Color.White) {
                        runCatching {
                            val i = Intent(context, FlowLoLoHomeActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                putExtra("open_tab", if (activeError.contains("key", ignoreCase = true)) "settings" else "voice")
                            }
                            context.startActivity(i)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = textMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { runtime.clearBanners() }
                )
            }
        } else if (!ui.statusBanner.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(sageGreen.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = sageGreen, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    ui.statusBanner!!,
                    color = textPrimary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = textMuted,
                    modifier = Modifier.size(16.dp).clickable { runtime.clearBanners() }
                )
            }
        }

        // 3) Pending Draft Card (Assistant / Voice-Edit / RK Template review)
        val draft = ui.pendingDraft
        if (draft != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(surfaceCard)
                    .border(1.dp, borderCol, RoundedCornerShape(14.dp))
                    .padding(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        draft.title,
                        color = violet,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    ActionPillText("Insert", sageGreen, Color.White) {
                        runtime.acceptDraftCard(replaceField = false)
                    }
                    Spacer(Modifier.width(5.dp))
                    ActionPillText("Replace", violet, Color.White) {
                        runtime.acceptDraftCard(replaceField = true)
                    }
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Discard draft",
                        tint = textMuted,
                        modifier = Modifier.size(18.dp).clickable { runtime.dismissDraftCard() }
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    draft.content,
                    color = textPrimary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 4) Hinglish-Aware Searchable Emoji Strip (above bar or inside Emoji View)
        AnimatedVisibility(visible = isShowingEmojiView || ui.emojiSearchVisible) {
            InlineEmojiSearchBar(
                surfaceCard = surfaceCard,
                subtleCard = subtleCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                accent = violet,
                onPickEmoji = { emoji ->
                    onInsertEmoji(emoji)
                },
                onOpenSystemEmojiGrid = {
                    runtime.hideEmojiSearch()
                    onOpenEmoji()
                },
                onClose = { runtime.hideEmojiSearch() }
            )
        }

        // 5) Quick Settings Inline Drawer
        AnimatedVisibility(visible = ui.quickSettingsExpanded) {
            QuickSettingsInlineDrawer(
                settings = settings,
                ui = ui,
                surfaceCard = surfaceCard,
                subtleCard = subtleCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                accent = violet,
                onSelectMode = { mode ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceMode = mode) } }
                },
                onSelectSpeakIn = { sp ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = sp) } }
                },
                onSelectWriteAs = { wa ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(writeAs = wa) } }
                },
                onToggleFixGrammar = { enabled ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(fixGrammarAsISpeak = enabled) } }
                },
                onToggleOffline = { enabled ->
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(offlineOnly = enabled) } }
                },
                onOpenFullSettings = {
                    runtime.closeQuickSettings()
                    runCatching {
                        val intent = Intent(context, FlowLoLoHomeActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                },
                onDismiss = { runtime.closeQuickSettings() }
            )
        }

        // 6) Active Listening / Processing Panel (isolated waveform/timer flows)
        AnimatedVisibility(visible = ui.phase == DictationUiPhase.LISTENING || ui.phase == DictationUiPhase.PROCESSING) {
            ListeningPanelInline(
                phase = ui.phase,
                partialText = ui.livePartialText,
                activeSttLabel = ui.activeSttLabel,
                audioLevelFlow = runtime.audioLevelFlow,
                elapsedSecondsFlow = runtime.elapsedSecondsFlow,
                surfaceCard = surfaceCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                listeningRed = listeningRed,
                violet = violet,
                onStopProcess = { runtime.stopAndProcessCapture() },
                onCancel = { runtime.cancelActiveWork() }
            )
        }

        // 7) Voice-Only Mode Dock (when user toggles Voice-Only in Quick Drawer)
        if (isVoiceOnly) {
            VoiceOnlyDock(
                phase = ui.phase,
                partialText = ui.livePartialText,
                speakInLabel = shortSpeakInLabel(settings.speakIn),
                activeSttLabel = ui.activeSttLabel,
                surfaceCard = surfaceCard,
                subtleCard = subtleCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                violet = violet,
                listeningRed = listeningRed,
                onCycleLanguage = {
                    val order = listOf(
                        FlowLoLoConfig.SpeakIn.AUTO,
                        FlowLoLoConfig.SpeakIn.ENGLISH,
                        FlowLoLoConfig.SpeakIn.HINGLISH,
                        FlowLoLoConfig.SpeakIn.HINDI
                    )
                    val next = order[(order.indexOf(settings.speakIn).coerceAtLeast(0) + 1) % order.size]
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = next) } }
                },
                onMicTap = { runtime.onMicTapped() },
                onSwitchToKeyboard = {
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) } }
                },
                onOpenClipboard = onOpenClipboard,
                onSpaceTap = { onInsertEmoji(" ") },
                onEnterTap = { onInsertEmoji("\n") }
            )
            return@Column
        }

        // 8) Modern Single-Row Top Bar (Lang | Fix | Translate | VIOLET MIC | Read | Clip | Emoji | Quick)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(surfaceCard)
                .border(1.dp, borderCol, RoundedCornerShape(14.dp))
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Left group: Language cycle + AI Fix + Translate
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .clickable {
                        val order = listOf(
                            FlowLoLoConfig.SpeakIn.AUTO,
                            FlowLoLoConfig.SpeakIn.ENGLISH,
                            FlowLoLoConfig.SpeakIn.HINGLISH,
                            FlowLoLoConfig.SpeakIn.HINDI
                        )
                        val next = order[(order.indexOf(settings.speakIn).coerceAtLeast(0) + 1) % order.size]
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = next) } }
                    }
                    .padding(horizontal = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    shortSpeakInLabel(settings.speakIn),
                    color = textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            BarActionButton(
                icon = Icons.Rounded.AutoFixHigh,
                label = "Fix",
                tint = textPrimary,
                bg = subtleCard,
                enabled = !ui.isPasswordRestricted,
                modifier = Modifier.weight(1f),
                onClick = { runtime.onAiFixTapped() }
            )

            BarActionButton(
                icon = Icons.Rounded.Translate,
                label = "Trans",
                tint = textPrimary,
                bg = subtleCard,
                enabled = !ui.isPasswordRestricted,
                modifier = Modifier.weight(1f),
                onClick = { runtime.onTranslateTapped() }
            )

            // Center Elevated Violet / Pulsing Red Mic Orb
            CenterMicOrb(
                phase = ui.phase,
                disabled = ui.isPasswordRestricted,
                violet = violet,
                listeningRed = listeningRed,
                onClick = { runtime.onMicTapped() }
            )

            // Right group: Read Aloud + Clipboard + Emoji Search + Quick Drawer
            val isSpeaking = ui.phase == DictationUiPhase.SPEAKING
            BarIconChip(
                icon = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                desc = if (isSpeaking) "Stop speech" else "Read aloud",
                tint = if (isSpeaking) Color.White else textPrimary,
                bg = if (isSpeaking) listeningRed else subtleCard,
                onClick = {
                    if (isSpeaking) runtime.stopSpeech() else runtime.onReadAloudTapped()
                }
            )

            BarIconChip(
                icon = Icons.Rounded.ContentPaste,
                desc = "Clipboard",
                tint = textPrimary,
                bg = subtleCard,
                onClick = {
                    runtime.hideEmojiSearch()
                    runtime.closeQuickSettings()
                    onOpenClipboard()
                }
            )

            BarIconChip(
                icon = Icons.Rounded.EmojiEmotions,
                desc = "Emoji Search",
                tint = if (ui.emojiSearchVisible) Color.White else textPrimary,
                bg = if (ui.emojiSearchVisible) violet else subtleCard,
                onClick = { runtime.toggleEmojiSearch() }
            )

            BarIconChip(
                icon = Icons.Rounded.Tune,
                desc = "Quick Settings",
                tint = if (ui.quickSettingsExpanded) Color.White else textMuted,
                bg = if (ui.quickSettingsExpanded) violet else subtleCard,
                onClick = { runtime.toggleQuickSettings() }
            )
        }
    }
}

private fun shortSpeakInLabel(speakIn: FlowLoLoConfig.SpeakIn): String = when (speakIn) {
    FlowLoLoConfig.SpeakIn.AUTO -> "Auto"
    FlowLoLoConfig.SpeakIn.ENGLISH -> "EN"
    FlowLoLoConfig.SpeakIn.HINGLISH -> "Hinglish"
    FlowLoLoConfig.SpeakIn.HINDI -> "हिन्दी"
}

@Composable
private fun CenterMicOrb(
    phase: DictationUiPhase,
    disabled: Boolean,
    violet: Color,
    listeningRed: Color,
    onClick: () -> Unit
) {
    val isListening = phase == DictationUiPhase.LISTENING
    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isListening) 1.11f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    val gradient = when {
        disabled -> Brush.linearGradient(listOf(Color(0xFF94A3B8), Color(0xFF64748B)))
        isListening -> Brush.linearGradient(listOf(listeningRed, Color(0xFFDC2626)))
        else -> Brush.linearGradient(listOf(violet, Color(0xFF6D28D9)))
    }

    Box(
        modifier = Modifier
            .size(38.dp)
            .scale(if (isListening) pulseScale else 1.0f)
            .clip(CircleShape)
            .background(gradient)
            .border(1.5.dp, Color.White.copy(alpha = 0.4f), CircleShape)
            .clickable(enabled = !disabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = when (phase) {
                DictationUiPhase.LISTENING -> Icons.Rounded.Stop
                DictationUiPhase.PROCESSING -> Icons.Rounded.AutoAwesome
                DictationUiPhase.SPEAKING -> Icons.Rounded.VolumeUp
                else -> Icons.Rounded.Mic
            },
            contentDescription = "Voice Mic",
            tint = Color.White,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun BarActionButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    bg: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            label,
            color = if (enabled) tint else tint.copy(alpha = 0.35f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun BarIconChip(
    icon: ImageVector,
    desc: String,
    tint: Color,
    bg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun ActionPillText(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Text(
        text = text,
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 4.dp)
    )
}

@Composable
private fun ListeningPanelInline(
    phase: DictationUiPhase,
    partialText: String,
    activeSttLabel: String,
    audioLevelFlow: kotlinx.coroutines.flow.StateFlow<Float>,
    elapsedSecondsFlow: kotlinx.coroutines.flow.StateFlow<Int>,
    surfaceCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    listeningRed: Color,
    violet: Color,
    onStopProcess: () -> Unit,
    onCancel: () -> Unit
) {
    val audioLevel by audioLevelFlow.collectAsState()
    val sec by elapsedSecondsFlow.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (phase == DictationUiPhase.LISTENING) listeningRed else violet)
            )
            Spacer(Modifier.width(6.dp))
            val timerTxt = "%d:%02d".format(sec / 60, sec % 60)
            Text(
                text = if (phase == DictationUiPhase.PROCESSING) "Polishing via $activeSttLabel..." else "$activeSttLabel · $timerTxt",
                color = textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            ActionPillText(
                text = "Cancel",
                bg = textMuted.copy(alpha = 0.16f),
                fg = textPrimary,
                onClick = onCancel
            )
            if (phase == DictationUiPhase.LISTENING) {
                Spacer(Modifier.width(5.dp))
                ActionPillText(
                    text = "Done ✓",
                    bg = violet,
                    fg = Color.White,
                    onClick = onStopProcess
                )
            }
        }

        if (phase == DictationUiPhase.LISTENING) {
            Spacer(Modifier.height(6.dp))
            // Smooth GPU Canvas waveform — updates directly without recomposing surrounding IME tree
            val barColor = violet
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                val barCount = 16
                val gap = 4.dp.toPx()
                val barW = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
                val weights = floatArrayOf(0.25f, 0.42f, 0.65f, 0.85f, 0.55f, 0.95f, 0.72f, 1.0f, 0.82f, 0.92f, 0.60f, 0.88f, 0.50f, 0.70f, 0.38f, 0.25f)
                for (i in 0 until barCount) {
                    val norm = (0.18f + audioLevel * 0.82f * weights[i]).coerceIn(0.18f, 1f)
                    val barH = size.height * norm
                    val top = (size.height - barH) / 2f
                    val left = i * (barW + gap)
                    drawRoundRect(
                        color = barColor.copy(alpha = 0.55f + 0.45f * norm),
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }
        }

        if (partialText.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = partialText,
                color = textMuted,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VoiceOnlyDock(
    phase: DictationUiPhase,
    partialText: String,
    speakInLabel: String,
    activeSttLabel: String,
    surfaceCard: Color,
    subtleCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    violet: Color,
    listeningRed: Color,
    onCycleLanguage: () -> Unit,
    onMicTap: () -> Unit,
    onSwitchToKeyboard: () -> Unit,
    onOpenClipboard: () -> Unit,
    onSpaceTap: () -> Unit,
    onEnterTap: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(16.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .clickable { onSwitchToKeyboard() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = textPrimary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("ABC Keys", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            Text(
                text = "$activeSttLabel · $speakInLabel",
                color = textMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .clickable { onCycleLanguage() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .clickable { onOpenClipboard() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("Clip 📋", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (partialText.isNotBlank()) {
            Text(
                text = partialText,
                color = textPrimary,
                fontSize = 14.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .padding(10.dp)
            )
        } else {
            Text(
                text = if (phase == DictationUiPhase.LISTENING) "Listening… speak naturally" else "Tap the mic below to dictate in Hindi, Hinglish or English",
                color = textMuted,
                fontSize = 12.sp
            )
        }

        val isListening = phase == DictationUiPhase.LISTENING
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(if (isListening) listeningRed else violet)
                .clickable { onMicTap() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = "Voice Only Mic",
                tint = Color.White,
                modifier = Modifier.size(32.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .clickable { onSpaceTap() }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Space", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(violet.copy(alpha = 0.16f))
                    .clickable { onEnterTap() }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Enter ↵", color = violet, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun QuickSettingsInlineDrawer(
    settings: FlowLoLoSettings,
    ui: FlowLoLoRuntimeUiState,
    surfaceCard: Color,
    subtleCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    accent: Color,
    onSelectMode: (FlowLoLoConfig.VoiceEngineMode) -> Unit,
    onSelectSpeakIn: (FlowLoLoConfig.SpeakIn) -> Unit,
    onSelectWriteAs: (FlowLoLoConfig.WriteAs) -> Unit,
    onToggleFixGrammar: (Boolean) -> Unit,
    onToggleOffline: (Boolean) -> Unit,
    onOpenFullSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Quick Voice & AI · ${ui.activeSttLabel}",
                color = textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            ActionPillText("All Settings ↗", accent, Color.White, onOpenFullSettings)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textMuted, modifier = Modifier.size(18.dp).clickable { onDismiss() })
        }

        // Mode Chips
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowLoLoConfig.VoiceEngineMode.entries.forEach { mode ->
                val active = settings.voiceMode == mode
                DrawerChip(
                    label = when (mode) {
                        FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT -> "Voice + Keys"
                        FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY -> "Voice Only"
                        FlowLoLoConfig.VoiceEngineMode.ASSISTANT -> "AI Assist"
                        FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK -> "RK Templates"
                    },
                    selected = active,
                    subtleCard = subtleCard,
                    accent = accent,
                    textPrimary = textPrimary
                ) { onSelectMode(mode) }
            }
        }

        // Speak In + Write As Chips
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowLoLoConfig.SpeakIn.entries.forEach { sp ->
                DrawerChip(
                    label = "In: ${shortSpeakInLabel(sp)}",
                    selected = settings.speakIn == sp,
                    subtleCard = subtleCard,
                    accent = accent,
                    textPrimary = textPrimary
                ) { onSelectSpeakIn(sp) }
            }
            FlowLoLoConfig.WriteAs.entries.forEach { wa ->
                val lbl = when (wa) {
                    FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN -> "Exact"
                    FlowLoLoConfig.WriteAs.CLEAN_DEVANAGARI -> "हिन्दी"
                    FlowLoLoConfig.WriteAs.HINGLISH_ROMAN -> "Hinglish"
                    FlowLoLoConfig.WriteAs.ENGLISH_TRANSLATE -> "-> English"
                }
                DrawerChip(
                    label = lbl,
                    selected = settings.writeAs == wa,
                    subtleCard = subtleCard,
                    accent = accent,
                    textPrimary = textPrimary
                ) { onSelectWriteAs(wa) }
            }
        }

        // Compact Switches
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("Fix Grammar", color = textPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Switch(checked = settings.fixGrammarAsISpeak, onCheckedChange = onToggleFixGrammar)
            }
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("Offline Only", color = textPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Switch(checked = settings.offlineOnly, onCheckedChange = onToggleOffline)
            }
        }
    }
}

@Composable
private fun DrawerChip(
    label: String,
    selected: Boolean,
    subtleCard: Color,
    accent: Color,
    textPrimary: Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (selected) Color.White else textPrimary,
        fontSize = 11.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent else subtleCard)
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 5.dp)
    )
}

private data class EmojiEntry(val emoji: String, val tags: String, val cat: String)

private val EMOJI_BANK = listOf(
    EmojiEntry("😀", "smile happy khush khushi grin", "smile"),
    EmojiEntry("😂", "laugh funny lol haha hansi maza", "smile"),
    EmojiEntry("🥹", "emotional cute thank pyar", "smile"),
    EmojiEntry("😍", "love heart eyes pyaar dil mast", "smile"),
    EmojiEntry("🥰", "love cute warm pyaar", "smile"),
    EmojiEntry("😎", "cool swag chill mast", "smile"),
    EmojiEntry("🤩", "star excited wow zabardast", "smile"),
    EmojiEntry("🥳", "party birthday celebration shabash", "party"),
    EmojiEntry("🤔", "think soch hmm idea", "smile"),
    EmojiEntry("😭", "cry sad rona duhk", "smile"),
    EmojiEntry("🙏", "namaste please thank pranam shukriya", "gesture"),
    EmojiEntry("🔥", "fire lit awesome aag mast", "party"),
    EmojiEntry("❤️", "heart love dil pyaar", "heart"),
    EmojiEntry("💜", "purple heart flowlolo dil", "heart"),
    EmojiEntry("✨", "sparkle magic clean ai", "party"),
    EmojiEntry("👍", "thumbs up ok good theek badhiya", "gesture"),
    EmojiEntry("👏", "clap shabash wah kudos", "gesture"),
    EmojiEntry("🤝", "handshake deal dosti collab", "gesture"),
    EmojiEntry("🎉", "confetti party congrats badhai", "party"),
    EmojiEntry("🚀", "rocket launch fast grow upar", "work"),
    EmojiEntry("💡", "idea bulb smart dimag", "work"),
    EmojiEntry("✅", "check done ok sahi", "work"),
    EmojiEntry("📌", "pin important yaad", "work"),
    EmojiEntry("💰", "money paisa payment budget", "work"),
    EmojiEntry("📈", "growth chart profit up", "work"),
    EmojiEntry("🎬", "reel video shoot creator", "work"),
    EmojiEntry("📱", "phone app mobile call", "work"),
    EmojiEntry("☕", "chai coffee tea break", "party"),
    EmojiEntry("🇮🇳", "india bharat desh", "party"),
    EmojiEntry("⚡", "fast bijli quick turbo", "party")
)

@Composable
private fun InlineEmojiSearchBar(
    surfaceCard: Color,
    subtleCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    accent: Color,
    onPickEmoji: (String) -> Unit,
    onOpenSystemEmojiGrid: () -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf("all") }

    val filtered = remember(query, selectedCat) {
        val q = query.trim().lowercase()
        EMOJI_BANK.filter { entry ->
            (selectedCat == "all" || entry.cat == selectedCat) &&
                (q.isBlank() || entry.tags.contains(q) || entry.emoji.contains(q))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .padding(horizontal = 9.dp, vertical = 6.dp)
            ) {
                if (query.isEmpty()) {
                    Text("Search emoji (happy, dil, namaste, fire, chai…)", color = textMuted, fontSize = 11.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = textPrimary, fontSize = 12.sp),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(6.dp))
            ActionPillText("All ⊞", accent, Color.White, onOpenSystemEmojiGrid)
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Close Emoji Search",
                tint = textMuted,
                modifier = Modifier.size(18.dp).clickable { onClose() }
            )
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            listOf("all" to "Popular", "smile" to "Faces", "gesture" to "Hands", "heart" to "Hearts", "work" to "Work", "party" to "Vibes").forEach { (catId, lbl) ->
                DrawerChip(lbl, selectedCat == catId, subtleCard, accent, textPrimary) {
                    selectedCat = catId
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            filtered.forEach { item ->
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(subtleCard)
                        .clickable { onPickEmoji(item.emoji) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(item.emoji, fontSize = 20.sp)
                }
            }
        }
    }
}
