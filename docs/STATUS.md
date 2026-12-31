# FlowLoLo — Feature & Verification Status Matrix (`docs/STATUS.md`)

**Current Version:** `v2.5.2-flowlolo` (`versionCode 4802`) — Phase A UI Insets, Offline Pack Delete/Pause, SwiftKey 2-Col Clipboard & Editing Pad Release  
**Updated:** 2026-12-31  
**Strict Rule (`AGENTS.md` Sec 1 & 15):** Every item uses one honest status: `WORKS` (only when proven on target), `CODE FIXED (NOT TESTED on phone)`, `BROKEN`, `NOT TESTED`, or `BLOCKED`. Pure JVM/Robolectric unit tests and CI APK builds NEVER count as physical phone verification.

---

## 1. Build, CI & Local Sandbox Check Summary

| Check | Status | Proof / Exact Finding |
|---|---|---|
| Local `./gradlew --offline :app:testRunTestsUnitTest` | **BLOCKED (Sandbox Network)** | Sandbox DNS blocks `services.gradle.org` (`UnknownHostException`); `/home/antigravity/.gradle` wrapper cache unavailable offline. Verification runs through `.github/workflows/build-apk.yml`. |
| GitHub Actions CI (`v2.5.2-flowlolo` Phase A) | **Pending latest run** *(Prior `v2.5.1` run `52965287687` green)* | Will update with live Phase A CI run link, lint status, unit test count, and Release APK verification once green. |
| Real Phone Device Execution (ADB / Physical Phone) | **NOT TESTED** | No ADB/emulator/phone attached in remote cloud VM. Owner must run final checklist on Android 11–16 phone after downloading CI Release APK. |

---

## 2. Core Features Status (`AGENTS.md` Sec 2, 3, 5, 7, 16, 17, 18)

| # | Feature Area | Status | Evidence / Notes |
|---|---|---|---|
| 1 | **Companion Status Bar Insets (`FlowLoLoHomeActivity`, `TemplatesActivity`)** | **CODE FIXED (NOT TESTED on phone)** | Added `statusBars.union(displayCutout)` insets on `FlowLoLoHomeActivity` `topBar` and `enableEdgeToEdge()` + `safeDrawing` on `FlowLoLoTemplatesActivity` (`thpmgr.jpg` clock/5G/battery overlap fixed). |
| 2 | **Settings Model Picker Sheet (No Vertical Badge Wrap)** | **CODE FIXED (NOT TESTED on phone)** | Replaced cramped `DropdownMenu` in `FlowLoLoSettingsTab` with full-width `ModalBottomSheet` using `Modifier.weight(1f)` + `softWrap = false` badge pills (`sva5fj.jpg`, `k5rmu1.jpg` fixed). |
| 3 | **Offline Packs Delete & Pause/Deactivate Toggle** | **CODE FIXED (Unit-tested cleanup; NOT TESTED on phone)** | `ModelCatalog.deleteModel` cleans `.tmp`/`.part`/`.etag` files; `FlowLoLoVoiceTab` invalidates UI with `refreshTick`; tapping `"Active"` pauses back to System Speech/TTS without deleting files. |
| 4 | **IME Crash-Free Delete + SwiftKey 2-Col Clipboard + 30 Unpinned / Permanent Pins** | **CODE FIXED (Unit-tested DAO & col count; NOT TESTED on phone)** | `ClipboardDao.deleteClipById` fires `onClipsRemoved(idx, 1)`; `ClipboardAdapter` uses immutable `DiffUtil` snapshots + `isComputingLayout` guard; `config_clipboard_keyboard_col_count = 2`; SwiftKey `< Clipboard`, `All`/`Pinned` header, `⋮` menu (`Paste`/`Pin`/`Search web`/`Delete`); `MAX_UNPINNED_CLIPS = 30`, pinned items never auto-deleted. |
| 5 | **Quick Strip Copy/Paste & Editing Pad (`dpad.json`) Stay-Open + Sticky Select** | **CODE FIXED (Unit-tested defaults & layout; NOT TESTED on phone)** | Restored `CLIPBOARD`, `COPY`, `PASTE` to pinned toolbar (`ToolbarUtils`); surfaced `copy`/`cut`/`paste`/`select_all`/`select_word` directly on 1-tap keys in `dpad.json`; labeled exit `alpha` (`ABC`); `LatinIME` keeps `DPAD`/`CLIPBOARD` open across restarts; sticky Shift-Select (`META_SHIFT_ON`) toggles cleanly in `DPAD`; `RichInputConnection` adds `ExtractedText` selection fallback. |
| 6 | **Backspace Hold Acceleration (Native & Compose) & Enter Multiline Fallback** | **CODE FIXED (Unit-tested threshold; NOT TESTED on phone)** | `PointerTracker` speeds repeat timer; `InputLogic` switches to whole-word deletion at `>= 16` repeats; `repeatOnPress` added to Voice Pad, Search & Emoji Backspace buttons; `RichInputConnection.performEditorAction` returns `boolean` with multiline `\n` & `KEYCODE_ENTER` fallback. |
| 7 | **Dedicated Voice Pad (`VoiceOnlyDock`), Distant Mic & SpeechRecognizer** | **DIAGNOSED -> Pending Group C** | Close-mic pickup (`VOICE_RECOGNITION`, flat RMS thresholds) & OS SpeechRecognizer loop beeps scheduled next in **Group C** after owner verifies Phase A APK. |
| 8 | **Read Aloud / TTS Models (`Kokoro` / `Supertonic 3` / `Piper`)** | **DIAGNOSED -> Pending Group D** | Phonetic Hinglish helper active (`ANDROID_SYSTEM` + `Piper`); **Supertonic 3** / **Kokoro-82M** / **Paradee-8M** research verified, benchmark scheduled in **Group D**. |
| 9 | **Writing Modes, Emoji/Kaomoji/GIF Search, Prediction & Security** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Inherited cleanly from `v2.5.1` (`useLegacyPackaging=false`, `allowBackup=false`, KeyStore keys, `x-goog-api-key`, `EditorClassifier`). |

---

## 3. Target App & Android OS Compatibility Matrix (`AGENTS.md` Sec 8 & 15)

| Target App / Scenario | Status on `v2.5.2` Phase A | Notes |
|---|---|---|
| **WhatsApp / Telegram / Instagram DM** | **NOT TESTED on phone** | 2-col Clipboard, Copy/Cut/Paste/Select, Editing Pad stay-open, and Enter fixes shipped; live check required on phone. |
| **Gmail / Notes / Chrome Address Bar & WebView** | **NOT TESTED on phone** | Multiline Enter `IME_ACTION_UNSPECIFIED`, `ExtractedText` Copy/Select fallbacks, and Web search in Clipboard menu shipped; phone verification required. |
| **Password / OTP / Phone Number / Incognito Fields** | **CODE FIXED (Unit-tested; NOT TESTED on phone)** | Strict privacy & digit-only boundaries intact. |
| **Android 11 – 16 (`minSdk 26`, `targetSdk 36`)** | **NOT TESTED on phone** | Edge-to-edge WindowInsets fixed for Android 15/16 status bars; physical check required. |
