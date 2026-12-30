package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadedSpanTest {
    private val d = Dates.DAY

    private data class Item(val id: String, val start: Long, val end: Long, val running: Boolean = false)

    private fun merge(old: List<Item>, loaded: List<Item>, from: Long, to: Long, span: Pair<Long, Long>) =
        LoadedSpan.merge(old, loaded, from, to, span, { it.start }, { it.end }, { it.id }, keep = { !it.running })

    @Test fun nothingLoadedYetGivesTheNewStretch() {
        assertEquals(10 * d to 50 * d, LoadedSpan.span(0, 0, 10 * d, 50 * d))
    }

    @Test fun touchingStretchesGrowTogether() {
        assertEquals(0L to 80 * d, LoadedSpan.span(0, 40 * d, 40 * d, 80 * d))
        assertEquals(0L to 80 * d, LoadedSpan.span(30 * d, 80 * d, 0, 45 * d))
    }

    @Test fun aJumpFarAwayStartsOver() {
        assertEquals(200 * d to 240 * d, LoadedSpan.span(0, 40 * d, 200 * d, 240 * d))
    }

    @Test fun tooLongIsCutOnTheOldSide() {
        // Forward: the oldest days go.
        assertEquals(30 * d to 150 * d, LoadedSpan.span(0, 110 * d, 100 * d, 150 * d))
        // Back: the latest days go, the new stretch stays whole.
        assertEquals(0L to 120 * d, LoadedSpan.span(40 * d, 150 * d, 0, 50 * d))
    }

    @Test fun timeAlwaysComesWithThisWeek() {
        val week = 100 * d to 107 * d
        fun time(from: Long, to: Long) = LoadedSpan.withNow(from * d, to * d, week.first, week.second)
        assertEquals(90 * d to 130 * d, time(90, 130))
        assertEquals(60 * d to 107 * d, time(60, 90))
        // Another season: only this week, which stays joined with what was loaded around it.
        assertEquals(week, time(300, 340))
        assertEquals(90 * d to 130 * d, LoadedSpan.span(90 * d, 130 * d, week.first, week.second))
        // A long stretch of Planning that holds this week stays whole.
        assertEquals(0L to 400 * d, time(0, 400))
    }

    @Test fun aNewStretchLongerThanTheMostStaysWhole() {
        assertEquals(0L to 160 * d, LoadedSpan.span(0, 110 * d, 0, 160 * d))
        assertEquals(10 * d to 170 * d, LoadedSpan.span(50 * d, 170 * d, 10 * d, 170 * d))
    }

    @Test fun mergeKeepsOldOutsideAndTakesTheNewInside() {
        val old = listOf(
            Item("before", 5 * d, 5 * d + 3600_000),
            Item("inside-old", 25 * d, 25 * d + 3600_000),
            Item("across", 19 * d, 21 * d),
            Item("too-far", -50 * d, -49 * d),
        )
        val loaded = listOf(Item("inside-new", 26 * d, 26 * d + 3600_000), Item("across", 19 * d, 22 * d))
        val out = merge(old, loaded, 20 * d, 40 * d, 0L to 40 * d)
        assertEquals(listOf("before", "inside-new", "across"), out.map { it.id })
        // The one loaded again is the new version.
        assertEquals(22 * d, out.first { it.id == "across" }.end)
    }

    @Test fun anOldRunningTimerNeverStays() {
        val out = merge(listOf(Item("run", 5 * d, 5 * d, running = true)), emptyList(), 20 * d, 40 * d, 0L to 40 * d)
        assertTrue(out.isEmpty())
    }

    @Test fun pointItemsCountByTheirStart() {
        val old = listOf(Item("at-from", 20 * d, 20 * d), Item("just-before", 20 * d - 1, 20 * d - 1))
        assertEquals(listOf("just-before"), merge(old, emptyList(), 20 * d, 40 * d, 0L to 40 * d).map { it.id })
    }

    @Test fun prefetchNearTheEdgeOnly() {
        assertTrue(LoadedSpan.nearEdge(35 * d, 42 * d, 0, 45 * d))
        assertTrue(LoadedSpan.nearEdge(3 * d, 10 * d, 0, 45 * d))
        assertFalse(LoadedSpan.nearEdge(20 * d, 27 * d, 0, 45 * d))
        // Not loaded at all: that is a normal load, not a prefetch.
        assertFalse(LoadedSpan.nearEdge(50 * d, 57 * d, 0, 45 * d))
    }
    private fun kept(old: List<Item>, from: Long, to: Long) = LoadedSpan.keptOnError(old, from, to, { it.start }, { it.end }, { it.id }).map { it.id }

    @Test fun aFailedLoadKeepsWhatOverlapsEvenOutsideTheOldRange() {
        // The app had another month loaded; the coming days only in the widgets' copy: an offline
        // refresh of those days keeps them instead of clearing the widgets.
        val old = listOf(Item("today", 20 * d + 9, 20 * d + 10), Item("next-month", 50 * d, 50 * d + 1), Item("yesterday", 19 * d, 19 * d + 1))
        assertEquals(listOf("today"), kept(old, 20 * d, 27 * d))
    }

    @Test fun aFailedLoadKeepsEachItemOnce() {
        val old = listOf(Item("a", 21 * d, 21 * d + 5), Item("a", 21 * d, 21 * d + 5), Item("b", 22 * d, 22 * d))
        assertEquals(listOf("a", "b"), kept(old, 20 * d, 27 * d))
    }

    @Test fun aFailedLoadKeepsItemsRunningIntoTheStretch() {
        assertEquals(listOf("long"), kept(listOf(Item("long", 15 * d, 21 * d), Item("ended", 15 * d, 20 * d)), 20 * d, 27 * d))
    }

    @Test fun aRunningTimerFarAwayStaysUntilItsOwnDaysAreAsked() {
        val timer = Item("t", 300 * d, 300 * d, running = true)
        fun load(loaded: List<Item>, from: Long, to: Long) =
            LoadedSpan.merge(listOf(timer), loaded, from, to, from to to, { it.start }, { it.end }, { it.id }, keep = { !it.running }, always = { it.running })
        assertEquals(listOf(timer), load(emptyList(), 0, 40 * d))
        assertEquals(emptyList<Item>(), load(emptyList(), 290 * d, 310 * d))
        assertEquals(listOf(false), load(listOf(timer.copy(running = false)), 0, 40 * d).map { it.running })
    }

    @Test fun onlyTheDaysThatAreNotThereYetAreMissing() {
        assertEquals(40 * d to 80 * d, LoadedSpan.missing(0, 40 * d, 10 * d, 80 * d))
        assertEquals(-20 * d to 0L, LoadedSpan.missing(0, 40 * d, -20 * d, 30 * d))
        assertEquals(null, LoadedSpan.missing(0, 40 * d, 0, 40 * d))
    }

    @Test fun scrollingAsksOnlyForWhatIsMissing() {
        assertEquals(null, LoadedSpan.toLoad(0, 40 * d, 10 * d, 40 * d))
        assertEquals(40 * d to 70 * d, LoadedSpan.toLoad(0, 40 * d, 30 * d, 70 * d))
        // A little further: the days in between too. Far away or nothing loaded: only what is shown.
        assertEquals(40 * d to 90 * d, LoadedSpan.toLoad(0, 40 * d, 60 * d, 90 * d))
        assertEquals(400 * d to 440 * d, LoadedSpan.toLoad(0, 40 * d, 400 * d, 440 * d))
        assertEquals(400 * d to 440 * d, LoadedSpan.toLoad(0, 0, 400 * d, 440 * d))
        assertEquals(-5 * d to 45 * d, LoadedSpan.toLoad(0, 40 * d, -5 * d, 45 * d))
    }

    @Test fun theMonthsAroundLoadBeforeTheyAreScrolledTo() {
        assertEquals(listOf(140 * d to 232 * d, 8 * d to 100 * d), LoadedSpan.around(100 * d, 140 * d, 100 * d, 140 * d))
        // Enough left on both sides: nothing. Running out on one side: only that one.
        assertEquals(emptyList<Pair<Long, Long>>(), LoadedSpan.around(8 * d, 232 * d, 120 * d, 160 * d))
        assertEquals(listOf(232 * d to 292 * d), LoadedSpan.around(8 * d, 232 * d, 160 * d, 200 * d))
        assertEquals(emptyList<Pair<Long, Long>>(), LoadedSpan.around(100 * d, 140 * d, 90 * d, 130 * d))
    }
}
