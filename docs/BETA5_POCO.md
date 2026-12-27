# Beta 5 conversation and POCO report

## What changed

The first goal is time to **useful feedback**. A picture must pass the existing capture and quality checks before the 1.25 s progress timer starts. One update can tell the user they may lower the phone. An import never gives that instruction. The timer checks the request ID and processing state and is cancelled at the first sentence, cancellation or completion. The cue uses its own TTS identifier. Finishing it cannot trigger the answer-complete callback that schedules listening. The first streamed answer can flush an unfinished cue. TalkBack uses the existing polite live region.

The second goal is continuity across short turns. The current observation stores up to four recently discussed topics, one pending property, the offered choices, and eight cached property answers. Retaking resets the observation. Corrections invalidate the property cache. The underlying model can still be influenced by its prior replies in the current context. If an answer matters, get another view. An imported image needs a return to the camera first.

The app normalizes common Hindi spellings on a matching copy of the transcript. It renders only selected whole responses in Hinglish and leaves unrecognized or qualified model answers intact. Fixed speech hints on Android 13+ contain no recognized text or personal details. Recognition services may ignore them.

## Evidence behind the choices

- [Say It My Way](https://arxiv.org/abs/2602.16930) reports 418 interactions from 11 blind participants. Brief questions, extended exchanges and limited user control motivated named corrections, short follow-ups and a way to skip updates.
- [Diary study of multimodal visual assistance](https://arxiv.org/abs/2602.13469) found high perceived trust alongside incorrect answers. This informed the refusal to treat a topic as proof that an object is present. The study's error rates are not VisionMate scores.
- [Normalization and Back-Transliteration for Code-Switched Data](https://aclanthology.org/2021.calcs-1.15/) studies Romanized Hindi-English text. The vocabulary here is hand-written. Transferring this idea to spoken transcripts still requires evaluation.
- [Research on delays in voice conversations](https://mykola.io/publication/iva-cui/maslych2025mitigating.pdf) studied virtual agents. One concrete camera update at 1.25 s is a design choice for testing, not a validated threshold for blind users.
- Android documents [optional recognizer hints](https://developer.android.com/reference/android/speech/RecognizerIntent#EXTRA_BIASING_STRINGS) and [multithreaded TTS callbacks](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener). The cue uses synchronized progress state and its own completion path.

## Test method

Use the [Beta 4 reproduction instructions](BETA4_POCO.md) with the Beta 5 app and test packages. The bundled newspaper and generated labels and shapes are the only images used in these tests. The native test bypasses the planner for comparison. The app test injects text through the ViewModel and checks the status message, cancellation, recovery, same-photo answers, label switching, session end and three reader reopen cycles. It does not measure the physical speaker or microphone. The second import benefits from an already started engine after the cancellation test.

## Before public distribution

Run supervised, consent-based accessibility trials with blind and low-vision speakers. Compare progress on and off in a counterbalanced order. Capture task success, correction count, unwanted speech, time to first audible feedback, and failures to interrupt. Verify real TalkBack focus and test both native-script and Romanized recognition in noise. Repeat on lower-memory devices and in a sustained battery test. Verify the intended release certificate against the published APK and calculate the checksum of the final signed build. Do not publish a debug APK as a production build.

## Final device measurements

POCO X4 Pro 5G, Android 13, Wi-Fi hotspot debugging, USB unplugged. Installed version 1.0.0-beta5, code 7. The existing 551 MiB VisionPsy2 pack remained installed. No weight, quantization or visual-token changes since Beta 4. The Hindi translation pack was absent.

All 54 JVM tests passed, with no skips. The first POCO build and final POCO build each passed all three instrumentation tests. The final suite ran in 63.072 seconds.

| Final build observation | Time |
| --- | ---: |
| Progress status on import, cancelled run | 1.46 s |
| Progress status on retry | 1.49 s |
| First result on retry with a partly warmed engine | 6.27 s |
| Native cold newspaper to first sentence | 12.05 s |
| Native warm shapes / product image | 4.21 / 5.09 s |
| Headline / date clarification / newspaper name in the app | 1.27 / 0.55 / 1.64 s |
| App label OCR | 172 ms |
| Tea location / printed weight / price on recognized text | 166 / 61 / 46 ms |
| Native cancellation | 3 ms |

Progress timing measures the app status from file import. It excludes the physical speaker and camera shutter. The test cancelled one request after its cue, checked idle state, retried, and observed THINKING after the progress message. The raw Hinglish blue-object question still produced “No.” The planner's English rewrite produced the correct relative location. Peak process memory was 1,430,540 kB. These are individual observations. Hardware and engine warmth vary across runs.

### Actual two-label exchange

| Typed question | Response |
| --- | --- |
| Chai kidhar hai? | Left pe tea likha hai. |
| Aur doosra? | Right pe coffee likha hai. |
| Daam? | Ek packet ka price paas se dikhaoge? |

The position refers to a recognized word in the photo. The price guard depends on multiple supported words being recognized. A missed word can hide ambiguity.

### Package verification

The SHA-256 of both the installed and local debug APK was `d8b3c7f9cdfe26a421b18a9e7ebdb99cb9081ddca9049ffab1d673d9bedaaa86`. GitHub reports the same digest for the [Beta 5 prerelease APK](https://github.com/KuldeepxAI/visionmate/releases/tag/v1.0.0-beta5). The local Beta 1 APK matched the published Beta 1 digest. Both APKs share an Android Debug certificate. Check [Android signing guidance](https://developer.android.com/studio/publish/app-signing) and plan an upgrade or migration path before switching signing identities. No private key was created or exported.

Gradle assembleRelease and lintVitalRelease passed. The unsigned release APK identifies com.visionmate version 1.0.0-beta5, code 7, arm64-v8a. Android zipalign passed the 16 KiB native library packaging check. Its pre-signing SHA-256 is `0be7c38660d2efaf2805331db0f3d00e210fc98d971666420108292049512ff1`. The release variant has not been signed or device-tested. The device observations above apply to the installed debug build.
