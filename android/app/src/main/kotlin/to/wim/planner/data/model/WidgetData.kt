package to.wim.planner.data.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields

/**
 * What the denser widgets (Wim, 2026-12-06: Dag, Week, Tijd, Maand and Nu) show, worked out
 * without Android so it is unit tested. The widgets only draw it.
 */
object WidgetData {
    /**
     * The ids of the rows in a widget's scrolling list (Planning, Agenda en taken, Taken). The
     * same row gets the same id on every redraw, so the launcher keeps the list where it was
     * scrolled when the widget is drawn again (a refresh, a change pushed from elsewhere). Glance's
     * own ids count the rows and are negative, and Android only brings a list back to its place
     * when the first row's id is 0 or more: the list jumped back to the top (Wim, 2026-12-06).
     * A key used twice in one list (the same event shown twice) gets a number, so ids stay unique.
     */
    class ListIds {
        private val seen = HashMap<String, Int>()

        fun id(key: String): Long {
            val n = seen.getOrDefault(key, 0)
            seen[key] = n + 1
            return listId(if (n == 0) key else "$key#$n")
        }
    }

    /** A row key as a list id: a 64-bit FNV-1a hash of [key], never negative. */
    fun listId(key: String): Long {
        var h = -0x340d631b7bdddcdbL
        for (c in key) {
            h = h xor c.code.toLong()
            h *= 0x100000001b3L
        }
        return h and Long.MAX_VALUE
    }

    /** A timed item on a day as minutes from that day's midnight, in a [lane] of [lanes] side by side. */
    data class Block(val item: AgendaItem, val from: Int, val to: Int, val lane: Int = 0, val lanes: Int = 1)

    /**
     * From this width (dp) Agenda en taken puts the agenda and the due tasks side by side, each
     * column scrolling on its own (Wim, 2026-12-14); narrower, one list with the tasks under the days.
     */
    const val SIDE_BY_SIDE_MIN_WIDTH_DP = 260

    fun sideBySide(widthDp: Float): Boolean = widthDp >= SIDE_BY_SIDE_MIN_WIDTH_DP

    /** The shortest a block is drawn (minutes), so a short meeting or a task without an end stays readable. */
    const val MIN_BLOCK_MINUTES = 20

    /**
     * The hours a day's timeline shows: the settings' day ([hoursFrom] to [hoursTo]), widened to
     * whole hours around anything timed outside it.
     */
    fun window(blocks: List<Block>, hoursFrom: Int, hoursTo: Int): Pair<Int, Int> {
        var from = hoursFrom.coerceIn(0, 23)
        var to = hoursTo.coerceIn(from + 1, 24)
        blocks.forEach { b ->
            from = minOf(from, b.from / 60)
            to = maxOf(to, (b.to + 59) / 60)
        }
        return from to to.coerceAtMost(24)
    }

    /**
     * [window] cut to [fitHours] hours when the widget has no room for all of it: from an hour
     * before [nowHour], kept inside the window, so what is going on and what comes next show.
     */
    fun fitWindow(window: Pair<Int, Int>, nowHour: Int, fitHours: Int): Pair<Int, Int> {
        val (from, to) = window
        val fit = fitHours.coerceAtLeast(1)
        if (to - from <= fit) return window
        val start = (nowHour - 1).coerceIn(from, to - fit)
        return start to start + fit
    }

    /** Whether [a] stands above the hours, as in the calendar: all day, or times of a day or longer (a time slot stays in the hours). */
    fun aboveHours(a: AgendaItem): Boolean = a.allDay || (!a.slot && WholeDay.long(a.start, a.end))

    /** The minutes the items in the hours take on [day] itself, for how full it is. */
    fun load(items: List<AgendaItem>, day: LocalDate, zone: ZoneId): Long {
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        return items.filter { !aboveHours(it) }.sumOf { ((minOf(it.end, to) - maxOf(it.start, from)) / Dates.MINUTE).coerceAtLeast(0) }
    }

    /**
     * The timed items of [day] (those [aboveHours] are left out) as [Block]s clipped to the day; items
     * that overlap share the width in lanes, as in the calendar's day view.
     */
    fun blocks(items: List<AgendaItem>, day: LocalDate, zone: ZoneId): List<Block> {
        val start = Dates.startOfDay(day, zone)
        val end = Dates.startOfDay(day.plusDays(1), zone)
        val raw = items.filter { !aboveHours(it) && it.start < end && it.end > start }.map { a ->
            val from = Dates.minuteOn(day, a.start, zone)
            val to = Dates.minuteOn(day, a.end, zone)
            Block(a, from, maxOf(to, minOf(from + MIN_BLOCK_MINUTES, 24 * 60)))
        }.sortedWith(compareBy({ it.from }, { -it.to }))
        return lanes(raw)
    }

