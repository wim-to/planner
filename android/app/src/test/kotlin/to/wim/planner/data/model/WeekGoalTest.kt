package to.wim.planner.data.model

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** The same cases as `windows/src/lib/weekGoal.test.js`. */
class WeekGoalTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private fun at(day: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, day, h, m).atZone(zone).toInstant().toEpochMilli()
    private val time = TimeConfig(db = "x", title = "Naam", date = "Datum", status = "Status", running = "Loopt", done = "Klaar")
    private val settings = PlannerSettings(
        projects = listOf(
            Project(id = "web", name = "Website", color = "#111111", slotCal = "c1", time = time, weekGoal = 20.0),
            Project(id = "jv", name = "Jaarverslag", color = "#222222", slotCal = "c1", toggl = TogglConfig(1, "W", "workspace"), weekGoal = 10.0),
            Project(id = "adm", name = "Administratie", color = "#333333", slotCal = "c2", time = time),
        ),
    )
    private var n = 0
    private fun slot(title: String, cal: String, start: Long, end: Long, allDay: Boolean = false) =
        CalEvent(calendarId = cal, id = "e" + n++, title = title, description = Slots.HEADER, start = start, end = end, allDay = allDay)

    @Test
    fun aGoalIsHoursInQuartersOrNone() {
        assertEquals(20.0, WeekGoal.parse("20")!!, 0.0)
        assertEquals(7.5, WeekGoal.parse(" 7,5 ")!!, 0.0)
        assertEquals(7.25, WeekGoal.normalize(7.3)!!, 0.0)
        assertEquals(168.0, WeekGoal.normalize(500.0)!!, 0.0)
        assertNull(WeekGoal.parse(""))
        assertNull(WeekGoal.parse("abc"))
        assertNull(WeekGoal.normalize(0.0))
        assertNull(WeekGoal.normalize(-3.0))
        assertNull(WeekGoal.normalize(Double.NaN))
        assertEquals("20", WeekGoal.text(20.0))
        assertEquals("7.5", WeekGoal.text(7.5))
        assertEquals("", WeekGoal.text(null))
    }

    @Test
    fun goalsShowForWholeWeeksOnly() {
        assertTrue(WeekGoal.inPeriod(TimePeriod(TimePeriod.Kind.WEEK)))
        assertTrue(WeekGoal.inPeriod(TimePeriod(TimePeriod.Kind.LAST_WEEK)))
        assertTrue(WeekGoal.inPeriod(TimePeriod(TimePeriod.Kind.NEXT_WEEK)))
        assertFalse(WeekGoal.inPeriod(TimePeriod(TimePeriod.Kind.MONTH)))
        assertFalse(WeekGoal.inPeriod(TimePeriod(TimePeriod.Kind.ALL)))
        assertFalse(WeekGoal.inPeriod(TimePeriod(TimePeriod.Kind.DAY)))
    }

    @Test
    fun aSlotBelongsToTheProjectNamedAsItInItsCalendar() {
        assertEquals("web", WeekGoal.slotProjectId(slot("Website", "c1", at(15, 9), at(15, 10)), settings))
        assertEquals("jv", WeekGoal.slotProjectId(slot("jaarverslag ", "c1", at(15, 9), at(15, 10)), settings))
        // Another title in a calendar two projects share: no telling whose it is.
        assertNull(WeekGoal.slotProjectId(slot("Iets anders", "c1", at(15, 9), at(15, 10)), settings))
        // In a calendar of one project it is that project's.
        assertEquals("adm", WeekGoal.slotProjectId(slot("Iets anders", "c2", at(15, 9), at(15, 10)), settings))
        assertNull(WeekGoal.slotProjectId(slot("Website", "other", at(15, 9), at(15, 10)), settings))
        assertNull(WeekGoal.slotProjectId(slot("Website", "c1", at(15, 0), at(16, 0), allDay = true), settings))
    }

    @Test
    fun onlyThePartOfASlotInsideTheStretchCounts() {
        val events = listOf(
            slot("Website", "c1", at(15, 9), at(15, 11, 30)),
            slot("Website", "c1", at(14, 9), at(14, 11)),
            slot("Jaarverslag", "c1", at(20, 22), at(21, 2)),
        )
        val m = WeekGoal.plannedSlotMinutes(events + events[0], settings, at(15, 9, 24), at(21, 0))
        assertEquals(mapOf("web" to 126L, "jv" to 120L), m)
    }

    @Test
    fun aRowSaysWhatIsLeftToDoAndToPlan() {
        val open = WeekGoal.row(1200, 390, 306)
        assertEquals(listOf(810L, 306L, 504L), listOf(open.left, open.planned, open.toPlan))
        assertEquals(GoalRow.State.OPEN, open.state)
        assertEquals(0.325f, open.barDone, 0.0001f)
        assertEquals(0.255f, open.barPlanned, 0.0001f)
        // More planned than is left: everything is planned, never below zero.
        val planned = WeekGoal.row(600, 240, 420)
        assertEquals(listOf(360L, 360L, 0L), listOf(planned.left, planned.planned, planned.toPlan))
        assertEquals(GoalRow.State.PLANNED, planned.state)
        val done = WeekGoal.row(600, 630, 60)
        assertEquals(GoalRow.State.DONE, done.state)
        assertEquals(30L, done.extra)
        assertEquals(1f, done.barDone, 0f)
        assertEquals(0f, done.barPlanned, 0f)
        // Slots not known: only what is left to do.
        val unknown = WeekGoal.row(600, 240, null)
        assertNull(unknown.toPlan)
        assertEquals(GoalRow.State.OPEN, unknown.state)
    }

    @Test
    fun theWeeksGoalsCountTrackedTimeAndSlotsFromNowOn() {
        val events = listOf(
            slot("Website", "c1", at(15, 9), at(15, 11, 30)),
            slot("Website", "c1", at(16, 13), at(16, 16)),
            slot("Jaarverslag", "c1", at(16, 9), at(16, 12)),
        )
        val minutes = mapOf("web" to 390L, "jv" to 240L, "adm" to 90L)
        val week = TimePeriod(TimePeriod.Kind.WEEK)
        val g = WeekGoal.week(settings, minutes, events, week, at(14, 0), at(21, 0), at(15, 9, 24), at(1, 0), at(31, 0))
        assertEquals(listOf("web", "jv"), g.rows.keys.toList())
        assertEquals(1200L - 390 - 306, g.rows["web"]!!.toPlan)
        assertEquals(600L - 240 - 180, g.rows["jv"]!!.toPlan)
        assertEquals(GoalTotal(810 + 360, 504 + 180, false), g.total)
        // Not a week: no goals. No project with a goal: none either.
        assertEquals(WeekGoals(), WeekGoal.week(settings, minutes, events, TimePeriod(TimePeriod.Kind.MONTH), at(14, 0), at(21, 0), at(15, 9, 24), at(1, 0), at(31, 0)))
        assertEquals(WeekGoals(), WeekGoal.week(settings.copy(projects = listOf(settings.projects[2])), minutes, events, week, at(14, 0), at(21, 0), at(15, 9, 24), at(1, 0), at(31, 0)))
        // The calendar has not loaded the whole week: nothing is said about planning.
        val part = WeekGoal.week(settings, minutes, events, week, at(14, 0), at(21, 0), at(15, 9, 24), at(1, 0), at(18, 0))
        assertNull(part.rows["web"]!!.toPlan)
        assertNull(part.total!!.toPlan)
        assertEquals(1170L, part.total!!.left)
        // A week that is over has no slots left: what was not done stays to do.
        val last = WeekGoal.week(settings, minutes, events, TimePeriod(TimePeriod.Kind.LAST_WEEK), at(14, 0), at(21, 0), at(23, 10), 0, 0)
        assertEquals(listOf<Any?>(810L, 810L, true), last.rows["web"]!!.let { listOf(it.left, it.toPlan, it.past) })
        // Next week counts whole.
        val next = WeekGoal.week(settings, emptyMap(), events, TimePeriod(TimePeriod.Kind.NEXT_WEEK), at(14, 0), at(21, 0), at(8, 10), at(1, 0), at(31, 0))
        assertEquals(1200L - 150 - 180, next.rows["web"]!!.toPlan)
    }

    @Test
    fun aGoalOnlyCountsForAProjectThatTracksTime() {
        val s = PlannerSettings(projects = listOf(Project(id = "x", name = "X", color = "#111111", slotCal = "c1", weekGoal = 5.0)))
        assertEquals(WeekGoals(), WeekGoal.week(s, emptyMap(), emptyList(), TimePeriod(), at(14, 0), at(21, 0), at(15, 10), at(1, 0), at(31, 0)))
    }

    @Test
    fun aDraggedSlotIsAsLongAsUsualOrAsWhatIsLeftToPlan() {
        assertEquals(120, WeekGoal.dragSlotMinutes(null))
        assertEquals(120, WeekGoal.dragSlotMinutes(WeekGoal.row(1200, 390, 540)))
        assertEquals(60, WeekGoal.dragSlotMinutes(WeekGoal.row(600, 500, 50)))
        assertEquals(15, WeekGoal.dragSlotMinutes(WeekGoal.row(600, 590, 0)))
        assertEquals(120, WeekGoal.dragSlotMinutes(WeekGoal.row(600, 240, 420)))
        assertEquals(120, WeekGoal.dragSlotMinutes(WeekGoal.row(600, 240, null)))
    }

    @Test
    fun theGoalIsStoredOnTheProjectAndOnlyOnceSet() {
        val doc = jsonOf("projects" to listOf(mapOf("id" to "a", "name" to "A", "color" to "#111111", "weekGoal" to 7.5), mapOf("id" to "b", "name" to "B", "color" to "#222222")))
        val s = SettingsCodec.decode(doc)
        assertEquals(7.5, s.projects[0].weekGoal!!, 0.0)
        assertNull(s.projects[1].weekGoal)
        val out = SettingsCodec.encode(s)["projects"]!!.jsonArray
        assertEquals(JsonPrimitive(7.5), out[0].jsonObject["weekGoal"])
        // A project that never had a goal keeps a document without the key.
        assertFalse("weekGoal" in out[1].jsonObject)
        // Cleared: written as null, so every device sees it is gone.
        val cleared = SettingsCodec.encode(s.copy(projects = listOf(s.projects[0].copy(weekGoal = null))))["projects"]!!.jsonArray
        assertEquals(JsonNull, cleared[0].jsonObject["weekGoal"])
        // Set on a project without the key.
        val set = SettingsCodec.encode(s.copy(projects = listOf(s.projects[1].copy(weekGoal = 12.0))))["projects"]!!.jsonArray
        assertEquals(JsonPrimitive(12.0), set[0].jsonObject["weekGoal"])
    }

    @Test
    fun `the slot form shows what is left to plan once the slot is saved`() {
        val web = settings.projects[0]
        val other = slot("Website", "c1", at(17, 9), at(17, 11))
        fun after(p: Project?, start: Long, end: Long, events: List<CalEvent> = listOf(other), loadedFrom: Long = at(7, 0)) =
            WeekGoal.afterSlot(p, settings, 390, events, start, end, at(14, 0), at(21, 0), at(15, 9), loadedFrom, at(28, 0))
        // 20 h goal, 6 h 30 tracked, 2 h planned elsewhere, this slot 3 h: 8 h 30 left to plan.
        assertEquals(510L, after(web, at(16, 9), at(16, 12))?.toPlan)
        // Of a slot that is going on only what is still to come counts.
        assertEquals(750L, after(web, at(15, 8), at(15, 10), emptyList())?.toPlan)
        // No goal, a slot that is over, another week, a week that is not loaded: no line.
        assertNull(after(settings.projects[2], at(16, 9), at(16, 12)))
        assertNull(after(web, at(14, 9), at(14, 12)))
        assertNull(after(web, at(22, 9), at(22, 12)))
        assertNull(after(web, at(16, 9), at(16, 12), loadedFrom = at(15, 0)))
    }

    @Test
    fun `the slot form's bar splits the goal in tracked, planned, this slot and the rest`() {
        // 20 h goal, 6 h 30 tracked, 2 h planned elsewhere, this slot 3 h: 8 h 30 still to go.
        assertEquals(SlotGoal(1200, 390, 120, 180, 510, 0), WeekGoal.slotParts(1200, 390, 120, 180))
        // The slot fills the goal past its end: only what fits shows, the rest is extra.
        assertEquals(SlotGoal(600, 300, 200, 100, 0, 60), WeekGoal.slotParts(600, 300, 200, 160))
        // Tracked over the goal already: the whole bar is tracked, all else counts as extra.
        assertEquals(SlotGoal(600, 600, 0, 0, 0, 220), WeekGoal.slotParts(600, 700, 60, 60))
        // Exactly reached with this slot.
        assertEquals(SlotGoal(600, 300, 120, 180, 0, 0), WeekGoal.slotParts(600, 300, 120, 180))
        // Negative input counts as none.
        assertEquals(SlotGoal(600, 0, 0, 60, 540, 0), WeekGoal.slotParts(600, -5, -1, 60))
    }

    @Test
    fun `the slot bar comes from the same week as what is left to plan`() {
        val web = settings.projects[0]
        val other = slot("Website", "c1", at(17, 9), at(17, 11))
        fun bar(p: Project?, start: Long, end: Long, loadedFrom: Long = at(7, 0)) =
            WeekGoal.slotBar(p, settings, 390, listOf(other), start, end, at(14, 0), at(21, 0), at(15, 9), loadedFrom, at(28, 0))
        assertEquals(SlotGoal(1200, 390, 120, 180, 510, 0), bar(web, at(16, 9), at(16, 12)))
        assertEquals(510L, WeekGoal.afterSlot(web, settings, 390, listOf(other), at(16, 9), at(16, 12), at(14, 0), at(21, 0), at(15, 9), at(7, 0), at(28, 0))?.toPlan)
        assertNull(bar(settings.projects[2], at(16, 9), at(16, 12)))
        assertNull(bar(web, at(14, 9), at(14, 12)))
        assertNull(bar(web, at(16, 9), at(16, 12), loadedFrom = at(15, 0)))
    }

    @Test
    fun drawerChipShowsOnlyWhatIsStillToPlan() {
        fun row(toPlan: Long?, past: Boolean = false) = GoalRow(600, 120, 480, 0, toPlan, GoalRow.State.OPEN, 0, 0.2f, 0f, past)
        assertEquals(360L, WeekGoal.chipToPlan(row(360)))
        assertNull(WeekGoal.chipToPlan(null))
        assertNull(WeekGoal.chipToPlan(row(0)))
        assertNull(WeekGoal.chipToPlan(row(null)))
        assertNull(WeekGoal.chipToPlan(row(360, past = true)))
    }
}
