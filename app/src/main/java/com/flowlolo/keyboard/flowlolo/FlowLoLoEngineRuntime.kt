package com.flowlolo.keyboard.flowlolo

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections

import com.flowlolo.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import com.flowlolo.keyboard.latin.common.Constants

enum class DictationUiPhase {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR
}

enum class ActivePanel {
    NONE,
    QUICK_VOICE,
    MEDIA,
    CLIPBOARD,
    LIVE_SPEECH
}

enum class InlineSearchTarget {
    NONE,
    EMOJI_GIF,
    WEB_AI
}

data class PendingDraftCard(
    val title: String,
    val content: String,
    val replaceSelection: Boolean = false,
    val templateId: String? = null
)

data class FlowLoLoRuntimeUiState(
    val phase: DictationUiPhase = DictationUiPhase.IDLE,
    val activePanel: ActivePanel = ActivePanel.NONE,
    val keepKeyboardDuringVoice: Boolean = false,
    val audioLevel: Float = 0f,
    val elapsedMs: Long = 0L,
    val livePartialText: String = "",
    val statusBanner: String? = null,
    val errorBanner: String? = null,
    val needsMicPermission: Boolean = false,
    val hardwareMuteDetected: Boolean = false,
    val quickSettingsExpanded: Boolean = false,
    val emojiSearchVisible: Boolean = false,
    val drawPadVisible: Boolean = false,
    val inlineSearchTarget: InlineSearchTarget = InlineSearchTarget.NONE,
    val inlineSearchQuery: String = "",
    val inlineSearchCapturing: Boolean = false,
    val pendingDraft: PendingDraftCard? = null,
    val isPasswordRestricted: Boolean = false,
    val isIncognito: Boolean = false,
    val activeSttLabel: String = "",
    val activeLlmLabel: String = ""
) {
    val partialTranscript: String
        get() = livePartialText
}

/**
 * Unified central FlowLoLo Voice + AI + NoType Pipeline Controller.
 * Shared across LatinIME (keyboard), Companion UI, VoiceCaptureForegroundService, and Paper Studio.
 */
