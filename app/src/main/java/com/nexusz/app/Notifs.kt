package com.nexusz.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object Notifs {

    const val CH_MSG = "nexusz_msg_channel"
    private const val CH_NAME = "NEXUS-Z Messages"

    fun ensure(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = mgr.getNotificationChannel(CH_MSG)
            if (existing == null) {
                val ch = NotificationChannel(
                    CH_MSG,
                    CH_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                )
                ch.description = "Secure message notifications"
                ch.enableVibration(true)
                ch.enableLights(true)
                mgr.createNotificationChannel(ch)
            }
        }
    }
}
