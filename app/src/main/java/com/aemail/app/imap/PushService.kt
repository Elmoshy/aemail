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
import com.aemail.app.LocaleUtil
import com.aemail.app.MainActivity
import com.aemail.app.R
import com.aemail.app.auth.AuthException
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.mail.GmailApi
import com.aemail.app.mail.Logs
import com.aemail.app.mail.GmailMapper
import com.aemail.app.mail.MailSignal
import com.aemail.app.mail.OtpDetector
import com.aemail.app.settings.Settings
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Keeps one IMAP IDLE connection to Gmail open and posts a notification the
 * moment a new message lands. One socket, no polling, no wakeups.
 */
class PushService : Service() {

    private val failureHandler = CoroutineExceptionHandler { _, error ->
        Logs.add("push", "uncaught: " + Logs.stack(error))
        runCatching {
            Settings(this).pushStatus = "offline"
            Settings(this).pushLastError = Logs.describe(error)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + failureHandler)
    private var loop: Job? = null

    @Volatile
    private var client: ImapClient? = null

    private val notified = LinkedHashMap<String, Long>()

    override fun attachBaseContext(base: Context) {
        val wrapped = runCatching { LocaleUtil.wrap(base) }.getOrDefault(base)
        super.attachBaseContext(wrapped)
    }

    override fun onCreate() {
        super.onCreate()
        alive = true
        Logs.add("push", "service created")
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Logs.add("push", "task removed, staying alive")
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        Settings(this).pushStatus = "starting"
        try {
            startAsForeground(getString(R.string.push_connecting))
        } catch (e: Exception) {
            Settings(this).pushStatus = "fgs_failed"
            Settings(this).pushLastError = Logs.describe(e)
            Logs.add("push", "startForeground failed: " + Logs.describe(e))
            stopSelf()
            return START_NOT_STICKY
        }
        if (loop?.isActive != true) {
            loop = scope.launch { runCatching { runLoop() }.onFailure { Logs.add("push", Logs.stack(it)) } }
            scope.launch { runCatching { pollLoop() }.onFailure { Logs.add("push", Logs.stack(it)) } }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        alive = false
        Logs.add("push", "service destroyed")
        runCatching { client?.close() }
        client = null
        scope.cancel()
        super.onDestroy()
    }

    private val auth by lazy { GoogleAuthManager(this) }

    private suspend fun runLoop() {
        val settings = Settings(this)
        var backoff = 2000L

        while (scope.isActive) {
            if (!settings.pushEnabled) {
                settings.pushStatus = "off"
                stopSelf()
                return
            }
            val email = auth.email()
            if (email.isNullOrBlank()) {
                settings.pushStatus = "no_account"
                settings.pushLastError = "no signed-in account with the full mail scope"
                Logs.add("push", "no account with mail scope, waiting")
                updateStatus(getString(R.string.push_no_account))
                delay(60000L)
                continue
            }
            try {
                settings.pushStatus = "token"
                val token = runCatching { auth.imapToken() }
                    .onFailure { Logs.add("push", "token failed: " + Logs.describe(it)) }
                    .getOrThrow()
                val imap = ImapClient(email, token)
                client = imap
                settings.pushStatus = "connecting"
                updateStatus(getString(R.string.push_connecting))
                imap.connect()
                Logs.add("push", "tcp+tls ok to imap.gmail.com:993")
                settings.pushLastError = null
                imap.login()
                Logs.add("push", "AUTHENTICATE XOAUTH2 accepted")
                val box = imap.selectInbox()
                var count = box.exists
                backoff = 2000L
                settings.pushStatus = "connected"
                settings.pushLastConnectAt = System.currentTimeMillis()
                settings.pushLastError = null
                Logs.add("push", "idle session started for $email, inbox=$count, uidNext=${box.uidNext}")
                updateStatus(getString(R.string.push_connected))
                (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(PROBLEM_ID)

                // anything that arrived while we were disconnected
                val lastUid = settings.pushLastUid
                if (lastUid > 0L && box.uidNext > 0L && box.uidNext - 1 > lastUid && box.exists > 0) {
                    val gap = (box.uidNext - 1 - lastUid).coerceAtMost(MAX_MISSED).toInt()
                    val first = (box.exists - gap + 1).coerceAtLeast(1)
                    val missed = runCatching { imap.fetchRange(first, box.exists) }.getOrDefault(emptyList())
                    missed.filter { (it.uid ?: 0L) > lastUid }.forEach { notifyMail(it) }
                }
                if (box.uidNext > 0L) settings.pushLastUid = box.uidNext - 1
                while (scope.isActive) {
                    val fresh = imap.idleForNewMail(count, IDLE_TIMEOUT_MS)
                    saveStats(settings, imap)
                    // a finished IDLE window is a healthy session, not a failure
                    if (settings.pushStatus != "connected") settings.pushStatus = "connected"
                    if (fresh != null) {
                        count = fresh.count
                        Logs.add("push", "idle saw count " + fresh.count)
                        if (fresh.added > 0) {
                            val seenAt = System.currentTimeMillis()
                            val from = fresh.count - fresh.added + 1
                            val mails = runCatching { imap.fetchRange(from, fresh.count) }.getOrDefault(emptyList())
                            Logs.add("push", "new mails: " + mails.size + " (" + from + ".." + fresh.count + ")")
                            for ((index, mail) in mails.withIndex()) {
                                notifyMail(mail)
                                if (index == 0) {
                                    Logs.add(
                                        "push",
                                        "EXISTS to first notification: " + (System.currentTimeMillis() - seenAt) + "ms"
                                    )
                                }
                            }
                            if (mails.isNotEmpty()) {
                                Logs.add(
                                    "push",
                                    "EXISTS to last notification: " + (System.currentTimeMillis() - seenAt) + "ms"
                                )
                                // one more round trip fills in the text and the code for the whole burst
                                val texts = runCatching { imap.fetchTexts(from, fresh.count) }.getOrDefault(emptyMap())
                                for (mail in mails) {
                                    val sequence = mail.sequence ?: continue
                                    val raw = texts[sequence] ?: continue
                                    val body = bodyFromRaw(mail, raw) ?: continue
                                    postMailNotification(mail, body)
                                }
                                Logs.add(
                                    "push",
                                    "EXISTS to last upgrade: " + (System.currentTimeMillis() - seenAt) + "ms"
                                )
                            }
                        }
                    }
                }
                imap.close()
            } catch (e: AuthException) {
                settings.pushStatus = "needs_permission"
                settings.pushLastError = e.message ?: "permission required"
                Logs.add("push", "auth failed: " + (e.message ?: ""))
                updateStatus(getString(R.string.push_needs_permission))
                notifyProblem(getString(R.string.push_needs_permission))
                delay(60000L)
            } catch (e: Exception) {
                settings.pushStatus = "reconnecting"
                settings.pushLastError = Logs.describe(e)
                Logs.add("push", Logs.describe(e))
                updateStatus(getString(R.string.push_offline))
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(60000L)
            } finally {
                client?.let { saveStats(settings, it) }
                runCatching { client?.close() }
                client = null
            }
        }
    }

    /** Keeps the last ten minutes of message ids so IDLE and the fallback poll never double up. */
    private fun rememberNotified(id: String): Boolean {
        val now = System.currentTimeMillis()
        synchronized(notified) {
            notified.entries.removeAll { now - it.value > 10 * 60 * 1000L }
            val previous = notified[id]
            notified[id] = now
            return previous == null
        }
    }

    private fun saveStats(settings: Settings, imap: ImapClient) {
        settings.pushIdleStarts = imap.idleStarts
        settings.pushExistsEvents = imap.existsEvents
        settings.pushLastExistsAt = imap.lastExistsAt
        settings.pushLastIdleAt = imap.lastIdleAt
        settings.pushTranscript = imap.transcriptTail(40)
    }

    /** Safety net: once a minute check the newest unread through Gmail itself. */
    private suspend fun pollLoop() {
        val settings = Settings(this)
        while (scope.isActive) {
            delay(POLL_INTERVAL_MS)
            if (!settings.pushEnabled) return
            runCatching {
                val token = auth.gmailToken()
                val (ids, _) = GmailApi.listIds(token, "INBOX", null, "is:unread")
                settings.pushLastPollAt = System.currentTimeMillis()
                settings.pushPollUnread = ids.size
                val newest = ids.firstOrNull() ?: return@runCatching
                val last = settings.pushLastMessageId
                if (last.isNullOrBlank()) {
                    settings.pushLastMessageId = newest
                    return@runCatching
                }
                if (!ImapProtocol.isNewer(newest, last)) return@runCatching
                val item = GmailMapper.toItem(GmailApi.getMessage(token, newest, "metadata"))
                Logs.add("push", "poll found " + newest)
                notifyMail(NewMail(gmailId = newest, from = item.fromName, subject = item.subject))
            }.onFailure { Logs.add("push", "poll failed: " + Logs.describe(it)) }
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

    private fun serviceNotification(text: String): Notification {
        val minimal = Settings(this).pushMinimalNotification
        return NotificationCompat.Builder(this, App.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_mail)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(if (minimal) getString(R.string.push_service_short) else text)
            .setSubText(null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setContentIntent(appIntent())
            .build()
    }

    private fun broadcast(action: String, id: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            requestCode,
            MailActionReceiver.intent(this, action, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun appIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun updateStatus(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (canNotify()) manager.notify(SERVICE_ID, serviceNotification(text))
    }

    /** What the message itself says, plus the code found in it if any. */
    private class Body(val text: String?, val code: String?)

    /**
     * Posts the notification from the IMAP headers first, so it lands in about a second,
     * and only then fills in the message text and any code, on the same notification.
     */
    private suspend fun notifyMail(mail: NewMail) {
        val id = mail.gmailId?.takeIf { it.isNotBlank() }
        if (id != null && !rememberNotified(id)) {
            Logs.add("push", "already notified " + id + ", skipping")
            return
        }
        postMailNotification(mail, null)
        // the notification is already on screen; the text upgrade never holds up the next one
        scope.launch {
            val body = runCatching { withTimeout(8000L) { fetchBody(mail) } }.getOrNull() ?: return@launch
            if (body.text == null && body.code == null) return@launch
            postMailNotification(mail, body)
        }
    }

    private suspend fun fetchBody(mail: NewMail): Body {
        val id = mail.gmailId
        var text = ""
        if (!id.isNullOrBlank()) {
            text = runCatching {
                val token = auth.gmailToken()
                val detail = GmailMapper.toDetail(GmailApi.getMessage(token, id))
                detail.text ?: detail.html?.let { stripHtml(it) }.orEmpty()
            }.onFailure { Logs.add("push", "body via gmail failed: " + Logs.describe(it)) }
                .getOrDefault("")
        }

        val clean = text
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
            .take(BODY_CHARS)
        val code = OtpDetector.find(mail.subject + "\n" + clean)
        Logs.add("push", "body " + clean.length + " chars, code=" + (code ?: "none"))
        return Body(clean.ifBlank { null }, code)
    }

    /** Text straight from the IMAP body: quoted-printable undone, base64 left to Gmail. */
    private fun bodyFromRaw(mail: NewMail, raw: String): Body? {
        val decoded = raw
            .replace(Regex("=\\r?\\n"), "")
            .replace(Regex("=[0-9A-Fa-f]{2}")) { match ->
                runCatching { match.value.drop(1).toInt(16).toChar().toString() }.getOrDefault(" ")
            }
        val clean = decoded
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
            .take(BODY_CHARS)
        if (clean.isBlank()) return null
        val code = OtpDetector.find(mail.subject + "\n" + clean)
        Logs.add("push", "imap body " + clean.length + " chars, code=" + (code ?: "none"))
        return Body(clean, code)
    }

    private suspend fun postMailNotification(mail: NewMail, body: Body?) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!canNotify()) return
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
        val code = body?.code
        val codeLine = if (code != null) getString(R.string.code_label, code) else null

        // collapsed: sender + subject. open: the subject and what the message says, code last.
        val big = buildString {
            append(subject)
            body?.text?.let { text ->
                append("\n\n")
                append(text)
            }
            if (codeLine != null) {
                append("\n\n")
                append(codeLine)
            }
        }

        val builder = NotificationCompat.Builder(this, App.CHANNEL_MAIL)
            .setSmallIcon(R.drawable.ic_stat_mail)
            .setContentTitle(title)
            .setContentText(subject)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)

        val messageId = mail.gmailId
        if (!messageId.isNullOrBlank()) {
            builder.addAction(
                0,
                getString(R.string.action_mark_read),
                broadcast(MailActionReceiver.ACTION_READ, messageId, key + 1)
            )
            builder.addAction(
                0,
                getString(R.string.action_trash),
                broadcast(MailActionReceiver.ACTION_TRASH, messageId, key + 2)
            )
        }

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
        if (body != null) return
        MailSignal.bump()
        val settings = Settings(this)
        settings.pushNotifyCount = settings.pushNotifyCount + 1
        settings.pushLastNotifyAt = System.currentTimeMillis()
        settings.pushLastNotifyText = title + " — " + subject
        mail.gmailId?.let {
            val last = settings.pushLastMessageId
            if (last.isNullOrBlank() || ImapProtocol.isNewer(it, last)) settings.pushLastMessageId = it
        }
        mail.uid?.let { settings.pushLastUid = it }
        if (code == null) Logs.add("push", "notified: " + title)
    }

    private fun notifyProblem(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!canNotify()) return
        val notification = NotificationCompat.Builder(this, App.CHANNEL_SYSTEM)
            .setSmallIcon(R.drawable.ic_stat_mail)
            .setContentTitle(getString(R.string.push_section))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(appIntent())
            .build()
        manager.notify(PROBLEM_ID, notification)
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
        @Volatile
        var alive: Boolean = false

        const val ACTION_START = "com.aemail.app.push.START"
        const val ACTION_STOP = "com.aemail.app.push.STOP"
        private const val SERVICE_ID = 1001
        private const val PROBLEM_ID = 1002
        private const val IDLE_TIMEOUT_MS = 25 * 60 * 1000

        /** Only a safety net now that IDLE carries the push: five minutes is plenty. */
        private const val POLL_INTERVAL_MS = 5 * 60 * 1000L
        private const val BODY_CHARS = 500
        private const val MAX_MISSED = 10L

        fun start(context: Context) {
            val intent = Intent(context, PushService::class.java).setAction(ACTION_START)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PushService::class.java))
        }
    }
}
