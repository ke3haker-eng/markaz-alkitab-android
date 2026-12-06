package com.markazalkitab.app

import com.markazalkitab.app.data.AppLanguage
import com.markazalkitab.app.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPreferencesTest {

    @Test
    fun defaultLanguageIsArabicRtl() {
        val lang = AppLanguage.fromCode(null)
        assertEquals(AppLanguage.ARABIC, lang)
        assertTrue(lang.isRtl)
    }

    @Test
    fun englishLanguageIsLtr() {
        val lang = AppLanguage.fromCode("en")
        assertEquals(AppLanguage.ENGLISH, lang)
        assertFalse(lang.isRtl)
    }

    @Test
    fun themeModeParsingDefaultsToSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromKey(null))
        assertEquals(ThemeMode.DARK, ThemeMode.fromKey("dark"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromKey("light"))
    }
}
