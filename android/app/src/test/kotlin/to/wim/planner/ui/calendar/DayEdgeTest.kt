package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.model.Dates
import java.time.LocalDate
import java.time.ZoneId

class DayEdgeTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.of(2026, 12, 24)
    private fun at(d: LocalDate, hour: Int, minute: Int = 0) = Dates.at(d, hour * 60 + minute, zone)

    @Test
    fun aDayThatScrollsFarEnoughEndsAtMidnight() {
        assertEquals(0f, DayEdge.room(600, 1248f, 96f), 0f)
        // Before the screen is measured too.
        assertEquals(0f, DayEdge.room(0, 1248f, 96f), 0f)
    }

    @Test
    fun zoomedOutTheLastHoursStillScrollClearOfTheToolbar() {
        // 40 to scroll: 56 more. Nothing to scroll and the toolbar over the last hours: the whole way.
        assertEquals(56f, DayEdge.room(600, 640f, 96f), 0f)
        assertEquals(96f + 50f, DayEdge.room(600, 550f, 96f), 0f)
    }

    @Test
    fun aDayThatEndsAboveTheToolbarNeedsNothing() {
        assertEquals(0f, DayEdge.room(600, 500f, 96f), 0f)
        assertEquals(0f, DayEdge.room(600, 640f, 0f), 0f)
    }

    @Test
    fun minutesRunOnOverMidnight() {
        assertEquals(23 * 60, DayEdge.minuteFrom(day, at(day, 23), zone))
        assertEquals(24 * 60 + 45, DayEdge.minuteFrom(day, at(day.plusDays(1), 0, 45), zone))
        assertEquals(-60, DayEdge.minuteFrom(day.plusDays(1), at(day, 23), zone))
    }

    @Test
    fun minutesFollowTheClockWhenItChanges() {
        // Summer time starts in the night of 28 to 29 March 2026: 02:00 becomes 03:00.
        val saturday = LocalDate.of(2026, 3, 28)
        assertEquals(24 * 60 + 4 * 60, DayEdge.minuteFrom(saturday, at(saturday.plusDays(1), 4), zone))
    }

    @Test
    fun aShortBlockBeforeMidnightStaysInTheDay() {
        assertEquals(1230f, DayEdge.topWithin(1240f, 18f, 1248f), 0f)
        assertEquals(1000f, DayEdge.topWithin(1000f, 52f, 1248f), 0f)
        assertEquals(0f, DayEdge.topWithin(0f, 1300f, 1248f), 0f)
    }
}
