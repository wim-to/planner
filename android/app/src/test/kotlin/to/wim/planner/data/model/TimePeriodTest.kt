package to.wim.planner.data.model

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** The same cases as `windows/src/lib/timePeriod.test.js`. */
class TimePeriodTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun at(day: Int, h: Int, m: Int = 0, month: Int = 12) = LocalDateTime.of(2026, month, day, h, m).atZone(zone).toInstant().toEpochMilli()
    private val time = TimeConfig(db = "x", title = "Naam", date = "Datum", status = "Status", running = "Loopt", done = "Klaar")
    private val projects = listOf(
        Project(id = "a", name = "A", color = "#111111", time = time),
        Project(id = "b", name = "B", color = "#222222", toggl = TogglConfig(1, "W", "workspace")),
        Project(id = "c", name = "C", color = "#333333"),
    )

    private fun e(id: String, project: String, start: Long, end: Long?, running: Boolean = false) = TimeEntry(id, project, id, start, end, running)

    @Test
    fun aStoredPeriodFallsBackToThisWeekAndACustomPeriodKeepsItsDaysInOrder() {
        assertEquals(TimePeriod(TimePeriod.Kind.WEEK), TimePeriods.decode(null))
        assertEquals(TimePeriod(TimePeriod.Kind.MONTH), TimePeriods.decode("month"))
        assertEquals(TimePeriod(TimePeriod.Kind.WEEK), TimePeriods.decode("custom"))
        assertEquals(TimePeriod(TimePeriod.Kind.WEEK), TimePeriods.decode("custom:2026-12-xx:2026-12-01"))
        val c = TimePeriods.decode("custom:2026-12-10:2026-12-01")
        assertEquals(TimePeriod(TimePeriod.Kind.CUSTOM, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10)), c)
        assertEquals("custom:2026-12-01:2026-12-10", TimePeriods.encode(c))
        assertEquals(c, TimePeriods.decode(TimePeriods.encode(c)))
    }

    @Test
    fun weekMonthAndCustomRanges() {
        val thursday = LocalDate.of(2026, 12, 3)
        assertEquals(LocalDate.of(2026, 11, 30) to LocalDate.of(2026, 12, 7), TimePeriods.range(TimePeriod(), thursday, 1))
        assertEquals(LocalDate.of(2026, 11, 29), TimePeriods.range(TimePeriod(), thursday, 7).first)
        assertEquals(LocalDate.of(2026, 12, 1) to LocalDate.of(2027, 1, 1), TimePeriods.range(TimePeriod(TimePeriod.Kind.MONTH), thursday, 1))
        val custom = TimePeriod(TimePeriod.Kind.CUSTOM, LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 4))
        assertEquals(LocalDate.of(2026, 11, 2) to LocalDate.of(2026, 11, 5), TimePeriods.range(custom, thursday, 1))
    }

    @Test
    fun lastMonthIsTheWholeMonthBefore() {
        val today = LocalDate.of(2026, 1, 16)
        assertEquals(LocalDate.of(2025, 12, 1) to LocalDate.of(2026, 1, 1), TimePeriods.range(TimePeriod(TimePeriod.Kind.LAST_MONTH), today, 1))
        assertEquals(LocalDate.of(2025, 12, 1) to LocalDate.of(2026, 1, 1), TaskRange.rangeDays(TaskDateRange.LAST_MONTH, today, 1))
        assertEquals(TaskDateRange.LAST_MONTH, TaskDateRange.of(TimePeriod.Kind.LAST_MONTH))
        // Compared with the month before it, as a whole (it is over).
        val w = Stats.window(TimePeriod(TimePeriod.Kind.LAST_MONTH), today.atTime(10, 0), 1)
        assertEquals(LocalDate.of(2025, 11, 1).atStartOfDay(), w.prevFrom)
        assertEquals(LocalDate.of(2025, 12, 1).atStartOfDay(), w.prevTo)
    }

    @Test
    fun theNotionQueryCoversThePeriodWithADayOnEachSideNewestFirst() {
        val f = TimePeriods.filter(time, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8))
        val and = f["and"]!!.jsonArray
        assertEquals(jsonOf("property" to "Datum", "date" to mapOf("on_or_after" to "2026-11-30")), and[0])
        assertEquals(jsonOf("property" to "Datum", "date" to mapOf("before" to "2026-12-09")), and[1])
        assertEquals(jsonOf("property" to "Datum", "direction" to "descending"), TimePeriods.sorts(time)[0].jsonObject)
    }

    @Test
    fun columnsPerTimeProjectNewestFirstTotalsAndTheGrandTotal() {
        val entries = listOf(
            e("1", "a", at(1, 9), at(1, 10)),
            e("2", "a", at(2, 9), at(2, 9, 30)),
            e("3", "b", at(2, 13), at(2, 13, 15)),
            e("4", "a", at(9, 9), at(9, 10)), // after the period
            e("2", "a", at(2, 9), at(2, 9, 30)), // twice
        )
        val r = TimePeriods.columns(entries, projects, emptySet(), at(1, 0), at(8, 0), at(3, 12))
        assertEquals(listOf("a", "b"), r.columns.map { it.project?.id })
        assertEquals(listOf("2", "1"), r.columns[0].entries.map { it.id })
        assertEquals(listOf(90L, 15L), r.columns.map { it.minutes })
        assertEquals(105L, r.total)
    }

    @Test
    fun hiddenProjectsLeaveOutARunningTimerShowsFirstAndCountsFromThePeriodStartUpToNow() {
        val entries = listOf(
            e("r", "a", at(30, 23, month = 11), null, running = true),
            e("1", "a", at(2, 9), at(2, 10)),
            e("3", "b", at(2, 13), at(2, 13, 15)),
        )
        val r = TimePeriods.columns(entries, projects, setOf("b"), at(1, 0), at(8, 0), at(1, 1))
        assertEquals(listOf("a"), r.columns.map { it.project?.id })
        assertEquals(listOf("r", "1"), r.columns[0].entries.map { it.id })
        assertEquals(120L, r.columns[0].minutes)
        assertEquals(120L, r.total)
    }

    @Test
    fun entriesOfARemovedProjectShareALastColumn() {
        val r = TimePeriods.columns(listOf(e("9", "gone", at(2, 9), at(2, 9, 10))), projects, emptySet(), at(1, 0), at(8, 0), at(3, 0))
        assertEquals(listOf("a", "b", null), r.columns.map { it.project?.id })
        assertEquals(10L, r.columns[2].minutes)
    }

    @Test
    fun `Altijd covers every entry, only Aangepast counts as a filter`() {
        assertEquals(TimePeriod(TimePeriod.Kind.ALL), TimePeriods.decode("all"))
        assertEquals("all", TimePeriods.encode(TimePeriod(TimePeriod.Kind.ALL)))
        val (from, to) = TimePeriods.range(TimePeriod(TimePeriod.Kind.ALL), LocalDate.of(2026, 12, 5), 1)
        assertEquals(true, from <= LocalDate.of(2001, 1, 1) && to >= LocalDate.of(2099, 1, 1))
        assertEquals(false, TimePeriods.changed(TimePeriod()))
        assertEquals(false, TimePeriods.changed(TimePeriod(TimePeriod.Kind.ALL)))
        assertEquals(false, TimePeriods.changed(TimePeriod(TimePeriod.Kind.MONTH)))
        assertEquals(true, TimePeriods.changed(TimePeriod(TimePeriod.Kind.CUSTOM, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3))))
        assertEquals(listOf(TimePeriod.Kind.WEEK, TimePeriod.Kind.MONTH, TimePeriod.Kind.ALL), TimePeriods.QUICK)
        // Vandaag, Vorige week and Volgende week live in the filter: they light its mark.
        assertEquals(true, TimePeriods.changed(TimePeriod(TimePeriod.Kind.NEXT_WEEK)))
        assertEquals(TimePeriod(TimePeriod.Kind.NEXT_WEEK), TimePeriods.decode("nextWeek"))
        val wed = LocalDate.of(2026, 12, 16)
        assertEquals(wed to wed.plusDays(1), TimePeriods.range(TimePeriod(TimePeriod.Kind.DAY), wed, 1))
        assertEquals(LocalDate.of(2026, 12, 7) to LocalDate.of(2026, 12, 14), TimePeriods.range(TimePeriod(TimePeriod.Kind.LAST_WEEK), wed, 1))
        assertEquals(LocalDate.of(2026, 12, 21) to LocalDate.of(2026, 12, 28), TimePeriods.range(TimePeriod(TimePeriod.Kind.NEXT_WEEK), wed, 1))
    }

    @Test
    fun `Toggl Track is asked for at most three months back`() {
        val now = at(5, 15)
        assertEquals(now - 89 * Dates.DAY, TimePeriods.togglFrom(0L, now))
        assertEquals(at(1, 0), TimePeriods.togglFrom(at(1, 0), now))
    }

    @Test
    fun daysFallInTheirStretchSeenFromToday() {
        // Wednesday 16 December 2026, the week starting on Monday the 14th.
        val today = LocalDate.of(2026, 12, 16)
        fun b(d: LocalDate) = TimePeriods.bucket(d, today, 1)
        assertEquals(TimeBucket.TODAY, b(today))
        assertEquals(TimeBucket.TODAY, b(today.plusDays(1)))
        assertEquals(TimeBucket.YESTERDAY, b(LocalDate.of(2026, 12, 15)))
        assertEquals(TimeBucket.EARLIER_THIS_WEEK, b(LocalDate.of(2026, 12, 14)))
        assertEquals(TimeBucket.LAST_WEEK, b(LocalDate.of(2026, 12, 7)))
        assertEquals(TimeBucket.LAST_WEEK, b(LocalDate.of(2026, 12, 13)))
        assertEquals(TimeBucket.EARLIER_THIS_MONTH, b(LocalDate.of(2026, 12, 1)))
        assertEquals(TimeBucket.LAST_MONTH, b(LocalDate.of(2026, 11, 1)))
        assertEquals(TimeBucket.EARLIER, b(LocalDate.of(2026, 10, 31)))
        // On a Monday yesterday is last week's Sunday: Gisteren wins.
        assertEquals(TimeBucket.YESTERDAY, TimePeriods.bucket(LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 14), 1))
    }

    @Test
    fun byDateHasTheSameEntriesAndTotalAsByProject() {
        val now = at(16, 12)
        val entries = listOf(
            e("1", "a", at(16, 9), at(16, 10)),
            e("2", "b", at(15, 9), at(15, 9, 30)),
            e("3", "zz", at(16, 11), null, running = true),
            e("4", "a", at(2, 9), at(2, 11)),
        )
        val from = at(1, 0)
        val to = at(1, 0, month = 12) + 31 * Dates.DAY
        val byProject = TimePeriods.columns(entries, projects, emptySet(), from, to, now)
        val byDate = TimePeriods.dateColumns(entries, projects, emptySet(), from, to, now, zone, 1)
        assertEquals(byProject.total, byDate.total)
        assertEquals(listOf(TimeBucket.TODAY, TimeBucket.YESTERDAY, TimeBucket.EARLIER_THIS_MONTH), byDate.columns.map { it.bucket })
        // Running first, then newest first.
        assertEquals(listOf("3", "1"), byDate.columns[0].entries.map { it.id })
        assertEquals(60L + 60L, byDate.columns[0].minutes)
        assertEquals(listOf("d:today", "d:yesterday", "d:earlierThisMonth"), byDate.columns.map { it.key })
        assertEquals("p:a", byProject.columns[0].key)
    }

    @Test
    fun byDateLeavesOutWhatTijdsFilterHides() {
        val now = at(16, 12)
        val entries = listOf(e("1", "a", at(16, 9), at(16, 10)), e("2", "b", at(16, 10), at(16, 11)))
        val byDate = TimePeriods.dateColumns(entries, projects, setOf("b"), at(1, 0), at(31, 0), now, zone, 1)
        assertEquals(listOf("1"), byDate.columns.single().entries.map { it.id })
    }

    @Test
    fun theGroupingFallsBackToPerProject() {
        assertEquals(TimeGrouping.PROJECT, TimeGrouping.of(null))
        assertEquals(TimeGrouping.PROJECT, TimeGrouping.of("x"))
        assertEquals(TimeGrouping.DATE, TimeGrouping.of("date"))
    }

    @Test
    fun allLoadsOnlyRecentMonthsAndOlderStepByStep() {
        val today = LocalDate.of(2026, 12, 16)
        val all = TimePeriod(TimePeriod.Kind.ALL)
        assertEquals(3, TimePeriods.BACK_STEP)
        assertEquals(LocalDate.of(2026, 9, 1), TimePeriods.loadRange(all, today, 1).first)
        assertEquals(LocalDate.of(2100, 1, 1), TimePeriods.loadRange(all, today, 1).second)
        assertEquals(LocalDate.of(2026, 6, 1), TimePeriods.loadRange(all, today, 1, 6).first)
        // Any other period loads exactly itself.
        val week = TimePeriod(TimePeriod.Kind.WEEK)
        assertEquals(TimePeriods.range(week, today, 1), TimePeriods.loadRange(week, today, 1))
    }
}
