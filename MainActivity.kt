package com.sounddeck.vr

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private data class SoundPad(
    val id: String,
    var title: String,
    var fileName: String,
    var color: String = "#203B55",
    var favorite: Boolean = false
)

private data class SoundBoard(
    var name: String,
    val pads: MutableList<SoundPad> = mutableListOf()
)

class MainActivity : Activity() {
    private val boards = mutableListOf<SoundBoard>()
    private var currentBoard = 0
    private var favoritesOnly = false
    private var searchText = ""
    private var globalVolume = 0.85f
    private val players = mutableSetOf<MediaPlayer>()
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var isRecording = false

    private lateinit var boardSpinner: Spinner
    private lateinit var grid: GridLayout
    private lateinit var searchBox: EditText
    private lateinit var favoriteButton: Button
    private lateinit var recordButton: Button
    private lateinit var volumeLabel: TextView
    private lateinit var volumeBar: SeekBar
    private lateinit var emptyLabel: TextView

    private val padColors = listOf("#203B55", "#284B43", "#4A365F", "#65412F", "#3F466D", "#5B3447")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 13, 25)
        window.navigationBarColor = Color.rgb(8, 13, 25)
        loadBoards()
        buildInterface()
        renderPads()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(16), dp(22), dp(14))
            setBackgroundColor(Color.rgb(8, 13, 25))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "SOUNDDECK  /  VR"
            setTextColor(Color.rgb(236, 244, 255))
            textSize = 21f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))

        boardSpinner = Spinner(this).apply {
            background = rounded("#172337", 12)
            setPadding(dp(8), 0, dp(8), 0)
        }
        header.addView(boardSpinner, LinearLayout.LayoutParams(dp(210), dp(44)))
        header.addView(makeButton("＋ BOARD", "#245C61") { createBoard() }, LinearLayout.LayoutParams(dp(118), dp(44)).apply {
            leftMargin = dp(8)
        })
        root.addView(header)

        val sub = TextView(this).apply {
            text = "Your sounds. One tap away."
            setTextColor(Color.rgb(132, 153, 178))
            textSize = 13f
            setPadding(0, dp(2), 0, dp(13))
        }
        root.addView(sub)

        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        searchBox = EditText(this).apply {
            hint = "Search sounds…"
            setSingleLine(true)
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(110, 128, 151))
            background = rounded("#121E30", 12)
            setPadding(dp(14), 0, dp(14), 0)
            setOnEditorActionListener { _, _, _ ->
                searchText = text.toString().trim()
                renderPads()
                false
            }
            addTextChangedListener(SimpleTextWatcher { value ->
                searchText = value
                renderPads()
            })
        }
        controlRow.addView(searchBox, LinearLayout.LayoutParams(0, dp(46), 1f))
        favoriteButton = makeButton("☆ FAVORITES", "#29364A") {
            favoritesOnly = !favoritesOnly
            updateFavoriteButton()
            renderPads()
        }
        controlRow.addView(favoriteButton, LinearLayout.LayoutParams(dp(145), dp(46)).apply { leftMargin = dp(8) })
        controlRow.addView(makeButton("STOP ALL", "#883C4C") { stopAll() }, LinearLayout.LayoutParams(dp(118), dp(46)).apply { leftMargin = dp(8) })
        root.addView(controlRow)

        val section = TextView(this).apply {
            text = "SOUND PADS"
            setTextColor(Color.rgb(132, 153, 178))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            setPadding(dp(2), dp(16), 0, dp(8))
        }
        root.addView(section)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val padContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        grid = GridLayout(this).apply {
            columnCount = 4
            useDefaultMargins = false
            alignmentMode = GridLayout.ALIGN_BOUNDS
        }
        padContainer.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        emptyLabel = TextView(this).apply {
            text = "No sounds here yet. Add a sound or record one to get started."
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(132, 153, 178))
            setPadding(dp(24), dp(38), dp(24), dp(38))
            visibility = View.GONE
        }
        padContainer.addView(emptyLabel)
        scroll.addView(padContainer)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        bottom.addView(makeButton("＋ ADD SOUND", "#286D68") { showAddMenu() }, LinearLayout.LayoutParams(dp(150), dp(48)))
        recordButton = makeButton("● RECORD", "#713D56") { toggleRecording() }
        bottom.addView(recordButton, LinearLayout.LayoutParams(dp(135), dp(48)).apply { leftMargin = dp(8) })
        volumeLabel = TextView(this).apply {
            text = "MASTER  85%"
            setTextColor(Color.rgb(177, 193, 211))
            textSize = 11f
            gravity = Gravity.CENTER_VERTICAL
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(20), 0, dp(8), 0)
        }
        bottom.addView(volumeLabel)
        volumeBar = SeekBar(this).apply {
            max = 100
            progress = 85
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(98, 230, 197))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(98, 230, 197))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    globalVolume = progress / 100f
                    volumeLabel.text = "MASTER  ${progress}%"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        bottom.addView(volumeBar, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(bottom)

        setContentView(root)
        refreshBoardSpinner()
    }

    private fun renderPads() {
        if (!::grid.isInitialized) return
        grid.removeAllViews()
        val board = boards.getOrNull(currentBoard)
        val shown = board?.pads?.filter {
            (!favoritesOnly || it.favorite) && (searchText.isBlank() || it.title.contains(searchText, true))
        } ?: emptyList()
        emptyLabel.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        shown.forEach { pad ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = rounded(pad.color, 16)
                setPadding(dp(10), dp(12), dp(10), dp(12))
                isClickable = true
                isFocusable = true
                elevation = dp(2).toFloat()
                setOnClickListener { playPad(pad) }
                setOnLongClickListener {
                    showPadMenu(pad)
                    true
                }
            }
            val icon = TextView(this).apply {
                text = if (pad.favorite) "★" else "▶"
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(225, 247, 244))
            }
            val title = TextView(this).apply {
                text = pad.title
                textSize = 14f
                maxLines = 2
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(0, dp(7), 0, 0)
            }
            val hint = TextView(this).apply {
                text = "TAP TO PLAY"
                textSize = 9f
                letterSpacing = 0.08f
                setTextColor(Color.rgb(190, 211, 218))
                setPadding(0, dp(4), 0, 0)
            }
            card.addView(icon)
            card.addView(title)
            card.addView(hint)
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(122)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(5), dp(5), dp(5), dp(5))
            }
            grid.addView(card, params)
        }
        updateFavoriteButton()
    }

    private fun playPad(pad: SoundPad) {
        val file = File(filesDir, "sounds/${pad.fileName}")
        if (!file.exists()) {
            toast("Sound file is missing")
            return
        }
        try {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setDataSource(file.absolutePath)
            player.setVolume(globalVolume, globalVolume)
            player.setOnCompletionListener {
                players.remove(it)
                it.release()
            }
            player.setOnErrorListener { mp, _, _ ->
                players.remove(mp)
                mp.release()
                true
            }
            player.prepare()
            player.start()
            players.add(player)
        } catch (e: Exception) {
            toast("Couldn't play this audio file")
        }
    }

    private fun stopAll() {
        players.toList().forEach {
            try { if (it.isPlaying) it.stop() } catch (_: Exception) {}
            try { it.release() } catch (_: Exception) {}
        }
        players.clear()
        toast("All sounds stopped")
    }

    private fun showAddMenu() {
        val choices = arrayOf("Import audio file", "Record a new sound")
        AlertDialog.Builder(this)
            .setTitle("Add to soundboard")
            .setItems(choices) { _, which -> if (which == 0) chooseAudio() else toggleRecording() }
            .show()
    }

    private fun chooseAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    @Deprecated("Using the document picker result for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_IMPORT && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            importAudio(uri)
        }
    }

    private fun importAudio(uri: Uri) {
        try {
            val displayName = queryDisplayName(uri) ?: "Imported sound"
            val extension = displayName.substringAfterLast('.', "audio").take(8).let {
                if (it.matches(Regex("[A-Za-z0-9]+"))) it.lowercase() else "audio"
            }
            val safeTitle = displayName.substringBeforeLast('.', displayName).ifBlank { "Imported sound" }
            val fileName = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.$extension"
            val directory = File(filesDir, "sounds").apply { mkdirs() }
            val destination = File(directory, fileName)
            contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "Could not open selected file" }
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
            val board = boards[currentBoard]
            board.pads.add(SoundPad(UUID.randomUUID().toString(), safeTitle, fileName, padColors[board.pads.size % padColors.size]))
            saveBoards()
            renderPads()
            toast("Added $safeTitle")
        } catch (e: Exception) {
            toast("Couldn't import that audio file")
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        return null
    }

    private fun toggleRecording() {
        if (isRecording) {
            finishRecording()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_RECORD)
        } else {
            startRecording()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_RECORD) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) startRecording()
            else toast("Microphone permission is needed to record sounds")
        }
    }

    private fun startRecording() {
        try {
            val directory = File(getExternalFilesDir(null) ?: filesDir, "recordings").apply { mkdirs() }
            val file = File(directory, "recording_${System.currentTimeMillis()}.m4a")
            val newRecorder = MediaRecorder()
            newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            newRecorder.setAudioEncodingBitRate(128000)
            newRecorder.setAudioSamplingRate(44100)
            newRecorder.setOutputFile(file.absolutePath)
            newRecorder.prepare()
            newRecorder.start()
            recorder = newRecorder
            recordingFile = file
            isRecording = true
            recordButton.text = "■ STOP RECORDING"
            toast("Recording… tap stop when finished")
        } catch (e: Exception) {
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
            isRecording = false
            recordButton.text = "● RECORD"
            toast("Couldn't start recording")
        }
    }

    private fun finishRecording() {
        val activeRecorder = recorder
        val capturedFile = recordingFile
        isRecording = false
        recorder = null
        recordingFile = null
        try {
            activeRecorder?.stop()
            activeRecorder?.release()
            if (capturedFile != null && capturedFile.exists() && capturedFile.length() > 1024) {
                val destinationDir = File(filesDir, "sounds").apply { mkdirs() }
                val newName = "recorded_${System.currentTimeMillis()}.m4a"
                capturedFile.copyTo(File(destinationDir, newName), overwrite = true)
                val title = "Recording ${boards[currentBoard].pads.size + 1}"
                boards[currentBoard].pads.add(SoundPad(UUID.randomUUID().toString(), title, newName, "#65412F"))
                saveBoards()
                renderPads()
                toast("Recording saved")
            } else {
                capturedFile?.delete()
                toast("Recording was too short")
            }
        } catch (e: Exception) {
            capturedFile?.delete()
            toast("Recording couldn't be saved")
        }
        recordButton.text = "● RECORD"
    }

    private fun showPadMenu(pad: SoundPad) {
        val view = grid
        val popup = PopupMenu(this, view)
        popup.menu.add(if (pad.favorite) "Remove from favorites" else "Add to favorites")
        popup.menu.add("Rename")
        popup.menu.add("Change button color")
        popup.menu.add("Delete sound")
        popup.setOnMenuItemClickListener { item ->
            when (item.title.toString()) {
                "Add to favorites", "Remove from favorites" -> {
                    pad.favorite = !pad.favorite
                    saveBoards(); renderPads(); true
                }
                "Rename" -> { renamePad(pad); true }
                "Change button color" -> {
                    val current = padColors.indexOf(pad.color)
                    pad.color = padColors[(current + 1).mod(padColors.size)]
                    saveBoards(); renderPads(); true
                }
                "Delete sound" -> {
                    AlertDialog.Builder(this)
                        .setTitle("Delete sound?")
                        .setMessage("${pad.title} will be removed from this soundboard.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            boards[currentBoard].pads.removeAll { it.id == pad.id }
                            File(filesDir, "sounds/${pad.fileName}").delete()
                            saveBoards(); renderPads()
                        }.show()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun renamePad(pad: SoundPad) {
        val input = EditText(this).apply {
            setText(pad.title)
            setSelection(text.length)
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename sound")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    pad.title = newName
                    saveBoards(); renderPads()
                }
            }.show()
    }

    private fun createBoard() {
        val input = EditText(this).apply {
            hint = "Board name"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Create soundboard")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    boards.add(SoundBoard(name))
                    currentBoard = boards.lastIndex
                    saveBoards(); refreshBoardSpinner(); renderPads()
                }
            }.show()
    }

    private fun refreshBoardSpinner() {
        if (!::boardSpinner.isInitialized) return
        val names = boards.map { it.name }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, names)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        boardSpinner.adapter = adapter
        boardSpinner.setSelection(currentBoard.coerceIn(0, boards.lastIndex))
        boardSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != currentBoard) {
                    currentBoard = position
                    renderPads()
                }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
    }

    private fun updateFavoriteButton() {
        if (!::favoriteButton.isInitialized) return
        favoriteButton.text = if (favoritesOnly) "★ FAVORITES ON" else "☆ FAVORITES"
        favoriteButton.setBackground(rounded(if (favoritesOnly) "#28645B" else "#29364A", 12))
    }

    private fun loadBoards() {
        val raw = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BOARDS, null)
        if (raw.isNullOrBlank()) {
            boards.add(SoundBoard("My Sounds"))
            return
        }
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val board = SoundBoard(obj.optString("name", "Soundboard"))
                val pads = obj.optJSONArray("pads") ?: JSONArray()
                for (j in 0 until pads.length()) {
                    val p = pads.getJSONObject(j)
                    board.pads.add(
                        SoundPad(
                            p.optString("id", UUID.randomUUID().toString()),
                            p.optString("title", "Sound"),
                            p.optString("fileName", ""),
                            p.optString("color", padColors[j % padColors.size]),
                            p.optBoolean("favorite", false)
                        )
                    )
                }
                boards.add(board)
            }
            if (boards.isEmpty()) boards.add(SoundBoard("My Sounds"))
        } catch (_: Exception) {
            boards.clear()
            boards.add(SoundBoard("My Sounds"))
        }
    }

    private fun saveBoards() {
        val array = JSONArray()
        boards.forEach { board ->
            val boardObject = JSONObject().put("name", board.name)
            val padArray = JSONArray()
            board.pads.forEach { pad ->
                padArray.put(
                    JSONObject()
                        .put("id", pad.id)
                        .put("title", pad.title)
                        .put("fileName", pad.fileName)
                        .put("color", pad.color)
                        .put("favorite", pad.favorite)
                )
            }
            boardObject.put("pads", padArray)
            array.put(boardObject)
        }
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_BOARDS, array.toString()).apply()
    }

    private fun makeButton(label: String, color: String, action: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = rounded(color, 12)
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener { action() }
        }
    }

    private fun rounded(color: String, radius: Int): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(color))
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        if (isRecording) {
            try { recorder?.stop() } catch (_: Exception) {}
            try { recorder?.release() } catch (_: Exception) {}
            recordingFile?.delete()
            recorder = null
            isRecording = false
        }
        stopAll()
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "sounddeck_vr_preferences"
        private const val KEY_BOARDS = "boards_json"
        private const val REQUEST_IMPORT = 701
        private const val REQUEST_RECORD = 702
    }
}

private class SimpleTextWatcher(private val changed: (String) -> Unit) : android.text.TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { changed(s?.toString().orEmpty()) }
    override fun afterTextChanged(s: android.text.Editable?) {}
}
