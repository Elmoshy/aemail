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
        get() = prefs.getInt(KEY_THEME, THEME_SYSTEM)
        set(value) = prefs.edit().putInt(KEY_THEME, value).apply()

    var imapScopePrompted: Boolean
        get() = prefs.getBoolean(KEY_SCOPE_PROMPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_SCOPE_PROMPTED, value).apply()

    fun clearAccount() {
        prefs.edit().remove(KEY_EMAIL).apply()
    }

    companion object {
        const val THEME_SYSTEM = 0
        const val THEME_LIGHT = 1
        const val THEME_DARK = 2

        private const val KEY_EMAIL = "account_email"
        private const val KEY_PUSH = "push_enabled"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_SCOPE_PROMPTED = "imap_scope_prompted"
    }
}
