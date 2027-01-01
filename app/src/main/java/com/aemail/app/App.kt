package com.aemail.app

import android.app.Application
import android.content.Context
import android.app.NotificationChannel
import android.app.NotificationManager
import com.aemail.app.mail.Logs

class App : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(LocaleUtil.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        Logs.init(this)
        com.aemail.app.imap.PushWatchdogReceiver.schedule(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Logs.add("crash", Logs.stack(error))
            previous?.uncaughtException(thread, error)
        }
        createChannels()
    }

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return

        val mail = NotificationChannel(
            CHANNEL_MAIL,
            getString(R.string.channel_mail),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_mail_desc)
            enableVibration(true)
            setShowBadge(true)
        }

        val service = NotificationChannel(
            CHANNEL_SERVICE,
            getString(R.string.channel_service),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.channel_service_desc)
            setShowBadge(false)
        }

        manager.createNotificationChannel(mail)
        manager.createNotificationChannel(service)
    }

    companion object {
        const val CHANNEL_MAIL = "mail"
        const val CHANNEL_SERVICE = "service"
    }
}
