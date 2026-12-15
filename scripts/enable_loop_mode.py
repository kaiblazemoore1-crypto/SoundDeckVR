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

gradle_files = list(root.rglob("app/build.gradle.kts"))
if len(gradle_files) == 1:
    gradle = gradle_files[0]
    text = gradle.read_text(encoding="utf-8")
    text = text.replace("versionCode = 4", "versionCode = 5")
    text = text.replace('versionName = "1.2.1"', 'versionName = "1.2.2"')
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
        readme.write_text(text.rstrip() + "\n" + note, encoding="utf-8")

print("Loop mode patch applied (or already present).")

# Temporary CI diagnostics: expose current wireless ADB connection implementation.
lines = source.splitlines()
print("=== CONNECT/PAIR FIELD REFERENCES ===")
for number, line in enumerate(lines, 1):
    if any(term in line.lower() for term in ("pair", "wireless", "adb", "port", "virtumic", "connect", "shellom")):
        print(f"{number}: {line}")
print("=== CONNECT/PAIR FUNCTION BODIES ===")
i = 0
while i < len(lines):
    if lines[i].lstrip().startswith("private fun ") or lines[i].lstrip().startswith("private suspend fun "):
        start = i
        header = lines[i].strip()
        brace_count = 0
        saw_brace = False
        j = i
        while j < len(lines):
            brace_count += lines[j].count("{") - lines[j].count("}")
            saw_brace = saw_brace or "{" in lines[j]
            j += 1
            if saw_brace and brace_count <= 0:
                break
        body = "\\n".join(lines[start:j])
        if any(term in body.lower() for term in ("pair", "wireless", "adb", "port", "virtumic", "connect", "shellom")):
            print(f"--- {header} ---")
            print(body)
        i = j
    else:
        i += 1
