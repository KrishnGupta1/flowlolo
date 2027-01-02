package com.flowlolo.keyboard.flowlolo

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.os.UserManagerCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.HindiLayout
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.KeyboardHeightPreset
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.KeyboardThemePreset
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.LlmProvider
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.SpeechProvider
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.SpeakIn
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.TtsProvider
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.TtsVoiceGender
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.VoiceEngineMode
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.VoiceStyle
import com.flowlolo.keyboard.flowlolo.FlowLoLoConfig.WriteAs
import com.flowlolo.keyboard.latin.utils.prefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.flowLoLoDataStore: DataStore<Preferences> by preferencesDataStore(name = "flowlolo_settings")

@Immutable
data class FlowLoLoSettings(
    // Single-Active Toggle Slots (PRD Section 6.2)
    val speechProvider: SpeechProvider = SpeechProvider.OFFLINE_WHISPER,
    val llmProvider: LlmProvider = LlmProvider.GROQ,
    val ttsProvider: TtsProvider = TtsProvider.ANDROID_SYSTEM,

    // Selected Dec 2026 Model IDs per slot
    val groqSttModel: String = "whisper-large-v3-turbo",
    val groqLlmModel: String = "openai/gpt-oss-20b",
    val groqTtsModel: String = "canopylabs/orpheus-v1-english",
    val groqTtsVoice: String = "troy",

    val geminiModel: String = "gemini-3.5-flash-lite",
    val geminiSttModel: String = "gemini-transcribe-1",
    val geminiLiveModel: String = "gemini-live-1",
    val geminiTtsModel: String = "gemini-3.8-flash-lite-tts",

    val openRouterModel: String = "openrouter/free",
    val openRouterAudioModel: String = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
    val openRouterTtsModel: String = "hexgrad/kokoro-82m",

    val offlineWhisperId: String = "whisper_tiny",
    val offlinePiperId: String = "piper_hi_priyamvada",
    val ttsVoiceGender: TtsVoiceGender = TtsVoiceGender.FEMALE,

    // Voice & Writing behaviour
    val voiceMode: VoiceEngineMode = VoiceEngineMode.VOICE_TO_TEXT,
    val speakIn: SpeakIn = SpeakIn.AUTO,
    val writeAs: WriteAs = WriteAs.EXACTLY_AS_SPOKEN,
    val voiceStyle: VoiceStyle = VoiceStyle.NEUTRAL,
    val hindiLayout: HindiLayout = HindiLayout.PHONETIC,
    val fixGrammarAsISpeak: Boolean = true,
    val removeFillers: Boolean = true,
    val readRepliesAloud: Boolean = false,
    val vadSensitivity: Float = 0.50f,
    val handsFreeFgsMode: Boolean = false,
    val typewriterSoundEnabled: Boolean = true,
    val ambientVolumeLimit: Float = 0.85f,

    // Network, Privacy & Reliability
    val offlineOnly: Boolean = false,
    val wifiOnlyDownloads: Boolean = false,
    val autoFallbackToOffline: Boolean = true,
    val saveRunHistory: Boolean = true,
    val autoLearnCorrections: Boolean = true,
    val privacyPolicyMarkdown: String = FlowLoLoConfig.DEFAULT_PRIVACY_POLICY,

    // Look & Feel & Tour
    val themePreset: KeyboardThemePreset = KeyboardThemePreset.MINT_GLASS,
    val heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.NORMAL,
    val quickTourCompleted: Boolean = false,
    val customShortcutIds: String = "brand_outreach,creator_outreach_dm,follow_up,payment_reminder",

    // Business Mode (RK Influventa Media) & Active AI Template Folder
    val rkSignatureEnabled: Boolean = true,
    val activeTemplateFolderId: String? = null,

    // Multi-provider role isolation & emoji privacy retention (v2.6.1)
    val voiceCustomSlotId: String = SecurePrefs.DEFAULT_CUSTOM_SLOT_ID,
    val textCustomSlotId: String = SecurePrefs.DEFAULT_CUSTOM_SLOT_ID,
    val recentEmojiRetentionHours: Int = 24
)

/**
 * Single source of truth for all FlowLoLo user preferences.
 * Reads cleanly via Kotlin Flow and keeps an instant memory snapshot for low-latency IME key taps.
 */
