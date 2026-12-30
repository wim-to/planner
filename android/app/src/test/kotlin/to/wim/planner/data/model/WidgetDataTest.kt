package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WidgetDataTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-12-05")
    private fun at(hm: String, d: LocalDate = day): Long {
        val (h, m) = hm.split(":").map { it.toInt() }
        return d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    }
    private fun item(key: String, from: String, to: String, allDay: Boolean = false) = AgendaItem(key, key, at(from), at(to), allDay, null)
    private fun entry(id: String, project: String, from: String, to: String?, d: LocalDate = day, description: String = id) =
        TimeEntry(id, project, description, at(from, d), to?.let { at(it, d) }, running = to == null)
    private fun task(id: String, deadline: String?, status: String = "to_do") = Task(
        id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/$id", projectId = "p", sourceKey = "notion:db", title = id, statusGroup = status, deadline = deadline,
    )

    @Test
    fun `overlapping items share the width in lanes, the rest keep it whole`() {
        val blocks = WidgetData.blocks(listOf(item("a", "10:00", "12:00"), item("b", "11:00", "11:30"), item("c", "13:00", "14:00")), day, zone)
        val a = blocks.first { it.item.key == "a" }
        val b = blocks.first { it.item.key == "b" }
        val c = blocks.first { it.item.key == "c" }
        assertEquals(listOf(0, 2), listOf(a.lane, a.lanes))
        assertEquals(listOf(1, 2), listOf(b.lane, b.lanes))
        assertEquals(listOf(0, 1), listOf(c.lane, c.lanes))
        assertEquals(600, a.from)
        assertEquals(720, a.to)
    }

    @Test
    fun `a short item gets a readable height and all-day items stay out of the timeline`() {
        val blocks = WidgetData.blocks(listOf(item("kort", "15:00", "15:05"), item("dag", "00:00", "00:00", allDay = true)), day, zone)
        assertEquals(1, blocks.size)
        assertEquals(15 * 60 + WidgetData.MIN_BLOCK_MINUTES, blocks[0].to)
    }

    @Test
    fun `an item from the day before is clipped to midnight`() {
        val a = AgendaItem("n", "n", at("22:00", day.minusDays(1)), at("02:00"), false, null)
        val b = WidgetData.blocks(listOf(a), day, zone).single()
        assertEquals(0, b.from)
        assertEquals(120, b.to)
    }

    @Test
    fun `the window is the settings' day, widened to whole hours around what falls outside`() {
        val blocks = WidgetData.blocks(listOf(item("vroeg", "06:30", "07:15"), item("laat", "20:10", "21:00")), day, zone)
        assertEquals(6 to 21, WidgetData.window(blocks, 8, 18))
        assertEquals(8 to 18, WidgetData.window(emptyList(), 8, 18))
    }

    @Test
    fun `logged time per project counts a running timer up to now, most first`() {
        val entries = listOf(entry("1", "goed", "08:05", "08:53"), entry("2", "delta", "08:53", "10:00"), entry("3", "delta", "10:00", null))
        val now = at("10:42")
        assertEquals(listOf("delta" to 109L, "goed" to 48L), WidgetData.perProject(entries, day, now, zone))
    }

    @Test
    fun `the week starts on the settings' first day and unloaded days have no total`() {
        val week = WidgetData.week(day, 1)
        assertEquals(LocalDate.parse("2026-11-30"), week.first())
        assertEquals(LocalDate.parse("2026-12-06"), week.last())
        assertEquals(LocalDate.parse("2026-11-29"), WidgetData.week(day, 7).first())
        val totals = WidgetData.perDay(listOf(entry("1", "p", "09:00", "10:30")), week, at("12:00"), zone) { it >= LocalDate.parse("2026-12-01") }
        assertNull(totals[0])
        assertEquals(90L, totals[5])
        assertEquals(0L, totals[6])
    }

    @Test
    fun `a month is whole weeks from the first day of the week`() {
        val rows = WidgetData.month(day, 1)
        assertEquals(5, rows.size)
        assertEquals(LocalDate.parse("2026-11-30"), rows[0][0])
        assertEquals(LocalDate.parse("2027-01-03"), rows[4][6])
        // March 2026 starts on a Sunday: six rows with Monday first.
        assertEquals(6, WidgetData.month(LocalDate.parse("2026-03-10"), 1).size)
    }

    @Test
    fun `deadlines count open tasks per day`() {
        val tasks = listOf(task("a", "2026-12-05"), task("b", "2026-12-05"), task("c", "2026-12-07"), task("klaar", "2026-12-05", "complete"), task("geen", null))
        assertEquals(mapOf(day to 2, LocalDate.parse("2026-12-07") to 1), WidgetData.deadlines(tasks, listOf(day, day.plusDays(2)), java.time.ZoneId.of("Europe/Brussels")))
        // A moment stored with another offset counts on the day it is here.
        val utc = task("u", "2026-12-04").copy(deadlineFull = "2026-12-04T23:30:00.000+00:00")
        assertEquals(mapOf(day to 1), WidgetData.deadlines(listOf(utc), listOf(day), java.time.ZoneId.of("Europe/Brussels")))
    }

    @Test
    fun `recent keeps one per description, newest first, without the running one`() {
        val entries = listOf(
            entry("1", "p", "08:00", "09:00", description = "Mail"),
            entry("2", "p", "09:00", "10:00", description = "Offerte"),
            entry("3", "p", "10:00", "11:00", description = "mail"),
            entry("4", "p", "11:00", null, description = "Loopt"),
            entry("5", "p", "07:00", "07:30", description = " "),
        )
        assertEquals(listOf("3", "2"), WidgetData.recent(entries).map { it.id })
    }

    @Test
    fun `an item is ongoing between its start and its end`() {
        val a = item("a", "10:00", "12:00")
        assertTrue(WidgetData.ongoing(a, at("10:42")))
        assertFalse(WidgetData.ongoing(a, at("12:00")))
        assertFalse(WidgetData.ongoing(item("d", "00:00", "00:00", allDay = true), at("10:42")))
    }

    @Test
    fun `a week row shows the first titles and how many more`() {
        val (titles, more) = WidgetData.firstTitles(listOf(item("a", "09:00", "10:00"), item("b", "10:00", "11:00"), item("c", "11:00", "12:00")))
        assertEquals(listOf("a", "b"), titles)
        assertEquals(1, more)
        // An all-day event comes after what has a time.
        val holiday = item("holiday", "00:00", "23:59").copy(allDay = true, event = CalEvent("c", "h", "holiday", start = 0, end = 1, allDay = true))
        assertEquals(listOf("a", "holiday") to 0, WidgetData.firstTitles(listOf(holiday, item("a", "09:00", "10:00"))))
    }

    @Test
    fun `all-day events fold one line at a time until what has a time is in view (Wim, 2026-12-29)`() {
        fun whole(id: String) = item(id, "00:00", "23:59").copy(allDay = true, event = CalEvent("c", id, id, start = 0, end = 1, allDay = true))
        val today = listOf(whole("a"), whole("b"), whole("c"), whole("d"), item("meeting", "09:00", "10:00"))
        val next = listOf(whole("e"), whole("f"), item("call", "09:00", "10:00"))
        // Every line 10 high, a heading 5 above every day but today.
        fun fold(room: Float, days: List<List<AgendaItem>> = listOf(today, next)) =
            WidgetData.foldToFit(days, room, { if (it == 0) 0f else 5f }) { _, _ -> 10f }.map { d -> d.joinToString(" ") { it.title + if (it.more > 0) "+${it.more}" else "" } }
        assertEquals(listOf("a b c d meeting", "e f call"), fold(50f))
        assertEquals(listOf("a b c+1 meeting", "e f call"), fold(49f))
        assertEquals(listOf("a b+2 meeting", "e f call"), fold(39f))
        assertEquals(listOf("a+3 meeting", "e f call"), fold(29f))
        // Never less than one, and a day below what is in view keeps all its lines.
        assertEquals(listOf("a+3 meeting", "e f call", "a b c d meeting"), fold(20f, listOf(today, next, today)))
        // Only the first of what isn't all day counts: a later day never folds for its own.
        assertEquals(listOf("e f call", "e f call", "a b c d meeting"), fold(100f, listOf(next, next, today)))
    }

    @Test
    fun `a taller widget never folds more than a lower one (Wim, 2026-12-30)`() {
        fun whole(id: String) = item(id, "00:00", "23:59").copy(allDay = true, event = CalEvent("c", id, id, start = 0, end = 1, allDay = true))
        val today = listOf(whole("a"), whole("b"), whole("c")) + (9..14).map { item("m$it", "%02d:00".format(it), "%02d:30".format(it)) }
        val next = listOf(whole("d"), whole("e"), item("call", "09:00", "10:00"))
        fun folded(room: Int, days: List<List<AgendaItem>>) =
            WidgetData.foldToFit(days, room.toFloat(), { if (it == 0) 0f else 15f }) { _, a -> if (a.allDayEvent) 26f else 44f }.sumOf { d -> d.sumOf { it.more } }
        // From the lowest widget that can show the first appointment (one all-day line and the appointment) up.
        val today70 = (70..600).map { folded(it, listOf(today, next)) }
        assertEquals(2, today70.first())
        assertEquals(today70.sortedDescending(), today70)
        assertTrue((122..600).all { folded(it, listOf(today, next)) == 0 })
        // The same with only all-day events today.
        val later = (111..600).map { folded(it, listOf(today.take(3), next)) }
        assertEquals(3, later.first())
        assertEquals(later.sortedDescending(), later)
    }

    @Test
    fun `all-day events keep their lines where folding brings nothing else into view (Wim, 2026-12-29)`() {
        fun whole(id: String) = item(id, "00:00", "23:59").copy(allDay = true, event = CalEvent("c", id, id, start = 0, end = 1, allDay = true))
        // Today's appointments are over: only all-day events are left on the first days.
        val today = listOf(whole("a"), whole("b"), whole("c"), whole("d"))
        val next = listOf(whole("a"), whole("b"))
        val later = next + item("call", "09:00", "10:00")
        fun fold(room: Float, vararg days: List<AgendaItem>) =
            WidgetData.foldToFit(days.toList(), room, { if (it == 0) 0f else 5f }) { _, _ -> 10f }.map { d -> d.joinToString(" ") { it.title + if (it.more > 0) "+${it.more}" else "" } }
        assertEquals(listOf("a b c d", "a b", "a b"), fold(50f, today, next, next))
        // The first appointment is too far down, also with every day folded.
        assertEquals(listOf("a b c d", "a b", "a b call"), fold(49f, today, next, later))
        // One line per day is enough to see it.
        assertEquals(listOf("a+3", "a+1", "a+1 call"), fold(50f, today, next, later))
        assertEquals(listOf("a b+2", "a b", "a b call"), fold(80f, today, next, later))
    }

    @Test
    fun `the week number follows the week start`() {
        assertEquals(49, WidgetData.weekNumber(LocalDate.parse("2026-12-06"), 1))
        assertEquals(50, WidgetData.weekNumber(LocalDate.parse("2026-12-07"), 1))
        assertEquals(48, WidgetData.weekNumber(LocalDate.parse("2026-12-05"), 7))
        assertEquals(49, WidgetData.weekNumber(LocalDate.parse("2026-12-06"), 7))
    }

    @Test
    fun `a window too long for the widget starts an hour before now`() {
        assertEquals(8 to 18, WidgetData.fitWindow(8 to 18, 12, 12))
        assertEquals(11 to 16, WidgetData.fitWindow(8 to 18, 12, 5))
        assertEquals(8 to 13, WidgetData.fitWindow(8 to 18, 7, 5))
        assertEquals(13 to 18, WidgetData.fitWindow(8 to 18, 20, 5))
    }

    @Test
    fun `a list row keeps its id on every redraw and the id is never negative`() {
        val first = WidgetData.ListIds()
        val again = WidgetData.ListIds()
        val keys = listOf("day:2026-12-07", "item:2026-12-07:ev1", "task:abc", "due", "group:Late") + (1..500).map { "item:2026-12-08:e$it" }
        val a = keys.map { first.id(it) }
        val b = keys.map { again.id(it) }
        assertEquals(a, b)
        assertTrue(a.all { it >= 0 })
        assertEquals(a.size, a.toSet().size)
    }

    @Test
    fun `a key used twice in one list still gets two different ids`() {
        val ids = WidgetData.ListIds()
        val one = ids.id("item:2026-12-07:ev1")
        val two = ids.id("item:2026-12-07:ev1")
        assertTrue(one != two)
        assertTrue(two >= 0)
    }

    @Test
    fun `agenda en taken goes side by side from 260 dp wide`() {
        assertFalse(WidgetData.sideBySide(259f))
        assertTrue(WidgetData.sideBySide(260f))
        assertTrue(WidgetData.sideBySide(400f))
    }

    @Test
    fun `the week's goal sums what the projects with a goal tracked, and waits for a loaded week`() {
        val time = TimeConfig(db = "x", title = "Naam", date = "Datum", status = "Status", running = "Loopt", done = "Klaar")
        val settings = PlannerSettings(
            projects = listOf(
                Project(id = "web", name = "Website", color = "#111111", time = time, weekGoal = 20.0),
                Project(id = "adm", name = "Administratie", color = "#333333", time = time),
            ),
        )
        // Saturday 5 December 2026: the week began on Monday 30 November.
        val monday = LocalDate.parse("2026-11-30")
        val entries = listOf(
            entry("a", "web", "09:00", "11:30", monday),
            entry("b", "web", "09:00", "10:00"),
            entry("c", "adm", "13:00", "15:00"),
            entry("old", "web", "09:00", "10:00", monday.minusDays(1)),
        )
        val now = at("12:00")
        assertEquals(210L to 1200L, WidgetData.weekGoal(settings, entries, day, now, zone, at("00:00", monday), at("00:00", day.plusDays(2))))
        // The week's first days are not loaded: no number rather than one that is too low.
        assertNull(WidgetData.weekGoal(settings, entries, day, now, zone, at("00:00", day), at("00:00", day.plusDays(2))))
        // A widget that leaves the project with the goal out shows no goal.
        assertNull(WidgetData.weekGoal(settings, entries, day, now, zone, at("00:00", monday), at("00:00", day.plusDays(2)), hidden = setOf("web")))
        // No project with a goal.
        assertNull(WidgetData.weekGoal(settings.copy(projects = settings.projects.drop(1)), entries, day, now, zone, at("00:00", monday), at("00:00", day.plusDays(2))))
    }

    @Test
    fun `on the day the clock changes an item stands at its own hour`() {
        val change = LocalDate.of(2027, 3, 28)
        val noon = AgendaItem("n", "n", at("12:00", change), at("13:00", change), false, null)
        val b = WidgetData.blocks(listOf(noon), change, zone).single()
        assertEquals(listOf(720, 780), listOf(b.from, b.to))
    }

    @Test
    fun `time on the day the clock changes is what passed, and seconds count once added up`() {
        val change = LocalDate.parse("2026-10-25")
        val from = java.time.LocalDateTime.parse("2026-10-25T00:00").atZone(zone).toInstant().toEpochMilli()
        val night = TimeEntry("1", "p", "", from, from + 5 * Dates.HOUR)
        val now = from + 20 * Dates.HOUR
        assertEquals(listOf(300L), WidgetData.perDay(listOf(night), listOf(change), now, zone) { true })
        assertEquals(listOf("p" to 300L), WidgetData.perProject(listOf(night), change, now, zone))
        val short = List(4) { TimeEntry("s$it", "p", "", from + it * Dates.HOUR + 50_000, from + it * Dates.HOUR + 65_000) }
        assertEquals(listOf(1L), WidgetData.perDay(short, listOf(change), now, zone) { true })
        assertEquals(1L, WatchData.weekMinutes(short, from - 14 * Dates.DAY, now + Dates.DAY, change, 1, now, zone))
    }

    @Test
    fun `something with times of a day or longer stands above the hours, a time slot doesn't`() {
        val trip = AgendaItem("trip", "trip", at("19:30", day.minusDays(1)), at("19:00", day.plusDays(2)), false, null)
        assertTrue(WidgetData.aboveHours(trip))
        assertTrue(WidgetData.aboveHours(item("dag", "00:00", "00:00", allDay = true)))
        assertFalse(WidgetData.aboveHours(trip.copy(slot = true)))
        assertFalse(WidgetData.aboveHours(item("a", "10:00", "11:00")))
        assertEquals(listOf("a"), WidgetData.blocks(listOf(trip, item("a", "10:00", "11:00")), day, zone).map { it.item.key })
    }

    @Test
    fun `how full a day is counts only that day's hours, without what stands above them`() {
        val night = AgendaItem("n", "n", at("22:00", day.minusDays(1)), at("02:00"), false, null)
        val trip = AgendaItem("trip", "trip", at("19:30", day.minusDays(1)), at("19:00", day.plusDays(2)), false, null)
        assertEquals(180L, WidgetData.load(listOf(night, trip, item("a", "10:00", "11:00")), day, zone))
    }
}
