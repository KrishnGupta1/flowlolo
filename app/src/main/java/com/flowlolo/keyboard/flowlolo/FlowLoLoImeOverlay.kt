package com.flowlolo.keyboard.flowlolo

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * FlowLoLo IME Compose Overlay Header:
 * - Sleek single-row 38dp SwiftKey-proportioned Glassmorphic Voice, Draw, Search & AI Bar.
 * - GPU Canvas live audio waveform (isolated StateFlow -> zero keyboard relayout lag).
 * - Complete 5-Tab Rich Media Picker, Keyboard-driven Search, Animated Noto GIFs & Draw/Signature PNG overlay.
 */
@Composable
fun FlowLoLoImeOverlay(
    runtime: FlowLoLoEngineRuntime,
    isDarkSurface: Boolean,
    isShowingEmojiView: Boolean,
    isShowingClipboardView: Boolean = false,
    onInsertEmoji: (String) -> Unit,
    onInsertMediaUri: (Uri, String, String, String?) -> Unit = { _, _, _, _ -> },
    onSwitchVoiceOnlyUi: (Boolean) -> Unit,
    onRestoreFullKeyboard: () -> Unit = {},
    onOpenClipboard: () -> Unit = {},
    onOpenEmoji: () -> Unit = {},
    onSwitchToAlpha: () -> Unit = {},
    renderFullPanelsInThisHost: Boolean = true
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by runtime.uiState.collectAsState()
    val searchUi by runtime.searchUiState.collectAsState()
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

    val isListeningOrProcessing = ui.phase == DictationUiPhase.LISTENING || ui.phase == DictationUiPhase.PROCESSING
    val isEmojiCapturing = ui.emojiSearchVisible &&
        ui.inlineSearchCapturing &&
        ui.inlineSearchTarget == InlineSearchTarget.EMOJI_GIF
    val isVoiceDockPanel = !ui.isPasswordRestricted &&
        !ui.drawPadVisible &&
        !searchUi.visible &&
        !isShowingEmojiView &&
        !ui.emojiSearchVisible &&
        !isShowingClipboardView &&
        !ui.quickSettingsExpanded &&
        ui.activePanel != ActivePanel.QUICK_VOICE &&
        ui.activePanel != ActivePanel.MEDIA &&
        ui.activePanel != ActivePanel.CLIPBOARD &&
        (ui.activePanel == ActivePanel.LIVE_SPEECH ||
            settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY ||
            (isListeningOrProcessing && !ui.keepKeyboardDuringVoice))

    // When hosted alongside FlowLoLoFullPanelOverlay, full-height Live Speech and Media panels
    // are rendered atomically inside #flowlolo_full_panel_overlay so this top host stays empty.
    val showCompactMediaDrawer = isEmojiCapturing &&
        ui.activePanel == ActivePanel.MEDIA &&
        !isVoiceDockPanel &&
        !isShowingClipboardView &&
        !ui.drawPadVisible &&
        !searchUi.visible &&
        !ui.quickSettingsExpanded
    val showFullMediaDrawerHere = renderFullPanelsInThisHost &&
        !isVoiceDockPanel &&
        !isEmojiCapturing &&
        (isShowingEmojiView || ui.emojiSearchVisible || ui.activePanel == ActivePanel.MEDIA) &&
        !isShowingClipboardView &&
        !ui.drawPadVisible &&
        !searchUi.visible &&
        !ui.quickSettingsExpanded
    val showMediaDrawer = showCompactMediaDrawer || showFullMediaDrawerHere
    val showWebSearch = !isVoiceDockPanel &&
        !isShowingClipboardView &&
        !ui.drawPadVisible &&
        !showMediaDrawer &&
        !ui.quickSettingsExpanded &&
        searchUi.visible
    val showDrawPad = !isVoiceDockPanel &&
        !isShowingClipboardView &&
        !showMediaDrawer &&
        !showWebSearch &&
        !ui.quickSettingsExpanded &&
        ui.drawPadVisible
    val showQuickSettings = !isVoiceDockPanel &&
        !isShowingClipboardView &&
        !showMediaDrawer &&
        !showWebSearch &&
        !showDrawPad &&
        ui.quickSettingsExpanded &&
        ui.activePanel == ActivePanel.QUICK_VOICE

    val showVoiceDockHere = renderFullPanelsInThisHost && isVoiceDockPanel
    if (!renderFullPanelsInThisHost && (isVoiceDockPanel || (!isEmojiCapturing && (isShowingEmojiView || ui.activePanel == ActivePanel.MEDIA)))) {
        return
    }

    LaunchedEffect(showVoiceDockHere) {
        if (renderFullPanelsInThisHost) {
            onSwitchVoiceOnlyUi(showVoiceDockHere)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgPanel)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        // 1) Password / Mic Permission Banner
        if (ui.isPasswordRestricted) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .border(1.dp, borderCol, RoundedCornerShape(9.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = textMuted, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    "Password field · Mic & AI learning paused",
                    color = textMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        } else if (ui.isIncognito) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = textMuted, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    "Incognito active · Voice works (history paused)",
                    color = textMuted,
                    fontSize = 10.sp
                )
            }
        }

        // 2) Error / Hardware Mute / Setup Action Banner
        val activeError = ui.errorBanner
        if (!activeError.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 3.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(listeningRed.copy(alpha = 0.14f))
                    .border(1.dp, listeningRed.copy(alpha = 0.4f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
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
                Spacer(Modifier.width(5.dp))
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
                                putExtra("tab", "voice")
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
                        .size(16.dp)
                        .clickable { runtime.clearBanners() }
                )
            }
        } else {
            val statusMsg = ui.statusBanner
            if (!statusMsg.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 3.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(sageGreen.copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = sageGreen, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        statusMsg,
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
                        modifier = Modifier.size(15.dp).clickable { runtime.clearBanners() }
                    )
                }
            }
        }

        // 3) Pending Draft Card (Assistant / Voice-Edit / Template review)
        val draft = ui.pendingDraft
        if (draft != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(surfaceCard)
                    .border(1.dp, borderCol, RoundedCornerShape(12.dp))
                    .padding(9.dp)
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
                    Spacer(Modifier.width(4.dp))
                    ActionPillText("Replace", violet, Color.White) {
                        runtime.acceptDraftCard(replaceField = true)
                    }
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Discard draft",
                        tint = textMuted,
                        modifier = Modifier.size(17.dp).clickable { runtime.dismissDraftCard() }
                    )
                }
                Spacer(Modifier.height(3.dp))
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

        // 4) Mutually exclusive inline panels (strict direct if/else — zero overlapping exit animations)
        when {
            showMediaDrawer -> {
                UpgradedEmojiDrawer(
                    query = ui.inlineSearchQuery,
                    isCapturingTyping = isEmojiCapturing,
                    isShowingNativeEmojiPanel = isShowingEmojiView,
                    isDarkSurface = isDarkSurface,
                    onToggleCapture = { active ->
                        if (active) {
                            runtime.setInlineSearchCapturing(true, InlineSearchTarget.EMOJI_GIF)
                            if (isShowingEmojiView) onSwitchToAlpha()
                        } else {
                            runtime.setInlineSearchCapturing(false, InlineSearchTarget.EMOJI_GIF)
                        }
                    },
                    onClearQuery = { runtime.updateInlineSearchQuery("") },
                    onBackspaceQuery = { runtime.backspaceInlineSearch() },
                    onPasteQuery = { runtime.pasteIntoInlineSearch() },
                    onDeleteInApp = { runtime.deleteInAppCharOrSelection() },
                    onInsertEmoji = { emoji -> onInsertEmoji(emoji) },
                    onInsertGifUri = { uri, fallbackEmoji ->
                        onInsertMediaUri(uri, "FlowLoLo GIF", "image/gif", fallbackEmoji)
                    },
                    onOpenFullEmojiKeyboard = {
                        if (isShowingEmojiView) {
                            runtime.setInlineSearchCapturing(true, InlineSearchTarget.EMOJI_GIF)
                            onSwitchToAlpha()
                        } else {
                            runtime.expandEmojiSearchToFullPanel()
                            onOpenEmoji()
                        }
                    },
                    onSwitchToQwerty = {
                        runtime.setInlineSearchCapturing(true, InlineSearchTarget.EMOJI_GIF)
                        if (isShowingEmojiView) onSwitchToAlpha()
                    },
                    onClose = {
                        runtime.switchActivePanel(ActivePanel.NONE, keepInlineSearchQuery = false)
                        if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY) {
                            scope.launch {
                                FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) }
                            }
                        }
                        if (isShowingEmojiView) onSwitchToAlpha() else onRestoreFullKeyboard()
                    },
                    onInsertStickerUri = { uri, fallbackText ->
                        onInsertMediaUri(uri, "FlowLoLo Sticker", "image/png", fallbackText)
                    },
                    onInsertStickerContent = { uri, mime, fallbackText ->
                        onInsertMediaUri(uri, "FlowLoLo Sticker", mime, fallbackText)
                    },
                    onInsertGifContent = { uri, mime, fallbackText ->
                        onInsertMediaUri(uri, "FlowLoLo GIF", mime, fallbackText)
                    }
                )
            }
            showWebSearch -> {
                InKeyboardSearchBar(
                    searchState = searchUi,
                    query = ui.inlineSearchQuery,
                    isCapturingTyping = ui.inlineSearchCapturing && ui.inlineSearchTarget == InlineSearchTarget.WEB_AI,
                    isDarkSurface = isDarkSurface,
                    onToggleCapture = { active ->
                        runtime.setInlineSearchCapturing(active, InlineSearchTarget.WEB_AI)
                        if (active) onSwitchToAlpha()
                    },
                    onBackspaceQuery = { runtime.backspaceInlineSearch() },
                    onClearQuery = { runtime.updateInlineSearchQuery("") },
                    onPasteQuery = { runtime.pasteIntoInlineSearch() },
                    onAskAi = { query -> runtime.askAiInKeyboard(query) },
                    onInsertText = { text -> runtime.insertSearchText(text) },
                    onClose = { runtime.closeWebSearch() }
                )
            }
            showDrawPad -> {
                DrawAndSignatureOverlay(
                    isDarkSurface = isDarkSurface,
                    onInsertImageUri = { uri, title ->
                        onInsertMediaUri(uri, title, "image/png", null)
                    },
                    onClose = { runtime.closeDrawPad() }
                )
            }
            showQuickSettings -> {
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
        }

        // 5) Compact Listening strip when user explicitly keeps QWERTY visible during dictation
        if (!isVoiceDockPanel && isListeningOrProcessing) {
            ListeningPanelInline(
                phase = ui.phase,
                partialText = ui.partialTranscript,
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

        // 6) Standalone fallback full Voice View when hosted in single-ComposeView mode
        if (showVoiceDockHere) {
            VoiceOnlyDock(
                phase = ui.phase,
                partialText = ui.partialTranscript,
                settings = settings,
                activeSttLabel = ui.activeSttLabel,
                audioLevelFlow = runtime.audioLevelFlow,
                elapsedSecondsFlow = runtime.elapsedSecondsFlow,
                surfaceCard = surfaceCard,
                subtleCard = subtleCard,
                borderCol = borderCol,
                textPrimary = textPrimary,
                textMuted = textMuted,
                violet = violet,
                listeningRed = listeningRed,
                errorBanner = ui.errorBanner,
                statusBanner = ui.statusBanner,
                needsMicPermission = ui.needsMicPermission,
                onGrantMic = { FlowLoLoPermissionActivity.launch(context) },
                onDismissBanner = { runtime.clearBanners() },
                onSelectTone = { style, fixGrammar ->
                    scope.launch {
                        FlowLoLoPrefs.update(context) { it.copy(voiceStyle = style, fixGrammarAsISpeak = fixGrammar) }
                    }
                },
                onCycleSpeakIn = {
                    val order = listOf(
                        FlowLoLoConfig.SpeakIn.AUTO,
                        FlowLoLoConfig.SpeakIn.HINDI,
                        FlowLoLoConfig.SpeakIn.ENGLISH
                    )
                    val next = order[(order.indexOf(settings.speakIn).coerceAtLeast(0) + 1) % order.size]
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = next) } }
                },
                onCycleWriteAs = {
                    val order = listOf(
                        FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN,
                        FlowLoLoConfig.WriteAs.DEVANAGARI,
                        FlowLoLoConfig.WriteAs.HINGLISH_ROMAN,
                        FlowLoLoConfig.WriteAs.ENGLISH_TRANSLATE
                    )
                    val next = order[(order.indexOf(settings.writeAs).coerceAtLeast(0) + 1) % order.size]
                    scope.launch { FlowLoLoPrefs.update(context) { it.copy(writeAs = next) } }
                },
                onMicTap = { runtime.onAiMicTapped() },
                onDoneTap = {
                    // Stay in ActivePanel.LIVE_SPEECH throughout PROCESSING; runtime restores QWERTY when IDLE/ERROR
                    runtime.stopAndProcessCapture()
                },
                onCancelTap = { runtime.cancelActiveWork() },
                onSwitchToKeyboard = {
                    if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) } }
                    }
                    runtime.switchToKeyboardDuringVoice()
                    onRestoreFullKeyboard()
                },
                onDeleteChar = { runtime.deleteInAppCharOrSelection() },
                onOpenClipboard = {
                    if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY) {
                        scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) } }
                    }
                    runtime.switchToKeyboardDuringVoice()
                    onOpenClipboard()
                },
                onSpaceTap = { onInsertEmoji(" ") },
                onEnterTap = { runtime.dispatchEnterOrAction() }
            )
            return@Column
        }

        // 8) Slim 38dp Single-Row Top Bar (hidden when full 5-tab media drawer is open so ABC|DEL sits cleanly at bottom)
        if (!showMediaDrawer) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(surfaceCard)
                    .border(0.75.dp, borderCol, RoundedCornerShape(11.dp))
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .height(29.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(subtleCard)
                        .clickable {
                            val order = listOf(
                                FlowLoLoConfig.SpeakIn.AUTO,
                                FlowLoLoConfig.SpeakIn.ENGLISH,
                                FlowLoLoConfig.SpeakIn.HINDI
                            )
                            val next = order[(order.indexOf(settings.speakIn).coerceAtLeast(0) + 1) % order.size]
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = next) } }
                        }
                        .padding(horizontal = 6.dp),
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

                CenterMicOrb(
                    phase = ui.phase,
                    disabled = ui.isPasswordRestricted,
                    violet = violet,
                    listeningRed = listeningRed,
                    onClick = { runtime.onAiMicTapped() }
                )

                val isSpeaking = ui.phase == DictationUiPhase.SPEAKING
                BarIconChip(
                    icon = if (isSpeaking) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                    desc = if (isSpeaking) "Stop speech" else "Read aloud",
                    tint = if (isSpeaking) Color.White else textPrimary,
                    bg = if (isSpeaking) listeningRed else subtleCard,
                    onClick = {
                        if (isSpeaking) runtime.stopSpeech() else runtime.onTtsTapped()
                    }
                )

                BarIconChip(
                    icon = Icons.Rounded.Draw,
                    desc = "Draw & Signature Pad",
                    tint = if (ui.drawPadVisible) Color.White else textPrimary,
                    bg = if (ui.drawPadVisible) violet else subtleCard,
                    onClick = {
                        if (isShowingEmojiView) onSwitchToAlpha()
                        runtime.toggleDrawPad()
                    }
                )

                BarIconChip(
                    icon = Icons.Rounded.Search,
                    desc = "Search Bing, Google, or Ask AI",
                    tint = if (searchUi.visible) Color.White else textPrimary,
                    bg = if (searchUi.visible) violet else subtleCard,
                    onClick = {
                        if (isShowingEmojiView) onSwitchToAlpha()
                        runtime.toggleWebSearch()
                    }
                )

                BarIconChip(
                    icon = Icons.Rounded.Tune,
                    desc = "Quick Settings",
                    tint = if (ui.quickSettingsExpanded) Color.White else textMuted,
                    bg = if (ui.quickSettingsExpanded) violet else subtleCard,
                    onClick = {
                        runtime.closeWebSearch()
                        runtime.toggleQuickSettings()
                    }
                )
            }
        }
    }
}

