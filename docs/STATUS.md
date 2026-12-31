# FlowLoLo — Feature & Verification Status Matrix (`docs/STATUS.md`)

**Current Version:** `v2.5.1-flowlolo` (`versionCode 4801`) — Phases 2–6 Reliability, Voice View, Download & Security Release  
**Updated:** 2026-12-31  
**Strict Rule (`AGENTS.md` Sec 1 & 15):** Every item uses one honest status: `WORKS` (only when proven on target), `CODE FIXED (NOT TESTED on phone)`, `BROKEN`, `NOT TESTED`, or `BLOCKED`. Pure JVM/Robolectric unit tests and CI APK builds NEVER count as physical phone verification.

---

## 1. Build, CI & Local Sandbox Check Summary

| Check | Status | Proof / Exact Finding |
|---|---|---|
| Local `./gradlew --offline :app:testRunTestsUnitTest` | **BLOCKED (Sandbox Network)** | Sandbox DNS blocks `services.gradle.org` (`UnknownHostException`); `/home/antigravity/.gradle` wrapper cache unavailable offline. Verification runs through `.github/workflows/build-apk.yml`. |
| GitHub Actions CI (`v2.5.1-flowlolo` PR `#1`, Run `52963797613`) | **WORKS (CI build, lint & unit tests only — NOT TESTED on phone)** | `gh run view 52963797613` confirmed `conclusion: success` for `Verify 16 KB ELF alignment on arm64-v8a libraries`, `Run unit tests` (`:app:testRunTestsUnitTest`, 253 `@Test` annotations across existing + new `Phase2To5ReliabilityAndSecurityTest`), `Run Android Lint` (`:app:lintDebug`), `Build Debug and Release APKs`, `Verify APK outputs`, and `Upload APK and report artifacts`. |
| Real Phone Device Execution (ADB / Physical Phone) | **NOT TESTED** | No ADB/emulator/phone attached in remote cloud VM. Owner must run final checklist on Android 11–16 phone after downloading CI Release APK. |

---

## 2. Core Features Status (`AGENTS.md` Sec 2, 3, 5, 7, 16, 17, 18)

