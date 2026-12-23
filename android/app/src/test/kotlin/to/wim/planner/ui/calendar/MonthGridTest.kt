package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import androidx.compose.ui.unit.dp
import to.wim.planner.data.model.Dates
import java.time.LocalDate
import java.time.ZoneId

class MonthGridTest {
    private val first = LocalDate.of(2026, 10, 26)
    private val days = (0 until 42).map { first.plusDays(it.toLong()) }

    @Test
    fun pointFindsTheDayUnderIt() {
        // 700 x 600: columns of 100, rows of 100.
        assertEquals(first, MonthGrid.dayAt(days, 5f, 5f, 700f, 600f))
        assertEquals(first.plusDays(7 + 3), MonthGrid.dayAt(days, 350f, 150f, 700f, 600f))
        assertEquals(days.last(), MonthGrid.dayAt(days, 700f, 600f, 700f, 600f))
    }

    @Test
    fun outsideTheGridIsNoDay() {
        assertNull(MonthGrid.dayAt(days, -1f, 10f, 700f, 600f))
        assertNull(MonthGrid.dayAt(days, 10f, 601f, 700f, 600f))
    }

    @Test
    fun eventMovedToAnotherDayKeepsItsTimeAcrossDaylightSaving() {
        val zone = ZoneId.of("Europe/Brussels")
        val start = Dates.at(LocalDate.of(2026, 10, 23), 9 * 60 + 30, zone)
        val moved = Dates.moveToDay(start, LocalDate.of(2026, 10, 26), zone)
        assertEquals(Dates.at(LocalDate.of(2026, 10, 26), 9 * 60 + 30, zone), moved)
    }

    @Test
    fun linesThatFitAWeekRowOfTheMonth() {
        // 6 weeks in 600 dp: 100 dp a week, minus 34 dp for the day number and margins, is 3 chips of 16 dp with 2 dp between.
        assertEquals(3, MonthGrid.linesThatFit(600.dp, 6))
        // 5 weeks in the same room: 120 dp a week, 4 lines.
        assertEquals(4, MonthGrid.linesThatFit(600.dp, 5))
        assertEquals(0, MonthGrid.linesThatFit(100.dp, 6))
        assertEquals(0, MonthGrid.linesThatFit(600.dp, 0))
        // A phone on its side: the weeks keep room for two lines and the month scrolls.
        val low = MonthGrid.weekHeight(200.dp, 5)
        assertEquals(2, MonthGrid.linesThatFit(low * 5, 5))
        assertEquals(120.dp, MonthGrid.weekHeight(600.dp, 5))
    }

    @Test
    fun weeksWithoutADayOfTheMonthAreLeftOut() {
        // February 2027 starts on a Monday and has 28 days: exactly four weeks.
        val feb = LocalDate.of(2027, 2, 1)
        val all = (0 until 42).map { feb.plusDays(it.toLong()) }
        assertEquals(all.take(28), MonthGrid.shownDays(all, feb))
        // November 2026 (from Monday 26 October): six weeks, all kept.
        assertEquals(days, MonthGrid.shownDays(days, LocalDate.of(2026, 11, 1)))
    }
}