private fun shortSpeakInLabel(speakIn: FlowLoLoConfig.SpeakIn): String = when (speakIn) {
    FlowLoLoConfig.SpeakIn.AUTO -> "Auto"
    FlowLoLoConfig.SpeakIn.ENGLISH -> "EN"
    FlowLoLoConfig.SpeakIn.HINDI -> "Hi/Hing"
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
        targetValue = if (isListening) 1.10f else 1.0f,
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
            .size(34.dp)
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
            modifier = Modifier.size(18.dp)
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
            .height(29.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            label,
            color = if (enabled) tint else tint.copy(alpha = 0.35f),
            fontSize = 10.sp,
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
            .size(29.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(15.dp))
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

/**
 * Height-locked full-panel Compose host mounted inside #flowlolo_full_panel_overlay
 * (sibling of #native_keyboard_slot inside #keyboard_panel_container).
 * Atomically replaces QWERTY + strip with zero jump or bounce for LiveSpeechPanel and full MediaDrawer.
 */
@Composable
fun FlowLoLoFullPanelOverlay(
    runtime: FlowLoLoEngineRuntime,
    isDarkSurface: Boolean,
    isShowingEmojiView: Boolean,
    isShowingClipboardView: Boolean = false,
    onInsertEmoji: (String) -> Unit,
    onInsertMediaUri: (Uri, String, String, String?) -> Unit = { _, _, _, _ -> },
    onRestoreFullKeyboard: () -> Unit = {},
    onOpenClipboard: () -> Unit = {},
    onOpenEmoji: () -> Unit = {},
    onSwitchToAlpha: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui by runtime.uiState.collectAsState()
    val searchUi by runtime.searchUiState.collectAsState()
    val settings by FlowLoLoPrefs.snapshot.collectAsState()

    val bgPanel = if (isDarkSurface) Color(0xFF111426) else Color(0xFFEEF4F0)
    val surfaceCard = if (isDarkSurface) Color(0xFF1F2442) else Color(0xFFFFFFFF)
    val subtleCard = if (isDarkSurface) Color(0xFF282E54) else Color(0xFFE3ECE6)
    val borderCol = if (isDarkSurface) Color(0xFF3A4172) else Color(0xFFCDE0D4)
    val textPrimary = if (isDarkSurface) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textMuted = if (isDarkSurface) Color(0xFFA78BFA) else Color(0xFF2E6B4E)
    val violet = Color(FlowLoLoConfig.COLOR_VIOLET)
    val listeningRed = Color(FlowLoLoConfig.COLOR_LISTENING_RED)

    val isListeningOrProcessing = ui.phase == DictationUiPhase.LISTENING || ui.phase == DictationUiPhase.PROCESSING
    val isEmojiCapturing = ui.emojiSearchVisible &&
        ui.inlineSearchCapturing &&
        ui.inlineSearchTarget == InlineSearchTarget.EMOJI_GIF
    val showFullVoice = !ui.isPasswordRestricted &&
        !ui.drawPadVisible &&
        !searchUi.visible &&
        !isShowingEmojiView &&
        !ui.emojiSearchVisible &&
        !isShowingClipboardView &&
        !ui.quickSettingsExpanded &&
        ui.activePanel != ActivePanel.QUICK_VOICE &&
        ui.activePanel != ActivePanel.MEDIA &&
        ui.activePanel != ActivePanel.CLIPBOARD &&
        (ui.activePanel == ActivePanel.LIVE_SPEECH ||
            settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY ||
            (isListeningOrProcessing && !ui.keepKeyboardDuringVoice))
    val showFullMedia = !showFullVoice &&
        !isEmojiCapturing &&
        !isShowingClipboardView &&
        !ui.drawPadVisible &&
        !searchUi.visible &&
        !ui.quickSettingsExpanded &&
        (isShowingEmojiView || ui.activePanel == ActivePanel.MEDIA)

    if (!showFullVoice && !showFullMedia) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgPanel)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = if (showFullMedia) Alignment.BottomCenter else Alignment.Center
    ) {
        when {
            showFullVoice -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val draft = ui.pendingDraft
                    if (draft != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(surfaceCard)
                                .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    draft.title,
                                    color = violet,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                ActionPillText("Insert", Color(FlowLoLoConfig.COLOR_HIGHLIGHT_GREEN), Color.White) {
                                    runtime.acceptDraftCard(replaceField = false)
                                }
                                Spacer(Modifier.width(4.dp))
                                ActionPillText("Replace", violet, Color.White) {
                                    runtime.acceptDraftCard(replaceField = true)
                                }
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Discard draft",
                                    tint = textMuted,
                                    modifier = Modifier.size(15.dp).clickable { runtime.dismissDraftCard() }
                                )
                            }
                            Text(
                                draft.content,
                                color = textPrimary,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    VoiceOnlyDock(
                        phase = ui.phase,
                        partialText = ui.partialTranscript,
                        settings = settings,
                        activeSttLabel = ui.activeSttLabel,
                        audioLevelFlow = runtime.audioLevelFlow,
                        elapsedSecondsFlow = runtime.elapsedSecondsFlow,
                        surfaceCard = surfaceCard,
                        subtleCard = subtleCard,
                        borderCol = borderCol,
                        textPrimary = textPrimary,
                        textMuted = textMuted,
                        violet = violet,
                        listeningRed = listeningRed,
                        errorBanner = ui.errorBanner,
                        statusBanner = ui.statusBanner,
                        needsMicPermission = ui.needsMicPermission,
                        onGrantMic = { FlowLoLoPermissionActivity.launch(context) },
                        onDismissBanner = { runtime.clearBanners() },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        onSelectTone = { style, fixGrammar ->
                            scope.launch {
                                FlowLoLoPrefs.update(context) { it.copy(voiceStyle = style, fixGrammarAsISpeak = fixGrammar) }
                            }
                        },
                        onCycleSpeakIn = {
                            val order = listOf(
                                FlowLoLoConfig.SpeakIn.AUTO,
                                FlowLoLoConfig.SpeakIn.HINDI,
                                FlowLoLoConfig.SpeakIn.ENGLISH
                            )
                            val next = order[(order.indexOf(settings.speakIn).coerceAtLeast(0) + 1) % order.size]
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(speakIn = next) } }
                        },
                        onCycleWriteAs = {
                            val order = listOf(
                                FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN,
                                FlowLoLoConfig.WriteAs.DEVANAGARI,
                                FlowLoLoConfig.WriteAs.HINGLISH_ROMAN,
                                FlowLoLoConfig.WriteAs.ENGLISH_TRANSLATE
                            )
                            val next = order[(order.indexOf(settings.writeAs).coerceAtLeast(0) + 1) % order.size]
                            scope.launch { FlowLoLoPrefs.update(context) { it.copy(writeAs = next) } }
                        },
                        onMicTap = { runtime.onAiMicTapped() },
                        onDoneTap = {
                            // Stay locked in ActivePanel.LIVE_SPEECH throughout PROCESSING; runtime restores QWERTY when IDLE/ERROR
                            runtime.stopAndProcessCapture()
                        },
                        onCancelTap = { runtime.cancelActiveWork() },
                        onSwitchToKeyboard = {
                            if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY) {
                                scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) } }
                            }
                            runtime.switchToKeyboardDuringVoice()
                            onRestoreFullKeyboard()
                        },
                        onDeleteChar = { runtime.deleteInAppCharOrSelection() },
                        onOpenClipboard = {
                            if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY) {
                                scope.launch { FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) } }
                            }
                            runtime.switchToKeyboardDuringVoice()
                            onOpenClipboard()
                        },
                        onSpaceTap = { onInsertEmoji(" ") },
                        onEnterTap = { runtime.dispatchEnterOrAction() }
                    )
                }
            }
            showFullMedia -> {
                UpgradedEmojiDrawer(
                    query = ui.inlineSearchQuery,
                    isCapturingTyping = false,
                    isShowingNativeEmojiPanel = isShowingEmojiView,
                    isDarkSurface = isDarkSurface,
                    onToggleCapture = { active ->
                        if (active) {
                            runtime.setInlineSearchCapturing(true, InlineSearchTarget.EMOJI_GIF)
                            if (isShowingEmojiView) onSwitchToAlpha()
                        } else {
                            runtime.setInlineSearchCapturing(false, InlineSearchTarget.EMOJI_GIF)
                        }
                    },
                    onClearQuery = { runtime.updateInlineSearchQuery("") },
                    onBackspaceQuery = { runtime.backspaceInlineSearch() },
                    onPasteQuery = { runtime.pasteIntoInlineSearch() },
                    onDeleteInApp = { runtime.deleteInAppCharOrSelection() },
                    onInsertEmoji = { emoji -> onInsertEmoji(emoji) },
                    onInsertGifUri = { uri, fallbackEmoji ->
                        onInsertMediaUri(uri, "FlowLoLo GIF", "image/gif", fallbackEmoji)
                    },
                    onOpenFullEmojiKeyboard = {
                        runtime.setInlineSearchCapturing(true, InlineSearchTarget.EMOJI_GIF)
                        if (isShowingEmojiView) onSwitchToAlpha()
                    },
                    onSwitchToQwerty = {
                        runtime.setInlineSearchCapturing(true, InlineSearchTarget.EMOJI_GIF)
                        if (isShowingEmojiView) onSwitchToAlpha()
                    },
                    onClose = {
                        runtime.switchActivePanel(ActivePanel.NONE, keepInlineSearchQuery = false)
                        if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY) {
                            scope.launch {
                                FlowLoLoPrefs.update(context) { it.copy(voiceMode = FlowLoLoConfig.VoiceEngineMode.VOICE_TO_TEXT) }
                            }
                        }
                        if (isShowingEmojiView) onSwitchToAlpha() else onRestoreFullKeyboard()
                    },
                    onInsertStickerUri = { uri, fallbackText ->
                        onInsertMediaUri(uri, "FlowLoLo Sticker", "image/png", fallbackText)
                    },
                    onInsertStickerContent = { uri, mime, fallbackText ->
                        onInsertMediaUri(uri, "FlowLoLo Sticker", mime, fallbackText)
                    },
                    onInsertGifContent = { uri, mime, fallbackText ->
                        onInsertMediaUri(uri, "FlowLoLo GIF", mime, fallbackText)
                    }
                )
            }
        }
    }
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
    val displayTranscript = partialText.trim()
    val transcriptScroll = rememberScrollState()
    LaunchedEffect(displayTranscript) {
        if (displayTranscript.isNotEmpty()) {
            transcriptScroll.animateScrollTo(transcriptScroll.maxValue)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(13.dp))
            .padding(horizontal = 9.dp, vertical = 6.dp)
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
                text = if (phase == DictationUiPhase.PROCESSING) {
                    "Cleaning up… · ${activeSttLabel.ifBlank { "Voice" }}"
                } else {
                    "${activeSttLabel.ifBlank { "Voice" }} · $timerTxt"
                },
                color = textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
            Spacer(Modifier.height(4.dp))
            // Crisp 14dp GPU Canvas waveform — updates directly without recomposing surrounding IME tree
            val barColor = violet
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
            ) {
                val barCount = 18
                val gap = 4.dp.toPx()
                val barW = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
                val weights = floatArrayOf(0.25f, 0.42f, 0.65f, 0.85f, 0.55f, 0.95f, 0.72f, 1.0f, 0.82f, 0.92f, 0.60f, 0.88f, 0.50f, 0.70f, 0.82f, 0.58f, 0.38f, 0.25f)
                for (i in 0 until barCount) {
                    val norm = (0.20f + audioLevel * 0.80f * weights[i]).coerceIn(0.20f, 1f)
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

        // Fixed 38dp (1-2 line) vertically scrollable live transcript strip directly below waveform
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(textPrimary.copy(alpha = 0.06f))
                .border(0.75.dp, borderCol.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                .verticalScroll(transcriptScroll)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = if (displayTranscript.isEmpty()) Alignment.CenterStart else Alignment.TopStart
        ) {
            Text(
                text = when {
                    displayTranscript.isNotEmpty() -> displayTranscript
                    phase == DictationUiPhase.PROCESSING -> "Cleaning up…"
                    else -> "Listening — speak naturally..."
                },
                color = if (displayTranscript.isNotEmpty()) textPrimary else textMuted,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                maxLines = Int.MAX_VALUE,
                overflow = TextOverflow.Clip
            )
        }
    }
}

