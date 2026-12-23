# VisionMate — Android App

Native offline-first Android app for **VisionMate** (Kotlin, Jetpack Compose, CameraX, ML Kit OCR/Translate, and `llama.cpp` + `libmtmd` via JNI).

For user downloads, live screenshots, demo video, and full documentation, see the [main repository README](../README.md).

## Prerequisites
- **JDK:** 17
- **Android SDK:** Compile/Target SDK `35`, Min SDK `26`
- **NDK:** `26.1.10909125`
- **CMake:** `3.22.1`
- **ABI:** `arm64-v8a`

## Build & Test
From this `android/` directory:

```powershell
# Run all JVM unit tests
.\gradlew.bat testDebugUnitTest

# Build debug APK
.\gradlew.bat assembleDebug
```

Or from the repository root on Windows (uses `.android_env/`):

```powershell
.\build_android.ps1
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

## Privacy Note
No API keys or `.env` files are required — VisionMate runs completely on-device with no backend servers.
