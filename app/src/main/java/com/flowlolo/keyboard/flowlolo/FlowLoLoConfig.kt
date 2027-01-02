package com.flowlolo.keyboard.flowlolo

/**
 * FlowLoLo — central config & domain enums.
 * Sizes are in dp (never px). Colours cover both Mint Glass (PDF UI) & Deep Indigo (PRD v4.0).
 * Tagline: "Speak. It types."
 */
object FlowLoLoConfig {

    // Brand colours (PRD Section 2 + UI Spec PDF)
    const val COLOR_INDIGO = 0xFF1E1B4B
    const val COLOR_INDIGO_SURFACE = 0xFF28245E
    const val COLOR_VIOLET = 0xFF7C3AED
    const val COLOR_VIOLET_SOFT = 0xFFA78BFA
    const val COLOR_LAVENDER = 0xFFF5F3FF
    const val COLOR_MINT = 0xFFE5EEE6
    const val COLOR_MINT_SURFACE = 0xFFF2F7F3
    const val COLOR_HIGHLIGHT_GREEN = 0xFF46745D
    const val COLOR_LISTENING_RED = 0xFFDC2626
    const val COLOR_CARD_BORDER_MINT = 0xFFD0DDD3

    // Keyboard sizes (dp) — PRD Section 4.1 & PDF Page 11
    const val KEY_HEIGHT_DP = 42
    const val KEY_GAP_H_DP = 5
    const val KEY_GAP_V_DP = 6
    const val TOOLBAR_HEIGHT_DP = 44
    const val SUGGESTION_HEIGHT_DP = 34

    const val HEIGHT_COMPACT_DP = 240
    const val HEIGHT_NORMAL_DP = 270 // SwiftKey-proportioned compact default
    const val HEIGHT_LARGE_DP = 320

    enum class TtsVoiceGender(val label: String) {
        FEMALE("Female (Natural)"),
        MALE("Male (Natural)")
    }

    // Toolbar — 5 items, left to right (PRD 4.3 & PDF Page 2)
    enum class ToolbarItem { AI_FIX, TRANSLATE, MIC, TTS, QUICK_SETTINGS }

    val TOOLBAR_ITEMS: List<ToolbarItem> = listOf(
        ToolbarItem.AI_FIX,
        ToolbarItem.TRANSLATE,
        ToolbarItem.MIC, // centre, violet
        ToolbarItem.TTS,
        ToolbarItem.QUICK_SETTINGS
    )

    // Languages at launch
    enum class Language(val code: String, val label: String) {
        ENGLISH("en", "English"),
        HINDI_DEVANAGARI("hi", "हिन्दी"),
        HINGLISH("hi-Latn", "Hinglish")
    }

    // Hindi layout — both supported, default Phonetic
    enum class HindiLayout { PHONETIC, INSCRIPT }

    // Keyboard mode — RK Influventa Media Business vs Normal
    enum class Mode { NORMAL, BUSINESS }

    // Voice mode inside keyboard / companion
    enum class VoiceEngineMode(val label: String) {
        VOICE_TO_TEXT("Typing + cleanup"),
        VOICE_ONLY("Voice-only"),
        ASSISTANT("Assistant"),
        BUSINESS_RK("Creator Templates")
    }

    // Voice styles (PRD 5.2 & PDF Page 5)
    enum class VoiceStyle(val label: String, val promptHint: String) {
        CASUAL("Casual", "Natural relaxed conversational phrasing."),
        NEUTRAL("Neutral", "Clear clean everyday phrasing."),
        FORMAL("Formal", "Polite structured professional phrasing."),
        HINDI_ROMAN("Hindi Roman", "Write natural Hinglish in clean Roman/Latin letters."),
        HINDI_DEVANAGARI("हिंदी देवनागरी", "Write natural Hindi in Devanagari (हिन्दी) script.")
    }

    // Speak-in / Write-as (PRD 5.3)
    enum class SpeakIn(val label: String, val langCode: String) {
        AUTO("Auto (En / Hi)", "auto"),
        HINDI("Hindi / Hinglish", "hi"),
        ENGLISH("English", "en")
    }

    enum class WriteAs(val label: String) {
        EXACTLY_AS_SPOKEN("Exactly as spoken"),
        DEVANAGARI("Hindi (देवनागरी)"),
        HINGLISH_ROMAN("Hinglish (Roman)"),
        ENGLISH_TRANSLATE("English")
    }

