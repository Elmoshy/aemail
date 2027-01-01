package com.aemail.app

import android.content.Context
import android.content.res.Configuration
import com.aemail.app.settings.Settings
import java.util.Locale

/**
 * Applies the language picked in Settings to any context that shows text.
 *
 * It runs from attachBaseContext, where an Application has no applicationContext
 * yet, so it reads the preference straight off the context it was given and never
 * throws: a language preference must not be able to stop the app from starting.
 */
object LocaleUtil {

    fun localeFor(mode: Int): Locale? = when (mode) {
        Settings.LANG_AR -> Locale("ar")
        Settings.LANG_EN -> Locale.forLanguageTag("en")
        else -> null
    }

    fun wrap(context: Context): Context {
        val mode = Settings.languageOf(context)
        val locale = localeFor(mode) ?: return context
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }
}