    private fun lanes(sorted: List<Block>): List<Block> {
        val result = mutableListOf<Block>()
        var cluster = mutableListOf<Block>()
        var clusterEnd = -1
        fun flush() {
            val laneEnds = mutableListOf<Int>()
            val placed = cluster.map { b ->
                val lane = laneEnds.indexOfFirst { it <= b.from }.let { if (it < 0) laneEnds.size.also { laneEnds += 0 } else it }
                laneEnds[lane] = b.to
                b.copy(lane = lane)
            }
            result += placed.map { it.copy(lanes = laneEnds.size) }
            cluster = mutableListOf()
        }
        for (b in sorted) {
            if (cluster.isNotEmpty() && b.from >= clusterEnd) flush()
            cluster += b
            clusterEnd = maxOf(if (cluster.size == 1) b.to else clusterEnd, b.to)
        }
        if (cluster.isNotEmpty()) flush()
        return result
    }

    /** The time logged on [day] (a running entry up to [now]) in ms: rounded only once it is added up, and right on the day the clock changes. */
    fun logged(entries: List<TimeEntry>, day: LocalDate, now: Long, zone: ZoneId): Long {
        val start = Dates.startOfDay(day, zone)
        val end = Dates.startOfDay(day.plusDays(1), zone)
        return entries.sumOf { (minOf(it.end ?: now, end) - maxOf(it.start, start)).coerceAtLeast(0) }
    }

    /** Logged minutes per project on [day], most first; a running entry counts up to [now]. */
    fun perProject(entries: List<TimeEntry>, day: LocalDate, now: Long, zone: ZoneId): List<Pair<String, Long>> {
        val start = Dates.startOfDay(day, zone)
        val end = Dates.startOfDay(day.plusDays(1), zone)
        return entries.groupBy { it.projectId }
            .map { (p, list) -> p to list.sumOf { (minOf(it.end ?: now, end) - maxOf(it.start, start)).coerceAtLeast(0) } / Dates.MINUTE }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
    }

    /**
     * This week's goals together, for the Tijd widget: the minutes tracked so far by the projects
     * with a weekly goal and the minutes of those goals ([WeekGoal]). Null without a goal, and
     * while the loaded stretch ([loadedFrom] up to [loadedTo]) does not hold the week so far:
     * never a number that is too low. [hidden]: the projects this widget leaves out; their goals
     * don't count either.
     */
    fun weekGoal(settings: PlannerSettings, entries: List<TimeEntry>, today: LocalDate, now: Long, zone: ZoneId, loadedFrom: Long, loadedTo: Long, hidden: Set<String> = emptySet()): Pair<Long, Long>? {
        val first = Dates.weekStartOf(today, settings.weekStart)
        val from = Dates.startOfDay(first, zone)
        val to = Dates.startOfDay(first.plusDays(7), zone)
        if (loadedTo <= loadedFrom || loadedFrom > from || loadedTo < now) return null
        val minutes = TimePeriods.columns(entries, settings.projects, emptySet(), from, to, now).columns.mapNotNull { c -> c.project?.let { it.id to c.minutes } }.toMap()
        val rows = WeekGoal.week(settings, minutes, emptyList(), TimePeriod(TimePeriod.Kind.WEEK), from, to, now, loadedFrom, loadedTo).rows.filterKeys { it !in hidden }.values
        if (rows.isEmpty()) return null
        return rows.sumOf { it.tracked } to rows.sumOf { it.goal }
    }

    /** The days of the week [today] is in, from [weekStart] (1 = Monday … 7 = Sunday). */
    fun week(today: LocalDate, weekStart: Int): List<LocalDate> {
        val back = Math.floorMod(today.dayOfWeek.value - weekStart, 7).toLong()
        val first = today.minusDays(back)
        return (0L until 7L).map { first.plusDays(it) }
    }

    /** The week number of [day], counted as the calendar does for weeks from [weekStart] (ISO numbering from Monday). */
    fun weekNumber(day: LocalDate, weekStart: Int): Int =
        day.get(WeekFields.of(DayOfWeek.of(weekStart.coerceIn(1, 7)), 4).weekOfWeekBasedYear())

    /** Logged minutes per day of [days]; null for a day whose entries are not loaded ([loaded] false). */
    fun perDay(entries: List<TimeEntry>, days: List<LocalDate>, now: Long, zone: ZoneId, loaded: (LocalDate) -> Boolean): List<Long?> =
        days.map { d -> if (!loaded(d)) null else logged(entries, d, now, zone) / Dates.MINUTE }

    /**
     * A month as rows of seven days from [weekStart], first row holding the 1st, last row the
     * last day; the days of the months around it fill the rows.
     */
    fun month(anyDay: LocalDate, weekStart: Int): List<List<LocalDate>> {
        val first = anyDay.withDayOfMonth(1)
        val last = first.plusMonths(1).minusDays(1)
        val start = first.minusDays(Math.floorMod(first.dayOfWeek.value - weekStart, 7).toLong())
        val rows = (ChronoUnit.DAYS.between(start, last) / 7 + 1).toInt()
        return (0 until rows).map { r -> (0L until 7L).map { start.plusDays(r * 7L + it) } }
    }

