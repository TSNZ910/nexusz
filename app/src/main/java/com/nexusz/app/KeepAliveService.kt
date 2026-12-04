package com.nexusz.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class KeepAliveService : Service() {

    companion object {
        const val CHANNEL_ID = "NexusZ_KeepAlive_Channel"
        const val NOTIFICATION_ID = 101
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        acquireWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Notification बनाएं ताकि यह Foreground Service बन जाए
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("NEXUS-Z Mesh Active")
            .setContentText("Running in background to relay messages...")
            .setSmallIcon(R.drawable.ic_notif) // अपने icon का नाम यहाँ दें
            .setOngoing(true) // User इसे swipe करके बंद नहीं कर सकता
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        startForeground(NOTIFICATION_ID, notification)

        // START_STICKY का मतलब: अगर Android इसे बंद भी कर दे, तो वह इसे दोबारा start करेगा
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        releaseWakeLock()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Mesh Background Service",
                NotificationManager.IMPORTANCE_LOW // Low importance ताकि user को बार-बार notification न आए
            )
            channel.description = "Keeps NEXUS-Z running for Mesh Relay"
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun acquireWakeLock() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "NexusZ::KeepAliveWakeLock"
        )
        wakeLock?.acquire(10 * 60 * 1000L) // 10 मिनट का WakeLock (Service इसे renew करता रहेगा)
    }

    private fun releaseWakeLock() {
        wakeLock?.release()
    }
}
