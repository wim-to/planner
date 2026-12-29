package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarRangeTest {
    @Test
    fun `the view menus run from Maand to Dag with Planning last, each view once`() {
        assertEquals(listOf(CalView.MONTH, CalView.WEEK, CalView.THREE_DAYS, CalView.DAY, CalView.SCHEDULE), CalView.MENU)
        assertEquals(CalView.entries.toSet(), CalView.MENU.toSet())
    }

    @Test
    fun stepStillMovesAWholePeriod() {
        val d = LocalDate.of(2026, 12, 3)
        assertEquals(d.plusDays(3), CalendarRange.step(CalView.THREE_DAYS, d, true))
        assertEquals(d.plusWeeks(1), CalendarRange.step(CalView.WEEK, d, true))
    }

    @Test
    fun `the load window covers the whole month from the week before to the week after`() {
        // Sunday 29 November 2026, weeks start on Monday (1).
        val day = CalendarRange.days(CalView.DAY, LocalDate.of(2026, 11, 29), 1)
        val (from, end) = CalendarRange.loadWindow(day, 1)
        assertEquals(LocalDate.of(2026, 10, 19), from)
        assertEquals(LocalDate.of(2026, 12, 14), end)
        // Every view of a day in that month fits inside, so switching views needs no load.
        for (v in CalView.entries) {
            val days = CalendarRange.days(v, LocalDate.of(2026, 11, 10), 1)
            assertTrue(v.name, !days.first().isBefore(from) && days.last().isBefore(end))
        }
    }

    @Test
    fun `a 3-day view across a month end loads both months`() {
        val days = CalendarRange.days(CalView.THREE_DAYS, LocalDate.of(2026, 11, 30), 1)
        val (from, end) = CalendarRange.loadWindow(days, 1)
        assertEquals(LocalDate.of(2026, 10, 19), from)
        assertEquals(LocalDate.of(2027, 1, 11), end)
    }

    @Test
    fun `today is in view only when the shown days or month hold it`() {
        val today = LocalDate.of(2026, 12, 14)
        fun shown(v: CalView, anchor: LocalDate) = CalendarRange.todayInView(v, anchor, CalendarRange.days(v, anchor, 1), today)
        assertEquals(true, shown(CalView.DAY, today))
        assertEquals(false, shown(CalView.DAY, LocalDate.of(2026, 12, 18)))
        assertEquals(true, shown(CalView.THREE_DAYS, LocalDate.of(2026, 12, 12)))
        assertEquals(false, shown(CalView.THREE_DAYS, LocalDate.of(2026, 12, 17)))
        assertEquals(true, shown(CalView.WEEK, LocalDate.of(2026, 12, 20)))
        assertEquals(false, shown(CalView.WEEK, LocalDate.of(2026, 12, 21)))
        // Maand: today's month only, not the days of the month before or after that fill its grid.
        assertEquals(true, shown(CalView.MONTH, LocalDate.of(2026, 12, 1)))
        assertEquals(false, shown(CalView.MONTH, LocalDate.of(2027, 1, 1)))
        assertEquals(false, shown(CalView.MONTH, LocalDate.of(2025, 12, 1)))
    }

    @Test
    fun `choosing Maand goes to today's week, another month stays that month`() {
        val today = LocalDate.of(2026, 12, 14)
        assertEquals(true, CalendarRange.opensOnToday(CalView.DAY, CalView.MONTH, LocalDate.of(2026, 12, 30), today))
        assertEquals(false, CalendarRange.opensOnToday(CalView.DAY, CalView.MONTH, LocalDate.of(2027, 1, 1), today))
        assertEquals(false, CalendarRange.opensOnToday(CalView.MONTH, CalView.MONTH, today, today))
        assertEquals(false, CalendarRange.opensOnToday(CalView.DAY, CalView.WEEK, today, today))
    }
}

class SwipeColumnsTest {
    @Test
    fun `the 3-day view settles on the nearest day column, a fling glides further`() {
        // 100 px per column; dragged 130 px to the left: one day forward.
        assertEquals(1, CalendarRange.swipeColumns(-130f, 0f, 100f, 1, 3))
        assertEquals(-2, CalendarRange.swipeColumns(180f, 0f, 100f, 1, 3))
        // A short drag with a fast fling to the left glides two columns on.
        assertEquals(2, CalendarRange.swipeColumns(-40f, -800f, 100f, 1, 3))
        // Never more than the columns drawn either side.
        assertEquals(3, CalendarRange.swipeColumns(-900f, -3000f, 100f, 1, 3))
    }

