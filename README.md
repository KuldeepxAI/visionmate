<div align="center">

[![VisionMate Beta 6 for Android. Your offline visual companion. Visi answers two questions about the same photo.](docs/launch/preview.png)](https://kuldeepxai.github.io/visionmate/)

**[Download Beta 6 APK · 86.8 MB](https://github.com/KuldeepxAI/visionmate/releases/download/v1.0.0-beta6/VisionMate-v1.0.0-beta6-arm64-v8a-debug.apk)** · [Listen to the demo](https://kuldeepxai.github.io/visionmate/#demo) · [Release notes](RELEASE_NOTES_v1.0.0-beta6.md)

[![Beta 6](https://img.shields.io/badge/Beta-6-29B6F6?style=flat-square)](https://github.com/KuldeepxAI/visionmate/releases/tag/v1.0.0-beta6)
[![Android 8 or later](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square)](#quick-start-for-users-no-coding-needed)
[![64-bit ARM](https://img.shields.io/badge/ABI-arm64--v8a-314866?style=flat-square)](#phone-compatibility--crash-protection)
[![Apache 2.0 license](https://img.shields.io/badge/License-Apache_2.0-F5A623?style=flat-square)](LICENSE)

</div>

# VisionMate Beta 6

Ask where the tea is. Then ask **“And the other one?”** Visi can follow the conversation about the same photo, even when you leave out the name of the second item.

VisionMate is a free, open-source Android app for blind and low-vision people. Read printed text offline, or install the optional vision pack to ask about a scene. Speak or type in English or Hindi, with support for common Hinglish requests. No account or subscription.

> **Testing only.** Beta 6 is debug-signed and debuggable. Visi uses still photos and can make mistakes. Verify important details independently. Never rely on it alone for navigation, traffic or medication decisions.

[Installation](#quick-start-for-users-no-coding-needed) · [Voice commands](#talk-to-visi-hands-free) · [Compatibility](#phone-compatibility--crash-protection) · [Build from source](#build-from-source-for-developers) · [Report a device issue](https://github.com/KuldeepxAI/visionmate/issues/new?template=device_report.yml)

## What’s new in Beta 6

- **Capture without finding a button.** In Settings → Audio and accessibility, turn on **Tap anywhere on the camera image**. Tap the idle viewfinder to use your last capture mode. This is off by default.
- **Follow the conversation.** The redesigned results screen pairs label questions with Visi’s replies, including short follow-ups like “Aur doosra?”
- **Interrupt or type.** The mic and keyboard stay available while Visi answers. Tap the main result or press Volume Up to interrupt. Volume Down adjusts volume.

[Preview the new conversation layout with sample text](docs/launch/beta6-conversation.png) · [Beta 6 testing and limitations](RELEASE_NOTES_v1.0.0-beta6.md)

## One photo, three questions

[Watch the captioned walkthrough](https://kuldeepxai.github.io/visionmate/) · [Audio description](https://kuldeepxai.github.io/visionmate/listen.mp3) · [English transcript](https://kuldeepxai.github.io/visionmate/#demo)

We showed Visi [a test image](docs/launch/labels.jpg) with tea on the left, coffee on the right and one printed price. Here’s what happened on a POCO X4 Pro 5G using automated typed questions. The recording and stills below show Beta 5. The English narration was added separately.

| You | Visi |
| --- | --- |
| Chai kidhar hai? | Left pe tea likha hai. |
| Aur doosra? | Right pe coffee likha hai. |
| Daam? | Ek packet ka price paas se dikhaoge? |

Visi located both labels. When asked about the price, it requested a closer look at one packet. It can still miss a label or associate a price with the wrong item.

| Find the tea | Ask about the other label | Clarify the price |
| :---: | :---: | :---: |
| <img src="docs/launch/tea.jpg" width="220" alt="Visi reports the word tea on the left." /> | <img src="docs/launch/coffee.jpg" width="220" alt="Visi adds that coffee is on the right." /> | <img src="docs/launch/conversation.jpg" width="220" alt="The third answer asks for a closer view of one packet." /> |

## What changed since Beta 1

- **Keep the subject in context.** Ask about the same photo, change the subject with “bottle nahi, laptop” or ask which topics came up. A new photo starts a new visual context.
- **Know when you can lower the phone.** On a longer scene request, Visi can confirm that the picture was captured. Say “skip updates” for a quieter session.
- **Try a shorter question.** “Kis taraf?” and “Aur batao” work in supported contexts. Mixed-language recognition varies by device, and longer answers may remain in English.

[Read the Beta 5 POCO test results and limitations](docs/BETA5_POCO.md) · [View earlier Beta 1 screenshots](docs/media/screenshots)

## Quick Start for Users (No Coding Needed!)

### Step 1. Download and install the app
1. Open the [**Beta 6 prerelease**](https://github.com/KuldeepxAI/visionmate/releases/tag/v1.0.0-beta6) on your Android phone.
2. Under **Assets**, download `VisionMate-v1.0.0-beta6-arm64-v8a-debug.apk`. Check its SHA-256 against the [release notes](RELEASE_NOTES_v1.0.0-beta6.md).
3. Tap the downloaded file to install.
   - *Android may ask you to allow **"Install unknown apps"** for your browser or Files app — tap **Allow** once.*
   - Stop if Android reports an unexpected security or signing warning.

### Step 2. First-time setup
1. Open **VisionMate**.
2. Choose **English** or **हिन्दी (Hindi)**, listen to the short safety notice, and tap **I Understand**.
3. Tap **Allow** when asked for **Camera** and **Microphone** permissions.
   - **Read Text** works **immediately offline** with no extra download!

### Step 3. Set up optional scene descriptions
1. Tap the **Settings** gear icon in the top-right corner.
2. Check **Phone Compatibility** — VisionMate automatically checks your phone's RAM, CPU (64-bit ARM), and free storage before offering the download. Available memory can change during use.
3. Tap **Download Offline AI Brain (~578 MB)**.
   - Downloads safely over Wi-Fi with **Pause / Resume** and automatic integrity verification (`SHA-256` + native load test).
   - Once finished, **Describe Scene** and **follow-up questions** work offline, including in airplane mode.
   - *For Hindi users:* While online once, VisionMate also downloads the small (~30 MB) offline English-to-Hindi translator automatically so Hindi AI descriptions work offline too.
   - *No internet / NGO setup?* Copy the two `.gguf` files manually to the phone and use **Settings → Sideload Local .gguf Files**.

---

## How to Use VisionMate (Hands-Free or Buttons)

### Talk to Visi (Hands-Free)
Tap the microphone and wait for the ready cue. Automatic listening is optional. Voice input requires an available on-device recognizer and an installed language on Android 12 or newer. Use the keyboard button labeled **Type a question** if voice is unavailable. Offline speech output needs an installed voice. Mixed-language recognition and pronunciation vary by device.

Say “seedha jawab do” to skip spoken progress updates for this conversation. “Give me updates” restores them when automatic speech and progress cues are enabled.

| What you say (English / Hinglish / Hindi) | What Visi does |
|---|---|
| *"What's in front of me?"* / *"Mere saamne kya hai?"* | Takes a still photo and describes it |
| *"Read this"* / *"Ispe kya likha hai?"* | Snaps a fresh photo and reads printed text aloud (~1 second) |
| *"What color is it?"* / *"Aur batao"* | Ask about the selected item while the photo is available |
| *"Bottle nahi, laptop"* / *"Second one"* | Correct a supported subject or choose from a spoken list |
| *"Kya kya dekha tha?"* | Recap up to four topics discussed on this photo |
| *"Kitne gram hai?"* / *"Daam?"* | Read a printed quantity or price. Show one packet at a time |
| *"What do you see now?"* / *"Look again"* / *"Ab kya dikh raha hai?"* | Takes a fresh camera photo. After an import, return to the camera first |
| *"Torch on"* / *"Torch off"* / *"Torch jalao"* | Turns the flashlight on or off |
| *"Switch to Hindi"* / *"English please"* / *"Hindi mein bolo"* | Switches app & spoken language |
| *"Stop"* / *"Ruko"* / *"Repeat"* / *"Phir se bolo"* | Stops or repeats speech |
| *"Go to sleep"* / *"So jao"* | End the session and clear its visual context |

### Interrupt speech and ask another question
- **Short-press `Volume Up`** while Visi is speaking or thinking (on any screen) → stops immediately and opens the mic for your next question.
- **Tap anywhere on the result card** while speaking → interrupts and listens right away.
- **`Volume Down`** is always left free for adjusting phone/speech volume.

### Quick Access Shortcuts
- **Quick Settings Tile (`Ask Visi`):** Pull down your notification shade → tap **Edit** → add **Ask Visi** to jump straight into listening from any screen.
- **App Shortcut (`Talk to Visi`):** Long-press the VisionMate icon on your home screen.
- **TalkBack Friendly:** When TalkBack is enabled, VisionMate respects TalkBack as the single audio owner (never speaks over TalkBack navigation).

---

## How It Works (Architecture)

Everything runs locally on your phone with zero backend servers:

```mermaid
flowchart LR
    U["Voice / Mic / Volume Up"] --> R["VoiceIntentRouter (EN / HI / Hinglish)"]
    R -->|Fresh Photo| C["CameraX Capture + Quality Gate"]
    R -->|Follow-Up Q&A| K["Current photo context"]
    C -->|Read Text| O["ML Kit Offline OCR (Latin / Devanagari)"]
    C -->|Describe Scene| L["llama.cpp + libmtmd (VisionPsy2-850M)"]
    L --> K
    L -->|Hindi mode| T["ML Kit Offline EN → HI"]
    O --> S["Streaming TTS / TalkBack"]
    L -->|Sentence-by-Sentence| S
    K -->|Sentence-by-Sentence| S
    T --> S
```

### Beta 5 performance on the POCO X4 Pro 5G

In [automated tests](docs/BETA5_POCO.md), the app showed a progress update about 1.5 seconds after importing a photo. A partly warmed retry returned its first result in 6.27 seconds. Three same-photo follow-ups took 0.55–1.64 seconds. A cold engine took 12.05 seconds to generate its first sentence on the newspaper fixture. These timings exclude microphone recognition and audible playback.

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

- **Photos & Text:** Processed **100% on your device**. VisionMate has no backend servers and does not upload your photos or recognized text.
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
- `android/app/src/main/java/com/visionmate/ui/` — High-contrast Jetpack Compose UI with TalkBack support (`CaptureScreen`, `ResultScreen`, `SetupScreen`, `FirstRunSafetyDialog`).

---

## Contributing & Community

Contributions, TalkBack accessibility feedback, Hindi/Hinglish voice phrase suggestions, and device compatibility reports are warmly welcome! See [CONTRIBUTING.md](CONTRIBUTING.md) to get started.

## Roadmap
- [x] Instant offline Read Text (English & Hindi)
- [x] Streaming `VisionPsy2-850M` scene descriptions and same-photo follow-ups
- [x] Voice sessions with still photos and `Volume Up` or tap to interrupt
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
