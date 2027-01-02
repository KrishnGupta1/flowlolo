# FlowLoLo — Phase 1 Audit: Full Bug & Root-Cause Report (`docs/BUGS.md`)

**Audited Baseline:** `d7462bc` / `4af0071` (`v2.5.0-flowlolo`) -> **Remediated in:** `v2.5.1-flowlolo` (`f79d513`, `11b8c63`, `a84b967`, `c86ab95`)  
**Updated Date:** 2026-12-31  
**Policy:** Fixes verified via JVM/Robolectric unit tests and GitHub Actions CI only where stated. Items not executed on a physical phone are marked `NOT TESTED on phone`.

---

## 1. Crash, Window Close, Threading & Navigation Bugs (Highest Priority)

### BUG-001: Clipboard delete / clear causes RecyclerView index crash
- **Screen / Surface:** Keyboard -> Clipboard History panel (`ClipboardHistoryView`)
- **Steps to Reproduce:** Open Clipboard panel in keyboard -> tap delete on an entry OR tap Clear Clipboard -> scroll/tap remaining item or click pinned card.
- **Expected:** Entry disappears cleanly, adapter updates indices, keyboard stays open.
- **Actual:** Crash (`IndexOutOfBoundsException` / `NoSuchElementException` / `NullPointerException`) or UI desync.
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/keyboard/clipboard/ClipboardAdapter.kt:75-80`: `deleteIconView` calls `clipboardHistoryManager?.removeEntryById(clipId)` without triggering adapter removal/refresh properly.
  - `app/src/main/java/com/flowlolo/keyboard/keyboard/clipboard/ClipboardAdapter.kt:110,116,120`: unguarded cast `view.tag as Long`.
  - `app/src/main/java/com/flowlolo/keyboard/latin/database/ClipboardDao.kt:148-152`: `isPinned()`, `getAt()`, `get()` use unchecked `cache[index]` and `cache.first { it.id == id }`.
  - `app/src/main/java/com/flowlolo/keyboard/latin/database/ClipboardDao.kt:183-193, 221-225`: `clear()` executes `cache.clear()` **before** `listener?.onClipsRemoved(0, count())`, passing `0` instead of prior item count to `RecyclerView.Adapter.notifyItemRangeRemoved`.
- **Severity:** Critical
- **Status:** CODE FIXED (`f79d513`; `ClipboardDao` count/bounds unit-tested — **NOT TESTED on phone**)

### BUG-002: Touch-up NPE inside `PointerTracker.onUpEventInternal`
- **Screen / Surface:** Main keyboard typing / swipe-delete
- **Steps to Reproduce:** Perform horizontal swipe or slide finger off-key while `mInHorizontalSwipe` is true and active `mCurrentKey` becomes `null`.
- **Expected:** Pointer release cancels cleanly with no crash.
- **Actual:** Unchecked `currentKey.getCode()` dereferences `null` `Key` and crashes IME (`FlowLoLo keeps stopping`).
- **Root Cause (`file:line`):** `app/src/main/java/com/flowlolo/keyboard/keyboard/PointerTracker.java:1080` (`if (mInHorizontalSwipe && currentKey.getCode() == KeyCode.DELETE)`) dereferences nullable `currentKey` even though lines `1118` and `1132` explicitly guard `if (currentKey != null)`.
- **Severity:** Critical
- **Status:** CODE FIXED (`f79d513`; `PointerTracker.onUpEventInternal` null-key guard — **NOT TESTED on phone**)

### BUG-003: Off-main-thread UI mutations & `GlobalScope` races (Crash / ANR risk)
- **Screen / Surface:** Suggestion Strip, Toolbar, Clipboard Strip, Gesture Settings
- **Steps to Reproduce:** Switch toolbar modes, edit preferences, or paste quickly across apps.
- **Expected:** UI views mutated only on `Dispatchers.Main`; background work uses lifecycle-bound scopes.
- **Actual:** Worker threads mutate Android Views (`CalledFromWrongThreadException`) or race against unsynchronized `ClipboardDao.cache` (`ConcurrentModificationException`).
- **Root Cause (`file:line`) — Whole-Class Grep (`GlobalScope`):**
  1. `app/src/main/java/com/flowlolo/keyboard/latin/utils/ToolbarUtils.kt:47-50` — `GlobalScope.launch { delay(10); ... setToolbarButtonActivatedState(it) }` mutates Views on `Dispatchers.Default`!
  2. `app/src/main/java/com/flowlolo/keyboard/latin/ClipboardHistoryManager.kt:118-137` — `GlobalScope.launch` runs `clipboardManager.setPrimaryClip` and touches `ClipboardDao` cache off main thread without locking.
  3. `app/src/main/java/com/flowlolo/keyboard/latin/suggestions/SuggestionStripView.kt:293` — `GlobalScope.launch` leaks across view detach.
  4. `app/src/main/java/com/flowlolo/keyboard/latin/utils/GestureDataGatheringSettings.kt:91` — `GlobalScope.launch` for background DB deletion.
- **Severity:** Critical
- **Status:** CODE FIXED (`f79d513`; removed `GlobalScope` races, synchronized `ClipboardDao` — **NOT TESTED on phone**)

### BUG-004: Whole-class Kotlin `!!` & nullable `EditorInfo` NPEs
- **Screen / Surface:** Keyboard lifecycle transitions (`onStartInput`, voice tap, overlays, clipboard)
- **Steps to Reproduce:** Tap keys/clipboard/voice while host app restarts input or before `InputView` / `EditorInfo` finishes binding.
- **Expected:** Safe null-handling shows status message while keeping keyboard open.
- **Actual:** Process crashes or Android restarts IME (keyboard vanishes, returns on next tap).
- **Root Cause (`file:line`) — Whole-Class Greps:**
  - `getCurrentInputEditorInfo()` unchecked dereferences:
    - `app/src/main/java/com/flowlolo/keyboard/latin/LatinIME.java:751` (`getCurrentInputEditorInfo().packageName`)
    - `app/src/main/java/com/flowlolo/keyboard/latin/inputlogic/InputLogic.java:752, 756` (`mLatinIME.getCurrentInputEditorInfo().packageName`)
  - Missing `SuggestionStripView` guard:
    - `app/src/main/java/com/flowlolo/keyboard/latin/LatinIME.java:1160` (`mSuggestionStripView.setExternalSuggestionView(...)` without `hasSuggestionStripView()`)
  - Kotlin `!!` assertions across custom & IME modules:
    - `app/src/main/java/com/flowlolo/keyboard/keyboard/clipboard/ClipboardHistoryView.kt:244` (`KeyboardSwitcher.getInstance().clipboardStrip!!` inside pref listener not unregistered on view recreate at `KeyboardSwitcher.kt:133, 141-143`)
    - `app/src/main/java/com/flowlolo/keyboard/keyboard/clipboard/ClipboardHistoryRecyclerView.kt:58, 61` (`placeholderView!!`)
    - `app/src/main/java/com/flowlolo/keyboard/keyboard/KeyboardSwitcher.kt:179` (`inputView!!`), `:716` (`keyboardLayoutSet!!`)
    - `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoImeOverlay.kt:215` (`ui.statusBanner!!` if state mutates between check and read)
    - `app/src/main/java/com/flowlolo/keyboard/flowlolo/EngineInterfaces.kt:57, 61, 62, 67, 82, 83, 88` (`fallbackStt!!`, `fallbackTts!!`)
    - `app/src/main/java/com/flowlolo/keyboard/flowlolo/GeminiEngines.kt:455` (`ws!!`)
    - `app/src/main/java/com/flowlolo/keyboard/flowlolo/OfflineSherpaEngines.kt:329` (`offlineTts!!`)
    - `app/src/main/java/com/flowlolo/keyboard/flowlolo/ModelDownloadWorker.kt:152` (`spec.fallbackUrl!!`)
    - `app/src/main/java/com/flowlolo/keyboard/latin/database/ClipboardDao.kt:240` (`it.filename!!`)
    - `app/src/main/java/com/flowlolo/keyboard/latin/database/Database.kt:37` (`instance!!`)
- **Severity:** High
- **Status:** CODE FIXED (`f79d513`, `c86ab95`; removed `!!` assertions & guarded nullable `EditorInfo`/`SuggestionStripView` — **NOT TESTED on phone**)

### BUG-005: Keyboard intentionally hides on toggle key re-tap & lacks slow cold-start offloading
- **Screen / Surface:** Whole IME window (`KeyboardSwitcher`, `LatinIME`)
- **Expected:** Tapping a panel button (Mic, Clipboard, Emoji) switches views or returns to QWERTY cleanly without collapsing the IME window; cold start does zero disk/SQLite I/O on UI thread.
- **Actual:** Keyboard disappears and returns on next tap; cold-start lags.
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/keyboard/KeyboardSwitcher.kt:352-358`: `onToggleKeyboard` calls `latinIME.stopShowingInputView(); latinIME.hideWindow()` when `currentState == toggleState`.
  - `app/src/main/java/com/flowlolo/keyboard/latin/LatinIME.java:501` -> `ClipboardHistoryManager.kt:53` -> `ClipboardDao.kt:282-292`: synchronously opens SQLite DB, reads entire clipboard history, and walks/deletes expired files on main UI thread at IME startup.
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/RunLogRepository.kt:48, 72`, `PersonalVocabularyManager.kt:55`, and `FlowLoLoClipboardCard.kt:58, 98`: synchronous disk/SQLite reads/writes on caller thread (including inside Compose `remember {}`).
- **Severity:** High
- **Status:** CODE FIXED (`f79d513`; `onToggleKeyboard` guard + async IO init — **NOT TESTED on phone**)

### BUG-006: Broken Intent deep link from IME Overlay error banner to Companion Settings
- **Screen / Surface:** Keyboard error banner -> Companion App
- **Steps to Reproduce:** Trigger an API-key/voice error banner inside keyboard and tap it.
- **Expected:** Opens Settings or Voice tab directly.
- **Actual:** Always lands on Home tab.
- **Root Cause (`file:line`):** `FlowLoLoImeOverlay.kt:186` sets `putExtra("open_tab", ...)` while `FlowLoLoHomeActivity.kt:181` checks `intent?.getStringExtra("tab")` (`FlowLoLoNotifications.kt:84, 163` correctly uses `"tab"`).
- **Severity:** Medium
- **Status:** CODE FIXED (`11b8c63`; aligned `open_tab` intent extra with `tab` — **NOT TESTED on phone**)

---

## 2. Copy, Cut, Paste & Clipboard History Bugs

### BUG-007: Copy / Cut / Paste / Select-All fail silently in WebView, Chrome, and Compose fields
- **Screen / Surface:** Quick Strip (`Copy`, `Paste`), Clipboard Toolbar (`Select All`, `Copy`, `Cut`, `Paste`)
- **Steps to Reproduce:** Use `Copy`, `Cut`, or `Paste` inside Chrome address bar/web form or apps where extracted text is unavailable.
- **Expected:** Uses `performContextMenuAction` fallback (`android.R.id.copy`, `android.R.id.cut`, `android.R.id.paste`, `android.R.id.selectAll`) and informs user if host editor refuses.
- **Actual:** Nothing happens or wrong selection copied.
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/latin/RichInputConnection.java:815-835` (`copyText`): falls back only to `getExtractedText(etr, 0)` with `Integer.MAX_VALUE` (frequently `null` in WebView/custom editors) and **never calls** `mIC.performContextMenuAction(android.R.id.copy)`.
  - `app/src/main/java/com/flowlolo/keyboard/latin/inputlogic/InputLogic.java:788-797` (`CLIPBOARD_CUT`): requires cached `mConnection.hasSelection()` bounds instead of falling back to `performContextMenuAction(android.R.id.cut)`.
  - `app/src/main/java/com/flowlolo/keyboard/latin/inputlogic/InputLogic.java:2634-2647` (`paste`): tries `commitText` / `KEYCODE_PASTE` / `Ctrl+V` only; never falls back to `performContextMenuAction(android.R.id.paste)`.
  - `app/src/main/java/com/flowlolo/keyboard/latin/RichInputConnection.java:796-801` (`selectAll`): relies on cached `mExpectedSelStart/End`.
