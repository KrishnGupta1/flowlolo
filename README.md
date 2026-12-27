# FlowLoLo — "Speak. It types."

Native Kotlin + Jetpack Compose system-wide Android voice AI keyboard & Companion App, combining:
- **HeliBoard Core** (`libjni_latinime.so`, 16 KB ELF aligned) for instant zero-lag English, Hinglish (`hi-Latn`), and Hindi Phonetic/Inscript typing across all apps
- **Latest Dec 2026 Voice & AI Engines** (Single-Active Toggle, Bring Your Own Free Key + Offline):
  - **Groq** (`whisper-large-v3-turbo`, `whisper-large-v3`, `openai/gpt-oss-20b`, `qwen/qwen3.8-27b`, `llama-3.1-8b-instant`, Orpheus TTS)
  - **OpenRouter Free / Omni** (`openrouter/free`, `google/gemma-4-26b-a4b-it:free`, `google/gemma-4-31b-it:free`, `nvidia/nemotron-3.5-lightning:free`, `nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free`, Kokoro TTS)
  - **Google Gemini & Live** (`gemini-live-1` WebSocket `BidiGenerateContent`, `gemini-4-live`, `gemini-3.5-flash-lite`, `gemini-helium`, `gemini-3.8-flash`, `gemini-4-neon`, `gemini-3.8-flash-lite-tts`)
  - **On-Device Offline AI (`sherpa-onnx` v2.0.4 + `piper-phonemize` v1.6.1)**: Resumable WorkManager downloads for Whisper Tiny/Base/Turbo, Moonshine Tiny, Dolphin Multi-Lang, Silero VAD, and Piper Hindi (Rohan/Priyamvada) & English (Lessac/Amy)
- **NoType-Inspired Speed & Safety**: Ahead chunked transcription (`>= 15s` pauses), `<think>` tag stripping, `verbose_json` hallucination filtering, prompt-echo & shrinkage guards, Personal Dictionary + auto-learning manual corrections, Paper & Ink Studio, and soft acoustic chimes
- **RK Influventa Media Business Mode**: 10 ready creator/brand outreach voice templates with never-auto-send draft previews
- **Android 14/15/16 Compliance**: Keystore `EncryptedSharedPreferences`, Credential-Encrypted model storage, `FOREGROUND_SERVICE_MICROPHONE`, WorkManager `dataSync` notifications, password/incognito lockout, and inline zero-`Popup` Compose IME overlay

## Download APK
Open **Actions → Build, Test, and Publish FlowLoLo APK** or **Releases** on this repository to install the latest signed Debug or Release APK.
