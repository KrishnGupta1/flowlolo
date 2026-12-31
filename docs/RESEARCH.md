# FlowLoLo — Research, Libraries, Models & Skills (`docs/RESEARCH.md`)

**Date:** 2026-12-31  
**Policy:** Verified online from official documentation, `skills.sh`, and GitHub REST APIs during Phase 1 audit. No memory-only claims.

---

## 1. Coding Agent Skills & Antigravity Marketplace / MCP Ecosystem

Installed ONLY `find-skills` in `.agents/skills/find-skills/SKILL.md` (upstream `vercel-labs/skills`, fetched cleanly because `npm` DNS is sandbox-blocked). Zero additional skills or plugins installed pending owner confirmation.

| Item | Type | Source | Popularity / Metrics | Security Audits | Benefit (फ़ायदा) | Risk (जोखिम) |
|---|---|---|---|---|---|---|
| **find-skills** *(Installed)* | Agent Skill | `vercel-labs/skills` | **5.0M** installs · **45,891** GitHub stars · MIT | Official Vercel | Automatically discovers trusted workflow skills | Read skill instructions carefully before installing anything new |
| **android/skills** (`jetpack-compose-performance`, `anr-audit-and-fix`, `adaptive`, `edge-to-edge`, `android-permissions-security`, `android-intent-security`, `android-jni-security`, `testing-setup`, `r8-analyzer`, `litert-lm`) | Official Android Pack | `github.com/android/skills` | **11,242** GitHub stars · Apache-2.0 *(via Android CLI)* | Official Google Android Team | Direct Jetpack Compose perf, ANR fixes, edge-to-edge, security intents, R8, LiteRT-LM guidance | Verified official repo; low risk |
| **ui-ux-pro-max** | Agent Skill | `nextlevelbuilder/ui-ux-pro-max-skill` | **542.6K** installs · **177,018** stars · MIT | Gen Pass · Socket Pass · Snyk Pass | Helps structure clean Material/spacing hierarchy | Must override any web-like card tendencies with strict Material 3 IME rules |
| **frontend-design** | Agent Skill | `anthropics/skills` | **1.3M** installs · **213,915** stars | Gen Pass · Socket Pass · Snyk Pass | Polished layout discipline | Geared toward web UIs unless constrained by Android XML/Compose |
| **systematic-debugging** | Agent Skill | `obra/superpowers` | **393.7K** installs · **346,402** stars · MIT | Gen Pass · Socket Pass · Snyk Pass | Enforces 1 root-cause reproduction before fixes | Low risk |
| **verification-before-completion** | Agent Skill | `obra/superpowers` | **331.1K** installs · **346,402** stars · MIT | Gen Pass · Socket Pass · Snyk Pass | Prevents false "done" without command output | Low risk |
| **test-driven-development** | Agent Skill | `obra/superpowers` | **317.0K** installs · **346,402** stars · MIT | Gen Pass · Socket Pass · Snyk Pass | Failing test before fix | Slows rapid UI layout tweaks if over-applied |
| **cursor-kotlin-android-rules** | Agent Skill | `flagstonealder691/kotlin-compose-android-kit` | **7.9K** installs | Gen Pass · Socket Pass · Snyk Pass | Kotlin/Compose strict error handling | Contains extra JS/TS helper references irrelevant to Gradle |
| **security-review** | Agent Skill | `github/awesome-copilot` | **6.4K** installs · **42.5K** stars | Gen Pass · Socket Pass · **Snyk Fail** | Security audit prompts | **Snyk Fail** warning; inspect manually before using |
| **code-quality-scan** (`MASVS-CODE`) | Agent Skill | `dweinstein/mobile-security-skills` | **47** installs · **65** stars | Gen Pass · Socket Pass · **Snyk Warn** | OWASP MASVS-CODE checklists | Very low installs (<100) + Snyk Warn; verify every rule manually |
| **mobile-security** | Agent Skill | `kalshamsi/claude-security-skills` | **34** installs · **1** star | Gen Pass · Socket Pass · Snyk Pass | OWASP Mobile Top 10 checklist | **High caution:** 34 installs & 1 GitHub star |
| **android-dev-standards** / **android-view-compose-interop** | Agent Skills | `polaralias` / `vennamprasad` | **1** install each | Pass | Basic rules | **Avoid:** unvetted (1 install) |
| **sleek-design-mobile-apps** | Agent Skill | `sleekdotdesign/agent-skills` | **13** installs · **611** stars | **Snyk Fail** | Design prompt | **Skip:** Snyk Fail + needs paid Pro API key |
| **GitHub Plugin** *(Connected)* | Antigravity Plugin | Antigravity Official | Connected (`KrishnGupta1`) | Official | Releases, PRs, CI run checks | Needs token hygiene |
| **Firebase Plugin / MCP** | Marketplace Plugin | Google Official (`agy plugin install firebase`) | Official | Official | Inspect Crashlytics, auth, rules later if adopted | Not needed until telemetry/Firebase is explicitly approved |
| **Context7 MCP** | MCP Server | `upstash/context7` | **67,197** GitHub stars · MIT | Open source | Pulls live version-exact Jetpack/AndroidX/Kotlin docs | Sends library queries to Context7 endpoint |
| **Mobile MCP** | MCP Server | `mobile-next/mobile-mcp` | **11,727** GitHub stars · Apache-2.0 | Open source | Automates UI taps/screenshots on real ADB-connected phone or emulator | Works only when user's machine/phone is attached over ADB (not remote cloud VM) |

