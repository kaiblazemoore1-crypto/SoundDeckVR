#!/usr/bin/env python3
"""Apply SoundDeckVR's Quest loop-mode feature to the Android source archive."""
from pathlib import Path
import re
import sys

root = Path(sys.argv[1]).resolve()
matches = list(root.rglob("MainActivity.kt"))
if len(matches) != 1:
    raise SystemExit(f"Expected exactly one MainActivity.kt, found {len(matches)}")
activity = matches[0]
source = activity.read_text(encoding="utf-8")

if "private var loopEnabled = false" not in source:
    replacements = [
        (
            "    private var globalVolume = 0.85f\n",
            "    private var globalVolume = 0.85f\n    @Volatile private var loopEnabled = false\n",
        ),
        (
            "    private lateinit var favoriteButton: Button\n",
            "    private lateinit var favoriteButton: Button\n    private lateinit var loopButton: Button\n",
        ),
        (
            '        controlRow.addView(favoriteButton, LinearLayout.LayoutParams(dp(145), dp(46)).apply { leftMargin = dp(8) })\n'
            '        controlRow.addView(makeButton("STOP ALL", "#883C4C") { stopAll() }, LinearLayout.LayoutParams(dp(118), dp(46)).apply { leftMargin = dp(8) })\n',
            '        controlRow.addView(favoriteButton, LinearLayout.LayoutParams(dp(145), dp(46)).apply { leftMargin = dp(8) })\n'
            '        loopButton = makeButton("↻ LOOP OFF", "#29364A") {\n'
            '            loopEnabled = !loopEnabled\n'
            '            updateLoopButton()\n'
            '            renderPads()\n'
            '            toast(if (loopEnabled) "Loop mode enabled — sounds repeat until LOOP is turned off" else "Loop mode disabled — current play will finish")\n'
            '        }\n'
            '        controlRow.addView(loopButton, LinearLayout.LayoutParams(dp(112), dp(46)).apply { leftMargin = dp(8) })\n'
            '        controlRow.addView(makeButton("STOP ALL", "#883C4C") { stopAll() }, LinearLayout.LayoutParams(dp(118), dp(46)).apply { leftMargin = dp(8) })\n',
        ),
        ('                text = "TAP TO PLAY"\n', '                text = if (loopEnabled) "TAP TO LOOP" else "TAP TO PLAY"\n'),
        (
            "        updateFavoriteButton()\n    }\n\n    private fun playPad(pad: SoundPad) {",
            "        updateFavoriteButton()\n        updateLoopButton()\n    }\n\n    private fun playPad(pad: SoundPad) {",
        ),
        (
            "                    PcmAudioStreamer.stream(file, injectionTrack, playbackVolume)\n",
            "                    do {\n                        PcmAudioStreamer.stream(file, injectionTrack, playbackVolume)\n                    } while (loopEnabled)\n",
        ),
        (
            "    private fun updateFavoriteButton() {\n",
            '    private fun updateLoopButton() {\n'
            '        if (!::loopButton.isInitialized) return\n'
            '        loopButton.text = if (loopEnabled) "↻ LOOP ON" else "↻ LOOP OFF"\n'
            '        loopButton.background = rounded(if (loopEnabled) "#176B57" else "#29364A", 12)\n'
            '    }\n\n'
            '    private fun updateFavoriteButton() {\n',
        ),
    ]
    for old, new in replacements:
        if old not in source:
            raise SystemExit(f"Could not find expected MainActivity.kt insertion point: {old[:90]!r}")
        source = source.replace(old, new, 1)
    activity.write_text(source, encoding="utf-8")


