# FlowLoLo — Feature & Verification Status Matrix (`docs/STATUS.md`)

**Current Version:** `v2.6.0-flowlolo` (`versionCode 4900`) — Complete 3-Part AI Voice, SwiftKey/Gboard In-Keyboard UI/UX & Gen-Z Companion Upgrade  
**Updated:** 2027-01-02  
**Strict Rule (`AGENTS.md` Sec 1 & 15):** Every item uses one honest status: `WORKS` (only when proven on target), `CODE FIXED (NOT TESTED on phone)`, `BROKEN`, `NOT TESTED`, or `BLOCKED`. Pure JVM/Robolectric unit tests and CI APK builds NEVER count as physical phone verification.

---

## 1. Build, CI & Local Sandbox Check Summary

| Check | Status | Proof / Exact Finding |
|---|---|---|
| Local `./gradlew --offline :app:testRunTestsUnitTest` | **BLOCKED (Sandbox Network)** | Sandbox DNS blocks `services.gradle.org` (`UnknownHostException`); full Gradle wrapper distribution is hosted/cached on GitHub Actions CI. |
| GitHub Actions CI — **Part 1 (`v2.6.0-part1`)** | **PASSED (`53147352334`)** | `https://github.com/KrishnGupta1/flowlolo/actions/runs/53147352334` — all 272 unit tests passed, Android Lint clean, 16 KB ELF aligned, Debug & Release APKs built. |
| GitHub Actions CI — **Part 2 (`v2.6.0-part2`)** | **PASSED (`53232502452`)** | `https://github.com/KrishnGupta1/flowlolo/actions/runs/53232502452` — all 278 unit tests passed, Android Lint clean, 16 KB ELF aligned, Debug & Release APKs built. |
| GitHub Actions CI — **Part 3 + Final Release (`v2.6.0-flowlolo`, commit `a4a2289`)** | **PASSED (`53269326669`)** | `https://github.com/KrishnGupta1/flowlolo/actions/runs/53269326669` — 284 `@Test` cases passed (`Run unit tests`), Android Lint clean, 16 KB ELF aligned, Debug & Release APKs built, and published to `https://github.com/KrishnGupta1/flowlolo/releases/tag/v2.6.0-flowlolo`. |
| Real Phone Device Execution (ADB / Physical Phone) | **NOT TESTED** | No ADB/emulator/phone attached in remote cloud VM. Owner must install `v2.6.0-flowlolo` APK and test live on phone. |

---

## 2. Core Features Status (`AGENTS.md` Sec 2, 3, 5, 7, 16, 17, 18)

