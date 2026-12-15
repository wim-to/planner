package to.wim.planner.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import to.wim.planner.watch.WatchAction
import to.wim.planner.watch.WatchCalendar
import to.wim.planner.watch.WatchCodec
import to.wim.planner.watch.WatchTarget

class NewItemTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-12-09")
    private fun at(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `a new appointment starts at the next whole hour, tomorrow after 23h`() {
        assertEquals(day to LocalTime.of(9, 0), NewItem.defaultStart(at(day, 8, 17), zone))
        assertEquals(day to LocalTime.of(9, 0), NewItem.defaultStart(at(day, 8, 0), zone))
        assertEquals(day.plusDays(1) to LocalTime.MIDNIGHT, NewItem.defaultStart(at(day, 23, 40), zone))
    }

    @Test
    fun `the calendar and task list chosen last stay chosen while the phone still offers them`() {
        val cals = listOf(WatchCalendar("main", "Wim"), WatchCalendar("work", "Werk"))
        assertEquals("work", NewItem.calendar(cals, "work")?.id)
        assertEquals("main", NewItem.calendar(cals, "gone")?.id)
        assertEquals("main", NewItem.calendar(cals, null)?.id)
        assertNull(NewItem.calendar(emptyList(), "work"))
        val targets = listOf(WatchTarget("p", "notion:a", "Klant"), WatchTarget("q", "gtasks:b", "Privé"))
        assertEquals("q/gtasks:b", NewItem.target(targets, "q/gtasks:b")?.key)
        assertEquals("p/notion:a", NewItem.target(targets, null)?.key)
    }

    @Test
    fun `an appointment goes to the phone with its times, a whole day as its date`() {
        val timed = NewItem.event("1", "  Tandarts ", "main", day, LocalTime.of(14, 0), 45, zone)
        assertEquals(WatchAction.NEW_EVENT, timed.type)
        assertEquals("Tandarts", timed.title)
        assertEquals(at(day, 14, 0), timed.start)
        assertEquals(at(day, 14, 45), timed.end)
        assertNull(timed.date)
        val allDay = NewItem.event("2", "Verlof", "main", day, LocalTime.of(14, 0), NewItem.ALL_DAY, zone)
        assertEquals("2026-12-09", allDay.date)
        assertNull(allDay.start)
        // What the phone reads back is what was sent.
        assertEquals(timed, WatchCodec.action(WatchCodec.encode(timed)))
    }

    @Test
    fun `an appointment with a project is a block, sent with that project`() {
        val block = NewItem.event("3", "Website", "main", day, LocalTime.of(9, 0), 120, zone, project = "web")
        assertEquals("web", block.project)
        assertEquals(block, WatchCodec.action(WatchCodec.encode(block)))
        assertNull(NewItem.event("4", "Tandarts", "main", day, LocalTime.of(9, 0), 60, zone).project)
        // A timed one goes to the project's calendar (no calendar asked); a whole day keeps its calendar.
        assertEquals(true, NewItem.isBlock("web", 120))
        assertEquals(false, NewItem.isBlock("web", NewItem.ALL_DAY))
        assertEquals(false, NewItem.isBlock(null, 120))
        assertEquals("web", NewItem.event("5", "Verlof", "main", day, LocalTime.of(9, 0), NewItem.ALL_DAY, zone, project = "web").project)
    }

    @Test
    fun `a task goes to its project's list, with or without a day`() {
        val t = WatchTarget("p", "notion:a", "Klant")
        val a = NewItem.task("1", "Offerte ", t, day)
        assertEquals(listOf("p", "notion:a", "2026-12-09", "Offerte"), listOf(a.project, a.source, a.date, a.title))
        assertNull(NewItem.task("2", "Bellen", t, null).date)
    }

    @Test
    fun `the day list holds today and the next two weeks`() {
        val days = NewItem.days(day)
        assertEquals(14, days.size)
        assertEquals(day, days.first())
        assertEquals(day.plusDays(13), days.last())
    }
}
