package com.nrlptt.pttapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocaleControllerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var original: String
    @Before fun save() { original = LocaleController.language(context) }
    @After fun restore() { LocaleController.setLanguage(context, original) }

    @Test fun chineseEnglishAndProcessPreferenceRestore() {
        LocaleController.setLanguage(context, "english")
        val english = LocaleController.wrap(context)
        assertEquals("Settings", english.getString(R.string.s_df3d58c7d84b85f2))
        LocaleController.setLanguage(context, "chinese")
        val chinese = LocaleController.wrap(context)
        assertEquals("设置", chinese.getString(R.string.s_df3d58c7d84b85f2))
        assertEquals("chinese", LocaleController.language(context))
        LocaleController.setLanguage(context, "system")
        assertEquals("system", LocaleController.language(context))
    }
}
