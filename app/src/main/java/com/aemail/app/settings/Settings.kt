package com.aemail.app.settings

import android.content.Context
import android.content.SharedPreferences

class Settings(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var accountEmail: String?
        get() = prefs.getString(KEY_EMAIL, null)
        set(value) = prefs.edit().putString(KEY_EMAIL, value).apply()

    var pushEnabled: Boolean
        get() = prefs.getBoolean(KEY_PUSH, true)
        set(value) = prefs.edit().putBoolean(KEY_PUSH, value).apply()

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME, THEME_DARK)
        set(value) = prefs.edit().putInt(KEY_THEME, value).apply()

    var language: Int
        get() = prefs.getInt(KEY_LANGUAGE, LANG_AUTO)
        set(value) = prefs.edit().putInt(KEY_LANGUAGE, value).apply()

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

    var pushIdleStarts: Int
        get() = prefs.getInt(KEY_IDLE_STARTS, 0)
        set(value) = prefs.edit().putInt(KEY_IDLE_STARTS, value).apply()

    var pushExistsEvents: Int
        get() = prefs.getInt(KEY_EXISTS_EVENTS, 0)
        set(value) = prefs.edit().putInt(KEY_EXISTS_EVENTS, value).apply()

    var pushLastExistsAt: Long
        get() = prefs.getLong(KEY_LAST_EXISTS_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_EXISTS_AT, value).apply()

    var pushLastIdleAt: Long
        get() = prefs.getLong(KEY_LAST_IDLE_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_IDLE_AT, value).apply()

    var pushNotifyCount: Int
        get() = prefs.getInt(KEY_NOTIFY_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_NOTIFY_COUNT, value).apply()

    var pushLastPollAt: Long
        get() = prefs.getLong(KEY_LAST_POLL_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_POLL_AT, value).apply()

    var pushPollUnread: Int
        get() = prefs.getInt(KEY_POLL_UNREAD, 0)
        set(value) = prefs.edit().putInt(KEY_POLL_UNREAD, value).apply()

    var pushTranscript: String?
        get() = prefs.getString(KEY_TRANSCRIPT, null)
        set(value) = prefs.edit().putString(KEY_TRANSCRIPT, value).apply()

    var pushMinimalNotification: Boolean
        get() = prefs.getBoolean(KEY_PUSH_MIN_NOTIF, false)
        set(value) = prefs.edit().putBoolean(KEY_PUSH_MIN_NOTIF, value).apply()

    var lastCrash: String?
        get() = prefs.getString(KEY_LAST_CRASH, null)
        set(value) {
            prefs.edit().putString(KEY_LAST_CRASH, value).commit()
        }

    fun clearAccount() {
        prefs.edit().remove(KEY_EMAIL).apply()
    }

    companion object {
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2
        const val THEME_AMOLED = 3

        const val PREFS = "aemail"

        /** Safe to call from attachBaseContext, where applicationContext is still null. */
        fun languageOf(context: Context): Int = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_LANGUAGE, LANG_AUTO)
        }.getOrDefault(LANG_AUTO)

        const val LANG_AUTO = 0
        const val LANG_AR = 1
        const val LANG_EN = 2

        private const val KEY_EMAIL = "account_email"
        private const val KEY_PUSH = "push_enabled"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_LANGUAGE = "language_mode"
        private const val KEY_LAST_CRASH = "last_crash"
        private const val KEY_SCOPE_PROMPTED = "imap_scope_prompted"
        private const val KEY_PUSH_STATUS = "push_status"
        private const val KEY_PUSH_CONNECT_AT = "push_connect_at"
        private const val KEY_PUSH_ERROR = "push_error"
        private const val KEY_PUSH_NOTIFY_AT = "push_notify_at"
        private const val KEY_PUSH_NOTIFY_TEXT = "push_notify_text"
        private const val KEY_PUSH_UID = "push_last_uid"
        private const val KEY_PUSH_MSG_ID = "push_last_msg_id"
        private const val KEY_PUSH_MIN_NOTIF = "push_min_notif"
        private const val KEY_IDLE_STARTS = "push_idle_starts"
        private const val KEY_EXISTS_EVENTS = "push_exists_events"
        private const val KEY_LAST_EXISTS_AT = "push_last_exists_at"
        private const val KEY_LAST_IDLE_AT = "push_last_idle_at"
        private const val KEY_NOTIFY_COUNT = "push_notify_count"
        private const val KEY_LAST_POLL_AT = "push_last_poll_at"
        private const val KEY_POLL_UNREAD = "push_poll_unread"
        private const val KEY_TRANSCRIPT = "push_transcript"
    }
}