# Add an in-app code + pairing-port prompt instead of the notification-only provider.
main_source = activity.read_text(encoding="utf-8")
pairing_provider_import = "import com.indidevs.android.adbeesh.pairing.AdbPairingCodeProvider"
if pairing_provider_import not in main_source:
    anchor = "import com.indidevs.android.adbeesh.pairing.AdbPairingWorkflow"
    if anchor not in main_source:
        raise SystemExit("Could not find ADBeesh pairing imports")
    main_source = main_source.replace(anchor, anchor + "\n" + pairing_provider_import, 1)
main_source = main_source.replace(
    "import com.indidevs.android.adbeesh.notifications.NotificationCodeProvider\n",
    ""
)
if "import kotlin.coroutines.resume" not in main_source:
    main_source = main_source.replace(
        "import kotlinx.coroutines.withContext",
        "import kotlinx.coroutines.withContext\nimport kotlin.coroutines.resume",
        1
    )

old_provider = ".withCodeProvider(NotificationCodeProvider(this@MainActivity))"
new_provider = ".withCodeProvider(SoundDeckManualPairingCodeProvider(this@MainActivity))"
if old_provider in main_source:
    main_source = main_source.replace(old_provider, new_provider, 1)
elif new_provider not in main_source:
    raise SystemExit("Could not find the existing NotificationCodeProvider call")

# The custom in-app dialog does not need notification permission to receive the code.
main_source, removed = re.subn(
    r"        if \(!alreadyElevated && Build\.VERSION\.SDK_INT >= 33 && checkSelfPermission\(Manifest\.permission\.POST_NOTIFICATIONS\) != PackageManager\.PERMISSION_GRANTED\) \{\n.*?        \}\n",
    "",
    main_source,
    count=1,
    flags=re.DOTALL
)

main_source = main_source.replace(
    '"3. Tap Pair device with pairing code.\\n\\n" +',
    '"3. Tap Pair device with pairing code and leave that screen open.\\n" +'
)
main_source = main_source.replace(
    '"4. Enter the six-digit code in the SoundDeck pairing notification.\\n\\n" +',
    '"4. Enter the pairing port and six-digit code directly in SoundDeck. The port must match the one detected from Wireless Debugging.\\n\\n" +'
)

