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
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchTask
import to.wim.planner.watch.WatchTimer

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
    fun `time so far as h mm ss, as the phone's timer bar`() {
        assertEquals("0:00:00", WatchView.elapsed(-5_000))
        assertEquals("0:05:59", WatchView.elapsed(5 * 60_000 + 59_000))
        assertEquals("1:23:00", WatchView.elapsed(83 * 60_000L))
        assertEquals("12:00:00", WatchView.elapsed(12 * 3_600_000L))
    }

    @Test
    fun `lengths, clock times and days are written as on the phone`() {
        assertEquals("45 min", WatchView.duration(45, "u"))
        assertEquals("3 u 52", WatchView.duration(232, "u"))
        assertEquals("14:05", WatchView.clock(at("14:05"), zone, "24h"))
        assertEquals("02:05 PM", WatchView.clock(at("14:05"), zone, "12h"))
        assertEquals("12:00 AM", WatchView.clock(at("00:00"), zone, "12h"))
        assertEquals("09:00", WatchView.clock(at("09:00"), zone, null))
        assertEquals("10:00–11:00", WatchView.range(at("10:00"), at("11:00"), noEnd = false, zone, "24h"))
        assertEquals("10:00", WatchView.range(at("10:00"), at("10:30"), noEnd = true, zone, "24h"))
        val nl = WatchView.locale("nl-BE")!!
        assertEquals("ma 7 dec", WatchView.dayMedium(day, nl))
        assertEquals("Ma 7 dec", WatchView.dayHeading(day, nl))
        assertNull(WatchView.locale(null))
        assertNull(WatchView.locale(""))
    }

    @Test
    fun `the status circle follows the status group, the timer title the phone's notification`() {
        assertEquals(WatchView.Mark.OPEN, WatchView.mark(null))
        assertEquals(WatchView.Mark.OPEN, WatchView.mark("to_do"))
        assertEquals(WatchView.Mark.BUSY, WatchView.mark("in_progress"))
        assertEquals(WatchView.Mark.BUSY, WatchView.mark("custom"))
        assertEquals(WatchView.Mark.DONE, WatchView.mark("closed"))
        assertEquals("Klant – Mails", WatchView.timerTitle("Klant", "Mails", "Timer"))
        assertEquals("Klant", WatchView.timerTitle("Klant", "Klant", "Timer"))
        assertEquals("Mails", WatchView.timerTitle(null, "Mails", "Timer"))
        assertEquals("Timer", WatchView.timerTitle(" ", "", "Timer"))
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
    fun `colours are read from #rrggbb only, else the phone's fallback blue`() {
        assertEquals(0xFF00897B.toInt(), WatchView.color("#00897B"))
        assertEquals(WatchView.FALLBACK, WatchView.color(null))
        assertEquals(WatchView.FALLBACK, WatchView.color("#FFF"))
        assertEquals(WatchView.FALLBACK, WatchView.color("blue"))
    }

    @Test
    fun theDayAndDateComplicationsShowWhatGooglesDo() {
        val day = java.util.GregorianCalendar(2026, java.util.Calendar.DECEMBER, 7).time
        fun f(p: String, lang: String = "nl") = java.text.SimpleDateFormat(p, java.util.Locale.forLanguageTag(lang)).format(day)
        // As Wear OS's own, on Thursday 24 May (Wim's screenshots, 2026-12-07).
        val may = java.util.GregorianCalendar(2018, java.util.Calendar.MAY, 24).time
        fun g(p: String) = java.text.SimpleDateFormat(p, java.util.Locale.forLanguageTag("nl")).format(may).uppercase()
        org.junit.Assert.assertEquals("DO", g(WatchView.DATE_WEEKDAY))
        org.junit.Assert.assertEquals("24", g(WatchView.DATE_DAY))
        org.junit.Assert.assertEquals("MEI", g(WatchView.DATE_MONTH))
        org.junit.Assert.assertEquals("24 MEI", g(WatchView.DATE_DAY_MONTH))
        // Today: Day and date reads "ma" over "7 dec".
        org.junit.Assert.assertEquals("ma", f(WatchView.DATE_WEEKDAY))
        org.junit.Assert.assertEquals("7 dec", f(WatchView.DATE_DAY_MONTH))
        org.junit.Assert.assertEquals("Mon", f(WatchView.DATE_WEEKDAY, "en"))
        org.junit.Assert.assertEquals("7 Dec", f(WatchView.DATE_DAY_MONTH, "en"))
        org.junit.Assert.assertEquals("maandag 7 december", f(WatchView.DATE_LONG))
    }

    @Test
    fun timeAndDateFollowsTheWatchsTwelveOrTwentyFourHourClock() {
        val at = java.util.GregorianCalendar(2026, java.util.Calendar.DECEMBER, 7, 22, 9).time
        fun f(p: String) = java.text.SimpleDateFormat(p, java.util.Locale.forLanguageTag("nl")).format(at)
        org.junit.Assert.assertEquals("22:09", f(WatchView.timePattern(true)))
        org.junit.Assert.assertEquals("10:09", f(WatchView.timePattern(false)))
    }

    @Test
    fun `a reminder opens what it is about, or its page when the watch doesn't have it`() {
        val s = WatchSnapshot(
            days = listOf(WatchDay(day.toString(), listOf(item("cal|e1", "10:00", "11:00")))),
            tasks = listOf(WatchTask("t1", "Taak")),
            running = WatchTimer("e1", "Werk", start = at("08:00")),
        )
        assertEquals("item/cal|e1", WatchView.noticeScreen("event:cal|e1", s))
        assertEquals(MainActivity.SCREEN_CALENDAR, WatchView.noticeScreen("event:cal|old", s))
        assertEquals("task/t1", WatchView.noticeScreen("task:t1", s))
        assertEquals(MainActivity.SCREEN_ROUTINES, WatchView.noticeScreen("tab:routines", s))
        assertEquals(MainActivity.SCREEN_TASKS, WatchView.noticeScreen("tab:tasks", s))
        assertEquals(MainActivity.SCREEN_TIME, WatchView.noticeScreen("tab:time", s))
        assertEquals(MainActivity.SCREEN_TASKS, WatchView.noticeScreen("task:t2", s))
        assertEquals(MainActivity.SCREEN_TIMER, WatchView.noticeScreen("time:e1", s))
        assertEquals(MainActivity.SCREEN_TIME, WatchView.noticeScreen("time:e0", s))
        assertEquals(MainActivity.SCREEN_CALENDAR, WatchView.noticeScreen("event:cal|e1", null))
        assertEquals(MainActivity.SCREEN_CALENDAR, WatchView.noticeScreen("other", s))
    }

    @Test
    fun `a task planned on a day that has passed shows that day, not today's`() {
        val late = WatchTask("t", "Taak", planStart = at("10:00", day.minusDays(2)), planEnd = at("11:00", day.minusDays(2)))
        val todays = WatchTask("u", "Taak", planStart = at("10:00"), planEnd = at("11:00"))
        val moved = item("task:t", "00:00", "23:59", allDay = true, taskId = "t")
        assertEquals(day.minusDays(2), WatchView.overdueSince(moved, late, zone, day))
        assertNull(WatchView.overdueSince(item("task:u", "10:00", "11:00", taskId = "u"), todays, zone, day))
        assertNull(WatchView.overdueSince(item("ev", "10:00", "11:00"), late, zone, day))
    }

    @Test
    fun `the day line shows one icon per entry in the phone's order, and stays out of the list and the next appointment`() {
        val allDay = { key: String, title: String, entry: String, rank: Int, label: String ->
            WatchItem(key, title, at("00:00"), at("00:00", day.plusDays(1)), allDay = true, label = label, labelKey = entry, labelRank = rank)
        }
        val away = allDay("a", "Vakantie", "me::away", 2, WatchItem.AWAY).copy(allDay = false)
        val holiday = allDay("h", "Kerstavond", "be#holiday", 1, WatchItem.CALENDAR)
        val cake = allDay("b", "Jan (42)", "me#birthdays", 0, WatchItem.CALENDAR)
        val cake2 = allDay("b2", "Lisa (35)", "me#birthdays", 0, WatchItem.CALENDAR)
        val otherAway = allDay("a2", "Verlof", "you::away", 3, WatchItem.AWAY)
        val meeting = item("m", "10:00", "11:00")
        val items = listOf(away, meeting, holiday, cake, cake2, otherAway)
        // Two birthdays of one calendar share a cake; out of office of two calendars are two planes.
        assertEquals(listOf("b", "h", "a", "a2") to 0, WatchView.labelLine(items).let { (l, n) -> l.map { it.key } to n })
        val five = items + allDay("w", "Afval", "waste", 4, WatchItem.CALENDAR)
        assertEquals(listOf("b", "h", "a", "a2") to 1, WatchView.labelLine(five).let { (l, n) -> l.map { it.key } to n })
        assertEquals(listOf("m"), WatchView.listed(items).map { it.key })
        assertTrue(WatchView.labelLine(listOf(meeting)).first.isEmpty())
        val s = WatchSnapshot(at = at("08:00"), days = listOf(WatchDay(day.toString(), listOf(away, meeting))))
        assertEquals("m", WatchView.next(s, at("08:00"))?.key)
    }

    @Test
    fun `labels from an older phone keep their old order`() {
        val whole = { key: String, label: String -> WatchItem(key, key, at("00:00"), at("00:00", day.plusDays(1)), allDay = true, label = label) }
        val items = listOf(whole("away", WatchItem.AWAY), whole("holiday", WatchItem.HOLIDAY), whole("birthday", WatchItem.BIRTHDAY))
        assertEquals(listOf("birthday", "holiday", "away"), WatchView.labelLine(items).first.map { it.key })
    }

    @Test
    fun timerLinesPutTheTaskUnderTheProject() {
        assertEquals("Werk" to "Offerte", WatchView.timerLines("Werk", " Offerte ", "Timer"))
        assertEquals("Werk" to null, WatchView.timerLines("Werk", "Werk", "Timer"))
        assertEquals("Offerte" to null, WatchView.timerLines(null, "Offerte", "Timer"))
        assertEquals("Timer" to null, WatchView.timerLines("", "", "Timer"))
    }

    @Test
    fun `the pages follow the phone's four places`() {
        assertEquals(listOf("calendar", "tasks", "routines", "time"), WatchView.PAGES)
        assertEquals(2, WatchView.pageOf(MainActivity.SCREEN_ROUTINES))
        assertEquals(3, WatchView.pageOf(MainActivity.SCREEN_TIME))
        assertNull(WatchView.pageOf(MainActivity.SCREEN_TIMER))
    }

    @Test
    fun `tick circles as the phone's`() {
        assertEquals(WatchView.Tick(0.5f, false), WatchView.taskTick("in_progress"))
        assertEquals(WatchView.Tick(0f, true), WatchView.taskTick("complete"))
        assertEquals(WatchView.Tick(0f, false), WatchView.taskTick(null))
        val r = to.wim.planner.watch.WatchRoutine("k", "Pillen", progress = 0.5f)
        assertEquals(WatchView.Tick(0.5f, false), WatchView.routineTick(r))
        assertEquals(WatchView.Tick(1f, true), WatchView.routineTick(r.copy(finished = true)))
        assertEquals(WatchView.Tick(1f, true, skipped = true), WatchView.routineTick(r.copy(finished = true, skipped = true)))
        // A counted one shows the check at its target, as on the phone; an older phone sends no progress.
        assertEquals(WatchView.Tick(1f, true), WatchView.routineTick(r.copy(count = true, finished = true, progress = null)))
        assertEquals(WatchView.Tick(0.25f, false), WatchView.routineTick(r.copy(count = true, progress = 0.25f)))
        assertEquals(WatchView.Tick(0f, false), WatchView.routineTick(r.copy(progress = null)))
    }

    @Test
    fun `routines - sections as the phone's Routines tab, planned ones never count as the next appointment`() {
        val rows = listOf(
            to.wim.planner.watch.WatchRoutine("a", "Pillen", group = "today"),
            to.wim.planner.watch.WatchRoutine("b", "Vitamines", group = "today", finished = true),
            to.wim.planner.watch.WatchRoutine("c", "Water", count = true, group = "day"),
        )
        assertEquals(listOf("today" to listOf("a", "b"), "day" to listOf("c")), WatchView.routineSections(rows).map { (g, list) -> g to list.map { it.key } })
        // An older phone sends no sections: one list without a heading.
        assertEquals(listOf(null to 2), WatchView.routineSections(rows.map { it.copy(group = null) }.take(2)).map { it.first to it.second.size })
        val snap = WatchSnapshot(
            days = listOf(WatchDay("2026-12-07", listOf(item("routine:x", "10:30", "11:00").copy(routine = "c", routineState = "done"), item("e", "11:00", "12:00")))),
            routines = rows,
        )
        assertEquals("e", WatchView.next(snap, at("10:00"))?.key)
        assertEquals(listOf("a", "c"), WatchView.openRoutines(snap).map { it.key })
        // A "2x per month" routine whose next time isn't due yet isn't one of today's.
        val month = to.wim.planner.watch.WatchRoutine("m", "Ramen", count = true, group = "month", due = false)
        assertEquals(listOf("a", "c"), WatchView.openRoutines(snap.copy(routines = rows + month)).map { it.key })
        assertEquals("routine:x", WatchView.plannedRoutine(snap, "c")?.key)
        assertNull(WatchView.plannedRoutine(snap, "zz"))
        assertTrue(WatchView.momentTick("done").done)
        assertTrue(WatchView.momentTick("skipped").skipped)
        assertFalse(WatchView.momentTick("planned").done)
        // A routine's reminder opens the routine when the watch has it, else the Routines page.
        assertEquals("routine/c", WatchView.noticeScreen("routine:c/2026-12-07/10:30", snap))
        assertEquals("routine/a", WatchView.noticeScreen("routine:a", snap))
        assertEquals(MainActivity.SCREEN_ROUTINES, WatchView.noticeScreen("routine:gone", snap))
        assertEquals("abc", WatchView.routineKey("a-b-c/2026-12-07/"))
    }

    @Test
    fun `a slot task shows its own time only when it differs from the slot's`() {
        val slot = WatchItem("s", "Werk", at("10:00"), at("17:00"), slot = true)
        assertEquals("15:00–16:00", WatchView.slotOwnTime(slot, WatchTask("t", "T", planStart = at("15:00"), planEnd = at("16:00")), zone, null))
        assertNull(WatchView.slotOwnTime(slot, WatchTask("t", "T", planStart = at("10:00"), planEnd = at("17:00")), zone, null))
        assertEquals("15:00", WatchView.slotOwnTime(slot, WatchTask("t", "T", planStart = at("15:00"), planNoEnd = true), zone, null))
        // An event holding tasks shows it too (Wim, 2026-12-20); a whole-day one never does.
        assertEquals("15:00–16:00", WatchView.slotOwnTime(slot.copy(slot = false), WatchTask("t", "T", planStart = at("15:00"), planEnd = at("16:00")), zone, null))
        assertNull(WatchView.slotOwnTime(slot.copy(slot = false, allDay = true), WatchTask("t", "T", planStart = at("15:00"), planEnd = at("16:00")), zone, null))
    }

    @Test
    fun `a tile only starts what the watch offers`() {
        val start = WatchStart(WatchStart.TASK, "a:b", "Schrijven")
        val snap = WatchSnapshot(at = 0, lang = "nl", timeFormat = "24h", starts = listOf(start))
        assertEquals(start, WatchView.offered(snap, "start:task:a:b"))
        assertNull(WatchView.offered(snap, "start:task:other"))
        assertNull(WatchView.offered(snap, "start:entry:a:b"))
        assertNull(WatchView.offered(snap, "start:"))
        assertNull(WatchView.offered(null, "start:task:a:b"))
    }

    @Test
    fun `a timer from before midnight counts from midnight`() {
        val midnight = at("00:00")
        assertEquals(30L, WatchView.runningMinutes(midnight - 3_600_000, midnight, at("00:30")))
        assertEquals(20L, WatchView.runningMinutes(at("00:10"), midnight, at("00:30")))
        assertEquals(0L, WatchView.runningMinutes(at("00:40"), midnight, at("00:30")))
    }
}
