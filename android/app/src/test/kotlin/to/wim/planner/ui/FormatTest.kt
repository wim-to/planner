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

    @Test
    fun `short month title abbreviates the month`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        assertEquals("Nov", Format.monthTitle(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 28), short = true))
        assertEquals("Jan 2027", Format.monthTitle(LocalDate.of(2027, 1, 10), LocalDate.of(2026, 11, 28), short = true))
    }

    @Test
    fun `the month is cut short when the bar's buttons leave no room for it`() {
        // A 411 dp phone: "December" fits beside five buttons, not beside six (offline sign); a year never fits.
        assertEquals(false, Format.titleNeedsShort("December", 411f, 5))
        assertEquals(true, Format.titleNeedsShort("December", 411f, 6))
        assertEquals(true, Format.titleNeedsShort("Januari 2027", 411f, 5))
        assertEquals(false, Format.titleNeedsShort("Mei", 411f, 6))
    }

    private fun at(day: LocalDate, h: Int, m: Int) = day.atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun next(start: Long, end: Long, now: Long) = Format.nextWhen(start, end, now, "nu", { "over $it" }, "Morgen")

    @Test
    fun `next item says when it happens`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        val d = LocalDate.of(2026, 11, 28)
        val now = at(d, 15, 0)
        assertEquals("14:30–15:30 · nu", next(at(d, 14, 30), at(d, 15, 30), now))
        assertEquals("15:25–16:00 · over 25 min", next(at(d, 15, 25), at(d, 16, 0), now))
        assertEquals("18:00–19:00", next(at(d, 18, 0), at(d, 19, 0), now))
        assertEquals("Morgen · 08:30–09:00", next(at(d.plusDays(1), 8, 30), at(d.plusDays(1), 9, 0), now))
        assertEquals("di 1 dec · 10:00–11:00", next(at(d.plusDays(3), 10, 0), at(d.plusDays(3), 11, 0), now))
    }

    @Test
    fun `a length reads as hours and minutes, not as a clock time`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        assertEquals("1 u 42", Format.duration(102, "u"))
        assertEquals("2 h 05", Format.duration(125, "h"))
        assertEquals("42 min", Format.duration(42, "u"))
    }
}
