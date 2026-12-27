package com.flowlolo.keyboard.flowlolo

data class ModelOption(
    val id: String,
    val label: String,
    val badge: String,
    val notes: String
)

/**
 * Verified December 2026 catalogs for Groq, OpenRouter Free/Omni, Google Gemini + Live, and Piper/Sherpa.
 * Deprecated legacy models (e.g. gemini-2.5-flash) are intentionally omitted.
 */
object AiCatalog {

    val GROQ_STT_MODELS = listOf(
        ModelOption("whisper-large-v3-turbo", "Whisper Large v3 Turbo", "216x RT · FREE", "Fastest accurate Hindi, Hinglish & English dictation."),
        ModelOption("whisper-large-v3", "Whisper Large v3", "189x RT · HIGH ACC", "Maximum multilingual accuracy & direct English translation.")
    )

    val GROQ_LLM_MODELS = listOf(
        ModelOption("openai/gpt-oss-20b", "GPT-OSS 20B", "1000 t/s · FREE", "Ultra-low-latency cleanup, grammar fix & smart drafts."),
        ModelOption("llama-3.1-8b-instant", "Llama 3.1 8B Instant", "560 t/s · FREE", "Lightweight rapid formatting and cleanup."),
        ModelOption("qwen/qwen3.8-27b", "Qwen 3.8 27B", "450 t/s · HINDI+EN", "Strong Hinglish, translation & RK agency drafts."),
        ModelOption("llama-3.3-70b-versatile", "Llama 3.3 70B Versatile", "280 t/s · PRO", "Best reasoning for complex emails and client briefs."),
        ModelOption("openai/gpt-oss-120b", "GPT-OSS 120B", "500 t/s · FLAGSHIP", "Highest quality open-weights assistant generation.")
    )

    val GROQ_TTS_VOICES = listOf(
        ModelOption("troy", "Troy (Warm Male)", "Orpheus v1", "Clear natural English voice."),
        ModelOption("hannah", "Hannah (Crisp Female)", "Orpheus v1", "Warm conversational English voice."),
        ModelOption("daniel", "Daniel (Studio)", "Orpheus v1", "Neutral editorial readback."),
        ModelOption("diana", "Diana (Bright)", "Orpheus v1", "Expressive English delivery.")
    )

    val OPENROUTER_LLM_MODELS = listOf(
        ModelOption("openrouter/free", "OpenRouter Auto (:free)", "AUTO FREE", "Automatically picks the healthiest available zero-cost model."),
        ModelOption("google/gemma-4-26b-a4b-it:free", "Gemma 4 26B A4B (:free)", "FREE · FAST", "MoE speed with strong multilingual Hindi/English polish."),
        ModelOption("google/gemma-4-31b-it:free", "Gemma 4 31B (:free)", "FREE · QUALITY", "High-quality writing & translation on zero-cost tier."),
        ModelOption("nvidia/nemotron-3.5-lightning:free", "Nemotron 3.5 Lightning (:free)", "FREE · LOW LAT", "Sub-second text cleanup and quick edits."),
        ModelOption("nvidia/nemotron-3.5-super-vl:free", "Nemotron 3.5 Super (:free)", "FREE · PRO", "Flagship free reasoning & long-form drafts.")
    )

    val OPENROUTER_AUDIO_MODELS = listOf(
        ModelOption("nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free", "Nemotron 3 Nano Omni (:free)", "$0 AUDIO", "Direct free speech-to-text + understanding over audio."),
        ModelOption("openrouter/free", "OpenRouter Auto Audio Fallback", "FALLBACK", "Automatic fallback when Omni queue is busy.")
    )

    val OPENROUTER_TTS_MODELS = listOf(
        ModelOption("hexgrad/kokoro-82m", "Kokoro 82M (Natural)", "OPEN TTS", "Fast studio speech synthesis (`hf_alpha` Hindi / `af_heart` EN)."),
        ModelOption("google/gemini-3.8-flash-lite-tts", "Gemini 3.8 Flash Lite TTS", "EXPRESSIVE", "Multilingual expressive Hindi/Hinglish/English speech.")
    )

    val GEMINI_LLM_MODELS = listOf(
        ModelOption("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "FAST · FREE", "Quickest Gemini model for inline keyboard cleanup."),
        ModelOption("gemini-helium", "Gemini Helium", "ULTRA-FAST", "Streamlined low-latency voice formatting & edits."),
        ModelOption("gemini-3.8-flash", "Gemini 3.8 Flash", "BALANCED", "Excellent Hinglish, Devnagari & assistant quality."),
        ModelOption("gemini-4-neon", "Gemini 4 Neon", "SMART", "Next-gen fast reasoning & RK campaign drafts."),
        ModelOption("gemini-4-carbon", "Gemini 4 Carbon", "PRO", "Deepest reasoning for long proposals and briefs.")
    )

    val GEMINI_LIVE_MODELS = listOf(
        ModelOption("gemini-live-1", "Gemini Live 1 (Realtime WS)", "REALTIME", "Open-bidi low-latency live voice transcription & assistant."),
        ModelOption("gemini-4-live", "Gemini 4 Live", "LIVE PRO", "Flagship realtime streaming voice + translation."),
        ModelOption("gemini-transcribe-live-1", "Gemini Transcribe Live", "STT STREAM", "Dedicated high-accuracy streaming Hindi/EN dictation.")
    )

    val GEMINI_TTS_MODELS = listOf(
        ModelOption("gemini-3.8-flash-lite-tts", "Gemini 3.8 Flash-Lite TTS", "HINDI+EN", "Natural native Hindi, Hinglish & English audio synthesis."),
        ModelOption("gemini-3.8-flash-tts", "Gemini 3.8 Flash TTS", "STUDIO", "Richer expressive voice output.")
    )

    data class CustomPreset(val name: String, val endpoint: String, val model: String, val notes: String)
    val CUSTOM_PRESETS = listOf(
        CustomPreset("Groq OpenAI URL", "https://api.groq.com/openai/v1", "openai/gpt-oss-20b", "OpenAI-compatible Groq endpoint"),
        CustomPreset("Sarvam AI (Indic)", "https://api.sarvam.ai/v1", "sarvam-m", "Indian languages & Hinglish API"),
        CustomPreset("Local Ollama / LM Studio", "http://127.0.0.1:11434/v1", "gemma4:latest", "Local on-LAN / on-device OpenAI API")
    )
}
