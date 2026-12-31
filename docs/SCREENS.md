# FlowLoLo — Numbered Screen & Control Inventory (`docs/SCREENS.md`)

**Baseline:** `v2.5.1-flowlolo` (`versionCode 4801`)  
**How Owner Uses This (`AGENTS.md` Sec 11):** हर screen और हर button को एक number (`#1`, `#2`...) दिया गया है। Owner सीधे number बोलकर बता सकते हैं।

---

## Screen A: Companion App Frame & Home Tab (`FlowLoLoHomeActivity.kt`, `FlowLoLoHomeTab.kt`)

| # | Control / Element | Code (`file:line`) | आसान हिंदी में काम (What it does) | Status |
|---|---|---|---|---|
| 0 | **Companion Top Bar (`FlowLoLo` Badge + `KB Settings` Button)** | `FlowLoLoHomeActivity.kt:129-198` | हर स्क्रीन के ऊपर **KB Settings** बटन जिससे एक टैप में पूरी System Keyboard Settings खुलती हैं | **CODE FIXED (Launch tested in Robolectric; NOT TESTED on phone)** |
| 1 | Top Hero Card (`FlowLoLo` + `Paper Studio` + `Voice & Packs` buttons) | `FlowLoLoHomeTab.kt:112-172` | Paper Studio और Offline Voice Packs तुरंत खोलने के लिए 2 शॉर्टकट | **OK** |
| 2 | `Quick Phone Setup` Checklist (Auto-collapses into `Setup Complete · FlowLoLo Active · Manage` when done) | `FlowLoLoHomeTab.kt:174-266` | 3 ज़रूरी Setup step पूरे होते ही अपने आप छोटा banner बन जाता है | **CODE FIXED (NOT TESTED on phone)** |
| 3 | `Try Voice & Typing Here` Box + `Clear` Button | `FlowLoLoHomeTab.kt:270-300` | ऐप के अंदर ही कीबोर्ड और माइक test करने का बॉक्स | **NOT TESTED** |
| 4 | `Your Voice Activity` Stats + Shortcuts | `FlowLoLoHomeTab.kt` | डिक्टेशन आँकड़े और शॉर्टकट | **OK (Live check needed)** |
| 5 | `Creator & Brand Templates Mode (Optional)` Switch + `Browse` | `FlowLoLoHomeTab.kt` | वैकल्पिक Creator/Outreach 10 voice templates चालू/बंद (default neutral) | **OK (Opt-in)** |
| 6 | `Recent On-Device Dictations` Card | `FlowLoLoHomeTab.kt` | हाल की voice डिक्टेशन कॉपी/डिलीट करने के लिए | **NOT TESTED** |
| 7 | `Keyboard Design & Visual Showcase` Preview Card | `FlowLoLoHomeTab.kt` | कीबोर्ड लेआउट प्रीव्यू | **OK** |

*(Note: `FlowLoLoClipboardCard` was removed from Home startup in `c86ab95` and placed inside Settings -> Clipboard Vault.)*

---

## Screen B: Companion App — Voice Tab (`FlowLoLoVoiceTab.kt`, `FlowLoLoV24Ui.kt`)