object FlowLoLoPrefs {

    val VALID_RECENT_EMOJI_RETENTION_HOURS = listOf(6, 24, 168)

    private val _snapshot = MutableStateFlow(FlowLoLoSettings())
    val snapshot: StateFlow<FlowLoLoSettings> = _snapshot.asStateFlow()

    private fun normalizeRetentionHours(raw: Int?): Int =
        if (raw != null && raw in VALID_RECENT_EMOJI_RETENTION_HOURS) raw else 24

    private object Keys {
        val SPEECH_PROVIDER = stringPreferencesKey("speech_provider")
        val LLM_PROVIDER = stringPreferencesKey("llm_provider")
        val TTS_PROVIDER = stringPreferencesKey("tts_provider")

        val GROQ_STT_MODEL = stringPreferencesKey("groq_stt_model")
        val GROQ_LLM_MODEL = stringPreferencesKey("groq_llm_model")
        val GROQ_TTS_MODEL = stringPreferencesKey("groq_tts_model")
        val GROQ_TTS_VOICE = stringPreferencesKey("groq_tts_voice")

        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val GEMINI_STT_MODEL = stringPreferencesKey("gemini_stt_model")
        val GEMINI_LIVE_MODEL = stringPreferencesKey("gemini_live_model")
        val GEMINI_TTS_MODEL = stringPreferencesKey("gemini_tts_model")

        val OPENROUTER_MODEL = stringPreferencesKey("openrouter_model")
        val OPENROUTER_AUDIO_MODEL = stringPreferencesKey("openrouter_audio_model")
        val OPENROUTER_TTS_MODEL = stringPreferencesKey("openrouter_tts_model")

        val OFFLINE_WHISPER_ID = stringPreferencesKey("offline_whisper_id")
        val OFFLINE_PIPER_ID = stringPreferencesKey("offline_piper_id")
        val TTS_VOICE_GENDER = stringPreferencesKey("tts_voice_gender")

        val VOICE_MODE = stringPreferencesKey("voice_mode")
        val SPEAK_IN = stringPreferencesKey("speak_in")
        val WRITE_AS = stringPreferencesKey("write_as")
        val VOICE_STYLE = stringPreferencesKey("voice_style")
        val HINDI_LAYOUT = stringPreferencesKey("hindi_layout")
        val FIX_GRAMMAR = booleanPreferencesKey("fix_grammar_as_i_speak")
        val REMOVE_FILLERS = booleanPreferencesKey("remove_fillers")
        val READ_REPLIES_ALOUD = booleanPreferencesKey("read_replies_aloud")
        val VAD_SENSITIVITY = floatPreferencesKey("vad_sensitivity")
        val HANDS_FREE_FGS = booleanPreferencesKey("hands_free_fgs")
        val TYPEWRITER_SOUND = booleanPreferencesKey("typewriter_sound")
        val AMBIENT_VOL_LIMIT = floatPreferencesKey("ambient_vol_limit")

        val OFFLINE_ONLY = booleanPreferencesKey("offline_only")
        val WIFI_ONLY_DL = booleanPreferencesKey("wifi_only_downloads")
        val AUTO_FALLBACK = booleanPreferencesKey("auto_fallback")
        val SAVE_RUN_HISTORY = booleanPreferencesKey("save_run_history")
        val AUTO_LEARN = booleanPreferencesKey("auto_learn_corrections")
        val PRIVACY_POLICY = stringPreferencesKey("privacy_policy_md")

        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val HEIGHT_PRESET = stringPreferencesKey("height_preset")
        val TOUR_DONE = booleanPreferencesKey("quick_tour_done")
        val SHORTCUT_IDS = stringPreferencesKey("custom_shortcut_ids")
        val RK_SIG_ENABLED = booleanPreferencesKey("rk_sig_enabled")
        val ACTIVE_TEMPLATE_FOLDER_ID = stringPreferencesKey("active_template_folder_id")

        val VOICE_CUSTOM_SLOT_ID = stringPreferencesKey("voice_custom_slot_id")
        val TEXT_CUSTOM_SLOT_ID = stringPreferencesKey("text_custom_slot_id")
        val RECENT_EMOJI_RETENTION_HOURS = intPreferencesKey("recent_emoji_retention_hours")
    }