provider_class = r"""

/**
 * VR-native replacement for ADBeesh's mobile notification code prompt.
 *
 * ADBeesh still performs the same mDNS discovery, TLS pairing and authenticated
 * ADB handshake as the mobile build. This provider replaces only the code-entry
 * UI: a large numeric keypad can be operated with Quest controllers, without
 * opening the Android notification shade or relying on the system keyboard.
 */
private class SoundDeckManualPairingCodeProvider(
    private val activity: Activity
) : AdbPairingCodeProvider {
    override suspend fun provideCode(sessionId: String, port: Int): String? {
        return withContext(Dispatchers.Main.immediate) {
            kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
                if (activity.isFinishing || activity.isDestroyed) {
                    continuation.resume(null)
                    return@suspendCancellableCoroutine
                }

                val density = activity.resources.displayMetrics.density
                fun dp(value: Int): Int = (value * density).toInt()
                fun cardBackground(selected: Boolean): GradientDrawable =
                    GradientDrawable().apply {
                        setColor(if (selected) Color.rgb(28, 83, 79) else Color.rgb(22, 35, 53))
                        cornerRadius = dp(12).toFloat()
                        setStroke(
                            dp(2),
                            if (selected) Color.rgb(98, 230, 197) else Color.rgb(66, 86, 110)
                        )
                    }

                var enteredPort = port.toString()
                var enteredCode = ""
                var editingPort = false

                val content = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(18), dp(12), dp(18), dp(12))
                }

                val instructions = TextView(activity).apply {
                    text = "Quest Wireless Debugging found a pairing service. Enter the port shown by Quest, then enter the six-digit pairing code. Use the large buttons with your VR controllers."
                    textSize = 17f
                    setTextColor(Color.rgb(205, 218, 235))
                    gravity = Gravity.CENTER
                    setPadding(dp(4), 0, dp(4), dp(12))
                }
                content.addView(
                    instructions,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )

                val fieldRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }

                val portButton = Button(activity)
                val codeButton = Button(activity)
                fun refreshFields() {
                    portButton.text = "PAIRING PORT\n" + enteredPort
                    codeButton.text = "SIX-DIGIT CODE\n" +
                        if (enteredCode.isEmpty()) "------" else enteredCode
                    portButton.background = cardBackground(editingPort)
                    codeButton.background = cardBackground(!editingPort)
                }

                portButton.apply {
                    textSize = 18f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    setOnClickListener {
                        editingPort = true
                        refreshFields()
                    }
                }
                codeButton.apply {
                    textSize = 18f
                    isAllCaps = false
                    setTextColor(Color.WHITE)
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    setOnClickListener {
                        editingPort = false
                        refreshFields()
                    }
                }
                fieldRow.addView(
                    portButton,
                    LinearLayout.LayoutParams(0, dp(78), 1f).apply { rightMargin = dp(6) }
                )
                fieldRow.addView(
                    codeButton,
                    LinearLayout.LayoutParams(0, dp(78), 1f).apply { leftMargin = dp(6) }
                )
                content.addView(
                    fieldRow,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { bottomMargin = dp(12) }
                )

                val detectedPort = TextView(activity).apply {
                    text = "PAIRING SERVICE DETECTED ON PORT " + port +
                        "\nADBeesh will pair with the discovered Quest service."
                    textSize = 14f
                    setTextColor(Color.rgb(148, 171, 197))
                    gravity = Gravity.CENTER
                    setPadding(0, 0, 0, dp(8))
                }
                content.addView(detectedPort)

                val keypad = GridLayout(activity).apply {
                    columnCount = 3
                    alignmentMode = GridLayout.ALIGN_BOUNDS
                    useDefaultMargins = false
                }

                fun updateField(value: String) {
                    if (editingPort) {
                        if (value.length <= 5) enteredPort = value
                    } else {
                        if (value.length <= 6) enteredCode = value
                    }
                    refreshFields()
                }

                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "CLEAR")
                keys.forEach { key ->
                    val button = Button(activity).apply {
                        text = key
                        textSize = if (key.length > 1) 17f else 25f
                        isAllCaps = false
                        setTextColor(Color.WHITE)
                        background = cardBackground(false)
                        setOnClickListener {
                            val current = if (editingPort) enteredPort else enteredCode
                            when (key) {
                                "⌫" -> updateField(current.dropLast(1))
                                "CLEAR" -> updateField("")
                                else -> updateField(current + key)
                            }
                        }
                    }
                    val params = GridLayout.LayoutParams().apply {
                        width = dp(178)
                        height = dp(66)
                        setMargins(dp(5), dp(5), dp(5), dp(5))
                    }
                    keypad.addView(button, params)
                }
                content.addView(
                    keypad,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply {
                            gravity = Gravity.CENTER_HORIZONTAL
                            bottomMargin = dp(8)
                        }
                )

                val errorLabel = TextView(activity).apply {
                    textSize = 15f
                    setTextColor(Color.rgb(255, 150, 130))
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, dp(4))
                }
                content.addView(
                    errorLabel,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )

                val dialog = AlertDialog.Builder(activity)
                    .setTitle("PAIR SOUNDDECK WITH QUEST")
                    .setView(content)
                    .setNegativeButton("CANCEL", null)
                    .setPositiveButton("PAIR", null)
                    .create()

                refreshFields()
                dialog.setOnShowListener {
                    dialog.window?.setLayout(
                        dp(620),
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val portValue = enteredPort.toIntOrNull()
                        when {
                            portValue == null || portValue !in 1..65535 -> {
                                editingPort = true
                                refreshFields()
                                errorLabel.text = "Enter a valid pairing port."
                            }
                            portValue != port -> {
                                editingPort = true
                                refreshFields()
                                errorLabel.text = "Quest pairing port detected: " + port +
                                    ". Enter that exact port."
                            }
                            !enteredCode.matches(Regex("\\d{6}")) -> {
                                editingPort = false
                                refreshFields()
                                errorLabel.text = "Enter all six digits of the pairing code."
                            }
                            else -> {
                                errorLabel.text = ""
                                if (continuation.isActive) continuation.resume(enteredCode)
                                dialog.dismiss()
                            }
                        }
                    }
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
                        if (continuation.isActive) continuation.resume(null)
                        dialog.dismiss()
                    }
                }
                dialog.setOnCancelListener {
                    if (continuation.isActive) continuation.resume(null)
                }
                continuation.invokeOnCancellation {
                    activity.runOnUiThread {
                        if (dialog.isShowing) dialog.dismiss()
                    }
                }
                dialog.show()
            }
        }
    }
}
"""
if "private class SoundDeckManualPairingCodeProvider" not in main_source:
    main_source = main_source.rstrip() + "\n" + provider_class + "\n"

