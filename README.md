# SoundDeck VR

Standalone Meta Quest soundboard app built from the SoundDeck mobile/VR codebase.

## Features
- VR overlay soundboard for Quest 2, Quest Pro, Quest 3, and Quest 3S.
- Add/import sounds, record clips, organize soundboards, search, favorite, and recolor pads.
- Loop ON/OFF control and Stop All.
- Wireless Debugging pairing with two code-entry choices: type the six-digit code inside SoundDeck, or use the Android pairing notification.
- The microphone is marked ready only after VirtuMic successfully creates an injection track.

## Build and tests
The complete Android Studio project is stored in `source_parts/` contains five integrity-checked chunks of `SoundDeckVR_Source.tar.xz`.. The GitHub Actions workflow extracts it, runs project checks and JVM unit tests, builds a debug APK, checks the APK package metadata, and uploads `SoundDeckVR.apk`.

Open **Actions → Build SoundDeck VR APK** to view the latest build and download its artifact.

## Quest audio compatibility warning
ADB pairing and shell-permission setup are separate from registering the VirtuMic loopback AudioPolicy. Some Quest/Horizon OS firmware can reject that policy (the supplied diagnostics included `registerPolicyMixes` / `Could not connect mix`). That is an Android audio-policy / HAL compatibility failure, not an incorrect pairing code. SoundDeck reports the failure as disconnected instead of displaying a false ready state. A successful build or ADB pairing cannot prove that a headset firmware supports this route; voice-chat routing still needs a real Quest test.

The app uses explicit user-initiated Wireless Debugging pairing. It does not root the headset.
