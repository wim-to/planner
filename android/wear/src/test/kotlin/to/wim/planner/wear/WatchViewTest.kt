package to.wim.planner.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import to.wim.planner.watch.WatchDay
import to.wim.planner.watch.WatchGroup
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchTask

class WatchViewTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-12-07")
    private fun at(hm: String, d: LocalDate = day): Long {
        val (h, m) = hm.split(":").map { it.toInt() }
        return d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    }
    private fun item(key: String, from: String, to: String, allDay: Boolean = false, slot: Boolean = false, taskId: String? = null, taskIds: List<String> = emptyList()) =
        WatchItem(key, key, at(from), at(to), allDay = allDay, slot = slot, taskId = taskId, taskIds = taskIds)

    @Test
    fun `time so far as hours and minutes`() {
        assertEquals("0:00", WatchView.hm(-5_000))
        assertEquals("0:05", WatchView.hm(5 * 60_000 + 59_000))
        assertEquals("1:23", WatchView.hm(83 * 60_000L))
        assertEquals("12:00", WatchView.hm(12 * 3_600_000L))
    }

    @Test
    fun `the ring fills up to the planned time and needs a plan`() {
        assertNull(WatchView.progress(0, null, 1_000))
        assertNull(WatchView.progress(0, 0, 1_000))
        assertEquals(0.5f, WatchView.progress(0, 2_000, 1_000)!!, 0.001f)
        assertEquals(1f, WatchView.progress(0, 2_000, 5_000)!!, 0.001f)
    }

    @Test
    fun `next is the appointment going on or coming, never all-day, slots or planned tasks`() {
        val snap = WatchSnapshot(
            days = listOf(
                WatchDay(day.toString(), listOf(
                    item("dag", "00:00", "00:00", allDay = true),
                    item("voorbij", "08:00", "09:00"),
                    item("slot", "09:30", "12:00", slot = true),
                    item("taak", "09:45", "10:15", taskId = "t"),
                    item("overleg", "09:50", "10:30"),
                    item("klant", "11:00", "12:00"),
                )),
            ),
        )
        val next = WatchView.next(snap, at("10:00"))!!
        assertEquals("overleg", next.key)
        assertTrue(WatchView.ongoing(next, at("10:00")))
        assertEquals("klant", WatchView.next(snap, at("10:30"))!!.key)
        assertFalse(WatchView.ongoing(WatchView.next(snap, at("10:30"))!!, at("10:30")))
        assertNull(WatchView.next(snap, at("12:00")))
    }

    @Test
    fun `today's tasks are late, due today and planned today, each once`() {
        val tasks = listOf("laat", "vandaag", "gepland", "inslot", "morgen").map { WatchTask(it, it) }
        val snap = WatchSnapshot(
            days = listOf(
                WatchDay(day.toString(), listOf(item("gepland", "09:00", "10:00", taskId = "gepland"), item("slot", "13:00", "15:00", slot = true, taskIds = listOf("inslot", "laat")))),
                WatchDay(day.plusDays(1).toString(), listOf(item("morgen", "09:00", "10:00", taskId = "morgen"))),
            ),
            tasks = tasks,
            groups = listOf(WatchGroup("Late", listOf("laat")), WatchGroup("Today", listOf("vandaag")), WatchGroup("Tomorrow", listOf("morgen"))),
        )
        assertEquals(listOf("laat", "vandaag", "gepland", "inslot"), WatchView.todayTasks(snap, zone, at("08:00")).map { it.id })
    }

    @Test
    fun `colours are read from #rrggbb only`() {
        assertEquals(0xFF039BE5.toInt(), WatchView.color("#039BE5"))
        assertNull(WatchView.color(null))
        assertNull(WatchView.color("#FFF"))
        assertNull(WatchView.color("blue"))
    }
}
