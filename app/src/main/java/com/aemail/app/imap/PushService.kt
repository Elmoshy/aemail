package com.aemail.app.imap

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aemail.app.App
import com.aemail.app.MainActivity
import com.aemail.app.R
import com.aemail.app.auth.AuthException
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.mail.GmailApi
import com.aemail.app.mail.GmailMapper
import com.aemail.app.mail.OtpDetector
import com.aemail.app.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps one IMAP IDLE connection to Gmail open and posts a notification the
 * moment a new message lands. One socket, no polling, no wakeups.
 */
class PushService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null

    @Volatile
    private var client: ImapClient? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground(getString(R.string.push_connecting))
        if (loop?.isActive != true) {
            loop = scope.launch { runLoop() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { client?.close() }
        client = null
        scope.cancel()
        super.onDestroy()
    }

    private val auth by lazy { GoogleAuthManager(this) }

    private suspend fun runLoop() {
        val settings = Settings(this)
        var backoff = 5000L

        while (scope.isActive) {
            if (!settings.pushEnabled) {
                stopSelf()
                return
            }
            val email = auth.email()
            if (email.isNullOrBlank()) {
                stopSelf()
                return
            }
            try {
                val token = auth.imapToken()
                val imap = ImapClient(email, token)
                client = imap
                imap.connect()
                imap.login()
                var count = imap.selectInbox()
                backoff = 5000L
                updateStatus(getString(R.string.push_connected))
                while (scope.isActive) {
                    val fresh = imap.idleForNewMail(count, IDLE_TIMEOUT_MS)
                    if (fresh != null) {
                        count = fresh
                        val mail = runCatching { imap.fetchNewest(fresh) }.getOrNull()
                        if (mail != null) notifyMail(mail)
                    }
                }
                imap.close()
            } catch (e: AuthException) {
                updateStatus(getString(R.string.push_needs_permission))
                delay(20000L)
                stopSelf()
                return
            } catch (e: Exception) {
                updateStatus(getString(R.string.push_offline))
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(300000L)
            } finally {
                runCatching { client?.close() }
                client = null
            }
        }
    }

    private fun startAsForeground(text: String) {
        val notification = serviceNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(SERVICE_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(SERVICE_ID, notification)
        }
    }

    private fun serviceNotification(text: String): Notification =
        NotificationCompat.Builder(this, App.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_mail)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(appIntent())
            .build()

    private fun appIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateStatus(text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (canNotify()) manager.notify(SERVICE_ID, serviceNotification(text))
    }

    private suspend fun notifyMail(mail: NewMail) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (!canNotify()) return

        val code = runCatching { detectCode(mail) }.getOrNull()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!mail.gmailId.isNullOrBlank()) putExtra(MainActivity.EXTRA_MESSAGE_ID, mail.gmailId)
        }
        val key = (mail.gmailId ?: mail.subject).hashCode()
        val pending = PendingIntent.getActivity(
            this, key, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = mail.from.ifBlank { getString(R.string.unknown_sender) }
        val subject = mail.subject.ifBlank { getString(R.string.no_subject) }
        val codeLine = if (code != null) getString(R.string.code_label, code) else null

        val big = buildString {
            if (codeLine != null) {
                append(codeLine)
                append("\n\n")
            }
            append(subject)
        }

        val builder = NotificationCompat.Builder(this, App.CHANNEL_MAIL)
            .setSmallIcon(R.drawable.ic_stat_mail)
            .setContentTitle(title)
            .setContentText(codeLine ?: subject)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pending)

        if (code != null) {
            val copyIntent = Intent(this, OtpCopyReceiver::class.java).apply {
                action = OtpCopyReceiver.ACTION_COPY
                putExtra(OtpCopyReceiver.EXTRA_CODE, code)
            }
            val copyPending = PendingIntent.getBroadcast(
                this, key + 7, copyIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, getString(R.string.copy_code), copyPending)
        }

        manager.notify(key, builder.build())
    }

    /** Reads the message text through Gmail (same account, no third party) and looks for a code. */
    private suspend fun detectCode(mail: NewMail): String? {
        val subject = mail.subject
        val id = mail.gmailId
        if (id.isNullOrBlank()) return OtpDetector.find(subject)
        val body = runCatching {
            val token = auth.gmailToken()
            val detail = GmailMapper.toDetail(GmailApi.getMessage(token, id))
            val text = detail.text ?: detail.html?.let { stripHtml(it) }
            text.orEmpty().take(4000)
        }.getOrDefault("")
        return OtpDetector.find(subject + "\n" + body)
    }

    private fun stripHtml(html: String): String =
        html.replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace(Regex("\\s+"), " ")

    private fun canNotify(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    companion object {
        const val ACTION_START = "com.aemail.app.push.START"
        const val ACTION_STOP = "com.aemail.app.push.STOP"
        private const val SERVICE_ID = 1001
        private const val IDLE_TIMEOUT_MS = 25 * 60 * 1000

        fun start(context: Context) {
            val intent = Intent(context, PushService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PushService::class.java))
        }
    }
}
