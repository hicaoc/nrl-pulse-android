package com.nrlptt.pttapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocaleControllerTest {
    @Test
    fun supportedLanguagesContainAllTenOptions() {
        val expected = setOf(
            "system",
            "chinese",
            "zh-Hant",
            "english",
            "ja",
            "ko",
            "de",
            "fr",
            "es",
            "ru",
        )
        assertEquals(expected, LocaleController.SUPPORTED_LANGUAGES)
    }

    @Test
    fun localeForMapsEveryLanguageCode() {
        assertEquals("zh", LocaleController.localeFor("chinese").language)
        assertEquals("CN", LocaleController.localeFor("chinese").country)
        assertEquals("zh-Hant", LocaleController.localeFor("zh-Hant").toLanguageTag())
        assertEquals("en", LocaleController.localeFor("english").language)
        assertEquals("ja", LocaleController.localeFor("ja").language)
        assertEquals("ko", LocaleController.localeFor("ko").language)
        assertEquals("de", LocaleController.localeFor("de").language)
        assertEquals("fr", LocaleController.localeFor("fr").language)
        assertEquals("es", LocaleController.localeFor("es").language)
        assertEquals("ru", LocaleController.localeFor("ru").language)
    }

    @Test
    fun nativeDisplayNameMatchesAllSupportedLanguages() {
        assertNull(LocaleController.nativeDisplayName("system"))
        assertEquals("简体中文", LocaleController.nativeDisplayName("chinese"))
        assertEquals("繁體中文", LocaleController.nativeDisplayName("zh-Hant"))
        assertEquals("English", LocaleController.nativeDisplayName("english"))
        assertEquals("日本語", LocaleController.nativeDisplayName("ja"))
        assertEquals("한국어", LocaleController.nativeDisplayName("ko"))
        assertEquals("Deutsch", LocaleController.nativeDisplayName("de"))
        assertEquals("Français", LocaleController.nativeDisplayName("fr"))
        assertEquals("Español", LocaleController.nativeDisplayName("es"))
        assertEquals("Русский", LocaleController.nativeDisplayName("ru"))
        assertTrue(LocaleController.nativeDisplayName("unknown") == null)
    }
}
