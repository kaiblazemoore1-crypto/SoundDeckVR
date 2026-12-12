# Build SoundDeck VR into an APK with GitHub Actions

You do not need Android Studio or a computer with the Android SDK installed. GitHub's cloud runner builds the APK.

## 1. Create a GitHub repository

1. Sign in at https://github.com.
2. Create a new repository, for example `SoundDeckVR`.
3. Choose **Add file → Upload files**.
4. Open this project folder and upload its contents to the repository root. Make sure `.github/workflows/build-apk.yml` is included. Do not upload only the ZIP file; GitHub must see the project files and workflow separately.
5. Commit the files to the `main` branch.

## 2. Start the build

The workflow starts automatically after a push to `main`. You can also run it manually:

1. Open the repository on GitHub.
2. Select **Actions**.
3. Select **Build SoundDeck VR APK**.
4. Select **Run workflow**, choose `main`, then press **Run workflow**.
5. Open the completed workflow run.

## 3. Download the APK

At the bottom of the completed run, find **Artifacts** and download `SoundDeckVR-debug-apk`. Extract the downloaded artifact ZIP. It contains the APK, normally named `app-debug.apk`.

## Notes

- This workflow produces a **debug APK** for testing/sideloading. It is not a Play Store release build and is not a signed production release.
- The APK has not been compiled or tested on a physical Meta Quest headset yet. A successful cloud build confirms compilation, not that every Quest overlay behavior works on-device.
- This app's current sound playback is through the headset's normal audio output. It does not inject sound into another app's voice-chat microphone.
- The project uses Android Gradle Plugin 8.7.3, Gradle 8.9, Java 17, and Android SDK 35.