    fun observe(context: Context): Flow<FlowLoLoSettings> {
        val appCtx = context.applicationContext
        if (!UserManagerCompat.isUserUnlocked(appCtx)) {
            return _snapshot
        }
        return appCtx.flowLoLoDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs ->
                val settings = decode(prefs)
                _snapshot.value = settings
                settings
            }
    }

    suspend fun current(context: Context): FlowLoLoSettings {
        val appCtx = context.applicationContext
        if (!UserManagerCompat.isUserUnlocked(appCtx)) return _snapshot.value
        val s = runCatching {
            decode(appCtx.flowLoLoDataStore.data.first())
        }.getOrDefault(_snapshot.value)
        _snapshot.value = s
        return s
    }

    suspend fun update(context: Context, transform: (FlowLoLoSettings) -> FlowLoLoSettings) {
        val appCtx = context.applicationContext
        if (!UserManagerCompat.isUserUnlocked(appCtx)) return
        appCtx.flowLoLoDataStore.edit { mutable ->
            val current = decode(mutable)
            val updated = transform(current)
            write(mutable, updated)
            _snapshot.value = updated
            syncDeSafeDisplayMirror(appCtx, updated)
        }
    }

    private fun syncDeSafeDisplayMirror(context: Context, settings: FlowLoLoSettings) {
        runCatching {
            context.prefs().edit()
                .putString("flowlolo_de_theme", settings.themePreset.name)
                .putString("flowlolo_de_height", settings.heightPreset.name)
                .putBoolean("flowlolo_de_voice_only", settings.voiceMode == VoiceEngineMode.VOICE_ONLY)
                .apply()
        }
    }

    private fun <T : Enum<T>> parseEnum(raw: String?, values: Array<T>, default: T): T {
        if (raw.isNullOrBlank()) return default
        return values.firstOrNull { it.name == raw } ?: default
    }

    private fun decode(p: Preferences): FlowLoLoSettings {
        return FlowLoLoSettings(
            speechProvider = parseEnum(p[Keys.SPEECH_PROVIDER], SpeechProvider.entries.toTypedArray(), SpeechProvider.OFFLINE_WHISPER),
            llmProvider = parseEnum(p[Keys.LLM_PROVIDER], LlmProvider.entries.toTypedArray(), LlmProvider.GROQ),
            ttsProvider = parseEnum(p[Keys.TTS_PROVIDER], TtsProvider.entries.toTypedArray(), TtsProvider.ANDROID_SYSTEM),

            groqSttModel = p[Keys.GROQ_STT_MODEL] ?: "whisper-large-v3-turbo",
            groqLlmModel = p[Keys.GROQ_LLM_MODEL]?.takeUnless {
                it == "llama-3.1-8b-instant" || it == "llama-3.3-70b-versatile"
            } ?: "openai/gpt-oss-20b",
            groqTtsModel = p[Keys.GROQ_TTS_MODEL] ?: "canopylabs/orpheus-v1-english",
            groqTtsVoice = p[Keys.GROQ_TTS_VOICE] ?: "troy",

            geminiModel = p[Keys.GEMINI_MODEL]?.takeUnless { it.contains("2.5") || it.contains("1.5") } ?: "gemini-3.5-flash-lite",
            geminiSttModel = p[Keys.GEMINI_STT_MODEL] ?: "gemini-transcribe-1",
            geminiLiveModel = p[Keys.GEMINI_LIVE_MODEL]?.let {
                if (it == "gemini-4-live") "gemini-live-1" else it
            } ?: "gemini-live-1",
            geminiTtsModel = p[Keys.GEMINI_TTS_MODEL] ?: "gemini-3.8-flash-lite-tts",

            openRouterModel = p[Keys.OPENROUTER_MODEL] ?: "openrouter/free",
            openRouterAudioModel = p[Keys.OPENROUTER_AUDIO_MODEL] ?: "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            openRouterTtsModel = p[Keys.OPENROUTER_TTS_MODEL] ?: "hexgrad/kokoro-82m",

            offlineWhisperId = p[Keys.OFFLINE_WHISPER_ID] ?: "whisper_tiny",
            offlinePiperId = when (val rawPiper = p[Keys.OFFLINE_PIPER_ID]) {
                "piper_en_lessac" -> "piper_en_lessac_high"
                "piper_en_amy" -> "piper_en_kristin"
                null -> "piper_hi_priyamvada"
                else -> rawPiper
            },
            ttsVoiceGender = parseEnum(p[Keys.TTS_VOICE_GENDER], TtsVoiceGender.entries.toTypedArray(), TtsVoiceGender.FEMALE),

            voiceMode = parseEnum(p[Keys.VOICE_MODE], VoiceEngineMode.entries.toTypedArray(), VoiceEngineMode.VOICE_TO_TEXT),
            speakIn = parseEnum(p[Keys.SPEAK_IN], SpeakIn.entries.toTypedArray(), SpeakIn.AUTO),
            writeAs = parseEnum(p[Keys.WRITE_AS], WriteAs.entries.toTypedArray(), WriteAs.EXACTLY_AS_SPOKEN),
            voiceStyle = parseEnum(p[Keys.VOICE_STYLE], VoiceStyle.entries.toTypedArray(), VoiceStyle.NEUTRAL),
            hindiLayout = parseEnum(p[Keys.HINDI_LAYOUT], HindiLayout.entries.toTypedArray(), HindiLayout.PHONETIC),
            fixGrammarAsISpeak = p[Keys.FIX_GRAMMAR] ?: true,
            removeFillers = p[Keys.REMOVE_FILLERS] ?: true,
            readRepliesAloud = p[Keys.READ_REPLIES_ALOUD] ?: false,
            vadSensitivity = p[Keys.VAD_SENSITIVITY] ?: 0.50f,
            handsFreeFgsMode = p[Keys.HANDS_FREE_FGS] ?: false,
            typewriterSoundEnabled = p[Keys.TYPEWRITER_SOUND] ?: true,
            ambientVolumeLimit = p[Keys.AMBIENT_VOL_LIMIT] ?: 0.85f,

            offlineOnly = p[Keys.OFFLINE_ONLY] ?: false,
            wifiOnlyDownloads = p[Keys.WIFI_ONLY_DL] ?: false,
            autoFallbackToOffline = p[Keys.AUTO_FALLBACK] ?: true,
            saveRunHistory = p[Keys.SAVE_RUN_HISTORY] ?: true,
            autoLearnCorrections = p[Keys.AUTO_LEARN] ?: true,
            privacyPolicyMarkdown = FlowLoLoConfig.DEFAULT_PRIVACY_POLICY,

            themePreset = parseEnum(p[Keys.THEME_PRESET], KeyboardThemePreset.entries.toTypedArray(), KeyboardThemePreset.MINT_GLASS),
            heightPreset = parseEnum(p[Keys.HEIGHT_PRESET], KeyboardHeightPreset.entries.toTypedArray(), KeyboardHeightPreset.NORMAL),
            quickTourCompleted = p[Keys.TOUR_DONE] ?: false,
            customShortcutIds = p[Keys.SHORTCUT_IDS] ?: "brand_outreach,creator_outreach_dm,follow_up,payment_reminder",
            rkSignatureEnabled = p[Keys.RK_SIG_ENABLED] ?: true,
            activeTemplateFolderId = p[Keys.ACTIVE_TEMPLATE_FOLDER_ID]?.takeIf { it.isNotBlank() },

            voiceCustomSlotId = p[Keys.VOICE_CUSTOM_SLOT_ID]?.takeIf { it.isNotBlank() } ?: SecurePrefs.DEFAULT_CUSTOM_SLOT_ID,
            textCustomSlotId = p[Keys.TEXT_CUSTOM_SLOT_ID]?.takeIf { it.isNotBlank() } ?: SecurePrefs.DEFAULT_CUSTOM_SLOT_ID,
            recentEmojiRetentionHours = normalizeRetentionHours(p[Keys.RECENT_EMOJI_RETENTION_HOURS])
        )
    }

    private fun write(mutable: androidx.datastore.preferences.core.MutablePreferences, s: FlowLoLoSettings) {
        mutable[Keys.SPEECH_PROVIDER] = s.speechProvider.name
        mutable[Keys.LLM_PROVIDER] = s.llmProvider.name
        mutable[Keys.TTS_PROVIDER] = s.ttsProvider.name

        mutable[Keys.GROQ_STT_MODEL] = s.groqSttModel
        mutable[Keys.GROQ_LLM_MODEL] = s.groqLlmModel
        mutable[Keys.GROQ_TTS_MODEL] = s.groqTtsModel
        mutable[Keys.GROQ_TTS_VOICE] = s.groqTtsVoice

        mutable[Keys.GEMINI_MODEL] = s.geminiModel
        mutable[Keys.GEMINI_STT_MODEL] = s.geminiSttModel
        mutable[Keys.GEMINI_LIVE_MODEL] = s.geminiLiveModel
        mutable[Keys.GEMINI_TTS_MODEL] = s.geminiTtsModel

        mutable[Keys.OPENROUTER_MODEL] = s.openRouterModel
        mutable[Keys.OPENROUTER_AUDIO_MODEL] = s.openRouterAudioModel
        mutable[Keys.OPENROUTER_TTS_MODEL] = s.openRouterTtsModel

        mutable[Keys.OFFLINE_WHISPER_ID] = s.offlineWhisperId
        mutable[Keys.OFFLINE_PIPER_ID] = s.offlinePiperId
        mutable[Keys.TTS_VOICE_GENDER] = s.ttsVoiceGender.name

        mutable[Keys.VOICE_MODE] = s.voiceMode.name
        mutable[Keys.SPEAK_IN] = s.speakIn.name
        mutable[Keys.WRITE_AS] = s.writeAs.name
        mutable[Keys.VOICE_STYLE] = s.voiceStyle.name
        mutable[Keys.HINDI_LAYOUT] = s.hindiLayout.name
        mutable[Keys.FIX_GRAMMAR] = s.fixGrammarAsISpeak
        mutable[Keys.REMOVE_FILLERS] = s.removeFillers
        mutable[Keys.READ_REPLIES_ALOUD] = s.readRepliesAloud
        mutable[Keys.VAD_SENSITIVITY] = s.vadSensitivity
        mutable[Keys.HANDS_FREE_FGS] = s.handsFreeFgsMode
        mutable[Keys.TYPEWRITER_SOUND] = s.typewriterSoundEnabled
        mutable[Keys.AMBIENT_VOL_LIMIT] = s.ambientVolumeLimit

        mutable[Keys.OFFLINE_ONLY] = s.offlineOnly
        mutable[Keys.WIFI_ONLY_DL] = s.wifiOnlyDownloads
        mutable[Keys.AUTO_FALLBACK] = s.autoFallbackToOffline
        mutable[Keys.SAVE_RUN_HISTORY] = s.saveRunHistory
        mutable[Keys.AUTO_LEARN] = s.autoLearnCorrections
        mutable[Keys.PRIVACY_POLICY] = s.privacyPolicyMarkdown

        mutable[Keys.THEME_PRESET] = s.themePreset.name
        mutable[Keys.HEIGHT_PRESET] = s.heightPreset.name
        mutable[Keys.TOUR_DONE] = s.quickTourCompleted
        mutable[Keys.SHORTCUT_IDS] = s.customShortcutIds
        mutable[Keys.RK_SIG_ENABLED] = s.rkSignatureEnabled
        val activeFolder = s.activeTemplateFolderId?.trim()?.takeIf { it.isNotEmpty() }
        if (activeFolder != null) {
            mutable[Keys.ACTIVE_TEMPLATE_FOLDER_ID] = activeFolder
        } else {
            mutable.remove(Keys.ACTIVE_TEMPLATE_FOLDER_ID)
        }
        mutable[Keys.VOICE_CUSTOM_SLOT_ID] = s.voiceCustomSlotId.trim().ifBlank { SecurePrefs.DEFAULT_CUSTOM_SLOT_ID }
        mutable[Keys.TEXT_CUSTOM_SLOT_ID] = s.textCustomSlotId.trim().ifBlank { SecurePrefs.DEFAULT_CUSTOM_SLOT_ID }
        mutable[Keys.RECENT_EMOJI_RETENTION_HOURS] = normalizeRetentionHours(s.recentEmojiRetentionHours)
    }
}
