# VisionMate → Fully Offline Android App: Migration Plan

**Status:** v1.1 — decisions §13 locked, ready for Phase 1 spike
**Goal:** Replace cloud API vision (Groq + Gemini) with on-device MiniCPM-V running on Android, while keeping the existing React UI and adding a fully offline voice stack. English + Hindi at launch.

---

## 1. Why we're doing this

The current VisionMate (Vite + React + TS web app) works well but depends on:
- Groq API (3 rotating keys, rate-limited free tier)
- Gemini 2.0 Flash API (fallback, also rate-limited)

This means: keys expire, free quotas run out, and **the app is useless without internet** — exactly the wrong failure mode for a blind user who may be relying on it for outdoor navigation.

MiniCPM-V 4.6 (1.3B params, ~2 GB quantized) is now strong enough to run on mainstream Android phones via llama.cpp and produce scene descriptions competitive with Gemini Flash, **fully offline, free, and unlimited**.

---

## 2. What we keep vs. what changes

### Keep (zero or near-zero changes)
- React + Vite + TS codebase
- `src/components/Camera.tsx` — `getUserMedia` works fine inside Android WebView
- `src/components/AnalysisResult.tsx` — UI unchanged, only the TTS call swaps
- `src/pages/Index.tsx` — orchestration unchanged
- shadcn/ui + Tailwind styling
- Voice command phrases ("take picture", "go back", etc.)

### Replace
- `src/services/imageAnalysisService.ts` — becomes a thin bridge call to native MiniCPM
- `src/services/groqAIService.ts` — **delete**
- `src/services/geminiAIService.ts` — **delete**
- `src/services/voiceCommandService.ts` — calls native `SpeechRecognizer` via JS bridge instead of `webkitSpeechRecognition`
- `window.speechSynthesis` calls in `Camera.tsx`, `Index.tsx`, `AnalysisResult.tsx` — route through native `TextToSpeech` bridge

### Add (new)
- Android Studio project (Kotlin) wrapping the web app in a WebView
- llama.cpp + MiniCPM-V JNI module (vendored from `OpenBMB/MiniCPM-V-Apps`)
- Native Kotlin bridges: `NativeVision`, `NativeTTS`, `NativeSTT`, `NativeSetup`, `NativeCamera`, `NativeHistory`
- First-launch setup wizard (tier detection, model download, voice pack install, language pick, smoke test)
- Resumable model downloader with SHA-256 verification
- Capture history with adaptive size + auto-cleanup
- Voice-controlled flashlight
- Accessibility redesign (edge-to-edge tap, haptics, swipe gestures)
- Gradle product flavors: `lite` (download model on first launch) and `full` (model pre-bundled in APK)

---

## 3. Architecture

```
┌─────────────────────────────────────────────────────────┐
│              Android APK (com.visionmate)               │
│                                                         │
│  ┌─────────────────────────────────────────────────┐    │
│  │           MainActivity (Kotlin)                 │    │
│  │  - Hosts WebView                                │    │
│  │  - Owns native subsystems                       │    │
│  └────────────────┬────────────────────────────────┘    │
│                   │                                     │
│       ┌───────────┴────────────┐                        │
│       │     WebView (full screen)                       │
│       │  ┌──────────────────────────────────────────┐   │
│       │  │   React app (Vite build, asset-bundled)  │   │
│       │  │  - Camera, AnalysisResult, Index pages   │   │
│       │  │  - Calls window.Native* bridges          │   │
│       │  └──────────────────────────────────────────┘   │
│       │                                                 │
│       └─────── JavascriptInterface bridges ──────┐      │
│                                                  │      │
│  ┌───────────────────────────────────────────────┴───┐  │
│  │  NativeVision  → llama.cpp JNI → MiniCPM-V GGUF   │  │
│  │  NativeTTS     → android.speech.tts.TextToSpeech  │  │
│  │  NativeSTT     → android.speech.SpeechRecognizer  │  │
│  │  NativeSetup   → tier detect, downloader, verify  │  │
│  └───────────────────────────────────────────────────┘  │
└─────────────────────────────────────────────────────────┘

External (one-time-only):
  HuggingFace → model GGUF (~2 GB)
  Google TTS  → Hindi + English voice packs (~60 MB total)
  Google STT  → Hindi + English offline packs (~100 MB total)
```