| # | Feature Area | Status | Evidence / Notes |
|---|---|---|---|
| 1 | **IME Reliability (No crash / no sudden vanish)** | **CODE FIXED (Unit-tested DAO/Crash; NOT TESTED on phone)** | `f79d513`: Fixed `PointerTracker.java` swipe-up `currentKey != null`, `ClipboardDao` index bounds & `clear()` count before wipe, removed Kotlin `!!` assertions across IME/engine/downloader, replaced leaked `GlobalScope` calls, fixed `KeyboardSwitcher.onToggleKeyboard` hiding IME window, and added `DebugFlags` latest crash report share helper. |
| 2 | **Copy / Cut / Paste / Select All** | **CODE FIXED (NOT TESTED on phone)** | `f79d513`: Added `performContextMenuAction(android.R.id.copy/cut/paste)` fallbacks in `RichInputConnection.java` & `InputLogic.java` with user toast/banner when nothing is selected. |
| 3 | **Clipboard History Privacy & UI** | **CODE FIXED (Unit-tested DAO; NOT TESTED on phone)** | `f79d513`: Synchronized `ClipboardDao`; blocked recording clips during incognito mode, password/restricted fields, or `EXTRA_IS_SENSITIVE`; simplified pinned bar default to single `CLIPBOARD` pin (`COPY`/`PASTE` removed from pinned clutter); moved `FlowLoLoClipboardCard` out of Home startup into Settings -> Clipboard Vault (`c86ab95`). |
| 4 | **Dedicated Voice Screen (`VoiceOnlyDock`)** | **CODE FIXED (NOT TESTED on phone)** | `11b8c63`: Tapping center Violet Mic replaces QWERTY keys smoothly with `VoiceOnlyDock` (live GPU waveform, active timer, Tone chips `Exact/Natural/Casual/Formal`, `Speak In` `Auto/Hi·Hing/EN`, `Write As`, `Cancel`, `Done ✓`, `Keys`), stays active continuously until `Done ✓` stops it, and preserves uncommitted speech in Draft Card if host focus drops. |
| 5 | **Voice Typing: Hindi, English & Roman Hinglish + Anti-Loop** | **CODE FIXED (Unit-tested Guards; NOT TESTED on phone)** | `11b8c63`: Fixed duplicate partial/tail WAV commits (`lastAheadSentByteIndex` tracking), added `TranscriptGuards.collapseRepetitionLoops`, monotonic `sessionId` race protection, and `offlineOnly` label consistency. |
| 6 | **Voice Typing Timer (System STT & Cloud/Offline)** | **CODE FIXED (NOT TESTED on phone)** | `11b8c63`: Added coroutine `androidSttTimerJob` elapsed-seconds ticker and `onRmsChanged` live level callback in `AndroidSystemSttController` + `FlowLoLoEngineRuntime`. |
| 7 | **Writing Modes, Paper & Ink Studio (Polish, Translate, Read)** | **CODE FIXED (NOT TESTED on phone)** | `11b8c63`: Added `runtime.setStudioSessionActive(true)` lock bypass so Paper & Ink Studio mic works cleanly inside app even without external IME editor focus; added inline Tone/Speak-In chips, busy spinners, and offline fallbacks. |
| 8 | **Read Aloud (TTS Female & Male, Hindi/Hinglish/En)** | **CODE FIXED (Unit-tested Hinglish phonetic helper; NOT TESTED on phone)** | `11b8c63`: Upgraded `AndroidSystemTtsEngine.speak` to stream sentence-by-sentence (`QUEUE_FLUSH` + `QUEUE_ADD`) with `TranscriptGuards.hinglishToDevanagariForTts` phonetic pronunciation under `hi-IN` (`Phase2To5ReliabilityAndSecurityTest`). Real voice latency/clarity requires phone check. |
| 9 | **Emoji, Kaomoji & Emoji/Web Search** | **CODE FIXED (NOT TESTED on phone)** | `a84b967`: Auto-switches `EmojiPalettesView` back to `ALPHA` QWERTY when tapping Emoji/Web search; hides duplicate Compose emoji strip above native `EmojiPalettesView`; wraps Kaomoji chips cleanly in `FlowRow`; adds Hinglish emoji search keywords; fixes query backspace and `Ask AI` query fallback. |
| 10 | **GIF Tab & Draw/Signature Pad** | **NOT TESTED (in v2.5.1)** | Implemented in `FlowLoLoGifAndDrawHelper.kt`; live commit to WhatsApp/Gmail/Slack on Android device **NOT TESTED**. |
| 11 | **Word Prediction & Incognito / OTP / Number Safety** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `11b8c63` & `c86ab95`: `EditorClassifier` + `InputAttributes` enforce `isNumericOrPhoneField` digit-sanitized voice output and honor `IME_FLAG_NO_PERSONALIZED_LEARNING` / masked password locks; removed default personal names (`RK`, `Krishn`, `Riya`) from `PersonalVocabularyData` & `FlowLoLoSmartPredictor`. |
| 12 | **Keyboard Size / Height (`Small / Normal / Large`)** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | `a84b967`: Synced `FlowLoLoConfig` & `flowlolo_dimens.xml` to `240 / 270 / 320 dp` and wrote scale across all 4 orientation/fold indices (`0..3`) in `FlowLoLoSettingsTab`. |
| 13 | **Shift Cycle, Long-Press Popups & Space Cursor Slide** | **WORKS (Unit Test) / NOT TESTED on phone** | `KeyboardState` tap cycle verified in JVM (`FlowLoLoLaunchAndClipboardTest`); physical responsiveness **NOT TESTED**. |
| 14 | **Offline Model Downloads, Resume & Checksums** | **CODE FIXED (Unit-tested catalog checks; NOT TESTED on phone)** | `c86ab95`: Added `.etag` + `If-Range` verification, HTTP 416 corrupt `.part` auto-wipe + clean byte-0 retry, tar-failure `.part` deletion, HTML/JSON CDN error detection (`looksLikeHtmlError`), mandatory 64-char SHA-256 marker recording & optional `expectedSha256` validation, and explicit `"Waiting for Wi-Fi connection..."` progress status. |
| 15 | **Security Controls (KeyStore, Manifest, Network, 16KB ELF)** | **CODE FIXED (Verified in Robolectric/Manifest; NOT TESTED on phone)** | `c86ab95`: Set `android:allowBackup="false"`, added `res/xml/network_security_config.xml` (TLS everywhere except explicit loopback `127.0.0.1`/`localhost`/`10.0.2.2`), moved Gemini keys to `x-goog-api-key` header across REST & WebSocket, enabled `useLegacyPackaging = false` for 16KB ELF alignment, documented in `docs/SECURITY.md`. |
| 16 | **Companion App Top Bar Settings & Home Polish** | **CODE FIXED (Verified Launch in Robolectric; NOT TESTED on phone)** | `c86ab95`: Added top bar **KB Settings** button (`SettingsActivity`) in `FlowLoLoHomeActivity` + **All Keyboard Settings** & **Clipboard** Vault card at top of `FlowLoLoSettingsTab`; auto-collapsed completed 3-step Setup Card on `FlowLoLoHomeTab`; scrubbed `"Best"` claim and added `48dp` minimum touch targets. |

---

## 3. Target App & Android OS Compatibility Matrix (`AGENTS.md` Sec 8 & 15)

| Target App / Scenario | Status on `v2.5.1` | Notes |
|---|---|---|
| **WhatsApp / Telegram / Instagram DM** | **NOT TESTED on phone** | Unified emoji drawer, Copy/Paste fallbacks, and VoiceOnlyDock code fixes shipped; live testing required on phone. |
| **Gmail / Notes / Chrome Address Bar & WebView** | **NOT TESTED on phone** | `performContextMenuAction` copy/cut/paste fallback and WebView search fixes shipped; live verification required on phone. |
| **YouTube Search / Launcher Search** | **WORKS (Unit Test) / NOT TESTED on phone** | Covered by `EditorClassifierAndRouterTest`; live verification required on phone. |
| **Password / OTP / Phone Number / Incognito Fields** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Strict privacy & digit-only boundaries covered by `EditorClassifierAndRouterTest` + `Phase2To5ReliabilityAndSecurityTest`. |
| **Android 11 – 16 (`minSdk 26`, `targetSdk 36`)** | **NOT TESTED on phone** | Builds target SDK 36 with `useLegacyPackaging = false` (16KB page alignment check in CI); physical multi-OS verification required. |
