package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun `the app language picks the locale, Dutch by default`() {
        assertEquals("en-GB", AppLanguage.locale("en").toLanguageTag())
        assertEquals("nl-BE", AppLanguage.locale("nl").toLanguageTag())
        assertEquals("nl-BE", AppLanguage.locale(null).toLanguageTag())
    }
}
