# VisionMate v1.0.0-beta1

First public open-source beta of **VisionMate** — a free, privacy-first, offline-capable AI visual assistant for blind and low-vision Android users (English & Hindi).

## Highlights
- **Hands-Free "Visi Live" Voice Loop:** Opens ready to listen (`"What's in front of me?"`, `"Mere saamne kya hai?"`, `"Read this"`, `"Ispe kya likha hai?"`, `"Torch on/off"`, `"Switch to Hindi"`, `"Stop"`, `"Repeat"`).
- **Instant Offline Read Text:** Zero-download English & Devanagari OCR (`~0.8–1 s` on mid-range phones).
- **Natural Streaming AI Descriptions (`VisionPsy2-850M`, optional ~578 MB pack):** Speaks sentence-by-sentence directly on-device with no cloud upload, plus **`~2.5 s` follow-up Q&A** reusing the current photo.
- **Smart Fresh-Photo Detection & Barge-In:** Asking *"What do you see now?"* / *"Ab kya dikh raha hai?"* switches back to the camera for a fresh shot automatically; short-press **Volume Up** or tap the answer card to interrupt and talk immediately.
- **Quick Entry Points:** **Ask Visi** Quick Settings Tile & **Talk to Visi** launcher shortcut.
- **Built-in Phone Compatibility Checks:** Inspects 64-bit ARM (`arm64-v8a`), total/free RAM, and free storage before downloading or loading the AI brain to avoid crashing smaller phones.

## Install
1. Download `VisionMate-v1.0.0-beta1-arm64-v8a.apk` below onto your 64-bit Android 8+ phone.
2. Tap to install (allow *Install unknown apps* if prompted).
3. Open **VisionMate** → choose English/Hindi → allow Camera & Mic.
4. For natural AI scene descriptions, open **Settings** → check compatibility → tap **Download Offline AI Brain (~578 MB)**.

## Demo
- **Screen Recording (24s, MP4):** https://raw.githubusercontent.com/KuldeepxAI/visionmate/main/docs/media/visionmate-demo.mp4
- **Screenshots & GIF Walkthrough:** See the [README](https://github.com/KuldeepxAI/visionmate#live-demo--screenshots)

## Beta Patch Included
- Updated app launcher icon, Quick Settings tile, monochrome themed icon, and repo hero banner to the clean **Dual-Arc Eye** vector identity.
- Fixed **"Pick photo from device"** failing with `"Could not open selected image."` (`BitmapFactory.decodeStream` returns `null` when `inJustDecodeBounds = true`). Verified live on POCO X4 Pro 5G with `VisionPsy2-850M` streaming + follow-up Q&A.

## Known Beta Limitations
- Tested live end-to-end on **POCO X4 Pro 5G** (Snapdragon 695, 8 GB RAM, Android 13). Please report issues with other devices!
- APK is currently debug-signed (`versionName 1.0.0-beta1`, `arm64-v8a`).
- True always-listening `"Hey Visi"` wake word (`sherpa-onnx` KWS) and offline Hinglish Whisper pack are planned next.
- **Safety:** Assistive aid only — do not rely on VisionMate alone for walking safety, traffic, or medication dosages.

---
**APK SHA-256 (`VisionMate-v1.0.0-beta1-arm64-v8a.apk`):** `c567edbb401270af6b939852b9bafb533cc4f3b74d26bbe329b498e9fffe5067`