activity.write_text(main_source, encoding="utf-8")



# Match the mobile playback pipeline while keeping the headset-oriented VR UI.
main_source = activity.read_text(encoding="utf-8")
main_source = main_source.replace(
    "import kotlinx.coroutines.cancel\n",
    "import kotlinx.coroutines.cancel\nimport kotlinx.coroutines.async\nimport kotlinx.coroutines.coroutineScope\n",
    1
)
main_source = main_source.replace(
    "    private var globalVolume = 0.85f\n    @Volatile private var loopEnabled = false\n",
    "    @Volatile private var globalVolume = 4.0f\n" +
    "    @Volatile private var outputVolume = 0.85f\n" +
    "    @Volatile private var loopEnabled = false\n",
    1
)

old_volume_listener = """            max = 100
            progress = 85
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(98, 230, 197))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(98, 230, 197))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    globalVolume = progress / 100f
                    __OLD_LABEL__
                }
"""
old_volume_listener = old_volume_listener.replace("__OLD_LABEL__", 'volumeLabel.text = "MASTER  ' + '$' + '{progress}%"')
new_volume_listener = """            max = 1000
            progress = 850
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(98, 230, 197))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(98, 230, 197))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    // Keep the 4x PCM boost active, and change tracks already in flight.
                    globalVolume = 4.0f
                    outputVolume = progress / 1000f
                    activeTracks.toList().forEach { track ->
                        try { track.setVolume(outputVolume) } catch (_: Exception) { }
                    }
                    volumeLabel.text = "MASTER  " + progress + " / 1000  •  LIVE VOLUME • UP TO 4X BOOST"
                }
"""
if old_volume_listener in main_source:
    main_source = main_source.replace(old_volume_listener, new_volume_listener, 1)
elif "UP TO 4X BOOST" not in main_source:
    raise SystemExit("Could not find VR master volume slider to adapt it to mobile controls")

# The synchronized set must be locked while creating an iterator snapshot.
# Audio playback jobs add/remove tracks from IO dispatchers while the UI slider
# can update volume on the main thread.
track_snapshot_old = "                    activeTracks.toList().forEach { track ->\\n"
track_snapshot_new = (
    "                    val activeTrackSnapshot = synchronized(activeTracks) { activeTracks.toList() }\\n"
    "                    activeTrackSnapshot.forEach { track ->\\n"
)
if track_snapshot_old in main_source:
    main_source = main_source.replace(track_snapshot_old, track_snapshot_new, 1)
elif "val activeTrackSnapshot = synchronized(activeTracks)" not in main_source:
    raise SystemExit("Could not find the active AudioTrack volume-update loop")

