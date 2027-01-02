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
)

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
    private val systemStt = AndroidSystemSttController(appContext)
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
    private var androidSttTimerJob: Job? = null
    private var activeGeminiLive: GeminiLiveSession? = null
    private val aheadChunkJobs = Collections.synchronizedList(mutableListOf<kotlinx.coroutines.Deferred<String>>())
    private val aheadTempFiles = Collections.synchronizedList(mutableListOf<File>())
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
        _uiState.value = _uiState.value.copy(
            isPasswordRestricted = !isInAppStudioActive && currentEditor.noMicAllowed,
            isIncognito = !isInAppStudioActive && currentEditor.isIncognito,
            needsMicPermission = !audioCapture.hasMicPermission(),
            activeSttLabel = resolveEffectiveSpeechProvider(settings).shortLabel,
            activeLlmLabel = resolveEffectiveLlmProvider(settings).label,
            inlineSearchCapturing = if (!isInAppStudioActive && currentEditor.noMicAllowed) false else _uiState.value.inlineSearchCapturing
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

    fun toggleQuickSettings() {
        val next = !_uiState.value.quickSettingsExpanded
        _uiState.value = _uiState.value.copy(
            quickSettingsExpanded = next,
            drawPadVisible = if (next) false else _uiState.value.drawPadVisible,
            inlineSearchCapturing = if (next) false else _uiState.value.inlineSearchCapturing
        )
    }

    fun closeQuickSettings() {
        _uiState.value = _uiState.value.copy(quickSettingsExpanded = false)
    }

    fun toggleDrawPad() {
        val next = !_uiState.value.drawPadVisible
        if (next) _searchUiState.value = InKeyboardSearchState(visible = false)
        _uiState.value = _uiState.value.copy(
            drawPadVisible = next,
            quickSettingsExpanded = false,
            emojiSearchVisible = false,
            inlineSearchCapturing = false
        )
    }

    fun closeDrawPad() {
        _uiState.value = _uiState.value.copy(drawPadVisible = false)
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

    fun setInlineSearchCapturing(active: Boolean, target: InlineSearchTarget) {
        val normalizedTarget = if (active) target else _uiState.value.inlineSearchTarget
        _uiState.value = _uiState.value.copy(
            emojiSearchVisible = if (active && target == InlineSearchTarget.EMOJI_GIF) true else _uiState.value.emojiSearchVisible,
            inlineSearchCapturing = active && !currentEditor.noMicAllowed,
            inlineSearchTarget = normalizedTarget
        )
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
        val activeTarget = when {
            !state.inlineSearchCapturing -> InlineSearchTarget.NONE
            _searchUiState.value.visible -> InlineSearchTarget.WEB_AI
            state.emojiSearchVisible || FlowLoLoImeBridge.isEmojiPanelOpen.value -> InlineSearchTarget.EMOJI_GIF
            else -> InlineSearchTarget.NONE
        }
        if (activeTarget == InlineSearchTarget.NONE) return false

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
            KeyCode.IME_HIDE_UI,
            KeyCode.SYSTEM_INPUT_METHOD_PICKER,
            KeyCode.EMOJI_SEARCH -> return false

            KeyCode.DELETE -> {
                backspaceInlineSearch()
                return true
            }

            KeyCode.CLIPBOARD_PASTE -> {
                pasteIntoInlineSearch()
                return true
            }

            Constants.CODE_ENTER -> {
                if (activeTarget == InlineSearchTarget.WEB_AI) {
                    askAiInKeyboard(state.inlineSearchQuery)
                } else {
                    setInlineSearchCapturing(false, InlineSearchTarget.EMOJI_GIF)
                }
                return true
            }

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
        return false
    }

    fun toggleEmojiSearch() {
        val next = !_uiState.value.emojiSearchVisible
        if (next) _searchUiState.value = InKeyboardSearchState(visible = false)
        _uiState.value = _uiState.value.copy(
            emojiSearchVisible = next,
            drawPadVisible = false,
            quickSettingsExpanded = false,
            inlineSearchTarget = if (next) InlineSearchTarget.EMOJI_GIF else InlineSearchTarget.NONE,
            inlineSearchQuery = if (next) "" else _uiState.value.inlineSearchQuery,
            inlineSearchCapturing = next && !currentEditor.noMicAllowed
        )
    }

    fun hideEmojiSearch() {
        _uiState.value = _uiState.value.copy(
            emojiSearchVisible = false,
            inlineSearchCapturing = false
        )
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

    @Volatile
    private var usingAndroidSystemThisSession = false
    @Volatile
    private var androidSpeechStartedAtMs = 0L
    @Volatile
    private var androidSpeechGotAnyText = false

    fun startCapture() {
        val settings = FlowLoLoPrefs.snapshot.value
        val capturedSessionId = ++sessionCounter
        activeSessionId = capturedSessionId
        pendingHiddenOriginToken = null
        androidSttTimerJob?.cancel()
        androidSttTimerJob = null
        liveSpeechChunks.clear()
        AudioPlaybackHelper.stopAll()
        systemTts.stop()
        systemStt.destroyNow()
        usingAndroidSystemThisSession = false
        aheadChunkJobs.clear()
        aheadTempFiles.forEach { AudioCaptureController.deleteQuietly(it) }
        aheadTempFiles.clear()

        val effectiveSpeech = resolveEffectiveSpeechProvider(settings)
        val hasOfflineInstalled = ModelCatalog.STT_MODELS.any { ModelCatalog.isInstalled(appContext, it.id) }
        val needsOfflineButMissing = effectiveSpeech == FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER && !hasOfflineInstalled
        if (effectiveSpeech == FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM ||
            (needsOfflineButMissing && systemStt.isAvailable())
        ) {
            startAndroidSystemSpeech(settings, continuous = true, capturedSessionId = capturedSessionId)
            return
        }
        if (needsOfflineButMissing) {
            _uiState.value = _uiState.value.copy(
                phase = DictationUiPhase.ERROR,
                errorBanner = "Download Offline Whisper (~42 MB) in Voice tab or add free Groq key."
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
                val deferred = scope.async(Dispatchers.IO) {
                    if (activeSessionId != capturedSessionId) return@async ""
                    val router = buildRouter(settings)
                    when (val res = router.transcribe(chunkFile.absolutePath, settings.speakIn.langCode)) {
                        is EngineResult.Success -> res.value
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
            _uiState.value = _uiState.value.copy(
                phase = DictationUiPhase.ERROR,
                errorBanner = "Unable to open microphone. Another app may be using it."
            )
            TypewriterAudioCues.playErrorTone(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
            return
        }

        TypewriterAudioCues.playStartChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
        _audioLevelFlow.value = 0f
        _elapsedSecondsFlow.value = 0
        _uiState.value = _uiState.value.copy(
            phase = DictationUiPhase.LISTENING,
            audioLevel = 0f,
            elapsedMs = 0L,
            livePartialText = "",
            errorBanner = null,
            statusBanner = null,
            hardwareMuteDetected = false,
            activeSttLabel = effectiveSpeech.shortLabel
        )
    }

    private fun nextSessionId(): Long = (++sessionCounter).also { activeSessionId = it }

    private fun startAndroidSystemSpeech(
        settings: FlowLoLoSettings,
        continuous: Boolean = true,
        capturedSessionId: Long = nextSessionId()
    ) {
        if (!systemStt.isAvailable()) {
            _uiState.value = _uiState.value.copy(
                phase = DictationUiPhase.ERROR,
                errorBanner = "Built-in live speech unavailable on this ROM. Download Offline Whisper or add free Groq key."
            )
            return
        }
        usingAndroidSystemThisSession = true
        androidSpeechStartedAtMs = System.currentTimeMillis()
        androidSpeechGotAnyText = false
        liveSpeechChunks.clear()
        VoiceCaptureForegroundService.dismissActiveMicNotificationSafely(appContext)
        _audioLevelFlow.value = 0.20f
        _elapsedSecondsFlow.value = 0
        androidSttTimerJob?.cancel()
        androidSttTimerJob = scope.launch {
            while (usingAndroidSystemThisSession && activeSessionId == capturedSessionId) {
                _elapsedSecondsFlow.value = ((System.currentTimeMillis() - androidSpeechStartedAtMs) / 1000L).toInt()
                kotlinx.coroutines.delay(500L)
            }
        }
        _uiState.value = _uiState.value.copy(
            phase = DictationUiPhase.LISTENING,
            livePartialText = "",
            errorBanner = null,
            statusBanner = if (sessionForceDirectRaw) "Live Speech · Speak continuously" else null,
            activeSttLabel = FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM.shortLabel
        )
        val silenceMs = (5_000L + (settings.vadSensitivity * 7_000L).toLong()).coerceIn(5_000L, 12_000L)
        systemStt.startListening(
            languageTag = settings.speakIn.langCode,
            continuous = continuous,
            silenceMs = silenceMs,
            onLevel = { lvl ->
                if (activeSessionId == capturedSessionId && usingAndroidSystemThisSession) {
                    _audioLevelFlow.value = lvl
                }
            },
            onPartial = { p ->
                if (activeSessionId != capturedSessionId) return@startListening
                androidSpeechGotAnyText = true
                val combinedPreview = (liveSpeechChunks.toList() + p.trim())
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .trim()
                if (_uiState.value.livePartialText != combinedPreview) {
                    _uiState.value = _uiState.value.copy(livePartialText = combinedPreview)
                }
            },
            onFinal = { finalText ->
                if (activeSessionId != capturedSessionId) return@startListening
                androidSpeechGotAnyText = true
                val cleanSegment = finalText.trim()
                if (cleanSegment.isNotBlank()) {
                    if (sessionForceDirectRaw && continuous && usingAndroidSystemThisSession && _uiState.value.phase == DictationUiPhase.LISTENING) {
                        commitOutputToFieldOrCallback(activeInputConnectionProvider?.invoke(), cleanSegment)
                        TypewriterAudioCues.playDoneChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
                        _uiState.value = _uiState.value.copy(livePartialText = "")
                        return@startListening
                    }
                    liveSpeechChunks += cleanSegment
                    _uiState.value = _uiState.value.copy(
                        livePartialText = liveSpeechChunks.joinToString(" ").trim()
                    )
                }
                if (!continuous && usingAndroidSystemThisSession) {
                    usingAndroidSystemThisSession = false
                    androidSttTimerJob?.cancel()
                    _audioLevelFlow.value = 0f
                    val fullTranscript = liveSpeechChunks.joinToString(" ").ifBlank { _uiState.value.livePartialText }.trim()
                    liveSpeechChunks.clear()
                    scope.launch {
                        if (activeSessionId != capturedSessionId) return@launch
                        handleCompletedRawTranscript(
                            rawTranscript = fullTranscript,
                            sttName = "Android Speech",
                            elapsedCaptureMs = System.currentTimeMillis() - androidSpeechStartedAtMs,
                            settings = FlowLoLoPrefs.snapshot.value
                        )
                    }
                }
            },
            onError = { err ->
                if (activeSessionId != capturedSessionId) return@startListening
                val elapsed = System.currentTimeMillis() - androidSpeechStartedAtMs
                val accumulated = (liveSpeechChunks.toList() + _uiState.value.livePartialText)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" ")
                    .trim()
                val hadText = androidSpeechGotAnyText || accumulated.isNotBlank()
                usingAndroidSystemThisSession = false
                androidSttTimerJob?.cancel()
                _audioLevelFlow.value = 0f
                if (accumulated.isNotBlank()) {
                    liveSpeechChunks.clear()
                    scope.launch {
                        if (activeSessionId != capturedSessionId) return@launch
                        handleCompletedRawTranscript(
                            rawTranscript = accumulated,
                            sttName = "Android Speech",
                            elapsedCaptureMs = elapsed,
                            settings = FlowLoLoPrefs.snapshot.value
                        )
                    }
                } else if (!hadText && elapsed < 2_500L && hasWavCaptureEngineReady(settings)) {
                    // Transparently fall back to WAV engine when OEM SpeechRecognizer stub fails at startup
                    startWavCaptureFallback(settings)
                } else {
                    _uiState.value = _uiState.value.copy(
                        phase = DictationUiPhase.ERROR,
                        errorBanner = if (hasWavCaptureEngineReady(settings)) {
                            "$err — Tap Voice Mic again to use downloaded/online mic."
                        } else {
                            "Built-in live speech unavailable ($err). Download Offline Whisper or add free Groq key."
                        }
                    )
                }
            }
        )
    }

    private fun hasWavCaptureEngineReady(settings: FlowLoLoSettings): Boolean {
        val hasOfflineStt = ModelCatalog.STT_MODELS.any { ModelCatalog.isInstalled(appContext, it.id) }
        val hasOnline = !settings.offlineOnly && (
            !securePrefs.getApiKey(SecurePrefs.PROVIDER_GROQ).isNullOrBlank() ||
                !securePrefs.getApiKey(SecurePrefs.PROVIDER_GEMINI).isNullOrBlank() ||
                !securePrefs.getApiKey(SecurePrefs.PROVIDER_OPENROUTER).isNullOrBlank() ||
                !securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT).isNullOrBlank()
            )
        return hasOfflineStt || hasOnline
    }

    private fun startWavCaptureFallback(settings: FlowLoLoSettings) {
        systemStt.destroyNow()
        usingAndroidSystemThisSession = false
        val started = audioCapture.start(
            onLevel = { lvl -> _audioLevelFlow.value = lvl },
            onElapsedMs = { ms ->
                val sec = (ms / 1000L).toInt()
                if (_elapsedSecondsFlow.value != sec) _elapsedSecondsFlow.value = sec
            },
            onHardwareMuteWarning = {
                _uiState.value = _uiState.value.copy(
                    hardwareMuteDetected = true,
                    errorBanner = "Hardware mic mute or Android quick-tile mic block active."
                )
            }
        )
        if (!started) {
            _uiState.value = _uiState.value.copy(
                phase = DictationUiPhase.ERROR,
                errorBanner = "Unable to open microphone. Check Mic permission."
            )
            return
        }
        TypewriterAudioCues.playStartChime(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
        _uiState.value = _uiState.value.copy(
            phase = DictationUiPhase.LISTENING,
            livePartialText = "",
            errorBanner = null,
            statusBanner = "Backup Mic Active",
            activeSttLabel = resolveEffectiveSpeechProvider(settings.copy(speechProvider = FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER)).shortLabel
        )
    }

    fun stopAndProcessCapture() {
        val settings = FlowLoLoPrefs.snapshot.value
        val capturedSessionId = activeSessionId
        androidSttTimerJob?.cancel()
        androidSttTimerJob = null
        if (usingAndroidSystemThisSession ||
            (settings.speechProvider == FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM &&
                activeGeminiLive == null &&
                !audioCapture.isRecording)
        ) {
            val wasDirectContinuous = sessionForceDirectRaw
            systemStt.finishListeningGracefully()
            _audioLevelFlow.value = 0f
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.PROCESSING)
            activeJob?.cancel()
            activeJob = scope.launch {
                kotlinx.coroutines.delay(if (wasDirectContinuous) 500L else 850L)
                if (activeSessionId != capturedSessionId) return@launch
                if (usingAndroidSystemThisSession || _uiState.value.phase == DictationUiPhase.PROCESSING) {
                    usingAndroidSystemThisSession = false
                    val finalizedList = liveSpeechChunks.toList()
                    liveSpeechChunks.clear()
                    val previewTail = _uiState.value.livePartialText.trim()
                    systemStt.destroyNow()
                    val combined = if (finalizedList.isNotEmpty()) {
                        val base = finalizedList.joinToString(" ").trim()
                        if (previewTail.length > base.length && previewTail.startsWith(base)) previewTail else base
                    } else {
                        previewTail
                    }
                    if (combined.isNotBlank()) {
                        handleCompletedRawTranscript(
                            rawTranscript = combined,
                            sttName = "Android Speech",
                            elapsedCaptureMs = (System.currentTimeMillis() - androidSpeechStartedAtMs).coerceAtLeast(0L),
                            settings = FlowLoLoPrefs.snapshot.value
                        )
                    } else {
                        sessionForceDirectRaw = false
                        _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE, statusBanner = null)
                    }
                }
            }
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _audioLevelFlow.value = 0f
            _elapsedSecondsFlow.value = 0
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.PROCESSING, audioLevel = 0f)
            VoiceCaptureForegroundService.dismissActiveMicNotificationSafely(appContext)

            val liveSession = activeGeminiLive
            activeGeminiLive = null
            val outcome = audioCapture.stopAndExportWav()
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
                    _uiState.value = _uiState.value.copy(
                        phase = DictationUiPhase.ERROR,
                        errorBanner = outcome.message
                    )
                }
                is CaptureStopOutcome.TooShortOrSilent -> {
                    _uiState.value = _uiState.value.copy(
                        phase = DictationUiPhase.IDLE,
                        statusBanner = outcome.reason
                    )
                }
                is CaptureStopOutcome.Error -> {
                    TypewriterAudioCues.playErrorTone(settings.typewriterSoundEnabled, settings.ambientVolumeLimit)
                    _uiState.value = _uiState.value.copy(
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
                                    _uiState.value = _uiState.value.copy(
                                        phase = DictationUiPhase.ERROR,
                                        errorBanner = "Add your ${settings.speechProvider.label} API key in Companion Settings or download Offline Whisper."
                                    )
                                }
                            }
                            is EngineResult.OfflineOnly -> {
                                _uiState.value = _uiState.value.copy(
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
                                    _uiState.value = _uiState.value.copy(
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
            _uiState.value = _uiState.value.copy(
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
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE)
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
            _uiState.value = _uiState.value.copy(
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
            _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE, statusBanner = "Selection updated")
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
            _uiState.value = _uiState.value.copy(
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
        _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE)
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
            val fixed = if (llm != null && (llm.kind == EngineKind.OFFLINE || router.canUseOnline())) {
                val res = if (folderContext.isNotBlank()) {
                    llm.complete(
                        systemPrompt = PromptCatalog.fixGrammarPrompt(settings.voiceStyle, folderContext),
                        userText = target,
                        maxTokens = 512
                    )
                } else {
                    llm.fixGrammar(target, settings.voiceStyle)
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
                            errorBanner = "Add Groq, OpenRouter Free, or Gemini API key for AI Fix."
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
            if (llm == null || (llm.kind == EngineKind.ONLINE && !router.canUseOnline())) {
                // Offline smart script transliteration fallback if Devanagari -> Roman requested
                if (hasDevanagari && destination.contains("Hinglish")) {
                    val roman = TranscriptGuards.devanagariToRoman(target)
                    SafeInputConnection.replaceSelectionOrBeforeCursor(ic, target, roman)
                    _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE)
                } else {
                    _uiState.value = _uiState.value.copy(
                        phase = DictationUiPhase.ERROR,
                        errorBanner = "Configure Groq, OpenRouter Free, or Gemini for instant translation."
                    )
                }
                return@launch
            }
            val res = if (folderContext.isNotBlank()) {
                llm.complete(
                    systemPrompt = PromptCatalog.translatePrompt(destination, folderContext),
                    userText = target,
                    maxTokens = 512
                )
            } else {
                llm.translate(target, destination)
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
                val settings = FlowLoLoPrefs.snapshot.value
                val effective = resolveEffectiveSpeechProvider(settings)
                if (effective != FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM) {
                    sessionForceDirectRaw = false
                    startCapture()
                    return
                }
                sessionForceDirectRaw = true
                val capturedSessionId = ++sessionCounter
                activeSessionId = capturedSessionId
                pendingHiddenOriginToken = null
                AudioPlaybackHelper.stopAll()
                systemTts.stop()
                systemStt.destroyNow()
                if (systemStt.isAvailable()) {
                    startAndroidSystemSpeech(settings, continuous = true, capturedSessionId = capturedSessionId)
                } else {
                    startCapture()
                }
            }
        }
    }

    fun toggleWebSearch() {
        val nextOpen = !_searchUiState.value.visible
        if (!nextOpen) {
            closeWebSearch()
            return
        }
        val ic = activeInputConnectionProvider?.invoke()
        val seed = (SafeInputConnection.readSelectedText(ic)
            ?: runCatching { ic?.getTextBeforeCursor(80, 0)?.toString() }.getOrNull())
            ?.lineSequence()?.lastOrNull()?.trim()?.take(80).orEmpty()
        _uiState.value = _uiState.value.copy(
            quickSettingsExpanded = false,
            emojiSearchVisible = false,
            drawPadVisible = false,
            inlineSearchTarget = InlineSearchTarget.WEB_AI,
            inlineSearchQuery = seed,
            inlineSearchCapturing = !currentEditor.noMicAllowed
        )
        _searchUiState.value = InKeyboardSearchState(visible = true, seedQuery = seed)
    }

    fun closeWebSearch() {
        _searchUiState.value = InKeyboardSearchState(visible = false)
        _uiState.value = _uiState.value.copy(
            inlineSearchCapturing = false,
            inlineSearchTarget = InlineSearchTarget.NONE
        )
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
        activeSessionId = ++sessionCounter
        pendingHiddenOriginToken = null
        androidSttTimerJob?.cancel()
        androidSttTimerJob = null
        liveSpeechChunks.clear()
        activeJob?.cancel()
        activeJob = null
        sessionForceDirectRaw = false
        usingAndroidSystemThisSession = false
        systemStt.destroyNow()
        activeGeminiLive?.finishAndClose()
        activeGeminiLive = null
        scope.launch { audioCapture.cancelCapture() }
        VoiceCaptureForegroundService.dismissActiveMicNotificationSafely(appContext)
        stopSpeech()
        _audioLevelFlow.value = 0f
        _elapsedSecondsFlow.value = 0
        _uiState.value = _uiState.value.copy(phase = DictationUiPhase.IDLE, audioLevel = 0f, statusBanner = null, livePartialText = "")
    }

    /**
     * Stops microphone automatically if IME closes (unless active Hands-Free / Live FGS mode keeps capture alive),
     * preserving spoken speech as Draft Card if the field detaches before processing completes.
     */
    fun onKeyboardWindowHidden() {
        val settings = FlowLoLoPrefs.snapshot.value
        _uiState.value = _uiState.value.copy(
            quickSettingsExpanded = false,
            emojiSearchVisible = false,
            drawPadVisible = false,
            inlineSearchCapturing = false,
            inlineSearchTarget = InlineSearchTarget.NONE
        )
        _searchUiState.value = InKeyboardSearchState(visible = false)
        if (_uiState.value.phase == DictationUiPhase.LISTENING && !settings.handsFreeFgsMode) {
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

    fun resolveEffectiveSpeechProvider(settings: FlowLoLoSettings): FlowLoLoConfig.SpeechProvider {
        val hasGroq = !securePrefs.getApiKey(SecurePrefs.PROVIDER_GROQ).isNullOrBlank()
        val hasGemini = !securePrefs.getApiKey(SecurePrefs.PROVIDER_GEMINI).isNullOrBlank()
        val hasOpenRouter = !securePrefs.getApiKey(SecurePrefs.PROVIDER_OPENROUTER).isNullOrBlank()
        val hasCustomStt = !securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_STT).isNullOrBlank()
        val hasOfflineStt = ModelCatalog.isInstalled(appContext, settings.offlineWhisperId) ||
            ModelCatalog.STT_MODELS.any { ModelCatalog.isInstalled(appContext, it.id) }
        val hasSystemSpeech = systemStt.isAvailable()

        val chosenReady = when (settings.speechProvider) {
            FlowLoLoConfig.SpeechProvider.GROQ -> !settings.offlineOnly && hasGroq
            FlowLoLoConfig.SpeechProvider.GEMINI_LIVE,
            FlowLoLoConfig.SpeechProvider.GEMINI_REST -> !settings.offlineOnly && hasGemini
            FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI -> !settings.offlineOnly && hasOpenRouter
            FlowLoLoConfig.SpeechProvider.CUSTOM_OPENAI -> !settings.offlineOnly && hasCustomStt
            FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER -> hasOfflineStt
            FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM -> hasSystemSpeech
        }
        if (chosenReady) return settings.speechProvider

        if (!settings.offlineOnly) {
            if (hasGroq) return FlowLoLoConfig.SpeechProvider.GROQ
            if (hasGemini) return FlowLoLoConfig.SpeechProvider.GEMINI_LIVE
            if (hasOpenRouter) return FlowLoLoConfig.SpeechProvider.OPENROUTER_OMNI
        }
        if (hasOfflineStt) return FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER
        if (hasSystemSpeech) return FlowLoLoConfig.SpeechProvider.ANDROID_SYSTEM
        return if (settings.offlineOnly && settings.speechProvider.isOnline) {
            FlowLoLoConfig.SpeechProvider.OFFLINE_WHISPER
        } else {
            settings.speechProvider
        }
    }

    fun resolveEffectiveLlmProvider(settings: FlowLoLoSettings): FlowLoLoConfig.LlmProvider {
        if (settings.offlineOnly) return FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH
        val hasGroq = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GROQ)
        val hasGemini = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GEMINI)
        val hasOpenRouter = securePrefs.hasApiKey(SecurePrefs.PROVIDER_OPENROUTER)
        val hasCustomLlm = securePrefs.hasApiKey(SecurePrefs.PROVIDER_CUSTOM_LLM) ||
            !securePrefs.getEndpoint(SecurePrefs.PROVIDER_CUSTOM_LLM).isNullOrBlank()
        val chosenReady = when (settings.llmProvider) {
            FlowLoLoConfig.LlmProvider.GROQ -> hasGroq
            FlowLoLoConfig.LlmProvider.GEMINI -> hasGemini
            FlowLoLoConfig.LlmProvider.OPENROUTER -> hasOpenRouter
            FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI -> hasCustomLlm
            FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH -> true
        }
        if (chosenReady) return settings.llmProvider
        if (hasGroq) return FlowLoLoConfig.LlmProvider.GROQ
        if (hasGemini) return FlowLoLoConfig.LlmProvider.GEMINI
        if (hasOpenRouter) return FlowLoLoConfig.LlmProvider.OPENROUTER
        if (hasCustomLlm) return FlowLoLoConfig.LlmProvider.CUSTOM_OPENAI
        return FlowLoLoConfig.LlmProvider.OFFLINE_PASSTHROUGH
    }

    fun resolveEffectiveTtsProvider(settings: FlowLoLoSettings): FlowLoLoConfig.TtsProvider {
        if (settings.ttsProvider == FlowLoLoConfig.TtsProvider.MUTE) return FlowLoLoConfig.TtsProvider.MUTE
        val hasOfflinePiper = ModelCatalog.TTS_MODELS.any { ModelCatalog.isInstalled(appContext, it.id) }
        if (settings.offlineOnly) {
            return if (hasOfflinePiper) FlowLoLoConfig.TtsProvider.OFFLINE_PIPER else FlowLoLoConfig.TtsProvider.ANDROID_SYSTEM
        }
        val hasGroq = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GROQ)
        val hasGemini = securePrefs.hasApiKey(SecurePrefs.PROVIDER_GEMINI)
        val hasOpenRouter = securePrefs.hasApiKey(SecurePrefs.PROVIDER_OPENROUTER)
        val chosenReady = when (settings.ttsProvider) {
            FlowLoLoConfig.TtsProvider.GROQ_ORPHEUS -> hasGroq
            FlowLoLoConfig.TtsProvider.GEMINI_TTS -> hasGemini
            FlowLoLoConfig.TtsProvider.OPENROUTER_TTS -> hasOpenRouter
            FlowLoLoConfig.TtsProvider.OFFLINE_PIPER -> hasOfflinePiper
            FlowLoLoConfig.TtsProvider.ANDROID_SYSTEM -> true
            FlowLoLoConfig.TtsProvider.MUTE -> true
        }
        if (chosenReady) return settings.ttsProvider
        if (hasOfflinePiper) return FlowLoLoConfig.TtsProvider.OFFLINE_PIPER
        return FlowLoLoConfig.TtsProvider.ANDROID_SYSTEM
    }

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
        return EngineRouter(
            stt = stt,
            llm = llm,
            tts = tts,
            offlineOnly = settings.offlineOnly,
            autoFallback = settings.autoFallbackToOffline,
            fallbackStt = offlineSherpaStt,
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
