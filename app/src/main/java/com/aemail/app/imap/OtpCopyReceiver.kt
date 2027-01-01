package com.aemail.app.imap

import android.content.ClipData
import android.content.ClipboardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.aemail.app.R

/** Copies a code straight from the notification, without opening the app. */
class OtpCopyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val code = intent.getStringExtra(EXTRA_CODE) ?: return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
        Toast.makeText(context, context.getString(R.string.code_copied, code), Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val ACTION_COPY = "com.aemail.app.COPY_CODE"
        const val EXTRA_CODE = "extra_code"
    }
}