speaker_playback = r"""
    private fun createSpeakerPlaybackTrack(): AudioTrack {
        val sampleRate = 48_000
        val minimumBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minimumBuffer <= 0) {
            throw IllegalStateException("Android could not create a speaker audio buffer: " + minimumBuffer)
        }
        val attributes = android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        return AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimumBuffer * 2, 16 * 1024))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun playPad(pad: SoundPad) {
        val file = File(filesDir, "sounds/" + pad.fileName)
        if (!file.isFile || file.length() <= 0L) {
            toast("Sound file is missing or empty")
            return
        }

        // Speaker playback is independent from Wireless Debugging. When the
        // virtual microphone is connected, mirror the same sound to both routes.
        val handle = virtualMicHandle
        val job = appScope.launch {
            var speakerTrack: AudioTrack? = null
            var microphoneTrack: AudioTrack? = null
            try {
                val localTrack = withContext(Dispatchers.IO) { createSpeakerPlaybackTrack() }
                speakerTrack = localTrack
                activeTracks.add(localTrack)
                localTrack.setVolume(outputVolume)
                localTrack.play()

                if (handle != null) {
                    microphoneTrack = try {
                        withContext(Dispatchers.IO) { handle.createManualTrack() }
                    } catch (error: Exception) {
                        toast("Playing in the headset; microphone route failed: " + (error.message ?: "unknown error"))
                        null
                    }
                    microphoneTrack?.let { track ->
                        activeTracks.add(track)
                        track.setVolume(outputVolume)
                        track.play()
                    }
                    if (microphoneTrack == null) {
                        toast("Playing in the headset. Reconnect the virtual microphone to send sounds to voice chat.")
                    }
                }

                do {
                    coroutineScope {
                        val speakerPlayback = async(Dispatchers.IO) {
                            PcmAudioStreamer.stream(file, localTrack) { globalVolume }
                        }
                        val microphonePlayback = microphoneTrack?.let { track ->
                            async(Dispatchers.IO) {
                                PcmAudioStreamer.stream(file, track) { globalVolume }
                            }
                        }
                        speakerPlayback.await()
                        microphonePlayback?.await()
                    }
                } while (loopEnabled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                toast("Sound playback failed: " + (error.message ?: "unknown error"))
            } finally {
                listOfNotNull(speakerTrack, microphoneTrack).forEach { activeTrack ->
                    activeTracks.remove(activeTrack)
                    withContext(Dispatchers.IO) {
                        try {
                            if (activeTrack.playState == AudioTrack.PLAYSTATE_PLAYING) activeTrack.stop()
                        } catch (_: Exception) { }
                        try { activeTrack.flush() } catch (_: Exception) { }
                        try { activeTrack.release() } catch (_: Exception) { }
                    }
                }
            }
        }
        playbackJobs.add(job)
        job.invokeOnCompletion { appScope.launch { playbackJobs.remove(job) } }
    }
"""
play_start = main_source.index("    private fun playPad(pad: SoundPad) {")
play_end = main_source.index("    private fun stopAll(", play_start)
main_source = main_source[:play_start] + speaker_playback + "\n" + main_source[play_end:]
main_source = main_source.replace(
    'if (showMessage) toast("All microphone sounds stopped")',
    'if (showMessage) toast("All sounds stopped")',
    1
)
activity.write_text(main_source, encoding="utf-8")

pcm_files = list(root.rglob("PcmAudioStreamer.kt"))
if len(pcm_files) != 1:
    raise SystemExit(f"Expected one PcmAudioStreamer.kt, found {len(pcm_files)}")
pcm_file = pcm_files[0]
pcm = pcm_file.read_text(encoding="utf-8")
pcm = pcm.replace(
    "suspend fun stream(file: File, track: AudioTrack, volume: Float)",
    "suspend fun stream(file: File, track: AudioTrack, volume: () -> Float)"
)
pcm = pcm.replace(
    "        volume: Float\n    ) {",
    "        volume: () -> Float\n    ) {",
    1
)
pcm = pcm.replace(
    "volume = volume.coerceIn(0f, 1f)",
    "volume = volume().coerceIn(0f, 4f)"
)
pcm = pcm.replace(
    "convertToTargetPcm(bytes, rate, channels, encoding, volume)",
    "convertToTargetPcm(bytes, rate, channels, encoding, volume().coerceIn(0f, 4f))"
)