**References:**
- Antigravity Marketplace Docs: https://antigravity.google/docs/marketplace/
- Antigravity MCP Docs: https://antigravity.google/docs/mcp/
- Android Official Agent Skills: https://developer.android.com/tools/agents/android-skills

---

## 2. Official Android IME, UI & Emoji2 Standards

| Question | Official Links Opened | Date | Decision |
|---|---|---|---|
| **IME Lifecycle & Security Rules?** | https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method | 2026-12-31 | Follow `onStartInput` / `onStartInputView` cleanly, keep IME service protected by `android.permission.BIND_INPUT_METHOD`, commit live dictation via `setComposingText` + single `commitText` / `finishComposingText`, never block main thread with disk/model init. |
| **Adaptive UI & Material 3 Sizing?** | https://developer.android.com/design/ui<br>https://developer.android.com/develop/adaptive-apps/guides/use-window-size-classes | 2026-12-31 | Use `currentWindowAdaptiveInfo().windowSizeClass` (`Compact < 600dp`, `Medium 600-840dp`, `Expanded >= 840dp`), keep `48dp+` touch targets, support 200% font scale, never lock orientation. |
| **Official Emoji Picker Library?** | https://developer.android.com/jetpack/androidx/releases/emoji2<br>https://developer.android.com/develop/ui/views/text-and-emoji/emoji-picker | 2026-12-31 | Latest stable: `androidx.emoji2:emoji2-emojipicker:1.7.0` (Apache-2.0, `minSdk 24`; `1.7.0` released 2026-09-23). Avoid stacking custom drawer + HeliBoard XML `EmojiPalettesView`. Add offline English/Hinglish keyword mapping alongside sticky variants/recents. |

---

## 3. Speech-to-Text (STT), LLM Rewrite, TTS & On-Device Models (Verified Dec 31, 2026)

