package com.aemail.app

import android.app.Application
import android.app.NotificationChannel
import android.content.Context
import android.os.Build
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.aemail.app.mail.Logs

class App : Application() {

    private fun installCrashHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Logs.add("crash", Logs.stack(error))
            runCatching { com.aemail.app.settings.Settings(this).lastCrash = Logs.stack(error) }
            reportCrash(error)
            previous?.uncaughtException(thread, error)
        }
    }

    private fun reportCrash(error: Throwable) {
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL_CRASH, "Crash", NotificationManager.IMPORTANCE_HIGH)
                )
            }
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(
                this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val detail = Logs.describe(error)
            val notification = NotificationCompat.Builder(this, CHANNEL_CRASH)
                .setSmallIcon(R.drawable.ic_stat_mail)
                .setContentTitle(getString(R.string.crash_notification))
                .setContentText(detail.take(200))
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail.take(900)))
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()
            manager.notify(CRASH_ID, notification)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Logs.init(this)
        installCrashHandler()
        runCatching { com.aemail.app.imap.PushWatchdogReceiver.schedule(this) }
        runCatching { createChannels() }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = LocaleUtil.wrap(this).getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val text = LocaleUtil.wrap(this)

        val mail = NotificationChannel(
            CHANNEL_MAIL,
            text.getString(R.string.channel_mail),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = text.getString(R.string.channel_mail_desc)
            enableVibration(true)
            setShowBadge(true)
        }

        val service = NotificationChannel(
            CHANNEL_SERVICE,
            text.getString(R.string.channel_service),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = text.getString(R.string.channel_service_desc)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
        }

        val system = NotificationChannel(
            CHANNEL_SYSTEM,
            text.getString(R.string.channel_system),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = text.getString(R.string.channel_system_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannel(mail)
        manager.createNotificationChannel(service)
        manager.createNotificationChannel(system)
    }

    companion object {
        @Volatile
        private var crashHandlerInstalled = false

        const val CHANNEL_MAIL = "mail"
        const val CHANNEL_SERVICE = "service"
        const val CHANNEL_SYSTEM = "system"
        const val CHANNEL_CRASH = "crash"
        private const val CRASH_ID = 4242
    }
}
