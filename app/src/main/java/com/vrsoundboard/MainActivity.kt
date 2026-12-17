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
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.text.InputType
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
        private const val PREF_ADB_PORT = "adb_connection_port"
    }

    private lateinit var grid: GridLayout
    private lateinit var status: TextView
    private lateinit var loopButton: Button
    private lateinit var outputButton: Button
    private lateinit var rootStatus: TextView
    private lateinit var rootController: RootingController
    @Volatile private var rootBusy = false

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

        column.addView(TextView(this).apply {
            text = "QUEST ROOT (TEMPORARY — RESETS AFTER REBOOT)"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding(0, dp(18), 0, dp(4))
        })
        val rootPairRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        rootPairRow.addView(actionButton("Pair ADB") { showPairDialog() })
        rootPairRow.addView(actionButton("Connect ADB") { showConnectDialog() })
        column.addView(rootPairRow)

        val rootActionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, 0)
        }
        rootActionRow.addView(actionButton("ROOT THIS BOOT") { confirmRootThisBoot() })
        rootActionRow.addView(actionButton("Check Root") { checkRootStatus() })
        column.addView(rootActionRow)

        val rootRemoveRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, 0)
        }
        rootRemoveRow.addView(actionButton("Remove Root") { confirmRemoveRoot() })
        column.addView(rootRemoveRow)

        rootStatus = TextView(this).apply {
            text = "ADB disconnected. Pair with the Quest Wireless Debugging pairing code, then connect using its main debugging port."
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
        rootController = RootingController(this) { line ->
            runOnUiThread {
                if (::rootStatus.isInitialized && rootBusy) {
                    val current = rootStatus.text.toString()
                    rootStatus.text = (current + "\\n" + line).takeLast(6500)
                }
            }
        }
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

    private fun showPairDialog() {
        val port = EditText(this).apply {
            hint = "Pairing port shown by Quest"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val code = EditText(this).apply {
            hint = "Six-digit pairing code"
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(port)
            addView(code)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Pair SoundDeck with Quest")
            .setMessage("Open Quest Settings > System > Developer > Wireless Debugging > Pair device with pairing code. Keep that pairing dialog open.")
            .setView(form)
            .setPositiveButton("Pair", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val p = port.text.toString().trim()
                val c = code.text.toString().trim()
                if (p.isBlank() || c.length != 6) {
                    Toast.makeText(this, "Enter the pairing port and six-digit code.", Toast.LENGTH_LONG).show()
                } else {
                    dialog.dismiss()
                    runRootTask("Pairing with Quest Wireless Debugging...") { rootController.pair(p, c) }
                }
            }
        }
        dialog.show()
    }

    private fun showConnectDialog() {
        val port = EditText(this).apply {
            hint = "Wireless Debugging port (not the pairing port)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getString(PREF_ADB_PORT, ""))
        }
        AlertDialog.Builder(this)
            .setTitle("Connect to Quest ADB")
            .setMessage("Return to the main Wireless Debugging screen and enter the port shown next to the headset address.")
            .setView(port)
            .setPositiveButton("Connect") { _, _ ->
                val p = port.text.toString().trim()
                runRootTask("Connecting to Quest ADB...") {
                    val connected = rootController.connect(p)
                    prefs.edit().putString(PREF_ADB_PORT, p).apply()
                    val device = rootController.checkDevice(p)
                    "$connected\\n$device"
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmRootThisBoot() {
        val port = prefs.getString(PREF_ADB_PORT, "").orEmpty()
        if (port.isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("ADB is not connected")
                .setMessage("Tap Pair ADB, then Connect ADB before rooting.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Root this boot?")
            .setMessage(
                "This runs the embedded ReLapse kernel root routine on your Quest 3 through Wireless ADB. " +
                "It is a temporary, one-attempt-per-boot process and root is lost after a full reboot. " +
                "A kernel exploit can crash or leave the headset needing recovery. " +
                "SoundDeck first checks the device, exact build, and kernel; it refuses to run if they do not match. " +
                "Continue only on your own Quest 3 and keep it charged."
            )
            .setPositiveButton("ROOT THIS BOOT") { _, _ ->
                runRootTask("Checking Quest firmware before root...") { rootController.rootThisBoot(port) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun checkRootStatus() {
        val port = prefs.getString(PREF_ADB_PORT, "").orEmpty()
        if (port.isBlank()) {
            Toast.makeText(this, "Connect ADB first.", Toast.LENGTH_LONG).show()
            return
        }
        runRootTask("Checking root status...") { rootController.checkRoot(port) }
    }

    private fun confirmRemoveRoot() {
        val port = prefs.getString(PREF_ADB_PORT, "").orEmpty()
        if (port.isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("ADB is not connected")
                .setMessage("Connect ADB to your Quest before removing the temporary root session.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Remove temporary root?")
            .setMessage(
                "SoundDeck's root method is temporary for this boot. Remove Root safely restarts your Quest, which ends that temporary root session. " +
                "This does not factory-reset the headset, and it cannot undo persistent system changes that may have been made by a rooting tool. " +
                "Save anything important before continuing."
            )
            .setPositiveButton("Remove Root") { _, _ ->
                runRootTask("Restarting Quest to remove temporary root...") {
                    rootController.removeRootByReboot(port)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun runRootTask(label: String, task: () -> String) {
        if (rootBusy) {
            Toast.makeText(this, "An ADB task is already running.", Toast.LENGTH_SHORT).show()
            return
        }
        rootBusy = true
        rootStatus.text = label
        Thread {
            try {
                val result = task()
                runOnUiThread {
                    rootStatus.text = result.takeLast(6500)
                    rootBusy = false
                    Toast.makeText(this, "ADB task finished.", Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                val message = error.localizedMessage ?: error.javaClass.simpleName
                runOnUiThread {
                    rootStatus.text = "$label\\nFAILED: $message".takeLast(6500)
                    rootBusy = false
                    Toast.makeText(this, "ADB task failed. See Root status.", Toast.LENGTH_LONG).show()
                }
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
