package com.nexusz.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_REBOOT) {
            // Phone start होने पर Service को automatic start करें
            val serviceIntent = Intent(context, KeepAliveService::class.java)
            ContextCompat.startForegroundService(context, serviceIntent)
        }
    }
}
