package com.litemail.app.push

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.litemail.app.data.auth.GoogleAuthManager
import com.litemail.app.data.local.LiteMailDatabase
import com.litemail.app.data.remote.GmailApiService
import com.litemail.app.data.remote.GmailRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles Mark Read / Archive buttons straight from the notification shade
 * without ever opening the UI.
 */
class MailActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val emailId = intent.getStringExtra(EXTRA_EMAIL_ID) ?: return
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        val pendingResult = goAsync()

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(notifId)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val auth = GoogleAuthManager(context.applicationContext)
                val db = LiteMailDatabase.getInstance(context.applicationContext)
                val repo = GmailRepository(auth, GmailApiService.create(), db.emailDao())

                when (intent.action) {
                    ACTION_MARK_READ -> repo.markRead(emailId, read = true)
                    ACTION_ARCHIVE -> repo.archive(emailId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MARK_READ = "com.litemail.app.ACTION_MARK_READ"
        const val ACTION_ARCHIVE = "com.litemail.app.ACTION_ARCHIVE"
        const val EXTRA_EMAIL_ID = "extra_email_id"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}
