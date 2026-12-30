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
    fun `a day heading has short day and month names`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        assertEquals("Za 5 dec", Format.dayHeading(LocalDate.of(2026, 12, 5)))
        Locale.setDefault(Locale.ENGLISH)
        assertEquals("Sat 5 Dec", Format.dayHeading(LocalDate.of(2026, 12, 5)))
    }

    @Test
    fun `a day has one letter above a column of days`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        assertEquals(listOf("M", "D", "W", "D", "V", "Z", "Z"), (0L..6L).map { Format.dayLetter(LocalDate.of(2026, 12, 28).plusDays(it)) })
        Locale.setDefault(Locale.ENGLISH)
        assertEquals("W", Format.dayLetter(LocalDate.of(2026, 12, 30)))
    }

    @Test
    fun `a day in a row or chip stays lower case`() {
        // Wim, 2026-12-12: deadline chips said "Ma 14 dec" while every other chip says "ma".
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        assertEquals("ma 14 dec", Format.dayMedium(LocalDate.of(2026, 12, 14)))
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

    private fun task(ps: String?, pe: String?) = to.wim.planner.data.model.Task(
        id = "t", kind = to.wim.planner.data.model.SourceKind.NOTION, url = "https://www.notion.so/x-t", projectId = "p1",
        sourceKey = "notion:db", title = "Offerte", planProp = "Plan", ps = ps, pe = pe,
    )

    private fun at(h: Int, m: Int = 0) = LocalDate.of(2026, 12, 5).atTime(h, m).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `a planned task shows its day with the start and end`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        val t = task("2026-12-05T10:00:00+01:00", "2026-12-05T11:00:00+01:00")
        assertEquals("za 5 dec 10:00–11:00", Format.planned(t, to.wim.planner.data.model.Plan(at(10), at(11), false)))
    }

    @Test
    fun `a planned task without an end shows only the start`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        val t = task("2026-12-05T10:00:00+01:00", null)
        assertEquals("za 5 dec 10:00", Format.planned(t, to.wim.planner.data.model.Plan(at(10), at(11), false, noEnd = true)))
    }

    @Test
    fun `a task planned all day shows only the day`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        val t = task("2026-12-05", null)
        assertEquals("za 5 dec", Format.planned(t, to.wim.planner.data.model.Plan(at(0), at(0) + 24 * 3_600_000L, true)))
    }

    @Test
    fun `a task planned for the whole day shows only its day`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        val start = LocalDate.of(2026, 12, 10).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("do 10 dec", Format.plannedWhen(start, allDay = true))
        org.junit.Assert.assertTrue(Format.plannedWhen(start, allDay = false).startsWith("do 10 dec "))
    }

    @Test
    fun `a planned task's snackbar names its start and end`() {
        Locale.setDefault(Locale.forLanguageTag("nl-BE"))
        val start = LocalDate.of(2026, 12, 10).atTime(10, 30).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val text = Format.plannedWhen(start, allDay = false, end = start + 3_600_000L)
        org.junit.Assert.assertTrue(text, text.startsWith("do 10 dec ") && text.contains("–"))
    }
}