| Category | Provider / Model | Verified Facts, Pricing & Version (Dec 31, 2026) | License | Source Opened | Decision / Recommendation |
|---|---|---|---|---|---|
| **Online STT (Groq)** | `whisper-large-v3-turbo` / `whisper-large-v3` | `whisper-large-v3-turbo` ($0.04/hr, 216x RT, **transcription only — no `/translations` support**); `whisper-large-v3` ($0.111/hr, 189x RT, supports `/translations`). Developer free tier rate-limited; up to 25 MB free / 100 MB dev. | Proprietary API | https://console.groq.com/docs/speech-to-text | Keep `whisper-large-v3-turbo` as primary online STT; never send `translate` task to turbo unless switching to `whisper-large-v3` or LLM translate step. |
| **Online STT (Indic)** | Sarvam `saaras:v4` | **₹100 free signup credits** (never expire), then **₹0.49/min** (PAYG, billed per sec). **23 languages** (22 Indic + Indian/Global English). 5 modes: `transcribe`, `translate`, `verbatim`, `translit` (Roman Hinglish!), `codemix` (Hindi+English!). Up to 50 keyterms; 30s REST / streaming WS. (`saaras:v2.5` deprecated). | Proprietary API | https://docs.sarvam.ai/api/getting-started/models/saaras<br>https://docs.sarvam.ai/api/getting-started/pricing | **Ask owner before adding** (`AGENTS.md` Sec 16: share exact ₹100 free + ₹0.49/min cost first). Ideally suited for Hinglish `codemix`/`translit`. |
| **Online Live / Gemini** | `gemini-live-1`, `gemini-live-duplex-1`, `gemini-4-live-translate`, `gemini-transcribe-1`, `gemini-3.5-transcribe`, `gemini-3.8-flash-tts`, `gemini-3.8-flash-lite-tts`, `gemini-3.5-flash-lite`, `gemini-4-neon`, `gemini-helium` | `gemini-live-1` GA Dec 16, 2026 (`gemini-3.1-flash-live-preview` legacy). **`gemini-2.5-flash` and `gemini-4-argon` DEPRECATED / unavailable in UI**. Free & paid developer tiers on AI Studio. | Proprietary API | https://aistudio.google.com/docs/models | Keep `gemini-3.5-flash-lite` / `gemini-helium` / `gemini-4-neon` / `gemini-live-1` / `gemini-transcribe-1` / `gemini-3.8-flash-lite-tts`; move API keys off query `?key=` onto headers where REST allows. |
| **Online LLM (Groq)** | `openai/gpt-oss-20b` (1000 t/s), `openai/gpt-oss-120b` (500 t/s), `qwen/qwen3.8-27b` | `llama-3.1-8b-instant` & `llama-3.3-70b-versatile` moved Enterprise-only / deprecated from free defaults (`AGENTS.md` Sec 4 + GroqDocs). | Proprietary / Open-weight API | https://console.groq.com/docs/models | Default to `openai/gpt-oss-20b` / `openai/gpt-oss-120b` and fetch `/openai/v1/models` dynamically. |
| **Online OpenRouter** | `openrouter/free` | Smart free router (`0` token cost across active free variants incl. Gemma 4, Nemotron 3.5, Inworld/Fish Audio variants). | Mixed / Router API | https://openrouter.ai/openrouter/free | Keep `openrouter/free` + live `/api/v1/models` filter. |
| **Online TTS** | Groq Orpheus (`canopylabs/orpheus-v1-english`) vs Gemini `3.8` TTS vs Sarvam `bulbul:v4-flash` | Groq Orpheus supports **English & Arabic ONLY** (no Hindi; `playai-tts` retired). Sarvam `bulbul:v4-flash` costs **₹2.00 / 1,000 chars** (₹100 free credits; 11 Indic languages, 200+ personas). Gemini `3.8-flash-lite-tts` supports Hindi/English. | Proprietary APIs | https://console.groq.com/docs/text-to-speech<br>https://docs.sarvam.ai/api/getting-started/pricing | Never advertise Groq Orpheus for Hindi text; use Android SystemTTS (after Roman->Devanagari step) or Gemini TTS / approved Sarvam Bulbul. |
| **Offline STT** | `sherpa-onnx` (`whisper-tiny`, `whisper-base`, `dolphin-base-ctc-multi-lang-int8`, `moonshine-tiny-en-quantized`), `AI4Bharat IndicConformer`, `talkxo/sangam-onnx` | `dolphin-base-ctc-multi-lang-int8-2025-04-02` (80.6 MB tar.bz2) **DOES support Hindi (`hi`)**, Bengali, Tamil, Telugu, Gujarati, Marathi, etc. AI4Bharat `IndicConformer` is **MIT** (~140-200 MB int8 per lang ONNX). **`talkxo/sangam-onnx` license could NOT be confirmed online (page unavailable/unverified)** -> **DO NOT SHIP** per `AGENTS.md` Sec 4! | `sherpa-onnx`: Apache-2.0; `IndicConformer`: MIT; `sangam-onnx`: **UNKNOWN** | https://github.com/k2-fsa/sherpa-onnx/discussions/3199<br>https://huggingface.co/ai4bharat/indic-conformer-600m-multilingual | Benchmark Whisper tiny/base/small int8, Dolphin int8, & AI4Bharat IndicConformer on 20 real clips in Phase 2/4 before claiming `"Best"`. Skip `sangam-onnx` until license verified. |
| **Offline TTS & License Audit** | HeliBoard base vs `espeak-ng` / `piper-phonemize` vs `Supertonic 3` vs `Kokoro-82M` vs Android `TextToSpeech` | HeliBoard files in repo are **GPL-3.0-only**. `piper-phonemize:v1.6.1` wraps `espeak-ng` = **GPL-3.0-or-later** (`sherpa-onnx` upstream removed `espeak-ng` in PR `#4055`). `Supertone/supertonic-3`: **BigScience Open RAIL-M**, 99M params, supports **31 languages INCLUDING `hi` Hindi**! `hexgrad/Kokoro-82M`: **Apache-2.0**, 82M params, 8 langs (note Python G2P uses `espeak-ng` fallback). | Mixed (`GPL-3.0` vs `OpenRAIL-M` vs `Apache-2.0`) | https://github.com/k2-fsa/sherpa-onnx/issues/3731<br>https://huggingface.co/Supertone/supertonic-3<br>https://huggingface.co/hexgrad/Kokoro-82M | **Flag for Owner:** Current repo is already GPL-3.0 due to HeliBoard base + `piper-phonemize`. If moving away from GPL later or slimming APK size, default offline TTS to built-in Android `TextToSpeech` (`0 MB`) + benchmark Supertonic 3 / Kokoro! |
| **Offline Translation & Tiny LLM** | `IndicTrans2 200M distilled` & `LiteRT-LM` (`Qwen3 0.6B`, `Gemma 3 1B`, `Gemma 4 E2B`) | `IndicTrans2 200M` (~330 MB/dir) is **MIT** license. `com.google.ai.edge.litertlm:litertlm-android` (`0.11.0+`, Dec 2026) runs `.litertlm` on Android 7+. | MIT (`IndicTrans2`) / Apache-2.0 (`LiteRT-LM` runtime) | https://developers.google.com/edge/litert-lm/android<br>https://aikosh.indiaai.gov.in/ | Optional user downloads later (Phase 4) after testing Hindi accuracy and RAM fit (3-4 GB vs 8 GB phones). |

---

## 4. Mobile Security Standard (OWASP MASVS)

| Standard / Knowledge Item | Link Opened | Date | Audit Applicability |
|---|---|---|---|
| **OWASP MASVS Controls** (`MASVS-STORAGE`, `MASVS-CRYPTO`, `MASVS-PLATFORM-1`, `MASVS-NETWORK`, `MASVS-CODE`) | https://mas.owasp.org/MASVS/<br>https://mas.owasp.org/MASVS/controls/MASVS-PLATFORM-1/ | 2026-12-31 | Used for manifest check (`allowBackup=false`, minimal exported components), KeyStore encryption, R8 release builds, HTTPS enforcement. |
| **Improper Use of the Clipboard (`MASWE-0030`) & Keyboard Cache (`MASTG-KNOW-0055`)** | https://mas.owasp.org/MASWE/MASVS-PLATFORM/MASWE-0030/<br>https://mas.owasp.org/MASTG/MASTG-KNOW-0055/ | 2026-12-31 | Directly governs `ClipboardHistoryManager`: skip sensitive/password/OTP items, honor `ClipDescription.EXTRA_IS_SENSITIVE`, honor `IME_FLAG_NO_PERSONALIZED_LEARNING` across learning & history. |
