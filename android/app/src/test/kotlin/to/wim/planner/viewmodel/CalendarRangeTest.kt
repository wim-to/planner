package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CalendarRangeTest {
    private val dec = LocalDate.of(2026, 12, 28)

    private fun shown(stage: CalView, wide: Boolean = false, month: LocalDate? = null, from: LocalDate = dec) =
        CalendarRange.shown(stage, wide, dec, month, from, CalendarRange.SCHEDULE_WEEKS, 1)

    @Test
    fun `an older version's Dag and 3 dagen are still read, an unknown view is the week`() {
        assertEquals(CalView.DAY, CalView.of("day"))
        assertEquals(CalView.THREE_DAYS, CalView.of("3day"))
        assertEquals(CalView.WEEK, CalView.of("something new"))
    }

    @Test
    fun `each stage has its own days on screen`() {
        assertEquals(CalendarRange.week(dec, 1), shown(CalView.WEEK))
        assertEquals(dec, shown(CalView.WEEK).first())
        // Six weeks from the one with the 1st; another month when it was scrolled there.
        assertEquals(LocalDate.of(2026, 11, 30), shown(CalView.MONTH, wide = true).first())
        assertEquals(42, shown(CalView.MONTH, wide = true).size)
        assertEquals(LocalDate.of(2027, 2, 1), shown(CalView.MONTH, wide = true, month = LocalDate.of(2027, 2, 1)).first())
    }

    @Test
    fun `a phone's month has the days of its list too`() {
        val list = shown(CalView.MONTH)
        assertEquals(LocalDate.of(2026, 11, 30), list.first())
        assertEquals(LocalDate.of(2027, 1, 24), list.last())
        // The small month scrolled far on: without a gap, up to there.
        val far = shown(CalView.MONTH, month = LocalDate.of(2027, 5, 1))
        assertEquals(dec, far.first())
        assertEquals(LocalDate.of(2027, 6, 6), far.last())
        // Years on: only the list, not everything in between.
        val years = shown(CalView.MONTH, month = LocalDate.of(2031, 5, 1))
        assertEquals(dec, years.first())
        assertEquals(LocalDate.of(2027, 1, 24), years.last())
    }

    @Test
    fun `the list goes on with a day it holds, unless it grew long`() {
        assertTrue(CalendarRange.keepsList(dec, 4, dec.plusDays(10), 1))
        assertFalse(CalendarRange.keepsList(dec, 4, dec.plusWeeks(4), 1))
        assertFalse(CalendarRange.keepsList(dec, 4, dec.minusDays(1), 1))
        assertFalse(CalendarRange.keepsList(dec, 52, dec.plusDays(10), 1))
        // From a day halfway the week the list has that whole week.
        assertTrue(CalendarRange.keepsList(dec.plusDays(3), 4, dec, 1))
    }

    @Test
    fun `the load window covers the whole month from the week before to the week after`() {
        // Sunday 29 November 2026, weeks start on Monday (1).
        val (from, end) = CalendarRange.loadWindow(listOf(LocalDate.of(2026, 11, 29)), 1)
        assertEquals(LocalDate.of(2026, 10, 19), from)
        assertEquals(LocalDate.of(2026, 12, 14), end)
        // The week and the month of a day in that month fit inside, so going between them needs no load.
        for (v in listOf(CalView.WEEK, CalView.MONTH)) {
            val day = LocalDate.of(2026, 11, 10)
            val days = CalendarRange.shown(v, true, day, null, day, 4, 1)
            assertTrue(v.name, !days.first().isBefore(from) && days.last().isBefore(end))
        }
    }

    @Test
    fun `Maand loads the weeks above a month that starts on the first day of the week`() {
        // 1 March 2027 is a Monday: its own weeks hold no day of February, but scrolling there shows some.
        val days = LocalDate.of(2027, 3, 1).let { CalendarRange.shown(CalView.MONTH, true, it, null, it, 4, 1) }
        assertEquals(LocalDate.of(2027, 3, 1), days.first())
        val top = CalendarRange.firstOnScreen(CalView.MONTH, days)
        assertEquals(LocalDate.of(2027, 2, 8), top)
        assertEquals(LocalDate.of(2027, 1, 25), CalendarRange.loadWindow(listOf(top, days.last()), 1).first)
        assertEquals(days.first(), CalendarRange.firstOnScreen(CalView.WEEK, days))
    }

    @Test
    fun `a week across a month end loads both months`() {
        val (from, end) = CalendarRange.loadWindow(CalendarRange.week(LocalDate.of(2026, 11, 30), 1), 1)
        assertTrue(!from.isAfter(LocalDate.of(2026, 11, 23)) && !end.isBefore(LocalDate.of(2027, 1, 4)))
    }
}

class SwipeColumnsTest {
    @Test
    fun `steps of one column settle on the nearest one, a fling glides further`() {
        // 100 px per column; dragged 130 px to the left: one day forward.
        assertEquals(1, CalendarRange.swipeColumns(-130f, 0f, 100f, 1, 3))
        assertEquals(-2, CalendarRange.swipeColumns(180f, 0f, 100f, 1, 3))
        // A short drag with a fast fling to the left glides two columns on.
        assertEquals(2, CalendarRange.swipeColumns(-40f, -800f, 100f, 1, 3))
        // Never more than the columns drawn either side.
        assertEquals(3, CalendarRange.swipeColumns(-900f, -3000f, 100f, 1, 3))
    }

    @Test
    fun `the week moves a whole week or stays`() {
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
    fun `the list has whole weeks and grows by four`() {
        val d = java.time.LocalDate.of(2026, 12, 2)
        assertEquals(28, CalendarRange.list(d, CalendarRange.SCHEDULE_WEEKS, 1).size)
        assertEquals(56, CalendarRange.list(d, 8, 1).size)
        assertEquals(LocalDate.of(2026, 11, 30), CalendarRange.list(d, 4, 1).first())
        assertEquals(LocalDate.of(2026, 11, 29), CalendarRange.list(d, 4, 7).first())
    }

    @Test
    fun planningGrowsFourWeeksEarlierUpToItsMost() {
        val day = LocalDate.of(2026, 12, 3)
        assertEquals(LocalDate.of(2026, 11, 5) to 8, CalendarRange.earlierSchedule(day, 4))
        assertEquals(null, CalendarRange.earlierSchedule(day, CalendarRange.SCHEDULE_MAX_WEEKS))
        // The days shown before stay in the list: the earlier weeks come on top of them.
        val (anchor, weeks) = CalendarRange.earlierSchedule(day, 4)!!
        val days = CalendarRange.list(anchor, weeks, 1)
        assertEquals(CalendarRange.list(day, 4, 1), days.takeLast(28))
    }
}
