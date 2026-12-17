# SoundDeck VR

SoundDeck VR is a standalone Android/Meta Quest soundboard. It plays files through the selected Android audio output, supports multiple simultaneous clips, and includes a loop toggle that repeats each played clip until loop is disabled.

## Quest microphone limitation

Horizon OS does not currently expose a public SDK/API that lets a normal standalone app inject generated audio into the system microphone. The former MicInjector attempted to register a privileged Android AudioPolicy and therefore failed on a standard retail Quest. ADB pairing does not grant the app the missing system permission.

Meta tracks the requested capability here:
https://developers.meta.com/vr/support/investigations/38532493279683304/

## Getting soundboard audio into voice chat

For standalone Quest 3, the practical supported route is an external USB-C audio interface or mixer that:
- is recognized by Quest as an external USB microphone;
- exposes a USB audio playback output to Android apps; and
- has hardware loopback/mix-back that sends USB playback into its USB microphone input.

A plain USB microphone or a basic USB audio adapter without hardware loopback will not do this.

1. Connect the compatible interface/mixer to the Quest USB-C port.
2. In Quest Settings, enable **External Microphone** under Experimental settings and select the interface.
3. Open SoundDeck VR and choose the same interface from **Audio output**.
4. Enable the interface's hardware loopback/USB-return mix and blend the soundboard with the real microphone input. Start with a low loopback level to avoid feedback.

Quest's external-microphone feature is device/OS dependent; Meta documented it for Quest 3:
https://www.meta.com/blog/meta-quest-v64-update-passthrough-improvements-external-microphones/

## Build

GitHub Actions builds the APK using Gradle 8.7, Android Gradle Plugin 8.6.1, Kotlin 2.0.21, and Java 17.
