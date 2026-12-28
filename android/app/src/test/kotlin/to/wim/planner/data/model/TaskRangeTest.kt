package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Taken's date filter: the same cases as Windows' taskRange.test.js. */
class TaskRangeTest {
    private val zone = ZoneId.of("Europe/Brussels")

    /** Thursday 3 December 2026; the week starts on Monday (1). */
    private val today = LocalDate.of(2026, 12, 3)

    private fun t(deadline: String?, ps: String? = null) =
        Task(id = "a".repeat(32), kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "k", title = "T", deadline = deadline, ps = ps)

    private fun passes(task: Task, f: TaskDateFilter) = TaskRange.passes(task, f, today, 1, zone)

    private fun f(range: TaskDateRange) = TaskDateFilter(range = range)

    @Test
    fun `a stored date filter is made valid`() {
        assertEquals(TaskDateFilter(), TaskRange.decode(null))
        assertEquals(TaskDateFilter(), TaskRange.decode("not json"))
        assertEquals(
            TaskDateFilter(TaskDateField.PLANNING, TaskDateRange.CUSTOM, LocalDate.of(2026, 12, 1), null),
            TaskRange.decode("""{"field":"planning","range":"custom","from":"2026-12-01","to":"x"}"""),
        )
        assertEquals(TaskDateRange.ANY, TaskRange.decode("""{"range":"nope"}""").range)
    }

    @Test
    fun `a date filter is stored in the shape Windows uses and read back`() {
        val df = TaskDateFilter(TaskDateField.PLANNING, TaskDateRange.CUSTOM, LocalDate.of(2026, 12, 10), null)
        assertEquals("""{"field":"planning","range":"custom","from":"2026-12-10","to":""}""", TaskRange.encode(df))
        assertEquals(df, TaskRange.decode(TaskRange.encode(df)))
    }

    @Test
    fun `the date filter is on only when it leaves tasks out`() {
        assertFalse(TaskRange.on(TaskDateFilter()))
        assertFalse(TaskRange.on(f(TaskDateRange.CUSTOM)))
        assertTrue(TaskRange.on(TaskDateFilter(range = TaskDateRange.CUSTOM, to = LocalDate.of(2026, 12, 31))))
        assertTrue(TaskRange.on(f(TaskDateRange.TODAY)))
    }

    @Test
    fun `a deadline stored with another offset counts on the day it is here`() {
        // 2 December 23:30 in London is 3 December in Brussels; 3 December 3:00 in Tokyo is the 2nd.
        val today = t("2026-12-02").copy(deadlineFull = "2026-12-02T23:30:00.000+00:00")
        val yesterday = t("2026-12-03").copy(deadlineFull = "2026-12-03T03:00:00.000+09:00")
        assertFalse(TaskRange.isLate(today, this.today, zone))
        assertTrue(passes(today, f(TaskDateRange.TODAY)))
        assertTrue(TaskRange.isLate(yesterday, this.today, zone))
        assertEquals(1, Stats.taskOverview(listOf(today, yesterday), emptyList(), emptyList(), TaskDateFilter(), this.today, 1, zone).late)
    }

    @Test
    fun `ranges relative to today, by deadline`() {
        assertTrue(passes(t("2026-12-02"), f(TaskDateRange.OVERDUE)))
        assertFalse(passes(t("2026-12-03"), f(TaskDateRange.OVERDUE)))
        assertTrue(passes(t("2026-12-03"), f(TaskDateRange.TODAY)))
        // The week starts on Monday 30 November.
        assertTrue(passes(t("2026-11-30"), f(TaskDateRange.THIS_WEEK)))
        assertTrue(passes(t("2026-12-06"), f(TaskDateRange.THIS_WEEK)))
        assertFalse(passes(t("2026-12-07"), f(TaskDateRange.THIS_WEEK)))
        assertTrue(passes(t("2026-12-07"), f(TaskDateRange.NEXT_WEEK)))
        assertTrue(passes(t("2026-11-23"), f(TaskDateRange.LAST_WEEK)))
        // A done task: an open one is late and always passes.
        assertFalse(passes(t("2026-11-30").copy(statusGroup = "complete"), f(TaskDateRange.LAST_WEEK)))
        // The same periods as Tijd and Routines (2026-12-14); Achterstallig and Zonder datum are Taken's own.
        assertEquals(TaskDateRange.THIS_WEEK, TaskDateRange.of(TimePeriod.Kind.WEEK))
        assertEquals(TimePeriod.Kind.ALL, TaskDateRange.ANY.kind)
        assertEquals(null, TaskDateRange.OVERDUE.kind)
        assertTrue(passes(t("2026-12-31"), f(TaskDateRange.THIS_MONTH)))
        assertFalse(passes(t("2027-01-01"), f(TaskDateRange.THIS_MONTH)))
        assertTrue(passes(t(null), f(TaskDateRange.NONE)))
        assertFalse(passes(t("2026-12-03"), f(TaskDateRange.NONE)))
        assertFalse(passes(t(null), f(TaskDateRange.TODAY)))
        assertTrue(passes(t(null), f(TaskDateRange.ANY)))
    }