    enum class KeyboardThemePreset(val label: String) {
        MINT_GLASS("Mint Glass (Light)"),
        DEEP_INDIGO("Deep Indigo (Dark)"),
        AUTO("Follow System")
    }

    enum class KeyboardHeightPreset(val label: String, val heightDp: Int) {
        COMPACT("Compact", HEIGHT_COMPACT_DP),
        NORMAL("Normal", HEIGHT_NORMAL_DP),
        LARGE("Large", HEIGHT_LARGE_DP)
    }

    // Active provider slots — strictly one active per slot (Single-Active Toggle, PRD 6.2)
    enum class SpeechProvider(val label: String, val isOnline: Boolean) {
        GROQ("Groq Whisper v3", true),
        GEMINI_LIVE("Gemini Live (WebSocket)", true),
        GEMINI_REST("Google Gemini Audio", true),
        OPENROUTER_OMNI("OpenRouter Omni Free", true),
        CUSTOM_OPENAI("Custom / Sarvam / Local URL", true),
        OFFLINE_WHISPER("On-Device Whisper / Sherpa", false),
        ANDROID_SYSTEM("Android Built-in Speech", false);

        val shortLabel: String
            get() = when (this) {
                GROQ -> "Groq Whisper"
                GEMINI_LIVE -> "Gemini Live"
                GEMINI_REST -> "Gemini Audio"
                OPENROUTER_OMNI -> "OpenRouter"
                CUSTOM_OPENAI -> "Custom STT"
                OFFLINE_WHISPER -> "Offline Voice"
                ANDROID_SYSTEM -> "Live Speech"
            }
    }

    enum class LlmProvider(val label: String, val isOnline: Boolean) {
        GROQ("Groq (Fast Free Tier)", true),
        OPENROUTER("OpenRouter (:free Models)", true),
        GEMINI("Google Gemini API", true),
        CUSTOM_OPENAI("Custom OpenAI-Compatible", true),
        OFFLINE_PASSTHROUGH("Local Heuristic Only", false)
    }

    enum class TtsProvider(val label: String, val isOnline: Boolean) {
        OFFLINE_PIPER("On-Device Studio (Kokoro / Supertonic / Piper)", false),
        ANDROID_SYSTEM("Android System TTS", false),
        GROQ_ORPHEUS("Groq Orpheus TTS", true),
        GEMINI_TTS("Gemini Flash TTS", true),
        OPENROUTER_TTS("OpenRouter Audio TTS", true),
        MUTE("Mute / Off", false)
    }

    // Public community link only (no private phone numbers or emails displayed in app)
    const val RK_WHATSAPP_GROUP_URL = "https://chat.whatsapp.com/ISbg7Ma81I8GgkPM6Np7TM?s=cl&p=a&iam=2"
    const val RK_SOCIAL = "@rkinfluventamedia"
    const val APP_REFERER_URL = "https://github.com/KrishnGupta1/flowlolo"

    const val GROQ_CONSOLE_URL = "https://console.groq.com/keys"
    const val OPENROUTER_KEYS_URL = "https://openrouter.ai/keys"
    const val GEMINI_KEYS_URL = "https://aistudio.google.com/apikey"

    const val DEFAULT_PRIVACY_POLICY = """# FlowLoLo Privacy Policy

**Built for every Android user — private by architecture.**

1. **Zero Ads, Zero Trackers, Zero Keystroke Logging**: FlowLoLo contains no advertising SDKs, no third-party analytics, and never uploads or tracks what you type or copy.
2. **Automatic Password, OTP & Incognito Lock**: Whenever you tap a password, PIN, OTP, or Incognito field, FlowLoLo immediately blocks microphone access, pauses AI calls, and disables clipboard/vocabulary history. Search fields (like YouTube and browsers) stay voice-enabled cleanly.
3. **100% Local Offline Speech & Voices**: Downloaded Whisper, Moonshine, Dolphin, Kokoro, Kitten, Supertonic, and Piper voices stay strictly inside your phone's private encrypted app storage (`filesDir/flowlolo_models`) and work with zero internet.
4. **Your Own API Keys Only (Encrypted On-Device)**: If you optionally add a Groq, OpenRouter, Google Gemini, Custom OpenAI-compatible, or Klipy GIF key, it is encrypted via Android Keystore (`EncryptedSharedPreferences`) and sent strictly to that provider when you use the feature.
5. **No Personal Contact Data Exposed**: FlowLoLo never requires your phone number or account login. You can delete clipboard items, recent emojis, custom words, or all saved keys in one tap inside Settings anytime."""
}
