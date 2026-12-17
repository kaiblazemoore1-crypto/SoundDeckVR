package com.vrsoundboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {
    companion object {
        private const val REQUEST_PICK_SOUNDS = 42
        private const val PREFS = "sounddeck_settings"
        private const val PREF_LOOP = "loop_enabled"
        private const val PREF_OUTPUT_ID = "output_device_id"
        private const val PREF_OUTPUT_NAME = "output_device_name"
    }

    private lateinit var grid: GridLayout
    private lateinit var status: TextView
    private lateinit var loopButton: Button
    private lateinit var outputButton: Button
    private lateinit var rootStatus: TextView

    private val audioManager: AudioManager
        get() = getSystemService(AudioManager::class.java)
    private val prefs
        get() = getSharedPreferences(PREFS, MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(18, 18, 22)) }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(24))
        }
        scroll.addView(column)

        column.addView(TextView(this).apply {
            text = "SoundDeck VR"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
        })
        column.addView(TextView(this).apply {
            text = "Play sounds through the Quest or a selected USB audio output. Loop repeats the sound until you turn it off."
            setTextColor(Color.LTGRAY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, dp(8), 0, dp(12))
        })

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(actionButton("Add sounds") { pickSounds() })
        controls.addView(actionButton("Refresh") { refresh() })
        controls.addView(actionButton("Stop all") { sendToService(SoundService.ACTION_STOP_ALL) })
        controls.addView(actionButton("Max volume") { maxVolume() })
        column.addView(controls)

        val audioControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        outputButton = actionButton("Audio output") { chooseOutputDevice() }
        loopButton = actionButton("Loop: OFF") { toggleLoop() }
        audioControls.addView(outputButton)
        audioControls.addView(loopButton)
        column.addView(audioControls)

        column.addView(actionButton("How to send sounds into voice chat") {
            showVoiceChatHelp()
        }.apply { setPadding(dp(8), dp(6), dp(8), dp(6)) })

        column.addView(actionButton("How to send sounds into voice chat") {
            showVoiceChatHelp()
        }.apply { setPadding(dp(8), dp(6), dp(8), dp(6)) })

        val rootControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        rootControls.addView(actionButton("Open ReLapse Rooter") { openRelapseRooter() })
        rootControls.addView(actionButton("Check Root") { checkRootStatus() })
        column.addView(rootControls)

        rootStatus = TextView(this).apply {
            text = "Root status: not checked. Use ReLapse separately, then return here and tap Check Root."
            setTextColor(Color.rgb(190, 205, 220))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(6), 0, dp(8))
        }
        column.addView(rootStatus)

        status = TextView(this).apply {
            setTextColor(Color.rgb(190, 205, 220))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(12), 0, dp(12))
        }
        column.addView(status)
        grid = GridLayout(this).apply { columnCount = 3 }
        column.addView(grid)
        setContentView(scroll)
        refresh()
        updateControls()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        updateControls()
    }

    private fun refresh() {
        SoundLibrary.ensureDefaults(this)
        if (!::grid.isInitialized) return
        grid.removeAllViews()
        for (file in SoundLibrary.list(this)) {
            val button = Button(this).apply {
                text = file.nameWithoutExtension
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.rgb(57, 73, 171))
                setOnClickListener { sendToService(SoundService.ACTION_PLAY, file.name) }
                setOnLongClickListener { confirmDelete(file); true }
            }
            val params = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            )
            params.width = 0
            params.height = dp(104)
            params.setMargins(dp(5), dp(5), dp(5), dp(5))
            grid.addView(button, params)
        }
        updateStatus()
    }

    private fun updateControls() {
        if (!::loopButton.isInitialized) return
        loopButton.text = if (prefs.getBoolean(PREF_LOOP, false)) "Loop: ON" else "Loop: OFF"
        val savedId = prefs.getInt(PREF_OUTPUT_ID, -1)
        val savedName = prefs.getString(PREF_OUTPUT_NAME, null)
        outputButton.text = if (savedId < 0) "Output: Quest default" else "Output: " + (savedName ?: "USB audio")
        updateStatus()
    }

    private fun updateStatus() {
        if (!::status.isInitialized) return
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val savedId = prefs.getInt(PREF_OUTPUT_ID, -1)
        val available = savedId < 0 || devices.any { it.id == savedId }
        val outputName = if (savedId < 0) "Quest system default"
            else prefs.getString(PREF_OUTPUT_NAME, "USB audio") ?: "USB audio"
        val warning = if (available) "" else " (disconnected; system default will be used)"
        val loopState = if (prefs.getBoolean(PREF_LOOP, false)) "ON" else "OFF"
        status.text = "${SoundLibrary.list(this).size} sounds  |  Loop: $loopState\n" +
            "Output: $outputName$warning\n" +
            "Available output devices: ${devices.size}\n" +
            "Quest does not allow this app to inject audio into the built-in mic. Use a USB audio mixer with hardware loopback for voice chat."
    }

    private fun chooseOutputDevice() {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        val labels = mutableListOf("Quest system default")
        labels.addAll(devices.map { deviceLabel(it) })
        val ids = mutableListOf(-1)
        ids.addAll(devices.map { it.id })

        AlertDialog.Builder(this)
            .setTitle("Choose soundboard audio output")
            .setItems(labels.toTypedArray()) { _, which ->
                val id = ids[which]
                val name = labels[which]
                prefs.edit().putInt(PREF_OUTPUT_ID, id).putString(PREF_OUTPUT_NAME, name).apply()
                sendToService(SoundService.ACTION_SET_OUTPUT, intValue = id)
                updateControls()
                Toast.makeText(this, "Audio output: $name", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deviceLabel(device: AudioDeviceInfo): String {
        val name = device.productName?.toString()?.trim().orEmpty()
        val type = when (device.type) {
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB audio device"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
            AudioDeviceInfo.TYPE_LINE_ANALOG -> "Analog line output"
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital line output"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth audio"
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth headset"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Quest speakers"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            AudioDeviceInfo.TYPE_HDMI -> "HDMI audio"
            else -> "Audio device type ${device.type}"
        }
        return if (name.isBlank()) type else "$name ($type)"
    }

    private fun toggleLoop() {
        val enabled = !prefs.getBoolean(PREF_LOOP, false)
        prefs.edit().putBoolean(PREF_LOOP, enabled).apply()
        sendToService(SoundService.ACTION_SET_LOOP, boolValue = enabled)
        updateControls()
        Toast.makeText(
            this,
            if (enabled) "Loop enabled: sounds repeat until Loop is turned off" else "Loop disabled",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showVoiceChatHelp() {
        AlertDialog.Builder(this)
            .setTitle("Getting SoundDeck into VR voice chat")
            .setMessage(
                "A normal Quest app cannot inject its playback into the built-in microphone. " +
                "The old virtual-mic connection tried a restricted Android system permission, so it will fail on a standard standalone headset.\n\n" +
                "For standalone Quest 3, use a USB-C audio interface or mixer that supports HARDWARE LOOPBACK and exposes that mixed signal as a USB microphone.\n\n" +
                "1. Connect the interface to the Quest USB-C port.\n" +
                "2. In Quest Settings, enable External Microphone under Experimental settings and select the interface.\n" +
                "3. In SoundDeck, choose that same interface under Audio output.\n" +
                "4. On the interface, enable its hardware USB playback/loopback-to-mic mix and blend your real mic with the soundboard.\n\n" +
                "A plain USB microphone or a basic USB audio adapter without loopback is not enough. Keep the loopback level low to prevent feedback."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    private fun openRelapseRooter() {
        val launchIntent = packageManager.getLaunchIntentForPackage("dev.verlari.relapse")
        if (launchIntent == null) {
            AlertDialog.Builder(this)
                .setTitle("ReLapse is not installed")
                .setMessage(
                    "Install and verify the ReLapse APK separately first. SoundDeck does not bundle its kernel exploit. " +
                    "After ReLapse is installed, return here, tap Open ReLapse Rooter, use its ROOT THIS BOOT control, " +
                    "then come back and tap Check Root."
                )
                .setPositiveButton("OK", null)
                .show()
            return
        }

        try {
            startActivity(launchIntent)
        } catch (error: Exception) {
            AlertDialog.Builder(this)
                .setTitle("Could not open ReLapse")
                .setMessage(error.localizedMessage ?: "Android could not launch ReLapse.")
                .setPositiveButton("OK", null)
                .show()
        }
    }

    private fun checkRootStatus() {
        if (!::rootStatus.isInitialized) return
        rootStatus.text = "Checking whether ReLapse granted SoundDeck root access..."
        Thread {
            var output = ""
            var exitCode = -1
            var failure: String? = null
            try {
                val process = ProcessBuilder("su", "-c", "id -u")
                    .redirectErrorStream(true)
                    .start()
                output = process.inputStream.bufferedReader().use { it.readText().trim() }
                exitCode = process.waitFor()
            } catch (error: Exception) {
                failure = error.localizedMessage ?: error.javaClass.simpleName
            }

            val resultText = when {
                failure != null ->
                    "Root status: not available. $failure. ReLapse must complete its root step and grant SoundDeck permission."
                exitCode == 0 && output.lines().lastOrNull()?.trim() == "0" ->
                    "Root status: VERIFIED (uid 0). This confirms root permission only; microphone injection is not yet proven or enabled."
                else ->
                    "Root status: NOT VERIFIED. su returned: ${output.ifBlank { "no response" }}. Open ReLapse, complete its root step, approve SoundDeck if prompted, then check again."
            }

            runOnUiThread {
                rootStatus.text = resultText
                Toast.makeText(
                    this,
                    if (resultText.contains("VERIFIED (uid 0)")) "Root permission verified" else "Root not verified",
                    Toast.LENGTH_LONG
                ).show()
            }
        }.start()
    }

    private fun sendToService(
        action: String,
        name: String? = null,
        intValue: Int? = null,
        boolValue: Boolean? = null
    ) {
        val intent = Intent(this, SoundService::class.java).setAction(action)
        if (name != null) intent.putExtra(SoundService.EXTRA_NAME, name)
        if (intValue != null) intent.putExtra(SoundService.EXTRA_DEVICE_ID, intValue)
        if (boolValue != null) intent.putExtra(SoundService.EXTRA_LOOP_ENABLED, boolValue)
        startForegroundService(intent)
    }

    private fun maxVolume() {
        audioManager.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            0
        )
        Toast.makeText(this, "Media volume set to maximum", Toast.LENGTH_SHORT).show()
    }

    private fun pickSounds() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, REQUEST_PICK_SOUNDS)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No file picker is available on this device.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated by Android, retained for compatibility with the Quest file picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_SOUNDS || resultCode != RESULT_OK) return
        if (data == null) {
            Toast.makeText(this, "Quest did not return the selected audio file.", Toast.LENGTH_LONG).show()
            return
        }

        val selectedUris = ArrayList<android.net.Uri>()
        data.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                selectedUris.add(clip.getItemAt(index).uri)
            }
        }
        if (selectedUris.isEmpty()) data.data?.let { selectedUris.add(it) }

        if (selectedUris.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No audio file selected")
                .setMessage("Quest's file picker did not return an MP3. Try opening Add sounds again and choose the file itself, not its folder.")
                .setPositiveButton("OK", null)
                .show()
            return
        }

        var imported = 0
        val failures = mutableListOf<String>()
        for (uri in selectedUris) {
            val result = SoundLibrary.importUri(this, uri)
            if (result.succeeded) imported++ else failures.add(result.error ?: "Unknown import error")
        }

        refresh()
        val message = buildString {
            append("Successfully added: $imported")
            if (failures.isNotEmpty()) {
                append("\n\nCould not add: ${failures.size}")
                failures.distinct().forEach { append("\n• ").append(it) }
            }
        }
        AlertDialog.Builder(this)
            .setTitle(if (imported > 0) "Audio import complete" else "MP3 import failed")
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun confirmDelete(file: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${file.nameWithoutExtension}?")
            .setPositiveButton("Delete") { _, _ -> file.delete(); refresh() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun actionButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(3), 0, dp(3), 0) }
        }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
