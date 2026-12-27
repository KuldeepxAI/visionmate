# VisionMate v1.0.0-beta5

Android source preview · arm64-v8a · version code 7

This update includes the app source, tests and device reports. [Build Beta 5 locally](README.md#build-from-source-for-developers). The existing GitHub downloads are unchanged.

## Coming from Beta 1

Visi can follow a conversation about the current photo. Ask where an object is, ask a short follow-up, then correct the subject without describing the whole photo again. When two labels are visible, try “Chai kidhar hai?” followed by “Aur doosra?” If a price could belong to either packet, Visi can ask for a closer look.

Beta 5 also improves cancellation and recovery during follow-ups. It keeps the existing VisionPsy2-850M pack. The new conversation features cover common requests and can miss unfamiliar phrasing.

## What's new since Beta 4

**A clear end to aiming.** When a scene takes time, Visi can tell you the photo is captured and you can lower the phone. Imported pictures get a different message. Say “skip updates” or “seedha jawab do” for a quieter conversation. “Give me updates” restores spoken updates if automatic speech and progress cues are enabled. Ending the session resets this choice. TalkBack handles the on-screen status when touch exploration is enabled.

**Shorter follow-ups.** Try “meri chaabhi kidr h?”, “kis taraf?” or “aur batao”. Correct a subject with “bottle nahi, laptop”. Say “galat hai” to discard saved property answers. Ask “kya kya dekha tha?” for recent topics in the current photo. A topic is something you discussed, even if Visi couldn't find it.

**Hinglish replies.** Simple colors, positions and selected label responses use familiar phrasing. Longer model answers can remain in English. “Pakka?” is a reminder to check the evidence. It does not trigger a second independent verification.

## Before installing

This build uses the existing vision pack. Reading printed text works without that download. Speech input requires supported on-device recognition. You can type if the phone lacks this service. Offline Hindi translation and voices may need separate setup.

The view is a snapshot. Say “look again” for a fresh camera view. Verify important facts independently. Do not use the app alone for navigation, road crossing, or medication decisions. See the [test report](docs/BETA5_POCO.md) for measured results and open release checks.
