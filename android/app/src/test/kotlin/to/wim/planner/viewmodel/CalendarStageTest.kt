package to.wim.planner.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** The same rules as windows/src/lib/calendarStage.test.js. */
class CalendarStageTest {
    private val m = CalView.MONTH
    private val s = CalView.SCHEDULE
    private val w = CalView.WEEK
    private val stops = mapOf(m to 600f, s to 280f, w to 60f)

    @Test
    fun `a phone has three stages, a wide screen the list beside the week`() {
        assertEquals(listOf(m, s, w), CalendarStage.stages(false))
        assertEquals(listOf(m, w), CalendarStage.stages(true))
        assertEquals(s, CalendarStage.of(s, false))
        assertEquals(w, CalendarStage.of(s, true))
    }

    @Test
    fun `Dag and 3 dagen of an older version open as the week`() {
        for (v in listOf(CalView.DAY, CalView.THREE_DAYS)) for (wide in listOf(true, false)) assertEquals(w, CalendarStage.of(v, wide))
    }

    @Test
    fun `a tap on the handle goes one stage on and around`() {
        assertEquals(listOf(s, w, m), listOf(m, s, w).map { CalendarStage.next(it, false) })
        assertEquals(listOf(w, m), listOf(m, w).map { CalendarStage.next(it, true) })
    }

    @Test
    fun `a handle pulled a little stays, further it takes the nearest stage that way`() {
        assertEquals(s, CalendarStage.release(stops, s, 255f))
        assertEquals(w, CalendarStage.release(stops, s, 240f))
        assertEquals(m, CalendarStage.release(stops, s, 320f))
        assertEquals(s, CalendarStage.release(stops, m, 560f))
        assertEquals(w, CalendarStage.release(stops, m, 100f))
        // Nothing further that way.
        assertEquals(m, CalendarStage.release(stops, m, 700f))
    }

    @Test
    fun `in a very low window more than half the way is enough`() {
        val low = mapOf(m to 90f, s to 64f, w to 40f)
        assertEquals(m, CalendarStage.release(low, m, 80f))
        assertEquals(s, CalendarStage.release(low, m, 70f))
        assertEquals(s, CalendarStage.release(low, w, 60f))
    }

    @Test
    fun `Vandaag counts a small month scrolled to another month as away`() {
        val today = java.time.LocalDate.of(2026, 12, 28)
        assertEquals(true, CalendarStage.onMonth(null, today))
        assertEquals(true, CalendarStage.onMonth(today.withDayOfMonth(1), today))
        assertEquals(false, CalendarStage.onMonth(today.plusMonths(1), today))
    }

    @Test
    fun `while pulled the stage nearest to the finger shows`() {
        assertEquals(m, CalendarStage.nearest(stops, 500f))
        assertEquals(s, CalendarStage.nearest(stops, 300f))
        assertEquals(w, CalendarStage.nearest(stops, 100f))
    }

    @Test
    fun `the chosen day is wide, four times on a phone`() {
        assertEquals(4f, CalendarStage.chosenWeight(360f), 0f)
        assertEquals(2f, CalendarStage.chosenWeight(700f), 0f)
        val c = DayColumns(2, 4f, 100f)
        assertEquals(listOf(0f, 10f, 20f, 60f, 70f, 80f, 90f), (0..6).map(c::left))
        assertEquals(40f, c.width(2), 0f)
        assertEquals(60f, c.span(1, 3), 0f)
        // The weeks before and after have their wide day in the same place.
        assertEquals(-80f, c.left(-5), 0f)
        assertEquals(160f, c.left(10), 0f)
        assertEquals(listOf(0, 1, 2, 2, 3, 6, 6), listOf(-5f, 10f, 21f, 59f, 60f, 95f, 120f).map(c::at))
    }

    @Test
    fun `the day under a dragging finger stays the same when it gets wide`() {
        for (from in 0..6) for (to in 0..6) {
            val before = DayColumns(from, 4f, 100f)
            // The finger comes into the day over the edge on its own side.
            val x = if (to > from) before.left(to) + 0.1f else before.left(to) + before.width(to) - 0.1f
            if (kotlin.math.abs(to - from) == 1) assertEquals("$from to $to", to, DayColumns(to, 4f, 100f).at(x))
        }
    }

    @Test
    fun `overlapping hours count once`() {
        val h = 3_600_000L
        assertEquals(0, CalendarStage.plannedMinutes(emptyList()))
        assertEquals(180, CalendarStage.plannedMinutes(listOf(9 * h to 11 * h, 10 * h to 12 * h, 10 * h to 11 * h)))
        assertEquals(120, CalendarStage.plannedMinutes(listOf(13 * h to 14 * h, 9 * h to 10 * h)))
    }

    @Test
    fun `more planned hours, a darker day`() {
        assertEquals(listOf(0, 1, 1, 2, 3, 4, 5), listOf(0, 30, 179, 180, 330, 480, 600).map(CalendarStage::tint))
    }

    @Test
    fun `the small month starts on its first week, or later to show the day`() {
        assertEquals(10, CalendarStage.smallMonthTop(10, 12, 5))
        assertEquals(11, CalendarStage.smallMonthTop(10, 15, 5))
        assertEquals(14, CalendarStage.smallMonthTop(10, 15, 2))
    }

    @Test
    fun `overlapping blocks lie side by side, in a narrow day over each other`() {
        assertEquals(50f to 50f, CalendarStage.blockPlace(1, 2, 100f, narrow = false))
        assertEquals(0f to 35f, CalendarStage.blockPlace(0, 1, 35f, narrow = true))
        assertEquals(14f to 21f, CalendarStage.blockPlace(1, 2, 35f, narrow = true))
        // Many of them: smaller steps, the last one keeps half the day.
        assertEquals(15f to 15f, CalendarStage.blockPlace(3, 4, 30f, narrow = true))
    }

    @Test
    fun `the arrows go to the first of a month, today in its own month`() {
        val today = LocalDate.of(2026, 12, 28)
        assertEquals(LocalDate.of(2027, 1, 1), CalendarStage.stepMonth(today, true, today))
        assertEquals(today, CalendarStage.stepMonth(LocalDate.of(2027, 1, 31), false, today))
    }
}
