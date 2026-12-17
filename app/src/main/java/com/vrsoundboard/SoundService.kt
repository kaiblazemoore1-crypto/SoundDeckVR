package com.vrsoundboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.IBinder

/**
 * Plays soundboard clips as ordinary Android media playback.
 *
 * Quest does not expose a public API that lets a third-party app inject this stream
 * into the system microphone. A USB audio interface with hardware loopback can provide
 * a physical route from this playback output to Quest's external microphone input.
 */
class SoundService : Service() {
    companion object {
        const val ACTION_PLAY = "com.vrsoundboard.PLAY"
        const val ACTION_STOP_ALL = "com.vrsoundboard.STOP_ALL"
        const val ACTION_SET_LOOP = "com.vrsoundboard.SET_LOOP"
        const val ACTION_SET_OUTPUT = "com.vrsoundboard.SET_OUTPUT"

        const val EXTRA_NAME = "name"
        const val EXTRA_LOOP_ENABLED = "loop_enabled"
        const val EXTRA_DEVICE_ID = "audio_device_id"

        private const val PREFS = "sounddeck_settings"
        private const val PREF_LOOP = "loop_enabled"
        private const val PREF_OUTPUT_ID = "output_device_id"
        private const val PREF_ROUTE_STATUS = "route_status"
        private const val CHANNEL_ID = "sounddeck_playback"
        private const val NOTIFICATION_ID = 41
    }

    private val players = mutableListOf<MediaPlayer>()
    private lateinit var audioManager: AudioManager
    private var loopEnabled = false
    private var preferredOutputId = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AudioManager::class.java)
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        loopEnabled = prefs.getBoolean(PREF_LOOP, false)
        preferredOutputId = prefs.getInt(PREF_OUTPUT_ID, -1)

        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "SoundDeck playback", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("SoundDeck VR")
            .setContentText("Soundboard audio is ready")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> intent.getStringExtra(EXTRA_NAME)?.let { play(it) }
            ACTION_STOP_ALL -> stopAll()
            ACTION_SET_LOOP -> {
                loopEnabled = intent.getBooleanExtra(EXTRA_LOOP_ENABLED, false)
                players.toList().forEach { player ->
                    try { player.isLooping = loopEnabled } catch (_: Exception) { }
                }
            }
            ACTION_SET_OUTPUT -> {
                preferredOutputId = intent.getIntExtra(EXTRA_DEVICE_ID, -1)
                applyOutputToActivePlayers()
            }
        }
        return START_STICKY
    }

    private fun play(name: String) {
        val file = SoundLibrary.list(this).firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: return
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.isLooping = loopEnabled
            applyOutput(player)
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener { it.start() }
            player.setOnCompletionListener {
                players.remove(it)
                it.release()
            }
            player.setOnErrorListener { failed, _, _ ->
                players.remove(failed)
                failed.release()
                true
            }
            players.add(player)
            player.prepareAsync()
        } catch (error: Exception) {
            players.remove(player)
            try { player.release() } catch (_: Exception) { }
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(PREF_ROUTE_STATUS, "Playback failed: ${error.message}")
                .apply()
        }
    }

    private fun applyOutput(player: MediaPlayer) {
        val preferences = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (preferredOutputId < 0) {
            player.setPreferredDevice(null)
            preferences.edit().putString(PREF_ROUTE_STATUS, "Using Quest system default output").apply()
            return
        }

        val device: AudioDeviceInfo? = audioManager
            .getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.id == preferredOutputId }

        if (device == null) {
            player.setPreferredDevice(null)
            preferences.edit()
                .putString(PREF_ROUTE_STATUS, "Selected output is disconnected; using system default")
                .apply()
            return
        }

        val accepted = player.setPreferredDevice(device)
        preferences.edit().putString(
            PREF_ROUTE_STATUS,
            if (accepted) "Output routed to ${device.productName}"
            else "Android did not accept the selected output; using system routing"
        ).apply()
    }

    private fun applyOutputToActivePlayers() {
        players.toList().forEach { player ->
            try { applyOutput(player) } catch (_: Exception) { }
        }
    }

    private fun stopAll() {
        players.toList().forEach { player ->
            try { if (player.isPlaying) player.stop() } catch (_: Exception) { }
            try { player.release() } catch (_: Exception) { }
        }
        players.clear()
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }
}
