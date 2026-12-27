# VisionMate Beta 6

[Download the Android APK](https://github.com/KuldeepxAI/visionmate/releases/download/v1.0.0-beta6/VisionMate-v1.0.0-beta6-arm64-v8a-debug.apk) · [Explore the redesign](https://kuldeepxai.github.io/visionmate/) · [Report a device issue](https://github.com/KuldeepxAI/visionmate/issues/new?template=device_report.yml)

**Testing only.** This beta is debug-signed and debuggable. Visi works with still photos and can make mistakes. Check important answers independently. Never rely on it alone for navigation, road crossings or medication decisions.

## Take a photo without finding the shutter

Open **Settings → Audio and accessibility → Tap anywhere on the camera image**. This option starts off. When the camera is idle, tapping the viewfinder captures in the last mode you used. Read Text, Describe and the optional Volume Up shortcut still work. Volume Down adjusts volume.

## Keep track of the conversation

- The camera and results screens share large microphone and keyboard controls. Interrupt Visi by tapping the main result while it speaks or pressing Volume Up.
- Label questions appear alongside the answers, including short follow-ups like “Aur doosra?”
- The language selector exposes its selected state to accessibility services. The layout adapts to enlarged text.

[View the redesigned conversation with sample text](https://kuldeepxai.github.io/visionmate/beta6-conversation.png) · [Hear the narrated label example](https://kuldeepxai.github.io/visionmate/#demo)

The walkthrough shows Beta 5 with added narration. The app uses offline voices on your device. This update keeps the same vision model.

## Install or update

Android 8 or later, 64-bit ARM. If you installed Beta 5 from this repository, update in place to keep your existing settings and packs. Stop if Android reports an unexpected signature mismatch. The separate Visi Preview test app has its own data.

Read Text works offline. Voice input needs Android 12 or later and a supported on-device recognizer. The optional VisionPsy2-850M scene pack is about 578 MB and requires a compatible phone. Offline voices and Hindi translation may need separate setup.

## Verification and limits

All 54 unit tests passed. On a POCO X4 Pro, the isolated preview passed automated camera, volume shutter, text recognition, typed Hinglish follow-up, scene model, cancellation and reader recovery tests. A newspaper test returned its first result in 5.89 seconds on one run. Timing varies with the device and model state.

The accessibility checks covered control semantics and enlarged text. A full TalkBack walkthrough and live spoken recognition still need user validation. The release APK was built separately with the normal VisionMate package ID and verified against the Beta 5 signing certificate.

**APK** `VisionMate-v1.0.0-beta6-arm64-v8a-debug.apk` · 86,751,340 bytes · version code 8

**SHA-256** `3b30709193de414d9a5c57fa897177e005004350da5dbd0b631998e52e15ee93`
