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
        assertEquals("web", WeekGoal.blockProjectId(slot("Website", "c1", at(15, 9), at(15, 10)), settings))
        assertEquals("jv", WeekGoal.blockProjectId(slot("jaarverslag ", "c1", at(15, 9), at(15, 10)), settings))
        // Another title in a calendar two projects share: no telling whose it is.
        assertNull(WeekGoal.blockProjectId(slot("Iets anders", "c1", at(15, 9), at(15, 10)), settings))
        // In a calendar of one project it is that project's.
        assertEquals("adm", WeekGoal.blockProjectId(slot("Iets anders", "c2", at(15, 9), at(15, 10)), settings))
        assertNull(WeekGoal.blockProjectId(slot("Website", "other", at(15, 9), at(15, 10)), settings))
        assertNull(WeekGoal.blockProjectId(slot("Website", "c1", at(15, 0), at(16, 0), allDay = true), settings))
    }

    @Test
    fun everyTimedEventWithAProjectIsABlock() {
        fun ev(project: String?, guests: Boolean = false, allDay: Boolean = false, routine: String? = null, type: String = "default", declined: Boolean = false) = CalEvent(
            calendarId = "work", id = "x" + n++, title = "Overleg", start = at(15, 9), end = at(15, 10), allDay = allDay, projectId = project,
            routineId = routine, eventType = type,
            attendees = if (guests) listOf(Attendee("me@x", self = true, response = if (declined) "declined" else "accepted"), Attendee("ann@x")) else emptyList(),
        )
        // An ordinary event and a meeting with guests count for their project.
        assertEquals("web", WeekGoal.blockProjectId(ev("web"), settings))
        assertEquals("jv", WeekGoal.blockProjectId(ev("jv", guests = true), settings))
        // No project, an unknown one, a whole day, a routine moment, a status event, a declined invitation: none.
        assertNull(WeekGoal.blockProjectId(ev(null), settings))
        assertNull(WeekGoal.blockProjectId(ev("gone"), settings))
        assertNull(WeekGoal.blockProjectId(ev("web", allDay = true), settings))
        assertNull(WeekGoal.blockProjectId(ev("web", routine = "r1"), settings))
        assertNull(WeekGoal.blockProjectId(ev("web", type = StatusEvents.FOCUS), settings))
        assertNull(WeekGoal.blockProjectId(ev("web", guests = true, declined = true), settings))
    }

    @Test
    fun onlyThePartOfABlockInsideTheStretchCounts() {
        val meeting = CalEvent(calendarId = "work", id = "m", title = "Overleg", start = at(16, 9), end = at(16, 10), projectId = "web", attendees = listOf(Attendee("ann@x")))
        val events = listOf(
            slot("Website", "c1", at(15, 9), at(15, 11, 30)),
            slot("Website", "c1", at(14, 9), at(14, 11)),
            slot("Jaarverslag", "c1", at(20, 22), at(21, 2)),
            meeting,
        )
        val m = WeekGoal.plannedBlockMinutes(events + events[0], settings, at(15, 9, 24), at(21, 0))
        assertEquals(mapOf("web" to 126L + 60, "jv" to 120L), m)
        // The event being edited is left out.
        assertEquals(mapOf("web" to 126L, "jv" to 120L), WeekGoal.plannedBlockMinutes(events, settings, at(15, 9, 24), at(21, 0), skip = meeting.key))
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
    fun `the appointment form shows what is left to plan once the block is saved`() {
        val web = settings.projects[0]
        val other = slot("Website", "c1", at(17, 9), at(17, 11))
        fun after(p: Project?, start: Long, end: Long, events: List<CalEvent> = listOf(other), loadedFrom: Long = at(7, 0), skip: String? = null) =
            WeekGoal.afterBlock(p, settings, 390, events, start, end, at(14, 0), at(21, 0), at(15, 9), loadedFrom, at(28, 0), skip)
        // An existing block being edited counts once, as itself: 20 h - 6 h 30 - 2 h (new times).
        assertEquals(690L, after(web, at(17, 9), at(17, 11), skip = other.key)?.toPlan)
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
}
