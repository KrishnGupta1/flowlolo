# FlowLoLo — Feature & Verification Status Matrix (`docs/STATUS.md`)

**Current Version:** `v2.6.1-flowlolo` (`versionCode 4910`) — 10-Point Master Fix (Panel State Machine, Zero-Jump Live Speech, Continuous AudioRecord, Compact Scrollable Transcript, SwiftKey Clipboard Modal & 1-Row `$` Bar, Emoji Search Leak Fix & 44dp Strip, Klipy GIFs + Image Stickers + Vibes Tab + 24h Recents, Multi-API Isolation + Studio Offline TTS, Live GitHub/Licenses)  
**Updated:** 2027-01-02  
**Strict Rule (`AGENTS.md` Sec 1 & 15):** Every item uses one honest status: `WORKS` (only when proven on target), `CODE FIXED (NOT TESTED on phone)`, `BROKEN`, `NOT TESTED`, or `BLOCKED`. Pure JVM/Robolectric unit tests and CI APK builds NEVER count as physical phone verification.

---

## 1. Build, CI & Local Sandbox Check Summary

| Check | Status | Proof / Exact Finding |
|---|---|---|
| Local `./gradlew --offline :app:testRunTestsUnitTest` | **BLOCKED (Sandbox Network)** | Sandbox DNS blocks `services.gradle.org` (`UnknownHostException`); full Gradle wrapper distribution is hosted/cached on GitHub Actions CI. |
| GitHub Actions CI — **v2.6.0 (`Part 1 -> Part 3`, `a4a2289`)** | **PASSED (`53269326669`)** | `https://github.com/KrishnGupta1/flowlolo/actions/runs/53269326669` — 284 `@Test` cases passed, Android Lint clean, 16 KB ELF aligned, Debug & Release APKs built and released. |
| GitHub Actions CI — **v2.6.1 (`Part4V261MasterFixesTest`, `v2.6.1-flowlolo`)** | **Queued for CI run** | Covers all 10 `v2.6.1-flowlolo` fixes, `Part4V261MasterFixesTest`, Lint, 16 KB ELF alignment, and Release APK publication. |
| Real Phone Device Execution (ADB / Physical Phone) | **NOT TESTED** | No ADB/emulator/phone attached in remote cloud VM. Owner must install `v2.6.1-flowlolo` APK and test all 10 fixes live on phone. |

---

## 2. Core Features Status (`AGENTS.md` Sec 2, 3, 5, 7, 16, 17, 18)

