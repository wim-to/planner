package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class NotifySourcesTest {
    private val notion = NotionSource(db = "db", title = "Taken")
    private val clickUp = ClickUpSource(level = "list", id = "b", title = "Sprint")

    @Test
    fun `a source is on until switched off and the key goes again when on`() {
        assertTrue(NotifySources.on(notion))
        val off = NotifySources.with(notion, false)
        assertFalse(NotifySources.on(off))
        assertFalse("notify" in NotifySources.with(off, true).raw)
        val project = Project("p", "P", "#039BE5", sources = listOf(off))
        val back = SettingsCodec.decode(SettingsCodec.encode(PlannerSettings(projects = listOf(project))))
        assertFalse(NotifySources.on(back.projects.single().sources.single()))
    }

    @Test
    fun `a task notifies only when its project and its source are on`() {
        val s = PlannerSettings(projects = listOf(Project("p1", "Werk", "#111111", sources = listOf(notion, NotifySources.with(clickUp, false))), Project("p2", "Thuis", "#222222", notify = false)))
        assertTrue(NotifySources.taskOn(s, "p1", "notion:db"))
        assertFalse(NotifySources.taskOn(s, "p1", clickUp.key))
        assertFalse(NotifySources.taskOn(s, "p2", null))
        assertTrue(NotifySources.taskOn(s, "unknown", null))
    }

    @Test
    fun `a switched-off source gives no task reminders`() {
        val zone = ZoneId.of("Europe/Brussels")
        val day = LocalDate.parse("2026-11-28")
        val task = Task(id = "t1", kind = SourceKind.NOTION, url = "https://www.notion.so/t1", projectId = "p1", sourceKey = "notion:db", title = "Taak", statusGroup = "to_do", planProp = "Plan", ps = "2026-11-28T14:00:00+01:00")
        fun build(src: TaskSource) = Reminders.build(ScheduleInput(emptyList(), emptyList(), listOf(task), emptyList()), PlannerSettings(projects = listOf(Project("p1", "Werk", "#111111", sources = listOf(src)))), Dates.at(day, 8 * 60, zone), zone)
        assertTrue(build(notion).any { it.kind == ReminderKind.PLANNING })
        assertTrue(build(NotifySources.with(notion, false)).isEmpty())
    }

    @Test
    fun `Meldingen lists the calendars, projects, sources and categories that are off`() {
        val s = PlannerSettings(
            cal = mapOf("c2" to CalendarPref(notify = false)),
            projects = listOf(Project("p1", "Werk", "#111111", sources = listOf(notion, NotifySources.with(clickUp, false))), Project("p2", "Thuis", "#222222", notify = false)),
            notify = NotifySettings(routinesMuted = listOf("Medicatie", "Weg")),
        )
        val off = NotifySources.offList(s, listOf(CalendarInfo("c1", "Werk"), CalendarInfo("c2", "Gezin")), listOf("Medicatie" to "p1", "Sport" to "p1"))
        assertEquals(
            listOf(NotifySources.Kind.CALENDAR to "Gezin", NotifySources.Kind.PROJECT to "Thuis", NotifySources.Kind.SOURCE to "Sprint", NotifySources.Kind.CATEGORY to "Medicatie"),
            off.map { it.kind to it.name },
        )
        assertTrue(NotifySources.offList(PlannerSettings(), listOf(CalendarInfo("c1", "Werk")), emptyList()).isEmpty())
    }
}
