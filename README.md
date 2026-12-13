# SoundDeckVR

Standalone Meta Quest / Android VR edition of SoundDeck. This repository is dedicated to the VR build and is separate from [SoundDeckMobile](https://github.com/kaiblazemoore1-crypto/SoundDeckMobile).

## Build

1. Open the **Actions** tab.
2. Select **Build SoundDeckVR APK and Source ZIP**.
3. Choose **Run workflow** on `main`.
4. Download the two artifacts when the run succeeds:
   - `SoundDeckVR-APK` — installable Android APK.
   - `SoundDeckVR-Source-ZIP` — freshly packaged Android Studio/Gradle source.

A push to `main` also starts the build automatically.

## VR feature direction

The VR build retains the headset-oriented floating soundboard interface and VR audio integration. The mobile project is the feature reference for sound imports, recording, multiple boards, favorites, color customization, search, master volume, and Stop All. The VR build also includes a **Loop** toggle: turn LOOP ON, tap a sound to repeat it continuously, then turn LOOP OFF to finish the current play without repeating again.

## Audio routing notice

Android/Quest does not expose a universal public API for injecting soundboard audio into every game's microphone. The app may use its supported VirtuMic / ADB-based routing path where available, but a successful APK build or connection does not prove that Gorilla Tag, Discord, or another voice-chat app receives the audio. Test routing on the actual Quest and target voice-chat app; the app should report unavailable or unverified routing honestly.
