package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import androidx.compose.ui.unit.dp
import to.wim.planner.data.model.Dates
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MonthGridTest {
    private val monday = 1
    private fun index(y: Int, m: Int, d: Int) = MonthGrid.indexOf(LocalDate.of(y, m, d), monday)

    @Test
    fun everyWeekHasItsPlaceInTheList() {
        for (weekStart in 1..7) {
            val at = MonthGrid.indexOf(LocalDate.of(2026, 12, 24), weekStart)
            val week = MonthGrid.week(at, weekStart)
            assertEquals(true, LocalDate.of(2026, 12, 24) in week)
            assertEquals(weekStart, week.first().dayOfWeek.value)
            assertEquals(week.last().plusDays(1), MonthGrid.week(at + 1, weekStart).first())
        }
        // The week with the 1st counts for the new month.
        assertEquals(YearMonth.of(2027, 1), MonthGrid.monthOf(index(2026, 12, 31), monday))
        assertEquals(YearMonth.of(2026, 12), MonthGrid.monthOf(index(2026, 12, 27), monday))
    }

    @Test
    fun aPointFindsItsWeekAndDay() {
        assertEquals(20, MonthGrid.weekAt(20, 0, 5f, 100))
        assertEquals(21, MonthGrid.weekAt(20, 60, 45f, 100))
        assertEquals(24, MonthGrid.weekAt(20, 60, 399f, 100))
        assertEquals(0, MonthGrid.column(5f, 700f))
        assertEquals(3, MonthGrid.column(350f, 700f))
        assertEquals(6, MonthGrid.column(700f, 700f))
    }

    @Test
    fun todaysMonthOpensWithThisWeekOnTheSecondRow() {
        val top = { anchor: LocalDate, today: LocalDate, visible: Int -> MonthGrid.topWeek(anchor, today, monday, visible) }
        // Early, halfway and late in the month: the week before today's is at the top.
        for (day in listOf(1, 15, 24, 29)) {
            val today = LocalDate.of(2026, 12, day)
            assertEquals(index(2026, 12, day) - 1, top(today, today, 5))
            // Also when another day of the month is the chosen one, and with only three weeks on screen.
            assertEquals(index(2026, 12, day) - 1, top(LocalDate.of(2026, 12, 10), today, 3))
        }
        // Another month always starts at its first week.
        assertEquals(index(2026, 11, 1), top(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 29), 5))
        // A phone on its side shows two weeks: today's is the first.
        assertEquals(index(2026, 12, 24), top(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 24), 2))
    }

    @Test
    fun weeksRoundedUpToAPixelStillCountAsFive() {
        // 1348 pixels over five weeks is 269.6 each, drawn as 270: together 2 pixels more than the screen.
        assertEquals(5, MonthGrid.fullWeeks(1348, 270))
        assertEquals(5, MonthGrid.fullWeeks(1350, 270))
        assertEquals(2, MonthGrid.fullWeeks(400, 150))
    }

    @Test
    fun aWeekIsInSightWhenHalfOfItIs() {
        assertEquals(true, MonthGrid.inSight(20, 20, 50, 100, 500))
        assertEquals(false, MonthGrid.inSight(20, 20, 51, 100, 500))
        assertEquals(true, MonthGrid.inSight(25, 20, 50, 100, 500))
        assertEquals(false, MonthGrid.inSight(25, 20, 49, 100, 500))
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
        // the five weeks on screen (Wim, 2026-12-24).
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
    fun `icons only take the room that items leave`() {
        val chip = 14.dp
        // A week of 106 dp has 80 dp under the number: four lines of 15 dp leave the 20 dp of the icons, five don't.
        assertEquals(true, MonthGrid.iconRoom(106.dp, 0, chip))
        assertEquals(true, MonthGrid.iconRoom(106.dp, 4, chip))
        assertEquals(false, MonthGrid.iconRoom(105.dp, 4, chip))
        assertEquals(false, MonthGrid.iconRoom(106.dp, 5, chip))
    }

    @Test
    fun `a month's outer corners are round`() {
        // December 2026 starts on a Tuesday and ends on a Thursday; weeks start on Monday.
        fun of(day: Int, col: Int) = MonthGrid.corners(java.time.LocalDate.of(2026, 12, day), col)
        assertEquals(MonthGrid.Corners(topStart = true, topEnd = false, bottomEnd = false, bottomStart = false), of(1, 1))
        assertEquals(MonthGrid.Corners(topStart = false, topEnd = true, bottomEnd = false, bottomStart = false), of(6, 6))
        assertEquals(MonthGrid.Corners(topStart = true, topEnd = false, bottomEnd = false, bottomStart = false), of(7, 0))
        assertEquals(MonthGrid.Corners(topStart = false, topEnd = false, bottomEnd = false, bottomStart = false), of(16, 2))
        assertEquals(MonthGrid.Corners(topStart = false, topEnd = false, bottomEnd = true, bottomStart = false), of(27, 6))
        assertEquals(MonthGrid.Corners(topStart = false, topEnd = false, bottomEnd = false, bottomStart = true), of(28, 0))
        assertEquals(MonthGrid.Corners(topStart = false, topEnd = false, bottomEnd = true, bottomStart = false), of(31, 3))
    }
}
