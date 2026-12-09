package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DayLabelsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-12-24")
    private val from = Dates.startOfDay(day, zone)
    private val to = Dates.startOfDay(day.plusDays(1), zone)
    private val holidays = "nl.be#holiday@group.v.calendar.google.com"
    private val birthdays = "me@example.com#birthdays"
    private val settings = PlannerSettings()

    private fun allDay(cal: String, title: String, type: String = "default") =
        CalEvent(cal, title, title, start = from, end = to, allDay = true, eventType = type)

    @Test
    fun `holiday and birthday calendars are compact by default, others only when switched on`() {
        assertTrue(DayLabels.compactOn(settings, holidays))
        assertTrue(DayLabels.compactOn(settings, birthdays))
        assertFalse(DayLabels.compactOn(settings, "school-holidays-ics"))
        val on = PlannerSettings(cal = mapOf("school-holidays-ics" to CalendarPref(compact = true), holidays to CalendarPref(compact = false)))
        assertTrue(DayLabels.compactOn(on, "school-holidays-ics"))
        assertFalse(DayLabels.compactOn(on, holidays))
    }

    @Test
    fun `kinds - working location always, out of office only for a whole day, all-day events of compact calendars`() {
        assertEquals(DayLabels.Kind.HOLIDAY, DayLabels.kind(allDay(holidays, "Kerstavond"), from, to, settings))
        assertEquals(DayLabels.Kind.BIRTHDAY, DayLabels.kind(allDay(birthdays, "Jan (42)"), from, to, settings))
        assertNull(DayLabels.kind(allDay("work", "Teamdag"), from, to, settings))
        val loc = CalEvent("work", "l", "Thuis", start = from + 9 * Dates.HOUR, end = from + 17 * Dates.HOUR, eventType = StatusEvents.WORK_LOCATION)
        assertEquals(DayLabels.Kind.LOCATION, DayLabels.kind(loc, from, to, settings))
        val wholeAway = CalEvent("work", "a", "Vakantie", start = from - Dates.DAY, end = to + Dates.DAY, eventType = StatusEvents.AWAY)
        assertEquals(DayLabels.Kind.AWAY, DayLabels.kind(wholeAway, from, to, settings))
        val someHours = wholeAway.copy(start = from + 13 * Dates.HOUR, end = to)
        assertNull(DayLabels.kind(someHours, from, to, settings))
        // A timed event of a compact calendar stays a block.
        assertNull(DayLabels.kind(CalEvent(holidays, "t", "Dienst", start = from + Dates.HOUR, end = from + 2 * Dates.HOUR), from, to, settings))
    }

    @Test
    fun `groups - in line order, birthdays together, the same holiday once`() {
        val labels = listOf(
            DayLabels.Kind.BIRTHDAY to "Jan (42)",
            DayLabels.Kind.HOLIDAY to "Kerstavond",
            DayLabels.Kind.AWAY to "Vakantie",
            DayLabels.Kind.BIRTHDAY to "Lisa (35)",
            DayLabels.Kind.HOLIDAY to "kerstavond ",
            DayLabels.Kind.LOCATION to "Thuis",
        )
        val g = DayLabels.groups(labels, { it.first }, { it.second })
        assertEquals(listOf(DayLabels.Kind.HOLIDAY, DayLabels.Kind.LOCATION, DayLabels.Kind.AWAY, DayLabels.Kind.BIRTHDAY), g.map { it.kind })
        assertEquals(listOf("Jan (42)", "Lisa (35)"), g.last().items.map { it.second })
        // Two different holidays on one day share one flag (Wim, 2026-12-09).
        val two = DayLabels.groups(listOf(DayLabels.Kind.HOLIDAY to "Kerstvakantie", DayLabels.Kind.HOLIDAY to "Kerstmis"), { it.first }, { it.second })
        assertEquals(listOf(2), two.map { it.items.size })
        // Out of office shares one plane too; the same one from two calendars stays twice (each opens its own event)
        // and working locations stay apart.
        val more = DayLabels.groups(
            listOf(DayLabels.Kind.AWAY to "Verlof", DayLabels.Kind.AWAY to "Verlof", DayLabels.Kind.AWAY to "Reis", DayLabels.Kind.LOCATION to "Thuis", DayLabels.Kind.LOCATION to "Kantoor"),
            { it.first }, { it.second },
        )
        assertEquals(listOf(DayLabels.Kind.LOCATION to 1, DayLabels.Kind.LOCATION to 1, DayLabels.Kind.AWAY to 3), more.map { it.kind to it.items.size })
        // Where only icons show: birthday, holiday, out of office, working location.
        assertEquals(
            listOf(DayLabels.Kind.BIRTHDAY, DayLabels.Kind.HOLIDAY, DayLabels.Kind.AWAY, DayLabels.Kind.LOCATION),
            DayLabels.iconOrder(g).map { it.kind },
        )
    }

    @Test
    fun `widget icons - no working location, birthday then holiday then away, at most two and how many more`() {
        val g = DayLabels.groups(
            listOf(DayLabels.Kind.AWAY to "Verlof", DayLabels.Kind.AWAY to "Reis", DayLabels.Kind.HOLIDAY to "Kerstmis", DayLabels.Kind.LOCATION to "Thuis", DayLabels.Kind.BIRTHDAY to "Jan (42)"),
            { it.first }, { it.second },
        )
        val (shown, more) = DayLabels.widgetIcons(g)
        assertEquals(listOf(DayLabels.Kind.BIRTHDAY, DayLabels.Kind.HOLIDAY), shown.map { it.kind })
        assertEquals(1, more)
        val onlyPlace = DayLabels.groups(listOf(DayLabels.Kind.LOCATION to "Thuis"), { it.first }, { it.second })
        assertEquals(emptyList<DayLabels.Group<Pair<DayLabels.Kind, String>>>() to 0, DayLabels.widgetIcons(onlyPlace))
    }

    @Test
    fun `the choice is stored only where it differs from the default, and read back`() {
        assertNull(DayLabels.withCompact(CalendarPref(compact = false), holidays, true).compact)
        assertEquals(false, DayLabels.withCompact(CalendarPref(), holidays, false).compact)
        assertEquals(true, DayLabels.withCompact(CalendarPref(), "ics", true).compact)
        val raw = JsonObject(mapOf("cal" to JsonObject(mapOf("ics" to JsonObject(mapOf("on" to JsonPrimitive(true), "compact" to JsonPrimitive(true)))))))
        val s = SettingsCodec.decode(raw)
        assertEquals(true, s.cal["ics"]?.compact)
        val back = SettingsCodec.decode(SettingsCodec.encode(s.copy(cal = mapOf("ics" to CalendarPref()))))
        assertNull(back.cal["ics"]?.compact)
    }

    @Test
    fun `the agenda marks labels, keeps them out of next, and splits them off`() {
        val i = ScheduleInput(
            listOf(CalendarInfo("work", "Werk"), CalendarInfo(holidays, "Feestdagen")),
            listOf(allDay(holidays, "Kerstavond"), CalEvent("work", "m", "Overleg", start = from + 10 * Dates.HOUR, end = from + 11 * Dates.HOUR)),
            emptyList(), emptyList(),
        )
        val m = MembershipRules.compute(i.events, i.tasks, settings, emptyMap(), zone)
        val items = Agenda.day(day, i, m, settings, zone)
        assertEquals(listOf("Kerstavond"), Agenda.labelGroups(items).flatMap { g -> g.items.map { it.title } })
        assertEquals(listOf("work|m"), Agenda.unlabelled(items).map { it.key })
    }
}
