package com.litemail.app.push

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.litemail.app.LiteMailApp
import com.litemail.app.MainActivity
import com.litemail.app.data.auth.GoogleAuthManager
import com.litemail.app.data.local.LiteMailDatabase
import com.litemail.app.data.remote.GmailApiService
import com.litemail.app.data.remote.GmailRepository
import kotlinx.coroutines.runBlocking

/**
 * Zero-battery Push Receiver:
 * App stays 100% asleep in the background until Google Pub/Sub triggers a
 * high-priority FCM message. This service wakes for ~1–2 seconds, fetches the
 * newest unread Gmail message, posts a notification with quick actions, and stops.
 */
class LiteMailMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Store locally so user can copy/register it with their push-backend Cloud Function
        getSharedPreferences("litemail_push", MODE_PRIVATE)
            .edit()
            .putString("fcm_token", token)
            .apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val authManager = GoogleAuthManager(applicationContext)
        if (authManager.getSignedInAccount() == null) return

        val db = LiteMailDatabase.getInstance(applicationContext)
        val repo = GmailRepository(authManager, GmailApiService.create(), db.emailDao())

        val latest = runBlocking { repo.fetchLatestUnread(maxResults = 1).getOrNull()?.firstOrNull() }
            ?: return

        val manager = getSystemService(NotificationManager::class.java)
        val notifId = latest.id.hashCode()

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_MESSAGE_ID, latest.id)
        }
        val openPending = PendingIntent.getActivity(
            this, notifId, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val markReadIntent = Intent(this, MailActionReceiver::class.java).apply {
            action = MailActionReceiver.ACTION_MARK_READ
            putExtra(MailActionReceiver.EXTRA_EMAIL_ID, latest.id)
            putExtra(MailActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val markReadPending = PendingIntent.getBroadcast(
            this, notifId + 1, markReadIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val archiveIntent = Intent(this, MailActionReceiver::class.java).apply {
            action = MailActionReceiver.ACTION_ARCHIVE
            putExtra(MailActionReceiver.EXTRA_EMAIL_ID, latest.id)
            putExtra(MailActionReceiver.EXTRA_NOTIF_ID, notifId)
        }
        val archivePending = PendingIntent.getBroadcast(
            this, notifId + 2, archiveIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, LiteMailApp.NEW_MAIL_CHANNEL_ID)
            .setSmallIcon(com.litemail.app.R.drawable.ic_stat_aemail)
            .setContentTitle(latest.senderName)
            .setContentText(latest.subject)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${latest.subject}\n${latest.snippet}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Mark read", markReadPending)
            .addAction(0, "Archive", archivePending)
            .build()

        manager.notify(notifId, notification)
    }
}