| # | Feature Area | Status | Evidence / Notes |
|---|---|---|---|
| 1 | **XOS Launcher Random Launch & Touch Leak Guard (`InputView`, `InputLogic`)** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `InputView.onTouchEvent` rejects touches outside local keyboard frame bounds; typing single letters never prematurely triggers `performEditorAction(IME_ACTION_SEARCH)`. Verified in `Part1FixesVerificationTest`. |
| 2 | **IME 48dp Collapse Fix (`KeyboardSwitcher`, `LatinIME`, `VoiceOnlyDock`)** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Mutually exclusive full-height containers for Voice-Only Pad (`~270dp`) and Voice + QWERTY; `onComputeInsets` synced; Closing/Done cleanly restores `mainKeyboardView` (`Part1FixesVerificationTest`). |
| 3 | **Rambler Continuous Dictation & Claude-Style `AudioRecord` (Zero Beeps)** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Distinct `Exact / Natural / Casual / Formal` prompts + Hinglish self-correction & filler removal; continuous 16 kHz mono PCM WAV recording until Stop/Done; DND-safe `SpeechRecognizer` silence sensitivity wired (`Part1FixesVerificationTest`). |
| 4 | **Scrollable Live Speech Preview & Smart Enter (`↵`) / Clipboard** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Scrollable `90-92dp` `NestedScrollView`/`ScrollView` live transcript (`maxLines = Int.MAX_VALUE`, auto-scroll); Voice Enter sends `performEditorAction` or `"\n"`; Paste (`finishComposingText()` + `ClipboardDao` fallback) + Android 13+ native Copy toast suppression. |
| 5 | **Male/Female TTS Voice Binding & Offline Packs UI Refresh** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `com.google.android.tts` binds matched `hi-IN` / `en-IN` `Voice` objects before every `speak()`; Piper reloads exact selected `.onnx`; `ModelCatalog.installedModelIds` reactively updates deleted/paused pack cards. |
| 6 | **SwiftKey 2-Col Clipboard + Inline Search + 50/50 Split Action Modal** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Single `44dp` header (`<- Clipboard | All | Pinned | Search | Delete`), 2-column `GridLayoutManager`, `12dp` rounded cards (`8dp` gap, `maxLines = 4`), legacy strip & bottom bar `GONE`, inline search filter, 50/50 split preview + stacked actions modal (`Part2UiVerificationTest`). |
| 7 | **5-Tab Rich Media Picker + 6-Signature Draw Pad + `₹` Currency Popups** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `Emoji`, `:-)`, `Art`, `Stickers`, `GIF`, Search + `ABC` + `DEL` (`BreakIterator` grapheme & selection delete); `MAX_SIGNATURES = 6` PNG cap (`saveSignatureFile`); `₹` added in `$` long-press (`€ ¥ £ ₹ $ ¢`) and locale slots (`KeyboardParserTest`, `Part2UiVerificationTest`). |
| 8 | **Resizable Floating Mode, One-Handed Border Overlay, Tactile Audio/Haptic, D-Pad Undo/Redo** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Clamped floating `(x, y, width, height)` with drag/resize handles; `#3B82F6`/`#2563EB` one-handed overlay with Expand/Flip/Move/Resize/Reset; default typing sound (`25%`) + haptic (`12ms`) with DND/ringer guards; `KeyDetector` edge snap; D-Pad `performContextMenuAction` Undo/Redo (`Part2UiVerificationTest`). |
| 9 | **Part 3 Gen-Z Light/Dark Theme, WCAG Dark Chips & Home Dashboard Polish** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Deep Obsidian (`#0B0F1A`) & Gen-Z Light (`#F8FAFC`) themes + keyboard `THEME_FLOWLOLO_MINT`/`INDIGO`; `#7C3AED`/`#FFFFFF` selected and `#1E2438`/`#CBD5E1` unselected chips (`>= 4.5:1` / `>= 7.0:1`); `8.1s` `formatSpeedLabel`; `RunLogRepository.deleteById`; v2.6 Visual Showcase. |
| 10 | **Part 3 Custom Folders & Templates + Active AI Mode + Custom OpenAI API Tab + Docs/Help/Dict Polish** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `TemplatesRepository` full folder/template CRUD (Share removed, RK default editable/restorable); Active AI Mode folder injection into Fix/Translate/Ask/Voice (skipping Exact); Custom OpenAI API saved encrypted presets (`SecurePrefs`) + `Test Connection` (`OpenAiCompatClient.testEndpoint`); collapsible Help accordions; `About FlowLoLo` + tucked GPLv3; Paper Studio & Personal Dictionary spacing polish (`Part3UiAndModeVerificationTest`). |

---

## 3. Target App & Android OS Compatibility Matrix (`AGENTS.md` Sec 8 & 15)

| Target App / Scenario | Status on `v2.6.0-flowlolo` | Notes |
|---|---|---|
| **Launchers (XOS / Pixel / OEM Search Bars)** | **NOT TESTED on phone** | `InputView` local touch bounds & single-char Enter suppression unit-tested; verify live launcher typing on device. |
| **WhatsApp / Telegram / Instagram DM** | **NOT TESTED on phone** | Rambler continuous voice, 2-col Clipboard modal, 5-tab Rich Media + Stickers/Signatures, and Active AI Mode ready; live device verification pending. |
| **Gmail / Notes / Chrome Address Bar & WebView** | **NOT TESTED on phone** | Multiline/Action Enter, D-Pad Undo/Redo, Paste fallback, and Custom OpenAI API Fix/Translate shipped; verify on phone. |
| **Password / OTP / Phone Number / Incognito Fields** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Privacy/incognito clip block & dictation run-log exclusion remain active (`ClipboardCrashAndEdgeCasesTest`). |
| **Android 8 – 16 (`minSdk 26`, `targetSdk 36`)** | **NOT TESTED on phone** | Edge-to-edge WindowInsets, Android 13+ notification/toast compliance, and 16 KB ELF alignment verified in CI; live device check pending. |
