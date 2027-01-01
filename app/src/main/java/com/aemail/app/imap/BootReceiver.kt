package com.aemail.app.imap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aemail.app.settings.Settings

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return
        val settings = Settings(context)
        if (!settings.pushEnabled) return
        if (settings.accountEmail.isNullOrBlank()) return
        PushWatchdogReceiver.schedule(context)
        PushService.start(context)
    }
}
