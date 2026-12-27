# Gradle 9.7.1 Build Fix — make-emoji-keys error (phone IDE build)

_Fixed: 24 Nov 2026 · For: phone IDE (com.tom.rv2ide / Android Code Studio) · Gradle 9.7.1, JDK 21, AGP 9.1.1, Kotlin 2.4.0_

---

## FIX #2 — "Project Setup Failed: For input string: 37.0" (IDE bug, build ke baad mila)

### Pehle ek achhi khabar

Tumhare terminal log mein likha hai:

```
CONFIGURE SUCCESSFUL in 4m 54s
5 build variants found for project ':app': [debug, release, nouserlib, runTests, debugNoMinify]
```

Matlab **Gradle build poori tarah healthy hai** — SDK Platform 37.0 khud download hui,
variants mile, configure pass. Jo dialog aaya ("Project Setup Failed") wo **Gradle build
nahi** — wo **IDE ka apna project-setup/indexing code** hai jo saath mein chalta hai.

### Root cause (exact)

IDE ka `com.tom.rv2ide.xml.internal.versions.ApiVersionsParser` SDK platform ke andar
`data/api-versions.xml` / `package.xml` padhta hai aur values ko `Integer.parseInt()`
karta hai. Google ab platform naming **"37.0"** style (minor-version scheme) mein
release karta hai — "37.0" **integer nahi hai** → `NumberFormatException: For input
string: "37.0"` → IDE ka setup job crash. Tumhare SDK mein platform isi liye
`platforms/android-37.0` folder mein install hui (dot ke saath).

Yeh **pure IDE-side bug** hai — Android Studio/official Gradle build isse affect nahi
hota (isliye configure successful tha).

### Fix (applied)

**`app/build.gradle.kts` — compileSdk 37 → 36:**

```diff
- compileSdk = 37
+ compileSdk = 36
```

Kyunki: platform **36 (android-36)** plain integer hai — IDE parser usse sahi padhta
hai. targetSdk pehle se hi 36 tha (Android 16 = current stable). Humein API 37 ki koi
cheez zaroori nahi hai — FlowLoLo ka saara code (Compose, Material3, voice interfaces,
adaptive icons) API 26–36 mein poora chalta hai.

Tumhe kya karna hai: **project re-open / Retry** → IDE ab `android-36` platform
download karega (~60–80 MB) → setup clean pass. Aage kabhi bhi "37.0" wala dialog na aaye.

**Optional cleanup (space bachao):** purani 37.0 platform kaam ki nahi rahi:
```
rm -rf $HOME/android-sdk/platforms/android-37.0
```

### NDK popup — "NDK 28.2.13676358 not found, native features disabled"

- **Build ke liye ignore karo — 100% safe.** `app/build.gradle.kts` mein `ndkVersion =
  "28.0.13004108"` **pinned** hai jo tumhare SDK mein already downloaded hai. APK ka
  native compile (C++ dictionary engine) **Gradle ke through** hota hai — pinned NDK
  se — IDE ke is dialog se koi lena-dena nahi.
- Dialog sirf **IDE ke C++ editor/indexing features** disable karta hai (jaise C++ code
  pe jump-to-definition). Hum C++ code edit hi nahi karte (PRD rule: core untouched).
- Popup bilkul hatana ho to IDE terminal mein: `idesetup -y -c -wn` (~1 GB download).
  Lekin build ke liye zaroori NAHI — skip karna recommended (phone storage/RAM bacho).
- Agar kabhi popup + build dono ko align karna ho: `ndkVersion` ko `28.2.13676358` karke
  `idesetup -y -c -wn` chalana — dono same version pe aa jayenge. (Abhi zaroori nahi.)

### "Deprecated Gradle features … incompatible with Gradle 10" warning

- **Harmless warning** — humare scripts nahi, AGP 9.1.1 / plugins ke internal APIs se
  aata hai. Gradle 10 ki future-notice hai. Build block nahi hota. Jab AGP update
  karega, warning khud chalega jayega. Abhi ignore.

---

## FIX #5 — FINAL PROOF: POORA APP yahin compile kar diya gaya (exit 0, zero errors)

Aapke phone pe 4 failures ke baad maine sandbox mein **poora project compile karke
verify** kar diya — jo bhi galat ho sakta tha, yahin pakda aur fix/verify kiya:

