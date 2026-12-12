package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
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
    fun `holiday and birthdays calendars are compact by default, any calendar by choice`() {
        assertTrue(DayLabels.compactOn(settings, holidays))
        assertTrue(DayLabels.compactOn(settings, birthdays))
        assertFalse(DayLabels.compactOn(settings, "school-holidays-ics"))
        val on = PlannerSettings(cal = mapOf("school-holidays-ics" to CalendarPref(compact = true), holidays to CalendarPref(compact = false)))
        assertTrue(DayLabels.compactOn(on, "school-holidays-ics"))
        assertFalse(DayLabels.compactOn(on, holidays))
    }

    @Test
    fun `label kinds follow the calendar's switch and its event types' switches`() {
        assertEquals(DayLabels.Kind.CALENDAR, DayLabels.kind(allDay(holidays, "Kerstavond"), from, to, settings))
        assertEquals(DayLabels.Kind.CALENDAR, DayLabels.kind(allDay(birthdays, "Jan (42)"), from, to, settings))
        assertNull(DayLabels.kind(allDay("work", "Teamdag"), from, to, settings))
        val loc = allDay("me@example.com", "Thuis", StatusEvents.WORK_LOCATION)
        assertEquals(DayLabels.Kind.LOCATION, DayLabels.kind(loc, from, to, settings))
        val wholeAway = CalEvent("me@example.com", "a", "Vakantie", start = from, end = to, eventType = StatusEvents.AWAY)
        assertEquals(DayLabels.Kind.AWAY, DayLabels.kind(wholeAway, from, to, settings))
        val someHours = wholeAway.copy(start = from + 9 * Dates.HOUR, end = from + 12 * Dates.HOUR)
        assertNull(DayLabels.kind(someHours, from, to, settings))
        // An event with a time of a compact calendar stays a block.
        assertNull(DayLabels.kind(CalEvent(holidays, "t", "Dienst", start = from + Dates.HOUR, end = from + 2 * Dates.HOUR), from, to, settings))
        // Switched off on the calendar's page: an ordinary event again.
        val off = PlannerSettings(cal = mapOf("me@example.com" to CalendarPref(away = false, location = false)))
        assertNull(DayLabels.kind(loc, from, to, off))
        assertNull(DayLabels.kind(wholeAway, from, to, off))
    }

    @Test
    fun `groups are one per entry in the order of the Compact list, nothing merges across calendars`() {
        val labels = listOf(
            DayLabels.Kind.CALENDAR to birthdays,
            DayLabels.Kind.CALENDAR to holidays,
            DayLabels.Kind.AWAY to "me@example.com",
            DayLabels.Kind.CALENDAR to birthdays,
            DayLabels.Kind.AWAY to "you@example.com",
            DayLabels.Kind.LOCATION to "me@example.com",
            DayLabels.Kind.CALENDAR to "waste",
        )
        val g = DayLabels.groups(labels, { it.first }, { it.second }, DayLabels.rank(settings))
        // Default order: birthdays, holidays, out of office, other calendars, working location.
        assertEquals(
            listOf(birthdays, holidays, "me@example.com::away", "you@example.com::away", "waste", "me@example.com::location"),
            g.map { it.key },
        )
        // Two birthdays of one calendar share its cake.
        assertEquals(2, g[0].items.size)
        // The user's order wins; entries it doesn't name follow.
        val ordered = PlannerSettings(compactOrder = listOf("waste", "me@example.com::location", holidays))
        assertEquals(
            listOf("waste", "me@example.com::location", holidays, birthdays, "me@example.com::away", "you@example.com::away"),
            DayLabels.groups(labels, { it.first }, { it.second }, DayLabels.rank(ordered)).map { it.key },
        )
    }

    @Test
    fun `slots hold icons, the rest hides behind the dot`() {
        assertEquals(3 to 0, DayLabels.iconsShown(3, 3))
        assertEquals(3 to 2, DayLabels.iconsShown(5, 3))
        assertEquals(2 to 3, DayLabels.iconsShown(5, 2))
        assertEquals(1 to 1, DayLabels.iconsShown(2, 1))
    }

    @Test
    fun `widgets leave out the working location and show three icons, then the dot`() {
        val labels = listOf(
            DayLabels.Kind.LOCATION to "me@example.com",
            DayLabels.Kind.CALENDAR to birthdays,
            DayLabels.Kind.CALENDAR to holidays,
            DayLabels.Kind.AWAY to "me@example.com",
            DayLabels.Kind.CALENDAR to "waste",
        )
        val g = DayLabels.groups(labels, { it.first }, { it.second }, DayLabels.rank(settings))
        val (shown, more) = DayLabels.widgetIcons(g)
        assertEquals(3, shown.size)
        assertEquals(listOf(birthdays, holidays), shown.take(2).map { it.key })
        assertEquals(1, more)
        val onlyPlace = DayLabels.groups(listOf(DayLabels.Kind.LOCATION to "me"), { it.first }, { it.second })
        assertEquals(emptyList<DayLabels.Group<Pair<DayLabels.Kind, String>>>() to 0, DayLabels.widgetIcons(onlyPlace))
    }

    @Test
    fun `the Compact list holds compact calendars and the types of shown person calendars`() {
        val me = CalendarInfo("me@example.com", "Wim", primary = true)
        val group = CalendarInfo("team@group.calendar.google.com", "Team")
        val colleague = CalendarInfo("jan@example.com", "Jan")
        val cals = listOf(me, group, colleague, CalendarInfo(holidays, "Feestdagen"), CalendarInfo(birthdays, "Verjaardagen", birthdays = true))
        assertTrue(DayLabels.hasTypes(me))
        assertFalse(DayLabels.hasTypes(group))
        // A colleague's calendar only once its out of office or working location was seen.
        assertFalse(DayLabels.hasTypes(colleague))
        assertTrue(DayLabels.hasTypes(colleague, seen = true))
        // A personal Gmail account has none (only Google Workspace has these types).
        assertFalse(DayLabels.hasTypes(CalendarInfo("wim@gmail.com", "Wim", primary = true)))
        assertTrue(DayLabels.hasTypes(CalendarInfo("wim@gmail.com", "Wim", primary = true), seen = true))
        assertFalse(DayLabels.hasTypes(cals[4]))
        val s = PlannerSettings(cal = mapOf("jan@example.com" to CalendarPref(on = false), "me@example.com" to CalendarPref(location = false)))
        assertEquals(
            listOf(birthdays, holidays, "me@example.com::away"),
            DayLabels.entries(s, cals, { s.cal[it]?.on != false }).map { it.key },
        )
        val seen = DayLabels.typeCalendars(listOf(CalEvent("team@group.calendar.google.com", "a", "Weg", start = from, end = to, eventType = StatusEvents.AWAY)))
        assertEquals(setOf("team@group.calendar.google.com"), seen)
    }

    @Test
    fun `a calendar's choices are kept only where they differ from the default`() {
        assertNull(DayLabels.withCompact(CalendarPref(compact = false), holidays, true).compact)
        assertEquals(false, DayLabels.withCompact(CalendarPref(), holidays, false).compact)
        assertEquals(true, DayLabels.withCompact(CalendarPref(), "ics", true).compact)
        assertNull(DayLabels.withIcon(CalendarPref(), birthdays, "cake").icon)
        assertEquals("recycle", DayLabels.withIcon(CalendarPref(), "waste", "recycle").icon)
        assertNull(DayLabels.withIcon(CalendarPref(), "waste", "unknown").icon)
        assertEquals("flag", DayLabels.calIcon(settings, holidays))
        assertEquals("event", DayLabels.calIcon(settings, "waste"))
        assertFalse(DayLabels.withType(CalendarPref(), DayLabels.Kind.AWAY, false).away)
    }

    @Test
    fun `compact settings survive the synced document`() {
        val raw = JsonObject(
            mapOf(
                "cal" to JsonObject(mapOf("ics" to JsonObject(mapOf("on" to JsonPrimitive(true), "compact" to JsonPrimitive(true), "icon" to JsonPrimitive("trash"), "away" to JsonPrimitive(false))))),
                "compactOrder" to JsonArray(listOf(JsonPrimitive("ics"), JsonPrimitive("me::away"))),
            ),
        )
        val s = SettingsCodec.decode(raw)
        assertEquals(true, s.cal["ics"]?.compact)
        assertEquals("trash", s.cal["ics"]?.icon)
        assertEquals(false, s.cal["ics"]?.away)
        assertEquals(true, s.cal["ics"]?.location)
        assertEquals(listOf("ics", "me::away"), s.compactOrder)
        val enc = SettingsCodec.encode(s.copy(cal = mapOf("ics" to CalendarPref())))
        val back = SettingsCodec.decode(enc)
        assertNull(back.cal["ics"]?.compact)
        assertNull(back.cal["ics"]?.icon)
        // Only written when off.
        assertFalse("away" in (enc["cal"] as JsonObject)["ics"] as JsonObject)
        assertEquals(listOf("ics", "me::away"), back.compactOrder)
        // A document without an order gets none.
        assertFalse("compactOrder" in SettingsCodec.encode(PlannerSettings()))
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
        assertEquals(listOf("Kerstavond"), Agenda.labelGroups(items, settings).flatMap { g -> g.items.map { it.title } })
        assertEquals("flag", items.first { it.label != null }.labelIcon)
        assertEquals(listOf("work|m"), Agenda.unlabelled(items).map { it.key })
    }

    @Test
    fun previewFollowsTheSwitches() {
        val meeting = DayLabels.Sample("meeting", 10)
        assertEquals(DayLabels.Preview(emptyList(), listOf("calendar"), listOf(meeting)), DayLabels.preview(false))
        assertEquals(
            DayLabels.Preview(listOf("calendar", "away", "location"), emptyList(), listOf(meeting)),
            DayLabels.preview(true, away = true, location = true),
        )
        assertEquals(
            DayLabels.Preview(emptyList(), listOf("calendar", "location"), listOf(meeting, DayLabels.Sample("away", 11))),
            DayLabels.preview(false, away = false, location = false),
        )
    }
}
