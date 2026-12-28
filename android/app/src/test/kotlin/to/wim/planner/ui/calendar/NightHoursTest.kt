package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.Dates
import java.time.LocalDate
import java.time.ZoneId

class NightHoursTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.of(2026, 12, 24)
    private fun at(d: LocalDate, hour: Int, minute: Int = 0) = Dates.at(d, hour * 60 + minute, zone)

    @Test
    fun theNightIsAsHighAsTheRoomForPlus() {
        assertEquals(88f, NightHours.height(600, 1248f, 88f), 0f)
        // Before the screen is measured too.
        assertEquals(88f, NightHours.height(0, 1248f, 88f), 0f)
    }

    @Test
    fun zoomedOutTheNightFillsTheScreen() {
        assertEquals(200f, NightHours.height(700, 500f, 88f), 0f)
        // On a very high screen never more than the next day itself.
        assertEquals(500f, NightHours.height(1400, 500f, 88f), 0f)
    }

    @Test
    fun namesEveryHourThatStartsInTheNight() {
        assertEquals(2, NightHours.hours(88f, 52f))
        assertEquals(1, NightHours.hours(88f, 208f))
        assertEquals(24, NightHours.hours(500f, 20f))
        assertEquals(0, NightHours.hours(88f, 0f))
    }

    @Test
    fun midnightAndLaterIsTheNextDay() {
        assertFalse(NightHours.isNight(1247.9f, 1248f))
        assertTrue(NightHours.isNight(1248f, 1248f))
    }

    @Test
    fun minutesRunOnOverMidnight() {
        assertEquals(23 * 60, NightHours.minuteFrom(day, at(day, 23), zone))
        assertEquals(24 * 60 + 45, NightHours.minuteFrom(day, at(day.plusDays(1), 0, 45), zone))
        assertEquals(-60, NightHours.minuteFrom(day.plusDays(1), at(day, 23), zone))
    }

    @Test
    fun minutesFollowTheClockWhenItChanges() {
        // Summer time starts in the night of 28 to 29 March 2026: 02:00 becomes 03:00.
        val saturday = LocalDate.of(2026, 3, 28)
        assertEquals(24 * 60 + 4 * 60, NightHours.minuteFrom(saturday, at(saturday.plusDays(1), 4), zone))
    }

    @Test
    fun aBlockOverMidnightIsTheSameInTheDayAndInTheNight() {
        val start = at(day, 23)
        val end = at(day.plusDays(1), 0, 45)
        assertEquals(start to end, NightHours.span(start, end, day, night = false, zone = zone))
        assertEquals(start to end, NightHours.span(start, end, day.plusDays(1), night = true, zone = zone))
    }

    @Test
    fun aBlockOfManyDaysIsCutTheSameInTheDayAndInTheNight() {
        val start = at(day.minusDays(3), 10)
        val end = at(day.plusDays(4), 10)
        val cut = Dates.startOfDay(day, zone) to Dates.startOfDay(day.plusDays(2), zone)
        assertEquals(cut, NightHours.span(start, end, day, night = false, zone = zone))
        assertEquals(cut, NightHours.span(start, end, day.plusDays(1), night = true, zone = zone))
    }

    @Test
    fun aShortBlockBeforeMidnightStaysAboveTheNight() {
        assertEquals(1230f, NightHours.topWithin(1240f, 18f, 1248f), 0f)
        assertEquals(1000f, NightHours.topWithin(1000f, 52f, 1248f), 0f)
        assertEquals(0f, NightHours.topWithin(0f, 1300f, 1248f), 0f)
    }
}
