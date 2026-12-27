# Beta 4 POCO test report

POCO X4 Pro 5G, Android 13, arm64. The existing VisionPsy2-850M Q4_K_M-imat weights, projector, context size and pack verification stayed unchanged. The scene engine now requests a maximum of 96 image tokens. This reduces the visual detail budget and may miss small objects. The independent pack smoke test still uses 144. The app uses full-resolution OCR on incoming reader images and a bounded copy for questions on a scene.

## Same-build experiment

Consecutive instrumentation processes over USB with the same test images and reader prompts. Times to first generated sentence in seconds, before speech playback.

| Fixture | 144 maximum | 96 maximum |
| --- | ---: | ---: |
| Newspaper, cold engine | 11.46 | 8.93 |
| Two shapes, warm engine | 6.57 | 7.10 |
| Tea label, warm engine | 7.53 | 6.95 |
| Newspaper after cancellation | 6.78 | 5.32 |

Both runs got the newspaper name, headline, missing car, shape positions, zero triangles, tea weight and unavailable expiry right. The raw date answer at 144 was an edition label. At 96 it declined to guess. Both answered the raw Romanized blue-object question incorrectly and got its planner rewrite right. The 96 setting is provisional. One earlier 96-token shape test took 12.64 seconds. CPU scheduling, thermal conditions and prompt length can dominate the difference.

## Automated app checks

On the first complete 96-token run after disconnecting USB, the newspaper import reached the app in 9.73 s. The headline took 1.42 s, the date clarification took 0.86 s and the newspaper name took 1.85 s. The reader processed the single test label in 144 ms. The next three typed turns took 133 ms for “chai kidhar hai”, 66 ms for “kitne gram hai” and 57 ms for “daam”. These reuse recognized text. Timing excludes microphone recognition and audible playback. Hotspot ADB carried the test commands. No cloud model is required.

## Reproduction

Use the local JDK 17 and SDK. Build with Gradle tasks testDebugUnitTest assembleDebug assembleDebugAndroidTest. On a configured test device with the pack installed, install both debug packages. Run the following in PowerShell with one connected test phone.

~~~powershell
adb shell am instrument -w -e fixtures yes -e class com.visionmate.PocoConversationTest com.visionmate.test/androidx.test.runner.AndroidJUnitRunner
~~~

For an isolated engine comparison add -e tokens 144 or -e tokens 96 and use the quoted class name "com.visionmate.PocoConversationTest#localPackAndTurns". Only that method accepts the override. Capture the VMFixture log tag during the test because the device log buffer may roll over before termination. Use only the generated fixtures and bundled newspaper.

## Release gates

Test with TalkBack and app speech separately. Measure time to first audible useful fact, recognition failures in mixed Hindi and English, failure recovery and voluntary silence. Have blind and low-vision testers complete tasks on unfamiliar scenes. Compare 96 and 144 on small targets, crowded tables and low light. Repeat on lower-memory phones and run sustained thermal and battery checks. Keep the existing model as the control for any future training experiment.

## Final installed debug build

Version 1.0.0-beta4, code 6. The local and installed APKs matched SHA-256 `0f9e1d554099e120614a09f2c6e9079d58211783eab24a866a490729257badaf`. Android apksigner verified the local APK. Its certificate fingerprint matched the local Beta 1 APK. This is a debug build. No release was uploaded.

45 JVM tests passed with no skips. All three device tests passed in 65.368 s, including three reader cancellation and reopen cycles and clearing the session. The cold native newspaper took 8.06 s, shapes 6.05 s, tea 6.23 s and recovery 4.74 s. Native cancellation took 6 ms. Peak process memory was 1,429,796 kB. The app import reached its first result in 8.83 s. The headline took 2.32 s, date clarification 0.52 s and paper name 1.77 s. The reader processed the label in 172 ms. Follow-ups for tea position, weight and price took 131, 53 and 68 ms respectively.

The additional two-label image showed TEA at left, COFFEE at right and one MRP. “Chai kidhar hai” reported tea on the left, “aur doosra” reported coffee on the right, and “daam” requested the price on a single packet. This guard depends on recognizing more than one supported term. It cannot reliably count packets or associate prices with individual objects. The Hindi translation pack was absent. No microphone or TalkBack trial was performed.
