package to.wim.planner.ui

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

class FormatTest {
    private lateinit var saved: Locale

    @Before
    fun setUp() {
        saved = Locale.getDefault()
    }

    @After
    fun tearDown() {
        Locale.setDefault(saved)
    }

    @Test
    fun `month title leaves out the year in the current year`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        assertEquals("November", Format.monthTitle(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 28)))
    }

    @Test
    fun `month title shows the year for another year`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        assertEquals("Januari 2027", Format.monthTitle(LocalDate.of(2027, 1, 10), LocalDate.of(2026, 11, 28)))
    }

    @Test
    fun `month title follows the app language`() {
        Locale.setDefault(Locale.ENGLISH)
        assertEquals("March", Format.monthTitle(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 11, 28)))
        assertEquals("December 2025", Format.monthTitle(LocalDate.of(2025, 12, 31), LocalDate.of(2026, 11, 28)))
    }
}
