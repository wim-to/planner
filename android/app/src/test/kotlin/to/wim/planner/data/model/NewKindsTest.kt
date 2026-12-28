package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewKindsTest {
    @Test
    fun `a whole day offers event, task and routine`() {
        assertEquals(listOf(NewKind.EVENT, NewKind.TASK, NewKind.ROUTINE), NewKinds.offered(canTime = true, allDay = true))
        assertEquals(listOf(NewKind.EVENT, NewKind.TASK, NewKind.ROUTINE), NewKinds.offered(canTime = false, allDay = true))
    }

    @Test
    fun `a new whole-day event starts free, a timed one busy`() {
        assertTrue(NewKinds.defaultFree(true))
        assertFalse(NewKinds.defaultFree(false))
    }

    @Test
    fun `plus makes it on today when shown, else on the day the view shows`() {
        val today = java.time.LocalDate.of(2026, 12, 9)
        val week = (0L until 7L).map { java.time.LocalDate.of(2026, 12, 7).plusDays(it) }
        assertEquals(today, NewKinds.plusDay(week, java.time.LocalDate.of(2026, 12, 7), today))
        val day = java.time.LocalDate.of(2026, 12, 23)
        assertEquals(day, NewKinds.plusDay(listOf(day), day, today))
        val later = week.map { it.plusWeeks(2) }
        assertEquals(later[3], NewKinds.plusDay(later, later[3], today))
        assertEquals(later[0], NewKinds.plusDay(later, today, today))
    }

    @Test
    fun `plus offers event, slot, task, with time tracking timer, and routine`() {
        // The lists' order: Taken, Tijd, Routines (Wim, 2026-12-15).
        assertEquals(listOf(NewKind.EVENT, NewKind.SLOT, NewKind.TASK, NewKind.ROUTINE, NewKind.TIMER), NewKinds.offered(canTime = true))
        assertEquals(listOf(NewKind.EVENT, NewKind.SLOT, NewKind.TASK, NewKind.ROUTINE), NewKinds.offered(canTime = false))
    }

    @Test
    fun `a widget target names the routine kind`() {
        assertEquals(NewKind.ROUTINE, NewKinds.ofTarget("routine"))
    }

    @Test
    fun `a widget's plus asks first, other targets open their form at once`() {
        assertEquals(null, NewKinds.ofTarget(NewKinds.CHOOSE))
        assertEquals(NewKind.EVENT, NewKinds.ofTarget("event"))
        assertEquals(NewKind.SLOT, NewKinds.ofTarget("slot"))
        assertEquals(NewKind.TASK, NewKinds.ofTarget("task"))
        assertEquals(NewKind.TIMER, NewKinds.ofTarget("timer"))
        assertEquals(null, NewKinds.ofTarget("other"))
    }

    @Test
    fun `a timer starts now unless a time was picked`() {
        assertTrue(NewKinds.timerStartsNow(null))
        assertFalse(NewKinds.timerStartsNow(0L))
        assertFalse(NewKinds.timerStartsNow(1_700_000_000_000L))
    }

    @Test
    fun `the new-timer form starts from a task only when its project tracks time`() {
        val task = Task("a".repeat(32), SourceKind.NOTION, "https://notion.so/x", "p1", "notion:db1", "Offerte")
        assertEquals(task, NewKinds.timerTask(task, listOf("p1", "p2")))
        assertEquals(null, NewKinds.timerTask(task, listOf("p2")))
        assertEquals(null, NewKinds.timerTask(null, listOf("p1")))
    }

    @Test
    fun `a new timer links only to the project's Notion tasks`() {
        val notion = Task("a".repeat(32), SourceKind.NOTION, "https://notion.so/x", "p1", "notion:db1", "Offerte")
        val other = Task("b".repeat(32), SourceKind.NOTION, "https://notion.so/y", "p2", "notion:db2", "Factuur")
        val clickup = Task("c1", SourceKind.CLICKUP, "https://app.clickup.com/t/c1", "p1", "clickup:l1", "Mail")
        val done = Task("d".repeat(32), SourceKind.NOTION, "https://notion.so/z", "p1", "notion:db1", "Archief", statusGroup = "complete")
        assertEquals(listOf(notion), NewKinds.timerLinkable(listOf(notion, other, clickup, done), "p1"))
        assertEquals(emptyList<Task>(), NewKinds.timerLinkable(listOf(notion), null))
    }

    @Test
    fun `the + row of a slot or event offers only open tasks that are not linked yet`() {
        val a = Task("a".repeat(32), SourceKind.NOTION, "https://notion.so/a", "p1", "notion:db1", "Offerte")
        val b = Task("b".repeat(32), SourceKind.NOTION, "https://notion.so/b", "p2", "notion:db2", "Factuur")
        val done = Task("c".repeat(32), SourceKind.NOTION, "https://notion.so/c", "p1", "notion:db1", "Archief", statusGroup = "complete")
        val linked = Task("d".repeat(32), SourceKind.NOTION, "https://notion.so/d", "p1", "notion:db1", "Mail")
        assertEquals(listOf(b, a), NewKinds.linkPickable(listOf(a, b, done, linked), setOf(linked.id), null))
        assertEquals(listOf(a), NewKinds.linkPickable(listOf(a, b, done, linked), setOf(linked.id), "p1"))
        // A source without a planning: its tasks never go into the calendar.
        assertEquals(listOf(b), NewKinds.linkPickable(listOf(a.copy(planWhere = TaskDates.NONE), b), emptySet(), null))
        // A slot's or event's picker lists its project's tasks; the other projects' are found by typing (Wim, 2026-12-20).
        val (own, more) = NewKinds.linkPickerLists(listOf(a, b, done, linked), setOf(linked.id), "p1")
        assertEquals(listOf(a) to listOf(b), own to more)
        assertEquals(listOf(a), NewKinds.pickerShown(own, more, ""))
        assertEquals(listOf(b), NewKinds.pickerShown(own, more, "fact"))
    }

    @Test
    fun `the + row of a slot or event lists its tasks by deadline, then planning`() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        val none = Task("a".repeat(32), SourceKind.NOTION, "https://notion.so/a", "p1", "notion:db1", "Alpha")
        val planned = Task("b".repeat(32), SourceKind.NOTION, "https://notion.so/b", "p1", "notion:db1", "Beta", ps = "2026-12-12")
        val due = Task("c".repeat(32), SourceKind.NOTION, "https://notion.so/c", "p1", "notion:db1", "Gamma", deadline = "2026-12-20")
        val dueSooner = Task("d".repeat(32), SourceKind.NOTION, "https://notion.so/d", "p1", "notion:db1", "Delta", deadline = "2026-12-15", ps = "2026-12-14")
        assertEquals(listOf(dueSooner, due, planned, none), NewKinds.linkPickable(listOf(none, planned, due, dueSooner), emptySet(), null, zone))
    }

    @Test
    fun `a picked time stands for one hour`() {
        assertEquals(1_000L to 1_000L + Dates.HOUR, NewKinds.pickedRange(1_000L))
        // A stretch marked in the calendar keeps its own end.
        assertEquals(1_000L to 9_000L, NewKinds.pickedRange(1_000L, 9_000L))
        // A project chip dropped on the calendar gets the same usual length.
        assertEquals(60, NewKinds.DEFAULT_MINUTES)
    }

    @Test
    fun `the new-task form shows the other simple properties, status first`() {
        val props = listOf(
            TimeFields.Prop("Naam", "title"),
            TimeFields.Prop("Prioriteit", "select", listOf("Hoog", "Laag")),
            TimeFields.Prop("Gepland", "date"),
            TimeFields.Prop("Deadline", "date"),
            TimeFields.Prop("Notitie", "rich_text"),
            TimeFields.Prop("Status", "status", listOf("Te doen")),
            TimeFields.Prop("Project", "relation", relationDb = "db-projecten"),
            TimeFields.Prop("Aangemaakt", "created_time"),
            TimeFields.Prop("Klaar", "checkbox"),
        )
        val defs = NewKinds.taskFieldDefs(props, setOf("Naam", "Gepland", "Deadline"))
        assertEquals(listOf("Status", "Prioriteit", "Notitie", "Project", "Klaar"), defs.map { it.name })
        // A relation field picks from the related database (its options are loaded by the repository).
        assertEquals("db-projecten", defs.first { it.name == "Project" }.relationDb)
        assertTrue(defs.first { it.name == "Project" }.options.isEmpty())
        assertEquals(listOf("Hoog" to "Hoog", "Laag" to "Laag"), defs[1].options)
        assertFalse(defs[0].required)
    }

    @Test
    fun `time can be tracked with a ready Notion time database or Toggl, when its account is connected`() {
        val time = TimeConfig(db = "t", title = "Naam", date = "Datum", status = "Status", running = "Bezig", done = "Klaar")
        val notion = Project("n", "N", "#000000", time = time)
        val toggl = Project("g", "G", "#000000", toggl = TogglConfig(1, "W", TogglConfig.WORKSPACE, acct = "1"))
        val none = Project("x", "X", "#000000")
        assertTrue(NewKinds.canTrackTime(listOf(notion), { true }, { false }))
        assertFalse(NewKinds.canTrackTime(listOf(notion), { false }, { true }))
        assertTrue(NewKinds.canTrackTime(listOf(toggl), { false }, { it == "1" }))
        assertFalse(NewKinds.canTrackTime(listOf(toggl, none), { true }, { false }))
        assertEquals(listOf("n", "g"), NewKinds.timerProjects(listOf(notion, none, toggl)).map { it.id })
        assertTrue(NewKinds.isToggl(toggl))
        assertFalse(NewKinds.isToggl(notion))
        assertFalse(NewKinds.isToggl(null))
    }

    @Test
    fun `a new task asks the dates its source uses and its service can write`() {
        val all = GtaskTimes.Access.ALL
        val day = GtaskTimes.Access.DAY
        val none = GtaskTimes.Access.NONE
        fun ask(plan: GtaskTimes.Access, due: GtaskTimes.Access) = NewKinds.NewTaskDates(plan, due)
        val notion = NotionSource("db", "Taken")
        val cu = ClickUpSource("list", "l1", "Lijst")
        val g = GoogleTasksSource("l", "Lijst")
        assertEquals(ask(all, none), NewKinds.newTaskDates(null))
        assertEquals(ask(all, all), NewKinds.newTaskDates(notion))
        assertEquals(ask(all, none), NewKinds.newTaskDates(notion, DateFields("Gepland", null)))
        assertEquals(ask(none, all), NewKinds.newTaskDates(notion.copy(planFrom = "none"), DateFields(null, "Deadline")))
        assertEquals(ask(all, all), NewKinds.newTaskDates(cu))
        assertEquals(ask(all, none), NewKinds.newTaskDates(cu.copy(dateIs = TaskSource.PLANNING)))
        // Google: a time and its own deadline only through Google Tasks times.
        assertEquals(ask(day, none), NewKinds.newTaskDates(g))
        assertEquals(ask(all, day), NewKinds.newTaskDates(g, times = true))
        assertEquals(ask(all, day), NewKinds.newTaskDates(g.copy(planFrom = "planner", dueFrom = "date")))
        assertEquals(ask(none, all), NewKinds.newTaskDates(g.copy(planFrom = "none", dueFrom = "date"), times = true))
    }

    @Test
    fun `a new task has no end where the service plans in its one date`() {
        assertTrue(NewKinds.newTaskStartOnly(GoogleTasksSource("l", "Lijst")))
        assertTrue(NewKinds.newTaskStartOnly(ClickUpSource("list", "l1", "Lijst", dateIs = TaskSource.PLANNING)))
        assertFalse(NewKinds.newTaskStartOnly(ClickUpSource("list", "l1", "Lijst", dateIs = TaskSource.DEADLINE)))
        assertTrue(NewKinds.newTaskStartOnly(ClickUpSource("list", "l1", "Lijst", planFrom = "start_date", dueFrom = "due_date")))
        assertFalse(NewKinds.newTaskStartOnly(null))
    }

    @Test
    fun `a deadline value is the day alone or that moment with the offset`() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        val day = java.time.LocalDate.parse("2026-12-05")
        assertEquals(null, NewKinds.deadlineValue(null, 14 * 60, zone))
        assertEquals("2026-12-05", NewKinds.deadlineValue(day, null, zone))
        assertEquals("2026-12-05T14:30:00+01:00", NewKinds.deadlineValue(day, 14 * 60 + 30, zone))
        assertEquals("2026-07-05T09:00:00+02:00", NewKinds.deadlineValue(java.time.LocalDate.parse("2026-07-05"), 9 * 60, zone))
    }

    @Test
    fun `the time of a deadline is read back, none for a day alone`() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        assertEquals(14 * 60 + 30, NewKinds.deadlineMinute("2026-12-05T14:30:00+01:00", zone))
        assertEquals(14 * 60 + 30, NewKinds.deadlineMinute("2026-12-05T13:30:00.000Z", zone))
        assertEquals(null, NewKinds.deadlineMinute("2026-12-05", zone))
        assertEquals(null, NewKinds.deadlineMinute(null, zone))
    }

    @Test
    fun `a picked deadline keeps the new day and its time together`() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        // Was 11 Dec 12:00; picked 15 Dec 09:30: both the day and the time change.
        val picked = PlanFields(java.time.LocalDate.of(2026, 12, 15), 9 * 60 + 30, null)
        val value = NewKinds.pickedDeadline(picked, withTime = true, zone = zone)
        assertEquals("2026-12-15", Dates.localDay(value, zone).toString())
        assertEquals(9 * 60 + 30, NewKinds.deadlineMinute(value, zone))
        // Without a time: just the day.
        assertEquals("2026-12-15", NewKinds.pickedDeadline(picked.copy(start = null), withTime = true, zone = zone))
        assertEquals("2026-12-15", NewKinds.pickedDeadline(picked, withTime = false, zone = zone))
        // Cleared: no deadline.
        assertEquals(null, NewKinds.pickedDeadline(PlanFields(null, null, null), withTime = true, zone = zone))
    }
}