| # | Feature Area | Status | Evidence / Notes |
|---|---|---|---|
| 1 | **ActivePanel State Machine (No Inverted Quick Voice Flip Under Emoji)** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Single mutually exclusive `ActivePanel { NONE, QUICK_VOICE, MEDIA, CLIPBOARD, LIVE_SPEECH }` closes conflicting overlays on the same pass (`Part4V261MasterFixesTest`). |
| 2 | **Zero-Jump Height-Locked Live Speech Swap & `'Cleaning up…'` Guard** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Shared `#keyboard_panel_container` `FrameLayout` locked to measured `qwertyHeightPx`; QWERTY stays `View.GONE` through `PROCESSING`; silence auto-cancel disabled (`Part4V261MasterFixesTest`). |
| 3 | **Zero-Beep Continuous 16 kHz `AudioRecord` & Dead-Air `vadSensitivity` Trim** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Removed `SpeechRecognizer` beep loops; routes all captures via continuous `AudioRecord` (`VOICE_RECOGNITION`) with `trimDeadAirPcm16` dead-air trimming only (`Part4V261MasterFixesTest`). |
| 4 | **Voice + Keys Compact `38dp` Scrollable Live Transcript Line** | **CODE FIXED (Static verified; NOT TESTED on phone)** | Added `38dp` scrollable 1–2 line live partial transcript strip inside `ListeningPanelInline` directly under the `14dp` waveform with auto-scroll and drag scroll. |
| 5 | **SwiftKey 50/50 Clipboard Modal (Visible `< Clipboard \| Search \| Gear`)** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Reparented `#clipboard_card_menu_overlay` below `#clipboard_header_bar`; added Gear settings button + dark `#23293D`/`#262B38` right panel with 4 `42dp` rows (`Paste`, `Pin/Unpin`, `Search the web`, `Delete`). |
| 6 | **Currency `$` Long-Press 1-Row Horizontal Bar (`€ ¥ £ ₹ $ ¢`)** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `!fixedColumnOrder!6` + `PopupKeysKeyboard.Builder` width fit guarantees 1 row × 6 columns (`Part4V261MasterFixesTest`). |
| 7 | **Emoji Search `44dp` 1-Row Strip + Zero Host-App Leak + `→` Expand** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Collapses search UI to `44dp` horizontal strip + `Search emojis` bar + `→` grid expand; blocks `onCodeInput`, `onTextInput`, `onKeyDown`, batch/swipe/gesture inputs cleanly while leaving normal Emoji panel unchanged (`Part4V261MasterFixesTest`). |
| 8 | **Klipy GIF API, Birthday Icon Fix, Image Stickers, `Vibes` Top Tab & 24h Recents** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `KlipyGifClient` + GIF/WebP magic-byte check + Birthday main-thread `post` & emoji underlay fix; graphical Sticker bitmaps (`image/webp`/`image/png`); promoted `Vibes` top tab; 24h expiring Recents (cap 32) + Settings retention (`6h / 24h / 7d / Clear Now`). |
| 9 | **Isolated Multi-Provider Vault, Reliable `Fix`/`Trans` & Studio Offline TTS** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Independent per-slot `SecurePrefs` storage + Voice/Text badges + `FallbackLlmChainEngine`; Sherpa-ONNX Kokoro 82M (`multi-lang v1.0`, `en v0.19`), Supertonic, and Kitten added alongside Piper (`Part4V261MasterFixesTest`). |
| 10 | **Live GitHub Link (`KrishnGupta1/flowlolo`) & All Root Open-Source Licenses** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Updated `FLOWLOLO_GITHUB` + `AboutScreen` / `FlowLoLoHelpTab` to link `KrishnGupta1/flowlolo` plus `LICENSE` (GPL-3.0), `LICENSE-Apache-2.0`, `LICENSE-CC-BY-SA-4.0`, and upstream attributions. |

---

## 3. Target App & Android OS Compatibility Matrix (`AGENTS.md` Sec 8 & 15)

| Target App / Scenario | Status on `v2.6.1-flowlolo` | Notes |
|---|---|---|
| **Launchers (XOS / Pixel / OEM Search Bars)** | **NOT TESTED on phone** | Emoji Search intercepts single taps, multi-char, swipe, and batch typing with zero leak into launcher bar (`Part4V261MasterFixesTest`); verify live on device. |
| **WhatsApp / Telegram / Instagram DM** | **NOT TESTED on phone** | Image Stickers (`commitContent`), Klipy/Noto GIFs, Vibes tab, Live Speech, and `Fix`/`Trans` fallback ready; verify live on phone. |
| **Gmail / Notes / Chrome Address Bar & WebView** | **NOT TESTED on phone** | SwiftKey 50/50 Clipboard modal (`Search the web` + `< Clipboard | Search | Gear`), 1-row `$` currency bar, and multi-provider Text AI ready; verify live on phone. |
| **Password / OTP / Phone Number / Incognito Fields** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Strict privacy & incognito clip/recent/mic guards intact (`ClipboardCrashAndEdgeCasesTest`). |
| **Android 8 – 16 (`minSdk 26`, `targetSdk 36`)** | **NOT TESTED on phone** | Tested under Robolectric SDK 33 + GitHub CI 16 KB ELF + Android Lint; live device check pending. |
