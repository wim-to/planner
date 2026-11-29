package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class GridScrollTest {
    @Test
    fun todayOpensAnHourBeforeNow() {
        assertEquals(13, GridScroll.openHour(true, 14 * 60 + 20, 8, 20))
    }

    @Test
    fun todayEarlyOrLateStaysInsideTheDay() {
        assertEquals(0, GridScroll.openHour(true, 20, 8, 20))
        assertEquals(22, GridScroll.openHour(true, 23 * 60 + 50, 8, 20))
    }

    @Test
    fun otherDaysOpenAtTheStartOfTheDay() {
        assertEquals(8, GridScroll.openHour(false, 14 * 60, 8, 20))
        assertEquals(0, GridScroll.openHour(false, 14 * 60, 0, 24))
    }
}
