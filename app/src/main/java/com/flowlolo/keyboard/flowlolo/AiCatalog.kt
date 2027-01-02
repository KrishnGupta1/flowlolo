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
        ModelOption("whisper-large-v3-turbo", "Whisper Large v3 Turbo ★ Recommended", "216x RT · FREE", "Fastest accurate Hindi, Hinglish & English dictation."),
        ModelOption("whisper-large-v3", "Whisper Large v3 · Max Accuracy", "189x RT · HIGH ACC", "Highest multilingual Devanagari accuracy & translation.")
    )

    val GROQ_LLM_MODELS = listOf(
        ModelOption("openai/gpt-oss-20b", "GPT-OSS 20B ★ Recommended", "1000 t/s · FREE", "Ultra-low-latency grammar cleanup, Hinglish fix & smart drafts."),
        ModelOption("qwen/qwen3.8-27b", "Qwen 3.8 27B", "450 t/s · HINDI+EN", "Top-tier Hinglish ↔ English ↔ Hindi translation & rewriting."),
        ModelOption("openai/gpt-oss-120b", "GPT-OSS 120B", "500 t/s · PRO FREE", "Deepest free reasoning for long emails, replies & posts.")
    )

    val GROQ_TTS_VOICES = listOf(
        ModelOption("hannah", "Hannah (Warm Female) ★", "Orpheus v1", "Warm conversational studio female English voice."),
        ModelOption("troy", "Troy (Natural Male) ★", "Orpheus v1", "Clear, natural male studio English readback."),
        ModelOption("diana", "Diana (Expressive Female)", "Orpheus v1", "Bright expressive English voice."),
        ModelOption("daniel", "Daniel (Studio Male)", "Orpheus v1", "Crisp neutral editorial male voice.")
    )

    val OPENROUTER_LLM_MODELS = listOf(
        ModelOption("openrouter/free", "OpenRouter Auto (:free) ★ Recommended", "AUTO FREE", "Automatically picks the healthiest $0 text model available."),
        ModelOption("google/gemma-4-26b-a4b-it:free", "Gemma 4 26B A4B (:free)", "FREE · FAST", "Fast MoE open weights with strong Hindi/English polish."),
        ModelOption("google/gemma-4-31b-it:free", "Gemma 4 31B (:free)", "FREE · QUALITY", "High-quality writing & translation on zero-cost tier."),
        ModelOption("nvidia/nemotron-3.5-lightning:free", "Nemotron 3.5 Lightning (:free)", "FREE · LOW LAT", "Sub-second text cleanup and quick edits."),
        ModelOption("nvidia/nemotron-3.5-super-vl:free", "Nemotron 3.5 Super (:free)", "FREE · PRO", "Flagship free reasoning & long-form drafts.")
    )

    val OPENROUTER_AUDIO_MODELS = listOf(
        ModelOption("nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free", "Nemotron 3 Nano Omni (:free) ★", "FREE AUDIO", "Direct free speech-to-text + understanding over audio."),
        ModelOption("openrouter/free", "OpenRouter Auto Audio Fallback", "FALLBACK", "Automatic free router when Omni queue is busy.")
    )

    val OPENROUTER_TTS_MODELS = listOf(
        ModelOption("hexgrad/kokoro-82m", "Kokoro 82M (Female & Male) ★", "OPEN TTS", "Fast human voice (`hf_alpha`/`hm_omega` Hindi, `af_heart`/`am_adam` EN)."),
        ModelOption("google/gemini-3.8-flash-lite-tts", "Gemini 3.8 Flash Lite TTS", "EXPRESSIVE", "Multilingual expressive Hindi/Hinglish/English speech.")
    )

    val GEMINI_STT_MODELS = listOf(
        ModelOption("gemini-transcribe-1", "Gemini Transcribe 1 ★ Recommended", "STT · ACCURATE", "Dedicated low-error Hinglish, Hindi & English speech recognition."),
        ModelOption("gemini-helium", "Gemini Helium", "ULTRA-FAST", "Streamlined fast multimodal voice transcription."),
        ModelOption("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "FAST · FREE", "High-quota lightweight multimodal audio transcription.")
    )

    val GEMINI_LLM_MODELS = listOf(
        ModelOption("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite ★ Recommended", "FAST · FREE", "Quickest Gemini model for inline keyboard grammar & cleanup."),
        ModelOption("gemini-helium", "Gemini Helium", "ULTRA-FAST", "Ultra-low-latency voice formatting, Hinglish & quick rewrites."),
        ModelOption("gemini-4-neon", "Gemini 4 Neon", "SMART", "Next-gen fast reasoning, translations & campaign drafts."),
        ModelOption("gemini-3.8-flash", "Gemini 3.8 Flash", "BALANCED", "Excellent Hinglish, Devanagari & assistant quality."),
        ModelOption("gemini-4-carbon", "Gemini 4 Carbon", "PRO", "Deepest reasoning for long proposals and creative writing.")
    )

    val GEMINI_LIVE_MODELS = listOf(
        ModelOption("gemini-live-1", "Gemini Live 1 ★ Recommended", "REALTIME WS", "Official Dec 2026 realtime WebSocket streaming voice."),
        ModelOption("gemini-transcribe-live-1", "Gemini Transcribe Live 1", "100MS STREAM", "Dedicated word-by-word streaming Hindi/Hinglish dictation."),
        ModelOption("gemini-live-duplex-1", "Gemini Live Duplex 1", "DUPLEX ASSIST", "Natural conversational Assistant voice replies in realtime."),
        ModelOption("gemini-4-live-translate", "Gemini 4 Live Translate", "LIVE TRANSLATE", "Real-time bidirectional voice translation.")
    )

    val GEMINI_TTS_MODELS = listOf(
        ModelOption("gemini-3.8-flash-lite-tts", "Gemini 3.8 Flash-Lite TTS ★", "HINDI+EN", "Natural native Hindi, Hinglish & English Female (Aoede) / Male (Charon) voices."),
        ModelOption("gemini-3.8-flash-tts", "Gemini 3.8 Flash TTS", "STUDIO", "Richer expressive studio female & male voice output.")
    )

    val GEMINI_TTS_VOICES = listOf(
        ModelOption("Aoede", "Aoede (Natural Female) ★", "GEMINI 3.8", "Warm, natural Hindi, Hinglish & English female voice."),
        ModelOption("Kore", "Kore (Crisp Female)", "GEMINI 3.8", "Bright articulated female readback."),
        ModelOption("Charon", "Charon (Rich Male) ★", "GEMINI 3.8", "Deep natural Hindi, Hinglish & English male voice."),
        ModelOption("Puck", "Puck (Conversational Male)", "GEMINI 3.8", "Friendly everyday male speaker.")
    )

    data class CustomPreset(
        val name: String,
        val endpoint: String,
        val model: String,
        val notes: String,
        val defaultHeader: String = "",
        val id: String = "custom_${name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}",
        val sttModel: String = ""
    )

    val CUSTOM_PRESETS = listOf(
        CustomPreset(
            id = "custom_groq",
            name = "Groq OpenAI",
            endpoint = "https://api.groq.com/openai/v1",
            model = "openai/gpt-oss-20b",
            sttModel = "whisper-large-v3-turbo",
            notes = "OpenAI-compatible ultra-fast Groq endpoint"
        ),
        CustomPreset(
            id = "custom_sarvam",
            name = "Sarvam AI (Indic)",
            endpoint = "https://api.sarvam.ai/v1",
            model = "sarvam-m",
            sttModel = "saarika:v2.5",
            notes = "Indian languages & Hinglish API"
        ),
        CustomPreset(
            id = "custom_together",
            name = "Together AI",
            endpoint = "https://api.together.xyz/v1",
            model = "Qwen/Qwen2.5-72B-Instruct-Turbo",
            sttModel = "openai/whisper-large-v3",
            notes = "OpenAI-compatible open-weights cloud inference"
        ),
        CustomPreset(
            id = "custom_openai",
            name = "OpenAI Official",
            endpoint = "https://api.openai.com/v1",
            model = "gpt-4o-mini",
            sttModel = "whisper-1",
            notes = "Official OpenAI chat & Whisper endpoint"
        ),
        CustomPreset(
            id = "custom_openrouter",
            name = "OpenRouter API",
            endpoint = "https://openrouter.ai/api/v1",
            model = "openrouter/free",
            sttModel = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free",
            notes = "Unified OpenAI-compatible free & pro model router"
        ),
        CustomPreset(
            id = "custom_ollama",
            name = "Local Ollama / LM Studio",
            endpoint = "http://127.0.0.1:11434/v1",
            model = "gemma4:latest",
            sttModel = "whisper-1",
            notes = "Local on-LAN / on-device OpenAI API"
        )
    )

    fun findCustomPresetById(id: String): CustomPreset? =
        CUSTOM_PRESETS.firstOrNull { it.id == id }
}
