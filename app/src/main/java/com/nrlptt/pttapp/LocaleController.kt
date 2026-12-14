package com.nrlptt.pttapp

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

object LocaleController {
    const val SYSTEM = "system"
    const val CHINESE = "chinese"
    const val ENGLISH = "english"

    fun language(context: Context): String = context.getSharedPreferences("nrl_settings", Context.MODE_PRIVATE)
        .getString("app_language", SYSTEM) ?: SYSTEM

    fun setLanguage(context: Context, language: String) {
        require(language in setOf(SYSTEM, CHINESE, ENGLISH))
        context.getSharedPreferences("nrl_settings", Context.MODE_PRIVATE).edit().putString("app_language", language).apply()
        Locale.setDefault(locale(context, language))
    }

    fun wrap(context: Context): Context {
        val locale = locale(context, language(context))
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLocales(LocaleList(locale))
        configuration.setLayoutDirection(locale)
        return context.createConfigurationContext(configuration)
    }

    private fun locale(context: Context, selected: String): Locale = when (selected) {
        CHINESE -> Locale.SIMPLIFIED_CHINESE
        ENGLISH -> Locale.ENGLISH
        else -> android.content.res.Resources.getSystem().configuration.locales[0]
    }
}
