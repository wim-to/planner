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
import java.time.LocalDateTime
import java.time.ZoneId

/** Twins of the web app's lib/routines.test.js. */
class RoutinesTest {
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, d, h, m)
    private fun day(d: Int) = LocalDate.of(2026, 12, d)
    private val pills = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00", "20:00")))
    private val water = Routines.normalize(Routine(id = "r2", name = "Water", repeat = "count", count = 8, period = "day"))
    private val sport = Routines.normalize(Routine(id = "r3", name = "Sporten", repeat = "count", count = 3, period = "week"))
    private fun done(routine: String, d: Int, time: String? = null, count: Int = 1, state: String = "done") =
        RoutineLog("$routine$d$time", routine, "2026-12-%02d".format(d), time, state, count)

    @Test fun `endTime - where a planned moment of a given length ends`() {
        assertEquals("11:30", Routines.endTime("10:00", 90))
        assertEquals("00:15", Routines.endTime("23:45", 30))
    }

    @Test fun `times - valid ones only, sorted, without doubles`() {
        assertEquals(listOf("07:30", "08:00", "20:00"), Routines.parseTimes("20:00, 8:00 8.00 25:00 07h30"))
        assertEquals(emptyList<String>(), Routines.parseTimes(""))
    }

    @Test fun `a routine is normalized`() {
        assertEquals("daily", Routines.normalize(Routine(repeat = "x")).repeat)
        assertEquals((1..7).toList(), Routines.normalize(Routine(repeat = "days")).days)
        assertEquals(99, Routines.normalize(Routine(repeat = "count", count = 500)).count)
        assertEquals(2, Routines.normalize(Routine(repeat = "every", every = 1)).every)
        assertFalse(Routines.normalize(Routine(repeat = "count", always = true)).always)
        assertTrue(Routines.normalize(Routine()).remind)
    }

    /** Turns written properties into what Notion reads back (rich text and titles get plain_text). */
    private fun asRead(props: JsonObject): JsonObject = JsonObject(
        props.mapValues { (_, v) ->
            val o = v as JsonObject
            val type = o.keys.first()
            val value = o.getValue(type)
            if (type == "title" || type == "rich_text") {
                JsonObject(mapOf(type to JsonArray((value as JsonArray).map { JsonObject(mapOf("plain_text" to JsonPrimitive((it as JsonObject).o("text").s("content")))) })))
            } else {
                o
            }
        },
    )

    @Test fun `a routine survives the trip to Notion properties and back`() {
        val r = Routines.normalize(Routine(id = "p1", name = "Planten", icon = "leaf", times = listOf("18:00"), repeat = "days", days = listOf(3, 6), always = true, keep = true))
        val page = jsonOf("id" to "p1", "url" to "u", "properties" to asRead(Routines.props(r)))
        assertEquals(r.copy(url = "u"), Routines.fromPage(page))
        val count = Routines.normalize(Routine(id = "p2", name = "Sport", repeat = "count", count = 3, period = "week", times = listOf("08:00")))
        // A count routine keeps only its reminder time.
        assertEquals(1, Routines.props(count).o(Routines.Props.TIMES).a("rich_text").size)
        assertEquals("Week", Routines.props(count).o(Routines.Props.PERIOD).o("select").s("name"))
    }

    @Test fun `a picked database names the properties it lacks`() {
        fun schema(props: JsonObject) = props.map { (name, conf) -> name to (conf as JsonObject).keys.first() }
        assertEquals(emptyList<String>(), Routines.missingProps(false, schema(Routines.routinesDbProps())))
        assertEquals(emptyList<String>(), Routines.missingProps(true, schema(Routines.logDbProps("x"))))
        val less = schema(Routines.routinesDbProps()).filter { it.first != Routines.Props.KEEP }.map { if (it.first == Routines.Props.NAME) "Title" to it.second else it }
        assertEquals(listOf(Routines.Props.KEEP), Routines.missingProps(false, less))
    }

    @Test fun `log pages - relation, day, time, state and count, a page without routine is left out`() {
        val props = Routines.logProps(Routine(id = "ab-cd", name = "Pillen"), RoutineLog("", "", "2026-12-14", "08:00", "skipped", 1), "+01:00")
        assertEquals("2026-12-14T08:00:00+01:00", props.o(Routines.LogProps.MOMENT).o("date").s("start"))
        val page = jsonOf(
            "id" to "l1",
            "properties" to mapOf(
                Routines.LogProps.ROUTINE to mapOf("relation" to listOf(mapOf("id" to "ab-cd"))),
                Routines.LogProps.MOMENT to mapOf("date" to mapOf("start" to "2026-12-14T08:00:00.000+01:00")),
                Routines.LogProps.STATUS to mapOf("select" to mapOf("name" to "Overgeslagen")),
                Routines.LogProps.COUNT to mapOf("number" to 1),
            ),
        )
        assertEquals(RoutineLog("l1", "abcd", "2026-12-14", "08:00", "skipped", 1), Routines.logFromPage(page))
        assertNull(Routines.logFromPage(jsonOf("id" to "x", "properties" to emptyMap<String, Any>())))
    }

    @Test fun `done time - when the log page was made, on the moment's own day only`() {
        val zone = ZoneId.of("Europe/Brussels")
        val page = jsonOf(
            "id" to "l1",
            "created_time" to "2026-12-14T06:32:00.000Z",
            "properties" to mapOf(
                Routines.LogProps.ROUTINE to mapOf("relation" to listOf(mapOf("id" to "ab-cd"))),
                Routines.LogProps.MOMENT to mapOf("date" to mapOf("start" to "2026-12-14T08:00:00.000+01:00")),
                Routines.LogProps.STATUS to mapOf("select" to mapOf("name" to "Gedaan")),
                Routines.LogProps.COUNT to mapOf("number" to 1),
            ),
        )
        val log = Routines.logFromPage(page)!!
        assertEquals("07:32", Routines.doneTime(log, zone))
        assertNull(Routines.doneTime(log.copy(created = "2026-12-15T08:00:00.000Z"), zone))
        assertNull(Routines.doneTime(log.copy(created = null), zone))
        assertNull(Routines.doneTime(log.copy(state = "planned"), zone))
        assertNull(Routines.doneTime(log.copy(hc = listOf("x")), zone))
    }

    @Test fun `due days - every day, chosen weekdays, every n days from a start, paused and count never`() {
        assertTrue(Routines.isDue(pills, day(14)))
        val wd = Routines.normalize(Routine(repeat = "days", days = listOf(1, 3)))
        assertTrue(Routines.isDue(wd, day(14)))
        assertFalse(Routines.isDue(wd, day(15)))
        val every = Routines.normalize(Routine(repeat = "every", every = 3, from = "2026-12-10"))
        assertTrue(Routines.isDue(every, day(13)))
        assertFalse(Routines.isDue(every, day(14)))
        assertFalse(Routines.isDue(every, day(9)))
        // Without a start day it counts from today, never every day (audit 2026-12-23, round 1).
        val now = LocalDate.now()
        val open = Routines.normalize(Routine(repeat = "every", every = 3))
        assertEquals(now.toString(), open.from)
        assertFalse(Routines.isDue(open, now.plusDays(1)))
        assertFalse(Routines.isDue(pills.copy(paused = true), day(14)))
        assertEquals(emptyList<String?>(), Routines.momentsOn(water, day(14)))
        assertEquals(listOf<String?>(null), Routines.momentsOn(Routines.normalize(Routine()), day(14)))
    }

    @Test fun `periods follow the first day of the week`() {
        assertEquals("2026-12-14" to "2026-12-21", Routines.periodRange("week", day(16), 1))
        assertEquals("2026-12-13" to "2026-12-20", Routines.periodRange("week", day(16), 7))
        assertEquals("2026-12-01" to "2027-01-01", Routines.periodRange("month", day(16)))
        assertEquals("2026-12-16" to "2026-12-17", Routines.periodRange("day", day(16)))
    }

    private fun states(r: Routine, d: Int, logs: List<RoutineLog>, now: LocalDateTime) = Routines.momentStates(r, day(d), logs, now).map { it.state }

    @Test fun `moment states - done by time, open, missed an hour later or when the next moment came`() {
        assertEquals(listOf("done", "open"), states(pills, 14, listOf(done("r1", 14, "08:00")), at(14, 10)))
        assertEquals(listOf("missed", "open"), states(pills, 14, emptyList(), at(14, 9, 1)))
        assertEquals(listOf("open", "open"), states(pills, 14, emptyList(), at(14, 8, 59)))
        assertEquals(listOf("missed", "missed"), states(pills, 13, emptyList(), at(14, 7)))
        assertEquals(listOf("done", "done"), states(pills, 14, listOf(done("r1", 14, "20:00"), done("r1", 14, "12:00")), at(14, 21)))
        assertEquals("planned", Routines.momentStates(pills, day(14), listOf(done("r1", 14, "08:00", state = "planned")), at(14, 7)).first().state)
    }

    @Test fun `a moment ticked on two devices leaves the next one open`() {
        assertEquals(listOf("done", "open"), states(pills, 14, listOf(done("r1", 14, "08:00"), done("r1", 14, "08:00")), at(14, 10)))
    }

    @Test fun `a moment planned later in the day is missed an hour after its planned time, not the original one`() {
        val later = listOf(done("r1", 14, "11:00", state = "planned"))
        assertEquals(listOf("planned", "open"), states(pills, 14, later, at(14, 10)))
        assertEquals(listOf("missed", "open"), states(pills, 14, later, at(14, 12, 1)))
    }

    @Test fun `planned for the whole day - missed only after that day, never at its usual time (audit 2026-12-29, round 7)`() {
        val whole = listOf(done("r1", 14, null, state = "planned"))
        assertEquals(listOf("planned", "open"), states(pills, 14, whole, at(14, 19)))
        assertEquals(listOf("missed", "missed"), states(pills, 14, whole, at(15, 7)))
        val next = Routines.nextOccurrence(pills, whole, at(14, 19))!!
        assertEquals(null to "planned", next.time to next.state)
        // A tick-off is about the moment whose time it is, else about the whole-day one.
        fun tick(h: Int, m: Int) = Routines.nextMoment(Routines.momentStates(pills, day(14), whole, at(14, h, m)), at(14, h, m))?.time
        assertEquals(listOf("08:00", "08:00", "20:00", "20:00"), listOf(tick(6, 0), tick(12, 0), tick(19, 30), tick(21, 30)))
        assertEquals(listOf("20:00" to "missed", null to "missed"), Routines.pastOccurrences(pills, whole, at(15, 7), day(14)).map { it.time to it.state })
    }

    @Test fun `count routines - progress in the period, the day page a +1 adds to`() {
        val logs = listOf(done("r3", 14), done("r3", 16), done("r3", 13, count = 2), done("r2", 14, count = 5))
        assertEquals(CountProgress(2, 3, "2026-12-14", "2026-12-21"), Routines.countProgress(sport, day(16), logs, 1))
        assertEquals(5, Routines.countProgress(water, day(14), logs).done)
        assertEquals(5, Routines.dayEntry(water, day(14), logs)!!.count)
        assertNull(Routines.dayEntry(water, day(15), logs))
    }

    @Test fun `day states and streaks - today does not break it, a skipped day neither breaks nor adds`() {
        val logs = mutableListOf<RoutineLog>()
        listOf(12, 13).forEach { logs += done("r1", it, "08:00"); logs += done("r1", it, "20:00") }
        logs += done("r1", 11, "08:00", state = "skipped")
        logs += done("r1", 11, "20:00", state = "skipped")
        logs += done("r1", 10, "08:00")
        logs += done("r1", 10, "20:00")
        assertEquals("done", Routines.dayState(pills, day(13), logs, at(14, 10)))
        assertEquals("skipped", Routines.dayState(pills, day(11), logs, at(14, 10)))
        assertEquals("future", Routines.dayState(pills, day(15), logs, at(14, 10)))
        assertEquals("missed", Routines.dayState(pills, day(9), logs, at(14, 10)))
        assertEquals(3, Routines.streak(pills, logs, at(14, 7)))
        logs += done("r1", 14, "08:00")
        logs += done("r1", 14, "20:00")
        assertEquals(4, Routines.streak(pills, logs, at(14, 21)))
    }

    @Test fun `count streak counts whole periods, the running one only once reached`() {
        val logs = mutableListOf(done("r3", 8, count = 3), done("r3", 1), done("r3", 2, count = 2), done("r3", 14))
        assertEquals(2, Routines.streak(sport, logs, at(16, 10)))
        logs += done("r3", 15, count = 2)
        assertEquals(3, Routines.streak(sport, logs, at(16, 10)))
    }

    @Test fun `rate over the last days leaves today and skipped moments out`() {
        val logs = listOf(done("r1", 13, "08:00"), done("r1", 13, "20:00"), done("r1", 12, "08:00"), done("r1", 12, "20:00", state = "skipped"))
        assertEquals(3 to 5, Routines.rate(pills, logs, at(14, 10), 3))
        val s = Routines.rate(sport, listOf(done("r3", 8, count = 3)), at(16, 10), 30)
        assertEquals(1, s.first)
        assertTrue(s.second >= 3)
    }

    @Test fun `grid - 28 days, oldest first, ending today`() {
        val g = Routines.grid(pills, listOf(done("r1", 14, "08:00")), at(14, 10))
        assertEquals(28, g.size)
        assertEquals("2026-12-14", g[27].day)
        assertEquals("open", g[27].state)
        assertEquals("missed", g[26].state)
        // A day target that isn't reached is partly done; a weekly routine's day is done with one.
        val days = Routines.grid(water, listOf(done("r2", 13, count = 8), done("r2", 14, count = 3)), at(14, 10))
        assertEquals(listOf("none", "done", "partial"), days.drop(25).map { it.state })
        assertEquals("done", Routines.grid(sport, listOf(done("r3", 14, count = 1)), at(14, 10))[27].state)
    }

    @Test fun `pausing a routine keeps its history as it was, up to the last time`() {
        val logs = listOf(11, 12, 13).flatMap { d -> listOf(done("r1", d, "08:00"), done("r1", d, "20:00")) }
        val paused = pills.copy(paused = true)
        assertEquals(3, Routines.streak(paused, logs, at(24, 10)))
        assertEquals(6 to 8, Routines.rate(paused, logs, at(24, 10), 14))
        assertEquals(listOf("done", "done", "none", "none"), Routines.grid(paused, logs, at(15, 10)).takeLast(4).map { it.state })
        assertEquals(0, Routines.streak(paused, emptyList(), at(24, 10)))
        val week = listOf(done("r3", 8, count = 3), done("r3", 1, count = 3))
        assertEquals(2, Routines.streak(sport.copy(paused = true), week, at(28, 10)))
        assertEquals(2 to 2, Routines.rate(sport.copy(paused = true), week, at(28, 10), 30))
    }

    @Test fun `a tick goes to the moment it is about - come, coming within the hour, missed, still to come`() {
        fun next(h: Int, m: Int = 0, logs: List<RoutineLog> = emptyList(), r: Routine = pills) =
            Routines.nextMoment(Routines.momentStates(r, day(14), logs, at(14, h, m)), at(14, h, m))?.time
        assertEquals("08:00", next(6))
        assertEquals("08:00", next(8, 30))
        assertEquals("08:00", next(9, 10))
        assertEquals("08:00", next(18, 59))
        assertEquals("20:00", next(19))
        assertEquals("20:00", next(21, 30))
        assertEquals("20:00", next(9, 10, listOf(done("r1", 14, "08:00"))))
        assertEquals("08:00", next(21, 30, listOf(done("r1", 14, "20:00"))))
        // Several missed: the last one first.
        assertEquals("12:00", next(15, r = pills.copy(times = listOf("08:00", "12:00", "20:00"))))
    }

    @Test fun `a moment planned at another time is the nearest one, not the first`() {
        fun plan(time: String?, state: String = "planned") = RoutineLog("ev:c|$time", "r1", "2026-12-14", time, state, 1)
        fun states(h: Int, vararg logs: RoutineLog) = Routines.momentStates(pills, day(14), logs.toList(), at(14, h)).map { "${it.time} ${it.state} ${it.log?.time ?: "-"}" }
        assertEquals(listOf("08:00 open -", "20:00 planned 21:00"), states(7, plan("21:00")))
        assertEquals(listOf("08:00 planned 09:00", "20:00 planned 21:00"), states(7, plan("21:00"), plan("09:00")))
        assertEquals(listOf("08:00 planned 18:00", "20:00 planned 21:00"), states(7, plan("18:00"), plan("21:00")))
        assertEquals(listOf("08:00 missed -", "20:00 done 21:00"), states(22, plan("21:00", "done")))
        assertEquals(listOf("08:00 planned -", "20:00 open -"), states(7, plan(null)))
    }

    @Test fun `the next occurrence is the first still to do, today or later, planned or not`() {
        fun plan(d: Int, time: String) = RoutineLog("ev:c|$d$time", "r1", "2026-12-$d", time, "planned", 1)
        fun next(now: java.time.LocalDateTime, vararg logs: RoutineLog, r: Routine = pills) =
            Routines.nextOccurrence(r, logs.toList(), now)?.let { "${it.day.drop(8)} ${it.time} ${it.state}" }
        assertEquals("14 08:00 open", next(at(14, 8, 10), plan(15, "08:00")))
        assertEquals("14 20:00 open", next(at(14, 8, 10), done("r1", 14, "08:00")))
        // 08:00 is missed by now: it is in the history, not the next one.
        assertEquals("14 20:00 open", next(at(14, 12)))
        assertEquals("15 08:00 open", next(at(14, 21), done("r1", 14, "08:00"), done("r1", 14, "20:00")))
        assertEquals("15 20:00 open", next(at(14, 21), done("r1", 14, "20:00"), done("r1", 15, "08:00", state = "skipped")))
        assertEquals("14 21:00 planned", next(at(14, 21, 5), plan(14, "21:00")))
        // Mondays only: a moment planned on another day comes first.
        val mondays = Routines.normalize(Routine(id = "r1", name = "Pillen", repeat = "days", days = listOf(1), times = listOf("08:00")))
        assertEquals("16 09:00 planned", next(at(16, 8), plan(16, "09:00"), r = mondays))
        assertEquals("21 08:00 open", next(at(16, 8), r = mondays))
        assertNull(next(at(16, 8), r = mondays.copy(paused = true)))
        assertNull(next(at(16, 8), r = Routine(id = "r1", name = "Water", repeat = "count", count = 6)))
    }

    @Test fun `the history lists every past occurrence with its own status, a missed one too`() {
        fun past(now: java.time.LocalDateTime, logs: List<RoutineLog>, r: Routine = pills, from: Int = 1, max: Int = 8) =
            Routines.pastOccurrences(r, logs, now, day(from), max).map { "${it.day.drop(8)} ${it.time} ${it.state}" }
        val logs = listOf(done("r1", 14, "08:00"), done("r1", 13, "20:00", state = "skipped"), done("r1", 12, "08:00"), done("r1", 12, "20:00"))
        assertEquals(listOf("14 08:00 done", "13 20:00 skipped", "13 08:00 missed", "12 20:00 done"), past(at(14, 12), logs, max = 4))
        // Days whose log isn't loaded are left out, nothing before the routine was made is missed.
        assertEquals(listOf("14 08:00 done", "13 20:00 skipped", "13 08:00 missed"), past(at(14, 12), logs, from = 13))
        assertEquals(listOf("14 08:00 missed", "13 20:00 missed", "13 08:00 missed"), past(at(14, 12), emptyList(), pills.copy(created = "2026-12-13")))
        // Ticked off or planned outside the schedule counts as well.
        val mondays = Routines.normalize(Routine(id = "r1", name = "Pillen", repeat = "days", days = listOf(1), times = listOf("08:00")))
        val extra = listOf(done("r1", 15, "10:00"), RoutineLog("p", "r1", "2026-12-16", "09:00", "planned", 1))
        assertEquals(listOf("16 09:00 missed", "15 10:00 done", "14 08:00 missed"), past(at(17, 12), extra, mondays, from = 14))
    }

    @Test fun `an occurrence opened from the calendar follows its status`() {
        val m = CalMoment("rt:x", "2026-12-13", pills, "20:00", "missed", null)
        val log = done("r1", 13, "20:00")
        assertEquals("missed", Routines.momentNow(m, emptyList(), at(14, 7)).state)
        val done = Routines.momentNow(m, listOf(log), at(14, 7))
        assertEquals("done" to log, done.state to done.log)
        assertEquals("missed", Routines.untickedState(done, listOf(log), at(14, 7)))
        // Of today and not late yet: without its tick it is still to do.
        val today = done("r1", 14, "20:00")
        val t = Routines.momentNow(CalMoment("rt:y", "2026-12-14", pills, "20:00", "open", null), listOf(today), at(14, 19))
        assertEquals("done", t.state)
        assertEquals("open", Routines.untickedState(t, listOf(today), at(14, 19)))
        // Moved in the calendar meanwhile.
        val plan = RoutineLog("ev:1", "r1", "2026-12-14", "20:00", "planned", 1)
        val moved = Routines.momentNow(CalMoment("rt:ev:1", "2026-12-14", pills, "20:00", "planned", plan), listOf(plan.copy(day = "2026-12-15", time = "21:00")), at(14, 19))
        assertEquals("2026-12-15 21:00 planned", "${moved.day} ${moved.time} ${moved.state}")
    }

    @Test fun `nothing was missed before a routine was made`() {
        val fresh = pills.copy(created = "2026-12-13")
        val g = Routines.grid(fresh, emptyList(), at(14, 7)).map { it.state }
        assertEquals(listOf("none", "missed", "open"), g.takeLast(3))
        assertTrue(g.take(26).all { it == "none" })
        assertEquals(0 to 2, Routines.rate(fresh, emptyList(), at(14, 10)))
        // What was logged before still counts (a routine moved from another database).
        assertEquals(1 to 4, Routines.rate(fresh, listOf(done("r1", 10, "08:00")), at(14, 10)))
        // Twice a week, made on a Thursday: that week was no missed one.
        val gym = Routines.normalize(Routine(id = "r3", name = "Sport", repeat = "count", count = 2, period = "week", created = "2026-12-03"))
        assertEquals(0 to 1, Routines.rate(gym, emptyList(), at(14, 10)))
    }

    @Test fun `a late reminder looks at the moment by the time it reminds at`() {
        fun plan(d: Int, time: String) = RoutineLog("ev:c|$d$time", "r1", "2026-12-$d", time, "planned", 1)
        assertEquals("planned", Routines.reminderState(pills, day(14), "09:30", listOf(plan(14, "09:30")), at(14, 9, 45)))
        assertNull(Routines.reminderState(pills, day(14), "08:00", listOf(plan(14, "09:30")), at(14, 9, 45)))
        val mondays = Routines.normalize(Routine(id = "r1", name = "Pillen", repeat = "days", days = listOf(1), times = listOf("08:00")))
        assertEquals("planned", Routines.reminderState(mondays, day(16), "10:00", listOf(plan(16, "10:00")), at(16, 10, 20)))
        assertEquals("done", Routines.reminderState(pills, day(14), "08:00", listOf(done("r1", 14, "08:00")), at(14, 8, 30)))
    }

    @Test fun `a counted routine doesn't keep the form's first time as its reminder`() {
        val start = Routine(times = listOf(Routines.FIRST_TIME))
        val count = Routines.withRepeat(start, "count")
        assertEquals("count" to emptyList<String>(), count.repeat to count.times)
        assertEquals(listOf(Routines.FIRST_TIME), Routines.withRepeat(count, "days").times)
        assertEquals(listOf("08:00", "20:00"), Routines.withRepeat(start.copy(times = listOf("08:00", "20:00")), "count").times)
        assertEquals(listOf("21:00"), Routines.withRepeat(count.copy(times = listOf("21:00")), "daily").times)
    }

    @Test fun `overview - today by first time, counts by period, paused apart, next moment to tick`() {
        val late = Routines.normalize(Routine(id = "r4", name = "Backup", times = listOf("21:00")))
        val anytime = Routines.normalize(Routine(id = "r5", name = "Lezen"))
        val off = Routines.normalize(Routine(id = "r6", name = "Oud", paused = true))
        val o = Routines.overview(listOf(late, sport, pills, water, anytime, off), emptyList(), at(14, 10))
        assertEquals(listOf("Pillen", "Backup", "Lezen"), o.today.map { it.routine.name })
        assertEquals(listOf("Water"), o.day.map { it.routine.name })
        assertEquals(listOf("Sporten"), o.week.map { it.routine.name })
        assertEquals(listOf("Oud"), o.paused.map { it.name })
        assertEquals("08:00", Routines.nextMoment(o.today[0].states, at(14, 10))!!.time)
        assertNull(Routines.nextMoment(listOf(MomentState("08:00", "done")), at(14, 10)))
        assertEquals("+01:00", Routines.zoneOffset(day(14), ZoneId.of("Europe/Brussels")))
    }

    @Test fun `a moment ticked off or skipped already is closed - a second tap on the widget is not the next one of the day (audit 2026-12-29, round 3)`() {
        val states = listOf(MomentState("08:00", "done"), MomentState("12:00", "skipped"), MomentState("20:00", "open"))
        assertEquals(listOf(true, true, false, false), listOf("08:00", "12:00", "20:00", "21:00").map { Routines.closed(states, it) })
        assertTrue(Routines.closed(listOf(MomentState(null, "done")), null))
        assertFalse(Routines.closed(listOf(MomentState(null, "missed")), null))
    }

    @Test fun `widget - rows with something left first, finished ones after`() {
        val logs = listOf(done("r1", 14, "08:00"), done("r1", 14, "20:00"), done("r2", 14, count = 8))
        val rows = Routines.widgetRows(Routines.overview(listOf(pills, water, sport), logs, at(14, 21)))
        assertEquals(listOf("Sporten" to false, "Pillen" to true, "Water" to true), rows.map { it.routine.name to it.finished })
        assertEquals(CountProgress(8, 8, "2026-12-14", "2026-12-15"), rows[2].count)
    }

    @Test fun `widgets - planned moments go in by time, a day with only a routine shows too`() {
        val zone = ZoneId.of("Europe/Brussels")
        val plan = listOf(RoutineLog("p1", "r3", "2026-12-14", "18:00", "planned", 1), RoutineLog("p2", "r3", "2026-12-16", null, "planned", 1))
        val ev = AgendaItem("e1", "Overleg", Dates.at(day(14), 17 * 60, zone), Dates.at(day(14), 19 * 60, zone), false, "#123456")
        val out = Agenda.withRoutines(listOf(day(14) to listOf(ev)), 3, listOf(sport), plan, at(14, 9), zone)
        assertEquals(listOf(day(14), day(16)), out.map { it.first })
        assertEquals(listOf("Overleg", "Sporten"), out[0].second.map { it.title })
        assertEquals(Dates.at(day(14), 18 * 60, zone), out[0].second[1].start)
        assertTrue(out[1].second.single().allDay)
        assertEquals(WidgetLine.Kind.TASK, WidgetLine.of(out[1].second.single(), out[1].first, zone))
    }

    @Test fun `watch - rows with their second line in the phone's words`() {
        val logs = listOf(done("r1", 14, "08:00"), done("r2", 14, count = 3))
        val rows = Routines.widgetRows(Routines.overview(listOf(pills, water), logs, at(14, 9)))
        val list = WatchData.routines(rows, "vandaag", at(14, 9)) { d, t -> "$d van $t" }
        assertEquals(listOf("Pillen" to "✓ 08:00  20:00", "Water" to "3 van 8"), list.map { it.name to it.detail })
        assertEquals(listOf(false, true), list.map { it.count })
        // The icon takes the category's colour (Wim, 2026-12-14); none without one.
        val med = Routines.widgetRows(Routines.overview(listOf(pills.copy(category = "Medicatie"), water), logs, at(14, 9)))
        val tinted = WatchData.routines(med, "vandaag", at(14, 9), mapOf("Medicatie" to RoutineCat(color = "#e67c73"))) { d, t -> "$d van $t" }
        assertEquals(listOf("#e67c73", null), tinted.map { it.color })
        // A routine of a project's routine databases takes that project's colour when its category has
        // none of its own (Wim, 2026-12-16: the category's own colour wins), as on the phone.
        val mine = Routines.widgetRows(Routines.overview(listOf(pills.copy(category = "Medicatie", projectId = "p1"), water), logs, at(14, 9)))
        val own = WatchData.routines(mine, "vandaag", at(14, 9), mapOf("Medicatie" to RoutineCat()), listOf(Project("p1", "Thuis", "#33b679"))) { d, t -> "$d van $t" }
        assertEquals(listOf("#33b679", null), own.map { it.color })
        val tintedOwn = WatchData.routines(mine, "vandaag", at(14, 9), mapOf("Medicatie" to RoutineCat(color = "#e67c73")), listOf(Project("p1", "Thuis", "#33b679"))) { d, t -> "$d van $t" }
        assertEquals("#e67c73", tintedOwn.first().color)
        // How far each tick circle is filled: one of two moments, 3 of 8.
        assertEquals(listOf(0.5f, 3f / 8f), own.map { it.progress })
    }

    @Test fun `watch and widget - sections as the Routines tab, short line for several moments`() {
        val logs = listOf(done("r1", 14, "08:00"), done("r2", 14, count = 8))
        val sections = Routines.widgetSections(Routines.overview(listOf(pills, water, sport), logs, at(14, 9)))
        // Today, then the counted ones per day and week; finished ones last in their section.
        assertEquals(listOf("today" to listOf("Pillen"), "day" to listOf("Water"), "week" to listOf("Sporten")), sections.map { (k, rows) -> k to rows.map { it.routine.name } })
        val list = WatchData.routineSections(sections, "vandaag", at(14, 9)) { d, t -> "$d van $t" }
        assertEquals(listOf("today", "day", "week"), list.map { it.group })
        // Today's and the per-day ones are due; a weekly one only when its next time is due.
        assertEquals(listOf(true, true, true), list.map { it.due })
        val notYet = WatchData.routineSections(sections, "vandaag", at(14, 9), dueNow = { false }) { d, t -> "$d van $t" }
        assertEquals(listOf(true, true, false), notYet.map { it.due })
        // Several moments: the next one and how many are done, so it fits on one line.
        assertEquals("20:00 · 1 van 2", list[0].line)
        assertEquals("✓ 08:00  20:00", list[0].detail)
        // One moment or a counted one: the detail as it is.
        assertNull(list[1].line)
        val row = WidgetRoutine(pills, listOf(MomentState("08:00", "done"), MomentState("20:00", "skipped")), finished = true)
        assertEquals("2 van 2", Routines.rowLine(row, "vandaag", at(14, 21)) { d, t -> "$d van $t" })
        val late = WidgetRoutine(pills, listOf(MomentState("08:00", "missed"), MomentState("20:00", "open")))
        // The time a tick is about: the one missed, until the next one comes near.
        assertEquals("08:00 · 0 van 2", Routines.rowLine(late, "vandaag", at(14, 12)) { d, t -> "$d van $t" })
        assertEquals("20:00 · 0 van 2", Routines.rowLine(late, "vandaag", at(14, 19)) { d, t -> "$d van $t" })
        // No section left empty.
        assertEquals(listOf("day"), Routines.widgetSections(Routines.overview(listOf(water), logs, at(14, 9))).map { it.first })
    }

    @Test fun `week widget - routine moments on every day of the week, a planned routine's event left out`() {
        val zone = ZoneId.of("Europe/Brussels")
        val plan = listOf(RoutineLog("p1", "r3", "2026-12-13", "18:00", "planned", 1))
        val ev = AgendaItem("e1", "Overleg", Dates.at(day(13), 17 * 60, zone), Dates.at(day(13), 19 * 60, zone), false, "#123456")
        val out = Agenda.withRoutinesOn(mapOf(day(13) to listOf(ev), day(15) to emptyList()), listOf(sport), plan, at(14, 9), zone)
        assertEquals(listOf("Overleg", "Sporten"), out.getValue(day(13)).map { it.title })
        assertEquals("r3", out.getValue(day(13))[1].routine?.routine?.id)
        assertTrue(out.getValue(day(15)).isEmpty())
        assertEquals(mapOf(day(13) to listOf(ev)), Agenda.withRoutinesOn(mapOf(day(13) to listOf(ev)), emptyList(), plan, at(14, 9), zone))
    }

    @Test fun `widgets - with every routine category hidden, a planned routine's event stays out too`() {
        val zone = ZoneId.of("Europe/Brussels")
        val ev = AgendaItem("e1", "Overleg", Dates.at(day(14), 17 * 60, zone), Dates.at(day(14), 19 * 60, zone), false, "#123456")
        val planned = AgendaItem("e2", "Sporten", Dates.at(day(14), 18 * 60, zone), Dates.at(day(14), 19 * 60, zone), false, "#123456", event = CalEvent("c", "e2", "Sporten", start = 0, end = 1, routineId = "r3"))
        val onlyRoutine = AgendaItem("e3", "Sporten", Dates.at(day(15), 18 * 60, zone), Dates.at(day(15), 19 * 60, zone), false, "#123456", event = CalEvent("c", "e3", "Sporten", start = 0, end = 1, routineId = "r3"))
        val out = Agenda.withRoutines(listOf(day(14) to listOf(ev, planned), day(15) to listOf(onlyRoutine)), 3, emptyList(), emptyList(), at(14, 9), zone)
        assertEquals(listOf(day(14) to listOf(ev)), out)
        assertEquals(mapOf(day(14) to listOf(ev), day(15) to emptyList()), Agenda.withRoutinesOn(mapOf(day(14) to listOf(ev, planned), day(15) to listOf(onlyRoutine)), emptyList(), emptyList(), at(14, 9), zone))
    }

    @Test fun `settings - the routines databases are read and written, a missing one stays missing`() {
        val s = SettingsCodec.decode(jsonOf("routines" to mapOf("acct" to "1", "db" to "d1", "log" to "l1", "dbTitle" to "Routines")))
        assertEquals(RoutinesConf("1", "d1", "l1", "Routines", ""), s.routines)
        assertEquals("l1", SettingsCodec.encode(s).o("routines").s("log"))
        assertFalse(SettingsCodec.encode(SettingsCodec.decode(jsonOf())).containsKey("routines"))
        assertNull(SettingsCodec.decode(jsonOf("routines" to mapOf("acct" to "1"))).routines)
    }

    @Test fun `calendar - only planned moments, Altijd inplannen ones, and ones planned at their own time`() {
        val always = Routines.normalize(Routine(id = "r4", name = "Pillen", times = listOf("08:00"), always = true))
        fun plan(routine: String, d: Int, time: String?, state: String = "planned") = RoutineLog("p$routine$d$time", routine, "2026-12-%02d".format(d), time, state, 1)
        val logs = listOf(
            done("r1", 14, "08:00"),
            plan("r1", 14, "19:30"),
            plan("r3", 14, "18:00"),
            plan("r2", 14, "10:00", "done"),
            plan("r3", 12, "18:00"),
        )
        val now = at(14, 9)
        val list = Routines.calendarMoments(listOf(pills, water, sport, always), logs, day(14), now)
        assertEquals(listOf(Triple("r4", "08:00", "missed"), Triple("r3", "18:00", "planned"), Triple("r1", "19:30", "planned")), list.map { Triple(it.routine.id, it.time, it.state) })
        assertEquals(listOf("missed"), Routines.calendarMoments(listOf(sport), logs, day(12), now).map { it.state })
        assertEquals(emptyList<CalMoment>(), Routines.calendarMoments(listOf(always.copy(paused = true)), emptyList(), day(14), now))
    }

    @Test
    fun `reminders - open and planned moments with a time, again every 30 minutes for the rest of the day with Blijven herinneren`() {
        val zone = ZoneId.of("Europe/Brussels")
        val keep = Routines.normalize(Routine(id = "r5", name = "Medicatie", times = listOf("20:00"), keep = true))
        val quiet = Routines.normalize(Routine(id = "r6", name = "Stil", times = listOf("10:00"), remind = false))
        val plan = RoutineLog("p1", "r3", "2026-12-14", "18:00", "planned", 1)
        val logs = listOf(done("r1", 14, "08:00"), plan)
        val now = at(14, 9)
        val list = Routines.reminders(listOf(pills, water, sport, keep, quiet, keep.copy(id = "r7", paused = true)), logs, now, zone)
        val shown = list.map { "${it.routine.id} ${it.day} ${it.time} " + java.time.Instant.ofEpochMilli(it.at).atZone(zone).toLocalTime() }
        assertEquals(
            listOf(
                "r3 2026-12-14 18:00 18:00",
                "r5 2026-12-14 20:00 20:00",
                "r1 2026-12-14 20:00 20:00",
                "r2 2026-12-14 20:00 20:00",
                "r5 2026-12-14 20:00 20:30",
                "r5 2026-12-14 20:00 21:00",
                "r5 2026-12-14 20:00 21:30",
                "r5 2026-12-14 20:00 22:00",
                "r5 2026-12-14 20:00 22:30",
                "r5 2026-12-14 20:00 23:00",
                "r5 2026-12-14 20:00 23:30",
                "r1 2026-12-15 08:00 08:00",
            ),
            shown,
        )
        // Done: its reminders are gone once the list is built again.
        assertTrue(Routines.reminders(listOf(keep), listOf(done("r5", 14, "20:00")), now, zone).none { it.day == "2026-12-14" })
    }

    @Test
    fun `Blijven herinneren - an open moment repeats until the next open moment of the day takes over`() {
        val zone = ZoneId.of("Europe/Brussels")
        val twice = Routines.normalize(Routine(id = "r8", name = "Pillen", times = listOf("21:00", "22:00"), keep = true))
        fun shown(logs: List<RoutineLog>) = Routines.reminders(listOf(twice), logs, at(14, 20), zone, 6 * 3_600_000L)
            .map { "${it.time} " + java.time.Instant.ofEpochMilli(it.at).atZone(zone).toLocalTime() }
        // 22:00 is done, so 21:00 keeps reminding until midnight.
        assertEquals(listOf("21:00 21:00", "21:00 21:30", "21:00 22:00", "21:00 22:30", "21:00 23:00", "21:00 23:30"), shown(listOf(done("r8", 14, "22:00"))))
        assertEquals(listOf("21:00 21:00", "21:00 21:30", "22:00 22:00", "22:00 22:30", "22:00 23:00", "22:00 23:30"), shown(emptyList()))
    }

    @Test
    fun `Blijven herinneren - a moment keeps reminding after it counts as missed, until midnight or done`() {
        val zone = ZoneId.of("Europe/Brussels")
        val keep = Routines.normalize(Routine(id = "r5", name = "Medicatie", times = listOf("20:00"), keep = true))
        fun times(r: Routine, logs: List<RoutineLog> = emptyList(), h: Long = 6) = Routines.reminders(listOf(r), logs, at(14, 21, 10), zone, h * 3_600_000L)
            .map { "${it.time} " + java.time.Instant.ofEpochMilli(it.at).atZone(zone).toLocalTime() }
        // Planned again at 21:10 (more than an hour after 20:00): the repeats go on.
        assertEquals(listOf("20:00 21:30", "20:00 22:00", "20:00 22:30", "20:00 23:00", "20:00 23:30"), times(keep))
        assertEquals(emptyList<String>(), times(keep, listOf(done("r5", 14, "20:00"))))
        // Without Blijven herinneren nothing comes once its time passed.
        assertEquals(emptyList<String>(), times(keep.copy(keep = false)))
        // A missed moment of an earlier time stops where the next time of the day takes over.
        val twice = Routines.normalize(Routine(id = "r8", name = "Pillen", times = listOf("08:00", "20:00"), keep = true))
        assertEquals(listOf("20:00 21:30", "20:00 22:00", "20:00 22:30", "20:00 23:00", "20:00 23:30"), times(twice, h = 3))
    }

    @Test fun `count routines - one reminder on the last day of the period, only when behind`() {
        // 2026-12-14 is a Monday; the week (from Monday) ends on Sunday 20 December.
        assertEquals("20:00", Routines.COUNT_REMIND_AT)
        assertEquals("20:00", Routines.countBehind(water, day(14), listOf(done("r2", 14, count = 2))))
        assertEquals(6, Routines.countLeft(water, day(14), listOf(done("r2", 14, count = 2))))
        assertNull(Routines.countBehind(water, day(14), listOf(done("r2", 14, count = 8))))
        assertNull(Routines.countBehind(water.copy(remind = false), day(14), emptyList()))
        assertNull(Routines.countBehind(water.copy(paused = true), day(14), emptyList()))
        assertEquals("21:30", Routines.countBehind(water.copy(times = listOf("21:30")), day(14), emptyList()))
        assertNull(Routines.countBehind(sport, day(14), emptyList()))
        assertEquals("20:00", Routines.countBehind(sport, day(20), listOf(done("r3", 15))))
        assertEquals(2, Routines.countLeft(sport, day(20), listOf(done("r3", 15))))
        // Week starting on Sunday: Saturday is its last day.
        assertEquals("20:00", Routines.countBehind(sport, day(19), emptyList(), 7))
        assertNull(Routines.countBehind(sport, day(20), emptyList(), 7))
        val month = Routines.normalize(Routine(id = "r8", name = "Bellen", repeat = "count", count = 2, period = "month"))
        assertNull(Routines.countBehind(month, day(30), emptyList()))
        assertEquals("20:00", Routines.countBehind(month, day(31), emptyList()))
        val zone = ZoneId.of("Europe/Brussels")
        val list = Routines.reminders(listOf(sport), emptyList(), at(20, 9), zone)
        assertEquals(listOf(Triple("rt:r3:2026-12-20:20:00:c", true, 3)), list.map { Triple(it.id, it.count, it.left) })
        // As a notification: "Nog 3 te gaan" with +1 and Later; the id still names the moment.
        val r = Reminders.routines(list, zone).single()
        assertTrue(Reminders.isCount(r))
        assertEquals(3, r.hours)
        assertEquals(Triple("r3", "2026-12-20", "20:00"), Reminders.routineMoment(r.id))
        assertEquals(listOf(QuickAction.ADD, QuickAction.SNOOZE), QuickActions.of(ReminderKind.ROUTINE, count = true))
        assertEquals(listOf(QuickAction.DONE, QuickAction.SNOOZE, QuickAction.SKIP), QuickActions.of(ReminderKind.ROUTINE))
    }

    @Test fun `a routine's planning card lists its planned moments from today, soonest first, at most five`() {
        fun plan(d: Int, time: String?, routine: String = "r1", state: String = "planned") =
            RoutineLog("p$d$time$routine", routine, "2026-12-%02d".format(d), time, state, 1)
        val logs = listOf(plan(16, "09:00"), plan(13, "09:00"), plan(14, null), plan(14, "07:00"), plan(15, "08:00", "r2"), plan(15, "08:00", "r1", "done"), plan(17, null), plan(18, null), plan(19, null))
        val list = Routines.plannedAhead(pills, logs, day(14))
        assertEquals(listOf("2026-12-14" to null, "2026-12-14" to "07:00", "2026-12-16" to "09:00", "2026-12-17" to null, "2026-12-18" to null), list.map { it.day to it.time })
        assertEquals("planned", list[0].state)
        assertEquals(pills, list[0].routine)
        assertEquals("p14nullr1", list[0].log?.id)
        assertEquals(1, Routines.plannedAhead(pills, logs, day(14), max = 1).size)
    }

    @Test fun `a routine with nothing left in its period leaves the calendar's list`() {
        fun log(routine: String, d: Int, time: String?, state: String = "done", count: Int = 1) = RoutineLog("$routine$d$time$state", routine, "2026-12-$d", time, state, count)
        // Pills at 08:00 and 20:00: only after the last one, a skipped one counts too, and tomorrow it is back.
        assertFalse(Routines.finishedNow(pills, listOf(log("r1", 14, "08:00")), at(14, 10)))
        assertTrue(Routines.finishedNow(pills, listOf(log("r1", 14, "08:00"), log("r1", 14, "20:00", "skipped")), at(14, 10)))
        assertFalse(Routines.finishedNow(pills, listOf(log("r1", 14, "08:00"), log("r1", 14, "20:00", "planned")), at(14, 10)))
        assertFalse(Routines.finishedNow(pills, listOf(log("r1", 14, "08:00"), log("r1", 14, "20:00")), at(15, 7)))
        // Not due today: it stays, to plan.
        val mondays = Routines.normalize(Routine(id = "r1", name = "Pillen", repeat = "days", days = listOf(1), times = listOf("08:00")))
        assertFalse(Routines.finishedNow(mondays, emptyList(), at(16, 8)))
        // 3 times a week (14 December 2026 is a Monday): gone once the target is met, back the next week.
        assertFalse(Routines.finishedNow(sport, listOf(log("r3", 14, null), log("r3", 15, null)), at(15, 10)))
        val met = listOf(log("r3", 14, null), log("r3", 15, null, count = 2))
        assertTrue(Routines.finishedNow(sport, met, at(15, 10)))
        assertFalse(Routines.finishedNow(sport, met, at(21, 10)))
        assertFalse(Routines.finishedNow(sport, listOf(log("r3", 14, null), log("r3", 15, null), log("r3", 17, null, "planned")), at(15, 10)))
    }

    @Test fun `a widget row opens its routine, with the moment it shows`() {
        val planned = RoutineLog("p1", "r1", "2026-12-15", "09:30", "planned", 1)
        val m = Routines.calendarMoments(listOf(pills), listOf(planned), day(15), at(14, 10)).single()
        assertEquals("routine:r1", Routines.openTarget(pills))
        assertEquals("routine:r1/2026-12-15/09:30", Routines.openTarget(pills, m))
        val (r, back) = Routines.fromTarget("r1/2026-12-15/09:30", listOf(pills), listOf(planned), at(14, 10))!!
        assertEquals(pills, r)
        assertEquals(m, back)
        assertEquals(pills to null, Routines.fromTarget("r1", listOf(pills), emptyList(), at(14, 10)))
        // A moment no longer in the calendar: only the routine.
        assertEquals(pills to null, Routines.fromTarget("r1/2026-12-15/09:30", listOf(pills), emptyList(), at(14, 10)))
        assertNull(Routines.fromTarget("gone", listOf(pills), emptyList(), at(14, 10)))
    }

    @Test fun `a category goes to Notion only when the database has the column, and back`() {
        val r = Routines.normalize(Routine(id = "r1", name = "Pil", category = "  Medicatie "))
        assertEquals("Medicatie", r.category)
        assertFalse(Routines.props(r).containsKey("Categorie"))
        val props = Routines.props(r, catColumn = true)
        assertEquals("Medicatie", props.o("Categorie")!!.o("select")!!.s("name"))
        assertEquals(kotlinx.serialization.json.JsonNull, Routines.props(r.copy(category = ""), catColumn = true).o("Categorie")!!["select"])
        assertEquals("Medicatie", Routines.fromPage(jsonOf("id" to "r1", "properties" to asRead(props))).category)
        assertEquals("", Routines.fromPage(jsonOf("id" to "r1", "properties" to JsonObject(emptyMap()))).category)
    }

    @Test fun `the Routines filter hides categories and paused routines, categories sort by name`() {
        val list = listOf(
            Routines.normalize(Routine(id = "a", name = "A", category = "Planten")),
            Routines.normalize(Routine(id = "b", name = "B", category = "Medicatie")),
            Routines.normalize(Routine(id = "c", name = "C")),
            Routines.normalize(Routine(id = "d", name = "D", category = "Medicatie", paused = true)),
        )
        assertEquals(listOf("Medicatie", "Planten"), Routines.categories(list))
        fun ids(f: RoutinesFilter) = Routines.filter(list, f).map { it.id }
        assertEquals(listOf("a", "b", "c", "d"), ids(RoutinesFilter()))
        assertEquals(listOf("a", "c"), ids(RoutinesFilter(hidden = setOf("Medicatie"))))
        assertEquals(listOf("a", "b", "d"), ids(RoutinesFilter(hidden = setOf(""))))
        assertEquals(listOf("a", "b", "c"), ids(RoutinesFilter(paused = false)))
        assertFalse(RoutinesFilter().on)
        assertNull(RoutinesFilter().encode())
        val f = RoutinesFilter(setOf("Medicatie", ""), paused = false)
        assertTrue(f.on)
        assertEquals(f, RoutinesFilter.decode(f.encode()))
        assertEquals(RoutinesFilter(), RoutinesFilter.decode(null))
    }

    @Test fun `grouped by category - categories by name, then without one, then paused`() {
        val list = listOf(
            Routines.normalize(Routine(id = "a", name = "Water", category = "Planten", repeat = "count", count = 2, period = "week")),
            Routines.normalize(Routine(id = "b", name = "Pil", category = "Medicatie", times = listOf("08:00"))),
            Routines.normalize(Routine(id = "c", name = "Backup", times = listOf("20:00"))),
            Routines.normalize(Routine(id = "d", name = "Oud", paused = true)),
        )
        val secs = Routines.categorySections(Routines.overview(list, emptyList(), at(14, 7)))
        assertEquals(listOf("Medicatie", "Planten", "", null), secs.map { it.category })
        assertEquals(listOf(TodayRoutine::class, CountRoutine::class, TodayRoutine::class, Routine::class), secs.map { it.items.single()::class })
    }

    @Test fun `supply - decimals per tick-off, a pack, one warning (count left wins over days)`() {
        assertNull(Routines.normalizeSupply(null))
        assertNull(Routines.normalizeSupply(Supply(Double.NaN)))
        assertEquals(Supply(111.0, "pil(len)", 1.5, 28.0, null, 7), Routines.normalizeSupply(Supply(111.0, " pil(len) ", 1.5, 28.0, null, 7)))
        val s = Routines.normalizeSupply(Supply(5.0, per = 0.0, pack = -1.0, warnLeft = 3.0, warnDays = 7))!!
        assertEquals(1.0, s.per, 0.0)
        assertNull(s.pack)
        assertEquals(3.0, s.warnLeft!!, 0.0)
        assertNull(s.warnDays)
    }

    @Test fun `supply - a tick-off uses per for each count, undo or skip gives it back, past days never change it`() {
        val sert = Routines.normalize(Routine(id = "s", name = "Sertraline", times = listOf("08:00"), supply = Supply(111.0, per = 1.5)))
        val today = "2026-12-14"
        val entry = RoutineLog("x", "s", today, "08:00", "done", 1)
        assertEquals(-1.5, Routines.stockDelta(sert, null, entry, today), 0.0)
        assertEquals(1.5, Routines.stockDelta(sert, entry, null, today), 0.0)
        assertEquals(1.5, Routines.stockDelta(sert, entry, entry.copy(state = "skipped"), today), 0.0)
        assertEquals(0.0, Routines.stockDelta(sert, null, entry.copy(state = "skipped"), today), 0.0)
        assertEquals(-1.5, Routines.stockDelta(sert, entry.copy(count = 2), entry.copy(count = 3), today), 0.0)
        assertEquals(0.0, Routines.stockDelta(sert, null, entry.copy(day = "2026-12-13"), today), 0.0)
        assertEquals(0.0, Routines.stockDelta(pills, null, entry, today), 0.0)
    }

    @Test fun `supply - days left from the schedule, low at the warning or when gone, Aangevuld adds a pack`() {
        fun r(supply: Supply?) = Routines.normalize(Routine(id = "x", name = "X", times = listOf("08:00", "20:00"), supply = supply))
        assertEquals(2.0, Routines.usesPerDay(r(null)), 0.0)
        assertEquals(3 / 7.0, Routines.usesPerDay(Routines.normalize(Routine(repeat = "count", count = 3, period = "week"))), 1e-9)
        assertEquals(7, Routines.daysLeft(r(Supply(21.0, per = 1.5))))
        assertNull(Routines.daysLeft(r(null)))
        assertTrue(Routines.supplyLow(r(Supply(21.0, per = 1.5, warnDays = 7))))
        assertFalse(Routines.supplyLow(r(Supply(30.0, per = 1.5, warnDays = 7))))
        assertTrue(Routines.supplyLow(r(Supply(5.0, warnLeft = 5.0))))
        assertFalse(Routines.supplyLow(r(Supply(6.0, warnLeft = 5.0))))
        assertTrue(Routines.supplyLow(r(Supply(0.0))))
        assertFalse(Routines.supplyLow(r(Supply(3.0))))
        assertEquals(30.5, Routines.restocked(r(Supply(2.5, pack = 28.0)))!!, 0.0)
        assertNull(Routines.restocked(r(Supply(2.5))))
        assertEquals("1.5", Routines.formatStock(1.5, java.util.Locale.ENGLISH))
        assertEquals("6", Routines.formatStock(6.0, java.util.Locale.forLanguageTag("nl")))
    }

    @Test fun `supply - Notion columns in the database language, read back from a page`() {
        val db = Routines.supplyDbProps()
        assertTrue(db.containsKey("Voorraad") && db.containsKey("Eenheid"))
        val r = Routines.normalize(Routine(id = "p1", name = "Sertraline", times = listOf("08:00"), supply = Supply(111.0, "pil(len)", 1.5)))
        val page = jsonOf("id" to "p1", "url" to "u", "properties" to asRead(Routines.props(r, supplyColumns = true)))
        assertTrue(Routines.hasSupplyColumns(page))
        assertEquals(r.copy(url = "u"), Routines.fromPage(page))
        // Without the columns a routine keeps none.
        assertNull(Routines.fromPage(jsonOf("id" to "p1", "properties" to asRead(Routines.props(r)))).supply)
        fun schema(props: JsonObject) = props.map { (name, conf) -> name to (conf as JsonObject).keys.first() }
        assertEquals(emptyList<String>(), Routines.missingProps(false, schema(Routines.routinesDbProps()).filter { it.first !in RoutineNames.NL.props.supply }))
        // Databases made before the length column existed (routines made then had none) stay usable.
        assertEquals(emptyList<String>(), Routines.missingProps(false, schema(Routines.routinesDbProps()).filter { it.first != RoutineNames.NL.props.minutes }))
    }

    @Test fun `supply - a low supply reminds once a day, at the first time, even without Herinneren`() {
        val zone = ZoneId.of("Europe/Brussels")
        val low = Routines.normalize(Routine(id = "l", name = "Low", times = listOf("08:00"), remind = false, supply = Supply(2.0, warnLeft = 5.0)))
        val count = Routines.normalize(Routine(id = "c", name = "C", repeat = "count", count = 2, period = "day", remind = false, supply = Supply(0.0)))
        val list = Routines.reminders(listOf(low, count, low.copy(id = "p", paused = true)), emptyList(), at(14, 7), zone).filter { it.supply }
        assertEquals(listOf(listOf("l", "2026-12-14", "08:00"), listOf("c", "2026-12-14", Routines.SUPPLY_REMIND_AT)), list.map { listOf(it.routine.id, it.day, it.time) })
        assertTrue(list.all { it.id.endsWith(":s") })
    }

    @Test
    fun `countDue - the times of a count routine are spread over its period, not all at its end`() {
        val gym = Routines.normalize(Routine(id = "g1", name = "Fitness", repeat = "count", count = 2, period = "week"))
        fun d(n: Int) = LocalDate.of(2026, 12, n)
        // Week of Monday 14 December: 2 per week are due on Monday and Thursday.
        assertEquals(d(14), Routines.countDue(gym, emptyList(), d(14)))
        assertEquals(d(17), Routines.countDue(gym, listOf(done("g1", 14)), d(15)))
        assertFalse(Routines.countDueNow(gym, listOf(done("g1", 14)), d(16)))
        assertTrue(Routines.countDueNow(gym, listOf(done("g1", 14)), d(17)))
        // Behind (nothing done by Saturday): due at once; the target reached: nothing due.
        assertTrue(Routines.countDueNow(gym, emptyList(), d(19)))
        assertNull(Routines.countDue(gym, listOf(done("g1", 14), done("g1", 17)), d(18)))
        // A time planned from today on counts as covered; one planned on a past day does not.
        fun planned(n: Int) = RoutineLog("p$n", "g1", "2026-12-$n", null, "planned", 1)
        assertEquals(d(17), Routines.countDue(gym, listOf(planned(18)), d(15)))
        assertEquals(d(14), Routines.countDue(gym, listOf(planned(14)), d(15)))
        // The week start follows the setting (Sunday 13 December).
        assertEquals(d(16), Routines.countDue(gym, listOf(done("g1", 13)), d(14), 7))
        // 3 per week: days 1, 3 and 5; 4 per month (31 days): the 1st, 8th, 16th and 24th.
        val three = Routines.normalize(Routine(id = "g3", name = "Lopen", repeat = "count", count = 3, period = "week"))
        assertEquals(d(18), Routines.countDue(three, listOf(done("g3", 14), done("g3", 15)), d(15)))
        val month = Routines.normalize(Routine(id = "m4", name = "Plantjes", repeat = "count", count = 4, period = "month"))
        assertEquals(d(24), Routines.countDue(month, listOf(done("m4", 1), done("m4", 2), done("m4", 3)), d(10)))
        // Not a count routine: never.
        assertNull(Routines.countDue(pills, emptyList(), d(14)))
    }

    @Test
    fun `nextDue - the first day after today a routine is due again`() {
        fun d(n: Int) = LocalDate.of(2026, 12, n)
        fun next(r: Routine) = Routines.nextDue(Routines.normalize(r.copy(id = "n", name = "n")), d(14)) // a Monday
        assertEquals(d(15), next(Routine(repeat = "daily")))
        assertEquals(d(17), next(Routine(repeat = "days", days = listOf(1, 4))))
        assertEquals(d(21), next(Routine(repeat = "days", days = listOf(1))))
        assertEquals(LocalDate.of(2027, 1, 12), next(Routine(repeat = "every", every = 30, from = "2026-12-13")))
        assertEquals(d(15), next(Routine(repeat = "every", every = 3, from = "2026-12-12")))
        assertEquals(d(20), next(Routine(repeat = "every", every = 3, from = "2026-12-20")))
        assertNull(next(Routine(repeat = "daily", paused = true)))
        assertNull(next(Routine(repeat = "count", count = 2, period = "week")))
    }

    @Test
    fun `planSections - the routines beside the calendar follow the grouping`() {
        val plants = Routines.normalize(Routine(id = "r9", name = "Planten", times = listOf("18:00"), repeat = "days", days = listOf(3), category = "Huis"))
        val vit = Routines.normalize(Routine(id = "r10", name = "Vitamines", times = listOf("09:00"), category = "Gezondheid"))
        val off = Routines.normalize(Routine(id = "r11", name = "Weg", times = listOf("10:00"), paused = true))
        val list = listOf(pills, water, sport, plants, vit, off)
        val now = at(14, 7) // a Monday: Planten (Wednesday) is not due today
        fun show(secs: List<PlanSection>) = secs.map { s -> (if (s.kind == "category") s.category!!.ifEmpty { "-" } else s.kind) + ": " + s.routines.joinToString(", ") { it.name } }
        // Sporten (3 per week) is due on Monday, its first time.
        assertEquals(listOf("today: Pillen, Vitamines, Sporten", "day: Water", "other: Planten"), show(Routines.planSections(list, emptyList(), false, now)))
        // Done once on Monday: the next time is due on Wednesday, so Tuesday it waits under Deze week.
        assertEquals(listOf("today: Pillen, Vitamines", "day: Water", "week: Sporten", "other: Planten"), show(Routines.planSections(list, listOf(done("r3", 14)), false, at(15, 7))))
        assertEquals(listOf("Gezondheid: Vitamines", "Huis: Planten", "-: Pillen, Sporten, Water"), show(Routines.planSections(list, emptyList(), true, now)))
    }

    @Test
    fun `plannedNow - planned in the current period`() {
        val now = at(14, 7)
        fun plan(routine: String, d: Int, time: String? = "10:00") = RoutineLog("p$routine$d", routine, "2026-12-$d", time, "planned", 1)
        assertEquals(false, Routines.plannedNow(pills, emptyList(), now))
        assertEquals(true, Routines.plannedNow(pills, listOf(plan("r1", 14)), now))
        assertEquals(false, Routines.plannedNow(pills, listOf(plan("r1", 15)), now))
        assertEquals(true, Routines.plannedNow(pills.copy(always = true), emptyList(), now))
        // Sporten (per week, Monday 14 to Sunday 20): a page Ingepland on Friday counts this week.
        assertEquals(true, Routines.plannedNow(sport, listOf(plan("r3", 18, null)), now))
        assertEquals(false, Routines.plannedNow(sport, listOf(plan("r3", 21, null)), now))
    }

    @Test fun `widget row - a missed moment has no mark, the line turns late instead`() {
        val row = WidgetRoutine(pills, listOf(MomentState("08:00", "done"), MomentState("18:30", "missed"), MomentState("22:00", "open")))
        assertEquals("✓ 08:00  18:30  22:00", Routines.rowDetail(row, "Vandaag") { d, t -> "$d van $t" })
        assertEquals(true, Routines.rowLate(row))
        assertEquals(false, Routines.rowLate(row.copy(states = listOf(MomentState("08:00", "skipped"), MomentState("20:00", "open")))))
        assertEquals(false, Routines.rowLate(row.copy(finished = true)))
    }

    @Test fun `names sort the way people read them, not by character code`() {
        val names = listOf("Zeta", "apple", "École", "Werk", "eten")
        val routines = names.mapIndexed { i, n -> Routines.normalize(Routine(id = "r$i", name = n, times = listOf("08:00"))) }
        assertEquals(listOf("apple", "École", "eten", "Werk", "Zeta"), Routines.sorted(routines, RoutineOrder()).map { it.name })
        assertEquals(listOf("apple", "École", "eten", "Werk", "Zeta", ""), (names + "").sortedWith(Routines.categoryRank(RoutineOrder())))
    }

    @Test fun `the user's order of routines and categories, the rest by name, no category last`() {
        val a = Routines.normalize(Routine(id = "aa-1", name = "Alfa", times = listOf("08:00"), category = "Huis"))
        val b = Routines.normalize(Routine(id = "bb-2", name = "Beta", times = listOf("08:00"), category = "Medicatie"))
        val c = Routines.normalize(Routine(id = "cc-3", name = "Gamma", times = listOf("08:00")))
        val d = Routines.normalize(Routine(id = "dd-4", name = "Delta", repeat = "count", count = 2, period = "week", category = "Medicatie"))
        val order = RoutineOrder(listOf("cc3", "bb-2", "gone"), listOf("Medicatie", "weg"))
        assertEquals(listOf("Gamma", "Beta", "Alfa", "Delta"), Routines.sorted(listOf(a, b, c, d), order).map { it.name })
        assertEquals(listOf("Alfa", "Beta", "Delta", "Gamma"), Routines.sorted(listOf(d, c, b, a), RoutineOrder()).map { it.name })
        assertEquals(listOf("Medicatie", "Huis", ""), listOf("", "Huis", "Medicatie").sortedWith(Routines.categoryRank(order)))
        assertEquals(listOf("Medicatie", "Huis"), Routines.categories(listOf(a, b, c), order))
        val now = at(14, 7)
        assertEquals(listOf("Gamma", "Beta", "Alfa"), Routines.overview(listOf(a, b, c, d), emptyList(), now, 1, order).today.map { it.routine.name })
        assertEquals(listOf("Medicatie", "Huis", ""), Routines.categorySections(Routines.overview(listOf(a, b, c, d), emptyList(), now, 1, order), order).map { it.category })
        assertEquals(
            listOf("Medicatie: Beta, Delta", "Huis: Alfa", ": Gamma"),
            Routines.planSections(listOf(a, b, c, d), emptyList(), true, now, 1, order).map { "${it.category}: ${it.routines.joinToString(", ") { r -> r.name }}" },
        )
        assertEquals(listOf(listOf("Gamma", "Beta", "Alfa", "Delta")), Routines.orderGroups(listOf(a, b, c, d), order, false).map { g -> g.routines.map { it.name } })
        val groups = Routines.orderGroups(listOf(a, b, c, d), order, true)
        assertEquals(listOf("Medicatie", "Huis", ""), groups.map { it.category })
        val moved = Routines.moveInGroups(groups, 0, 1, 0)
        assertEquals(listOf("Delta", "Beta", "Alfa", "Gamma"), moved.map { it.name })
        assertEquals(listOf("dd4", "bb2", "aa1", "cc3"), Routines.orderIds(moved))
        assertEquals(listOf("Beta", "Delta", "Alfa", "Gamma"), Routines.moveInGroups(groups, 0, 5, 0).map { it.name })
    }

    @Test fun `the routine and category order are kept in the synced settings and only written once set`() {
        val doc = JsonObject(mapOf(
            "routineOrder" to JsonArray(listOf(JsonPrimitive("a"), JsonPrimitive(1), JsonPrimitive("b"))),
            "routineCatOrder" to JsonArray(listOf(JsonPrimitive("Huis"), JsonPrimitive(""), JsonPrimitive("Medicatie"))),
        ))
        val s = SettingsCodec.decode(doc)
        assertEquals(listOf("a", "b"), s.routineOrder)
        assertEquals(listOf("Huis", "Medicatie"), s.routineCatOrder)
        assertEquals(RoutineOrder(listOf("a", "b"), listOf("Huis", "Medicatie")), RoutineOrder.of(SettingsCodec.decode(SettingsCodec.encode(s))))
        assertFalse("routineOrder" in SettingsCodec.encode(PlannerSettings()))
        assertFalse("routineCatOrder" in SettingsCodec.encode(PlannerSettings()))
    }

    @Test fun `the Planning card holds several moments - removed or cleared ones leave, changed ones move, added ones are planned`() {
        val d = { n: Int -> LocalDate.of(2026, 12, n) }
        val m1 = CalMoment("rt:a", "2026-12-16", pills, "11:00", "planned", null)
        val m2 = CalMoment("rt:b", "2026-12-18", pills, null, "planned", null)
        val m3 = CalMoment("rt:c", "2026-12-19", pills, "09:00", "planned", null)
        val start = listOf(
            RoutinePlanRow("a", m1, PlanFields(d(16), 660, 750), false),
            RoutinePlanRow("b", m2, PlanFields(d(18), null, null), false),
            RoutinePlanRow("c", m3, PlanFields(d(19), 540, null), false),
        )
        // Nothing touched: nothing to do (free on a whole-day moment doesn't count).
        assertEquals(emptyList<RoutinePlanChange>(), Routines.planChanges(start, start.mapIndexed { i, r -> if (i == 1) r.copy(free = true) else r }))
        val ops = Routines.planChanges(start, listOf(
            RoutinePlanRow("a", m1, PlanFields(d(17), 660, 750), false),
            RoutinePlanRow("c", m3, PlanFields(null, null, null), false),
            RoutinePlanRow("n1", null, PlanFields(d(20), 1080, 1140), true),
            RoutinePlanRow("n2", null, PlanFields(null, null, null), false),
        ))
        assertEquals(
            listOf(
                RoutinePlanChange("move", m1, PlanFields(d(17), 660, 750), false),
                RoutinePlanChange("unplan", m2),
                RoutinePlanChange("unplan", m3),
                RoutinePlanChange("plan", null, PlanFields(d(20), 1080, 1140), true),
            ),
            ops,
        )
        // Only busy/free changed on a timed moment: it moves to the same time with the new choice.
        assertEquals(listOf(RoutinePlanChange("move", m1, start[0].plan, true)), Routines.planChanges(listOf(start[0]), listOf(start[0].copy(free = true))))
    }

    @Test fun `Wissen on a Planning row - several rows lose that row, the only row is emptied and leaves the calendar on Opslaan`() {
        val d = { n: Int -> LocalDate.of(2026, 12, n) }
        val m1 = CalMoment("rt:a", "2026-12-16", pills, "11:00", "planned", null)
        val m2 = CalMoment("rt:b", "2026-12-18", pills, null, "planned", null)
        val a = RoutinePlanRow("a", m1, PlanFields(d(16), 660, 750), false)
        val b = RoutinePlanRow("b", m2, PlanFields(d(18), null, null), true)
        assertEquals(listOf(b), Routines.clearPlanRow(listOf(a, b), 0))
        val only = Routines.clearPlanRow(listOf(a), 0)
        assertEquals(listOf(a.copy(plan = PlanFields(null, null, null))), only)
        assertEquals(listOf(RoutinePlanChange("unplan", m1)), Routines.planChanges(listOf(a), only))
    }

    @Test fun `a load keeps the tick-offs that wait in the offline queue`() {
        val loaded = listOf(RoutineLog("p1", "r1", "2026-12-14", "08:00"))
        val shown = listOf(RoutineLog("local-1", "r1", "2026-12-14", "20:00"), RoutineLog("p0", "r1", "2026-12-13", "08:00"))
        assertEquals(listOf("local-1", "p1"), Routines.keepWaitingLogs(loaded, shown) { it.startsWith("local-") }.map { it.id })
        assertEquals(loaded, Routines.keepWaitingLogs(loaded, emptyList()) { true })
    }

    @Test
    fun `the tick circle fills per moment or per +1`() {
        val noon = java.time.LocalDateTime.of(2026, 12, 14, 12, 0)
        val half = Routines.tickState(pills, listOf(done("r1", 14, "08:00")), noon)
        assertEquals(0.5f, half.progress)
        assertTrue(half.canTick && half.canSkip && !half.done && !half.count)
        val all = Routines.tickState(pills, listOf(done("r1", 14, "08:00"), done("r1", 14, "20:00", state = "skipped")), noon)
        assertTrue(all.done && !all.canTick && !all.skipped)
        // Everything skipped is no check but a cross (Wim, 2026-12-27).
        assertTrue(Routines.tickState(pills, listOf(done("r1", 14, "08:00", state = "skipped"), done("r1", 14, "20:00", state = "skipped")), noon).skipped)
        val water2 = Routines.tickState(water, listOf(done("r2", 14, null, count = 2)), noon)
        assertEquals(0.25f, water2.progress)
        assertTrue(water2.count && water2.canTick && !water2.canSkip)
        assertFalse(Routines.tickState(pills.copy(paused = true), emptyList(), noon).canTick)
    }

    // Wim, 2026-12-20: a planned routine whose moment passed undone is no overdue item: no red. Being past fades nothing (Wim, 2026-12-29).
    @Test
    fun `only a done or skipped moment is lighter in the calendar, not a missed one`() {
        assertFalse(Routines.calendarSettled("missed"))
        assertTrue(Routines.calendarSettled("done"))
        assertTrue(Routines.calendarSettled("skipped"))
        assertFalse(Routines.calendarSettled("planned"))
        assertFalse(Routines.calendarSettled("open"))
    }

    @Test fun `a skipped moment leaves the rest of the day, and today never breaks the streak (audit 2026-12-23, round 8)`() {
        val logs = listOf(done("r1", 12, "08:00"), done("r1", 12, "20:00"), done("r1", 13, "08:00"), done("r1", 13, "20:00", state = "skipped"))
        assertEquals("done", Routines.dayState(pills, day(13), logs, at(14, 7)))
        assertEquals(2, Routines.streak(pills, logs, at(14, 7)))
        // 08:00 today is missed by now: yesterday's streak still stands.
        assertEquals(2, Routines.streak(pills, logs, at(14, 19)))
        assertEquals(0, Routines.streak(pills, logs, at(15, 7)))
    }

    @Test
    fun `a routine history is newest first, without planned moments, and Health Connect entries stay`() {
        fun log(id: String, day: Int, time: String, state: String = "done", hc: List<String> = emptyList(), routine: String = "r1") =
            RoutineLog(id, routine, "2026-12-$day", time, state, hc = hc)
        val logs = listOf(log("a", 22, "20:00"), log("b", 24, "08:00", "planned"), log("c", 23, "08:00", hc = listOf("x")), log("d", 23, "20:00"), log("e", 23, "20:00", routine = "r2"))
        assertEquals(listOf("d", "c", "a"), Routines.history(pills, logs).map { it.id })
        assertEquals(listOf("d"), Routines.history(pills, logs, 1).map { it.id })
        assertEquals(listOf(true, false, true), Routines.history(pills, logs).map(Routines::canDelete))
    }

    @Test
    fun `a message names the moment when a routine has several a day`() {
        assertEquals("${pills.name} 20:00", Routines.momentName(pills, "20:00"))
        assertEquals(pills.name, Routines.momentName(pills.copy(times = listOf("20:00")), "20:00"))
        assertEquals(water.name, Routines.momentName(water, null))
        val noon = java.time.LocalDateTime.of(2026, 12, 14, 12, 0)
        assertEquals("20:00", Routines.nextToday(pills, listOf(done("r1", 14, "08:00")), noon)?.time)
        assertNull(Routines.nextToday(water, emptyList(), noon))
    }

    // The figures of a routine's past, by the schedules it had then (Wim, 2026-12-29).
    private fun both(vararg days: Int) = days.flatMap { d -> listOf(done("r1", d, "08:00"), done("r1", d, "20:00")) }
    private fun changed(r: Routine, on: LocalDate, logs: List<RoutineLog> = emptyList(), change: (Routine) -> Routine): Routine {
        val next = Routines.normalize(change(r))
        return next.copy(history = Routines.historyAfter(r, next, logs, on))
    }

    private fun lines(r: Routine) = Routines.formatHistory(r.history).split('\n').filter { it.isNotEmpty() }

    @Test fun `past schedules survive the trip to their column and back - other text in it is left out`() {
        val text = listOf("< 2026-12-01: daily 08:00 20:00", "< 2026-12-05: days 1,3 08:00", "< 2026-12-08: every 3 2026-11-01 09:30 paused", "< 2026-12-10: count 3 week", "< 2026-12-11: daily paused").joinToString("\n")
        assertEquals(text, Routines.formatHistory(Routines.parseHistory(text)))
        assertEquals(listOf(PastSchedule("2026-12-02")), Routines.parseHistory("hello\n< 2026-12-01: sometimes\n\n< 2026-12-02: daily"))
        assertEquals(emptyList<PastSchedule>(), Routines.parseHistory(""))
    }

    @Test fun `a schedule is kept for the days before a change, a pause or the end of one, once a day`() {
        assertEquals(emptyList<String>(), lines(changed(pills, day(14)) { it.copy(name = "Pil", remind = false) }))
        val more = changed(pills, day(14)) { it.copy(times = listOf("08:00", "12:00", "20:00")) }
        assertEquals(listOf("< 2026-12-14: daily 08:00 20:00"), lines(more))
        val again = changed(more, day(14)) { it.copy(times = listOf("09:00")) }
        assertEquals(listOf("< 2026-12-14: daily 08:00 20:00"), lines(again))
        assertEquals(emptyList<String>(), lines(changed(again, day(14)) { it.copy(times = listOf("08:00", "20:00")) }))
        val paused = changed(more, day(16)) { it.copy(paused = true) }
        assertEquals(
            listOf("< 2026-12-14: daily 08:00 20:00", "< 2026-12-16: daily 08:00 12:00 20:00", "< 2026-12-20: daily 08:00 12:00 20:00 paused"),
            lines(changed(paused, day(20)) { it.copy(paused = false) }),
        )
        // Made today: there is no past yet.
        assertEquals(emptyList<String>(), lines(changed(pills.copy(created = "2026-12-14"), day(14)) { it.copy(times = emptyList()) }))
        // Paused by an app that didn't keep it: it ran up to the last time.
        assertEquals(
            listOf("< 2026-12-13: daily 08:00 20:00", "< 2026-12-20: daily 08:00 20:00 paused"),
            lines(changed(pills.copy(paused = true), day(20), both(12)) { it.copy(paused = false) }),
        )
        // Never more than a Notion text holds.
        val many = (0L until 80L).fold(pills) { r, i -> changed(r, LocalDate.of(2026, 6, 1).plusDays(i)) { it.copy(times = listOf(if (i % 2 == 0L) "09:00" else "08:00")) } }
        assertTrue(Routines.formatHistory(many.history).length <= 2000)
        assertTrue(many.history.size > 50)
    }

    @Test fun `a pause neither breaks the streak nor counts as missed`() {
        val logs = both(10, 11, 12, 21, 22)
        val paused = changed(pills, day(13), logs) { it.copy(paused = true) }
        val on = changed(paused, day(20), logs) { it.copy(paused = false) }
        assertEquals(3, Routines.streak(paused, logs, at(18, 10)))
        assertEquals(5, Routines.streak(on, logs, at(23, 7)))
        assertEquals(10 to 10, Routines.rate(on, logs, at(23, 7), 13))
        assertEquals(listOf("done", "done") + List(8) { "none" } + listOf("done", "done", "open"), Routines.grid(on, logs, at(23, 7)).takeLast(13).map { it.state })
        // Paused after the morning's: that one counts, the evening's wasn't missed.
        assertEquals(6, Routines.streak(on, logs + done("r1", 13, "08:00"), at(23, 7)))
        // Without the past schedules (an older app): as before, the pause breaks it.
        assertEquals(2, Routines.streak(on.copy(history = emptyList()), logs, at(23, 7)))
    }

    @Test fun `another schedule leaves the days before it as they were`() {
        val logs = both(10, 11, 12, 13)
        val more = changed(pills, day(13), logs) { it.copy(times = listOf("08:00", "12:00", "20:00")) }
        // The evening it changed counts by the old times: 12:00 wasn't missed.
        assertEquals(4, Routines.streak(more, logs, at(14, 7)))
        assertEquals(8 to 8, Routines.rate(more, logs, at(14, 7), 4))
        // Not finished that day by the old times either: the new ones count.
        assertEquals(0, Routines.streak(more, logs.dropLast(1), at(14, 7)))
        assertEquals(4, Routines.streak(changed(pills, day(13), logs) { it.copy(repeat = "days", days = listOf(1)) }, logs, at(14, 7)))
    }

    @Test fun `count routines - a pause and another target leave the weeks before as they were`() {
        val logs = listOf(done("r3", 1, count = 3), done("r3", 8, count = 3), done("r3", 15, count = 1), done("r3", 22, count = 5))
        val paused = changed(sport, day(16), logs) { it.copy(paused = true) }
        val on = changed(paused, day(21), logs) { it.copy(paused = false) }
        assertEquals(3, Routines.streak(on, logs, at(28, 10)))
        assertEquals(3 to 3, Routines.rate(on, logs, at(28, 10), 28))
        val five = changed(sport, day(16), logs) { it.copy(count = 5) }
        assertEquals(1, Routines.streak(five, logs, at(28, 10)))
        assertEquals(4, Routines.streak(five, logs + done("r3", 17, count = 2), at(28, 10)))
        // Counted another way before: judged by today's, so days and weeks don't mix.
        val weekly = changed(Routines.normalize(Routine(id = "r3", name = "Sporten")), day(21)) { it.copy(repeat = "count", count = 3, period = "week") }
        assertEquals(2, Routines.streak(weekly, listOf(done("r3", 15, count = 3), done("r3", 22, count = 3)), at(28, 10)))
    }

    @Test fun `the day of a change - a pause that ends, a raised amount and an added day miss nothing`() {
        val three = Routines.normalize(Routine(id = "r2", name = "Water", repeat = "count", count = 3, period = "day"))
        val logs = listOf(10, 11, 12, 13).map { done("r2", it, count = 3) } + done("r2", 20, count = 2) + done("r2", 21, count = 3)
        val on = changed(changed(three, day(14), logs) { it.copy(paused = true) }, day(20), logs) { it.copy(paused = false) }
        assertEquals(5, Routines.streak(on, logs, at(21, 22)))
        assertEquals(4 to 4, Routines.rate(on, logs, at(21, 22), 11))
        val raised = changed(three.copy(count = 1), day(12)) { it.copy(count = 3) }
        assertEquals(3, Routines.streak(raised, listOf(done("r2", 11), done("r2", 12), done("r2", 13, count = 3)), at(13, 22)))
        // Monday and Wednesday, made daily on Tuesday evening.
        val twice = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00"), repeat = "days", days = listOf(1, 3)))
        val daily = changed(twice, day(15)) { it.copy(repeat = "daily") }
        assertEquals(3, Routines.streak(daily, listOf(done("r1", 9, "08:00"), done("r1", 14, "08:00"), done("r1", 16, "08:00")), at(16, 10)))
    }

    @Test fun `a tick of a day that is no due day any more stays in that day`() {
        val daily = Routines.normalize(Routine(id = "r1", name = "Pillen", times = listOf("08:00", "20:00"), repeat = "daily"))
        val logs = listOf(done("r1", 15, "08:00"))
        val mondays = changed(daily, day(15), logs) { it.copy(repeat = "days", days = listOf(1)) }
        assertEquals(listOf("08:00" to "done"), Routines.pastStates(mondays, logs, at(16, 10))(day(15)).map { it.time to it.state })
    }

    @Test fun `a form opened earlier never puts back older past schedules`() {
        val now = changed(pills, day(14)) { it.copy(times = listOf("09:00")) }
        assertEquals(now.history, Routines.merge(pills, pills.copy(name = "Pil"), now).history)
        assertEquals(emptyList<PastSchedule>(), Routines.merge(now, now.copy(name = "Pil"), pills).history)
    }

    @Test fun `calendar - a moment planned for the whole day stands there, not at the routine's own time`() {
        val whole = RoutineLog("p1", "r1", "2026-12-15", null, "planned", 1)
        val m = Routines.calendarMoments(listOf(pills), listOf(whole), day(15), at(14, 10)).single()
        assertNull(m.time)
    }
}