# A blocking AudioTrack write can transiently return zero. Yield instead of
# busy-spinning so Stop All and other coroutines remain responsive.
zero_write_old = "            if (written == 0) continue\\n"
zero_write_new = (
    "            if (written == 0) {\\n"
    "                kotlinx.coroutines.yield()\\n"
    "                continue\\n"
    "            }\\n"
)
if zero_write_old in pcm:
    pcm = pcm.replace(zero_write_old, zero_write_new, 1)
elif "kotlinx.coroutines.yield()" not in pcm:
    raise SystemExit("Could not find the AudioTrack zero-write handler")
if "suspend fun stream(file: File, track: AudioTrack, volume: () -> Float)" not in pcm:
    raise SystemExit("Could not update PCM stream volume provider")
if "volume: () -> Float" not in pcm:
    raise SystemExit("Could not update raw PCM volume provider")
if "volume = volume().coerceIn(0f, 4f)" not in pcm:
    raise SystemExit("Could not update decoded audio gain")
if "encoding, volume().coerceIn(0f, 4f)" not in pcm:
    raise SystemExit("Could not update raw PCM audio gain")
pcm_file.write_text(pcm, encoding="utf-8")



# VirtuMic-compatible audio source presets.
# VirtuMic Core's documented integration uses MIC + DEFAULT. VOICE_COMMUNICATION
# capture has additional policy restrictions on Android and can make a combined
# loopback policy fail registration on devices such as Quest.
main_source = activity.read_text(encoding="utf-8")
preset_pattern = (
    r"presets\s*=\s*intArrayOf\(\s*"
    r"MediaRecorder\.AudioSource\.MIC\s*,\s*"
    r"MediaRecorder\.AudioSource\.DEFAULT\s*,\s*"
    r"MediaRecorder\.AudioSource\.VOICE_COMMUNICATION\s*"
    r"\)"
)
main_source, preset_replacements = re.subn(
    preset_pattern,
    "presets = intArrayOf(\\n                        MediaRecorder.AudioSource.MIC,\\n                        MediaRecorder.AudioSource.DEFAULT\\n                    )",
    main_source,
    count=1
)
if preset_replacements == 0 and "MediaRecorder.AudioSource.VOICE_COMMUNICATION" in main_source:
    raise SystemExit("Found VOICE_COMMUNICATION but could not safely replace the VirtuMic preset block")

# Distinguish an ADB pairing failure from an AudioPolicy registration rejection.
main_source = main_source.replace(
    "Successful connection only means the VirtuMic engine started; it does not guarantee that every Quest game selects the virtual input.",
    "An AudioPolicy registration error (-1) happens after the ADB pairing step. Check that no other app is holding a Shellom or ADB instrumentation session, then restart the Quest and try again. Changing the pairing code or port will not fix an AudioPolicy registration failure. Even a successful registration does not guarantee every game selects the virtual input."
)

activity.write_text(main_source, encoding="utf-8")



# Capture the exact Quest AudioPolicy rejection reason over the already-paired
# Wireless ADB channel. AudioManager returns only generic ERROR (-1) to VirtuMic.
main_source = activity.read_text(encoding="utf-8")

if "private suspend fun collectAudioPolicyDiagnostics" not in main_source:
    main_source = main_source.replace(
        "            var newlyDeployedHandle: VMicHandle? = null\n",
        "            var newlyDeployedHandle: VMicHandle? = null\n" +
        "            var pairingForDiagnostics: AdbPairing? = null\n",
        1
    )

