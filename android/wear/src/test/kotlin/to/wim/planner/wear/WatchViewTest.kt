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
import to.wim.planner.watch.WatchNow
import to.wim.planner.watch.WatchRoutine
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchTask
import to.wim.planner.watch.WatchTimer
import to.wim.planner.watch.WatchToday
import to.wim.planner.watch.WatchTodo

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
        // A phone of before the redesign: Routines is on Vandaag now, Taken under Overzicht.
        assertEquals(MainActivity.SCREEN_TODAY, WatchView.noticeScreen("tab:routines", s))
        assertEquals(MainActivity.SCREEN_TASKS, WatchView.noticeScreen("tab:tasks", s))
        assertEquals(MainActivity.SCREEN_TIME, WatchView.noticeScreen("tab:time", s))
        assertEquals(MainActivity.SCREEN_TASKS, WatchView.noticeScreen("task:t2", s))
        assertEquals(MainActivity.SCREEN_TIMER, WatchView.noticeScreen("time:e1", s))
        assertEquals(MainActivity.SCREEN_TIME, WatchView.noticeScreen("time:e0", s))
        assertEquals(MainActivity.SCREEN_CALENDAR, WatchView.noticeScreen("event:cal|e1", null))
        assertEquals(MainActivity.SCREEN_CALENDAR, WatchView.noticeScreen("other", s))
    }

    @Test
    fun `the new links open the three pages and Alle taken`() {
        assertEquals(MainActivity.SCREEN_TODAY, WatchView.noticeScreen("place:today", null))
        assertEquals(MainActivity.SCREEN_CALENDAR, WatchView.noticeScreen("place:plan", null))
        assertEquals(MainActivity.SCREEN_TIME, WatchView.noticeScreen("place:overview", null))
        assertEquals(MainActivity.SCREEN_TASKS, WatchView.noticeScreen("overview:tasks", null))
        assertEquals(MainActivity.SCREEN_TIME, WatchView.noticeScreen("overview:", null))
        assertEquals(MainActivity.SCREEN_TIME, WatchView.noticeScreen("project:p1", null))
        assertEquals(MainActivity.SCREEN_TODAY, WatchView.noticeScreen("routine:r1", null))
    }

    private fun routine(key: String, finished: Boolean = false, count: Boolean = false) = WatchRoutine(key, "R $key", finished = finished, count = count)

    @Test
    fun `te doen vandaag counts Vandaag's open tasks and routine moments, each once`() {
        val s = WatchSnapshot(
            tasks = listOf(WatchTask("t1", "In het blok"), WatchTask("t2", "Om 14:00"), WatchTask("t3", "Nog te doen"), WatchTask("t4", "Te laat")),
            routines = listOf(routine("pil"), routine("water", count = true), routine("klaar", finished = true)),
            today = WatchToday(
                now = WatchNow(item = "b1", title = "Blok", start = at("09:00"), end = at("11:00"), taskIds = listOf("t1"), routines = listOf("pil")),
                later = listOf(
                    item("t:t2", "14:00", "15:00", taskId = "t2"),
                    WatchItem("rt:pil:2", "Pil", at("20:00"), at("20:15"), routine = "pil"),
                    WatchItem("rt:klaar", "Klaar", at("21:00"), at("21:15"), routine = "klaar"),
                ),
                todo = listOf(WatchTodo(task = "t3"), WatchTodo(routine = "water"), WatchTodo(task = "t1")),
                late = listOf("t4"),
            ),
        )
        val todo = WatchView.todoToday(s, zone, at("10:00"))
        assertEquals(listOf("t1", "pil", "t2", "pil", "t3", "water", "t4"), todo.map { it.task?.id ?: it.routine!!.key })
        // A moment carries its time; a count routine none.
        assertEquals(at("20:00"), todo[3].at)
        assertNull(todo[5].at)
        // A phone that sends no Vandaag: the open tasks for today, as before.
        val old = WatchSnapshot(tasks = listOf(WatchTask("t1", "A")), groups = listOf(WatchGroup("Today", listOf("t1"))))
        assertEquals(listOf("t1"), WatchView.todoToday(old, zone, at("10:00")).map { it.task?.id })
    }

    @Test
    fun `nu en straks shows what goes on, what comes next and a routine due now`() {
        val s = WatchSnapshot(
            routines = listOf(routine("pil"), routine("klaar", finished = true)),
            today = WatchToday(
                now = WatchNow(item = "b1", title = "Blok", start = at("09:00"), end = at("11:00")),
                later = listOf(
                    WatchItem("rt:klaar", "Klaar", at("08:00"), at("08:15"), routine = "klaar"),
                    WatchItem("rt:pil", "Pil", at("09:30"), at("09:45"), routine = "pil"),
                    item("e2", "13:00", "14:00"),
                ),
            ),
        )
        val nn = WatchView.nowNext(s, at("10:00"))
        assertEquals("b1", nn.now?.item)
        assertEquals("e2", nn.next?.key)
        assertEquals("pil", nn.routine?.key)
        // Before the moment, no routine is due yet.
        assertNull(WatchView.nowNext(s, at("09:00")).routine)
        // Idle, without a timer: no current item.
        assertNull(WatchView.nowNext(s.copy(today = s.today!!.copy(now = null)), at("12:00")).now)
    }

    @Test
    fun `a weekly goal's bar stays between empty and full`() {
        assertEquals(0.5f, WatchView.goalShare(30, 60), 0.001f)
        assertEquals(1f, WatchView.goalShare(90, 60), 0.001f)
        assertEquals(0f, WatchView.goalShare(30, 0), 0.001f)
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
}
