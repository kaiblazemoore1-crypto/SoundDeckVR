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

The VR build retains a headset-oriented interface while matching the mobile soundboard features: import sounds, record clips, create multiple boards, rename and recolor pads, mark favorites, search, adjust live master volume, and Stop All. Sounds play through the headset by default, even before wireless microphone pairing. When the virtual microphone is connected, SoundDeck mirrors playback to the mic route so voice-chat apps can receive it where Android and the app permit. The VR build also includes a **Loop** toggle: turn LOOP ON, tap a sound to repeat it continuously, then turn LOOP OFF to finish the current play without repeating again.

## Pairing with a code and port

On Quest, open **Settings → System → Developer → Wireless Debugging → Pair new device with pairing code** (wording may vary by Quest OS version). Keep that screen open, then select **CONNECT WIRELESS MIC** in SoundDeck. Enter the pairing port shown by Quest and the six-digit pairing code in SoundDeck's in-app dialog. SoundDeck checks the entered port against the pairing service discovered on the local network before submitting the code. ADBeesh completes the authenticated ADB pairing and opens the active session.

## Audio-policy compatibility

SoundDeck requests only VirtuMic's documented `MIC` and `DEFAULT` capture presets. It deliberately does not request `VOICE_COMMUNICATION`, which Android treats as a separately protected capture source and may require the additional `CAPTURE_VOICE_COMMUNICATION_OUTPUT` permission. The ADB shell-identity flow requests `MODIFY_AUDIO_ROUTING` and `CAPTURE_AUDIO_OUTPUT` only.

## Audio routing notice

Android/Quest does not expose a universal public API for injecting soundboard audio into every game's microphone. The app may use its supported VirtuMic / ADB-based routing path where available, but a successful APK build or connection does not prove that Gorilla Tag, Discord, or another voice-chat app receives the audio. Test routing on the actual Quest and target voice-chat app; the app should report unavailable or unverified routing honestly.
