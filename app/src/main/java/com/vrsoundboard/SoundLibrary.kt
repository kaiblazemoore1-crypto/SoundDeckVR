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
    private val extensions = setOf("wav", "mp3", "ogg", "m4a", "aac", "flac", "opus")
    private const val SAMPLE_RATE = 44100

    fun dir(context: Context): File {
        val directory = context.getExternalFilesDir("sounds") ?: File(context.filesDir, "sounds")
        if (!directory.exists()) directory.mkdirs()
        return directory
    }

    fun list(context: Context): List<File> =
        dir(context).listFiles { file ->
            file.isFile && file.extension.lowercase() in extensions
        }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun importUri(context: Context, uri: Uri): String? {
        var name = "sound_${System.currentTimeMillis()}.mp3"
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) name = cursor.getString(0) ?: name
        }
        name = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        if (name.isBlank()) name = "sound_${System.currentTimeMillis()}.mp3"
        val output = File(dir(context), name)
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { source ->
                output.outputStream().use { destination -> source.copyTo(destination) }
            }
            name
        } catch (_: Exception) {
            null
        }
    }

    fun ensureDefaults(context: Context) {
        if (list(context).isNotEmpty()) return
        val directory = dir(context)
        writeWav(File(directory, "Beep.wav"), generate(0.3) { t -> sin(2 * PI * 880 * t) })
        writeWav(File(directory, "Chime.wav"), generate(0.9) { t ->
            (sin(2 * PI * 660 * t) + sin(2 * PI * 990 * t)) / 2 * exp(-4 * t)
        })
        writeWav(File(directory, "Buzz.wav"), generate(0.5) { t ->
            if (sin(2 * PI * 110 * t) >= 0) 0.5 else -0.5
        })
        writeWav(File(directory, "Siren.wav"), generate(1.2) { t ->
            sin(2 * PI * (500 * t + 208 * t * t))
        })
    }

    private fun generate(seconds: Double, sample: (Double) -> Double): ShortArray {
        val count = (seconds * SAMPLE_RATE).toInt()
        return ShortArray(count) { index ->
            val time = index.toDouble() / SAMPLE_RATE
            val envelope = minOf(1.0, index / 441.0, (count - index) / 441.0)
            (sample(time) * envelope * 0.8 * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun writeWav(file: File, samples: ShortArray) {
        val buffer = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray())
        buffer.putInt(36 + samples.size * 2)
        buffer.put("WAVE".toByteArray())
        buffer.put("fmt ".toByteArray())
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(SAMPLE_RATE)
        buffer.putInt(SAMPLE_RATE * 2)
        buffer.putShort(2)
        buffer.putShort(16)
        buffer.put("data".toByteArray())
        buffer.putInt(samples.size * 2)
        samples.forEach { buffer.putShort(it) }
        file.writeBytes(buffer.array())
    }
}
