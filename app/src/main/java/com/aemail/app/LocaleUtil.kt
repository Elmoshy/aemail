package com.aemail.app

import android.content.Context
import android.content.res.Configuration
import com.aemail.app.settings.Settings
import java.util.Locale

/** Applies the language picked in Settings to any context that shows text. */
object LocaleUtil {

    fun localeFor(mode: Int): Locale? = when (mode) {
        Settings.LANG_AR -> Locale("ar")
        Settings.LANG_EN -> Locale.forLanguageTag("en")
        else -> null
    }

    fun wrap(context: Context): Context {
        val locale = localeFor(Settings(context).language) ?: return context
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return context.createConfigurationContext(config)
    }
}
