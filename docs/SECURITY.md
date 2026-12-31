# FlowLoLo Security Architecture (OWASP MASVS v2)

Last updated: December 31, 2026

## 1. Data Storage & Credential Protection (`MASVS-STORAGE`)
- **API Keys (`SecurePrefs.kt`)**: User-supplied API keys (Groq, Gemini, OpenRouter) are stored using AndroidX Security `EncryptedSharedPreferences` backed by the Android Keystore master key (`MasterKey.Builder`), never in plain XML preferences, logs, or source code.
- **No Cloud Backup (`AndroidManifest.xml`)**: `android:allowBackup="false"` prevents Android Auto Backup / ADB backup extraction of private prefs, voice run history, personal vocabulary mappings, or downloaded model state.
- **Clipboard Sensitivity & Incognito (`ClipboardHistoryManager.kt`)**:
  - Clips copied while the keyboard is in incognito mode or active inside `TYPE_TEXT_VARIATION_PASSWORD` / `IME_FLAG_NO_PERSONALIZED_LEARNING` / sensitive editors are never written to `ClipboardDao`.
  - Android 13+ (`API 33+`) `ClipDescription.EXTRA_IS_SENSITIVE` (`ClipboardManagerCompat.getClipSensitivity`) items are automatically excluded from persistent clipboard history.
- **Audio Lifetimes (`AudioCaptureController.kt`)**: Recorded PCM/WAV clips and incremental streaming tail chunks live strictly inside app-private `cacheDir` and are cleaned up on cancel, reset, or completion.

## 2. Cryptographic & Model Integrity (`MASVS-CRYPTO`)
- **Digest Verification (`ModelDownloadWorker.kt`, `ModelCatalog.kt`)**:
  - Completed offline model packs compute SHA-256 digests recorded in `.flowlolo_verified` and enforce `expectedSha256` whenever pinned in `ModelCatalog`.
  - Corrupted downloads, truncated archives, HTML/JSON CDN error payloads (`ModelCatalog.looksLikeHtmlError`), and mismatched `ETag` partial chunks are automatically wiped before retrying from byte `0`.
- **Tar Archive Slip Protection (`ModelDownloadWorker.extractTarBz2Safely`)**: Archive extraction rejects path traversal (`../`) and symlink escape entries outside the isolated staging directory.

## 3. Network Security & API Key Hygiene (`MASVS-NETWORK`)
- **TLS Everywhere (`res/xml/network_security_config.xml`)**:
  - `<base-config cleartextTrafficPermitted="false" />` blocks external plaintext HTTP traffic platform-wide.
  - Plaintext HTTP is explicitly restricted solely to device/emulator loopback (`127.0.0.1`, `localhost`, `10.0.2.2`) for optional local Ollama/self-hosted inference endpoints.
- **No Query-String API Keys (`GeminiEngines.kt`, `LiveModelRegistry.kt`)**:
  - Gemini REST (`LiveModelRegistry`) and Gemini Live WebSocket (`GeminiLiveController`) pass credentials via the `x-goog-api-key` HTTP header rather than `?key=` URL parameters, preventing key leakage in intermediate URL logs or stack traces.
- **User Agent & Certificate Trust**: Network requests rely on standard Android system CA trust via `SharedHttpClients`.

## 4. Platform, IME & Input Boundaries (`MASVS-PLATFORM`)
- **IME Input Boundaries (`EditorClassifier.kt`, `InputAttributes.java`)**:
  - Inline Voice/AI learning and prediction shortcuts automatically disable themselves on `TYPE_CLASS_NUMBER`, `TYPE_CLASS_PHONE`, password fields, and `EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING` targets.
  - Personal vocabulary learning (`PersonalVocabularyManager.kt`) never captures tokens inside restricted/password/no-learn editors.
- **Component Exposure (`AndroidManifest.xml`)**:
  - Companion `FlowLoLoHomeActivity` acts as standard launcher activity; permission and crash/share helpers avoid exposing private data via unguarded implicit broadcasts or unvetted deep links.
  - Voice microphone capture inside IME requires explicit runtime `RECORD_AUDIO` permission granted by the user and surfaces a visible recording UI + foreground service indicator on Android 14+.

## 5. Code Quality & Native Packaging (`MASVS-CODE`)
- **16KB Page Alignment & Native Security (`app/build.gradle.kts`)**:
  - `packaging.jniLibs.useLegacyPackaging = false` stores prebuilt JNI libraries (Sherpa-ONNX / C++ IME core) uncompressed and page-aligned in release APKs for Android 15/16 compatibility.
  - Release builds apply R8 shrinking/obfuscation (`isMinifyEnabled = true`, `isShrinkResources = true`).
- **Crash & Race Hardening**: Eliminated unsafe `!!` non-null assertions across IME UI, clipboard DAO, dictionary lookup, Gemini WebSocket streaming, and model downloader paths; replaced leaked `GlobalScope` coroutines with view/service-lifecycle-bound scopes and synchronized accessors.
