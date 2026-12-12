# SoundDeck VR

A standalone Android / Meta Quest soundboard project. It is designed as a resizable 2D panel and declares Meta Horizon OS's `OVERLAY_LAUNCHER` category so Horizon OS can offer it as a panel over an immersive app.

## Included

- Floating 2D panel entry point for Meta Horizon OS
- Multiple soundboards
- Import MP3, WAV, OGG, M4A and other Android-supported audio formats through the system file picker
- Record new sounds with the headset microphone
- Custom sound pads with rename, favorite, delete and color controls
- Search and favorites filter
- Simultaneous playback of multiple pads
- Master volume and Stop All
- Local persistence; no account or cloud service
- No root, no ADB pairing and no wireless-debugging requirement

## Important audio limitation

This project plays sound through the headset's normal audio output. It does **not** create a virtual microphone or inject sound into another game's voice-chat microphone. Android does not provide an ordinary third-party app with a general-purpose virtual microphone input for other apps. Do not assume other players will hear the soundboard clips.

## Build

This is an Android source project, not a precompiled APK. The easiest option without installing Android Studio is to upload the project contents to a GitHub repository. The included `.github/workflows/build-apk.yml` workflow builds a debug APK in GitHub Actions and uploads it as the `SoundDeckVR-debug-apk` artifact. See [BUILD_WITH_GITHUB.md](BUILD_WITH_GITHUB.md) for step-by-step instructions.

You can also build locally with Android Studio or a compatible Android Gradle toolchain using JDK 17 and Android SDK Platform 35. The project uses Android Gradle Plugin 8.7.3 and Gradle 8.9.

The project has not yet been compiled or tested on a physical headset. A successful GitHub build verifies compilation but does not guarantee that all Quest overlay behavior works on-device.

## Quest overlay behavior

The manifest declares both a normal 2D launch entry and `com.oculus.intent.category.OVERLAY_LAUNCHER`. Horizon OS decides when and how the app is offered as an overlay. The user may need a Horizon OS version that supports seamless multitasking / overlay launchers and the corresponding setting enabled.

## Project details

- Package: `com.sounddeck.vr`
- App name: `SoundDeck VR`
- Version: `1.0.0`
- Min Android API: 29
- Compile SDK: 35
- Target SDK: 32
