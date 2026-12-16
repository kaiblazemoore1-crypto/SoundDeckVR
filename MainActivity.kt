package com.vrsoundboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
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

    private val reqPick = 42
    private lateinit var grid: GridLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#121212")) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        scroll.addView(col)

        col.addView(TextView(this).apply {
            text = "VR Soundboard"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
        })
        col.addView(TextView(this).apply {
            text = "Tap a sound to play it. It plays out of the headset speakers and your mic picks it up, " +
                "so turn the volume up and avoid headphones. Long-press a sound to delete it."
            setTextColor(Color.parseColor("#AAAAAA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, dp(8), 0, dp(16))
        })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(actionButton("Add sounds") { pickSounds() })
        row.addView(actionButton("Refresh") { refresh() })
        row.addView(actionButton("Stop all") { sendToService(SoundService.ACTION_STOP_ALL, null) })
        row.addView(actionButton("Max volume") { maxVolume() })
        col.addView(row)

        status = TextView(this).apply {
            setTextColor(Color.parseColor("#777777"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(12), 0, dp(12))
        }
        col.addView(status)

        grid = GridLayout(this).apply { columnCount = 3 }
        col.addView(grid)

        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        refresh() // picks up files pushed with adb while the app was open
    }

    private fun refresh() {
        SoundLibrary.ensureDefaults(this)
        grid.removeAllViews()
        val files = SoundLibrary.list(this)
        for (f in files) {
            val b = Button(this).apply {
                text = f.nameWithoutExtension
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#3949AB"))
                setOnClickListener { sendToService(SoundService.ACTION_PLAY, f.name) }
                setOnLongClickListener { confirmDelete(f); true }
            }
            val lp = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            )
            lp.width = 0
            lp.height = dp(110)
            lp.setMargins(dp(6), dp(6), dp(6), dp(6))
            grid.addView(b, lp)
        }
        status.text = "${files.size} sounds  |  folder: ${SoundLibrary.dir(this).absolutePath}"
    }

    private fun sendToService(action: String, name: String?) {
        val i = Intent(this, SoundService::class.java).setAction(action)
        if (name != null) i.putExtra(SoundService.EXTRA_NAME, name)
        startForegroundService(i)
    }

    private fun maxVolume() {
        val am = getSystemService(AudioManager::class.java)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        Toast.makeText(this, "Media volume set to max", Toast.LENGTH_SHORT).show()
    }

    private fun pickSounds() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(i, reqPick)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No file picker found. Use adb push (see README).", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqPick || resultCode != RESULT_OK || data == null) return
        var n = 0
        val clip = data.clipData
        if (clip != null) {
            for (k in 0 until clip.itemCount) {
                if (SoundLibrary.importUri(this, clip.getItemAt(k).uri) != null) n++
            }
        } else {
            data.data?.let { if (SoundLibrary.importUri(this, it) != null) n++ }
        }
        Toast.makeText(this, "Added $n sound(s)", Toast.LENGTH_SHORT).show()
        refresh()
    }

    private fun confirmDelete(f: File) {
        AlertDialog.Builder(this)
            .setTitle("Delete ${f.nameWithoutExtension}?")
            .setPositiveButton("Delete") { _, _ -> f.delete(); refresh() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun actionButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { setMargins(dp(4), 0, dp(4), 0) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