| # | Control / Element | Code (`file:line`) | आसान हिंदी में काम (What it does) | Status |
|---|---|---|---|---|
| 8 | Voice Status Header Card | `FlowLoLoVoiceTab.kt:89-105` | सक्रिय voice/text/TTS इंजन दिखाता है (`offlineOnly` sync के साथ) | **CODE FIXED (NOT TESTED on phone)** |
| 9 | `I speak` & `Write as` Chips | `FlowLoLoVoiceTab.kt` | बोलने की भाषा (`Auto / Hi·Hing / English`) और लिखने की शैली | **CODE FIXED (NOT TESTED on phone)** |
| 10 | Voice Helpers (`Auto Fix`, `Punctuation`, Speed/Silence sliders, Volume Cap) | `FlowLoLoVoiceTab.kt` | ऑटो ग्रामर सुधार, विराम चिह्न, रुकने का समय और आवाज़ कंट्रोल | **NOT TESTED** |
| 11 | `Offline Speech Packs` + `Offline Read-Aloud Voices (Piper)` | `FlowLoLoVoiceTab.kt:368-415`, `FlowLoLoV24Ui.kt:683-886` | `ETag`/`If-Range`/416 रीसेट, `"Waiting for Wi-Fi connection..."` स्टेटस, SHA-256 जांच और `"Recommended"` बैज | **CODE FIXED (Unit-tested validation; NOT TESTED on phone)** |
| 12 | `Paper & Ink Studio` Launch Card | `FlowLoLoVoiceTab.kt` | शांत डिक्टेशन, सुधार, ट्रांसलेशन और पढ़ने का पैड खोलता है | **CODE FIXED (NOT TESTED on phone)** |
| 13 | `Personal Dictionary` (`Boost Words` + `Heard -> Correct` Map + 48dp buttons) | `FlowLoLoVoiceTab.kt:300-366`, `PersonalVocabularyManager.kt:28-35` | अपने नाम/शब्द जोड़ने के लिए (default में सिर्फ `"FlowLoLo"`, निजी नाम हटाए गए) | **CODE FIXED (Unit-tested defaults; NOT TESTED on phone)** |

---

## Screen C: Companion App — Settings Tab (`FlowLoLoSettingsTab.kt`) + System Keyboard Settings (`SettingsActivity`)

| # | Control / Element | Code (`file:line`) | आसान हिंदी में काम (What it does) | Status |
|---|---|---|---|---|
| 14 | **Keyboard Preferences Card (`All Keyboard Settings` + `Clipboard` Vault)** | `FlowLoLoSettingsTab.kt:112-162` | सिस्टम `SettingsActivity` (Languages, Layouts, Gestures, Theme) और पूरा Clipboard Vault सीधे Settings में | **CODE FIXED (NOT TESTED on phone)** |
| 15 | `AI Models & Presets` Refresh Card | `FlowLoLoSettingsTab.kt:164-212` | Groq/OpenRouter/Gemini के ताज़ा मॉडल लाना (`x-goog-api-key` हेडर से सुरक्षित) | **CODE FIXED (NOT TESTED on phone)** |
| 16 | Card `1 · Voice Input`, Card `2 · Text AI`, Card `3 · Read Aloud` | `FlowLoLoSettingsTab.kt` | मुख्य Voice, AI Cleanup/Translate और Female/Male TTS चुनना | **CODE FIXED (NOT TESTED on phone)** |
| 17 | Card `4 · API Keys & Custom Servers` | `FlowLoLoSettingsTab.kt` | Encrypted Keystore में API keys और स्थानीय loopback Ollama (`network_security_config.xml`) | **CODE FIXED (NOT TESTED on phone)** |
| 18 | Card `5 · Keyboard Style, Size & Layouts` | `FlowLoLoSettingsTab.kt:385-443` | `Compact 240 / Normal 270 / Tall 320 dp` सभी 4 orientation पर लागू, Theme व Keyboard Settings | **CODE FIXED (NOT TESTED on phone)** |
| 19 | Card `6 · Privacy, Offline & Safety` + Read-Only Privacy Policy | `FlowLoLoSettingsTab.kt:600-705` | Offline-Only, पासवर्ड लॉक, इतिहास बंद करना और Read-Only प्राइवेसी पॉलिसी | **CODE FIXED (NOT TESTED on phone)** |

---

## Screen D: Companion App — Help Tab & Paper & Ink Studio (`FlowLoLoHelpAndStudioTab.kt`)

