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
        val chip = 14.dp
        // A phone (411 x 923 dp) has about 531 dp for the weeks above the Taken sheet: five lines a day in
        // five weeks, four in six (Wim, 2026-12-24; it was three and two).
        assertEquals(5, MonthGrid.linesThatFit(531.dp, 5, chip))
        assertEquals(4, MonthGrid.linesThatFit(531.dp, 6, chip))
        // Exactly five chips of 14 dp with 1 dp between, the day number and margins (26 dp): five; 1 dp less: four.
        assertEquals(5, MonthGrid.linesThatFit(100.dp, 1, chip))
        assertEquals(4, MonthGrid.linesThatFit(99.dp, 1, chip))
        // Larger text makes the chips higher, so fewer fit instead of being cut in half.
        assertEquals(4, MonthGrid.linesThatFit(531.dp, 5, chip * 1.15f))
        assertEquals(0, MonthGrid.linesThatFit(100.dp, 6, chip))
        assertEquals(0, MonthGrid.linesThatFit(600.dp, 0, chip))
        // A phone on its side: the weeks keep room for two lines and the month scrolls.
        val low = MonthGrid.weekHeight(200.dp, 5, chip)
        assertEquals(2, MonthGrid.linesThatFit(low * 5, 5, chip))
        assertEquals(120.dp, MonthGrid.weekHeight(600.dp, 5, chip))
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