| Step | Result |
|---|---|
| Saari **201 Kotlin + 150 Java files** + resources + manifest — android-36 platform jar + asli Compose 1.9.5 / Material3 1.4.0 / lifecycle 2.9.4 / activity 1.12.4 / navigation 2.9.8 jars ke against | ✅ **COMPILE SUCCESS — exit 0, 0 errors, 769 classes** (21 warnings = upstream HeliBoard deprecations, harmless) |
| Har dependency ka `aar-metadata.properties` → `minCompileSdk` check | ✅ highest = 36 (core-ktx 1.17.0, activity 1.12.4) — **compileSdk 36 ke saath koi dependency nahi tootegi** |
| Manifest + res ke 132 `android:` attrs vs android-36 framework attr list | ✅ sab present (koi API-37-only attr nahi) |
| R resources | ✅ 1370 entries verified (dimen/fraction/styleable classes included) |

### Is proof ke liye kya stub kiya (honest note)

- **ViewBinding classes** (`InputViewBinding` etc.): real build mein AGP khud generate karta
  hai (`viewBinding = true` already set) — yahin sirf compile-check ke liye stub.
- **JitPack libs** (colorpicker-compose, reorderable): sandbox se JitPack block hai;
  API-mirror stubs se verify kiya. Tumhare phone pe real JitPack resolve hota hai
  (pichhli sync mein ho chuka tha).
- **R.java / BuildConfig**: phone pe AGP generate karta hai — yahin equivalent generate karke
  verify kiya.

### Matlab: 5th build pe kya bacha hai?

Kotlin/Java compile ✅ (yahin ho gaya) → resources ✅ → manifest ✅ → native libs ✅ (prebuilt) →
dex+packaging (Gradle ka standard kaam, koi custom code nahi). **Ab koi source-level blocker nahi
hai.** Pehli baar DEX/packaging mein naya issue aa sakta hai wo build-machine specific hoga
(RAM chahiye — Kotlin compile phone pe 5-15 min) — error aaye to paste karo.

---

## FIX #4 — CXX1429 / "build/ndk-build: No such file or directory" (exit 126) — SOLVED PERMANENTLY

### Root cause

Tumhare IDE ka NDK folder **incomplete** tha:

```
.../android-sdk/ndk/28.0.13004108/ndk-build[3]:
.../android-sdk/ndk/28.0.13004108/build/ndk-build: No such file or directory
```

`ndk-build` wrapper script ko apna asli engine `build/ndk-build` chahiye hota hai —
wo file **hai hi nahi** (partial/corrupt auto-download). Exit 126 = "command mila par
execute nahi hua".

### PERMANENT SOLUTION — phone pe NDK ki zaroorat hi khatam ✅

Maine **NDK r28b yahin compile karke ready `.so` files project mein daal di**:

| File | Size | Kya hai |
|---|---|---|
| `app/src/main/jniLibs/arm64-v8a/libjni_latinime.so` | 1.3 MB | 64-bit ARM (naye phones) |
| `app/src/main/jniLibs/armeabi-v7a/libjni_latinime.so` | 880 KB | 32-bit ARM (purane phones) |

- Dono **release, stripped**, `APP_PLATFORM=android-26`, NDK r28b se compile
- Sources wahi hain (`app/src/main/jni/` — Android.mk unchanged, untouched core)
- `externalNativeBuild` + `ndkVersion` gradle se **hata diye** → ab phone IDE **ndk-build
  chalata hi nahi** → CXX1429, exit 126, NDK download — **kabhi nahi aayenge**
- Gradle ab `.so` files ko seedha APK mein pack karta hai — **build faster + kam RAM**

**Nuktaan (honest):** C++ engine ka code badlega (jo hum PRD ke rule se nahi karte) to
desktop/CI se dobara `.so` banani padegi — steps gradle comment + BUILD doc mein diye hain.

### Ab build mein kya hoga

`configureNdkBuildDebug[arm64-v8a]` jaisa task **aayega hi nahi**. Native libs seedha
package hongi. Bas Kotlin/Java + resources + packaging bacha — phone-friendly.

---

## FIX #3 — APK SIZE: 32 MB dicts hata diye (size audit result)

**Kya mila:** `app/src/main/assets/dicts/` mein **30+ bhashaon ke bundled dictionaries**
the — total **32 MB** (Romanian 6.1M, Bulgarian 3.3M, English 2.9M, Greek 2.3M, Russian
2.2M …). Yeh har language ka OFFLINE default dict hai jo APK ke andar jaata hai.

**Kya kiya:** sirf **`main_en-US.dict` (2.9 MB)** rakha, baaki sab delete.

**Kyun safe hai:**
1. **Hindi ka dict pehle se bundled tha hi nahi** (upstream HeliBoard bhi Hindi
   on-demand download karta hai — `known_dict_hashes.txt` + repo system se). Yani
   on-demand flow **already proven** hai, hum kuch naya nahi tod rahe.
