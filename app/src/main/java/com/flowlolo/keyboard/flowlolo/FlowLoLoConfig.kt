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

    const val HEIGHT_COMPACT_DP = 270
    const val HEIGHT_NORMAL_DP = 300 // default
    const val HEIGHT_LARGE_DP = 330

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
        BUSINESS_RK("RK Business")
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
        ANDROID_SYSTEM("Android Built-in Speech", false)
    }

    enum class LlmProvider(val label: String, val isOnline: Boolean) {
        GROQ("Groq (Fast Free Tier)", true),
        OPENROUTER("OpenRouter (:free Models)", true),
        GEMINI("Google Gemini API", true),
        CUSTOM_OPENAI("Custom OpenAI-Compatible", true),
        OFFLINE_PASSTHROUGH("Local Heuristic Only", false)
    }

    enum class TtsProvider(val label: String, val isOnline: Boolean) {
        OFFLINE_PIPER("On-Device Piper TTS", false),
        ANDROID_SYSTEM("Android System TTS", false),
        GROQ_ORPHEUS("Groq Orpheus TTS", true),
        GEMINI_TTS("Gemini Flash TTS", true),
        OPENROUTER_TTS("OpenRouter Audio TTS", true),
        MUTE("Mute / Off", false)
    }

    // Support & RK Identity (PRD Section 2 & PDF Page 15)
    const val SUPPORT_EMAIL = "guptakrishn258@gmail.com"
    const val RK_WHATSAPP = "+91 6205557860"
    const val RK_EMAIL = "rk.influventa.media@gmail.com"
    const val RK_WEBSITE = "https://rk-influventa-media.pages.dev/"
    const val RK_SOCIAL = "@rkinfluventamedia"

    const val GROQ_CONSOLE_URL = "https://console.groq.com/keys"
    const val OPENROUTER_KEYS_URL = "https://openrouter.ai/keys"
    const val GEMINI_KEYS_URL = "https://aistudio.google.com/apikey"

    const val DEFAULT_PRIVACY_POLICY = """# FlowLoLo Privacy Policy

**Speak. It types. Your words stay yours.**

1. **Zero Tracking & Zero Telemetry**: FlowLoLo contains no ad SDKs, no analytics trackers, and never uploads keystrokes, passwords, or private clipboard entries.
2. **Password & Incognito Safety**: Whenever you focus a password, PIN, or incognito input field, FlowLoLo immediately hides microphone voice capture, stops AI processing, and pauses clipboard/vocabulary learning.
3. **Offline Mode First**: Downloaded Whisper & Piper speech models run 100% locally inside private Credential-Encrypted storage on your phone with zero internet traffic.
4. **Bring Your Own Key (BYOK)**: When online AI engines (Groq, OpenRouter, Gemini, or your Custom endpoint) are active, requests go straight from your device to the provider you choose using your own API key encrypted with Android Keystore (`EncryptedSharedPreferences`).
5. **Local Corrections & Run Log**: Dictation stats and personal corrections stay strictly on-device and can be exported or wiped anytime from Settings.
"""
}
