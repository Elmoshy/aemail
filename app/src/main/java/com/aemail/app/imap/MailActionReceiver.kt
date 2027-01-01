package com.aemail.app.imap

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aemail.app.auth.GoogleAuthManager
import com.aemail.app.mail.Logs
import com.aemail.app.mail.MailRepository
import com.aemail.app.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The buttons on a mail notification: mark read, trash, copy the code. */
class MailActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val id = intent.getStringExtra(EXTRA_ID)?.takeIf { it.isNotBlank() } ?: return
        val action = intent.action ?: return
        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repository = MailRepository(GoogleAuthManager(appContext), Settings(appContext))
                when (action) {
                    ACTION_READ -> repository.markRead(id, true)
                    ACTION_TRASH -> repository.trash(id)
                }
                Logs.add("notify", action + " " + id + " -> " + "done")
                runCatching {
                    val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    manager?.cancel(id.hashCode())
                }
            } catch (error: Throwable) {
                Logs.add("notify", action + " " + id + " -> " + Logs.describe(error))
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_READ = "com.aemail.app.MAIL_READ"
        const val ACTION_TRASH = "com.aemail.app.MAIL_TRASH"
        const val EXTRA_ID = "extra_message_id"

        fun intent(context: Context, action: String, id: String): Intent =
            Intent(context, MailActionReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_ID, id)
            }
    }
}