---

## 4. Phone tier detection & model selection

At first launch, `NativeSetup.detectTier()` reads:

- `ActivityManager.MemoryInfo.totalMem` — total RAM
- `Build.SUPPORTED_ABIS` — must include `arm64-v8a`
- `Build.VERSION.SDK_INT` — must be ≥ 26 (Android 8.0)
- `StatFs(filesDir).availableBytes` — must be ≥ 3 GB

Tier assignment:

| Tier | RAM | Model | Quant | Size | Expected speed |
|------|-----|-------|-------|------|----------------|
| **A** | ≥ 8 GB | MiniCPM-V 4.6 | Q4_K_M | ~2.0 GB | 3–6 s/image |
| **B** | 6–8 GB | MiniCPM-V 4.6 | Q3_K_M | ~1.3 GB | 6–10 s/image |
| **C** | 4–6 GB | MiniCPM-V 2.6 | Q4_0 | ~1.0 GB | 10–18 s/image |
| **Refuse** | < 4 GB, or 32-bit only, or API < 26 | — | — | — | Spoken refusal with reason |

After download, run a **30-second smoke test** on a bundled JPEG. If it OOMs or takes > 30 s, auto-fall back to the next lower tier and re-download.

---

## 5. Setup wizard (voice-first UX)

First launch flow, designed so a fully blind user can complete it solo:

1. **Welcome** — TTS: *"Welcome to VisionMate. I'll set up your phone now. This needs internet once, then never again. It will take about five minutes."*
2. **Permissions** — request camera, microphone, storage. Each prompt has TTS narration of what's appearing.
3. **Tier detection** — runs silently, ~1 s. TTS: *"Your phone supports the full vision model."* (or appropriate tier message)
4. **Network check** — TTS: *"I'll download about 2 gigabytes. Do you want to use Wi-Fi only? Say yes or no."* Default: Wi-Fi only.
5. **Model download** — resumable, with progress narration every 10%. TTS: *"Downloading, thirty percent, four minutes remaining."* Survives Wi-Fi drops, retries on different mirror.
6. **SHA-256 verify** — silent, ~5 s.
7. **Language pick** — TTS: *"Which language should I speak? Say English, or Hindi."*
8. **TTS voice pack** — check `TextToSpeech.isLanguageAvailable()`. If missing, deep-link to Google TTS voice picker with narration.
9. **STT voice pack** — same flow for `SpeechRecognizer`.
10. **Smoke test** — analyze a bundled test image, speak the result. TTS: *"Test complete. Your phone described the test image as follows…"*
11. **Done** — TTS: *"VisionMate is ready. Tap anywhere on the screen to describe what's around you."*

Failure escape hatches:
- "Sideload model" mode: if `Android/data/com.visionmate/files/models/<expected>.gguf` exists at right size + SHA, skip download.
- Mirror fallback: HuggingFace → ModelScope → GitHub Releases.
- Tier downgrade: smoke test failure auto-drops tier.

---

## 6. JS ↔ Kotlin bridges

Exposed on `window` via `WebView.addJavascriptInterface(..., "NativeXxx")`:

### `NativeVision`
```kotlin
@JavascriptInterface fun analyze(base64Jpeg: String, requestId: String)
// Async. Returns via window.dispatchEvent(new CustomEvent("vision:result", { detail: { requestId, text } }))
@JavascriptInterface fun isReady(): Boolean
```

### `NativeTTS`
```kotlin
@JavascriptInterface fun speak(text: String, lang: String)  // "en-IN" or "hi-IN"
@JavascriptInterface fun cancel()
@JavascriptInterface fun isAvailable(lang: String): Boolean
```

### `NativeSTT`
```kotlin
@JavascriptInterface fun startListening(lang: String)
@JavascriptInterface fun stopListening()
// Results dispatched as window event "stt:result" { detail: { transcript } }
```