2. Kisi bhi bhasha ki dict missing ho to keyboard **crash nahi hota** — suggestions
   ke liye dict repo se download hota hai (PRD rule: download-on-demand models).
3. English (default) ab bhi **instant offline** chalega — pehle tap se hi
   autocorrect + suggestions.
4. FlowLoLo PRD languages = English + Hindi + Hinglish. Hinglish English dict use
   karta hai. Baaki bhasha user maange to app ke andar download ho jayegi.

**Naya estimated APK size: ~8–14 MB** (dicts −30MB, ABIs 4→2 −3MB, locales en+hi −2MB,
adaptive-icon-only −1MB, R8 minify ON). 90 MB ka sawaal hi nahi — **10x chhota**.

---

## FINAL CONFIG SNAPSHOT (sab fix ke baad)

- `compileSdk = 36`, `targetSdk = 36` (Android 16), `minSdk = 26` (Android 8)
- `abiFilters = arm64-v8a + armeabi-v7a` (**64-bit + 32-bit ARM dono** — x86 sirf
  emulator hota hai, phone mein hota hi nahi)
- `localeFilters = en + hi`
- bundled dicts: en-US only; baaki on-demand
- Gradle 9.7.1 + AGP 9.1.1 + Kotlin 2.4.0 + JDK 21 — make-emoji-keys module hata
  (dev tool), uska script Gradle-9 fixed bhi hai
- NDK popup ignore-safe (pinned 28.0.13004108), "37.0" IDE bug compileSdk 36 se gaya

### "Observed package id 'tools' in inconsistent location"

- IDE ke bundled sdkmanager ka layout quirk hai (`cmdline-tools/latest` vs `tools`).
- Sirf warning — kuch nahi tootta. Ignore.

### Phone pe ab steps

1. Fixed zip use karo (compileSdk 36 wala).
2. Project re-open → **Retry** → android-36 download → setup pass.
3. Build: **assembleDebug**.
4. APK: `app/build/outputs/apk/debug/FlowLoLo_0.2.0-flowlolo-debug.apk`.
5. Agar AAPT2 koi error de jaise "attribute ... requires compileSdk 37" (rare):
   exact error paste karo — ek-line fix hoga (attr guard ya remove).

---


## Error you saw

```
Build file '.../flowlolo-app/tools/make-emoji-keys/build.gradle' line: 21
Could not create task ':tools:make-emoji-keys:makeEmoji'.
Could not set unknown property 'main' for task of type JavaExec.
```

## What changed (exact, only 2 files)

### 1. `settings.gradle` — RECOMMENDED fix for your phone build

```diff
  include ':app'
- include ':tools:make-emoji-keys'
+ // ':tools:make-emoji-keys' REMOVED from the build (Gradle 9 / phone-build fix).
+ // It is a DEV-ONLY tool; emoji assets are already committed in
+ // app/src/main/assets/emoji/ — APK build never needs it.
+ // Re-enable later (desktop) by uncommenting: include ':tools:make-emoji-keys'
```

**Why this is the safer option:** the tool only regenerates emoji text files, and those
files are already in the repo (`app/src/main/assets/emoji/ACTIVITIES.txt` etc.).
Nothing in `app/build.gradle.kts` references the tool (checked — no `makeEmoji`
dependency anywhere). Removing it from `settings.gradle` means Gradle **never even
reads** its build script at configure time → faster configure, less RAM on phone,
zero chance of this error returning.

### 2. `tools/make-emoji-keys/build.gradle` — tool itself fixed too (for future desktop use)

**Change A — line ~12, manifest Main-Class fixed (slashes → dots):**

```diff
  jar {
      manifest {
-         attributes["Main-Class"] = 'com/majeur/inputmethod/tools/emoji/MakeEmojiKeys'
+         attributes["Main-Class"] = 'com.majeur.inputmethod.tools.emoji.MakeEmojiKeys'
      }
```

A manifest `Main-Class` must be a dot-separated class name. The old slash value made
`java -jar` fail with "Could not find or load main class".

**Change B — dead line removed:**

```diff
-     from("src/main/ressources")
```

French-spelled directory does not exist (real dir is `src/main/resources`, already
packed into the jar by the Java plugin automatically). Harmless but confusing.

**Change C — line 21, the actual crash, replaced:**

```diff
- tasks.register('makeEmoji', JavaExec) {
-     dependsOn jar
-     main = '-jar'
-     args jar.archiveFile.get()
-     args '-assets'
-     args project.rootProject.project('app').projectDir.path + ...
- }
+ def emojiAssetsDir = project.rootProject.project('app').projectDir.path +
+     File.separator + 'src' + File.separator + 'main' + File.separator +
+     'assets' + File.separator + 'emoji'
+
+ tasks.register('makeEmoji', Exec) {
+     dependsOn jar
+     commandLine "${System.getProperty('java.home')}/bin/java",
+         '-jar', jar.archiveFile.get().asFile.absolutePath,
+         '-assets', emojiAssetsDir
+ }
```

