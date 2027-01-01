package com.aemail.app.settings

import android.content.Context
import android.content.SharedPreferences

class Settings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("aemail", Context.MODE_PRIVATE)

    var accountEmail: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(value) = prefs.edit().putString(KEY_EMAIL, value).apply()

    var pushEnabled: Boolean
        get() = prefs.getBoolean(KEY_PUSH, true)
        set(value) = prefs.edit().putBoolean(KEY_PUSH, value).apply()

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME, THEME_DARK)
        set(value) = prefs.edit().putInt(KEY_THEME, value).apply()

    var imapScopePrompted: Boolean
        get() = prefs.getBoolean(KEY_SCOPE_PROMPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_SCOPE_PROMPTED, value).apply()

    var pushStatus: String?
        get() = prefs.getString(KEY_PUSH_STATUS, null)
        set(value) = prefs.edit().putString(KEY_PUSH_STATUS, value).apply()

    var pushLastConnectAt: Long
        get() = prefs.getLong(KEY_PUSH_CONNECT_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_PUSH_CONNECT_AT, value).apply()

    var pushLastError: String?
        get() = prefs.getString(KEY_PUSH_ERROR, null)
        set(value) = prefs.edit().putString(KEY_PUSH_ERROR, value).apply()

    var pushLastNotifyAt: Long
        get() = prefs.getLong(KEY_PUSH_NOTIFY_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_PUSH_NOTIFY_AT, value).apply()

    var pushLastNotifyText: String?
        get() = prefs.getString(KEY_PUSH_NOTIFY_TEXT, null)
        set(value) = prefs.edit().putString(KEY_PUSH_NOTIFY_TEXT, value).apply()

    var pushLastUid: Long
        get() = prefs.getLong(KEY_PUSH_UID, 0L)
        set(value) = prefs.edit().putLong(KEY_PUSH_UID, value).apply()

    var pushLastMessageId: String?
        get() = prefs.getString(KEY_PUSH_MSG_ID, null)
        set(value) = prefs.edit().putString(KEY_PUSH_MSG_ID, value).apply()

    var pushMinimalNotification: Boolean
        get() = prefs.getBoolean(KEY_PUSH_MIN_NOTIF, false)
        set(value) = prefs.edit().putBoolean(KEY_PUSH_MIN_NOTIF, value).apply()

    fun clearAccount() {
        prefs.edit().remove(KEY_EMAIL).apply()
    }

    companion object {
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2
        const val THEME_AMOLED = 3

        private const val KEY_EMAIL = "account_email"
        private const val KEY_PUSH = "push_enabled"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_SCOPE_PROMPTED = "imap_scope_prompted"
        private const val KEY_PUSH_STATUS = "push_status"
        private const val KEY_PUSH_CONNECT_AT = "push_connect_at"
        private const val KEY_PUSH_ERROR = "push_error"
        private const val KEY_PUSH_NOTIFY_AT = "push_notify_at"
        private const val KEY_PUSH_NOTIFY_TEXT = "push_notify_text"
        private const val KEY_PUSH_UID = "push_last_uid"
        private const val KEY_PUSH_MSG_ID = "push_last_msg_id"
        private const val KEY_PUSH_MIN_NOTIF = "push_min_notif"
    }
}
