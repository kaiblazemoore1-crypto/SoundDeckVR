# VR Soundboard

A no-root soundboard for Quest-style Android headsets. Tap a button, a clip plays, and your
headset mic picks it up so people in VR chat hear it.

## How the audio reaches your mic (important)

Without root, an app cannot write audio directly into the microphone that other apps record from.
This app plays through the headset speakers at full volume and the mic hears it acoustically.
Works best without headphones. Quality is "speaker into mic", not studio clean.

## Get the APK from GitHub

1. Create a new GitHub repo and upload everything in this folder (keep `.github/workflows/build.yml`).
2. Open the **Actions** tab, wait for **Build APK** to go green, open the run, and download
   the **VRSoundboard-apk** artifact (a zip containing `app-debug.apk`).
3. Optional: push a tag (`git tag v1.0 && git push --tags`) and the APK is attached to a GitHub Release.

## Install and use ADB

Turn on Developer Mode for the headset, then:

```
adb install -r app-debug.apk
adb shell am start -n com.vrsoundboard/.MainActivity
```

Wireless: `adb tcpip 5555` once over USB, then `adb connect <headset-ip>:5555`.

Add your own clips (the app also has an "Add sounds" file picker):

```
adb push airhorn.mp3 /sdcard/Android/data/com.vrsoundboard/files/sounds/
```

Trigger sounds from your PC (handy for hotkeys while you're in VR):

```
adb shell am start-foreground-service -n com.vrsoundboard/.SoundService -a com.vrsoundboard.PLAY --es name "Airhorn"
adb shell am start-foreground-service -n com.vrsoundboard/.SoundService -a com.vrsoundboard.STOP_ALL
adb shell am start-foreground-service -n com.vrsoundboard/.SoundService -a com.vrsoundboard.QUIT
```

Optional: `adb shell pm grant com.vrsoundboard android.permission.POST_NOTIFICATIONS`

Apps show under **Unknown Sources** in the headset library.

Supported formats: wav, mp3, ogg, m4a, aac, flac, opus.
