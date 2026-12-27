<div align="center">

<img src="docs/media/visionmate-banner.png" alt="VisionMate — Offline AI Visual Assistant for Android" width="100%" />

<br />

[![Release](https://img.shields.io/github/v/release/KuldeepxAI/visionmate?include_prereleases&label=beta&color=29B6F6&style=flat-square)](https://github.com/KuldeepxAI/visionmate/releases)
[![License](https://img.shields.io/badge/License-Apache_2.0-F5A623?style=flat-square)](LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/KuldeepxAI/visionmate/releases)
[![ABI](https://img.shields.io/badge/ABI-arm64--v8a-1E293B?style=flat-square)](#phone-compatibility--crash-protection)
[![On-Device AI](https://img.shields.io/badge/AI-100%25_Offline-0EA5E9?style=flat-square)](#how-it-works-architecture)
[![Languages](https://img.shields.io/badge/Languages-English_%7C_%E0%A4%B9%E0%A4%BF%E0%A4%A8%E0%A5%8D%E0%A4%A6%E0%A5%80-F5A623?style=flat-square)](#talk-to-visi-hands-free)

**A free, open-source, privacy-first offline AI visual assistant for blind and low-vision Android users — in English and Hindi.**

[Published APKs](https://github.com/KuldeepxAI/visionmate/releases) · [Quick Start](#quick-start-for-users-no-coding-needed) · [Voice Commands](#talk-to-visi-hands-free) · [Architecture](#how-it-works-architecture) · [Report Your Device](https://github.com/KuldeepxAI/visionmate/issues/new?template=device_report.yml)

</div>

---

VisionMate reads printed text and answers questions about a photo on your Android phone. You can ask by voice or type. The optional VisionPsy2-850M pack supports scene descriptions and follow-up questions. No account or subscription is needed.

> **[Download Beta 5 for Android](https://github.com/KuldeepxAI/visionmate/releases/tag/v1.0.0-beta5)** · [What's changed](RELEASE_NOTES_v1.0.0-beta5.md) · [POCO tests and limitations](docs/BETA5_POCO.md). This arm64 APK is debug-signed and debuggable. Use it for testing only.
>
> Visi works from still photos. Say “look again” when something moves. Verify important details independently, particularly for travel, traffic and medicine.

> **Device coverage** — Automated tests run on a **POCO X4 Pro 5G** (Snapdragon 695, 8 GB RAM, Android 13). Feedback from other Android devices (especially 4–6 GB RAM and Android 14/15 phones) is warmly welcome — use the [Device Compatibility Report](https://github.com/KuldeepxAI/visionmate/issues/new?template=device_report.yml) form!

---

## Live Demo & Screenshots

All captures below are recorded **directly on a real POCO X4 Pro 5G** (Snapdragon 695, 8 GB RAM, Android 13) running **`VisionMate v1.0.0-beta1`** fully offline with **`VisionPsy2-850M`** active.

<table align="center">
  <tr>
    <td align="center" width="320">
      <a href="docs/media/visionmate-demo.mp4">
        <img src="docs/media/visionmate-demo.gif" alt="VisionMate live demo recording showing Visi Live English and Hindi voice modes, Settings compatibility checks, on-device VisionPsy2-850M scene description, and instant follow-up Q&A" width="260" />
      </a>
      <br />
      <sub><strong><a href="docs/media/visionmate-demo.mp4">▶ Watch Full MP4 Screen Recording (24s, 1.3 MB)</a></strong></sub>
    </td>
    <td valign="middle">
      <ul>
        <li><strong>Hands-free launch:</strong> Opens directly into <em>"Listening… ask Visi anything"</em></li>
        <li><strong>One-tap / voice Hindi switch:</strong> Full Devanagari UI &amp; offline <code>hi-IN</code> voice (<em>"सुन रहा हूँ… कुछ भी पूछें"</em>)</li>
        <li><strong>Safety-first compatibility card:</strong> Checks RAM, free storage, and 64-bit ARM before enabling downloads</li>
        <li><strong>Fast follow-up Q&amp;A:</strong> Reuses the photo's KV cache on-device to answer follow-ups in <strong>~2.5 s</strong></li>
      </ul>
      <p><em>Tip: Click the animation above to play or download the crisp 540×1200 MP4 walkthrough.</em></p>
    </td>
  </tr>
</table>

<div align="center">

| Visi Live (English) | Visi Live (Hindi · Live Camera) | Streaming AI Description |
| :---: | :---: | :---: |
| <img src="docs/media/screenshots/01-visi-live-english.png" alt="VisionMate home screen in English showing the glowing Visi Live orb with 'Listening… ask Visi anything', Read Text button, and Describe Scene button" width="220" /> | <img src="docs/media/screenshots/02-visi-live-hindi.png" alt="VisionMate live camera screen in Hindi showing 'सुन रहा हूँ… कुछ भी पूछें', टेक्स्ट पढ़ें, and दृश्य बताएँ" width="220" /> | <img src="docs/media/screenshots/03-scene-description.png" alt="VisionMate View result screen showing VisionPsy2 AI describing two light blue and white striped ceramic cups on saucers with voice follow-up chips" width="220" /> |
| **KV-Cached Follow-Up Q&A** | **Offline Voices & Accessibility** | **Compatibility & Active AI Brain** |
| <img src="docs/media/screenshots/04-followup-qa.png" alt="VisionMate follow-up thread answering 'What are the main colors and materials you see?' in seconds using the same photo's cached context" width="220" /> | <img src="docs/media/screenshots/05-settings-voices.png" alt="VisionMate Settings screen showing English (en-IN) and Hindi (hi-IN) offline voices ready plus Audio and Accessibility toggles" width="220" /> | <img src="docs/media/screenshots/06-compatibility-ai-brain.png" alt="VisionMate Settings showing Compatible (7.3 GB RAM, 6.4 GB free, 64-bit ARM), VisionPsy2-850M Active with SHA-256 checksum, and Zero-Data NGO sideload button" width="220" /> |

</div>

---

## Quick Start for Users (No Coding Needed!)

### Step 1: Download & Install the App
1. Open the [**Beta 5 prerelease**](https://github.com/KuldeepxAI/visionmate/releases/tag/v1.0.0-beta5) on your Android phone.
2. Under **Assets**, download `VisionMate-v1.0.0-beta5-arm64-v8a-debug.apk`. Check its SHA-256 against the [release notes](RELEASE_NOTES_v1.0.0-beta5.md).
3. Tap the downloaded file to install.
   - *Android may ask you to allow **"Install unknown apps"** for your browser or Files app — tap **Allow** once.*
   - Stop if Android reports an unexpected security or signing warning.

### Step 2: First-Time Setup (Takes ~30 Seconds)
1. Open **VisionMate**.
2. Choose **English** or **हिन्दी (Hindi)**, listen to the short safety notice, and tap **I Understand**.
3. Tap **Allow** when asked for **Camera** and **Microphone** permissions.
   - **Read Text** works **immediately offline** with no extra download!

### Step 3: Enable Natural AI Scene Descriptions (One-Time Wi-Fi Download)
1. Tap the **Settings** gear icon in the top-right corner.
2. Look at the **Phone Compatibility** box — VisionMate automatically checks your phone's RAM, CPU (64-bit ARM), and free storage before offering the download. Available memory can change during use.
3. Tap **Download Offline AI Brain (~578 MB)**.
   - Downloads safely over Wi-Fi with **Pause / Resume** and automatic integrity verification (`SHA-256` + native load test).
   - Once finished, **Describe Scene** and **follow-up questions** work **100% offline forever** (even in Airplane Mode)!
   - *For Hindi users:* While online once, VisionMate also downloads the small (~30 MB) offline English-to-Hindi translator automatically so Hindi AI descriptions work offline too.
   - *No internet / NGO setup?* Copy the two `.gguf` files manually to the phone and use **Settings → Sideload Local .gguf Files**.

---

## How to Use VisionMate (Hands-Free or Buttons)

### Talk to Visi (Hands-Free)
Tap the microphone and wait for the ready cue. Automatic listening is optional. Voice input requires an available on-device recognizer and an installed language on Android 12 or newer. Use **Type a question** if voice is unavailable. Offline speech output needs an installed voice. Mixed-language recognition and pronunciation vary by device.

In Beta 5, try “Chai kidhar hai?” on a printed label, then “aur doosra?” if there are two labels. Say “seedha jawab do” to skip spoken progress updates for this conversation. “Give me updates” restores them when automatic speech and progress cues are enabled. The camera stops needing your aim once Visi confirms the photo was captured.

| What you say (English / Hinglish / Hindi) | What Visi does |
|---|---|
| *"What's in front of me?"* / *"Mere saamne kya hai?"* | Snaps a fresh photo and speaks a natural description live |
| *"Read this"* / *"Ispe kya likha hai?"* | Snaps a fresh photo and reads printed text aloud (~1 second) |
| *"What color is it?"* / *"Aur batao"* | Ask about the selected item while the photo is available |
| *"Bottle nahi, laptop"* / *"Second one"* | Correct a supported subject or choose from a spoken list |
| *"Kya kya dekha tha?"* | Recap up to four topics discussed on this photo |
| *"Kitne gram hai?"* / *"Daam?"* | Read a printed quantity or price. Show one packet at a time |
| *"What do you see now?"* / *"Look again"* / *"Ab kya dikh raha hai?"* | Switches back to camera and takes a **brand-new** photo |
| *"Torch on"* / *"Torch off"* / *"Torch jalao"* | Turns the flashlight on or off |
| *"Switch to Hindi"* / *"English please"* / *"Hindi mein bolo"* | Switches app & spoken language |
| *"Stop"* / *"Ruko"* / *"Repeat"* / *"Phir se bolo"* | Stops or repeats speech |
| *"Go to sleep"* / *"So jao"* | End the session and clear its visual context |

### Interrupt & Talk Anytime (Like a Real Conversation)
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
    U["Voice / Orb / Volume Up"] --> R["VoiceIntentRouter (EN / HI / Hinglish)"]
    R -->|Fresh Photo| C["CameraX Capture + Quality Gate"]
    R -->|Follow-Up Q&A| K["KV-Cached Image Context (~2.5s)"]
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

### Earlier Beta 1 measurements (Snapdragon 695 · 8 GB RAM · Android 13)

| Action | Latency | Peak RAM | Network Needed |
|---|---|---|---|
| **Read Text (Offline OCR)** | `~0.8–1.0 s` | Minimal | None (works out of the box) |
| **Describe Scene (warm AI)** | `~10.5 s` to first spoken sentence | `~1.4 GB` | None (after one-time pack) |
| **Follow-up Question (same photo)** | **`~2.5 s`** (reuses KV cache) | `~1.4 GB` | None |
| **Interrupt / Cancel (`Volume Up`)** | `~2 ms` native abort | — | None |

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

## Contributing & Community

Contributions, TalkBack accessibility feedback, Hindi/Hinglish voice phrase suggestions, and device compatibility reports are warmly welcome! See [CONTRIBUTING.md](CONTRIBUTING.md) to get started.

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