    @Test
    fun `day and week move a whole period or stay`() {
        // Week: 7 columns of 50 px. Less than half a week stays, more goes a whole week.
        assertEquals(0, CalendarRange.swipeColumns(-100f, 0f, 50f, 7, 7))
        assertEquals(7, CalendarRange.swipeColumns(-200f, 0f, 50f, 7, 7))
        assertEquals(-7, CalendarRange.swipeColumns(60f, 1500f, 50f, 7, 7))
    }

    @Test
    fun `a quick flick without tracked speed counts with its average speed`() {
        // 270 px in 80 ms, no points left to measure: 3375 px/s to the left.
        assertEquals(-3375f, CalendarRange.flickVelocity(0f, -270f, 80), 0.01f)
        // A tracked speed is kept as it is.
        assertEquals(-900f, CalendarRange.flickVelocity(-900f, -270f, 80), 0.01f)
        // A slower drag that ended at rest stays at 0.
        assertEquals(0f, CalendarRange.flickVelocity(0f, -270f, 600), 0.01f)
        assertEquals(0f, CalendarRange.flickVelocity(0f, -270f, 0), 0.01f)
    }

    @Test
    fun `a quick short flick always moves one step its way`() {
        // Week of 140 px columns: a 150 px flick at 2000 px/s is far below half a week, yet goes on.
        assertEquals(7, CalendarRange.swipeColumns(-150f, -2000f, 140f, 7, 7, flingPx = 1000f))
        assertEquals(-7, CalendarRange.swipeColumns(150f, 2000f, 140f, 7, 7, flingPx = 1000f))
        // Before the finger moved the grid at all, the flick alone decides.
        assertEquals(1, CalendarRange.swipeColumns(0f, -1200f, 1000f, 1, 3, flingPx = 1000f))
        // Too slow: it springs back.
        assertEquals(0, CalendarRange.swipeColumns(-150f, -500f, 140f, 7, 7, flingPx = 1000f))
        // A flick back against the drag (changed mind) does not move.
        assertEquals(0, CalendarRange.swipeColumns(-150f, 2000f, 140f, 7, 7, flingPx = 1000f))
    }

    @Test
    fun `the Planning list grows on either side without moving what it held`() {
        val d = LocalDate.of(2026, 12, 3)
        val start = CalendarRange.days(CalView.SCHEDULE, d, 1)
        assertEquals(PlanWeeks.START * 7, start.size)
        assertEquals(d, start.first())
        val later = CalendarRange.days(CalView.SCHEDULE, d, 1, PlanWeeks().grown(true)!!)
        assertEquals(start, later.take(start.size))
        assertEquals(start.size + PlanWeeks.STEP * 7, later.size)
        val earlier = CalendarRange.days(CalView.SCHEDULE, d, 1, PlanWeeks().grown(false)!!)
        assertEquals(start, earlier.takeLast(start.size))
        assertEquals(d.minusWeeks(PlanWeeks.STEP.toLong()), earlier.first())
        // Only the list grows.
        assertEquals(7, CalendarRange.days(CalView.WEEK, d, 1, PlanWeeks(8, 8)).size)
    }

    @Test
    fun `Planning keeps the day it was asked for while it grows, and stops at its most`() {
        val day = LocalDate.of(2026, 12, 3)
        assertEquals(day, PlanWeeks(day = day).grown(true)!!.grown(false)!!.day)
        assertEquals(null, PlanWeeks(PlanWeeks.MAX, 0).grown(true))
        assertEquals(null, PlanWeeks(0, PlanWeeks.MAX).grown(false))
    }

    @Test
    fun `more weeks are fetched long before the end of the list`() {
        assertTrue(PlanWeeks.wants(12, 40, scrolling = false))
        // Enough rows ready, or half a year with little planned.
        assertEquals(false, PlanWeeks.wants(PlanWeeks.ROWS_READY, 40, scrolling = true))
        assertEquals(false, PlanWeeks.wants(12, PlanWeeks.DAYS_READY.toLong(), scrolling = false))
        // At the very end a finger that goes on gets more.
        assertTrue(PlanWeeks.wants(2, 400, scrolling = true))
        assertEquals(false, PlanWeeks.wants(2, 400, scrolling = false))
    }

    @Test
    fun `Planning is on the day on top of its list, not where the list begins`() {
        val anchor = java.time.LocalDate.of(2026, 11, 30)
        val top = java.time.LocalDate.of(2026, 12, 28)
        assertEquals(top, CalendarRange.shownDay(CalView.SCHEDULE, anchor, top))
        assertEquals(anchor, CalendarRange.shownDay(CalView.SCHEDULE, anchor, null))
        assertEquals(anchor, CalendarRange.shownDay(CalView.WEEK, anchor, top))
    }
}
