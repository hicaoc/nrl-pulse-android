package com.nrlptt.pttapp

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale

object LocaleController {
    const val SYSTEM = "system"
    const val CHINESE = "chinese"
    const val TRADITIONAL_CHINESE = "zh-Hant"
    const val ENGLISH = "english"
    const val JAPANESE = "ja"
    const val KOREAN = "ko"
    const val GERMAN = "de"
    const val FRENCH = "fr"
    const val SPANISH = "es"
    const val RUSSIAN = "ru"

    val SUPPORTED_LANGUAGES: Set<String> = linkedSetOf(
        SYSTEM,
        CHINESE,
        TRADITIONAL_CHINESE,
        ENGLISH,
        JAPANESE,
        KOREAN,
        GERMAN,
        FRENCH,
        SPANISH,
        RUSSIAN,
    )

    fun language(context: Context): String {
        val saved = context.getSharedPreferences("nrl_settings", Context.MODE_PRIVATE)
            .getString("app_language", SYSTEM) ?: SYSTEM
        return if (saved in SUPPORTED_LANGUAGES) saved else SYSTEM
    }

    fun setLanguage(context: Context, language: String) {
        val normalized = if (language in SUPPORTED_LANGUAGES) language else SYSTEM
        context.getSharedPreferences("nrl_settings", Context.MODE_PRIVATE).edit().putString("app_language", normalized).apply()
        Locale.setDefault(localeFor(normalized))
    }

    fun wrap(context: Context): Context = runCatching {
        val locale = localeFor(language(context))
        Locale.setDefault(locale)
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(locale)
        configuration.setLocales(LocaleList(locale))
        configuration.setLayoutDirection(locale)
        context.createConfigurationContext(configuration)
    }.getOrDefault(context)

    fun nativeDisplayName(code: String): String? = when (code) {
        CHINESE -> "简体中文"
        TRADITIONAL_CHINESE -> "繁體中文"
        ENGLISH -> "English"
        JAPANESE -> "日本語"
        KOREAN -> "한국어"
        GERMAN -> "Deutsch"
        FRENCH -> "Français"
        SPANISH -> "Español"
        RUSSIAN -> "Русский"
        else -> null
    }

    internal fun localeFor(selected: String): Locale = when (selected) {
        CHINESE -> Locale.SIMPLIFIED_CHINESE
        TRADITIONAL_CHINESE -> Locale.forLanguageTag("zh-Hant")
        ENGLISH -> Locale.ENGLISH
        JAPANESE -> Locale.JAPANESE
        KOREAN -> Locale.KOREAN
        GERMAN -> Locale.GERMAN
        FRENCH -> Locale.FRENCH
        SPANISH -> Locale.forLanguageTag("es")
        RUSSIAN -> Locale.forLanguageTag("ru")
        else -> runCatching {
            val locales = android.content.res.Resources.getSystem().configuration.locales
            if (!locales.isEmpty) locales[0] else Locale.getDefault()
        }.getOrDefault(Locale.getDefault())
    }
}
