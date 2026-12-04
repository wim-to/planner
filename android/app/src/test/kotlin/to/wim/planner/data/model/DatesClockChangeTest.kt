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
}