pairing_assignment = "                    ).also { adbPairing = it }\n"
if pairing_assignment in main_source:
    main_source = main_source.replace(
        pairing_assignment,
        pairing_assignment + "                    pairingForDiagnostics = pairing\n",
        1
    )
elif "pairingForDiagnostics = pairing" not in main_source:
    raise SystemExit("Could not find ADBeesh pairing assignment for diagnostics")

main_source = main_source.replace(
    "            } catch (error: Exception) {\n                withContext(Dispatchers.IO) {",
    "            } catch (error: Exception) {\n" +
    "                val audioDiagnostics = collectAudioPolicyDiagnostics(pairingForDiagnostics ?: adbPairing, session)\n" +
    "                withContext(Dispatchers.IO) {",
    1
)

old_dialog = """                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Couldn't connect the virtual microphone")
                    .setMessage(
                        (error.message ?: error.javaClass.simpleName) +
                            "\\n\\nCheck Wireless Debugging, the pairing notification, and Android 13+ support. This method uses ADB shell identity, not root. An AudioPolicy registration error (-1) happens after the ADB pairing step. Check that no other app is holding a Shellom or ADB instrumentation session, then restart the Quest and try again. Changing the pairing code or port will not fix an AudioPolicy registration failure. Even a successful registration does not guarantee every game selects the virtual input."
                    )
                    .setPositiveButton("OK", null)
                    .show()
"""
new_dialog = """                val errorMessage =
                    (error.message ?: error.javaClass.simpleName) +
                        "\\n\\nWireless debugging and pairing are separate from Android AudioPolicy registration. " +
                        "This build collected the Quest permissions and AudioPolicy log entries below. " +
                        "A successful ADB connection does not by itself prove that the virtual mic was registered." +
                        "\\n\\nQuest audio diagnostics:\\n" + audioDiagnostics
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Couldn't connect the virtual microphone")
                    .setMessage(errorMessage)
                    .setNeutralButton("COPY DETAILS") { _, _ ->
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("SoundDeck VR diagnostics", errorMessage))
                        toast("Quest diagnostics copied")
                    }
                    .setPositiveButton("OK", null)
                    .show()
"""
if old_dialog in main_source:
    main_source = main_source.replace(old_dialog, new_dialog, 1)
elif "Quest diagnostics copied" not in main_source:
    raise SystemExit("Could not locate current virtual microphone error dialog")