### `NativeSetup`
```kotlin
@JavascriptInterface fun detectTier(): String  // JSON: { tier, ram, abi, freeBytes, recommendedModel }
@JavascriptInterface fun startModelDownload(modelId: String, wifiOnly: Boolean)
@JavascriptInterface fun cancelDownload()
@JavascriptInterface fun installedModel(): String?
@JavascriptInterface fun runSmokeTest(): String  // returns description of bundled test image
// Progress dispatched as window event "setup:progress" { detail: { phase, percent, etaSec } }
```

### `NativeCamera` (flash control)
```kotlin
@JavascriptInterface fun setTorch(on: Boolean)
@JavascriptInterface fun hasTorch(): Boolean
```

### `NativeHistory`
```kotlin
@JavascriptInterface fun save(thumbnailBase64: String, description: String, timestampMs: Long)
@JavascriptInterface fun list(limit: Int): String       // JSON array of {id, timestamp, description, thumbPath}
@JavascriptInterface fun get(id: String): String        // JSON entry
@JavascriptInterface fun clear()
@JavascriptInterface fun pruneToFreeStorage()           // called weekly + on low-storage event
```

React side: a single `src/services/nativeBridge.ts` wraps these into clean async/Promise APIs.

---

## 7. TTS strategy: Android system TTS

**Decision: do not bundle a neural TTS model.** Android's built-in `TextToSpeech` API + Google TTS engine gives us:

- < 100 ms latency per sentence
- Free, offline (after voice pack install)
- 50+ languages including Hindi, Tamil, Bengali, Telugu, Marathi, Urdu
- ~0 RAM cost (engine already runs system-wide)
- Decent quality (Google Assistant-tier voice)

**Why not Piper / Pocket TTS / neural TTS:**
- 200–500 MB extra RAM during synthesis — eats MiniCPM's budget
- 1–3 s per sentence vs. < 100 ms — noticeably slower
- Marginal quality gain for accessibility narration
- More languages to package and maintain

**Implementation:** `NativeTTS` initializes a single `TextToSpeech` instance at app start, queues utterances, exposes `speak(text, lang)` to JS. Web Speech API calls in React are replaced by `window.NativeTTS.speak(text, lang)`.

---

## 8. STT strategy: Native SpeechRecognizer with offline preference

Current `webkitSpeechRecognition` inside WebView delegates to Google's recognizer **which silently requires internet** on most Android versions. Hard fail for our offline goal.

**Decision: native `android.speech.SpeechRecognizer` with `EXTRA_PREFER_OFFLINE = true`.**

- Free, system-level
- English + Hindi offline packs available
- ~50 MB per language, downloaded via Google app voice settings
- Setup wizard deep-links to the voice pack picker if missing

**Fallback for languages without good Google offline support:** bundle Vosk later. Not needed for English + Hindi.

---

## 9. Storage budget

Tier A install, English + Hindi:

| Item | Size |
|------|------|
| APK | ~40 MB |
| MiniCPM-V 4.6 Q4_K_M | ~2.0 GB |
| Google TTS English pack | ~30 MB |
| Google TTS Hindi pack | ~30 MB |
| Google STT English offline | ~50 MB |
| Google STT Hindi offline | ~50 MB |
| **Total** | **~2.2 GB** |

Tier C install: ~1.2 GB.

---

## 10. Accessibility redesign

Current UI is functional but sighted-first. Changes:

- **Whole-screen tap target** for capture (already mostly done in `Camera.tsx`, formalize it)
- **Two-finger swipe down** = re-read last analysis result
- **Two-finger swipe up** = recapture
- **Long-press anywhere** = help / list available commands
- **Haptic feedback**: short buzz on capture, double buzz on analysis ready, long buzz on error
- **Voice commands stay** as primary input; gestures are secondary
- **TalkBack deconfliction**: detect TalkBack via `AccessibilityManager`; when on, **disable our own TTS** for UI events (let TalkBack handle them) but keep TTS for analysis results
- **High-contrast + huge text mode** as a fallback for low-vision (not fully blind) users — toggled in settings
- **No modal dialogs** — they're announcement traps; use inline status regions with `aria-live`

