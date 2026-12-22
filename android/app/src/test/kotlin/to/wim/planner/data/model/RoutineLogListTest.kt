package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** The indexed routine log answers every rule the same as the plain list. */
class RoutineLogListTest {
    private val pills = Routine(id = "aa-bb", name = "Pillen", times = listOf("08:00", "20:00"))
    private val water = Routine(id = "cc-dd", name = "Water", repeat = "count", count = 3, period = "week")
    private val now = LocalDateTime.of(2026, 12, 14, 21, 0)

    private val logs = listOf(
        RoutineLog("1", "aabb", "2026-12-14", "08:00", "done"),
        RoutineLog("2", "aabb", "2026-12-13", "08:00", "done"),
        RoutineLog("3", "aabb", "2026-12-13", "20:00", "skipped"),
        RoutineLog("4", "ccdd", "2026-12-14", null, "done", count = 2),
        RoutineLog("5", "ccdd", "2026-12-16", "10:00", "planned"),
        RoutineLog("6", "aabb", "2026-12-15", "12:00", "planned"),
    )

    @Test fun `ids match with or without dashes`() {
        assertTrue(Routines.sameId("aa-bb", "aabb"))
        assertTrue(Routines.sameId("a-a-b-b-", "-aabb"))
        assertTrue(Routines.sameId(null, ""))
        assertFalse(Routines.sameId("aab", "aabb"))
        assertFalse(Routines.sameId("aabc", "aabb"))
    }

    @Test fun `the index gives the same answers as the plain list`() {
        val indexed = RoutineLogList.of(logs)
        assertEquals(logs, indexed)
        for (day in (10..20).map { LocalDate.of(2026, 12, it) }) {
            assertEquals(Routines.calendarMoments(listOf(pills, water), logs, day, now), Routines.calendarMoments(listOf(pills, water), indexed, day, now))
            for (r in listOf(pills, water)) {
                assertEquals(Routines.momentStates(r, day, logs, now), Routines.momentStates(r, day, indexed, now))
                assertEquals(Routines.countProgress(r, day, logs), Routines.countProgress(r, day, indexed))
            }
        }
        for (r in listOf(pills, water)) {
            assertEquals(Routines.tickState(r, logs, now), Routines.tickState(r, indexed, now))
            assertEquals(Routines.streak(r, logs, now), Routines.streak(r, indexed, now))
            assertEquals(Routines.rate(r, logs, now), Routines.rate(r, indexed, now))
            assertEquals(Routines.grid(r, logs, now), Routines.grid(r, indexed, now))
            assertEquals(Routines.plannedNow(r, logs, now), Routines.plannedNow(r, indexed, now))
            assertEquals(Routines.plannedAhead(r, logs, now.toLocalDate()), Routines.plannedAhead(r, indexed, now.toLocalDate()))
            assertEquals(Routines.logsOf(r, logs), Routines.logsOf(r, indexed))
        }
    }

    @Test fun `a merge of changed pages replaces, adds, drops gone and old rows`() {
        val changed = listOf(RoutineLog("2", "aabb", "2026-12-13", "08:00", "skipped"), RoutineLog("7", "ccdd", "2026-12-15", null, "done"))
        val merged = Routines.mergeLog(logs, changed, gone = setOf("3"), fromDay = "2026-12-14")
        assertEquals(listOf("5", "6", "7", "1", "4"), merged.map { it.id })
        assertTrue(Routines.mergeLog(logs, emptyList(), emptySet(), "2026-01-01") === logs)
    }

    @Test fun `the first log reaches back to the week before last month`() {
        assertEquals(LocalDate.of(2026, 10, 25), Routines.recentFrom(LocalDate.of(2026, 12, 14)))
        assertEquals(LocalDate.of(2025, 11, 24), Routines.recentFrom(LocalDate.of(2026, 1, 31)))
    }

    @Test fun `a page of the last days that a partial load didn't bring was taken back elsewhere`() {
        fun row(id: String, day: String, created: String? = null) = RoutineLog(id, "aabb", day, "08:00", "done", created = created)
        val shown = listOf(row("new", "2026-12-14", "2026-12-14T08:01:00.000Z"), row("gone", "2026-12-14", "2026-12-14T07:00:00.000Z"), row("there", "2026-12-13"), row("edge", "2026-12-06"), row("old", "2026-11-20"))
        assertEquals(setOf("gone"), Routines.takenBack(shown, listOf(row("there", "2026-12-13")), LocalDate.of(2026, 12, 14), "2026-12-14T08:00:00Z"))
    }

    @Test fun `the changed-since filter keeps the day filter`() {
        val f = Routines.logChangedFilter("2026-10-25", "2026-12-14T08:00:00Z", today = LocalDate.of(2026, 12, 14)) as kotlinx.serialization.json.JsonObject
        assertEquals(
            """{"and":[{"property":"Moment","date":{"on_or_after":"2026-10-25"}},{"or":[{"timestamp":"last_edited_time","last_edited_time":{"on_or_after":"2026-12-14T08:00:00Z"}},{"property":"Moment","date":{"on_or_after":"2026-12-06"}}]}]}""",
            f.toString(),
        )
    }
}