| # | Control / Element | Code (`file:line`) | आसान हिंदी में काम (What it does) | Status |
|---|---|---|---|---|
| 20 | `Cross-App Diagnostics` + `Share Latest Crash Report` Button | `FlowLoLoHelpAndStudioTab.kt:95-115` | अनुमति/इंजन स्टेटस और ज़रूरत पर नवीनतम क्रैश लॉग शेयर करना | **CODE FIXED (Crash reader unit-tested; NOT TESTED on phone)** |
| 21 | `User Manual`, `Offline RAM Guide`, `WhatsApp Community`, `Templates` | `FlowLoLoHelpAndStudioTab.kt` | साफ़ गाइड और केवल सार्वजनिक WhatsApp कम्युनिटी लिंक (निजी फ़ोन/ईमेल नहीं) | **OK (Static audit verified)** |
| 22 | **`Paper & Ink Studio` Modal** (`Close`, `Mic`, Tone chips, Speak-In chips, Live waveform/timer, `Polish`, `Translate`, `Read`, `Copy`) | `FlowLoLoHelpAndStudioTab.kt:233-418` | In-app माइक लॉक बायपास (`setStudioSessionActive(true)`), हिंदी/Hinglish स्ट्रीमिंग Read Aloud, ऑफ़लाइन fallback | **CODE FIXED (NOT TESTED on phone)** |

---

## Screen E: In-App Keyboard Views (`FlowLoLoImeOverlay.kt`, `FlowLoLoV24Ui.kt`, `KeyboardSwitcher.kt`, `EmojiPalettesView.java`)

| # | Control / Element | Code (`file:line`) | आसान हिंदी में काम (What it does) | Status |
|---|---|---|---|---|
| 23 | Keyboard Top Action Bar (`Auto / Tone`, `Fix`, `Tran`, **Center Violet Mic**, `Read`, `Draw/Clip`, `Search`, `Quick`) | `FlowLoLoImeOverlay.kt`, `FlowLoLoConfig.kt` | मुख्य टूलबार; Center Mic दबाते ही सीधे पूरा Voice View खुलता है | **CODE FIXED (NOT TESTED on phone)** |
| 24 | **Full Interactive `VoiceOnlyDock` Screen** | `FlowLoLoImeOverlay.kt` | QWERTY की जगह Voice इंटरफ़ेस: Tone (`Exact/Natural/Casual/Formal`), `Speak`, `Write`, Waveform, Timer, `Cancel`, `Done ✓`, `Keys`, `⌫`, `Space`, `Clip`, `↵` — तब तक चालू रहता है जब तक आप न रोकें; बीच में बंद होने पर Draft Card सुरक्षित रहता है | **CODE FIXED (NOT TESTED on phone)** |
| 25 | Draft Recovery & Review Card (`Keep` / `Replace` / `Undo` / `Dismiss`) | `FlowLoLoImeOverlay.kt` | फोकस हटने या AI सुधार के बाद टेक्स्ट को सुरक्षित रखता है | **CODE FIXED (NOT TESTED on phone)** |
| 26 | Suggestion Strip + Single Clean `CLIPBOARD` Pin | `SuggestionStripView.kt`, `ToolbarUtils.kt` | ऊपर शब्द सुझाव (बिना Cut/Paste भीड़ के), `COPY`/`CUT`/`PASTE` context fallback के साथ | **CODE FIXED (Unit-tested defaults; NOT TESTED on phone)** |
| 27 | Unified Emoji / Kaomoji / Hinglish Search / Web Search & `Ask AI` | `FlowLoLoImeOverlay.kt`, `FlowLoLoV24Ui.kt`, `KeyboardSwitcher.kt` | Emoji सर्च पर अपने आप QWERTY खुलता है, Kaomoji `FlowRow` में साफ दिखता है, Hinglish इमोजी खोज व `Ask AI` fallback चलता है | **CODE FIXED (Search routing unit-tested; NOT TESTED on phone)** |
| 28 | Main QWERTY Keys & Safe Clipboard Panel | `PointerTracker.java`, `ClipboardDao.kt`, `ClipboardAdapter.kt`, `ClipboardHistoryManager.kt` | Touch rollover crash fix, incognito/password/sensitive clip रोकथाम और safe delete/clear | **CODE FIXED (DAO unit-tested; NOT TESTED on phone)** |
