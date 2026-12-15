package dev.bintier.android

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {

    @Test
    fun `unsupported and missing languages fall back to Simplified Chinese`() {
        assertEquals("zh", AppLanguage.normalize(null))
        assertEquals("zh", AppLanguage.normalize(""))
        assertEquals("zh", AppLanguage.normalize("zh"))
        assertEquals("zh", AppLanguage.normalize("fr"))
    }

    @Test
    fun `English language tags normalize to English`() {
        assertEquals("en", AppLanguage.normalize("en"))
        assertEquals("en", AppLanguage.normalize("en-US"))
        assertEquals("en", AppLanguage.normalize("EN-gb"))
    }

    @Test
    fun `resolved locales use Simplified Chinese and English`() {
        assertEquals("zh-CN", AppLanguage.locale("zh").toLanguageTag())
        assertEquals("en", AppLanguage.locale("en").toLanguageTag())
    }
}