diagnostic_method = r"""
    /**
     * Retrieves system audio-policy rejection logs using the paired ADB shell.
     * The regular app process cannot read protected system log buffers, but the
     * already-authorized wireless ADB shell can. Only audio-policy/permission
     * lines are shown; pairing keys and pairing codes are never included.
     */
    private suspend fun collectAudioPolicyDiagnostics(
        pairing: AdbPairing?,
        previousSession: com.indidevs.android.adbeesh.runtime.AdbSession?
    ): String = withContext(Dispatchers.IO) {
        var diagnosticSession = previousSession?.takeIf {
            runCatching { it.isAlive() }.getOrDefault(false)
        }
        val openedHere: Boolean
        if (diagnosticSession == null && pairing != null) {
            diagnosticSession = runCatching {
                pairing.openSession(timeoutMs = 7_000L)
            }.getOrNull()
            openedHere = diagnosticSession != null
        } else {
            openedHere = false
        }

        val activeSession = diagnosticSession
        if (activeSession == null) {
            return@withContext buildString {
                append("Android: ").append(Build.VERSION.RELEASE)
                append(" (API ").append(Build.VERSION.SDK_INT).append("), ")
                append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                append("ADB diagnostics unavailable: could not reopen the paired wireless session.")
                append("\nThe previous session may have closed after Shellom adopted its identity.")
            }
        }

        try {
            val shellId = runCatching { activeSession.shell("id").output.trim() }
                .getOrDefault("unavailable")
            val modifyPermission = runCatching {
                activeSession.shell("pm check-permission android.permission.MODIFY_AUDIO_ROUTING com.android.shell").output.trim()
            }.getOrDefault("unavailable")
            val capturePermission = runCatching {
                activeSession.shell("pm check-permission android.permission.CAPTURE_AUDIO_OUTPUT com.android.shell").output.trim()
            }.getOrDefault("unavailable")

            val logOutput = runCatching {
                activeSession.shell("logcat -d -t 900").output
            }.getOrDefault("")
            val relevantLines = logOutput.lineSequence()
                .filter { line ->
                    line.contains("AudioPolicy", ignoreCase = true) ||
                    line.contains("registerAudioPolicy", ignoreCase = true) ||
                    line.contains("MODIFY_AUDIO_ROUTING", ignoreCase = true) ||
                    line.contains("CAPTURE_AUDIO_OUTPUT", ignoreCase = true) ||
                    line.contains("permission denied", ignoreCase = true) ||
                    line.contains("Permission Denial", ignoreCase = true) ||
                    line.contains("AS.AudioService", ignoreCase = true)
                }
                .toList()
                .takeLast(18)

            buildString {
                append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                append("Android: ").append(Build.VERSION.RELEASE)
                    .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
                append("ADB identity: ").append(shellId).append('\n')
                append("Shell MODIFY_AUDIO_ROUTING: ").append(modifyPermission).append('\n')
                append("Shell CAPTURE_AUDIO_OUTPUT: ").append(capturePermission).append('\n')
                append("Shellom status: ").append(shellProvider?.status?.value?.name ?: "not available").append('\n')
                if (relevantLines.isEmpty()) {
                    append("AudioPolicy log: no matching entries were exposed in the recent system log buffer.")
                } else {
                    append("Recent AudioPolicy log entries:\n")
                    relevantLines.forEach { append(it).append('\n') }
                }
            }
        } finally {
            if (openedHere) {
                runCatching { activeSession.close() }
            }
        }
    }

"""
if "private suspend fun collectAudioPolicyDiagnostics" not in main_source:
    method_anchor = "    private fun updateMicrophoneStatus(message: String, connected: Boolean) {"
    if method_anchor not in main_source:
        raise SystemExit("Could not find insertion point for Quest diagnostic helper")
    main_source = main_source.replace(method_anchor, diagnostic_method + method_anchor, 1)

activity.write_text(main_source, encoding="utf-8")


gradle_files = list(root.rglob("app/build.gradle.kts"))
if len(gradle_files) == 1:
    gradle = gradle_files[0]
    text = gradle.read_text(encoding="utf-8")
    text = re.sub(r"versionCode\s*=\s*\d+", "versionCode = 9", text, count=1)
    text = re.sub(r'versionName\s*=\s*"[^"]+"', 'versionName = "1.2.6"', text, count=1)
    gradle.write_text(text, encoding="utf-8")

readme = root / "README.md"
if readme.exists():
    text = readme.read_text(encoding="utf-8")
    note = (
        "\n## Loop mode\n\n"
        "Toggle LOOP ON, then tap a sound to repeat it continuously. Switch LOOP OFF "
        "to let the current play finish without another repeat. STOP ALL stops playback immediately.\n"
    )
    if "## Loop mode" not in text:
        text = text.rstrip() + "\n" + note
    pairing_note = (
        "\n## Pairing with a code and port\n\n"
        "Open Quest Settings > Developer Options > Wireless Debugging > Pair device with pairing code. "
        "Enter the pairing port shown by Quest and the six-digit code in SoundDeck's in-app pairing dialog. "
        "The entered pairing port is checked against the local Wireless Debugging service discovered by ADBeesh. "
        "After pairing, the authenticated ADB session is opened by ADBeesh.\n"
    )
    if "## Pairing with a code and port" not in text:
        text = text.rstrip() + "\n" + pairing_note
    readme.write_text(text, encoding="utf-8")

print("Loop mode patch applied (or already present).")