- **Severity:** High
- **Status:** CODE FIXED (`f79d513`; added `performContextMenuAction` copy/cut/paste fallback — **NOT TESTED on phone**)

### BUG-008: Password & sensitive clipboard leak + "three clipboard buttons" clutter
- **Screen / Surface:** Clipboard History + Quick Strip + Toolbar
- **Expected:** Password/OTP/incognito editors must never save to clipboard history; OS `EXTRA_IS_SENSITIVE` items must be skipped or not stored in plaintext; one clear clipboard entry point.
- **Actual:** Sensitive clips masked in UI preview still leak plaintext on click; saving ignores active password/incognito editor state; multiple clipboard/copy/paste icons confuse users.
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/latin/ClipboardHistoryManager.kt:62-88`: captures clip events even when active IME field is password/incognito.
  - `app/src/main/java/com/flowlolo/keyboard/latin/ClipboardHistoryManager.kt:216, 220`: replaces UI display with `"***"` when `EXTRA_IS_SENSITIVE` is set, yet still persists plaintext in SQLite and pastes plaintext when tapped!
  - `app/src/main/java/com/flowlolo/keyboard/latin/utils/ToolbarUtils.kt:134, 141, 203`: enables both toolbar & quick-strip `CLIPBOARD`, `COPY`, `PASTE` buttons simultaneously.
- **Severity:** Critical (Security / MASVS)
- **Status:** CODE FIXED (`f79d513`, `c86ab95`; blocked password/incognito/`EXTRA_IS_SENSITIVE` capture & simplified pinned strip to single `CLIPBOARD` pin — **NOT TESTED on phone**)

---

## 3. Height Regression & Large Keyboard Comparison (Git History Audit)

### BUG-009: Keyboard shrunk below owner's old large keyboard (`~300dp+`) and Height selector mis-scales
- **Screen / Surface:** Keyboard height & Settings -> Size selector
- **Expected:** `Large` preset matches old FlowLoLo large keyboard (`v0.2.1` / `v2.0.0–v2.4.0`: `~300dp+` usable key height with clear key caps); `Compact / Normal / Large` scale accurately.
- **Actual:** Keys look shrunk and tight on screen; `FlowLoLoConfig` & XML dimens contradict each other; landscape height prefs never save.
- **Root Cause (`file:line` & Git History):**
  1. **Old Repo (`rkinfluventamedia/flowlolo` `v0.2.1-flowlolo` ZIP & `KrishnGupta1/flowlolo` `bb370c4`..`757c8c1`):**
     - `res/values/config.xml:19`: `config_default_keyboard_height = 205.6dp`, `config_suggestions_strip_height = 40dp`, `config_suggestions_strip_edge_key_width = 36dp`. With Number Row ON (`* 1.33f`), key area was ~`273.4dp` + `40dp` strip = **~`313dp`** total.
     - `FlowLoLoConfig.kt` (`v2.0–v2.4`): `HEIGHT_COMPACT_DP = 270`, `HEIGHT_NORMAL_DP = 300`, `HEIGHT_LARGE_DP = 330`.
  2. **v2.5.0 Regression (`9eb83be` -> `HEAD`):**
     - `app/src/main/res/values/config.xml:19`: reduced `config_default_keyboard_height` to **`184.0dp`**, `config_suggestions_strip_height` to **`34dp`**, `config_suggestions_strip_edge_key_width` to **`31dp`**.
     - `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoConfig.kt:29-31`: lowered constants to `240 / 270 / 305`, while `app/src/main/res/values/flowlolo_dimens.xml:9-11` STILL left stale `270dp / 300dp / 330dp`!
     - `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoSettingsTab.kt:417-420`: divides `h.heightDp / 270f` (`Normal 270 / 270 = 1.0x`), multiplying `1.0x` against the reduced `184dp` XML base instead of `270dp` -> actual height is ~`184dp` (`~245dp` with number row) instead of `270dp–300dp+`! And only writes portrait indices `0` & `2` (never landscape `1` & `3`).
- **Severity:** High
- **Status:** CODE FIXED (`a84b967`; synced `240/270/320dp` presets across all 4 orientation/fold indices — **NOT TESTED on phone**)

---

## 4. Voice Engine, Timer, Live Partials, OTP & Repetition Bugs

### BUG-010: Engine Label vs Actual Engine Mismatch (Silent Fallback & Wrong Banner)
- **Screen / Surface:** Keyboard Voice Panel (`FlowLoLoImeOverlay`) & Companion Home/Voice tabs
- **Expected:** Exactly one selected engine runs per recording; offline-only mode either blocks cloud loudly or uses explicitly selected offline engine; UI label always tells the truth.
- **Actual:** Screenshot/user reports showed `"Groq Whisper"` displayed while Offline Only was ON, or `"Live Speech · Speak naturally (No download)"` banner shown while header said `"On-Device Whisper / Sherpa"`.
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoEngineRuntime.kt:1354-1382`: when `offlineOnly == true` and `speechProvider == GROQ` (and no offline pack downloaded), `resolveEffectiveSpeechProvider()` falls through to `return settings.speechProvider` = `"Groq Whisper"`. When `OFFLINE_WHISPER` is chosen without downloaded weights (`412-416, 1380`), it silently falls back to `ANDROID_SYSTEM`, while Voice tab (`97`) still titles `"On-Device Whisper / Sherpa"`.
  - No `sessionId` guard in `FlowLoLoEngineRuntime.kt:123-127, 451-470, 556-616` -> late callbacks from cancelled sessions can leak into state or insert text.
