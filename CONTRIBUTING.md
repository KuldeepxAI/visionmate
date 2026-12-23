# Contributing to VisionMate

Thank you for helping make **VisionMate** a free, reliable, privacy-first visual assistant for blind and low-vision people everywhere.

## Ways to Help (No Coding Required!)
- **Test on your Android phone** and submit a [Device Compatibility Report](https://github.com/KuldeepxAI/visionmate/issues/new?template=device_report.yml).
- **Test with TalkBack enabled** — accessibility feedback on focus order, labels, speech timing, and Volume-key barge-in is especially valuable.
- **Test Hindi / Hinglish voice phrases** — let us know natural ways you ask questions so we can improve `VoiceIntentRouter.kt`.

## Building & Testing Locally
### Prerequisites
- JDK 17
- Android SDK 35, Build-Tools `35.0.0`, NDK `26.1.10909125`, CMake `3.22.1`
- (On Windows, `.\setup_android_env.ps1` and `.\build_android.ps1` automate setup and verification.)

### Commands
```powershell
cd android
.\gradlew.bat testDebugUnitTest assembleDebug
```
All JVM unit tests (`testDebugUnitTest`) should pass before opening a PR.

## Pull Request Guidelines
1. Keep changes focused and explain **user-visible impact** (especially for blind/low-vision users and TalkBack).
2. Respect offline-first privacy: **never upload user photos, audio, or recognized text** to external servers.
3. Preserve safety guards (RAM/storage/ABI compatibility checks in `DeviceCompatibility.kt`, `SHA-256` verification in `PackManager.kt`, and accurate assistive-aid disclaimers).
4. Run `.\gradlew.bat testDebugUnitTest` and note which Android device(s) you tested on (if applicable).

## License
By contributing, you agree that your contributions will be licensed under the **Apache License 2.0** (see [LICENSE](LICENSE)).