---

## 11. File-by-file change inventory

### React side (`src/`)

| File | Change |
|------|--------|
| `services/groqAIService.ts` | **DELETE** |
| `services/geminiAIService.ts` | **DELETE** |
| `services/imageAnalysisService.ts` | Replace body with single call to `nativeBridge.analyzeImage(base64)` |
| `services/voiceCommandService.ts` | Rewrite to use `window.NativeSTT` events instead of `webkitSpeechRecognition` |
| `services/nativeBridge.ts` | **NEW** — Promise wrappers around all four `Native*` bridges, plus event subscriptions |
| `services/ttsService.ts` | **NEW** — wraps `window.NativeTTS.speak()`, replaces every `window.speechSynthesis` call site |
| `pages/Index.tsx` | Replace `speakMessage` with `ttsService.speak`; subscribe to `setup:progress` events on first run |
| `pages/Setup.tsx` | **NEW** — first-launch wizard route |
| `components/Camera.tsx` | Replace `speechSynthesis` calls with `ttsService.speak` |
| `components/AnalysisResult.tsx` | Same |
| `components/SetupWizard.tsx` | **NEW** — voice-driven step UI |
| `components/HistoryView.tsx` | **NEW** — list/scroll past descriptions |
| `pages/History.tsx` | **NEW** — route for capture history |
| `pages/Settings.tsx` | **NEW** — language switch, auto-flash toggle, clear history |
| `services/historyService.ts` | **NEW** — wraps `window.NativeHistory` |
| `services/flashService.ts` | **NEW** — wraps `window.NativeCamera.setTorch` + voice commands |
| `App.tsx` | Add `/setup`, `/history`, `/settings` routes; gate on `nativeBridge.isReady()` |

### Android side (`android/`) — all new

```
android/
├── app/
│   ├── src/main/
│   │   ├── AndroidManifest.xml
│   │   ├── kotlin/com/visionmate/
│   │   │   ├── MainActivity.kt
│   │   │   ├── bridge/
│   │   │   │   ├── NativeVision.kt
│   │   │   │   ├── NativeTTS.kt
│   │   │   │   ├── NativeSTT.kt
│   │   │   │   └── NativeSetup.kt
│   │   │   ├── vision/
│   │   │   │   ├── MiniCpmRunner.kt        (wraps JNI)
│   │   │   │   └── ModelManager.kt          (paths, SHA, tier)
│   │   │   ├── setup/
│   │   │   │   ├── TierDetector.kt
│   │   │   │   ├── ModelDownloader.kt       (OkHttp + WorkManager)
│   │   │   │   └── SmokeTest.kt
│   │   │   └── tts/
│   │   │       └── TtsEngine.kt
│   │   ├── cpp/                              (llama.cpp + minicpm bindings)
│   │   └── assets/
│   │       ├── web/                          (React build copied here)
│   │       └── test_image.jpg                (for smoke test)
│   └── build.gradle.kts
├── settings.gradle.kts
└── build.gradle.kts
```

---

## 12. Risks and mitigations

| Risk | Mitigation |
|------|-----------|
| llama.cpp ABI changes break our JNI | Pin to a specific commit, vendor it in-tree, document upgrade procedure |
| MiniCPM HuggingFace URL changes | Multi-mirror config in `ModelDownloader`, with on-device cache of last-known-good URL |
| Inference too slow on Tier C phones | Smoke test catches this, auto-downgrades or refuses gracefully |
| WebView Camera API differences across Android versions | Test on Android 8, 11, 14; fallback prompt if `getUserMedia` rejects |
| User runs out of storage mid-download | Pre-check `availableBytes` ≥ model size × 1.2; abort with clear voice message if not |
| Google TTS not present on phone (rare, e.g. AOSP) | Detect via `TextToSpeech.getEngines()`; offer to install via Play Store deep-link |
| User has no internet at all, ever | "Sideload model" mode + APK-bundled variant for distribution outside Play Store |
| Background download killed by Doze | Use `WorkManager` with `setRequiresStorageNotLow` + foreground notification |
| TalkBack double-reads everything | Detect `AccessibilityManager.isTouchExplorationEnabled()`, suppress redundant TTS |