class FlowLoLoEngineRuntime private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val securePrefs = SecurePrefs(appContext)
    val cooldowns = CooldownManager()
    val runLogRepo = RunLogRepository(appContext)
    val vocabStore = PersonalVocabularyStore(appContext)
    val templatesRepo = TemplatesRepository(appContext)

    fun resolveEffectiveActiveFolder(settings: FlowLoLoSettings = FlowLoLoPrefs.snapshot.value): TemplateFolder? {
        val explicitId = settings.activeTemplateFolderId?.takeIf { it.isNotBlank() }
        if (explicitId != null) {
            return templatesRepo.getFolderById(explicitId)
        }
        val repoActive = templatesRepo.getActiveFolder()
        if (repoActive != null) {
            return repoActive
        }
        if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK) {
            return templatesRepo.getFolderById(TemplatesRepository.RK_FOLDER_ID)
        }
        return null
    }

    private val audioCapture = AudioCaptureController(appContext)
    private val offlineSherpaStt = OfflineSherpaSttEngine(appContext) { FlowLoLoPrefs.snapshot.value }
    private val offlinePiperTts = OfflinePiperTtsEngine(appContext) { FlowLoLoPrefs.snapshot.value }
    private val systemTts = AndroidSystemTtsEngine(appContext) { FlowLoLoPrefs.snapshot.value }
    private val muteTts = MuteTtsEngine()

    private val groqStt = GroqSttEngine(securePrefs, { FlowLoLoPrefs.snapshot.value }, { vocabStore.state.value }, cooldowns)
    private val groqLlm = GroqLlmEngine(securePrefs, { FlowLoLoPrefs.snapshot.value }, cooldowns)
    private val groqTts = GroqOrpheusTtsEngine(appContext, securePrefs, { FlowLoLoPrefs.snapshot.value }, cooldowns)

    private val openRouterStt = OpenRouterSttEngine(securePrefs, { FlowLoLoPrefs.snapshot.value }, { vocabStore.state.value }, cooldowns)
    private val openRouterLlm = OpenRouterLlmEngine(securePrefs, { FlowLoLoPrefs.snapshot.value }, cooldowns)
    private val openRouterTts = OpenRouterTtsEngine(appContext, securePrefs, { FlowLoLoPrefs.snapshot.value }, cooldowns)

    private val geminiStt = GeminiSttEngine(securePrefs, { FlowLoLoPrefs.snapshot.value }, { vocabStore.state.value }, cooldowns)
    private val geminiLlm = GeminiLlmEngine(securePrefs, { FlowLoLoPrefs.snapshot.value }, cooldowns)
    private val geminiTts = GeminiTtsEngine(appContext, securePrefs, { FlowLoLoPrefs.snapshot.value }, cooldowns)

    private val customStt = CustomOpenAiSttEngine(securePrefs, { vocabStore.state.value }, cooldowns)
    private val customLlm = CustomOpenAiLlmEngine(securePrefs, cooldowns)
    private val localLlm = LocalPassthroughLlmEngine()

    private val _uiState = MutableStateFlow(FlowLoLoRuntimeUiState())
    val uiState: StateFlow<FlowLoLoRuntimeUiState> = _uiState.asStateFlow()

    private val _audioLevelFlow = MutableStateFlow(0f)
    val audioLevelFlow: StateFlow<Float> = _audioLevelFlow.asStateFlow()

    private val _elapsedSecondsFlow = MutableStateFlow(0)
    val elapsedSecondsFlow: StateFlow<Int> = _elapsedSecondsFlow.asStateFlow()

    // Active IME callback hooks
    @Volatile
    private var currentEditor: EditorClassification = EditorClassification("", false, false, false, false, EditorCategory.GENERAL, "")
    @Volatile
    private var activeInputConnectionProvider: (() -> InputConnection?)? = null
    @Volatile
    private var activeEditorInfoProvider: (() -> EditorInfo?)? = null
    @Volatile
    private var customCommitHandler: ((String) -> Unit)? = null

    // Session state
    private var activeJob: Job? = null
    private var activeGeminiLive: GeminiLiveSession? = null
    private val aheadChunkJobs = Collections.synchronizedList(mutableListOf<kotlinx.coroutines.Deferred<String>>())
    private val aheadTempFiles = Collections.synchronizedList(mutableListOf<File>())
    private val aheadChunkTexts = Collections.synchronizedMap(HashMap<Int, String>())
    private val aheadChunkCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private val liveSpeechChunks = Collections.synchronizedList(mutableListOf<String>())
    @Volatile
    private var sessionCounter: Long = 0L
    @Volatile
    private var activeSessionId: Long = 0L
    @Volatile
    private var editorAttachToken: Long = 0L
    @Volatile
    private var pendingHiddenOriginToken: Long? = null
    @Volatile
    private var isInAppStudioActive: Boolean = false

    // CorrectionWatcher memory (short-lived post-dictation comparison only)
    private var lastDictationText: String? = null
    private var lastDictationAtMs: Long = 0L
    private var lastDictationSelectionStart: Int = -1
    private var lastDictationBaseBefore: String = ""

    init {
        runCatching { FlowLoLoSmartPredictor.syncPersonalVocabulary(vocabStore.state.value) }
        if (!"robolectric".equals(android.os.Build.FINGERPRINT, ignoreCase = true)) {
            scope.launch(Dispatchers.IO) {
                runCatching { FlowLoLoSmartPredictor.init(appContext) }
            }
            scope.launch(Dispatchers.IO) {
                runCatching {
                    FlowLoLoPrefs.observe(appContext).collect { settings ->
                        _uiState.value = _uiState.value.copy(
                            activeSttLabel = resolveEffectiveSpeechProvider(settings).shortLabel,
                            activeLlmLabel = resolveEffectiveLlmProvider(settings).label
                        )
                    }
                }
            }
            scope.launch(Dispatchers.IO) {
                runCatching {
                    vocabStore.state.collect { vocab ->
                        FlowLoLoSmartPredictor.syncPersonalVocabulary(vocab)
                    }
                }
            }
        }
        VoiceCaptureForegroundService.onStopRequested = {
            scope.launch { stopAndProcessCapture() }
        }
        FlowLoLoPermissionActivity.onPermissionsUpdated = { granted ->
            _uiState.value = _uiState.value.copy(
                needsMicPermission = !granted,
                errorBanner = if (granted) null else _uiState.value.errorBanner
            )
        }
    }

    fun attachEditor(
        editorInfo: EditorInfo?,
        globalIncognito: Boolean,
        icProvider: () -> InputConnection?,
        editorInfoProvider: () -> EditorInfo?
    ) {
        editorAttachToken++
        activeInputConnectionProvider = icProvider
        activeEditorInfoProvider = editorInfoProvider
        currentEditor = EditorClassifier.fromEditorInfo(editorInfo, globalIncognito)
        val settings = FlowLoLoPrefs.snapshot.value
        SharedHttpClients.prewarmForActiveProviders(settings)
        if (!"robolectric".equals(android.os.Build.FINGERPRINT, ignoreCase = true)) {
            systemTts.warmUp()
        }
        val restricted = !isInAppStudioActive && currentEditor.noMicAllowed
        val prev = _uiState.value
        _uiState.value = prev.copy(
            activePanel = if (restricted && prev.activePanel == ActivePanel.LIVE_SPEECH) ActivePanel.NONE else prev.activePanel,
            isPasswordRestricted = restricted,
            isIncognito = !isInAppStudioActive && currentEditor.isIncognito,
            needsMicPermission = !audioCapture.hasMicPermission(),
            activeSttLabel = resolveEffectiveSpeechProvider(settings).shortLabel,
            activeLlmLabel = resolveEffectiveLlmProvider(settings).label,
            inlineSearchCapturing = if (restricted) false else prev.inlineSearchCapturing
        )
    }

    fun setStudioSessionActive(active: Boolean) {
        isInAppStudioActive = active
        _uiState.value = _uiState.value.copy(
            isPasswordRestricted = if (active) false else currentEditor.noMicAllowed,
            isIncognito = if (active) false else currentEditor.isIncognito,
            errorBanner = if (active) null else _uiState.value.errorBanner,
            statusBanner = if (active) null else _uiState.value.statusBanner
        )
    }

    fun setCustomCommitCallback(handler: ((String) -> Unit)?) {
        customCommitHandler = handler
    }

    private fun syncBridgePanel() {
        val s = _uiState.value
        val emojiCapture = s.activePanel == ActivePanel.MEDIA &&
            s.emojiSearchVisible &&
            s.inlineSearchCapturing &&
            s.inlineSearchTarget == InlineSearchTarget.EMOJI_GIF
        FlowLoLoImeBridge.applyRuntimePanelState(s.activePanel, emojiCapture)
    }

    fun isIdleCompactTopBarOnly(): Boolean {
        val s = _uiState.value
        return s.activePanel == ActivePanel.NONE &&
            !s.quickSettingsExpanded &&
            !s.drawPadVisible &&
            !s.emojiSearchVisible &&
            !_searchUiState.value.visible &&
            s.pendingDraft == null &&
            s.errorBanner.isNullOrBlank() &&
            s.statusBanner.isNullOrBlank() &&
            !s.isPasswordRestricted &&
            !s.isIncognito &&
            s.phase != DictationUiPhase.LISTENING &&
            s.phase != DictationUiPhase.PROCESSING
    }

    /**
     * Single atomic state transition for mutually exclusive panels.
     * Opening MEDIA, CLIPBOARD, LIVE_SPEECH, or QUICK_VOICE closes all other overlays in the same frame.
     */
    fun switchActivePanel(
        panel: ActivePanel,
        keepInlineSearchQuery: Boolean = false,
        emojiSearchVisible: Boolean = false,
        captureEmojiSearch: Boolean = false
    ) {
        val prev = _uiState.value
        if (panel != ActivePanel.NONE) {
            _searchUiState.value = InKeyboardSearchState(visible = false)
        }
        val nextQuery = if (keepInlineSearchQuery || (panel == ActivePanel.MEDIA && emojiSearchVisible)) {
            prev.inlineSearchQuery
        } else if (panel == ActivePanel.NONE && _searchUiState.value.visible) {
            prev.inlineSearchQuery
        } else {
            ""
        }
        val nextEmojiSearch = panel == ActivePanel.MEDIA && emojiSearchVisible
        val nextCapturing = nextEmojiSearch && captureEmojiSearch && !currentEditor.noMicAllowed
        val nextTarget = if (nextCapturing) InlineSearchTarget.EMOJI_GIF else InlineSearchTarget.NONE

        if (panel == ActivePanel.QUICK_VOICE) {
            FlowLoLoImeBridge.closeNativeSecondaryPanelsIfNeeded()
        }

        _uiState.value = prev.copy(
            activePanel = panel,
            quickSettingsExpanded = panel == ActivePanel.QUICK_VOICE,
            drawPadVisible = false,
            emojiSearchVisible = nextEmojiSearch,
            inlineSearchCapturing = nextCapturing,
            inlineSearchTarget = nextTarget,
            inlineSearchQuery = nextQuery
        )
        syncBridgePanel()
    }

    /**
     * Entry point called from KeyboardSwitcher when a native view switch (Emoji/Clipboard/Alpha)
     * is already driving native view visibility. Avoids calling back into KeyboardSwitcher recursively.
     */
    internal fun applyNativePanelSelection(panel: ActivePanel, keepInlineSearchQuery: Boolean = false) {
        val prev = _uiState.value
        val preservingEmojiSearch = panel == ActivePanel.NONE &&
            prev.activePanel == ActivePanel.MEDIA &&
            prev.emojiSearchVisible &&
            prev.inlineSearchCapturing &&
            prev.inlineSearchTarget == InlineSearchTarget.EMOJI_GIF
        if (preservingEmojiSearch) {
            FlowLoLoImeBridge.activePanel.value = ActivePanel.MEDIA
            FlowLoLoImeBridge.isEmojiPanelOpen.value = false
            FlowLoLoImeBridge.isClipboardPanelOpen.value = false
            return
        }
        if (panel == ActivePanel.MEDIA || panel == ActivePanel.CLIPBOARD) {
            _searchUiState.value = InKeyboardSearchState(visible = false)
        }
        val nextEmojiSearch = if (panel == ActivePanel.MEDIA) prev.emojiSearchVisible && keepInlineSearchQuery else false
        val nextCapturing = if (panel == ActivePanel.MEDIA) false else if (panel == ActivePanel.NONE && _searchUiState.value.visible) prev.inlineSearchCapturing else false
        val nextTarget = when {
            nextCapturing && _searchUiState.value.visible -> InlineSearchTarget.WEB_AI
            else -> InlineSearchTarget.NONE
        }
        val nextQuery = when {
            keepInlineSearchQuery && panel == ActivePanel.MEDIA -> prev.inlineSearchQuery
            panel == ActivePanel.NONE && _searchUiState.value.visible -> prev.inlineSearchQuery
            else -> ""
        }
        val keepVoice = if (panel == ActivePanel.CLIPBOARD || panel == ActivePanel.MEDIA) {
            prev.phase == DictationUiPhase.LISTENING || prev.phase == DictationUiPhase.PROCESSING || prev.keepKeyboardDuringVoice
        } else {
            prev.keepKeyboardDuringVoice
        }
        _uiState.value = prev.copy(
            activePanel = panel,
            keepKeyboardDuringVoice = keepVoice,
            quickSettingsExpanded = false,
            drawPadVisible = if (panel == ActivePanel.NONE) prev.drawPadVisible else false,
            emojiSearchVisible = nextEmojiSearch,
            inlineSearchCapturing = nextCapturing,
            inlineSearchTarget = nextTarget,
            inlineSearchQuery = nextQuery
        )
        FlowLoLoImeBridge.activePanel.value = panel
        FlowLoLoImeBridge.isEmojiPanelOpen.value = panel == ActivePanel.MEDIA && !nextCapturing
        FlowLoLoImeBridge.isClipboardPanelOpen.value = panel == ActivePanel.CLIPBOARD
    }

    fun switchToKeyboardDuringVoice() {
        val prev = _uiState.value
        val activeVoice = prev.phase == DictationUiPhase.LISTENING || prev.phase == DictationUiPhase.PROCESSING
        _uiState.value = prev.copy(
            activePanel = ActivePanel.NONE,
            keepKeyboardDuringVoice = activeVoice,
            quickSettingsExpanded = false,
            drawPadVisible = false,
            emojiSearchVisible = false,
            inlineSearchCapturing = false,
            inlineSearchTarget = InlineSearchTarget.NONE
        )
        _searchUiState.value = InKeyboardSearchState(visible = false)
        syncBridgePanel()
    }

    fun expandEmojiSearchToFullPanel() {
        switchActivePanel(
            panel = ActivePanel.MEDIA,
            keepInlineSearchQuery = true,
            emojiSearchVisible = false,
            captureEmojiSearch = false
        )
    }

    fun toggleQuickSettings() {
        val opening = !(_uiState.value.quickSettingsExpanded && _uiState.value.activePanel == ActivePanel.QUICK_VOICE)
        if (opening) {
            _searchUiState.value = InKeyboardSearchState(visible = false)
            switchActivePanel(ActivePanel.QUICK_VOICE)
        } else {
            closeQuickSettings()
        }
    }

    fun closeQuickSettings() {
        val prev = _uiState.value
        if (!prev.quickSettingsExpanded && prev.activePanel != ActivePanel.QUICK_VOICE) return
        _uiState.value = prev.copy(
            activePanel = if (prev.activePanel == ActivePanel.QUICK_VOICE) ActivePanel.NONE else prev.activePanel,
            quickSettingsExpanded = false
        )
        syncBridgePanel()
    }

    fun toggleDrawPad() {
        val next = !_uiState.value.drawPadVisible
        if (next) {
            _searchUiState.value = InKeyboardSearchState(visible = false)
            FlowLoLoImeBridge.closeNativeSecondaryPanelsIfNeeded()
            _uiState.value = _uiState.value.copy(
                activePanel = ActivePanel.NONE,
                drawPadVisible = true,
                quickSettingsExpanded = false,
                emojiSearchVisible = false,
                inlineSearchCapturing = false,
                inlineSearchTarget = InlineSearchTarget.NONE
            )
            syncBridgePanel()
        } else {
            closeDrawPad()
        }
    }

    fun closeDrawPad() {
        _uiState.value = _uiState.value.copy(drawPadVisible = false)
        syncBridgePanel()
    }

    fun deleteInAppCharOrSelection() {
        val ic = activeInputConnectionProvider?.invoke() ?: return
        val selected = runCatching { ic.getSelectedText(0) }.getOrNull()
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            SafeInputConnection.deleteOneGraphemeBeforeCursor(ic)
        }
    }

    fun dispatchEnterOrAction() {
        val ic = activeInputConnectionProvider?.invoke() ?: return
        val ei = activeEditorInfoProvider?.invoke()
        ic.finishComposingText()
        if (ei != null) {
            val action = ei.imeOptions and EditorInfo.IME_MASK_ACTION
            val isMultiLine = (ei.inputType and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0 &&
                (ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0
            val isExplicitAction = action == EditorInfo.IME_ACTION_SEARCH ||
                action == EditorInfo.IME_ACTION_SEND ||
                action == EditorInfo.IME_ACTION_GO ||
                action == EditorInfo.IME_ACTION_DONE
            if (!isMultiLine && isExplicitAction) {
                if (ic.performEditorAction(action)) return
            }
        }
        ic.commitText("\n", 1)
    }

    /**
     * Contract for KeyboardActionListenerImpl & PointerTracker (Fix 7):
     * True whenever inline Emoji/GIF or Web/AI search is actively capturing QWERTY input.
     */
    fun isCapturingInlineSearch(): Boolean {
        val state = _uiState.value
        return state.inlineSearchCapturing &&
            (_searchUiState.value.visible || state.emojiSearchVisible || FlowLoLoImeBridge.isEmojiPanelOpen.value)
    }

    /**
     * Contract for KeyboardActionListenerImpl.onTextInput (Fix 7):
     * Captures multi-character / emoji / pasted text internally so ZERO keystrokes leak to host apps.
     */
    fun handleInlineSearchText(text: String): Boolean {
        if (!isCapturingInlineSearch()) return false
        if (text.isEmpty()) return true
        val normalized = text.replace("\r", "")
        if (normalized == "\n") {
            val target = if (_searchUiState.value.visible) InlineSearchTarget.WEB_AI else InlineSearchTarget.EMOJI_GIF
            if (target == InlineSearchTarget.WEB_AI) {
                askAiInKeyboard(_uiState.value.inlineSearchQuery)
            } else {
                setInlineSearchCapturing(false, InlineSearchTarget.EMOJI_GIF)
            }
            return true
        }
        val clean = normalized.replace("\n", " ")
        updateInlineSearchQuery(_uiState.value.inlineSearchQuery + clean)
        return true
    }

    fun setInlineSearchCapturing(active: Boolean, target: InlineSearchTarget) {
        val prev = _uiState.value
        val canCapture = active && !currentEditor.noMicAllowed
        val isEmojiTarget = target == InlineSearchTarget.EMOJI_GIF
        if (canCapture && isEmojiTarget) {
            _searchUiState.value = InKeyboardSearchState(visible = false)
            _uiState.value = prev.copy(
                activePanel = ActivePanel.MEDIA,
                quickSettingsExpanded = false,
                drawPadVisible = false,
                emojiSearchVisible = true,
                inlineSearchCapturing = true,
                inlineSearchTarget = InlineSearchTarget.EMOJI_GIF
            )
        } else if (canCapture && target == InlineSearchTarget.WEB_AI) {
            _uiState.value = prev.copy(
                activePanel = ActivePanel.NONE,
                quickSettingsExpanded = false,
                drawPadVisible = false,
                emojiSearchVisible = false,
                inlineSearchCapturing = true,
                inlineSearchTarget = InlineSearchTarget.WEB_AI
            )
        } else {
            val nextTarget = if (prev.inlineSearchTarget == target) InlineSearchTarget.NONE else prev.inlineSearchTarget
            _uiState.value = prev.copy(
                inlineSearchCapturing = false,
                inlineSearchTarget = nextTarget
            )
        }
        syncBridgePanel()
    }

    fun updateInlineSearchQuery(query: String) {
        val clean = query.take(120)
        _uiState.value = _uiState.value.copy(inlineSearchQuery = clean)
        if (_searchUiState.value.visible) {
            _searchUiState.value = _searchUiState.value.copy(seedQuery = clean)
        }
    }

    fun backspaceInlineSearch() {
        val current = _uiState.value.inlineSearchQuery
        if (current.isNotEmpty()) {
            val next = current.dropLast(1)
            updateInlineSearchQuery(next)
        }
    }

    private fun deleteWordInlineSearch() {
        val current = _uiState.value.inlineSearchQuery
        if (current.isEmpty()) return
        val trimmedEnd = current.trimEnd()
        val lastSpace = trimmedEnd.lastIndexOf(' ')
        val next = if (lastSpace >= 0) trimmedEnd.substring(0, lastSpace + 1) else ""
        updateInlineSearchQuery(next)
    }

    fun pasteIntoInlineSearch() {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        val text = runCatching {
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(appContext)?.toString()
        }.getOrNull().orEmpty().trim()
        if (text.isNotEmpty()) {
            updateInlineSearchQuery(text.take(100))
        }
    }

    fun handleInlineSearchKey(primaryCode: Int): Boolean {
        val state = _uiState.value
        if (!isCapturingInlineSearch()) return false
        val activeTarget = when {
            _searchUiState.value.visible -> InlineSearchTarget.WEB_AI
            state.emojiSearchVisible || FlowLoLoImeBridge.isEmojiPanelOpen.value -> InlineSearchTarget.EMOJI_GIF
            else -> return false
        }

        when (primaryCode) {
            KeyCode.EMOJI,
            KeyCode.CLIPBOARD,
            KeyCode.ALPHA,
            KeyCode.SYMBOL,
            KeyCode.NUMPAD,
            KeyCode.SHIFT,
            KeyCode.CAPS_LOCK,
            KeyCode.VOICE_INPUT,
            KeyCode.SETTINGS,
            KeyCode.LANGUAGE_SWITCH,
            KeyCode.SYSTEM_INPUT_METHOD_PICKER,
            KeyCode.EMOJI_SEARCH,
            KeyCode.DPAD,
            KeyCode.TOGGLE_FLOATING_WINDOW,
            KeyCode.TOGGLE_ONE_HANDED_MODE,
            KeyCode.SWITCH_ONE_HANDED_MODE -> return false

            KeyCode.IME_HIDE_UI -> {
                setInlineSearchCapturing(false, activeTarget)
                return false
            }

            KeyCode.INLINE_EMOJI_SEARCH_DONE -> {
                setInlineSearchCapturing(false, InlineSearchTarget.EMOJI_GIF)
                return true
            }

            KeyCode.DELETE -> {
                backspaceInlineSearch()
                return true
            }

            KeyCode.DELETE_WORD -> {
                deleteWordInlineSearch()
                return true
            }

            KeyCode.CLIPBOARD_PASTE -> {
                pasteIntoInlineSearch()
                return true
            }

            Constants.CODE_ENTER,
            KeyCode.SHIFT_ENTER -> {
                if (activeTarget == InlineSearchTarget.WEB_AI) {
                    askAiInKeyboard(state.inlineSearchQuery)
                } else {
                    setInlineSearchCapturing(false, InlineSearchTarget.EMOJI_GIF)
                }
                return true
            }

            KeyCode.TAB -> return true

            Constants.CODE_SPACE -> {
                updateInlineSearchQuery(state.inlineSearchQuery + " ")
                return true
            }
        }
        if (primaryCode >= 32) {
            val str = runCatching { String(Character.toChars(primaryCode)) }.getOrNull().orEmpty()
            if (str.isNotEmpty()) {
                updateInlineSearchQuery(state.inlineSearchQuery + str)
                return true
            }
        }
        // Consume any other key code during inline search so cursor/host input never leaks
        return true
    }

    fun toggleEmojiSearch() {
        val next = !(_uiState.value.emojiSearchVisible && _uiState.value.activePanel == ActivePanel.MEDIA)
        if (next) {
            _searchUiState.value = InKeyboardSearchState(visible = false)
            _uiState.value = _uiState.value.copy(
                activePanel = ActivePanel.MEDIA,
                emojiSearchVisible = true,
                drawPadVisible = false,
                quickSettingsExpanded = false,
                inlineSearchTarget = InlineSearchTarget.EMOJI_GIF,
                inlineSearchQuery = "",
                inlineSearchCapturing = !currentEditor.noMicAllowed
            )
            syncBridgePanel()
        } else {
            switchActivePanel(ActivePanel.NONE)
        }
    }

    fun hideEmojiSearch() {
        _uiState.value = _uiState.value.copy(
            emojiSearchVisible = false,
            inlineSearchCapturing = false,
            inlineSearchTarget = if (_uiState.value.inlineSearchTarget == InlineSearchTarget.EMOJI_GIF) InlineSearchTarget.NONE else _uiState.value.inlineSearchTarget
        )
        syncBridgePanel()
    }

    fun clearBanners() {
        _uiState.value = _uiState.value.copy(errorBanner = null, statusBanner = null)
    }

    fun dismissDraftCard() {
        _uiState.value = _uiState.value.copy(pendingDraft = null)
    }

    fun acceptDraftCard(replaceField: Boolean) {
        val draft = _uiState.value.pendingDraft ?: return
        val ic = activeInputConnectionProvider?.invoke()
        if (customCommitHandler != null) {
            customCommitHandler?.invoke(draft.content)
        } else if (replaceField || draft.replaceSelection) {
            SafeInputConnection.replaceSelectionOrBeforeCursor(ic, draft.content, draft.content)
        } else {
            SafeInputConnection.commitDictatedText(ic, draft.content)
        }
        _uiState.value = _uiState.value.copy(pendingDraft = null, statusBanner = "Inserted draft")
    }

    fun onMicTapped() {
        if (!isInAppStudioActive && currentEditor.noMicAllowed) {
            _uiState.value = _uiState.value.copy(
                errorBanner = "Voice disabled in password / restricted fields for your security."
            )
            return
        }
        if (!audioCapture.hasMicPermission()) {
            _uiState.value = _uiState.value.copy(
                needsMicPermission = true,
                errorBanner = "Microphone permission needed — tap Grant Mic."
            )
            FlowLoLoPermissionActivity.launch(appContext)
            return
        }
        when (_uiState.value.phase) {
            DictationUiPhase.LISTENING -> stopAndProcessCapture()
            DictationUiPhase.SPEAKING -> stopSpeech()
            DictationUiPhase.PROCESSING -> cancelActiveWork()
            DictationUiPhase.IDLE, DictationUiPhase.ERROR -> startCapture()
        }
    }

    internal fun resolvePanelAfterVoiceDone(settings: FlowLoLoSettings): ActivePanel {
        val current = _uiState.value.activePanel
        if (current != ActivePanel.LIVE_SPEECH) return current
        return if (!isInAppStudioActive &&
            !currentEditor.noMicAllowed &&
            settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY
        ) {
            ActivePanel.LIVE_SPEECH
        } else {
            ActivePanel.NONE
        }
    }

    private fun finishVoiceUiState(
        settings: FlowLoLoSettings,
        phase: DictationUiPhase,
        statusBanner: String? = null,
        errorBanner: String? = null,
        pendingDraft: PendingDraftCard? = _uiState.value.pendingDraft
    ) {
        val nextPanel = resolvePanelAfterVoiceDone(settings)
        _uiState.value = _uiState.value.copy(
            phase = phase,
            activePanel = nextPanel,
            keepKeyboardDuringVoice = false,
            audioLevel = 0f,
            statusBanner = statusBanner,
            errorBanner = errorBanner,
            pendingDraft = pendingDraft
        )
        syncBridgePanel()
    }

    fun startCapture() {
        val settings = FlowLoLoPrefs.snapshot.value
        val capturedSessionId = ++sessionCounter
        activeSessionId = capturedSessionId
        pendingHiddenOriginToken = null
        liveSpeechChunks.clear()
        aheadChunkTexts.clear()
        aheadChunkCounter.set(0)
        AudioPlaybackHelper.stopAll()
        systemTts.stop()
        aheadChunkJobs.clear()
        aheadTempFiles.forEach { AudioCaptureController.deleteQuietly(it) }
        aheadTempFiles.clear()

        val effectiveSpeech = resolveEffectiveSpeechProvider(settings)
        val hasOfflineInstalled = ModelCatalog.STT_MODELS.any { ModelCatalog.isInstalled(appContext, it.id) }
        val needsOfflineButMissing = effectiveSpeech == FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER && !hasOfflineInstalled
        if (needsOfflineButMissing) {
            finishVoiceUiState(
                settings = settings,
                phase = DictationUiPhase.ERROR,
                errorBanner = if (settings.offlineOnly) {
                    "Offline-only mode: download Offline Whisper (~42 MB) in Voice tab or turn off Offline-only & add a Groq/Gemini key."
                } else {
                    "No speech engine ready yet. Add a free Groq/Gemini key in Settings or download Offline Whisper (~42 MB) in Voice tab."
                }
            )
            return
        }

        val isGeminiLive = effectiveSpeech == FlowLoLoConfig.SpeechProvider.GEMINI_LIVE &&
            !settings.offlineOnly &&
            !securePrefs.getApiKey(SecurePrefs.PROVIDER_GEMINI).isNullOrBlank()

        if (settings.handsFreeFgsMode || isGeminiLive) {
            VoiceCaptureForegroundService.showActiveMicNotificationSafely(
                appContext,
                "FlowLoLo Listening",
                "${effectiveSpeech.shortLabel} active · Tap Done when finished"
            )
        } else {
            VoiceCaptureForegroundService.dismissActiveMicNotificationSafely(appContext)
        }

        if (isGeminiLive) {
            val geminiKey = securePrefs.getApiKey(SecurePrefs.PROVIDER_GEMINI).orEmpty()
            val liveFolderCtx = if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.ASSISTANT) {
                templatesRepo.buildPromptContextForFolder(resolveEffectiveActiveFolder(settings))
            } else ""
            val liveSession = GeminiLiveSession(
                apiKey = geminiKey,
                model = settings.geminiLiveModel,
                systemPrompt = if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.ASSISTANT) {
                    buildString {
                        append("You are FlowLoLo Live Assistant. Keep answers crisp and mobile-friendly.")
                        if (liveFolderCtx.isNotBlank()) {
                            append("\n")
                            append(liveFolderCtx)
                        }
                    }
                } else "",
                transcribeOnly = settings.voiceMode != FlowLoLoConfig.VoiceEngineMode.ASSISTANT,
                languageHint = settings.speakIn.langCode,
                vocabHints = (vocabStore.state.value.boostWords + vocabStore.state.value.mappings.map { it.preferred }).distinct(),
                onTranscriptUpdate = { partial ->
                    scope.launch {
                        if (activeSessionId == capturedSessionId) {
                            _uiState.value = _uiState.value.copy(livePartialText = partial)
                        }
                    }
                },
                onAssistantReplyText = { reply ->
                    scope.launch {
                        if (activeSessionId == capturedSessionId) {
                            _uiState.value = _uiState.value.copy(
                                pendingDraft = PendingDraftCard("Gemini Live Reply", reply)
                            )
                        }
                    }
                },
                onError = { msg ->
                    scope.launch {
                        if (activeSessionId == capturedSessionId) {
                            android.util.Log.w("FlowLoLoEngine", "Gemini Live warning (WAV fallback ready): $msg")
                            _uiState.value = _uiState.value.copy(statusBanner = msg)
                        }
                    }
                }
            )
            liveSession.connect()
            activeGeminiLive = liveSession
        }

        val started = audioCapture.start(
            onLevel = { lvl ->
                if (activeSessionId == capturedSessionId) {
                    _audioLevelFlow.value = lvl
                }
            },
            onElapsedMs = { ms ->
                if (activeSessionId == capturedSessionId) {
                    val sec = (ms / 1000L).toInt()
                    if (_elapsedSecondsFlow.value != sec) {
                        _elapsedSecondsFlow.value = sec
                    }
                }
            },
            onHardwareMuteWarning = {
                if (activeSessionId == capturedSessionId) {
                    _uiState.value = _uiState.value.copy(
                        hardwareMuteDetected = true,
                        errorBanner = "Hardware mic mute or Android quick-tile mic block active."
                    )
                }
            },
            onAheadChunkWav = if (!isGeminiLive) { chunkFile ->
                if (activeSessionId != capturedSessionId) {
                    AudioCaptureController.deleteQuietly(chunkFile)
                    return@start
                }
                aheadTempFiles += chunkFile
                val chunkIdx = aheadChunkCounter.getAndIncrement()
                val deferred = scope.async(Dispatchers.IO) {
                    if (activeSessionId != capturedSessionId) return@async ""
                    val router = buildRouter(settings)
                    when (val res = router.transcribe(chunkFile.absolutePath, settings.speakIn.langCode)) {
                        is EngineResult.Success -> {
                            val clean = res.value.trim()
                            if (clean.isNotEmpty() && activeSessionId == capturedSessionId) {
                                aheadChunkTexts[chunkIdx] = clean
                                val combined = (0 until aheadChunkCounter.get())
                                    .mapNotNull { aheadChunkTexts[it]?.takeIf(String::isNotBlank) }
                                    .joinToString(" ")
                                    .trim()
                                scope.launch {
                                    if (activeSessionId == capturedSessionId &&
                                        _uiState.value.phase == DictationUiPhase.LISTENING &&
                                        combined.isNotEmpty()
                                    ) {
                                        _uiState.value = _uiState.value.copy(livePartialText = combined)
                                    }
                                }
                            }
                            clean
                        }
                        else -> ""
                    }
                }
                aheadChunkJobs += deferred
            } else null,
            onLivePcmFrame = if (isGeminiLive) { pcm ->
                if (activeSessionId == capturedSessionId) {
                    activeGeminiLive?.sendPcmChunk(pcm)
                }
            } else null
        )

        if (!started) {
            VoiceCaptureForegroundService.dismissActiveMicNotificationSafely(appContext)
            activeGeminiLive?.finishAndClose()
            activeGeminiLive = null
            _audioLevelFlow.value = 0f
            _elapsedSecondsFlow.value = 0
            finishVoiceUiState(
                settings = settings,
                phase = DictationUiPhase.ERROR,
                errorBanner = "Unable to open microphone. Another app may be using it."
            )
            TypewriterAudioCues.playErrorTone(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
            return
        }

        TypewriterAudioCues.playStartChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
        _audioLevelFlow.value = 0f
        _elapsedSecondsFlow.value = 0
        val useLiveSpeechPanel = !isInAppStudioActive && !currentEditor.noMicAllowed && !_uiState.value.keepKeyboardDuringVoice
        if (useLiveSpeechPanel) {
            _searchUiState.value = InKeyboardSearchState(visible = false)
        }
        _uiState.value = _uiState.value.copy(
            phase = DictationUiPhase.LISTENING,
            activePanel = if (useLiveSpeechPanel) ActivePanel.LIVE_SPEECH else _uiState.value.activePanel,
            quickSettingsExpanded = if (useLiveSpeechPanel) false else _uiState.value.quickSettingsExpanded,
            drawPadVisible = if (useLiveSpeechPanel) false else _uiState.value.drawPadVisible,
            emojiSearchVisible = if (useLiveSpeechPanel) false else _uiState.value.emojiSearchVisible,
            inlineSearchCapturing = if (useLiveSpeechPanel) false else _uiState.value.inlineSearchCapturing,
            inlineSearchTarget = if (useLiveSpeechPanel) InlineSearchTarget.NONE else _uiState.value.inlineSearchTarget,
            audioLevel = 0f,
            elapsedMs = 0L,
            livePartialText = "",
            errorBanner = null,
            statusBanner = null,
            hardwareMuteDetected = false,
            activeSttLabel = effectiveSpeech.shortLabel
        )
        if (useLiveSpeechPanel) {
            syncBridgePanel()
        }
    }

    fun stopAndProcessCapture() {
        val settings = FlowLoLoPrefs.snapshot.value
        val capturedSessionId = activeSessionId

        activeJob?.cancel()
        activeJob = scope.launch {
            _audioLevelFlow.value = 0f
            _elapsedSecondsFlow.value = 0
            // Keep ActivePanel.LIVE_SPEECH active throughout PROCESSING so QWERTY never flashes behind "Cleaning up..."
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.PROCESSING, audioLevel = 0f)
            VoiceCaptureForegroundService.dismissActiveMicNotificationSafely(appContext)

            val liveSession = activeGeminiLive
            activeGeminiLive = null
            val outcome = audioCapture.stopAndExportWav(settings.vadSensitivity)
            val liveTranscript = liveSession?.finishAndAwaitTranscript(900L).orEmpty()
            if (activeSessionId != capturedSessionId) {
                if (outcome is CaptureStopOutcome.Recorded) {
                    AudioCaptureController.deleteQuietly(outcome.wavFile)
                    AudioCaptureController.deleteQuietly(outcome.tailWavFile)
                }
                return@launch
            }

            if (liveTranscript.isNotBlank()) {
                if (outcome is CaptureStopOutcome.Recorded) {
                    AudioCaptureController.deleteQuietly(outcome.wavFile)
                    AudioCaptureController.deleteQuietly(outcome.tailWavFile)
                }
                aheadTempFiles.forEach { AudioCaptureController.deleteQuietly(it) }
                handleCompletedRawTranscript(
                    rawTranscript = liveTranscript,
                    sttName = "Gemini Live",
                    elapsedCaptureMs = (outcome as? CaptureStopOutcome.Recorded)?.durationMs ?: 0L,
                    settings = settings
                )
                return@launch
            }

            when (outcome) {
                is CaptureStopOutcome.HardwareMuted -> {
                    TypewriterAudioCues.playErrorTone(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
                    finishVoiceUiState(
                        settings = settings,
                        phase = DictationUiPhase.ERROR,
                        errorBanner = outcome.message
                    )
                }
                is CaptureStopOutcome.TooShortOrSilent -> {
                    finishVoiceUiState(
                        settings = settings,
                        phase = DictationUiPhase.IDLE,
                        statusBanner = outcome.reason
                    )
                }
                is CaptureStopOutcome.Error -> {
                    TypewriterAudioCues.playErrorTone(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
                    finishVoiceUiState(
                        settings = settings,
                        phase = DictationUiPhase.ERROR,
                        errorBanner = outcome.message
                    )
                }
                is CaptureStopOutcome.Recorded -> {
                    try {
                        val router = buildRouter(settings)
                        val hadAhead = aheadChunkJobs.isNotEmpty()
                        val aheadParts = if (hadAhead) {
                            withContext(Dispatchers.IO) {
                                aheadChunkJobs.toList().awaitAll().filter { it.isNotBlank() }
                            }
                        } else emptyList()

                        val tailFileToTranscribe = when {
                            aheadParts.isEmpty() -> outcome.wavFile
                            else -> outcome.tailWavFile
                        }

                        val tailResult = if (tailFileToTranscribe != null) {
                            withContext(Dispatchers.IO) {
                                router.transcribe(tailFileToTranscribe.absolutePath, settings.speakIn.langCode)
                            }
                        } else {
                            EngineResult.Success("")
                        }

                        if (activeSessionId != capturedSessionId) return@launch

                        when (tailResult) {
                            is EngineResult.Success -> {
                                val tailText = tailResult.value.trim()
                                val combined = if (aheadParts.isNotEmpty()) {
                                    (aheadParts + tailText).filter { it.isNotBlank() }.joinToString(" ").trim()
                                } else {
                                    tailText
                                }
                                handleCompletedRawTranscript(
                                    rawTranscript = combined,
                                    sttName = router.stt?.name ?: settings.speechProvider.label,
                                    elapsedCaptureMs = outcome.durationMs,
                                    settings = settings
                                )
                            }
                            is EngineResult.NotConfigured -> {
                                if (aheadParts.isNotEmpty()) {
                                    handleCompletedRawTranscript(
                                        rawTranscript = aheadParts.joinToString(" ").trim(),
                                        sttName = router.stt?.name ?: settings.speechProvider.label,
                                        elapsedCaptureMs = outcome.durationMs,
                                        settings = settings
                                    )
                                } else {
                                    finishVoiceUiState(
                                        settings = settings,
                                        phase = DictationUiPhase.ERROR,
                                        errorBanner = "Add your ${settings.speechProvider.label} API key in Companion Settings or download Offline Whisper."
                                    )
                                }
                            }
                            is EngineResult.OfflineOnly -> {
                                finishVoiceUiState(
                                    settings = settings,
                                    phase = DictationUiPhase.ERROR,
                                    errorBanner = "Offline-only mode is ON. Switch to On-Device Whisper or turn off Offline-only."
                                )
                            }
                            is EngineResult.Failure -> {
                                if (aheadParts.isNotEmpty()) {
                                    handleCompletedRawTranscript(
                                        rawTranscript = aheadParts.joinToString(" ").trim(),
                                        sttName = router.stt?.name ?: settings.speechProvider.label,
                                        elapsedCaptureMs = outcome.durationMs,
                                        settings = settings
                                    )
                                } else {
                                    TypewriterAudioCues.playErrorTone(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
                                    finishVoiceUiState(
                                        settings = settings,
                                        phase = DictationUiPhase.ERROR,
                                        errorBanner = tailResult.message
                                    )
                                }
                            }
                        }
                    } finally {
                        AudioCaptureController.deleteQuietly(outcome.wavFile)
                        AudioCaptureController.deleteQuietly(outcome.tailWavFile)
                        aheadTempFiles.forEach { AudioCaptureController.deleteQuietly(it) }
                        aheadTempFiles.clear()
                        aheadChunkJobs.clear()
                        aheadChunkTexts.clear()
                        aheadChunkCounter.set(0)
                    }
                }
            }
        }
    }

    data class InKeyboardSearchState(
        val visible: Boolean = false,
        val seedQuery: String = "",
        val aiAnswer: String? = null,
        val isLoadingAi: Boolean = false,
        val aiError: String? = null
    )

    @Volatile
    private var sessionForceDirectRaw: Boolean = false

    private val _searchUiState = MutableStateFlow(InKeyboardSearchState())
    val searchUiState: StateFlow<InKeyboardSearchState> = _searchUiState.asStateFlow()

    private suspend fun handleCompletedRawTranscript(
        rawTranscript: String,
        sttName: String,
        elapsedCaptureMs: Long,
        settings: FlowLoLoSettings
    ) {
        val forceDirectRaw = sessionForceDirectRaw
        sessionForceDirectRaw = false
        if (rawTranscript.isBlank()) {
            finishVoiceUiState(
                settings = settings,
                phase = DictationUiPhase.IDLE,
                statusBanner = "No clear speech detected — speak closer to the mic."
            )
            return
        }
        val startedAt = System.currentTimeMillis()
        val ic = activeInputConnectionProvider?.invoke()
        if (forceDirectRaw) {
            val rawOut = rawTranscript.trim()
            commitOutputToFieldOrCallback(ic, rawOut)
            TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
            recordRunIfAllowed("Direct Voice", sttName, "None", rawTranscript, rawOut, elapsedCaptureMs)
            finishVoiceUiState(settings = settings, phase = DictationUiPhase.IDLE)
            return
        }
        val selected = SafeInputConnection.readSelectedText(ic)
        val vocabData = vocabStore.state.value
        val router = buildRouter(settings)
        val activeFolder = resolveEffectiveActiveFolder(settings)
        val fullFolderContext = templatesRepo.buildPromptContextForFolder(activeFolder)
        val cleanupFolderContext = if (settings.fixGrammarAsISpeak) fullFolderContext else ""
        val rkProfile = if (activeFolder == null && settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.BUSINESS_RK) {
            BusinessProfile.load(appContext)
        } else null

        var finalOut = rawTranscript
        var usedLlmName = "Local Cleanup"

        // 1) Custom / RK Template Spoken Trigger -> Never auto-send, always open PendingDraftCard for review
        val matchedPair = templatesRepo.matchSpokenTrigger(rawTranscript, activeFolder?.id)
        if (matchedPair != null) {
            val (matchedFolder, tpl) = matchedPair
            val matchedFolderContext = templatesRepo.buildPromptContextForFolder(matchedFolder)
            val filled = if (router.canUseOnline() && router.llm?.kind == EngineKind.ONLINE) {
                val prompt = buildString {
                    append("Fill the template '${tpl.title}' from folder '${matchedFolder.name}' using the speaker's notes.\n")
                    append("Base template:\n${tpl.body}\n")
                    if (matchedFolderContext.isNotBlank()) {
                        append("$matchedFolderContext\n")
                    }
                    append("CRITICAL: Never auto-send. Output ONLY the filled draft ready for user review.")
                }
                when (val res = router.complete(prompt, rawTranscript, 512)) {
                    is EngineResult.Success -> {
                        usedLlmName = router.llm?.name ?: "AI"
                        TranscriptGuards.stripReasoningBlocks(res.value).trim().ifBlank {
                            "${tpl.body}\n\nNotes: $rawTranscript"
                        }
                    }
                    else -> "${tpl.body}\n\nNotes: $rawTranscript"
                }
            } else {
                "${tpl.body}\n\nNotes: $rawTranscript"
            }
            TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
            recordRunIfAllowed("Template Draft", sttName, usedLlmName, rawTranscript, filled, System.currentTimeMillis() - startedAt)
            finishVoiceUiState(
                settings = settings,
                phase = DictationUiPhase.IDLE,
                pendingDraft = PendingDraftCard("${matchedFolder.name} · ${tpl.title}", filled, templateId = tpl.id)
            )
            return
        }

        // 2) Voice Edit of Selected Text (NoType feature!)
        if (!selected.isNullOrBlank()) {
            val prompt = PromptCatalog.voiceEditPrompt(
                selectedText = selected,
                instruction = rawTranscript,
                extraFolderContext = cleanupFolderContext.takeIf { it.isNotBlank() }
            )
            val edited = if (router.canUseOnline() && router.llm?.kind == EngineKind.ONLINE) {
                when (val res = router.complete(prompt, rawTranscript, 512)) {
                    is EngineResult.Success -> {
                        usedLlmName = router.llm?.name ?: "AI"
                        TranscriptGuards.guardLlmCleanup(selected, res.value, settings.removeFillers, vocabData.mappings)
                    }
                    else -> selected
                }
            } else selected

            SafeInputConnection.replaceSelectionOrBeforeCursor(ic, selected, edited)
            TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
            recordRunIfAllowed("Voice Edit", sttName, usedLlmName, rawTranscript, edited, elapsedCaptureMs)
            finishVoiceUiState(
                settings = settings,
                phase = DictationUiPhase.IDLE,
                statusBanner = "Selection updated"
            )
            return
        }

        // 3) Assistant Mode -> Non-auto-sending Draft Preview Card!
        if (settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.ASSISTANT) {
            val ctxSnippet = SafeInputConnection.readContextSnippet(ic, activeEditorInfoProvider?.invoke())
            val prompt = PromptCatalog.assistantPrompt(
                appContextHint = currentEditor.appContextHint,
                contextSnippet = ctxSnippet,
                businessProfile = rkProfile,
                extraFolderContext = fullFolderContext.takeIf { it.isNotBlank() }
            )
            val reply = when (val res = router.complete(prompt, rawTranscript, 512)) {
                is EngineResult.Success -> {
                    usedLlmName = router.llm?.name ?: "AI"
                    res.value
                }
                is EngineResult.Failure -> res.message
                EngineResult.NotConfigured -> "Add Groq, OpenRouter Free, or Gemini key in Settings for Assistant mode."
                EngineResult.OfflineOnly -> "Assistant requires an online LLM key or turning off Offline-Only mode."
            }
            TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
            recordRunIfAllowed("Assistant", sttName, usedLlmName, rawTranscript, reply, System.currentTimeMillis() - startedAt)
            finishVoiceUiState(
                settings = settings,
                phase = DictationUiPhase.IDLE,
                pendingDraft = PendingDraftCard("FlowLoLo Assistant Draft", reply)
            )
            if (settings.readRepliesAloud) speakText(reply)
            return
        }

        // 4) Standard Voice Typing + Rambler Natural / Tone / Script Cleanup
        // Exact pill (fixGrammarAsISpeak = false) preserves exact spoken words unless user also chose a script transform.
        val needsScriptConversion = settings.writeAs != FlowLoLoConfig.WriteAs.EXACTLY_AS_SPOKEN
        val needsLlmCleanup = settings.fixGrammarAsISpeak || needsScriptConversion

        if (needsLlmCleanup && router.canUseOnline() && router.llm?.kind == EngineKind.ONLINE) {
            val sysPrompt = PromptCatalog.cleanupSystemPrompt(
                style = settings.voiceStyle,
                writeAs = settings.writeAs,
                speakIn = settings.speakIn,
                appContextHint = currentEditor.appContextHint,
                vocabHints = PersonalVocabularyEngine.formatPromptHints(vocabData),
                businessProfile = rkProfile,
                fixGrammar = settings.fixGrammarAsISpeak,
                extraFolderContext = cleanupFolderContext.takeIf { it.isNotBlank() }
            )
            when (val res = router.complete(sysPrompt, rawTranscript, 512)) {
                is EngineResult.Success -> {
                    usedLlmName = router.llm?.name ?: "AI"
                    finalOut = TranscriptGuards.guardLlmCleanup(
                        rawTranscript = rawTranscript,
                        llmCandidate = res.value,
                        removeFillers = settings.removeFillers && settings.fixGrammarAsISpeak,
                        vocabMappings = vocabData.mappings
                    )
                }
                else -> {
                    finalOut = applyDeterministicTransform(rawTranscript, settings, vocabData)
                }
            }
        } else {
            finalOut = applyDeterministicTransform(rawTranscript, settings, vocabData)
        }

        if (settings.writeAs == FlowLoLoConfig.WriteAs.HINGLISH_ROMAN ||
            settings.voiceStyle == FlowLoLoConfig.VoiceStyle.HINDI_ROMAN
        ) {
            finalOut = TranscriptGuards.devanagariToRoman(finalOut)
        }

        commitOutputToFieldOrCallback(ic, finalOut)
        TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
        recordRunIfAllowed(
            mode = settings.voiceMode.label,
            stt = sttName,
            llm = usedLlmName,
            spoken = rawTranscript,
            finalOut = finalOut,
            latency = elapsedCaptureMs + (System.currentTimeMillis() - startedAt)
        )
        finishVoiceUiState(settings = settings, phase = DictationUiPhase.IDLE)
    }

    private fun applyDeterministicTransform(
        raw: String,
        settings: FlowLoLoSettings,
        vocabData: PersonalVocabularyData
    ): String {
        var text = if (!settings.fixGrammarAsISpeak) {
            // Exact mode: keep exact phrasing + apply only personal dictionary exact spellings
            PersonalVocabularyEngine.applyMappings(TranscriptGuards.stripReasoningBlocks(raw).trim(), vocabData.mappings)
        } else {
            var cleaned = TranscriptGuards.cleanDeterministically(raw, settings.removeFillers, vocabData.mappings)
            if (settings.voiceStyle == FlowLoLoConfig.VoiceStyle.FORMAL &&
                cleaned.isNotBlank() &&
                cleaned.last().isLetterOrDigit()
            ) {
                cleaned = "$cleaned."
            }
            cleaned
        }
        if (settings.writeAs == FlowLoLoConfig.WriteAs.HINGLISH_ROMAN ||
            settings.voiceStyle == FlowLoLoConfig.VoiceStyle.HINDI_ROMAN
        ) {
            text = TranscriptGuards.devanagariToRoman(text)
        }
        return text
    }

    private fun commitOutputToFieldOrCallback(ic: InputConnection?, output: String) {
        val originToken = pendingHiddenOriginToken
        pendingHiddenOriginToken = null
        var sanitized = output
        if (!isInAppStudioActive && currentEditor.isNumericOrPhoneField) {
            sanitized = sanitized.replace(Regex("[^0-9+*#., -]"), "").trim()
            if (sanitized.isBlank()) {
                _uiState.value = _uiState.value.copy(
                    statusBanner = "Numeric / OTP field accepts numbers only"
                )
                return
            }
        }
        if (sanitized.isBlank()) return
        if (customCommitHandler != null) {
            customCommitHandler?.invoke(sanitized)
            return
        }
        val focusMovedAfterHide = originToken != null && originToken != editorAttachToken
        if (focusMovedAfterHide) {
            _uiState.value = _uiState.value.copy(
                pendingDraft = PendingDraftCard("Saved Voice Draft", sanitized),
                statusBanner = "Focus moved — tap Insert to paste"
            )
            return
        }
        val beforeSnapshot = runCatching { ic?.getTextBeforeCursor(40, 0)?.toString().orEmpty() }.getOrDefault("")
        val committed = SafeInputConnection.commitDictatedTextWithResult(ic, sanitized)
        if (!committed) {
            _uiState.value = _uiState.value.copy(
                pendingDraft = PendingDraftCard("Saved Voice Draft", sanitized),
                statusBanner = "Field closed — tap Insert when ready"
            )
            return
        }
        if (!currentEditor.isIncognito && !currentEditor.isPasswordOrRestricted) {
            lastDictationText = sanitized
            lastDictationAtMs = System.currentTimeMillis()
            lastDictationBaseBefore = beforeSnapshot
            lastDictationSelectionStart = -1
        }
    }

    fun onAiFixTapped() {
        val settings = FlowLoLoPrefs.snapshot.value
        if (!isInAppStudioActive && currentEditor.noMicAllowed) return
        val ic = activeInputConnectionProvider?.invoke()
        val selected = SafeInputConnection.readSelectedText(ic)
        val target = selected ?: runCatching {
            ic?.getTextBeforeCursor(320, 0)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()

        if (target.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(statusBanner = "Type or select text first for AI Fix")
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.PROCESSING, errorBanner = null)
            val activeFolder = resolveEffectiveActiveFolder(settings)
            val folderContext = templatesRepo.buildPromptContextForFolder(activeFolder)
            val router = buildRouter(settings)
            val llm = router.llm
            val fixed = if (llm != null && (llm.kind == EngineKind.ONLINE || router.fallbackLlm != null || router.canUseOnline())) {
                val res = withContext(Dispatchers.IO) {
                    if (folderContext.isNotBlank()) {
                        router.complete(
                            systemPrompt = PromptCatalog.fixGrammarPrompt(settings.voiceStyle, folderContext),
                            userText = target,
                            maxTokens = 512
                        )
                    } else {
                        router.fixGrammar(target, settings.voiceStyle)
                    }
                }
                when (res) {
                    is EngineResult.Success -> TranscriptGuards.guardLlmCleanup(
                        target, res.value, settings.removeFillers, vocabStore.state.value.mappings
                    )
                    is EngineResult.Failure -> {
                        _uiState.value = _uiState.value.copy(phase = DictationUiPhase.ERROR, errorBanner = res.message)
                        return@launch
                    }
                    EngineResult.NotConfigured -> {
                        _uiState.value = _uiState.value.copy(
                            phase = DictationUiPhase.ERROR,
                            errorBanner = "Add Groq, OpenRouter Free, Gemini, or Custom Text API key for AI Fix."
                        )
                        return@launch
                    }
                    EngineResult.OfflineOnly -> {
                        _uiState.value = _uiState.value.copy(
                            phase = DictationUiPhase.ERROR,
                            errorBanner = "Offline-only mode enabled — turn off for online AI Fix."
                        )
                        return@launch
                    }
                }
            } else {
                TranscriptGuards.cleanDeterministically(target, settings.removeFillers, vocabStore.state.value.mappings)
            }
            SafeInputConnection.replaceSelectionOrBeforeCursor(ic, target, fixed)
            TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE, statusBanner = "AI polished text")
        }
    }

    fun onTranslateTapped() {
        val settings = FlowLoLoPrefs.snapshot.value
        if (!isInAppStudioActive && currentEditor.noMicAllowed) return
        val ic = activeInputConnectionProvider?.invoke()
        val selected = SafeInputConnection.readSelectedText(ic)
        val target = selected ?: runCatching {
            ic?.getTextBeforeCursor(320, 0)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()

        if (target.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(statusBanner = "Type or select text first to translate")
            return
        }

        val hasDevanagari = target.any { it in '\u0900'..'\u097F' }
        val destination = when {
            settings.writeAs == FlowLoLoConfig.WriteAs.HINGLISH_ROMAN -> "Hinglish (clean Roman Hindi)"
            hasDevanagari -> "natural English"
            else -> "Hindi (Devanagari)"
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.PROCESSING, errorBanner = null)
            val activeFolder = resolveEffectiveActiveFolder(settings)
            val folderContext = templatesRepo.buildPromptContextForFolder(activeFolder)
            val router = buildRouter(settings)
            val llm = router.llm
            val canTranslate = (llm != null && (llm.kind == EngineKind.ONLINE || !router.offlineOnly)) ||
                (router.fallbackLlm?.kind == EngineKind.ONLINE && router.canUseOnline())
            if (!canTranslate) {
                // Offline smart script transliteration fallback if Devanagari -> Roman requested
                if (hasDevanagari && destination.contains("Hinglish")) {
                    val roman = TranscriptGuards.devanagariToRoman(target)
                    SafeInputConnection.replaceSelectionOrBeforeCursor(ic, target, roman)
                    _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE)
                } else {
                    _uiState.value = _uiState.value.copy(
                        phase = DictationUiPhase.ERROR,
                        errorBanner = "Configure Groq, OpenRouter Free, Gemini, or Custom Text API for instant translation."
                    )
                }
                return@launch
            }
            val res = withContext(Dispatchers.IO) {
                if (folderContext.isNotBlank()) {
                    router.complete(
                        systemPrompt = PromptCatalog.translatePrompt(destination, folderContext),
                        userText = target,
                        maxTokens = 512
                    )
                } else {
                    router.translate(target, destination)
                }
            }
            when (res) {
                is EngineResult.Success -> {
                    val clean = TranscriptGuards.stripReasoningBlocks(res.value).trim()
                    if (clean.isNotEmpty()) {
                        SafeInputConnection.replaceSelectionOrBeforeCursor(ic, target, clean)
                    }
                    TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
                    _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE, statusBanner = "Translated -> $destination")
                }
                is EngineResult.Failure -> _uiState.value = _uiState.value.copy(phase = DictationUiPhase.ERROR, errorBanner = res.message)
                EngineResult.NotConfigured -> _uiState.value = _uiState.value.copy(
                    phase = DictationUiPhase.ERROR,
                    errorBanner = "Add free Groq / OpenRouter / Gemini key for Translate."
                )
                EngineResult.OfflineOnly -> _uiState.value = _uiState.value.copy(
                    phase = DictationUiPhase.ERROR,
                    errorBanner = "Turn off Offline-Only mode to translate."
                )
            }
        }
    }

    fun onTtsTapped() {
        if (_uiState.value.phase == DictationUiPhase.SPEAKING) {
            stopSpeech()
            return
        }
        val ic = activeInputConnectionProvider?.invoke()
        val selected = SafeInputConnection.readSelectedText(ic)
        val text = selected ?: runCatching {
            ic?.getTextBeforeCursor(600, 0)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()

        if (text.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(statusBanner = "Nothing to read aloud yet")
            return
        }
        speakText(text)
    }

    fun speakText(text: String) {
        val settings = FlowLoLoPrefs.snapshot.value
        val router = buildRouter(settings)
        activeJob?.cancel()
        activeJob = scope.launch {
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.SPEAKING, errorBanner = null)
            val lang = if (text.any { it in '\u0900'..'\u097F' }) "hi" else "en"
            when (val res = router.speak(text, lang)) {
                is EngineResult.Success -> _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE)
                is EngineResult.Failure -> _uiState.value = _uiState.value.copy(
                    phase = DictationUiPhase.ERROR,
                    errorBanner = res.message
                )
                EngineResult.NotConfigured -> _uiState.value = _uiState.value.copy(
                    phase = DictationUiPhase.ERROR,
                    errorBanner = "Selected TTS provider needs setup or an offline voice download."
                )
                EngineResult.OfflineOnly -> _uiState.value = _uiState.value.copy(
                    phase = DictationUiPhase.ERROR,
                    errorBanner = "Offline-Only mode blocks cloud TTS — pick Offline Piper or System TTS."
                )
            }
        }
    }

    fun stopSpeech() {
        AudioPlaybackHelper.stopAll()
        systemTts.stop()
        offlinePiperTts.stop()
        if (_uiState.value.phase == DictationUiPhase.SPEAKING) {
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE)
        }
    }

    fun onAiMicTapped() {
        val phase = _uiState.value.phase
        if (phase != DictationUiPhase.LISTENING && phase != DictationUiPhase.PROCESSING) {
            sessionForceDirectRaw = false
        }
        runCatching { onMicTapped() }.onFailure { err ->
            sessionForceDirectRaw = false
            _uiState.value = _uiState.value.copy(
                phase = DictationUiPhase.ERROR,
                errorBanner = err.message ?: "Voice input unavailable"
            )
        }
    }

    fun onNormalMicTapped() {
        if (!isInAppStudioActive && currentEditor.noMicAllowed) {
            _uiState.value = _uiState.value.copy(
                errorBanner = "Voice disabled in password / restricted fields for your security."
            )
            return
        }
        if (!audioCapture.hasMicPermission()) {
            _uiState.value = _uiState.value.copy(
                needsMicPermission = true,
                errorBanner = "Microphone permission needed — tap Grant Mic."
            )
            FlowLoLoPermissionActivity.launch(appContext)
            return
        }
        when (_uiState.value.phase) {
            DictationUiPhase.LISTENING -> stopAndProcessCapture()
            DictationUiPhase.SPEAKING -> stopSpeech()
            DictationUiPhase.PROCESSING -> cancelActiveWork()
            DictationUiPhase.IDLE, DictationUiPhase.ERROR -> {
                sessionForceDirectRaw = false
                startCapture()
            }
        }
    }

    fun toggleWebSearch() {
        val nextOpen = !_searchUiState.value.visible
        if (!nextOpen) {
            closeWebSearch()
            return
        }
        FlowLoLoImeBridge.closeNativeSecondaryPanelsIfNeeded()
        val ic = activeInputConnectionProvider?.invoke()
        val seed = (SafeInputConnection.readSelectedText(ic)
            ?: runCatching { ic?.getTextBeforeCursor(80, 0)?.toString() }.getOrNull())
            ?.lineSequence()?.lastOrNull()?.trim()?.take(80).orEmpty()
        _searchUiState.value = InKeyboardSearchState(visible = true, seedQuery = seed)
        _uiState.value = _uiState.value.copy(
            activePanel = ActivePanel.NONE,
            quickSettingsExpanded = false,
            emojiSearchVisible = false,
            drawPadVisible = false,
            inlineSearchTarget = InlineSearchTarget.WEB_AI,
            inlineSearchQuery = seed,
            inlineSearchCapturing = !currentEditor.noMicAllowed
        )
        syncBridgePanel()
    }

    fun closeWebSearch() {
        _searchUiState.value = InKeyboardSearchState(visible = false)
        _uiState.value = _uiState.value.copy(
            inlineSearchCapturing = false,
            inlineSearchTarget = InlineSearchTarget.NONE
        )
        syncBridgePanel()
    }

    fun insertSearchText(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        commitOutputToFieldOrCallback(activeInputConnectionProvider?.invoke(), clean)
    }

    fun askAiInKeyboard(query: String) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            _searchUiState.value = _searchUiState.value.copy(aiError = "Type a question or phrase first.")
            return
        }
        val settings = FlowLoLoPrefs.snapshot.value
        val activeFolder = resolveEffectiveActiveFolder(settings)
        val folderContext = templatesRepo.buildPromptContextForFolder(activeFolder)
        _searchUiState.value = _searchUiState.value.copy(
            seedQuery = cleanQuery,
            isLoadingAi = true,
            aiError = null,
            aiAnswer = null
        )
        scope.launch {
            val router = buildRouter(settings)
            val prompt = PromptCatalog.askAiPrompt(folderContext.takeIf { it.isNotBlank() })
            when (val res = withContext(Dispatchers.IO) { router.complete(prompt, cleanQuery, 280) }) {
                is EngineResult.Success -> {
                    val clean = TranscriptGuards.stripReasoningBlocks(res.value).trim()
                    _searchUiState.value = _searchUiState.value.copy(
                        isLoadingAi = false,
                        aiAnswer = clean,
                        aiError = null
                    )
                    if (settings.readRepliesAloud && clean.isNotBlank()) {
                        speakText(clean)
                    }
                }
                is EngineResult.Failure -> {
                    _searchUiState.value = _searchUiState.value.copy(
                        isLoadingAi = false,
                        aiError = res.message
                    )
                }
                EngineResult.NotConfigured -> {
                    _searchUiState.value = _searchUiState.value.copy(
                        isLoadingAi = false,
                        aiError = "Add Groq, OpenRouter Free, or Gemini key in App Settings — or tap Google / Bing below."
                    )
                }
                EngineResult.OfflineOnly -> {
                    _searchUiState.value = _searchUiState.value.copy(
                        isLoadingAi = false,
                        aiError = "Offline-only mode enabled — tap Google / Bing or disable Offline-only for Ask AI."
                    )
                }
            }
        }
    }

    fun cancelActiveWork() {
        val settings = FlowLoLoPrefs.snapshot.value
        activeSessionId = ++sessionCounter
        pendingHiddenOriginToken = null
        liveSpeechChunks.clear()
        aheadChunkTexts.clear()
        aheadChunkCounter.set(0)
        activeJob?.cancel()
        activeJob = null
        sessionForceDirectRaw = false
        activeGeminiLive?.finishAndClose()
        activeGeminiLive = null
        scope.launch { audioCapture.cancelCapture() }
        VoiceCaptureForegroundService.dismissActiveMicNotificationSafely(appContext)
        stopSpeech()
        _audioLevelFlow.value = 0f
        _elapsedSecondsFlow.value = 0
        finishVoiceUiState(
            settings = settings,
            phase = DictationUiPhase.IDLE,
            statusBanner = null
        )
        _uiState.value = _uiState.value.copy(livePartialText = "")
    }

    /**
     * Stops microphone automatically if IME closes (unless active Hands-Free / Live FGS mode keeps capture alive),
     * preserving spoken speech as Draft Card if the field detaches before processing completes.
     */
    fun onKeyboardWindowHidden() {
        val settings = FlowLoLoPrefs.snapshot.value
        val keepListeningAlive = _uiState.value.phase == DictationUiPhase.LISTENING && settings.handsFreeFgsMode
        val shouldStopNow = _uiState.value.phase == DictationUiPhase.LISTENING && !settings.handsFreeFgsMode
        val nextPanel = when {
            keepListeningAlive || shouldStopNow -> _uiState.value.activePanel
            settings.voiceMode == FlowLoLoConfig.VoiceEngineMode.VOICE_ONLY && !currentEditor.noMicAllowed -> ActivePanel.LIVE_SPEECH
            else -> ActivePanel.NONE
        }
        _uiState.value = _uiState.value.copy(
            activePanel = nextPanel,
            quickSettingsExpanded = false,
            emojiSearchVisible = false,
            drawPadVisible = false,
            inlineSearchCapturing = false,
            inlineSearchTarget = InlineSearchTarget.NONE
        )
        _searchUiState.value = InKeyboardSearchState(visible = false)
        syncBridgePanel()
        if (shouldStopNow) {
            pendingHiddenOriginToken = editorAttachToken
            stopAndProcessCapture()
        }
    }

    /**
     * CorrectionWatcher hook called from LatinIME.onUpdateSelection.
     * Detects quick post-dictation user edits (2-25s window) and promotes recurring personal spellings.
     */
    fun onSelectionUpdated(ic: InputConnection?) {
        val heardSnapshot = lastDictationText ?: return
        val age = System.currentTimeMillis() - lastDictationAtMs
        if (age > 25_000L) {
            lastDictationText = null
            return
        }
        if (age < 1_500L || currentEditor.isIncognito || currentEditor.isPasswordOrRestricted) return

        val beforeNow = runCatching {
            ic?.getTextBeforeCursor(lastDictationBaseBefore.length + heardSnapshot.length + 32, 0)?.toString()
        }.getOrNull() ?: return

        val candidateSlice = if (beforeNow.startsWith(lastDictationBaseBefore)) {
            beforeNow.removePrefix(lastDictationBaseBefore).trim()
        } else return

        val pair = PersonalVocabularyEngine.extractSingleWordCorrection(heardSnapshot, candidateSlice)
        if (pair != null) {
            vocabStore.recordUserCorrection(pair.first, pair.second)
            lastDictationText = null
        }
    }

    fun resolveEffectiveSpeechProvider(settings: FlowLoLoSettings): FlowLoLoConfig.SpeechProvider =
        MultiProviderResolver.resolveVoiceProvider(appContext, settings, securePrefs, hasSystemSpeech = false)

    fun resolveEffectiveLlmProvider(settings: FlowLoLoSettings): FlowLoLoConfig.LlmProvider =
        MultiProviderResolver.resolveTextProvider(settings, securePrefs)

    fun resolveEffectiveTtsProvider(settings: FlowLoLoSettings): FlowLoLoConfig.TtsProvider =
        MultiProviderResolver.resolveTtsProvider(appContext, settings, securePrefs)

    fun buildRouter(settings: FlowLoLoSettings): EngineRouter {
        val effectiveSpeech = resolveEffectiveSpeechProvider(settings)
        val effectiveLlm = resolveEffectiveLlmProvider(settings)
        val effectiveTts = resolveEffectiveTtsProvider(settings)
        val stt: SttEngine = when (effectiveSpeech) {
            FlowLoLoConfig.SpeechProvider.GROQ -> groqStt
            FlowLoLoConfig.SpeechProvider.GEMINI_REST,
            FlowLoLoConfig.SpeechProvider.GEMINI_LIVE -> geminiStt
            FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI -> openRouterStt
            FlowLoLoConfig.SpeechProvider.CUSTOM_OPENAI -> customStt
            FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER -> offlineSherpaStt
            FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM -> offlineSherpaStt
        }
        val llm: LlmEngine = when (effectiveLlm) {
            FlowLoLoConfig.LlmProvider.GROQ -> groqLlm
            FlowLoLoConfig.LlmProvider.OPENROUTER -> openRouterLlm
            FlowLoLoConfig.LlmProvider.GEMINI -> geminiLlm
            FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI -> customLlm
            FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH -> localLlm
        }
        val tts: TtsEngine = when (effectiveTts) {
            FlowLoLoConfig.TtsProvider.OFFLINE_PIPER -> offlinePiperTts
            FlowLoLoConfig.TtsProvider.ANDROID_SYSTEM -> systemTts
            FlowLoLoConfig.TtsProvider.GROQ_ORPHEUS -> groqTts
            FlowLoLoConfig.TtsProvider.GEMINI_TTS -> geminiTts
            FlowLoLoConfig.TtsProvider.OPENROUTER_TTS -> openRouterTts
            FlowLoLoConfig.TtsProvider.MUTE -> muteTts
        }
        val fallbackLlm = MultiProviderResolver.buildFallbackLlm(
            settings = settings,
            primaryProvider = effectiveLlm,
            securePrefs = securePrefs,
            groqLlm = groqLlm,
            openRouterLlm = openRouterLlm,
            geminiLlm = geminiLlm,
            customLlm = customLlm,
            localLlm = localLlm
        )
        return EngineRouter(
            stt = stt,
            llm = llm,
            tts = tts,
            offlineOnly = settings.offlineOnly,
            autoFallback = settings.autoFallbackToOffline,
            fallbackStt = offlineSherpaStt,
            fallbackLlm = fallbackLlm,
            fallbackTts = systemTts
        )
    }

    private fun recordRunIfAllowed(
        mode: String,
        stt: String,
        llm: String,
        spoken: String,
        finalOut: String,
        latency: Long
    ) {
        if (currentEditor.isIncognito || currentEditor.isPasswordOrRestricted) return
        FlowLoLoSmartPredictor.learnSentence(finalOut, isIncognito = false)
        val words = finalOut.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        runLogRepo.record(
            RunLogEntry(
                mode = mode,
                targetPackage = currentEditor.packageName,
                sttEngine = stt,
                llmEngine = llm,
                spokenPreview = spoken.take(140),
                finalOutput = finalOut.take(500),
                latencyMs = latency.coerceAtLeast(1L),
                wordCount = words
            )
        )
    }

    fun onTrimMemory() {
        offlineSherpaStt.unloadMemory()
        offlinePiperTts.unloadMemory()
    }

    fun invalidateDeletedModel(modelId: String) {
        offlineSherpaStt.invalidateModel(modelId)
        offlinePiperTts.invalidateModel(modelId)
        ModelCatalog.refreshInstalledModels(appContext)
    }

    companion object {
        @Volatile
        private var instance: FlowLoLoEngineRuntime? = null

        fun peekInstance(): FlowLoLoEngineRuntime? = instance

        fun getInstance(context: Context): FlowLoLoEngineRuntime {
            return instance ?: synchronized(this) {
                instance ?: FlowLoLoEngineRuntime(context.applicationContext).also { instance = it }
            }
        }
    }
}
