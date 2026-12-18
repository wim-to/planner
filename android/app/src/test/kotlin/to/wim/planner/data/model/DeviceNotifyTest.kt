package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Windows: lib/deviceNotify.test.js. */
class DeviceNotifyTest {
    private val notion = NotionSource(db = "a", title = "Taken")
    private val clickUp = ClickUpSource(level = "list", id = "b", title = "Sprint")
    private val settings = PlannerSettings(
        cal = mapOf("c1" to CalendarPref(), "c2" to CalendarPref(notify = false)),
        projects = listOf(Project("p1", "Werk", "#111111", sources = listOf(notion, NotifySources.with(clickUp, false))), Project("p2", "Thuis", "#222222", notify = false)),
        notify = NotifySettings(events = false, taskDeadline = false, routinesMuted = listOf("Medicatie"), longRunningHours = 0),
    )

    @Test
    fun `a phone without its own choice starts from the synced switches`() {
        val d = DeviceNotify.seed(settings)
        assertFalse(d.events)
        assertTrue(d.birthdays)
        assertTrue(d.taskPlanning)
        assertFalse(d.taskDeadline)
        assertFalse(d.longRunning)
        assertEquals(listOf("c2"), d.offCals)
        assertEquals(listOf("p2"), d.offProjects)
        assertEquals(listOf("clickup:list:b"), d.offSources)
        assertEquals(listOf("Medicatie"), d.offCats)
        assertEquals(d, DeviceNotify.of(null, settings))
        // Once saved, its own choice, whatever the synced document says.
        assertTrue(DeviceNotify.of("""{"events":true}""", settings).events)
        assertEquals(emptyList<String>(), DeviceNotify.of("""{"events":true}""", settings).offCals)
    }

    @Test
    fun `the saved JSON reads back, the same shape as the PC's`() {
        val d = DeviceNotify(routines = false, offCals = listOf("a", "b"), offCats = listOf(""))
        assertEquals(d, DeviceNotify.decode(d.encode()))
        assertEquals(listOf("a"), DeviceNotify.decode("""{"offCals":["a","a",3,null]}""")!!.offCals)
        assertNull(DeviceNotify.decode("not json"))
        assertNull(DeviceNotify.decode(null))
    }

    @Test
    fun `effective - the synced times with this phone's switches`() {
        val n = NotifySettings(lead = 30, longRunningHours = 4)
        val on = DeviceNotify().effective(n)
        assertEquals(30, on.lead)
        assertEquals(4, on.longRunningHours)
        val off = DeviceNotify(events = false, tasks = false, longRunning = false, offCats = listOf("Medicatie")).effective(n)
        assertFalse(off.events)
        assertFalse(off.birthdays)
        assertFalse(off.taskPlanning)
        assertFalse(off.taskDeadline)
        assertEquals(0, off.longRunningHours)
        assertEquals(listOf("Medicatie"), off.routinesMuted)
        // The old "Uit" (0 hours) synced: switched on here, the default 8 hours.
        assertEquals(8, DeviceNotify().effective(NotifySettings(longRunningHours = 0)).longRunningHours)
    }

    @Test
    fun `list switches and applyTo set what the reminders read`() {
        var d = DeviceNotify()
        d = d.with(DeviceNotify.Kind.CAL, "c1", false).with(DeviceNotify.Kind.CAL, "c1", false)
        assertEquals(listOf("c1"), d.offCals)
        assertFalse(d.on(DeviceNotify.Kind.CAL, "c1"))
        d = d.with(DeviceNotify.Kind.SOURCE, notion.key, false)
        val applied = d.applyTo(settings)
        assertFalse(applied.cal.getValue("c1").notify)
        assertTrue(applied.cal.getValue("c2").notify)
        assertTrue(applied.projects.all { it.notify })
        assertFalse(NotifySources.on(applied.projects[0].sources[0]))
        assertTrue(NotifySources.on(applied.projects[0].sources[1]))
        assertTrue(d.with(DeviceNotify.Kind.CAL, "c1", true).offCals.isEmpty())
    }
}
