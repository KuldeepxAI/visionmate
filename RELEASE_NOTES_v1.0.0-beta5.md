# VisionMate Beta 5 · A conversation about one photo

Ask Visi where the tea is, then ask “And the other one?” Beta 5 can keep track of short follow-ups about the same photo. It also lets you correct the subject and choose whether to hear progress updates.

**[Download Beta 5 for Android · 86.8 MB](https://github.com/KuldeepxAI/visionmate/releases/download/v1.0.0-beta5/VisionMate-v1.0.0-beta5-arm64-v8a-debug.apk)** · [Watch the demo](https://kuldeepxai.github.io/visionmate/) · [Listen or read the transcript](https://kuldeepxai.github.io/visionmate/#demo)

**Testing only.** This APK is debug-signed and debuggable. It requires Android 8 or later on a 64-bit ARM device.

## Two labels, one price

In this [POCO test](https://github.com/KuldeepxAI/visionmate/blob/main/docs/BETA5_POCO.md), we used a generated image and typed these questions. The walkthrough adds English narration.

> **You** · Chai kidhar hai?<br>
> **Visi** · Left pe tea likha hai.
>
> **You** · Aur doosra?<br>
> **Visi** · Right pe coffee likha hai.
>
> **You** · Daam?<br>
> **Visi** · Ek packet ka price paas se dikhaoge?

Visi found tea on the left and coffee on the right. With two possible packets, it asked for a closer view before giving a price. It can still misread labels or misunderstand a request.

## What changed since Beta 1

- **Follow up or correct yourself.** Try “kis taraf?” or “bottle nahi, laptop”. Visi can recall up to four topics discussed on the current photo. A topic can be something you asked about even if Visi couldn't find it.
- **Get feedback while waiting.** During a longer scene request, Visi can tell you when the photo is captured and you can lower the phone. Say “skip updates” or “seedha jawab do” to quiet these cues for this session.
- **Use common Hinglish phrases.** Some color, position and label replies now use Hinglish. Longer replies may remain in English. “Pakka?” reminds you to check the evidence. It doesn't perform a second verification.
- **Recover after interruptions.** Beta 5 improves cancellation and recovery during follow-ups. It keeps the existing VisionPsy2-850M pack.

## Install or update

If you installed Beta 1 from GitHub, try updating in place. Both APKs share a signing certificate. If installation fails, keep your existing installation and [report the problem](https://github.com/KuldeepxAI/visionmate/issues/new?template=device_report.yml) before uninstalling. Uninstalling can remove settings and offline packs.

Read Text works immediately offline. Richer descriptions require the optional vision pack (about 578 MB). Voice input needs a supported on-device recognizer and installed language on Android 12 or later. You can type instead. Offline voices and Hindi translation may need separate setup.

Visi uses still photos. Say “look again” for a fresh camera view. Verify important answers independently. Never rely on Visi alone for navigation, traffic or medication decisions.

**SHA-256 for `VisionMate-v1.0.0-beta5-arm64-v8a-debug.apk`**

    d8b3c7f9cdfe26a421b18a9e7ebdb99cb9081ddca9049ffab1d673d9bedaaa86
