package com.example.midirelay

import android.app.*
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** 再生中だけフォアグラウンドに常駐し、CPUスリープを防ぐ */
class PlaybackService : Service() {
    private val scope = MainScope()
    private var watcher: Job? = null
    private lateinit var wakeLock: PowerManager.WakeLock

    override fun onCreate() {
        super.onCreate()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MidiRelay:play")
        wakeLock.acquire()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("play", "再生", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "play")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("MIDI Relay 再生中")
            .setContentText(Player.state.value.name)
            .setContentIntent(open).build())
        Player.play()
        watcher?.cancel()
        watcher = scope.launch {
            // 再生開始を待ってから、終了・停止を監視する
            Player.state.map { it.status == Status.PLAYING }
                .dropWhile { !it }.first { !it }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() {
        scope.cancel()
        if (wakeLock.isHeld) wakeLock.release()
        super.onDestroy()
    }
}
