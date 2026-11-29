package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class AppLanguageTest {
    private val polish = Locale.forLanguageTag("pl-PL")

    @Test
    fun `the app language picks the locale, Dutch by default`() {
        assertEquals("en-GB", AppLanguage.locale("en", polish).toLanguageTag())
        assertEquals("nl-BE", AppLanguage.locale("nl", polish).toLanguageTag())
        assertEquals("fr-FR", AppLanguage.locale("fr", polish).toLanguageTag())
        assertEquals("de-DE", AppLanguage.locale("de", polish).toLanguageTag())
        assertEquals("es-ES", AppLanguage.locale("es", polish).toLanguageTag())
        assertEquals("it-IT", AppLanguage.locale("it", polish).toLanguageTag())
        assertEquals("nl-BE", AppLanguage.locale(null, polish).toLanguageTag())
    }

    @Test
    fun `System follows the phone when the app has its language, else English`() {
        assertEquals("de-DE", AppLanguage.locale("system", Locale.forLanguageTag("de-AT")).toLanguageTag())
        assertEquals("it", AppLanguage.resolve("system", Locale.forLanguageTag("it-CH")))
        assertEquals("en", AppLanguage.resolve("system", polish))
        assertEquals("fr", AppLanguage.resolve("fr", Locale.GERMANY))
    }

    @Test
    fun `stored values are normalised by their language subtag`() {
        assertEquals("system", AppLanguage.normalize("system"))
        assertEquals("nl", AppLanguage.normalize("nl-BE"))
        assertEquals("es", AppLanguage.normalize("es_MX"))
        assertEquals("nl", AppLanguage.normalize("pl"))
        assertEquals("nl", AppLanguage.normalize(null))
        assertNull(AppLanguage.languageOf("xx"))
        assertEquals(AppLanguage.LANGUAGES.toSet(), AppLanguage.NAMES.keys)
        assertEquals(listOf("system", "nl", "en", "fr", "de", "es", "it"), AppLanguage.CHOICES)
    }
}
