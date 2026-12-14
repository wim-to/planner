package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class RecurrenceTest {
    private val start = Instant.parse("2026-12-03T09:00:00Z").toEpochMilli()

    @Test
    fun `the old series ends one second before the instance, replacing COUNT and an older UNTIL`() {
        assertEquals(
            listOf("RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20261203T085959Z"),
            Recurrence.endBefore(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH"), start),
        )
        assertEquals(
            listOf("EXDATE;TZID=Europe/Brussels:20261126T100000", "RRULE:FREQ=DAILY;UNTIL=20261203T085959Z"),
            Recurrence.endBefore(listOf("EXDATE;TZID=Europe/Brussels:20261126T100000", "RRULE:FREQ=DAILY;UNTIL=20271231T000000Z"), start),
        )
    }

    @Test
    fun `the new series gets what is left of COUNT and drops exception dates`() {
        // 10 times, 3 of them before the split: 7 are left for the new series.
        assertEquals(
            listOf("RRULE:FREQ=WEEKLY;COUNT=7;BYDAY=TH"),
            Recurrence.continueFrom(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH"), before = 3),
        )
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20271231T000000Z"), Recurrence.continueFrom(listOf("RRULE:FREQ=DAILY;UNTIL=20271231T000000Z"), before = 3))
        assertEquals(listOf("RRULE:FREQ=DAILY"), Recurrence.continueFrom(listOf("RRULE:FREQ=DAILY", "EXDATE:20261126T090000Z", "RDATE:20261201T090000Z")))
    }

    @Test
    fun `when the occurrences can't be counted the new series ends at the last one, and it never repeats forever`() {
        val rules = listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH", "EXDATE:20261126T090000Z")
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20270204T090000Z"), Recurrence.continueFrom(rules, before = null, lastUntil = "20270204T090000Z"))
        // A count that leaves nothing is no count: the last occurrence decides.
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20270204T090000Z"), Recurrence.continueFrom(rules.take(1), before = 10, lastUntil = "20270204T090000Z"))
        // Nothing known: the COUNT stays, so the series still ends.
        assertEquals(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH"), Recurrence.continueFrom(rules))
    }

    @Test
    fun `occurrences before the split are counted, deleted ones included`() {
        val week = 7 * Dates.DAY
        val starts = (0 until 10).map { start - 3 * week + it * week }
        assertEquals(3, Recurrence.occurrencesBefore(starts, start))
        assertEquals(0, Recurrence.occurrencesBefore(starts, starts.first()))
        assertEquals(true, Recurrence.hasCount(listOf("EXDATE:20261126T090000Z", "RRULE:FREQ=WEEKLY;count=10")))
        assertEquals(false, Recurrence.hasCount(listOf("RRULE:FREQ=WEEKLY;UNTIL=20270204T090000Z")))
        assertEquals(true, Recurrence.hasExtraDates(listOf("RRULE:FREQ=WEEKLY;COUNT=10", "EXDATE;TZID=Europe/Brussels:20261126T100000")))
        assertEquals(false, Recurrence.hasExtraDates(listOf("RRULE:FREQ=WEEKLY;COUNT=10")))
    }

    @Test
    fun `an UNTIL is a moment in UTC, or a day for an all-day series`() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        assertEquals("20261203T090000Z", Recurrence.until(start, false, zone))
        assertEquals("20261203", Recurrence.until(Dates.startOfDay(java.time.LocalDate.of(2026, 12, 3), zone), true, zone))
    }

    @Test
    fun `this goes to the instance, following and all to the series`() {
        val e = CalEvent("work", "abc_20261203T090000Z", "Overleg", start = start, end = start + Dates.HOUR, recurring = true, recurringEventId = "abc")
        assertEquals("abc_20261203T090000Z", Recurrence.targetId(e, SeriesScope.THIS))
        assertEquals("abc", Recurrence.targetId(e, SeriesScope.FOLLOWING))
        assertEquals("abc", Recurrence.targetId(e, SeriesScope.ALL))
        assertEquals("single", Recurrence.targetId(e.copy(id = "single", recurringEventId = null), SeriesScope.ALL))
    }

    @Test
    fun `the scope question offers this, following and all, without following when it can't split`() {
        assertEquals(listOf(SeriesScope.THIS, SeriesScope.FOLLOWING, SeriesScope.ALL), Recurrence.scopeChoices(true))
        assertEquals(listOf(SeriesScope.THIS, SeriesScope.ALL), Recurrence.scopeChoices(false))
    }
}
