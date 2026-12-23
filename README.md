# VisionMate (v1.0.0-beta1)

**A free, open-source, privacy-first offline AI visual assistant for blind and low-vision Android users — in English and Hindi.**

VisionMate lets you simply **open the app and speak** (*"What's in front of me?"*, *"Mere saamne kya hai?"*, *"Read this"*, *"Ispe kya likha hai?"*). It reads printed text instantly offline, describes your surroundings in natural spoken sentences using an on-device AI model (`VisionPsy2-850M`), and answers follow-up questions on the same photo in ~2.5 seconds — with **no account, no subscription, no ads, and zero photos uploaded to any cloud server**.

> **Beta Notice (`v1.0.0-beta1`):** Currently tested end-to-end on a **POCO X4 Pro 5G** (Snapdragon 695, 8 GB RAM, Android 13). Feedback from other Android devices (especially 4–6 GB RAM and Android 14/15 phones) is warmly welcome in [Issues](https://github.com/Kuldeepxai/visionmate/issues)!

---

## Quick Start for Users (No Coding Needed!)

### Step 1: Download & Install the App
1. Open the [**Releases**](https://github.com/Kuldeepxai/visionmate/releases) page on your Android phone.
2. Download the latest `VisionMate-v1.0.0-beta1-arm64-v8a.apk` file (about **84 MB**).
3. Tap the downloaded file to install.
   - *Android may ask you to allow **"Install unknown apps"** for your browser or Files app — tap **Allow** once.*
   - *(Note: If Play Protect asks, tap **More details → Install anyway** — this beta APK is self-signed directly from this open-source repo.)*

### Step 2: First-Time Setup (Takes ~30 Seconds)
1. Open **VisionMate**.
2. Choose **English** or **हिन्दी (Hindi)**, listen to the short safety notice, and tap **I Understand**.
3. Tap **Allow** when asked for **Camera** and **Microphone** permissions.
   - **Read Text** works **immediately offline** with no extra download!

### Step 3: Enable Natural AI Scene Descriptions (One-Time Wi-Fi Download)
1. Tap the **Settings** gear icon in the top-right corner.
2. Look at the **Phone Compatibility** box — VisionMate automatically checks your phone's RAM, CPU (64-bit ARM), and free storage before allowing the download so it won't crash smaller phones!
3. Tap **Download Offline AI Brain (~578 MB)**.
   - Downloads safely over Wi-Fi with **Pause / Resume** and automatic integrity verification (`SHA-256` + native load test).
   - Once finished, **Describe Scene** and **follow-up questions** work **100% offline forever** (even in Airplane Mode)!
   - *For Hindi users:* While online once, VisionMate also downloads the small (~30 MB) offline English-to-Hindi translator automatically so Hindi AI descriptions work offline too.
   - *No internet / NGO setup?* Copy the two `.gguf` files manually to the phone and use **Settings → Sideload Local .gguf Files**.

---

## How to Use VisionMate (Hands-Free or Buttons)

### Talk to Visi (Hands-Free)
When you open VisionMate, it gently chimes and automatically says/shows **"Listening… ask Visi anything"**:

| What you say (English / Hinglish / Hindi) | What Visi does |
|---|---|
| *"What's in front of me?"* / *"Mere saamne kya hai?"* | Snaps a fresh photo and speaks a natural description live |
| *"Read this"* / *"Ispe kya likha hai?"* | Snaps a fresh photo and reads printed text aloud (~1 second) |
| *"What color is it?"* / *"Any hazards?"* / *"More detail"* | Answers quickly (**~2.5 s**) on the current photo without retaking |
| *"What do you see now?"* / *"Look again"* / *"Ab kya dikh raha hai?"* | Switches back to camera and takes a **brand-new** photo |
| *"Torch on"* / *"Torch off"* / *"Torch jalao"* | Turns the flashlight on or off |
| *"Switch to Hindi"* / *"English please"* / *"Hindi mein bolo"* | Switches app & spoken language |
| *"Stop"* / *"Ruko"* / *"Repeat"* / *"Phir se bolo"* | Stops or repeats speech |
| *"Go to sleep"* / *"So jao"* | Pauses listening until you tap again |

### Interrupt & Talk Anytime (Like a Real Conversation)
- **Short-press `Volume Up`** while Visi is speaking or thinking (on any screen) → stops immediately and opens the mic for your next question.
- **Tap anywhere on the result card** while speaking → interrupts and listens right away.
- **`Volume Down`** is always left free for adjusting phone/speech volume.

### Quick Access Shortcuts
- **Quick Settings Tile (`Ask Visi`):** Pull down your notification shade → tap **Edit** → add **Ask Visi** to jump straight into listening from any screen.
- **App Shortcut (`Talk to Visi`):** Long-press the VisionMate icon on your home screen.
- **TalkBack Friendly:** When TalkBack is enabled, VisionMate respects TalkBack as the single audio owner (never speaks over TalkBack navigation).

---

## Phone Compatibility & Crash Protection

VisionMate checks your phone automatically in **Settings** before downloading or loading the offline AI model:

| Device Profile | Read Text (Offline OCR) | AI Scene Brain (`VisionPsy2-850M`) |
|---|---|---|
| **6 GB+ RAM, 64-bit ARM (`arm64-v8a`), ≥ 0.9 GB free** | Instant (~1 s) | **Recommended** (~1.4 GB peak RAM) |
| **4–6 GB RAM, 64-bit ARM (`arm64-v8a`), ≥ 0.9 GB free** | Instant (~1 s) | Works — close heavy background apps first |
| **< 4 GB RAM or 32-bit ARM (`armeabi-v7a`)** | Instant (~1 s) on 64-bit | **Automatically disabled** to prevent crashes |

- **Built-in Safeguards:**
  - `StatFs` free-storage check before downloads and sideloads.
  - Runtime `ActivityManager.MemoryInfo` free-RAM check before loading native weights (gracefully falls back instead of crashing if memory is low).
  - Automatic `SHA-256` checksum + GGUF header + native smoke test before swapping any downloaded model pack.
  - Runtime CPU feature selection (`arm64-v8a` variants from ARMv8.0 to ARMv9.2) to avoid illegal-instruction crashes on older 64-bit chips.
  - Automatic engine unload after 2 minutes idle or when the app is hidden (`TRIM_MEMORY_UI_HIDDEN`).

---

## Privacy & Safety Disclaimer

> **Safety Notice:** VisionMate describes **single photos** as an assistive aid only. **Do not rely on it alone for walking safety, crossing traffic, identifying medications/dosages, or critical safety decisions.** Always verify important information carefully.

- **Photos & Text:** Processed **100% on your device**. VisionMate has no backend servers and never uploads or stores your photos or recognized text.
- **Bundled Google ML Kit SDKs:** Used strictly on-device for OCR, basic scene fallback, and offline English-to-Hindi translation. Per Google ML Kit terms, ML Kit SDKs may collect standard diagnostic/performance metrics.
- **Offline AI Model (`VisionPsy2-850M`):** Optional Apache 2.0 open-weight model downloaded directly from Hugging Face (`qvac/VisionPsy2-850M-GGUF`) only when you choose to install it.

---

## Build from Source (For Developers)

### Prerequisites
- Android Studio / JDK 17
- Android SDK 35, Build-Tools `35.0.0`, NDK `26.1.10909125`, CMake `3.22.1`
- Gradle `8.10.2` (or use `setup_android_env.ps1` + `build_android.ps1` on Windows)

### Build & Test Commands
```powershell
# Run all JVM unit tests and build debug APK
.\build_android.ps1

# Or directly inside android/
cd android
.\gradlew.bat testDebugUnitTest assembleDebug
```
Output APK: `android/app/build/outputs/apk/debug/app-debug.apk`

### Project Structure
- `android/app/src/main/cpp/` — CMake + JNI wrapper (`llama_jni.cpp`) over `llama.cpp`, `libmtmd`, KleidiAI, and dynamic `arm64-v8a` CPU backend variants (16 KB ELF aligned).
- `android/app/src/main/java/com/visionmate/voice/` — Pluggable `SpeechInputEngine`, EN/HI/Hinglish `VoiceIntentRouter`, and echo-safe `VoiceSessionController`.
- `android/app/src/main/java/com/visionmate/scene/` — `LlamaSceneEngine` (streaming + KV-cached follow-ups), `HindiTranslator`, and natural `OfflineSceneEngine` fallback.
- `android/app/src/main/java/com/visionmate/ocr/` — Language-routed offline ML Kit OCR (`Latin` + `Devanagari`).
- `android/app/src/main/java/com/visionmate/pack/` — Transactional resumable model downloader, `SHA-256` verifier, SAF sideloader, and native smoke test.
- `android/app/src/main/java/com/visionmate/ui/` — High-contrast, WCAG AAA, TalkBack-first Jetpack Compose UI (`CaptureScreen`, `ResultScreen`, `SetupScreen`, `FirstRunSafetyDialog`).

---

## Roadmap
- [x] Instant offline Read Text (English & Hindi)
- [x] Streaming `VisionPsy2-850M` scene descriptions & `~2.5 s` KV-cached follow-ups
- [x] Hands-free **Visi Live** voice loop, fresh-photo detection, & instant `Volume Up`/tap barge-in
- [x] Quick Settings Tile (`Ask Visi`) & App Shortcut (`Talk to Visi`)
- [x] RAM / ABI / storage compatibility guardrails
- [ ] Release keystore signing & R8 shrink/optimization for smaller APK
- [ ] `sherpa-onnx` offline **"Hey Visi"** custom wake word (Phase 2)
- [ ] Optional `sherpa-onnx` Whisper Base (`int8`) offline **Hinglish** voice pack (Phase 3)
- [ ] Optional GPU/NPU acceleration profile (`LiteRT` / `FastVLM`) for supported flagships
- [ ] Expanded multi-device testing (4 GB RAM, Android 14/15, TalkBack walkthroughs)

---

## License

Licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).
Third-party open-source components include [llama.cpp](https://github.com/ggml-org/llama.cpp) (MIT), [VisionPsy2-850M](https://huggingface.co/qvac/VisionPsy2-850M-GGUF) (Apache 2.0), Jetpack Compose / CameraX (Apache 2.0), OkHttp (Apache 2.0), and Google ML Kit (Google Terms).
