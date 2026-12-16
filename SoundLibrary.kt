package com.vrsoundboard

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object SoundLibrary {
    private val EXTENSIONS = setOf("wav", "mp3", "ogg", "m4a", "aac", "flac", "opus")
    private const val RATE = 44100

    /** Folder you can also fill with:  adb push clip.mp3 /sdcard/Android/data/com.vrsoundboard/files/sounds/ */
    fun dir(ctx: Context): File {
        val d = ctx.getExternalFilesDir("sounds") ?: File(ctx.filesDir, "sounds")
        d.mkdirs()
        return d
    }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.isFile && f.extension.lowercase() in EXTENSIONS }
            ?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun find(ctx: Context, name: String): File? =
        list(ctx).firstOrNull { it.name.equals(name, true) || it.nameWithoutExtension.equals(name, true) }

    fun importUri(ctx: Context, uri: Uri): String? {
        var name = "sound_${System.currentTimeMillis()}.mp3"
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0) ?: name
        }
        name = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        val out = File(dir(ctx), name)
        val input = ctx.contentResolver.openInputStream(uri) ?: return null
        input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        return name
    }

    /** Creates a few built-in test tones the first time so the board is never empty. */
    fun ensureDefaults(ctx: Context) {
        if (list(ctx).isNotEmpty()) return
        val d = dir(ctx)
        writeWav(File(d, "Beep.wav"), gen(0.3) { t -> sin(2 * PI * 880 * t) })
        writeWav(File(d, "Chime.wav"), gen(0.9) { t ->
            (sin(2 * PI * 660 * t) + sin(2 * PI * 990 * t)) / 2 * exp(-4 * t)
        })
        writeWav(File(d, "Buzz.wav"), gen(0.5) { t -> if (sin(2 * PI * 110 * t) >= 0) 0.5 else -0.5 })
        writeWav(File(d, "Siren.wav"), gen(1.2) { t -> sin(2 * PI * (500 * t + 208 * t * t)) })
    }

    private fun gen(seconds: Double, f: (Double) -> Double): ShortArray {
        val n = (seconds * RATE).toInt()
        return ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            val env = minOf(1.0, i / 441.0, (n - i) / 441.0)
            (f(t) * env * 0.8 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun writeWav(file: File, samples: ShortArray) {
        val bb = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + samples.size * 2)
        bb.put("WAVE".toByteArray()); bb.put("fmt ".toByteArray())
        bb.putInt(16); bb.putShort(1); bb.putShort(1)
        bb.putInt(RATE); bb.putInt(RATE * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(samples.size * 2)
        for (s in samples) bb.putShort(s)
        file.writeBytes(bb.array())
    }
}
