package com.aemail.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.aemail.app.mail.Logs

class App : Application() {

    private fun installCrashHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Logs.add("crash", Logs.stack(error))
            previous?.uncaughtException(thread, error)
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
        val manager = LocaleUtil.wrap(this).getSystemService(NotificationManager::class.java) ?: return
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
        }

        manager.createNotificationChannel(mail)
        manager.createNotificationChannel(service)
    }

    companion object {
        @Volatile
        private var crashHandlerInstalled = false

        const val CHANNEL_MAIL = "mail"
        const val CHANNEL_SERVICE = "service"
    }
}