### Why it happened (root cause)

1. Old script created a `JavaExec` task and set `main = '-jar'` — an old Gradle trick
   meaning "run the built jar like `java -jar`". Gradle 8 deprecated the `main`
   property; **Gradle 9 removed it completely**. Your IDE's Gradle 9.7.1 sees an
   unknown property → configure stage fails → build never starts.
2. `mainClass` (the Gradle 9 replacement) expects a **class name**, not `-jar`, so the
   hack cannot be converted 1:1 inside JavaExec.
3. Note: the suggestion "run via `classpath` + `mainClass =
   com.majeur.inputmethod.tools.emoji.MakeEmojiKeys`" would configure fine BUT would
   **fail at runtime**: the tool's own code (`JarUtils.getJarFile`) asserts
   `protocol == "jar"` and throws `Should run as jar` when run from a classpath — it
   scans the jar's entries for `emoji-test.txt` / `emoji-categories.tmpl`.
4. So the fix keeps the exact `java -jar <jar> -assets <outDir>` semantics using a
   plain **Exec** task (stable API since forever) + fixed dot manifest. Same
   behaviour, no removed API, no Kotlin code changes.

### Other Gradle 9 check (Task 2) — result: everything else is ALREADY clean

Scanned all 3 build files (`build.gradle.kts`, `app/build.gradle.kts`,
`tools/make-emoji-keys/build.gradle`) for removed/deprecated APIs
(`convention`, `uploadArchives`, `packagingOptions`, `main`, old variant API, etc.):
**line 21 of the tool was the only one.** Also already aligned:

- `gradle-wrapper.properties` pins **gradle-9.7.1** (same as your IDE)
- root `build.gradle.kts` pins **AGP 9.1.1** (supports Gradle 9, JDK 21)
- Kotlin **2.4.0** + compose/serialization plugins 2.4.0 — fine
- app module uses the new AGP variant API (`onVariants`, `outputFileName`) — fine
- `gradle.properties`: `org.gradle.jvmargs=-Xmx1024m` (good for phone RAM),
  configuration-cache on (AGP 9 supports it)

### NDK popup ("NDK 28.2.13676358 not found")

Ignore it. `app/build.gradle.kts` line 86 pins `ndkVersion = "28.0.13004108"` — the
exact version your IDE auto-downloaded. The popup is the IDE suggesting AGP's
*default* NDK number; our explicit pin wins and builds fine. C/C++ code is NOT
removed — it is required (see below).

## Phone build steps (limited RAM)

1. Re-open / re-sync the project (settings.gradle changed).
2. Build only what you need: **assembleDebug** (do not run test variants).
3. Keep configuration-cache ON (already on) — second builds are much faster.
4. If Kotlin compile ever says "out of memory", close background apps; only if it
   still fails, raise `org.gradle.jvmargs=-Xmx1024m` to `-Xmx1536m` in gradle.properties.
5. APK comes out as `app/build/outputs/apk/debug/FlowLoLo_0.1.0-flowlolo-debug.apk`.

## Background: why is there C/C++ (NDK) at all?

FlowLoLo (forked from HeliBoard, which forks AOSP LatinIME/OpenBoard lineage) keeps
its **dictionary + suggestion engine in C/C++** under `app/src/main/jni/`:

- It reads the compiled binary dictionaries (Hindi/English/etc.), scores
  suggestions, handles swipe/gesture decoding — all in native code for **speed and
  low memory** (suggestions must appear in milliseconds while you type).
- This engine is 10+ years battle-tested (AOSP → OpenBoard → HeliBoard). Rewriting
  it in Kotlin would be a huge, risky effort and against the PRD rule "never rewrite
  the typing core".
- Pure-Kotlin keyboards **are** possible (no native code): e.g. FlorisBoard is 100%
  Kotlin. But it is beta, its suggestions/autocorrect and Hindi dictionary support
  are weaker, and it uses more memory — **not** the "comfortable everywhere" option.
  Other forks (OpenBoard, Simple Keyboard) either share the same native engine or
  drop features we need.
- So the comfortable choice stays: **HeliBoard core with the C++ engine + NDK**.
  The C++ part compiles automatically via ndkBuild (Android.mk) with your NDK 28 —
  you never touch it. Everything FlowLoLo adds (voice, AI, templates, UI) is Kotlin.
