# SoundDeck VR

**SoundDeck VR 1.4.0** is a standalone Meta Quest soundboard with wireless ADB pairing and two clearly separated audio destinations.

## Features

- In-app six-digit Wireless Debugging pairing, plus Android notification pairing as an alternative.
- Soundboards with import, recording, search, favorites, recoloring, and loop playback.
- Master volume and Stop All.
- Experimental VirtuMic injection, only marked connected after an actual injection-track probe succeeds.
- Speaker Fallback using ordinary Quest media output when the headset rejects VirtuMic.

## Important Quest microphone limitation

The Quest diagnostics supplied for this project show ADB shell identity setup succeeding, followed by Horizon OS rejecting VirtuMic's `REMOTE_SUBMIX` AudioPolicy registration with `Could not connect mix, error: -3` (`AudioSystem.INVALID_OPERATION`). That is a headset audio-policy / audio-HAL route failure, not an ADB pairing-code problem.

SoundDeck 1.4.0 uses VirtuMic's documented `MIC` and `DEFAULT` presets, removes the extra `VOICE_COMMUNICATION` preset, and keeps the virtual microphone marked disconnected when the route is rejected. Changing the pairing code, port, or repeating the same shell-permission grant cannot create a missing or rejected system audio route.

Meta's public developer investigation says Horizon OS currently has no supported public SDK/API for injecting application-generated audio into the system microphone. Speaker Fallback only plays through normal media output. The physical headset microphone may or may not acoustically pick it up; voice-chat echo cancellation can suppress it, and acoustic playback can create echo or feedback. It is not represented as a connected virtual microphone and does not guarantee that other players hear the sound.

A CI build verifies source checks, JVM tests, compilation, and APK packaging. It cannot prove support for an audio route that the headset firmware rejects. Reliable system-microphone injection requires a Meta-supported API or a supported external audio input.

## Build

GitHub Actions reassembles and validates the six compressed source chunks in `source_parts/`, runs project checks and JVM unit tests, builds a debug APK, verifies its package metadata, and uploads `SoundDeckVR.apk`.

Open **Actions → Build SoundDeck VR APK** to inspect the latest run and download its artifact.

## Package information

- Package: `com.sounddeck.vr`
- Version: `1.4.0` (versionCode 6)
- Minimum Android API: 33
- Compile SDK: 37
- Target SDK: 34
