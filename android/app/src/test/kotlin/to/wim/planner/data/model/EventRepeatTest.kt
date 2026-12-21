package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        val r = EventRepeat.Rule(EventRepeat.DAILY, until = LocalDate.of(2027, 1, 31))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131"), lines(r, allDay = true))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131T225959Z"), lines(r))
    }

    @Test
    fun `a whole day out of office is a timed event in Google, an all-day working location is not`() {
        val r = EventRepeat.Rule(EventRepeat.DAILY, until = LocalDate.of(2027, 1, 31))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131T225959Z"), lines(r, allDay = true, type = StatusEvents.AWAY))
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20270131"), lines(r, allDay = true, type = StatusEvents.WORK_LOCATION))
    }

    @Test
    fun `a last day before the first day is a problem, the first day itself is not`() {
        val r = EventRepeat.Rule(EventRepeat.DAILY)
        assertFalse(EventRepeat.problem(r, monday))
        assertFalse(EventRepeat.problem(r.copy(until = monday), monday))
        assertTrue(EventRepeat.problem(r.copy(until = monday.minusDays(1)), monday))
        assertFalse(EventRepeat.problem(EventRepeat.Rule(until = monday.minusDays(1)), monday))
    }
}
