package to.wim.planner.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.util.Locale

/** The strip's period days are written as on the PC (Intl formatRange in lib/stats.js). */
class StatsDaysTextTest {
    private val nl = Locale.forLanguageTag("nl-BE")

    @Test
    fun withinOneMonthTheMonthIsWrittenOnce() {
        assertEquals("14–20 dec", statsDaysText(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20), nl))
    }

    @Test
    fun oneDayAcrossMonthsAndAcrossAYear() {
        assertEquals("16 dec", statsDaysText(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 16), nl))
        assertEquals("28 nov – 4 dec", statsDaysText(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 4), nl))
        assertEquals("28 dec 2026 – 3 jan 2027", statsDaysText(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3), nl))
    }

    @Test
    fun allHasNoDays() {
        assertEquals("Alle", statsPeriodText("Alle", null, nl))
        assertEquals("Deze week · 14–20 dec", statsPeriodText("Deze week", LocalDate.of(2026, 12, 14) to LocalDate.of(2026, 12, 20), nl))
    }
}
