package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarRange
import java.time.LocalDate

class MiniMonthLayoutTest {
    @Test
    fun oneMonthOnAPhoneMoreOnWiderScreensAtMostSix() {
        assertEquals(1, MiniMonthLayout.monthsThatFit(0f))
        assertEquals(1, MiniMonthLayout.monthsThatFit(411f))
        assertEquals(1, MiniMonthLayout.monthsThatFit(583f))
        assertEquals(2, MiniMonthLayout.monthsThatFit(584f))
        assertEquals(2, MiniMonthLayout.monthsThatFit(800f))
        assertEquals(3, MiniMonthLayout.monthsThatFit(900f))
        assertEquals(4, MiniMonthLayout.monthsThatFit(1280f))
        assertEquals(6, MiniMonthLayout.monthsThatFit(4000f))
    }

    @Test
    fun bandCoversTheWeekInWeekAndThreeDaysInThreeDaysOnly() {
        val sun = LocalDate.of(2026, 12, 13)
        assertEquals((7..13).map { LocalDate.of(2026, 12, it) }.toSet(), MiniMonthLayout.shownRange(CalView.WEEK, sun, 1))
        assertEquals((13..15).map { LocalDate.of(2026, 12, it) }.toSet(), MiniMonthLayout.shownRange(CalView.THREE_DAYS, sun, 1))
        assertTrue(MiniMonthLayout.shownRange(CalView.DAY, sun, 1).isEmpty())
        assertTrue(MiniMonthLayout.shownRange(CalView.SCHEDULE, sun, 1).isEmpty())
    }

    @Test
    fun bandEndsAreRoundedAtTheRangeEndsAndAtTheEdgeOfAWeekRow() {
        val days = CalendarRange.days(CalView.MONTH, LocalDate.of(2026, 12, 1), 1)
        val range = MiniMonthLayout.shownRange(CalView.THREE_DAYS, LocalDate.of(2026, 12, 12), 1)
        fun at(d: Int) = MiniMonthLayout.band(days, days.indexOf(LocalDate.of(2026, 12, d)), range)
        assertNull(at(11))
        assertEquals(MiniMonthLayout.Band(start = true, end = false), at(12))
        assertEquals(MiniMonthLayout.Band(start = false, end = true), at(13))
        assertEquals(MiniMonthLayout.Band(start = true, end = true), at(14))
        assertNull(at(15))
    }
}
