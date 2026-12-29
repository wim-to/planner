package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PlanningTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun at(day: String, hm: String) = Dates.parse("${day}T$hm:00", zone)!!

    private fun task(ps: String? = null, pe: String? = null, deadline: String? = null, id: String = "a".repeat(32), title: String = "T") =
        Task(id = id, kind = SourceKind.NOTION, url = "https://www.notion.so/x-$id", projectId = "p1", sourceKey = "notion:db", title = title, planProp = "Plan", ps = ps, pe = pe, deadline = deadline)

    @Test
    fun `timed planning keeps its range and defaults to one hour`() {
        val p = Planning.planOf("2026-11-28T10:00:00+01:00", "2026-11-28T11:30:00+01:00", zone)!!
        assertEquals(90 * Dates.MINUTE, p.end - p.start)
        assertFalse(p.allDay)
        val one = Planning.planOf("2026-11-28T10:00:00+01:00", null, zone)!!
        assertEquals(Dates.HOUR, one.end - one.start)
    }

    @Test
    fun `all-day planning ends after its last day`() {
        val p = Planning.planOf("2026-11-28", "2026-11-30", zone)!!
        assertTrue(p.allDay)
        assertEquals(Dates.startOfDay(LocalDate.parse("2026-12-01"), zone), p.end)
        assertEquals(PlanValues("2026-11-28", "2026-11-30"), Planning.values(p, zone))
        assertEquals(PlanValues("2026-11-28", null), Planning.values(Planning.planOf("2026-11-28", null, zone), zone))
    }

    @Test
    fun `timed values are written as offset ISO`() {
        val v = Planning.values(Plan(at("2026-11-28", "14:15"), at("2026-11-28", "15:15"), false), zone)
        assertEquals("2026-11-28T14:15:00+01:00", v.ps)
        assertEquals("2026-11-28T15:15:00+01:00", v.pe)
        assertEquals(PlanValues(null, null), Planning.values(null, zone))
    }

    @Test
    fun `a task is in Taken when unplanned or planned before today`() {
        val now = at("2026-11-28", "12:00")
        assertTrue(Planning.inTaken(task(), now, zone))
        assertTrue(Planning.inTaken(task("2026-11-27T10:00:00+01:00"), now, zone))
        assertFalse(Planning.inTaken(task("2026-11-28T08:00:00+01:00"), now, zone))
        assertFalse(Planning.inTaken(task("2026-11-29"), now, zone))
    }

    @Test
    fun `snapping rounds to quarter hours`() {
        assertEquals(at("2026-11-28", "14:15"), Planning.snap(at("2026-11-28", "14:22"), zone))
        assertEquals(at("2026-11-28", "14:30"), Planning.snap(at("2026-11-28", "14:23"), zone))
        assertEquals(855, Planning.snapMinute(860))
        assertEquals(0, Planning.snapMinute(-20))
        assertEquals(24 * 60 - 15, Planning.snapMinute(24 * 60 + 5))
    }

    @Test
    fun `parse reads offsets, Z, local times and dates`() {
        assertEquals(at("2026-11-28", "10:00"), Dates.parse("2026-11-28T09:00:00.000Z", zone))
        assertEquals(at("2026-11-28", "10:00"), Dates.parse("2026-11-28T10:00:00+0100", zone))
        assertEquals(at("2026-11-28", "10:00"), Dates.parse("2026-11-28T10:00", zone))
        assertEquals(at("2026-11-28", "00:00"), Dates.parse("2026-11-28", zone))
        assertNull(Dates.parse("nonsense", zone))
    }

    @Test
    fun `tasks group by relative period in time order with planned ones apart and done ones last`() {
        val today = LocalDate.parse("2026-11-04") // Wednesday
        val tasks = listOf(
            task(deadline = "2026-11-01", id = "1".repeat(32), title = "late"),
            task(deadline = "2026-11-04", id = "2".repeat(32), title = "today"),
            task(deadline = "2026-11-04", id = "3".repeat(32), title = "today planned", ps = "2026-11-04T10:00:00+01:00"),
            task(deadline = "2026-11-05", id = "4".repeat(32), title = "tomorrow"),
            task(deadline = "2026-11-08", id = "5".repeat(32), title = "sunday"),
            task(deadline = "2026-11-09", id = "6".repeat(32), title = "monday"),
            task(deadline = "2026-11-16", id = "7".repeat(32), title = "week after"),
            task(deadline = "2026-11-25", id = "8".repeat(32), title = "rest of month"),
            task(deadline = "2026-12-31", id = "9".repeat(32), title = "next month"),
            task(deadline = "2027-01-01", id = "a".repeat(32), title = "later"),
            task(id = "b".repeat(32), title = "none"),
            // A complete task (a source that loads them) goes in Voltooid, whatever its deadline.
            task(deadline = "2026-11-01", id = "c".repeat(32), title = "done").copy(statusGroup = "complete"),
        )
        val groups = TaskGrouping.group(tasks, today, 1, listOf("p1")) { it.ps != null }
        assertEquals(DeadlineGroup.entries.toList(), groups.map { it.group })
        assertEquals(
            listOf("late", "today", "tomorrow", "sunday", "monday", "week after", "rest of month", "next month", "later", "none", "done"),
            groups.flatMap { g -> g.open.map { it.title } },
        )
        assertEquals(listOf("today planned"), groups[1].planned.map { it.title })
    }

    @Test
    fun `Zonder deadline lists planned tasks first by their planning, then the unplanned ones`() {
        val today = LocalDate.parse("2026-12-06")
        val zone = java.time.ZoneId.of("Europe/Brussels")
        val tasks = listOf(
            task(id = "1".repeat(32), title = "Beta"),
            task(id = "2".repeat(32), title = "Zeta", ps = "2026-12-09T10:00:00+01:00"),
            task(id = "3".repeat(32), title = "Alfa"),
            task(id = "4".repeat(32), title = "Omega", ps = "2026-12-08"),
            task(id = "5".repeat(32), title = "Gamma", ps = "2026-12-09"),
            task(id = "6".repeat(32), title = "Delta", ps = "2026-12-07T15:00:00+01:00"),
        )
        val none = TaskGrouping.group(tasks, today, 1, listOf("p1"), zone) { false }.single { it.group == DeadlineGroup.NoDeadline }
        assertEquals(listOf("Delta", "Omega", "Gamma", "Zeta", "Alfa", "Beta"), none.open.map { it.title })
    }

    @Test
    fun `the Taken widget leaves out groups with only planned tasks`() {
        val today = LocalDate.parse("2026-11-04")
        val tasks = listOf(
            task(deadline = "2026-11-04", id = "1".repeat(32), title = "today"),
            task(deadline = "2026-11-09", id = "2".repeat(32), title = "planned", ps = "2026-11-05T10:00:00+01:00"),
            task(id = "3".repeat(32), title = "none planned", ps = "2026-11-05T11:00:00+01:00"),
        )
        val groups = TaskGrouping.group(tasks, today, 1, listOf("p1")) { it.ps != null }
        assertEquals(listOf(DeadlineGroup.Today, DeadlineGroup.NextWeek, DeadlineGroup.NoDeadline), groups.map { it.group })
        assertEquals(listOf(DeadlineGroup.Today), TaskGrouping.forWidget(groups).map { it.group })
    }

    @Test
    fun `the agenda widget lists late and today's tasks, planned ones too`() {
        val today = LocalDate.parse("2026-11-04")
        val tasks = listOf(
            task(deadline = "2026-11-01", id = "1".repeat(32), title = "late"),
            task(deadline = "2026-11-04", id = "2".repeat(32), title = "today planned", ps = "2026-11-04T10:00:00+01:00"),
            task(deadline = "2026-11-05", id = "3".repeat(32), title = "tomorrow"),
            task(id = "4".repeat(32), title = "none"),
        )
        val due = TaskGrouping.dueToday(tasks, today, 1, listOf("p1"))
        assertEquals(listOf(DeadlineGroup.Late, DeadlineGroup.Today), due.map { it.group })
        assertEquals(listOf("late", "today planned"), due.flatMap { g -> g.open.map { it.title } })
    }

    @Test
    fun `periods never overlap at the end of a week or a month`() {
        val sunday = LocalDate.parse("2026-11-29")
        val sun = TaskGrouping.group(
            listOf(
                task(deadline = "2026-11-30", id = "1".repeat(32), title = "monday"),
                task(deadline = "2026-12-01", id = "2".repeat(32), title = "tuesday"),
                task(deadline = "2026-12-31", id = "3".repeat(32), title = "december"),
            ),
            sunday, 1, listOf("p1"),
        ) { false }
        assertEquals(listOf(DeadlineGroup.Tomorrow, DeadlineGroup.NextWeek, DeadlineGroup.NextMonth), sun.map { it.group })
        val dec = TaskGrouping.group(
            listOf(
                task(deadline = "2027-01-11", id = "1".repeat(32), title = "jan 11"),
                task(deadline = "2027-01-20", id = "2".repeat(32), title = "jan 20"),
                task(deadline = "2027-02-03", id = "3".repeat(32), title = "feb 3"),
            ),
            LocalDate.parse("2026-12-30"), 1, listOf("p1"),
        ) { false }
        assertEquals(listOf(DeadlineGroup.WeekAfter, DeadlineGroup.NextMonth, DeadlineGroup.Later), dec.map { it.group })
        val sundayStart = TaskGrouping.group(
            listOf(task(deadline = "2026-11-28", id = "1".repeat(32), title = "sat"), task(deadline = "2026-11-29", id = "2".repeat(32), title = "sun")),
            LocalDate.parse("2026-11-25"), 7, listOf("p1"),
        ) { false }
        assertEquals(listOf(DeadlineGroup.RestOfWeek, DeadlineGroup.NextWeek), sundayStart.map { it.group })
    }

    @Test
    fun `week start follows the setting`() {
        val wed = LocalDate.parse("2026-11-25")
        assertEquals(LocalDate.parse("2026-11-23"), Dates.weekStartOf(wed, 1))
        assertEquals(LocalDate.parse("2026-11-22"), Dates.weekStartOf(wed, 7))
    }

    @Test
    fun `an empty Taken says why - no source, a load error, or nothing open`() {
        val bare = Project("p1", "Werk", "#039BE5")
        val withSource = bare.copy(sources = listOf(NotionSource("db1", "Taken")))
        assertEquals(TaskGrouping.Empty.NO_SOURCE, TaskGrouping.emptyCase(emptyList(), emptySet()))
        assertEquals(TaskGrouping.Empty.NO_SOURCE, TaskGrouping.emptyCase(listOf(bare), setOf("src:p1:x")))
        assertEquals(TaskGrouping.Empty.ERROR, TaskGrouping.emptyCase(listOf(withSource), setOf("cal:x", "src:p1:notion:db1")))
        assertEquals(TaskGrouping.Empty.EMPTY, TaskGrouping.emptyCase(listOf(withSource), setOf("cal:x", "time:p1")))
        assertEquals(TaskGrouping.Empty.ALL_PLANNED, TaskGrouping.emptyCase(listOf(withSource), emptySet(), unplanned = true))
        assertEquals(TaskGrouping.Empty.ERROR, TaskGrouping.emptyCase(listOf(withSource), setOf("src:p1:notion:db1"), unplanned = true))
        // Tasks can be hidden by the filter: "no open tasks" would not be true.
        assertEquals(TaskGrouping.Empty.FILTERED, TaskGrouping.emptyCase(listOf(withSource), emptySet(), unplanned = true, filtered = true))
        assertEquals(TaskGrouping.Empty.ERROR, TaskGrouping.emptyCase(listOf(withSource), setOf("src:p1:x"), filtered = true))
    }

    @Test
    fun `Niet ingepland keeps tasks without a planning or with one that ended before today`() {
        val today = java.time.LocalDate.parse("2026-12-03")
        assertTrue(Planning.stillToPlan(task(), today, zone))
        assertTrue(Planning.stillToPlan(task(ps = "2026-12-02"), today, zone))
        assertTrue(Planning.stillToPlan(task(ps = "2026-12-02T10:00:00+01:00"), today, zone))
        assertFalse(Planning.stillToPlan(task(ps = "2026-12-03"), today, zone))
        assertFalse(Planning.stillToPlan(task(ps = "2026-12-03T08:00:00+01:00"), today, zone))
        assertFalse(Planning.stillToPlan(task(ps = "2026-12-09"), today, zone))
        // A whole-day plan over several days counts until its last day.
        assertFalse(Planning.stillToPlan(task(ps = "2026-12-01", pe = "2026-12-03"), today, zone))
        val unplanned = PanelTaskFilter(unplanned = true)
        assertFalse(TaskGrouping.inPanel(task(ps = "2026-12-09"), unplanned, today, 1, zone))
        assertTrue(TaskGrouping.inPanel(task(ps = "2026-12-09"), PanelTaskFilter(), today, 1, zone))
        assertTrue(TaskGrouping.inPanel(task(deadline = "2026-12-09"), unplanned, today, 1, zone))
    }

    @Test
    fun `taken lists open tasks outside its own filter, planned or not`() {
        val open = task(ps = "2026-11-28T10:00:00+01:00")
        assertTrue(TaskGrouping.inPanel(open, emptySet()))
        assertFalse(TaskGrouping.inPanel(open, setOf("p1")))
        assertFalse(TaskGrouping.inPanel(open.copy(statusGroup = "complete"), emptySet()))
        // Complete tasks only when Taken's status filter picks their status.
        val done = open.copy(statusGroup = "complete", propFacets = listOf(Facet("status", "Klaar")))
        assertTrue(TaskGrouping.inPanel(done, emptySet(), mapOf("status" to listOf("Klaar"))))
        assertFalse(TaskGrouping.inPanel(done, emptySet(), mapOf("status" to listOf("Bezig"))))
    }

    @Test
    fun `taken's whole filter - projects, properties, dates and complete tasks`() {
        val today = LocalDate.parse("2026-12-03")
        val dueToday = task(deadline = "2026-12-03")
        val dueLater = task(deadline = "2026-12-20", id = "d".repeat(32))
        val done = dueToday.copy(id = "e".repeat(32), statusGroup = "complete", propFacets = listOf(Facet("status", "Klaar")))
        val todayOnly = PanelTaskFilter(dates = TaskDateFilter(range = TaskDateRange.TODAY))
        assertEquals(listOf(dueToday), listOf(dueToday, dueLater, done).filter { TaskGrouping.inPanel(it, todayOnly, today, 1, zone) })
        // Picking the complete status shows the complete tasks (and, as any status filter, only that status).
        assertEquals(listOf(done), listOf(dueToday, dueLater, done).filter { TaskGrouping.inPanel(it, todayOnly.copy(facets = mapOf("status" to listOf("Klaar"))), today, 1, zone) })
        assertFalse(TaskGrouping.inPanel(dueToday, PanelTaskFilter(hidden = setOf("p1")), today, 1, zone))
        // The filter button shows a dot for every filter that is on, 
        assertFalse(PanelTaskFilter().active(listOf("p1")))
        assertFalse(PanelTaskFilter(hidden = setOf("gone")).active(listOf("p1")))
        assertTrue(PanelTaskFilter(hidden = setOf("p1")).active(listOf("p1")))
        assertTrue(todayOnly.active(listOf("p1")))
        assertTrue(PanelTaskFilter(facets = mapOf("src" to listOf("notion"))).active(listOf("p1")))
    }

    @Test
    fun aBlockOverMidnightStaysWhereItIsPutBack() {
        // 22:00 to 6:00, picked up at 23:00, or in the morning on its part after midnight.
        assertEquals(1320, Planning.dropMinute(1380.0, 60.0, duration = 480, overMidnight = true))
        assertEquals(-120, Planning.dropMinute(180.0, 300.0, duration = 480, overMidnight = true))
        assertEquals(-465, Planning.dropMinute(0.0, 479.0, duration = 480, overMidnight = true))
        val z = ZoneId.of("Europe/Brussels")
        val at = { d: Int, h: Int -> java.time.LocalDateTime.of(2026, 12, d, h, 0).atZone(z).toInstant().toEpochMilli() }
        assertEquals(true, Dates.overMidnight(at(21, 22), at(22, 6), z))
        assertEquals(false, Dates.overMidnight(at(21, 22), at(22, 0), z))
    }

    @Test
    fun theNextHourAfterElevenIsTomorrow() {
        val z = ZoneId.of("Europe/Brussels")
        val day = java.time.LocalDate.of(2026, 12, 21)
        val at = { d: java.time.LocalDate, h: Int, m: Int -> d.atTime(h, m).atZone(z).toInstant().toEpochMilli() }
        assertEquals(at(day, 15, 0), Dates.nextHour(at(day, 14, 20), z))
        assertEquals(at(day.plusDays(1), 0, 0), Dates.nextHour(at(day, 23, 10), z))
        assertEquals(at(day.plusDays(3), 23, 0), Dates.nextHour(at(day, 23, 10), z, day.plusDays(3)))
    }

    @Test
    fun aMinuteOnTheClockAlsoOnTheDayTheClockChanges() {
        val z = ZoneId.of("Europe/Brussels")
        val day = java.time.LocalDate.of(2026, 10, 25)
        val ten = day.atTime(10, 0).atZone(z).toInstant().toEpochMilli()
        assertEquals(600, Dates.minuteOn(day, ten, z))
        assertEquals(0, Dates.minuteOn(day.plusDays(1), ten, z))
        assertEquals(1440, Dates.minuteOn(day.minusDays(1), ten, z))
    }

    @Test
    fun dropMinuteRoundsOnceAfterTakingOffTheGrabPoint() {
        // A task from Taken, finger exactly on 13:00 (and a little below it).
        assertEquals(780, Planning.dropMinute(780.0, 0.0))
        assertEquals(780, Planning.dropMinute(786.9, 0.0))
        // A block held 38 minutes below its start, finger at 14:50: starts 14:12, so 14:15.
        assertEquals(855, Planning.dropMinute(890.0, 38.0))
        // Kept inside the day.
        assertEquals(0, Planning.dropMinute(10.0, 40.0))
        assertEquals(24 * 60 - 15, Planning.dropMinute(24 * 60.0, 0.0))
    }

    @Test
    fun resizeMinuteSnapsKeepsAQuarterAndStopsAtMidnight() {
        // 09:00 start, edge dragged to 10:37 -> 10:30; to 10:38 -> 10:45.
        assertEquals(630, Planning.resizeMinute(540, 637.0))
        assertEquals(645, Planning.resizeMinute(540, 638.0))
        // Above its own start: still one quarter long.
        assertEquals(555, Planning.resizeMinute(540, 500.0))
        assertEquals(24 * 60, Planning.resizeMinute(1380, 1500.0))
    }

    @Test
    fun anEventPastMidnightIsResizedOnlyInTheDayItEnds() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        fun at(day: Int, hour: Int) = java.time.LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()
        val end = at(26, 6)
        assertEquals("the day it starts", false, Planning.resizesIn(end, dayEnd = at(26, 0)))
        assertEquals("the day it ends", true, Planning.resizesIn(end, dayEnd = at(27, 0)))
        assertEquals("until 24:00", true, Planning.resizesIn(at(26, 0), dayEnd = at(26, 0)))
    }

    @Test
    fun aBlockDroppedLateStartsItsOwnLengthBeforeMidnight() {
        // 2 hours dropped at 23:30 start at 22:00.
        assertEquals(22 * 60, Planning.dropMinute(23.5 * 60, 0.0, duration = 120))
        assertEquals(22 * 60, Planning.snapMinute(23 * 60 + 30, duration = 120))
        // Earlier in the day the length changes nothing; longer than a day starts at 00:00.
        assertEquals(780, Planning.dropMinute(780.0, 0.0, duration = 120))
        assertEquals(0, Planning.dropMinute(600.0, 0.0, duration = 25 * 60))
        assertEquals(0, Planning.snapMinute(600, duration = 25 * 60))
    }

    @Test
    fun aDeadlineWithATimeCountsOnItsLocalDay() {
        val brussels = ZoneId.of("Europe/Brussels")
        val today = LocalDate.parse("2026-11-04")
        // 23:30 on the 4th in New York is 05:30 on the 5th in Brussels: tomorrow, not today.
        val moment = task(deadline = "2026-11-04", id = "1".repeat(32), title = "moment").copy(deadlineFull = "2026-11-04T23:30:00-05:00")
        val day = task(deadline = "2026-11-04", id = "2".repeat(32), title = "day").copy(deadlineFull = "2026-11-04")
        val groups = TaskGrouping.group(listOf(moment, day), today, 1, listOf("p1"), brussels) { false }
        assertEquals(listOf(DeadlineGroup.Today to listOf("day"), DeadlineGroup.Tomorrow to listOf("moment")), groups.map { g -> g.group to g.open.map { it.title } })
        assertEquals(listOf("day"), TaskGrouping.dueToday(listOf(moment, day), today, 1, listOf("p1"), brussels).flatMap { g -> g.open.map { it.title } })
        assertEquals(LocalDate.parse("2026-11-05"), Dates.localDay("2026-11-04T23:30:00-05:00", brussels))
        assertEquals(LocalDate.parse("2026-11-04"), Dates.localDay("2026-11-04", brussels))
        assertNull(Dates.localDay(null, brussels))
    }

    @Test
    fun `isLate - a day once it is over, a deadline with a time once that moment passed`() {
        val now = at("2026-12-05", "14:00")
        assertTrue(Planning.isLate(task(deadline = "2026-12-04"), now, zone))
        assertFalse(Planning.isLate(task(deadline = "2026-12-05"), now, zone))
        assertTrue(Planning.isLate(task(deadline = "2026-12-05").copy(deadlineFull = "2026-12-05T13:00:00+01:00"), now, zone))
        assertFalse(Planning.isLate(task(deadline = "2026-12-05").copy(deadlineFull = "2026-12-05T15:00:00+01:00"), now, zone))
        assertFalse(Planning.isLate(task(deadline = "2026-12-04").copy(statusGroup = "complete"), now, zone))
        assertFalse(Planning.isLate(task(), now, zone))
    }

    @Test
    fun `a timed task dropped on a Planning day keeps its time of day`() {
        val t = task(ps = "2026-12-14T09:30:00+01:00", pe = "2026-12-14T11:00:00+01:00")
        assertEquals(at("2026-12-20", "09:30"), Planning.keepTimeOnDay(t, LocalDate.of(2026, 12, 20), zone))
        assertEquals(at("2026-12-10", "09:30"), Planning.keepTimeOnDay(t, LocalDate.of(2026, 12, 10), zone))
        // Across the clock change it is still 9:30 on the clock.
        val spring = task(ps = "2026-03-27T09:30:00+01:00", pe = "2026-03-27T10:30:00+01:00")
        assertEquals(at("2026-03-30", "09:30"), Planning.keepTimeOnDay(spring, LocalDate.of(2026, 3, 30), zone))
    }

    @Test
    fun `a whole-day or unplanned task dropped on a Planning day gets the whole day`() {
        assertNull(Planning.keepTimeOnDay(task(ps = "2026-12-14"), LocalDate.of(2026, 12, 15), zone))
        assertNull(Planning.keepTimeOnDay(task(), LocalDate.of(2026, 12, 15), zone))
    }

    @Test
    fun `a task of a day or longer moves with both its times, also when the clock changes in between`() {
        val long = task(ps = "2026-03-27T19:30:00+01:00", pe = "2026-03-28T19:30:00+01:00")
        assertTrue(Planning.isLong(long, zone))
        val moved = Planning.moveLong(long, LocalDate.of(2026, 3, 28), zone)!!
        assertEquals(at("2026-03-28", "19:30"), moved.start)
        assertEquals(at("2026-03-29", "19:30"), moved.end)
        val short = task(ps = "2026-12-14T09:30:00+01:00", pe = "2026-12-14T11:00:00+01:00")
        assertFalse(Planning.isLong(short, zone))
        assertNull(Planning.moveLong(short, LocalDate.of(2026, 12, 20), zone))
        assertNull(Planning.moveLong(task(ps = "2026-12-14"), LocalDate.of(2026, 12, 20), zone))
    }

    @Test
    fun `putting a task back on the day it starts on changes nothing`() {
        val whole = task(ps = "2026-12-14")
        val timed = task(ps = "2026-12-14T09:30:00+01:00", pe = "2026-12-14T11:00:00+01:00")
        val monday = LocalDate.of(2026, 12, 14)
        assertTrue(Planning.startsOn(whole, monday, zone, keepsTime = false))
        assertFalse(Planning.startsOn(whole, monday.plusDays(1), zone, keepsTime = false))
        // In the all-day row one with hours becomes one for the whole day; in Planning it keeps its hours.
        assertFalse(Planning.startsOn(timed, monday, zone, keepsTime = false))
        assertTrue(Planning.startsOn(timed, monday, zone, keepsTime = true))
        assertFalse(Planning.startsOn(task(), monday, zone, keepsTime = true))
    }
}
