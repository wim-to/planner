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
    fun `the new series keeps the rule without COUNT and drops exception dates`() {
        assertEquals(
            listOf("RRULE:FREQ=WEEKLY;BYDAY=TH"),
            Recurrence.continueFrom(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH", "EXDATE:20261126T090000Z", "RDATE:20261201T090000Z")),
        )
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20271231T000000Z"), Recurrence.continueFrom(listOf("RRULE:FREQ=DAILY;UNTIL=20271231T000000Z")))
    }

    @Test
    fun `this goes to the instance, following and all to the series`() {
        val e = CalEvent("work", "abc_20261203T090000Z", "Overleg", start = start, end = start + Dates.HOUR, recurring = true, recurringEventId = "abc")
        assertEquals("abc_20261203T090000Z", Recurrence.targetId(e, SeriesScope.THIS))
        assertEquals("abc", Recurrence.targetId(e, SeriesScope.FOLLOWING))
        assertEquals("abc", Recurrence.targetId(e, SeriesScope.ALL))
        assertEquals("single", Recurrence.targetId(e.copy(id = "single", recurringEventId = null), SeriesScope.ALL))
    }
}
