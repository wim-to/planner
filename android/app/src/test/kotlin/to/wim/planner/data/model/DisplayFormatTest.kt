package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** The date and time formats of Settings, the same output as Time Tracker and the web app's lib/format.js. */
class DisplayFormatTest {
    private val day = LocalDate.of(2026, 3, 7)

    @Test
    fun `dates follow the chosen format and an unknown one reads as the default`() {
        assertEquals("07/03/2026", DisplayFormat.date(day))
        assertEquals("07/03/2026", DisplayFormat.date(day, "DD/MM/YYYY"))
        assertEquals("03/07/2026", DisplayFormat.date(day, "MM/DD/YYYY"))
        assertEquals("2026-03-07", DisplayFormat.date(day, "YYYY-MM-DD"))
        assertEquals("07/03/2026", DisplayFormat.date(day, "nonsense"))
    }

    @Test
    fun `clock times are 24 hours or, with 12h, padded with AM and PM`() {
        assertEquals("14:05", DisplayFormat.time(14, 5))
        assertEquals("09:00", DisplayFormat.time(9, 0, "24h"))
        assertEquals("02:05 PM", DisplayFormat.time(14, 5, "12h"))
        assertEquals("12:30 AM", DisplayFormat.time(0, 30, "12h"))
        assertEquals("12:00 PM", DisplayFormat.time(12, 0, "12h"))
    }

    @Test
    fun `hour lines are short with 12h`() {
        assertEquals("09:00", DisplayFormat.hour(9))
        assertEquals("1 PM", DisplayFormat.hour(13, "12h"))
        assertEquals("12 AM", DisplayFormat.hour(0, "12h"))
        assertEquals("12 PM", DisplayFormat.hour(12, "12h"))
        assertEquals("12 AM", DisplayFormat.hour(24, "12h"))
    }

    @Test
    fun `short dates leave out this year and keep the chosen order`() {
        val today = LocalDate.of(2026, 11, 29)
        assertEquals("07/03", DisplayFormat.shortDate(day, today))
        assertEquals("03/07", DisplayFormat.shortDate(day, today, "MM/DD/YYYY"))
        assertEquals("03-07", DisplayFormat.shortDate(day, today, "YYYY-MM-DD"))
        assertEquals("07/03/2025", DisplayFormat.shortDate(LocalDate.of(2025, 3, 7), today))
    }
}
