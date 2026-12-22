package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class EventRepeatTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val monday = LocalDate.of(2026, 12, 21)

    private fun lines(r: EventRepeat.Rule, start: LocalDate = monday, allDay: Boolean = false, type: String? = null) = EventRepeat.lines(r, start, allDay, zone, type)

    @Test
    fun `an event does not repeat until a rule is chosen`() {
        assertEquals(emptyList<String>(), lines(EventRepeat.Rule()))
        assertEquals(emptyList<String>(), lines(EventRepeat.Rule(until = monday.plusDays(30))))
    }

    @Test
    fun `every day, month and year`() {
        assertEquals(listOf("RRULE:FREQ=DAILY"), lines(EventRepeat.Rule(EventRepeat.DAILY)))
        assertEquals(listOf("RRULE:FREQ=MONTHLY"), lines(EventRepeat.Rule(EventRepeat.MONTHLY)))
        assertEquals(listOf("RRULE:FREQ=YEARLY"), lines(EventRepeat.Rule(EventRepeat.YEARLY)))
    }

    @Test
    fun `every week repeats on the start day, which follows a moved start until a day is chosen`() {
        val weekly = EventRepeat.Rule(EventRepeat.WEEKLY)
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=MO"), lines(weekly))
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=SU"), lines(weekly, monday.plusDays(6)))
    }

    @Test
    fun `chosen days stay, in the order of the week, and the start day cannot be switched off`() {
        val r = listOf(5, 3).fold(EventRepeat.Rule(EventRepeat.WEEKLY)) { r, d -> EventRepeat.toggle(r, monday, d) }
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR"), lines(r))
        assertEquals(r, EventRepeat.toggle(r, monday, 1))
        assertEquals(listOf(1, 3), EventRepeat.days(EventRepeat.toggle(r, monday, 5), monday))
        // The start moves to Wednesday: Monday was chosen and stays.
        assertEquals(listOf(1, 3, 5), EventRepeat.days(r, monday.plusDays(2)))
    }

    @Test
    fun `the last day counts in full, as a day for all-day events and in UTC for timed ones`() {
        val r = EventRepeat.Rule(EventRepeat.DAILY, end = EventRepeat.End.UNTIL, until = LocalDate.of(2027, 1, 31))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131"), lines(r, allDay = true))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131T225959Z"), lines(r))
    }

    @Test
    fun `a whole day out of office is a timed event in Google, an all-day working location is not`() {
        val r = EventRepeat.Rule(EventRepeat.DAILY, end = EventRepeat.End.UNTIL, until = LocalDate.of(2027, 1, 31))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131T225959Z"), lines(r, allDay = true, type = StatusEvents.AWAY))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131"), lines(r, allDay = true, type = StatusEvents.WORK_LOCATION))
    }

    @Test
    fun `a last day before the first day, or an empty number, is a problem`() {
        val r = EventRepeat.Rule(EventRepeat.DAILY, end = EventRepeat.End.UNTIL)
        assertNull(EventRepeat.problem(r, monday))
        assertNull(EventRepeat.problem(r.copy(until = monday), monday))
        assertEquals(EventRepeat.Problem.UNTIL, EventRepeat.problem(r.copy(until = monday.minusDays(1)), monday))
        assertNull(EventRepeat.problem(r.copy(kind = EventRepeat.NONE, until = monday.minusDays(1)), monday))
        assertEquals(EventRepeat.Problem.EVERY, EventRepeat.problem(r.copy(every = 0), monday))
        assertEquals(EventRepeat.Problem.COUNT, EventRepeat.problem(r.copy(end = EventRepeat.End.COUNT, count = 0), monday))
    }

    // Tuesday 22 December 2026 is the month's fourth Tuesday, not its last; 29 December is the fifth and last.
    private val tuesday = LocalDate.of(2026, 12, 22)
    private val at = tuesday.atTime(14, 0)

    @Test
    fun `every two weeks, a number of times, and a month by its weekday`() {
        assertEquals(listOf("RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=TU"), lines(EventRepeat.Rule(EventRepeat.WEEKLY, 2), tuesday))
        assertEquals(listOf("RRULE:FREQ=DAILY;INTERVAL=3;COUNT=5"), lines(EventRepeat.Rule(EventRepeat.DAILY, 3, end = EventRepeat.End.COUNT, count = 5), tuesday))
        assertEquals(listOf("RRULE:FREQ=MONTHLY;BYDAY=4TU"), lines(EventRepeat.Rule(EventRepeat.MONTHLY, by = EventRepeat.By.NTH), tuesday))
        assertEquals(listOf("RRULE:FREQ=MONTHLY;BYDAY=-1TU"), lines(EventRepeat.Rule(EventRepeat.MONTHLY, by = EventRepeat.By.LAST), tuesday.plusDays(7)))
    }

    @Test
    fun `a month offers only the ways its start allows, and a moved start keeps the nearest one`() {
        assertEquals(listOf(EventRepeat.By.DAY, EventRepeat.By.NTH), EventRepeat.monthChoices(tuesday))
        assertEquals(listOf(EventRepeat.By.DAY, EventRepeat.By.LAST), EventRepeat.monthChoices(tuesday.plusDays(7)))
        assertEquals(EventRepeat.By.entries, EventRepeat.monthChoices(LocalDate.of(2027, 2, 23)))
        assertEquals(EventRepeat.By.LAST, EventRepeat.monthBy(EventRepeat.Rule(by = EventRepeat.By.NTH), tuesday.plusDays(7)))
        assertEquals(EventRepeat.By.NTH, EventRepeat.monthBy(EventRepeat.Rule(by = EventRepeat.By.LAST), LocalDate.of(2026, 12, 8)))
    }

    @Test
    fun `choosing a last day starts a while after the event`() {
        fun until(kind: String, start: LocalDate = tuesday) = EventRepeat.withEnd(EventRepeat.Rule(kind), start, EventRepeat.End.UNTIL).until.toString()
        assertEquals(listOf("2027-01-22", "2027-03-22", "2027-12-22", "2031-12-22"), EventRepeat.KINDS.drop(1).map { until(it) })
        assertEquals("2027-02-28", until(EventRepeat.DAILY, LocalDate.of(2027, 1, 31)))
    }

    @Test
    fun `a rule reads back as it was written`() {
        for (r in listOf(
            EventRepeat.Rule(EventRepeat.DAILY),
            EventRepeat.Rule(EventRepeat.WEEKLY, 2, listOf(2, 5)),
            EventRepeat.Rule(EventRepeat.MONTHLY, by = EventRepeat.By.NTH, end = EventRepeat.End.COUNT, count = 6),
            EventRepeat.Rule(EventRepeat.MONTHLY, 3),
            EventRepeat.Rule(EventRepeat.YEARLY, end = EventRepeat.End.UNTIL, until = LocalDate.of(2030, 12, 22)),
        )) assertEquals(r, EventRepeat.read(lines(r, tuesday), at, zone))
        assertEquals(EventRepeat.Rule(), EventRepeat.read(emptyList(), at, zone))
        assertEquals(EventRepeat.Rule(EventRepeat.MONTHLY), EventRepeat.read(listOf("RRULE:FREQ=MONTHLY;BYMONTHDAY=22"), at, zone))
        assertEquals(listOf("RRULE:FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=TU"), lines(EventRepeat.read(listOf("RRULE:FREQ=WEEKLY;WKST=SU;INTERVAL=2;BYDAY=TU"), at, zone), tuesday))
    }

    @Test
    fun `a rule the form has no choice for is another one, and stays the same`() {
        for (l in listOf(
            listOf("RRULE:FREQ=HOURLY"), listOf("RRULE:FREQ=MONTHLY;BYDAY=TU;BYSETPOS=1"), listOf("RRULE:FREQ=MONTHLY;BYMONTHDAY=1,15"),
            listOf("RRULE:FREQ=DAILY", "RRULE:FREQ=WEEKLY"), listOf("RRULE:FREQ=DAILY", "RDATE:20270101"), listOf("RRULE:FREQ=MONTHLY;BYDAY=1MO"),
        )) {
            val r = EventRepeat.read(l, at, zone)
            assertEquals(l.first(), EventRepeat.OTHER, r.kind)
            assertTrue(EventRepeat.same(r, r, tuesday))
            assertFalse(EventRepeat.same(r, EventRepeat.Rule(EventRepeat.DAILY), tuesday))
        }
    }

    @Test
    fun `a last moment before that day's occurrence means the day before`() {
        assertEquals(LocalDate.of(2027, 1, 11), EventRepeat.read(listOf("RRULE:FREQ=WEEKLY;UNTIL=20270112T125959Z"), at, zone).until)
        assertEquals(LocalDate.of(2027, 1, 12), EventRepeat.read(listOf("RRULE:FREQ=WEEKLY;UNTIL=20270112T130000Z"), at, zone).until)
    }

    @Test
    fun `the first day a rule falls on`() {
        assertEquals(monday, EventRepeat.firstOn(EventRepeat.Rule(EventRepeat.DAILY), monday, tuesday))
        assertEquals(tuesday, EventRepeat.firstOn(EventRepeat.Rule(EventRepeat.WEEKLY, days = listOf(5)), monday, tuesday))
        assertEquals(LocalDate.of(2026, 11, 22), EventRepeat.firstOn(EventRepeat.Rule(EventRepeat.MONTHLY), LocalDate.of(2026, 10, 27), tuesday))
        assertEquals(LocalDate.of(2026, 11, 24), EventRepeat.firstOn(EventRepeat.Rule(EventRepeat.MONTHLY, by = EventRepeat.By.NTH), LocalDate.of(2026, 10, 28), tuesday))
        assertEquals(LocalDate.of(2027, 12, 22), EventRepeat.firstOn(EventRepeat.Rule(EventRepeat.YEARLY), LocalDate.of(2026, 12, 23), tuesday))
    }

    @Test
    fun `this and following gets what is left of an unchanged number of times`() {
        val old = listOf("RRULE:FREQ=WEEKLY;BYDAY=TU;COUNT=10")
        val rest = listOf("RRULE:FREQ=WEEKLY;BYDAY=TU;COUNT=3")
        val r = EventRepeat.Rule(EventRepeat.WEEKLY, 2, end = EventRepeat.End.COUNT, count = 10)
        assertEquals(3, EventRepeat.following(r, old, rest, at, zone).count)
        assertEquals(4, EventRepeat.following(r.copy(count = 4), old, rest, at, zone).count)
    }
}
