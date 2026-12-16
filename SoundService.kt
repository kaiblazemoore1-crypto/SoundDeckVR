package com.vrsoundboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.IBinder

/**
 * Plays clips from a foreground service so audio keeps going when the panel is closed
 * or you are inside another VR app. Deliberately does NOT request audio focus, so it
 * mixes on top of whatever else is playing instead of pausing it.
 */
class SoundService : Service() {

    companion object {
        const val ACTION_PLAY = "com.vrsoundboard.PLAY"
        const val ACTION_STOP_ALL = "com.vrsoundboard.STOP_ALL"
        const val ACTION_QUIT = "com.vrsoundboard.QUIT"
        const val EXTRA_NAME = "name"
        private const val CHANNEL_ID = "soundboard"
    }

    private val players = mutableListOf<MediaPlayer>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Soundboard", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("VR Soundboard")
            .setContentText("Running")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        try {
            startForeground(1, n)
        } catch (e: Exception) {
            // keep working as a plain service if the system refuses foreground promotion
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> intent.getStringExtra(EXTRA_NAME)?.let { play(it) }
            ACTION_STOP_ALL -> stopAll()
            ACTION_QUIT -> { stopAll(); stopSelf() }
        }
        return START_STICKY
    }

    private fun play(name: String) {
        val file = SoundLibrary.find(this, name) ?: return
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { p -> p.release(); players.remove(p) }
            mp.setOnErrorListener { p, _, _ -> p.release(); players.remove(p); true }
            mp.setOnPreparedListener { p -> p.start() }
            players.add(mp)
            mp.prepareAsync()
        } catch (e: Exception) {
            mp.release()
            players.remove(mp)
        }
    }

    private fun stopAll() {
        for (p in players.toList()) {
            try { p.stop() } catch (_: Exception) {}
            p.release()
        }
        players.clear()
    }

    override fun onDestroy() {
        stopAll()
        super.onDestroy()
    }
}