@Composable
private fun VoiceOnlyDock(
    phase: DictationUiPhase,
    partialText: String,
    settings: FlowLoLoSettings,
    activeSttLabel: String,
    audioLevelFlow: kotlinx.coroutines.flow.StateFlow<Float>,
    elapsedSecondsFlow: kotlinx.coroutines.flow.StateFlow<Int>,
    surfaceCard: Color,
    subtleCard: Color,
    borderCol: Color,
    textPrimary: Color,
    textMuted: Color,
    violet: Color,
    listeningRed: Color,
    errorBanner: String? = null,
    statusBanner: String? = null,
    needsMicPermission: Boolean = false,
    onGrantMic: () -> Unit = {},
    onDismissBanner: () -> Unit = {},
    modifier: Modifier = Modifier,
    onSelectTone: (FlowLoLoConfig.VoiceStyle, Boolean) -> Unit,
    onCycleSpeakIn: () -> Unit,
    onCycleWriteAs: () -> Unit,
    onMicTap: () -> Unit,
    onDoneTap: () -> Unit,
    onCancelTap: () -> Unit,
    onSwitchToKeyboard: () -> Unit,
    onDeleteChar: () -> Unit,
    onOpenClipboard: () -> Unit,
    onSpaceTap: () -> Unit,
    onEnterTap: () -> Unit
) {
    val audioLevel by audioLevelFlow.collectAsState()
    val sec by elapsedSecondsFlow.collectAsState()
    val isListening = phase == DictationUiPhase.LISTENING
    val isProcessing = phase == DictationUiPhase.PROCESSING
    val timerTxt = "%d:%02d".format(sec / 60, sec % 60)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 200.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(surfaceCard)
            .border(1.dp, borderCol, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Header: Status/Timer | Cancel | Done ✓
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isListening) listeningRed else violet)
            )
            Text(
                text = when {
                    isProcessing -> "Cleaning up… · ${activeSttLabel.ifBlank { "Live Speech" }}"
                    isListening -> "${activeSttLabel.ifBlank { "Voice" }} · $timerTxt"
                    else -> "${activeSttLabel.ifBlank { "Voice" }} Ready"
                },
                color = textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isListening || isProcessing) {
                ActionPillText(
                    text = "Cancel",
                    bg = subtleCard,
                    fg = textPrimary,
                    onClick = onCancelTap
                )
            }
            if (isListening) {
                ActionPillText(
                    text = "Done ✓",
                    bg = violet,
                    fg = Color.White,
                    onClick = onDoneTap
                )
            } else if (!isProcessing) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(subtleCard)
                        .clickable { onSwitchToKeyboard() }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = textPrimary, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Keys", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, softWrap = false)
                }
            }
        }

        if (!errorBanner.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(listeningRed.copy(alpha = 0.14f))
                    .border(0.75.dp, listeningRed.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = errorBanner,
                    color = textPrimary,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (needsMicPermission) {
                    Spacer(Modifier.width(4.dp))
                    ActionPillText("Grant", listeningRed, Color.White, onGrantMic)
                }
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = textMuted,
                    modifier = Modifier.size(14.dp).clickable { onDismissBanner() }
                )
            }
        } else if (!statusBanner.isNullOrBlank()) {
            Text(
                text = statusBanner,
                color = textMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Direct Tone row (Exact / Natural / Casual / Formal) right inside Voice View
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                Triple("Exact", settings.voiceStyle, false),
                Triple("Natural", FlowLoLoConfig.VoiceStyle.NEUTRAL, true),
                Triple("Casual", FlowLoLoConfig.VoiceStyle.CASUAL, true),
                Triple("Formal", FlowLoLoConfig.VoiceStyle.FORMAL, true)
            ).forEach { (label, style, fixGram) ->
                val selected = if (!fixGram) !settings.fixGrammarAsISpeak else (settings.fixGrammarAsISpeak && settings.voiceStyle == style)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) violet else subtleCard)
                        .clickable { onSelectTone(style, fixGram) }
                        .padding(vertical = 5.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (selected) Color.White else textPrimary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Direct Speak-In & Write-As selector row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val speakLabel = "Speak: ${shortSpeakInLabel(settings.speakIn)}"
            val writeLabel = "Write: " + when (settings.writeAs) {
                FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN -> "Mixed"
                FlowLoLoConfig.WriteAs.DEVANAGARI -> "हिंदी"
                FlowLoLoConfig.WriteAs.HINGLISH_ROMAN -> "Hinglish"
                FlowLoLoConfig.WriteAs.ENGLISH_TRANSLATE -> "English"
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .clickable { onCycleSpeakIn() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = speakLabel,
                    color = textMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(subtleCard)
                    .clickable { onCycleWriteAs() }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = writeLabel,
                    color = textPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Live GPU Waveform + Flex-Height Partial Preview Box (fills exact locked container height)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 54.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(subtleCard)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isListening) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                ) {
                    val barCount = 18
                    val gap = 4.dp.toPx()
                    val barW = ((size.width - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
                    val weights = floatArrayOf(0.25f, 0.42f, 0.65f, 0.85f, 0.55f, 0.95f, 0.72f, 1.0f, 0.82f, 0.92f, 0.60f, 0.88f, 0.50f, 0.75f, 0.82f, 0.62f, 0.40f, 0.28f)
                    for (i in 0 until barCount) {
                        val norm = (0.18f + audioLevel * 0.82f * weights[i]).coerceIn(0.18f, 1f)
                        val barH = size.height * norm
                        val top = (size.height - barH) / 2f
                        val left = i * (barW + gap)
                        drawRoundRect(
                            color = violet.copy(alpha = 0.55f + 0.45f * norm),
                            topLeft = Offset(left, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }
            val transcriptScroll = rememberScrollState()
            LaunchedEffect(partialText) {
                if (partialText.isNotEmpty()) {
                    transcriptScroll.animateScrollTo(transcriptScroll.maxValue)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(transcriptScroll)
                    .padding(horizontal = 2.dp, vertical = 2.dp)
            ) {
                Text(
                    text = when {
                        partialText.isNotBlank() -> partialText
                        isListening -> "Listening — speak naturally. Tap Done ✓ when finished."
                        isProcessing -> "Cleaning up and polishing your words…"
                        else -> "Tap the mic below to speak Hindi, Hinglish or English"
                    },
                    color = if (partialText.isNotBlank()) textPrimary else textMuted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Clip
                )
            }
        }

        // Bottom Controls Row: Keys | Backspace | [Big Mic/Stop] | Space | Clip | Enter
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .clickable { onSwitchToKeyboard() }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Keyboard, contentDescription = "Show Keyboard", tint = textPrimary, modifier = Modifier.size(18.dp))
            }

            Box(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .repeatOnPress { onDeleteChar() }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Backspace, contentDescription = "Backspace", tint = textPrimary, modifier = Modifier.size(17.dp))
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .clickable { onSpaceTap() },
                contentAlignment = Alignment.Center
            ) {
                Text("Space", color = textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(if (isListening) listeningRed else violet)
                    .clickable(enabled = !isProcessing) {
                        if (isListening) onDoneTap() else onMicTap()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isListening -> Icons.Rounded.Stop
                        isProcessing -> Icons.Rounded.AutoAwesome
                        else -> Icons.Rounded.Mic
                    },
                    contentDescription = if (isListening) "Done & Insert" else "Start Dictation",
                    tint = Color.White,
                    modifier = Modifier.size(25.dp)
                )
            }

            Box(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(subtleCard)
                    .clickable { onOpenClipboard() }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Clip", color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, softWrap = false)
            }

            Box(
                modifier = Modifier
                    .height(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(violet.copy(alpha = 0.16f))
                    .clickable { onEnterTap() }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("↵", color = violet, fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
                    FlowLoLoConfig.WriteAs.DEVANAGARI -> "हिन्दी"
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