    /** Open tasks per day with their deadline on that day (the Week and Maand widgets' deadline mark). */
    fun deadlines(tasks: List<Task>, days: Collection<LocalDate>, zone: ZoneId): Map<LocalDate, Int> {
        val wanted = days.toSet()
        return tasks.filter { !it.done }.mapNotNull { t -> Dates.localDay(t.deadlineFull ?: t.deadline, zone) }
            .filter { it in wanted }.groupingBy { it }.eachCount()
    }

    /**
     * The last few things timed, to start again from Nu without a timer (newest first, one per
     * project and description, the running one left out).
     */
    fun recent(entries: List<TimeEntry>, limit: Int = 3): List<TimeEntry> =
        entries.filter { !it.running && it.description.isNotBlank() }
            .sortedByDescending { it.end ?: it.start }
            .distinctBy { it.projectId to it.description.trim().lowercase() }
            .take(limit)

    /** True when [item] is going on at [now] (timed, started, not ended): drawn in its own tonal block. */
    fun ongoing(item: AgendaItem, now: Long): Boolean = !item.allDay && item.start <= now && item.end > now

    /**
     * The days of a list that scrolls, with the all-day events folded so that what has a time, tasks and routines get most of
     * the [room] in view: on each day they take at most a third of it ([ALL_DAY_SHARE]), one line at least, and the rest is
     * "+N" (Wim, 2026-12-30: three all-day lines and one appointment of four). Less still where it takes that to see the first
     * of the others. Days that fit whole from the top don't fold, and nothing does where folding doesn't bring one of the
     * others into view: "+2" with no appointment in sight hid them for nothing (Wim, 2026-12-29). More room never means
     * fewer lines. [height]: of a line of day number i, [head]: of its heading.
     */
    fun foldToFit(days: List<List<AgendaItem>>, room: Float, head: (Int) -> Float, height: (Int, AgendaItem) -> Float): List<List<AgendaItem>> {
        val first = days.indexOfFirst { d -> d.any { !it.allDayEvent } }
        if (first < 0) return days
        fun inView(list: List<List<AgendaItem>>): Boolean {
            var y = 0f
            for (i in 0..first) {
                y += head(i)
                for (a in list[i]) {
                    y += height(i, a)
                    if (!a.allDayEvent) return y <= room
                }
            }
            return false
        }
        if (!inView(days.map { Agenda.foldAllDay(it) })) return days
        // As few folded as it takes to see the first of the others; then each day keeps to its share. Worked out apart, so
        // neither ever takes back a line in a taller widget.
        val lines = days.map { d -> d.count { it.allDayEvent } }.toIntArray()
        fun fold() = days.mapIndexed { i, d -> Agenda.foldAllDay(d, lines[i]) }
        while (!inView(fold())) {
            val i = (0..first).filter { lines[it] > 1 }.maxByOrNull { lines[it] } ?: break
            lines[i]--
        }
        var end = 0f
        days.forEachIndexed { i, d ->
            end += head(i)
            d.forEach { end += height(i, it) }
            if (end > room) {
                var used = 0f
                val share = d.filter { it.allDayEvent }.takeWhile { a -> used += height(i, a); used <= room * ALL_DAY_SHARE }.size
                lines[i] = minOf(lines[i], share.coerceAtLeast(1))
            }
        }
        return fold()
    }

    /** The part of a list widget's visible height that a day's all-day events take before they fold. */
    private const val ALL_DAY_SHARE = 1f / 3

    /**
     * What a day of the Maand widget shows in [lines] lines, and how many are left out: that number takes the last line, as
     * in the app's Maand. All-day events make room first, down to one (Wim, 2026-12-29).
     */
    fun monthLines(items: List<AgendaItem>, lines: Int): Pair<List<AgendaItem>, Int> {
        if (items.size <= lines) return items to 0
        val room = (lines - 1).coerceAtLeast(0)
        val allDay = items.count { it.allDayEvent }
        var whole = minOf(allDay, room, (room - (items.size - allDay)).coerceAtLeast(1))
        var others = room - whole
        val shown = items.filter { if (it.allDayEvent) whole-- > 0 else others-- > 0 }
        return shown to items.size - shown.size
    }

    /** The first titles of a day for a Week row, and how many more there are; all-day events come last (Wim, 2026-12-29). */
    fun firstTitles(items: List<AgendaItem>, max: Int = 2): Pair<List<String>, Int> {
        val titles = items.sortedBy { aboveHours(it) && it.event != null }.map { it.title }.filter { it.isNotBlank() }
        return titles.take(max) to (titles.size - max).coerceAtLeast(0)
    }
}
