package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class DatesClockChangeTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun clock(day: LocalDate, hour: Int) = ZonedDateTime.of(day.atTime(hour, 0), zone).toInstant().toEpochMilli()

    @Test
    fun `a time on the day the clock goes forward stays that time`() {
        val day = LocalDate.of(2027, 3, 28)
        assertEquals(clock(day, 14), Dates.at(day, 14 * 60, zone))
        assertEquals(14 * 60, Dates.minuteOfDay(Dates.at(day, 14 * 60, zone), zone))
    }

    @Test
    fun `a time on the day the clock goes back stays that time`() {
        val day = LocalDate.of(2027, 10, 31)
        assertEquals(clock(day, 14), Dates.at(day, 14 * 60, zone))
        assertEquals(14 * 60, Dates.minuteOfDay(Dates.at(day, 14 * 60, zone), zone))
    }

    @Test
    fun `the end of the day is the next midnight`() {
        val day = LocalDate.of(2027, 3, 28)
        assertEquals(Dates.startOfDay(day.plusDays(1), zone), Dates.at(day, 24 * 60, zone))
        assertEquals(Dates.startOfDay(day, zone), Dates.at(day, 0, zone))
    }

    @Test
    fun `a series moved a day over a clock change keeps its hour`() {
        // Saturday 27 March 10:00 to Sunday 28 March 10:00 is 23 hours: the series' first day in January still moves to 10:00.
        val first = clock(LocalDate.of(2027, 1, 2), 10)
        val moved = Dates.shiftOnClock(first, clock(LocalDate.of(2027, 3, 27), 10), clock(LocalDate.of(2027, 3, 28), 10), zone)
        assertEquals(clock(LocalDate.of(2027, 1, 3), 10), moved)
    }

    @Test
    fun `a series moved within a day shifts by that time`() {
        val first = clock(LocalDate.of(2027, 1, 2), 10)
        val day = LocalDate.of(2027, 5, 3)
        assertEquals(clock(LocalDate.of(2027, 1, 2), 14), Dates.shiftOnClock(first, clock(day, 10), clock(day, 14), zone))
    }
}