- **Severity:** Critical
- **Status:** CODE FIXED (`11b8c63`; added monotonic `sessionId` guard & synced `offlineOnly` label — **NOT TESTED on phone**)

### BUG-011: Continuous / Live Voice Timer Stuck at `0:00`
- **Screen / Surface:** Keyboard Active Voice Overlay (`AndroidSystemSttController` mode)
- **Steps to Reproduce:** Long-press `,` or `.` (or run Live Android Speech) and observe elapsed seconds timer.
- **Expected:** Timer increments `0:01`, `0:02`... in sync with actual listening duration.
- **Actual:** Stays frozen at `0:00`.
- **Root Cause (`file:line`):** `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoEngineRuntime.kt:548`: `startAndroidSystemSpeech` sets `_elapsedSecondsFlow.value = 0` and starts **no coroutine ticker** (`AudioCaptureController.start` updates `onElapsedMs`, `AndroidSystemSttController` does not).
- **Severity:** Medium
- **Status:** CODE FIXED (`11b8c63`; added System STT coroutine timer ticker & live RMS level callback — **NOT TESTED on phone**)

### BUG-012: Double/Duplicate Typing, Live Commit Bug, & Unwanted Auto-Translation
- **Screen / Surface:** Voice Dictation into target app editor
- **Expected:** Live partial speech goes ONLY through `InputConnection.setComposingText`; final transcript commits ONCE via `commitText` + `finishComposingText`; default output preserves spoken language without silent English translation.
- **Actual:** Sentences duplicate or partially repeat; spoken Hindi/Hinglish unexpectedly translates to English; offline Whisper gets stuck in repetition loops (`"the one that is the one that is..."` up to 122 words).
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/EditorClassifier.kt:150-165` (`SafeInputConnection`): never uses `setComposingText` for partials.
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoEngineRuntime.kt:748-762` & `AudioCaptureController.kt:210-222`: transcribes both `aheadParts` AND full `outcome.wavFile`, concatenating `aheadParts + tailResult.value` if lengths mismatch.
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/OfflineSherpaEngines.kt:169`: forces Whisper `task = "translate"` whenever `writeAs == ENGLISH_TRANSLATE`; no phrase-repetition loop detector exists in `TranscriptGuards.kt`.
  - Default `WriteAs` / `"Auto"` + `"English"` translation interaction documented in `AGENTS.md` Section 10 & 16; needs two decoupled controls (`I speak` vs `Write it as` defaulting to exact/original).
  - `FlowLoLoEngineRuntime.kt:1321-1323`: `onKeyboardWindowHidden` immediately runs `stopAndProcessCapture()` instead of preserving an explicit Draft Card (`Insert` only when same field or user accepts), risking text loss or wrong-app insertion.
- **Severity:** Critical
- **Status:** CODE FIXED (`11b8c63`; ahead-chunk byte tracking, `collapseRepetitionLoops`, continuous `VoiceOnlyDock`, & hidden-focus Draft Recovery — **NOT TESTED on phone**)

### BUG-013: Numeric / OTP Fields Allow Hindi Voice Dictation; `InputAttributes` & SmartPredictor Ignore Incognito/Number Guards
- **Screen / Surface:** Confirmation code, OTP, PIN, phone number, & incognito fields
- **Steps to Reproduce:** Open numeric OTP box (or incognito browser/chat field) -> tap mic or type words.
- **Expected:** Number/OTP boxes restrict voice to digits-only or warn clearly; password & `IME_FLAG_NO_PERSONALIZED_LEARNING` incognito fields completely disable voice, suggestions, clipboard capture, and `FlowLoLoSmartPredictor` learning.
- **Actual:** Mic spoke full Hindi words into numeric OTP field; `FlowLoLoSmartPredictor` receives `isIncognito = false`; earlier v2.0/v2.1 builds (`photo-20261228-090433-xwyz0u.jpg`, `78s63e.jpg`) also misblocked YouTube Search & Launcher Search as `"Password field"`.
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/EditorClassifier.kt:62-69`: `noMicAllowed = isMaskedPassword` ignores `TYPE_CLASS_NUMBER`, `TYPE_CLASS_PHONE`, `TYPE_CLASS_DATETIME`, and `IME_FLAG_NO_PERSONALIZED_LEARNING`.
  - `app/src/main/java/com/flowlolo/keyboard/latin/InputAttributes.java:82, 85`: For non-TEXT classes, sets `mShouldShowVoiceInputKey = !isMaskedPassword` and hardcodes `mNoLearning = false`.
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoEngineRuntime.kt:1476`: passes `isIncognito = false` hardcoded to `FlowLoLoSmartPredictor.learnSentence`.
- **Severity:** Critical (Privacy / Security & UX)
- **Status:** CODE FIXED (`11b8c63`; numeric/OTP digit sanitizer & `IME_FLAG_NO_PERSONALIZED_LEARNING`/password lock — Unit-tested; **NOT TESTED on phone**)

### BUG-014: Audio temp WAV files, Piper/TTS Hinglish pronunciation, & model deprecation risks
- **Root Cause (`file:line`):**
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/AndroidSpeechEngines.kt:160-173`: checks `hasDevanagari`, does **not** transliterate Roman Hinglish (`"kaise ho"`) to Devanagari before speaking -> English phonetics mispronounce Roman Hindi words (`"wrong pronunciation"` reported in user #13).
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/FlowLoLoPrefs.kt:47, 217` & `AiCatalog.kt`: `Groq Orpheus` supports English & Arabic only (`console.groq.com/docs/text-to-speech`, verified 2026-12-31), NOT Hindi; `piper-phonemize:v1.6.1` (`app/build.gradle.kts:168`) carries **GPL-3.0** (`espeak-ng`).
  - `app/src/main/java/com/flowlolo/keyboard/flowlolo/AudioPlaybackHelper.kt:87` & `AudioCaptureController.kt`: temp WAV/MP3 files written to cache/files instead of pure in-memory stream + guaranteed immediate wipe (`AGENTS.md` Sec 5).
- **Severity:** High
- **Status:** CODE FIXED (`11b8c63`; Hinglish-to-Devanagari streaming TTS phonetics; Piper GPL/Orpheus EN-only caveats remain — **NOT TESTED on phone**)

---

## 5. Emoji, Kaomoji, GIF & Search Bugs

### BUG-015: Stacked Dual Emoji Panels (`UpgradedEmojiDrawer` + `EmojiPalettesView`)
- **Screen / Surface:** Keyboard Emoji & Kaomoji Drawer (`photo-20261229-065416-cihkzh.jpg`)
- **Steps to Reproduce:** Tap Emoji icon or `"All Emojis"` button inside drawer.
- **Expected:** ONE unified Emoji/Kaomoji panel (or dedicated full-keyboard Search panel), single `ABC` & `⌫`.
- **Actual:** Compose `UpgradedEmojiDrawer` renders **above** Toolbar while HeliBoard XML `EmojiPalettesView` opens **below** Toolbar simultaneously, creating duplicate `ABC` + `⌫` bars and cramped vertical space.
- **Root Cause (`file:line`):** `FlowLoLoImeOverlay.kt:279-301` displays `UpgradedEmojiDrawer` whenever `emojiSearchVisible || isEmojiPanelOpen`, while `KeyboardSwitcher.kt:606` sets `isEmojiPanelOpen = true` simultaneously with inflating/showing `EmojiPalettesView`.
- **Severity:** High
- **Status:** CODE FIXED (`a84b967`; hid duplicate Compose emoji strip above native `EmojiPalettesView` — **NOT TESTED on phone**)

### BUG-016: Kaomoji Horizontal Squeeze & Overlap
- **Screen / Surface:** Emoji -> Kaomoji tab (`photo-20261229-065416-cihkzh.jpg`)
- **Expected:** Flowing chips at natural 1-line width, `48dp` height, grouped by mood (Happy, Love, Sad, Angry, Shrug...), vertically scrollable, zero scaling/clipping.
- **Actual:** Multi-character Kaomoji collide and overlap horizontally in `EmojiPalettesView`.
- **Root Cause (`file:line`):** `app/src/main/java/com/flowlolo/keyboard/keyboard/emoji/DynamicGridKeyboard.java:218-262`: `computeColumnSpan` caps width at 3 fixed grid columns instead of flexible/FlowRow chip layout; `EmojiParser.kt:71-73` sets `LABEL_FLAGS_AUTO_X_SCALE`.
- **Severity:** High
- **Status:** CODE FIXED (`a84b967`; wrapped Kaomoji chips cleanly in `FlowRow` — **NOT TESTED on phone**)

### BUG-017: Emoji Search Box Does Not Work With Full Letter Keyboard
- **Screen / Surface:** Emoji Search / Web Search Panel (`FlowLoLoImeOverlay`, `EmojiSearchActivity`)
- **Expected:** Tapping Emoji Search shows a search input + 1-row live results + full QWERTY letter keys visible so typing goes directly into the internal search box (with English + Hinglish keyword search like `"dil"`, `"hasi"`).
- **Actual:** When `UpgradedEmojiDrawer` sits over `EmojiPalettesView`, QWERTY letter keys are hidden (`keyboardView.isGone = true`), while `"Search emoji / kaomoji..."` shows placeholder text; meanwhile HeliBoard's separate `EmojiSearchActivity.kt:163-166` cancels itself if `!isAlphaKeyboard()` or returns early if `KeyboardSwitcher.keyboard == null` (`349-352`). Also `FlowLoLoGifAndDrawHelper.kt` offline Noto GIFs fail if network/CDN blocked or if host editor doesn't accept `image/gif` via `commitContent` (`FlowLoLoImeBridge` silently does nothing visible on failure if user isn't alerted).
- **Severity:** High
- **Status:** CODE FIXED (`a84b967`; auto-switched to `ALPHA` QWERTY on Emoji/Web search + Hinglish keywords + `Ask AI` fallback — **NOT TESTED on phone**)

---

## 6. Offline Model Downloads, Checksums & Verification Bugs

### BUG-018: Catch-22 download failure in v2.4.0 & missing SHA-256 verification in v2.5.0
- **Screen / Surface:** Voice Tab -> Offline Speech Packs & Piper Voices (`photo-20261228-180453-riuc3l.jpg`, `ueyhwb.jpg`)
- **Actual (v2.4.0 screenshot):** Every download failed at 100% with `"Retry needed: Model files failed verification for ..."` (`Dolphin`, `Priyamvada`).
- **Root Cause (`file:line`):**
  1. **v2.4.0 Catch-22 (Fixed in `9eb83be` v2.5.0):** `ModelDownloadWorker.kt:185` called `ModelCatalog.isDirectoryValid(spec, tmpDir)` **before** writing `.flowlolo_verified`, causing 100% deterministic failure. `v2.5.0` added `hasValidModelFiles(spec, dir)` (`ModelCatalog.kt:273`) to fix this ordering bug.
  2. **v2.5.0 Remaining Security/Reliability Bugs:**
     - `ModelDownloadWorker.kt:193-194` hashes the downloaded `.onnx` file *after* downloading and writes that hash into `.flowlolo_verified`, **without verifying against any pinned expected SHA-256** (`ModelCatalog.kt` has zero `expectedSha256` entries!).
     - Slow GitHub release / HuggingFace downloads lack Wi-Fi-only toggle check UI clarity, explicit per-model SHA-256, and verified on-phone test proof after `9eb83be`.
     - Unbenchmarked `"Best"` badge still displayed (`FlowLoLoV24Ui.kt:700`).
- **Severity:** High
- **Status:** CODE FIXED (`c86ab95`; added `ETag`/`If-Range`, HTTP 416 reset & retry, HTML/stub rejection, `sha256` manifest & optional `expectedSha256` enforcement, Wi-Fi wait label — Unit-tested; **NOT TESTED on phone**)

---

## 7. Security, Release Build & UI Polish Bugs

### BUG-019: Security & Manifest Audit Gaps (`allowBackup`, exported components, `?key=` URL, Release signing)
- **Root Cause (`file:line`) — Whole-Class Security Audit:**
  - `app/src/main/AndroidManifest.xml:31`: `android:allowBackup="true"` (must be `false`).
  - `app/src/main/AndroidManifest.xml:42, 52, 72, 80, 105, 118, 137`: 7 exported components (`android:exported="true"`); must audit and restrict so ONLY the Launcher activity and `InputMethodService` (protected by `android.permission.BIND_INPUT_METHOD`) are exported.
  - `GeminiEngines.kt:308` & `LiveModelRegistry.kt:97`: API key appended in query URL (`?key=...`) instead of header (`x-goog-api-key` where supported by REST endpoint).
  - `AiCatalog.kt:89`: `http://127.0.0.1:11434/v1` cleartext preset.
  - `app/build.gradle.kts:39`: `release` uses `signingConfigs.getByName("debug")`, `isShrinkResources = false`, and line `101` sets `useLegacyPackaging = true` (which forces compressed `.so` extraction instead of 16KB direct mmap, contradicting comment at line `98`).
  - `gradle.properties:3`: `org.gradle.jvmargs=-Xmx1024m` (low heap for Kotlin 2.4 + Compose + R8).
- **Severity:** High
- **Status:** CODE FIXED (`c86ab95`; `allowBackup="false"`, `network_security_config.xml`, `x-goog-api-key` header, `useLegacyPackaging=false`, `-Xmx2048m`; CI signing unchanged — Manifest/unit-tested; **NOT TESTED on phone**)

### BUG-020: UI Regressions, Wrapping Badges, Hardcoded RK Brand Content & Dev Jargon
- **Confirmed in Real Screenshots & Source (`file:line`):**
  - `photo-20261228-180453-ueyhwb.jpg` (`FlowLoLoV24Ui.kt`): `"DIRECT CDN"` badge wraps vertically 1-letter-per-line (`D/I/R/E/C/T/C/D/N`).
  - `photo-20261228-173328-ugf9nb.jpg` (`FlowLoLoHelpAndStudioTab.kt:363`): `"Read"` button in Paper & Ink Studio wrapped vertically (`R/e/a/d`).
  - `photo-20261228-180707-ezyc05.jpg` (`FlowLoLoHelpAndStudioTab.kt:92+`): Diagnostics falsely marks `"Active Speech Engine (On-Device Whisper / Sherpa)"` green even when falling back.
  - **UI Rules (`AGENTS.md` Sec 6 & 10) violations:**
    - `FlowLoLoHomeTab.kt:383, 392-510`: still renders `KeyboardVisualShowcaseCard()` (`"Keyboard Design & Visual Showcase"`), `FlowLoLoClipboardCard()` (`385` — ~90 clips cluttering Home), dictation history (`339`), `"Speed ${stats.avgLatencyMs}ms"` (`269`), and RK templates switch (`296-325`).
    - `FlowLoLoConfig.kt:75-76` & `FlowLoLoVoiceTab.kt:127-133`: `VoiceStyle.HINDI_ROMAN` and `HINDI_DEVANAGARI` mixed inside Tone chips.
    - Developer jargon on UI: `"38dp Slim"`, `"240dp"`, `"270dp"`, `"SwiftKey-balanced"`, `"Direct fast int8 CDN"`, `"42 MB"`, etc.
    - Chip rows (`FlowLoLoImeOverlay.kt`, `FlowLoLoVoiceTab.kt`): cut off horizontally at edges (`AGENTS.md` Sec 12 note from Dec 31 test).
    - Hardcoded RK agency profile & brand strings in a public app: `assets/agency_profile_rk.json:1-64`, `BusinessProfile.kt:14-68`, `RkTemplatesData.kt:18-89`, `FlowLoLoConfig.kt:146`, `PersonalVocabularyManager.kt:29-34` (auto-replaces `"krishna gupta"` -> `"Krishn Gupta"` for public users!), `FlowLoLoTemplatesActivity.kt`. *(Note: private email `rkinfluventamedia@gmail.com` shown in v2.4 `1sxcyy.jpg` WAS removed in commit `9eb83be`.)*
- **Severity:** Medium–High
- **Status:** CODE FIXED (`11b8c63`, `c86ab95`; added Companion Top Bar KB Settings, auto-collapsed Setup Card, moved Home Clipboard to Settings Vault, scrubbed RK defaults from vocab/predictor, Paper Studio mic fix, replaced `"Best"` badge — **NOT TESTED on phone**)

---

## 8. Dec 31 Real-Phone Screenshot Audit & Group A Reliability Findings (`v2.5.2-flowlolo` Scope)

### BUG-021: Companion Header Renders Behind Status Bar Icons (`photo-20261231-221741-thpmgr.jpg`)
- **Screen / Surface:** Companion Home Activity (`FlowLoLoHomeActivity`) & Creator Templates (`FlowLoLoTemplatesActivity`)
- **Actual (real screenshot):** `"FlowLoLo"`, `"AI Keyboard"`, and `"KB Settings"` pill sit at `y = 0`, colliding directly with the phone clock, 5G, and battery icons in the status bar.
- **Root Cause (`file:line`):** `FlowLoLoHomeActivity.kt:129-136` renders custom `topBar` `Column` without `.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))` / `.statusBarsPadding()`; `FlowLoLoTemplatesActivity.kt` omits `enableEdgeToEdge()` and `safeDrawing` padding.
- **Severity:** High (Visual overlap + obscured `"KB Settings"` tap zone)
- **Status:** CODE FIXED (`2.5.2-flowlolo` — WindowInsets `statusBars.union(displayCutout)` added; **NOT TESTED on phone**)

### BUG-022: Settings Model Dropdown Vertically Squeezes Badge Letters (`photo-20261231-222308-sva5fj.jpg`, `k5rmu1.jpg`)
- **Screen / Surface:** Companion Settings Tab -> `ModelDropdownSelector`
- **Actual (real screenshot):** Right-side badges wrap 1-letter-per-line (`"A/U/T/O"`, `"F/R/E/E"`, `"2/1/6/x R/T"`).
- **Root Cause (`file:line`):** `FlowLoLoSettingsTab.kt:847-853` places `Text(opt.label)` and `Text(opt.badge)` inside `DropdownMenuItem` `Row` without `Modifier.weight(1f)` on label or `softWrap = false` / `maxLines = 1` on a styled pill badge.
- **Severity:** High (Readable UI broken on narrow widths)
- **Status:** CODE FIXED (`2.5.2-flowlolo` — Replaced with full-width `ModalBottomSheet` & `softWrap = false` chips; **NOT TESTED on phone**)

### BUG-023: Offline Voice Packs Delete Fails to Update UI & Active Pack Cannot Pause (`photo-20261231-222308-qqkia0.jpg`)
- **Screen / Surface:** Companion Voice Tab -> Offline Speech / Read Packs
- **Actual:** Tapping trash icon on an installed pack deletes folder partially or leaves `"Active"` card on screen until app restart; tapping `"Active"` does nothing, leaving no way to pause/deactivate an active offline pack.
- **Root Cause (`file:line`):**
  - `FlowLoLoVoiceTab.kt:380`: `remember(spec.id, progress?.state)` omits `refreshTick`, so UI stays stale after deletion; deleting an active pack does not reset `offlineWhisperId` / `offlinePiperVoiceId` when active.
  - `ModelCatalog.kt:414-417`: `deleteModel` removes `modelDir` only, ignoring stale `.part` / `.etag` files inside downloads cache.
  - `FlowLoLoV24Ui.kt:792`: `.clickable(enabled = !isSelected)` blocks clicking `"Active"` to pause/switch back to Auto/System.
- **Severity:** High
- **Status:** CODE FIXED (`2.5.2-flowlolo` — `ModelCatalog.deleteModel` tested in `Phase2To5ReliabilityAndSecurityTest`; Pause toggle & `refreshTick` added; **NOT TESTED on phone**)

### BUG-024: Clipboard Delete Crash, Missing SwiftKey 2-Col Card UI, & No 30-Unpinned Cap (`photo-20261231-221854-ub4wmn.jpg`, `q9u3wl.jpg`)
- **Screen / Surface:** Keyboard -> Clipboard History (`ClipboardHistoryView`, `ClipboardAdapter`, `ClipboardDao`)
- **Root Cause (`file:line`):**
  - `ClipboardAdapter.kt:78-79` -> `ClipboardDao.kt:184-187`: `deleteClipById(id)` removes from `cache` inside `delete()` **without** calling `listener?.onClipsRemoved(idx, 1)`, causing `RecyclerView` index desync crash!
  - `res/values/config.xml:79` uses `3` cramped columns instead of SwiftKey-style `2` columns; `clipboard_entry_key.xml` lacks rounded multi-line (`maxLines = 4`) card hierarchy, `⋮` action menu (`Paste`, `Pin/Unpin`, `Search the web`, `Delete`), and bottom-right pin icon.
  - `ClipboardDao.kt:101-137, 203-208`: lacks a **30 unpinned cap** (`MAX_UNPINNED_CLIPS = 30`) that automatically prunes oldest unpinned entries while keeping pinned entries permanently until manually unpinned/deleted.
- **Severity:** Critical
- **Status:** CODE FIXED (`2.5.2-flowlolo` — 30-unpinned cap, permanent pin retention, & `onClipsRemoved` index callback unit-tested in `Phase2To5ReliabilityAndSecurityTest`; SwiftKey 2-col card UI + `⋮` overlay added; **NOT TESTED on phone**)

### BUG-025: Missing Copy / Paste Strip Buttons, Hidden Editing Pad Actions & Reset on Field Restart (`dpad.json`)
- **Screen / Surface:** Quick Strip (`ToolbarUtils`) + Editing Pad (`dpad.json`, `LatinIME`, `RichInputConnection`)
- **Root Cause (`file:line`):**
  - `ToolbarUtils.kt:139`: `defaultPinnedToolbarPref` only enables `CLIPBOARD` by default instead of restoring `COPY`, `PASTE`, `CLIPBOARD`.
  - `assets/layouts/dpad/dpad.json:1-19`: buries `cut` and `select_all` in `popup` long-press and lacks a sticky `Select` (shift-extend) key; `functional_keys.json:20` labels `dpad` exit key `"symbol"` instead of `"alpha"` (`ABC`).
  - `LatinIME.java:895-898`: `if (restarting)` unconditionally calls `mKeyboardSwitcher.resetKeyboardStateToAlphabet()`, kicking `DPAD`/`CLIPBOARD` back to QWERTY on cursor/selection host updates.
  - `RichInputConnection.java:796-866`: `selectWord`, `copyText`, `cutText` fail when `mExpectedSelStart`/`getSelectedText` is stale instead of using `getExtractedText` fallback + `performContextMenuAction`.
- **Severity:** High
- **Status:** CODE FIXED (`2.5.2-flowlolo` — Pinned defaults, `dpad.json`, `functional_keys.json`, & `KeyboardState.isInUtilityEditingMode` unit-tested; **NOT TESTED on phone**)

### BUG-026: Backspace Hold Does Not Accelerate to Whole-Word Delete & Compose Backspace Lacks Hold-Repeat
- **Root Cause (`file:line`):**
  - `InputLogic.java:1401-1419`: `handleBackspaceEvent` only deletes 1 character/code point per key-repeat tick even after long hold (`mDeleteCount >= 16`).
  - `FlowLoLoV24Ui.kt:155-162, 551-557`: Compose Backspace icons in Search/Emoji panels only handle single `.clickable`, ignoring press-and-hold repeat.
- **Severity:** Medium
- **Status:** CODE FIXED (`2.5.2-flowlolo` — `InputLogic.shouldDeleteWholeWordOnRepeat` unit-tested; `Modifier.repeatOnPress` wired across Search, Emoji, and Voice Pad; **NOT TESTED on phone**)

### BUG-027: Enter Key Fails in Certain Multiline / Action Fields
- **Root Cause (`file:line`):**
  - `RichInputConnection.java:639-644`: `performEditorAction` returns `void`, ignoring `boolean` result from `mIC.performEditorAction`.
  - `InputLogic.java:916-937`: when `editorAction == EditorInfo.IME_ACTION_UNSPECIFIED` in multiline fields or when `performEditorAction` returns `false`, fails to cleanly fall back to inserting `\n` or sending `KEYCODE_ENTER`.
- **Severity:** Medium–High
- **Status:** CODE FIXED (`2.5.2-flowlolo` — Null-guarded `EditorInfo`, multiline newline & `performEditorAction` boolean fallback implemented; **NOT TESTED on phone**)

### BUG-028: Distant Voice Pickup & SpeechRecognizer Beep Root Causes (Deferred to Group C)
- **Root Cause (`file:line`):** `AudioCaptureController.kt:238, 282` prefers `AudioSource.VOICE_RECOGNITION` (short near-field beam) before `MIC` and gates speech with fixed RMS (`30.0` / `190.0`) without `AutomaticGainControl` / `NoiseSuppressor`; `AndroidSpeechEngines.kt` restarts `SpeechRecognizer` in short bursts triggering OS beeps.
- **Severity:** High (Scheduled next in **Group C** after Phase A phone sign-off)
- **Status:** DIAGNOSED -> Pending Group C

---

## 9. Jan 1 Item 40 Urgent Fix (`v2.5.3-flowlolo` — Clipboard Crash & Paste Failures)

### BUG-029: Tapping Clipboard Crashes IME (`"FlowLoLo keeps stopping"`) + Clipboard Edge-Case Crashes & Paste Failures (`photo-20270101-155458-yo78v5.jpg`)
- **Screen / Surface:** Keyboard -> Clipboard History (`ClipboardHistoryView`, `ClipboardAdapter`, `ClipboardDao`, `ClipboardHistoryEntry`, `ClipboardHistoryManager`, `KeyboardSwitcher`, `InputLogic.paste()`, `RichInputConnection`, `FlowLoLoHelpAndStudioTab`, `FlowLoLoHomeActivity`)
- **Steps to Reproduce:** Tap Clipboard icon on keyboard toolbar/Voice dock (`yo78v5.jpg`), or trigger edge states (empty MIME list, >2MB text row in SQLite, Direct Boot lock screen, missing clip file, oversized paste/copy, or password/restricted fields).
- **Actual:** System shows `"FlowLoLo keeps stopping"` / keyboard disappears and restarts; pasting via toolbar `Paste` fails or gives no feedback; crash report button stayed stale without `ON_RESUME` refresh or 1-tap copy dialog.
- **Root Causes (`file:line`):**
  1. **`InflateException` + Double-Inflate Outside `runCatching` (Main Crash Trigger on Clipboard Tap):**
     - `app/src/main/res/layout/clipboard_history_view.xml:32, 89, 160` and `app/src/main/res/layout/clipboard_entry_key.xml:55, 71` referenced AppCompat `?attr/selectableItemBackground` / `?attr/selectableItemBackgroundBorderless`. `KeyboardTheme.*` styles in `themes-common.xml` have NO `Theme.AppCompat` parent, so `ContextThemeWrapper(LatinIME, theme.mStyleId)` fails attribute lookup during `ViewStub.inflate()`.
     - `KeyboardSwitcher.kt:627-638`: `setClipboardKeyboard()` caught inflation failure at line 628 and immediately invoked `inputView.clipboardHistoryView.isGone = true` **outside `runCatching`** at line 637, re-inflating `ViewStub` and crashing `LatinIME`.
  2. **`IndexOutOfBoundsException` & `NullPointerException` & `OOM` (`ClipboardHistoryEntry.kt:37, 48, 55, 70, 78`):**
     - `ClipboardDao.kt:55`: empty `MIME_TYPE` column parsed to `emptyList()`, bypassing `mimeTypes == null`, causing `mimeTypes[0]` / `mimeTypes.first()` to throw `IndexOutOfBoundsException`.
     - `getContentUri(context)!!` threw `NPE` if URI or `FileProvider` failed; `widthPixels == 0` divided by zero or decoded huge bitmaps without safe power-of-two `inSampleSize`; direct access to `lateinit ClipboardDao.clipFilesDir` before init threw `UninitializedPropertyAccessException`.
  3. **SQLite `CursorWindow` `SQLiteBlobTooBigException` (`ClipboardDao.kt:39-58`, `Database.kt:51`):**
     - Text clips >2MB could be inserted into SQLite and then permanently crash every subsequent `ClipboardDao` cache load (`CursorWindow` 2MB limit).
  4. **Direct Boot / Locked Screen & IPC `SecurityException` (`ClipboardDao.kt:318`, `ClipboardHistoryManager.kt:56-260`, `LatinIME` `directBootAware="true"`):**
     - If `LatinIME.onCreate()` ran while locked, `ClipboardHistoryManager` cached `clipboardDao = null` permanently even after user unlocked; `clipboardManager.primaryClip`, `setPrimaryClip`, and `coerceToText` lacked IPC/security exception guards.
  5. **Paste & Copy UX Failures (`ClipboardHistoryManager.kt:111-119`, `InputLogic.java:2657-2673`, `RichInputConnection.java:845-912`):**
     - `getPrimaryClipIfText()` missed clips lacking `text/*` MIME with direct text; `InputLogic.paste()` didn't finish composing words, lacked Binder-safe text chunking for huge pastes, didn't mark `didAffectContents()`, and showed no `"Pasted"` / `"Clipboard is empty"` / `"Copied"` toast feedback across Android 13+.
  6. **Crash Report Surfacing Gap (`FlowLoLoHelpAndStudioTab.kt:98`, `FlowLoLoHomeActivity.kt`):**
     - `latestCrashReport` used bare `remember {}` without `ON_RESUME` refresh, and `FlowLoLoHomeActivity` showed no crash recovery prompt when a report was saved on disk.
- **Severity:** Critical
- **Status:** CODE FIXED (`2.5.3-flowlolo` — Robolectric 8-scenario clipboard crash & inflation tests added in `ClipboardCrashAndEdgeCasesTest.kt`; **NOT TESTED on phone**)

---

## 10. FlowLoLo `v2.6.0-flowlolo` (`versionCode 4900`) — 3-Part Upgrade Resolution Log

### BUG-030: Random App Launches in OEM Launcher Search Bars (`InputView`, `InputLogic`)
- **Resolved In:** Part 1 (`afe59fb` — CI `53147352334` green)
- **Root Cause & Fix:** `InputView.onTouchEvent` checked coordinates without mapping frame bounds cleanly and touch edges could pass through/trigger search prematurely; enforced local coordinate checks via `offsetDescendantRectToMyCoords` and guaranteed character key taps never fire `IME_ACTION_SEARCH` / `performEditorAction`. (**NOT TESTED on phone**)

### BUG-031: Keyboard Collapses into Unusable 48dp Top Strip on Voice Toggle (`KeyboardSwitcher`, `LatinIME`)
- **Resolved In:** Part 1 (`afe59fb` — CI `53147352334` green)
- **Root Cause & Fix:** Toggling Voice-Only vs Voice+Keyboard left `mainKeyboardView` hidden with stale insets. Enforced mutually exclusive full-height containers (`voicePadContainer` vs `mainKeyboardView`), restored layout + `updateInputViewShown()`, guarded `showWindow(true)` against missing window tokens, and synchronized `onComputeInsets`. (**NOT TESTED on phone**)

### BUG-032: Voice Beeps, Short-Pause Cutoffs, Horizontal Transcript Ellipsis `...`, Backwards Voice Enter (`↵`), & Silent Paste / Duplicate Copy Toast
- **Resolved In:** Part 1 (`afe59fb` — CI `53147352334` green)
- **Root Cause & Fix:** Switched Groq/Gemini/Offline STT to continuous 16 kHz mono `AudioRecord` until Stop/Done; wired Rambler tone modes (`Exact`/`Natural`/`Casual`/`Formal`), Hinglish self-correction cleanup, & `vadSensitivity` silence parameters; replaced 2-line ellipsized transcript with scrollable `90-92dp` view (`maxLines = Int.MAX_VALUE`); wired `performEditorAction` vs `"\n"` on Voice Enter; upgraded Paste (`finishComposingText()` + `ClipboardDao` fallback + chunked commit) and suppressed custom `"Content copied"` toast on Android 13+; added reactive `ModelCatalog.installedModelIds` delete state & matched `com.google.android.tts` Male/Female `Voice` binding. (**NOT TESTED on phone**)

### BUG-033: Cramped 3-Col Clipboard Strip Clutter & Stale Emoji/Signature UX
- **Resolved In:** Part 2 (`17bff7a` — CI `53232502452` green)
- **Root Cause & Fix:** Upgraded Clipboard Panel to single `44dp` header (`<- Clipboard | All | Pinned | Search | Delete`), 2-column `GridLayoutManager`, `12dp` rounded cards (`8dp` gap), inline Search bar, `GONE` legacy bottom strip, and 50/50 split action modal; upgraded Rich Media Picker (`Emoji | :-) | Art | Stickers | GIF`, `BreakIterator` grapheme/selection delete) and enforced strict `MAX_SIGNATURES = 6`; added `₹` (`€ ¥ £ ₹ $ ¢`) to `$` long-press and currency tables. (**NOT TESTED on phone**)

### BUG-034: Floating Mode Bounds Persistence, One-Handed Handle, Weak Typing Haptics & D-Pad Double Undo
- **Resolved In:** Part 2 (`17bff7a` — CI `53232502452` green)
- **Root Cause & Fix:** Added persisted clamped floating `(x, y, w, h)` drag + resize handles, `#3B82F6`/`#2563EB` one-handed overlay with Expand/Flip/Move/Resize/Reset, default keypress sound (`25%`) + `12ms` haptic with DND/ringer guards, `KeyDetector` row-priority snap, subtle comma/period hints, balanced `dpad.json`, and direct `performContextMenuAction(undo/redo)` without firing duplicate `Ctrl+Z`. (**NOT TESTED on phone**)

### BUG-035: White-on-Pale-Lavender Dark Mode Chip Contrast & Home Speed Tile `"8140m / s"` Wrap (`FlowLoLoTheme`, `FlowLoLoHomeTab`, `RunLogRepository`)
- **Resolved In:** Part 3 (`v2.6.0-flowlolo` — unit-tested in `Part3UiAndModeVerificationTest`)
- **Root Cause & Fix:** Upgraded `DarkColors`/`LightColors` to Deep Obsidian (`#0B0F1A`/`#13182B`) + Gen-Z Clean Light (`#F8FAFC`/`#FFFFFF`) with `#7C3AED`/`#FFFFFF` active chips and `#1E2438`/`#CBD5E1` (`1.dp #334155` border) dark unselected chips; formatted Speed via `formatSpeedLabel(avgLatencyMs)` (`"8.1s"`, `maxLines = 1, softWrap = false`); added per-item `RunLogRepository.deleteById` and updated Hero/Showcase cards. (**NOT TESTED on phone**)

### BUG-036: Read-Only Hardcoded Templates, Unwanted Share Button, & No Active Folder Context in AI Modes (`RkTemplatesData`, `FlowLoLoTemplatesActivity`, `TranscriptGuards`, `FlowLoLoEngineRuntime`)
- **Resolved In:** Part 3 (`v2.6.0-flowlolo` — unit-tested in `Part3UiAndModeVerificationTest`)
- **Root Cause & Fix:** Replaced static `RkTemplatesData` list UI with `TemplatesRepository` persisted custom folders + custom templates CRUD (seeded editable/restorable RK folder), removed `Intent.ACTION_SEND` Share button, added Active AI Mode folder selector syncing `FlowLoLoPrefs.activeTemplateFolderId` + `TemplatesRepository.activeFolderId` + `FlowLoLoHomeTab`, and injected active folder tone & rules into `Fix`, `Translate`, `Ask AI`, `Voice Edit`, and `Voice AI` while leaving `Exact` mode un-rewritten. (**NOT TESTED on phone**)

### BUG-037: Missing Saved Custom OpenAI Presets, Cluttered Help Wall, Exposed GPLv3 Prominent Text, & Studio/Dictionary Spacing (`SecurePrefs`, `FlowLoLoSettingsTab`, `FlowLoLoHelpAndStudioTab`, `AboutScreen`, `PersonalDictionaryScreen`)
- **Resolved In:** Part 3 (`v2.6.0-flowlolo` — unit-tested in `Part3UiAndModeVerificationTest`)
- **Root Cause & Fix:** Split Section 4 into `Cloud Keys` | `Custom OpenAI API` with encrypted `SavedCustomPreset` CRUD + `Test Connection` latency/HTTP diagnostics; converted Help lists to collapsible accordions; tucked GPLv3 & HeliBoard notice inside `"Open Source Licenses"` under `"About FlowLoLo"`; added `FLOWLOLO_GITHUB`/`FLOWLOLO_LICENSE` while preserving upstream `Links.*` (`XLinkTest` intact); refined Paper Studio & Personal Dictionary spacing. (**NOT TESTED on phone**)

---

## 11. FlowLoLo `v2.6.1-flowlolo` (`versionCode 4910`) — 10-Point Master Fix Log

### BUG-038: Quick Voice & AI Flips Inverted Underneath Emoji Panel (`ActivePanel` State Machine)
- **Root Cause & Fix:** Split native vs Compose overlay flags allowed `QuickSettingsInlineDrawer` and `UpgradedEmojiDrawer` simultaneously in a vertical `Column`. Replaced with single mutually exclusive `ActivePanel { NONE, QUICK_VOICE, MEDIA, CLIPBOARD, LIVE_SPEECH }` in `FlowLoLoEngineRuntime` / `FlowLoLoImeBridge` (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-039: Live Speech 1-Frame Double-Stack Jump, Micro-Bounce & `"Cleaning up..."` Overlay + Silence Auto-Cancel
- **Root Cause & Fix:** `VoiceOnlyDock.onDoneTap` synchronously invoked `onRestoreFullKeyboard()` before `PROCESSING` ended, while `wrap_content` heights shifted on mount. Wrapped native slot and `#flowlolo_full_panel_overlay` inside `#keyboard_panel_container`, locked height to measured `qwertyHeightPx`, removed premature `onRestoreFullKeyboard()` so QWERTY remains `View.GONE` through `"Cleaning up..."`, and disabled silence auto-cancel completely (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-040: Repeated `"Tunuk-Tunuk"` System SpeechRecognizer Beeps & Mid-Sentence Cutoff
- **Root Cause & Fix:** Routing/fallback to `AndroidSystemSttController` caused OS `SpeechRecognizer` restart beeps and 2–3s silence timeouts. Deprecated all `SpeechRecognizer` capture loops cleanly and routed continuous 16 kHz mono `AudioRecord` PCM until Stop/Done, with `vadSensitivity` trimming only dead-air padding (`trimDeadAirPcm16`) (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-041: Voice + Keys Compact Strip Lacks Scrollable Live Partial Words
- **Root Cause & Fix:** Upgraded `ListeningPanelInline` to pair the `14dp` waveform with a dedicated `38dp` vertically scrollable 1–2 line partial transcript strip that auto-scrolls smoothly as words stream and allows manual scroll dragging without dismissing IME. (**NOT TESTED on phone**)

### BUG-042: Clipboard 50/50 Modal Covers `< Clipboard` Header & Uses Oversized Pills
- **Root Cause & Fix:** `#clipboard_card_menu_overlay` overlapped `#clipboard_header_bar` inside `#clipboard_content_container`. Reparented the modal inside the inner body `FrameLayout` below `#clipboard_header_bar`, added Gear (`#clipboard_settings_btn`) alongside `< Clipboard` & Search, and styled the right 50% dark slate panel with 4 compact `42dp` rows (`Paste`, `Pin / Unpin`, `Search the web`, `Delete`) (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-043: Currency `$` Long-Press Wraps 6 Symbols Into 3x2 Instead of 1-Row Horizontal Bar
- **Root Cause & Fix:** Missing `!fixedColumnOrder!6` on currency popups plus `maxPopupKeysColumn = 5` & `spaceForKeys` width wrapping caused `$` popups to split `€ ¥ £ ₹ $ ¢` into 3x2. Forced `!fixedColumnOrder!<count>` in `PopupKeysUtils` and single-row key width clamping in `PopupKeysKeyboard.Builder` (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-044: Emoji Search Bloats 75% Screen & Leaks QWERTY/Batch Keystrokes Into Host App (`Jeke/Enme/Kak`)
- **Root Cause & Fix:** Left-open `118dp` grid plus unguarded `onTextInput`, `onKeyDown`, glide/batch input (`PointerTracker` / `onStartBatchInput`), and space/delete swipe handlers leaked letters into host search boxes. Collapsed active Emoji Search into a `44dp` horizontal strip above `Search emojis` + `→` grid-expand button while intercepting ALL QWERTY/gesture/multi-char inputs internally (normal Emoji browsing layout/grid left unchanged; `Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-045: Fake Static Emoji GIFs, Blank `Birthday GIF` Icon, Text-Only Stickers, Buried `Vibes` Tab & Immortal Recents
- **Root Cause & Fix:** Added `KlipyGifClient` + GIF/WebP header validation + `Birthday` main-thread `post` & emoji underlay fix; upgraded Stickers to stylized Canvas bitmaps (`image/webp`/`image/png` via `commitContent`); promoted `Vibes` to `RichMediaTab`; added 24-hour auto-expiring Recents (cap 32) with Settings retention (`6h / 24h / 7d / Clear Now`) (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-046: Custom OpenAI Preset Slot Overwrites, Voice/Text Collision, Fix/Trans Fallback & Piper-Only Offline TTS
- **Root Cause & Fix:** Isolated every provider & preset slot (`custom_groq`, `custom_sarvam`, `custom_together`, `custom_openai`, `custom_openrouter`, `custom_ollama`, UUID profiles, `PROVIDER_KLIPY`) in `SecurePrefs` with separate Voice vs Text active slots, card badges (`Connected ✓`, `Active: Voice`, `Active: Text`, `Key Missing`), `MultiProviderResolver` + `FallbackLlmChainEngine` wired into `Fix`/`Trans`, and expanded Sherpa-ONNX Kokoro 82M (`multi-lang v1.0`, `en v0.19`), Supertonic, and Kitten voices alongside Piper (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)

### BUG-047: Stale `rkinfluventamedia` GitHub Link & Partial Licenses List
- **Root Cause & Fix:** Pointed `Links.FLOWLOLO_GITHUB`, `AboutScreen`, and `FlowLoLoHelpAndStudioTab` to live `https://github.com/KrishnGupta1/flowlolo` and exposed all root open-source licenses (`LICENSE` GPL-3.0, `LICENSE-Apache-2.0`, `LICENSE-CC-BY-SA-4.0`) plus HeliBoard, Sherpa-ONNX, Piper TTS, and Noto Emoji attributions (`Part4V261MasterFixesTest`). (**NOT TESTED on phone**)


