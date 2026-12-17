package com.vrsoundboard

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object SoundLibrary {
    private val extensions = setOf("wav", "mp3", "ogg", "m4a", "aac", "flac", "opus")
    private const val SAMPLE_RATE = 44100

    data class ImportResult(val fileName: String? = null, val error: String? = null) {
        val succeeded: Boolean get() = fileName != null
    }

    fun dir(context: Context): File {
        val directory = context.getExternalFilesDir("sounds") ?: File(context.filesDir, "sounds")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create SoundDeck's sounds folder.")
        }
        return directory
    }

    fun list(context: Context): List<File> =
        dir(context).listFiles { file ->
            file.isFile && file.extension.lowercase() in extensions
        }?.sortedBy { it.name.lowercase() } ?: emptyList()

    fun importUri(context: Context, uri: Uri): ImportResult {
        var temporary: File? = null
        return try {
            val resolver = context.contentResolver
            val mimeType = try { resolver.getType(uri)?.lowercase() } catch (_: Exception) { null }

            // Some Quest document providers reject DISPLAY_NAME queries. Treat metadata as optional.
            var displayName: String? = null
            try {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (column >= 0 && cursor.moveToFirst()) displayName = cursor.getString(column)
                }
            } catch (_: Exception) { }

            var safeName = displayName
                ?.substringAfterLast('/')
                ?.trim()
                ?.replace(Regex("[^A-Za-z0-9._ -]"), "_")
                ?.trim('.', ' ')
                .orEmpty()

            val mimeExtension = extensionForMime(mimeType)
            var extension = safeName.substringAfterLast('.', "").lowercase()
            if (extension !in extensions) {
                if (mimeExtension == null) {
                    return ImportResult(error = "Unsupported audio type. Choose an MP3, WAV, OGG, M4A, AAC, FLAC, or OPUS file.")
                }
                val base = safeName.substringBeforeLast('.', safeName).ifBlank { "sound" }
                extension = mimeExtension
                safeName = "$base.$extension"
            }
            if (safeName.isBlank() || safeName == ".$extension") {
                safeName = "sound_${System.currentTimeMillis()}.$extension"
            }

            val directory = dir(context)
            val destination = uniqueFile(directory, safeName)
            temporary = File(directory, ".${destination.name}.importing")

            val input = resolver.openInputStream(uri)
                ?: return ImportResult(error = "Quest could not open the selected file. Try selecting the MP3 again.")
            var byteCount = 0L
            input.use { source ->
                temporary!!.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count)
                        byteCount += count
                    }
                    output.flush()
                }
            }

            if (byteCount == 0L) {
                temporary?.delete()
                return ImportResult(error = "The selected audio file is empty.")
            }
            if (!temporary!!.renameTo(destination)) {
                temporary?.delete()
                return ImportResult(error = "SoundDeck could not save the audio file. Check available headset storage.")
            }

            temporary = null
            ImportResult(fileName = destination.name)
        } catch (error: SecurityException) {
            temporary?.delete()
            ImportResult(error = "Quest denied access to this file. Open Add sounds and select the MP3 again.")
        } catch (error: Exception) {
            temporary?.delete()
            ImportResult(error = "Import failed: ${error.localizedMessage ?: error.javaClass.simpleName}")
        }
    }

    private fun extensionForMime(mimeType: String?): String? = when (mimeType) {
        "audio/mpeg", "audio/mp3", "audio/x-mpeg", "audio/mpeg3" -> "mp3"
        "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "wav"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/mp4", "audio/x-m4a" -> "m4a"
        "audio/aac", "audio/aacp" -> "aac"
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/opus" -> "opus"
        else -> null
    }

    private fun uniqueFile(directory: File, requestedName: String): File {
        val extension = requestedName.substringAfterLast('.', "")
        val base = requestedName.substringBeforeLast('.', requestedName)
        var candidate = File(directory, requestedName)
        var number = 2
        while (candidate.exists()) {
            candidate = File(directory, "$base ($number).$extension")
            number++
        }
        return candidate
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