---

## 13. Locked decisions

1. **Distribution: both channels.**
   - **Play Store:** standard "Lite" APK (~40 MB), model downloaded on first launch. This is the path most users take.
   - **Direct APK:** hosted on a project website / GitHub Releases. Two flavors:
     - *Lite* (same as Play Store, ~40 MB)
     - *Full* (~2 GB, model pre-bundled as a raw asset) — for users with no internet at all, or those distributing via SD card / sideload.
   - Build system produces all three artifacts from one source tree via Gradle product flavors (`liteRelease`, `fullRelease`).

2. **Language: always ask at first launch.**
   - Setup wizard step 7 explicitly prompts: *"Which language should I speak? Say English, or Hindi."*
   - System locale is **not** auto-selected — user must say or tap. Reasoning: many Indian users have Hindi as device language but prefer English narration (or vice versa); guessing wrong is worse than asking.
   - Language is changeable later from a settings screen (voice command: `"change language"`).

3. **Camera flash: yes, voice-controlled.**
   - Add `NativeCamera` bridge (or extend WebView camera access) with `setTorch(on: boolean)`.
   - Voice commands: `"turn on flash"`, `"turn off flash"`, `"flashlight"` (toggle).
   - Optional auto-flash heuristic: if average pixel brightness of the captured frame is below a threshold, briefly enable torch and recapture. Off by default; opt-in via setting.
   - Cost: trivial. Worth it for indoor/nighttime usefulness.

4. **Capture history: keep on-device with auto-cleanup.**
   - Store last N descriptions + thumbnails (160px JPEG) in app's internal storage.
   - **Adaptive N:** `N = floor(availableStorageMB / 5)`, capped at 200. Recomputed weekly.
   - Auto-cleanup: if free storage drops below 500 MB, evict oldest entries until back above 1 GB free. Never delete the model.
   - Voice commands: `"read last description"`, `"read previous"` (cycles back), `"clear history"`.
   - Stored as JSON manifest + JPEG files; no DB needed.

5. **iOS portability: best-effort, no extra work.**
   - Keep the React code clean of Android-specific assumptions (no hardcoded `window.Native*` references — go through `nativeBridge.ts`).
   - `nativeBridge.ts` is the **only** file that knows about the platform. An iOS port would replace it with a WKWebView bridge implementation.
   - Do **not** invest time in iOS-specific testing, build config, or Capacitor abstractions for v1. If a feature is easier with an Android-only API, use it.
   - This keeps the door open without slowing v1 down.

---

## 14. Road ahead

| Phase | Deliverable |
|-------|-------------|
| **0** | This plan, signed off |
| **1. Spike** | Install official MiniCPM-V Android demo on a real phone, confirm scene-description quality on English + Hindi prompts |
| **2. Skeleton** | New Android Studio project, WebView shell, React build bundled in assets, stub `NativeVision` returning fake text, end-to-end "capture → fake describe → speak" working |
| **3. Vision integration** | Vendor llama.cpp + MiniCPM JNI, wire to `NativeVision`, replace `imageAnalysisService.ts` |
| **4. Setup wizard** | Tier detection, resumable downloader, SHA verify, smoke test, voice-first UI |
| **5. TTS/STT native** | `NativeTTS` + `NativeSTT` bridges, English + Hindi, deep-links for missing packs |
| **6. Accessibility redesign** | Edge-to-edge tap, haptics, swipes, TalkBack deconfliction |
| **7. Polish + APK** | Icon, splash, mirror config, signed release APK |
| **8. Real-device testing** | Flagship, mid-range, budget; both languages; offline-mode verification |

---

## 15. Sign-off

Reviewer: ____________________
Date: ____________________
Approved sections: ____________________
Changes requested: ____________________
