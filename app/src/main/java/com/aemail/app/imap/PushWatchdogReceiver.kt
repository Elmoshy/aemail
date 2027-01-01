package com.aemail.app.imap

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aemail.app.mail.Logs
import com.aemail.app.settings.Settings

/** Every 15 minutes: if the push service died, start it again. */
class PushWatchdogReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return
        val settings = Settings(context)
        if (!settings.pushEnabled) return
        if (settings.accountEmail.isNullOrBlank()) return
        if (PushService.alive) {
            Logs.add("watchdog", "service alive, status=" + (settings.pushStatus ?: "?"))
            return
        }
        Logs.add("watchdog", "service is not alive, restarting it")
        PushService.start(context)
    }

    companion object {
        private const val ACTION = "com.aemail.app.WATCHDOG"
        private const val INTERVAL_MS = 15 * 60 * 1000L

        fun schedule(context: Context) {
            val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, PushWatchdogReceiver::class.java).setAction(ACTION)
            val pending = PendingIntent.getBroadcast(
                context, 42, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                manager.setInexactRepeating(
                    AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + INTERVAL_MS,
                    INTERVAL_MS,
                    pending
                )
                Logs.add("watchdog", "scheduled every 15 minutes")
            }
        }
    }
}
