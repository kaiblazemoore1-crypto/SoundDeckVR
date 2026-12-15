#!/usr/bin/env python3
"""Apply SoundDeckVR's Quest loop-mode feature to the Android source archive."""
from pathlib import Path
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
 * Presents the Quest pairing code and port inside SoundDeck.
 *
 * ADBeesh discovers the local Wireless Debugging pairing service and supplies
 * its port here. The user enters that port from the Quest pairing screen and
 * the six-digit code; the entered port is checked against the discovered
 * service before the code is returned to ADBeesh for the authenticated pairing.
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
                val pad = (12 * density).toInt()
                val content = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(pad, pad, pad, pad)
                }

                val portLabel = TextView(activity).apply {
                    text = "PAIRING PORT"
                    textSize = 12f
                    setTextColor(Color.rgb(177, 193, 211))
                    typeface = Typeface.DEFAULT_BOLD
                }
                val portField = EditText(activity).apply {
                    hint = "Enter the port beside the pairing code"
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER
                    setSingleLine(true)
                    setText(port.toString())
                    selectAll()
                }
                val codeLabel = TextView(activity).apply {
                    text = "6-DIGIT PAIRING CODE"
                    textSize = 12f
                    setTextColor(Color.rgb(177, 193, 211))
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, pad, 0, 0)
                }
                val codeField = EditText(activity).apply {
                    hint = "Enter the six-digit code"
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                        android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    filters = arrayOf(android.text.InputFilter.LengthFilter(6))
                    setSingleLine(true)
                }

                content.addView(portLabel)
                content.addView(portField)
                content.addView(codeLabel)
                content.addView(codeField)

                val dialog = AlertDialog.Builder(activity)
                    .setTitle("Pair SoundDeck with Quest")
                    .setMessage(
                        "Copy the pairing port and six-digit code from Settings > Developer Options > Wireless Debugging > Pair device with pairing code.\\n\\n" +
                            "SoundDeck checks that the port matches the Wireless Debugging pairing service it discovered."
                    )
                    .setView(content)
                    .setNegativeButton("CANCEL", null)
                    .setPositiveButton("PAIR", null)
                    .create()

                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val enteredPort = portField.text?.toString()?.trim()?.toIntOrNull()
                        val enteredCode = codeField.text?.toString()?.trim().orEmpty()

                        when {
                            enteredPort == null || enteredPort !in 1..65535 -> {
                                portField.error = "Enter a valid port number"
                            }
                            enteredPort != port -> {
                                portField.error = "Wireless Debugging port detected: $port"
                            }
                            !enteredCode.matches(Regex("\\d{6}")) -> {
                                codeField.error = "Enter all six digits"
                            }
                            else -> {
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


gradle_files = list(root.rglob("app/build.gradle.kts"))
if len(gradle_files) == 1:
    gradle = gradle_files[0]
    text = gradle.read_text(encoding="utf-8")
    text = re.sub(r"versionCode\s*=\s*\d+", "versionCode = 6", text, count=1)
    text = re.sub(r'versionName\s*=\s*"[^"]+"', 'versionName = "1.2.3"', text, count=1)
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