    @Test
    fun `Te laat is never hidden by the period`() {
        assertTrue(passes(t("2026-11-20"), f(TaskDateRange.THIS_WEEK)))
        assertTrue(passes(t("2026-12-02"), f(TaskDateRange.NEXT_WEEK)))
        assertTrue(passes(t("2026-12-02"), f(TaskDateRange.NONE)))
        assertFalse(passes(t("2026-11-20").copy(statusGroup = "complete"), f(TaskDateRange.THIS_WEEK)))
        assertFalse(passes(t("2026-12-03"), f(TaskDateRange.NEXT_WEEK)))
    }

    @Test
    fun `the week follows the week start of the settings`() {
        // Week from Sunday 29 November: Sunday 6 December is next week.
        assertFalse(TaskRange.passes(t("2026-12-06"), f(TaskDateRange.THIS_WEEK), today, 7, zone))
        assertTrue(TaskRange.passes(t("2026-11-29"), f(TaskDateRange.THIS_WEEK), today, 7, zone))
    }

    @Test
    fun `by planning, and between two chosen days`() {
        val plan = TaskDateFilter(TaskDateField.PLANNING, TaskDateRange.TODAY)
        assertTrue(passes(t(null, "2026-12-03T10:00:00+01:00"), plan))
        assertTrue(passes(t(null, "2026-12-03"), plan))
        assertFalse(passes(t("2026-12-03", null), plan))
        val custom = TaskDateFilter(range = TaskDateRange.CUSTOM, from = LocalDate.of(2026, 12, 10), to = LocalDate.of(2026, 12, 12))
        assertTrue(passes(t("2026-12-10"), custom))
        assertTrue(passes(t("2026-12-12"), custom))
        assertFalse(passes(t("2026-12-13"), custom))
        assertTrue(passes(t("2026-12-01"), TaskDateFilter(range = TaskDateRange.CUSTOM, to = LocalDate.of(2026, 12, 2))))
    }

    @Test
    fun `a late open task is never hidden by the date filter`() {
        val late = t("2026-12-01")
        listOf(TaskDateRange.TODAY, TaskDateRange.NEXT_WEEK, TaskDateRange.THIS_MONTH, TaskDateRange.NONE).forEach { assertTrue(it.id, passes(late, f(it))) }
        assertTrue(passes(late, TaskDateFilter(TaskDateField.PLANNING, TaskDateRange.NEXT_WEEK)))
        assertFalse(passes(late.copy(statusGroup = "complete"), f(TaskDateRange.NEXT_WEEK)))
        assertTrue(TaskRange.isLate(late, today, zone))
        assertFalse(TaskRange.isLate(t("2026-12-03"), today, zone))
    }

    @Test
    fun `the filter lists the periods from long ago to far ahead, as Windows`() {
        assertEquals(
            listOf("overdue", "lastMonth", "lastWeek", "today", "thisWeek", "thisMonth", "nextWeek", "none", "custom", "any"),
            TaskDateRange.shownOrder.map { it.id },
        )
        assertEquals(
            listOf(TimePeriod.Kind.LAST_MONTH, TimePeriod.Kind.LAST_WEEK, TimePeriod.Kind.DAY, TimePeriod.Kind.WEEK, TimePeriod.Kind.MONTH, TimePeriod.Kind.NEXT_WEEK, TimePeriod.Kind.CUSTOM, TimePeriod.Kind.ALL),
            TimePeriod.Kind.shownOrder,
        )
        assertEquals(
            listOf(TimePeriod.Kind.LAST_MONTH, TimePeriod.Kind.LAST_WEEK, TimePeriod.Kind.DAY, TimePeriod.Kind.WEEK, TimePeriod.Kind.MONTH, TimePeriod.Kind.NEXT_WEEK, TimePeriod.Kind.ALL),
            TimePeriods.STATS,
        )
    }
}
