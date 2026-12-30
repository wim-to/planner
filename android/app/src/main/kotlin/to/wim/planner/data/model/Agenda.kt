package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId
import to.wim.planner.watch.DayPart

/** One line of a day agenda: an event (slot or meeting with its tasks) or a loose planned task. */
data class AgendaItem(
    val key: String,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val color: String?,
    val event: CalEvent? = null,
    val task: Task? = null,
    /** Tasks inside a slot or a meeting. */
    val tasks: List<Task> = emptyList(),
    val slot: Boolean = false,
    /**
     * A task planned before today and not done, shown on today (Wim, 2026-12-08): its old day shows
     * in the error colour where the time would be.
     */
    val overdue: Boolean = false,
    /** A planned routine moment (docs/planner-spec.md, "Routines"): neutral, with the routine's icon. */
    val routine: CalMoment? = null,
    /** An all-day item's place among the others of its day ([WholeDay.place]); null for one with a time. */
    val place: WholeDay.Place? = null,
    /** How many other all-day events of its day make room for the rest in the Month widget ([Agenda.foldAllDay]). */
    val more: Int = 0,
) {
    /**
     * What makes days share one bar ([to.wim.planner.ui.calendar.MonthLayout]): an [overdue] task on
     * today is a separate item from the one on its own day, never one bar (Wim, 2026-12-22).
     */
    val barKey: String get() = if (overdue) "$key@today" else key

    /** An all-day event, which makes room first where there is too little ([Agenda.foldAllDay], Maand); not a task, a routine or a time slot. */
    val allDayEvent: Boolean get() = allDay && event != null && !slot

    /** What [day] shows of it when it has times and runs over several days ([DayPart]); null for all others. */
    fun part(day: LocalDate, zone: ZoneId): DayPart? =
        if (allDay || overdue || routine != null || Planning.noEnd(task)) null else DayPart.of(start, end, day, zone)

    /** A working location ([WholeDay.isLocation]). */
    val location: Boolean get() = WholeDay.isLocation(event)
}

/** Day agendas for the widgets and the month view, and search. Plain, so it is unit tested. */
object Agenda {
    /**
     * True when the events of [dayStart, dayEnd) are loaded ([rangeFrom, rangeTo) is the loaded
     * range; 0, 0 = nothing loaded yet). Until then planned tasks stay hidden on that day, so a task
     * that belongs in a time slot or meeting does not flash up as a loose block first.
     */
    fun eventsLoaded(rangeFrom: Long, rangeTo: Long, dayStart: Long, dayEnd: Long): Boolean =
        rangeTo > rangeFrom && dayStart >= rangeFrom && dayEnd <= rangeTo

    /** On in Settings, or a time slot in a project's slot calendar (shown even when that calendar is off). */
    fun visible(e: CalEvent, s: PlannerSettings) = (s.cal[e.calendarId]?.on != false || Slots.isSlot(e, s)) && !e.declined

    /**
     * The tasks [Planning.carriesOver] brings to [today], oldest planning first, loose: without the
     * time slot they were in (Wim, 2026-12-12: its name isn't needed).
     */
    fun overdue(today: LocalDate, input: ScheduleInput, zone: ZoneId): List<Task> =
        input.tasks.filter { Planning.carriesOver(it, today, zone) }
            .sortedWith(compareBy({ Planning.planOf(it, zone)?.start ?: 0L }, { it.title.lowercase() }))

    /**
     * Events and loose tasks on [day], those for the whole day first ([WholeDay], in the order of the
     * calendars), then by start. An open task stays on its own day,
     * in its time slot or meeting too (Wim, 2026-12-12). With [today], one without a deadline whose
     * planning ended before today ([Planning.carriesOver]) also shows on today first, loose, among
     * the all-day items, as an item with `overdue` (Wim, 2026-12-08).
     */
    fun day(
        day: LocalDate,
        input: ScheduleInput,
        membership: Membership,
        settings: PlannerSettings,
        zone: ZoneId,
        today: LocalDate? = null,
    ): List<AgendaItem> {
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        val rank = WholeDay.rank(input.calendars, settings)
        val calColor = { e: CalEvent -> settings.cal[e.calendarId]?.color ?: input.calendars.firstOrNull { it.id == e.calendarId }?.color }
        val events = input.events.filter { visible(it, settings) && it.start < to && it.end > from }.map { e ->
            val slot = EventKinds.of(e, settings) == EventKinds.Kind.SLOT
            val project = if (slot) settings.project(EventKinds.projectId(e, settings)) else null
            val color = project?.color ?: EventStyle.color(e, settings.project(e.projectId)?.color, calColor(e))
            val whole = if (slot) e.allDay else WholeDay.covers(e, from, to)
            AgendaItem(
                e.key, e.title, e.start, e.end, whole, color, event = e, tasks = membership.members[e.key].orEmpty(), slot = slot,
                place = if (whole) WholeDay.place(e, rank) else null,
            )
        }
        val tasks = input.tasks.filter { !it.done && membership.hostOf[it.id] == null }.mapNotNull { t ->
            val p = Planning.planOf(t, zone) ?: return@mapNotNull null
            val end = Planning.shownEnd(t, p)
            if (p.start >= to || end <= from) return@mapNotNull null
            AgendaItem("task:${t.id}", t.title, p.start, end, p.allDay, settings.project(t.projectId)?.color, task = t, place = if (p.allDay) WholeDay.place(t, p.start, overdue = false) else null)
        }
        val hereKeys = events.mapTo(HashSet()) { it.key }
        val overdue = if (today == null || day != today) emptyList() else overdue(today, input, zone)
            .filter { t -> membership.hostOf[t.id] !in hereKeys }
            .mapIndexed { i, t -> AgendaItem("task:${t.id}", t.title, from, to, true, settings.project(t.projectId)?.color, task = t, overdue = true, place = WholeDay.place(t, i.toLong(), overdue = true)) }
        return (events + tasks + overdue).sortedWith(ORDER)
    }

    /**
     * [day] for each of [days] (the month view), with the events and tasks outside those days
     * left out first, so a long loaded range doesn't make every day look through all of it.
     */
    fun days(
        days: List<LocalDate>,
        input: ScheduleInput,
        membership: Membership,
        settings: PlannerSettings,
        zone: ZoneId,
        today: LocalDate? = null,
    ): Map<LocalDate, List<AgendaItem>> {
        if (days.isEmpty()) return emptyMap()
        val from = Dates.startOfDay(days.min(), zone)
        val to = Dates.startOfDay(days.max().plusDays(1), zone)
        val shownToday = today?.takeIf { it in days }
        val near = input.copy(
            // The events stay whole when today is shown: an overdue task's slot may lie before these days.
            events = if (shownToday != null) input.events else input.events.filter { it.start < to && it.end > from },
            tasks = input.tasks.filter { t ->
                Planning.planOf(t, zone)?.let { it.start < to && it.end > from } == true || (shownToday != null && Planning.carriesOver(t, shownToday, zone))
            },
        )
        return days.associateWith { day(it, near, membership, settings, zone, today) }
    }

    /**
     * The Planning view (as Google Calendar's schedule): [days] that have something on them, each
     * with its agenda; [today] and the days [also] holds always show, even when empty.
     */
    fun schedule(
        days: List<LocalDate>,
        today: LocalDate,
        input: ScheduleInput,
        membership: Membership,
        settings: PlannerSettings,
        zone: ZoneId,
        also: Set<LocalDate> = emptySet(),
    ): List<Pair<LocalDate, List<AgendaItem>>> {
        val all = days(days, input, membership, settings, zone, today)
        return days.mapNotNull { d -> all.getValue(d).let { if (it.isEmpty() && d != today && d !in also) null else d to it } }
    }

    /** The order of a day's items: for the whole day first ([WholeDay.Place]; routine moments after them), then by start. */
    val ORDER: Comparator<AgendaItem> =
        compareBy<AgendaItem> { !it.allDay }
            .thenBy(nullsLast(naturalOrder<WholeDay.Place>())) { it.place }
            .thenBy { it.start }
            .thenBy { it.title.lowercase() }

    /** [items] without working locations, for Maand, the widgets and the watch ([WholeDay.isLocation]). */
    fun withoutLocation(items: List<AgendaItem>): List<AgendaItem> = items.filter { !it.location }

    /**
     * [items] of one day with at most [lines] (one or more) for its all-day events: the first in calendar order, the last
     * line with how many more there are ([AgendaItem.more]), so they leave room for what has a time (Wim,
     * 2026-12-29). Tasks, routines and time slots keep their own line.
     */
    fun foldAllDay(items: List<AgendaItem>, lines: Int = 1): List<AgendaItem> {
        val all = items.filter { it.allDayEvent }
        val keep = lines.coerceAtLeast(1)
        if (all.size <= keep) return items
        val gone = all.drop(keep).toSet()
        return items.filter { it !in gone }.map { if (it == all[keep - 1]) it.copy(more = gone.size) else it }
    }

    /** How many days [next] looks through: today and tomorrow. */
    const val NEXT_DAYS = 2

    /**
     * The next thing that has not ended yet (timed items only), for the "Volgende" widget. One of a day or
     * longer counts until it starts: it would hide all that comes during it. [also] puts the planned routines in
     * ([withRoutines]); one that is done or skipped doesn't come any more.
     */
    fun next(
        now: Long,
        input: ScheduleInput,
        membership: Membership,
        settings: PlannerSettings,
        zone: ZoneId,
        also: (List<Pair<LocalDate, List<AgendaItem>>>) -> List<Pair<LocalDate, List<AgendaItem>>> = { it },
    ): AgendaItem? {
        val today = Dates.dayOf(now, zone)
        return also((0L until NEXT_DAYS).map { today.plusDays(it) }.map { it to day(it, input, membership, settings, zone, today) }).flatMap { it.second }
            .filter { it.routine == null || !TickMarks.moment(it.routine.state).done }
            .filter { !it.allDay && it.end > now && (it.start > now || !DayPart.long(it.start, it.end)) }.minByOrNull { it.start }
    }

    /**
     * Whether an item of today still shows in the widgets' lists at [now]: all day, not ended yet, or
     * holding a task that is not done (Wim, 2026-12-08: a Google task planned at 12:00 and not ticked
     * off vanished from the widget at 12:00). An ended time slot or meeting stays with its open tasks.
     */
    fun stillShown(a: AgendaItem, now: Long): Boolean =
        a.allDay || a.end > now || a.task?.done == false || a.tasks.any { !it.done }

    /** What is coming up, day by day, for the "Planning" widget: the next [days] days from [now],
     *  only days with something on them, and today without what has already ended. */
    fun upcoming(now: Long, days: Int, input: ScheduleInput, membership: Membership, settings: PlannerSettings, zone: ZoneId): List<Pair<LocalDate, List<AgendaItem>>> {
        val today = Dates.dayOf(now, zone)
        return (0 until days).mapNotNull { i ->
            val d = today.plusDays(i.toLong())
            val from = Dates.startOfDay(d, zone)
            // A multi-day item shows once, on the first day it is still on; one that stood for the whole day before (out of
            // office) shows its last hours too.
            val lastPart = { a: AgendaItem -> a.event?.let { !it.allDay && WholeDay.covers(it, Dates.startOfDay(d.minusDays(1), zone), from) } == true }
            val items = day(d, input, membership, settings, zone, today).filter { stillShown(it, now) && (i == 0 || it.start >= from || it.allDay || lastPart(it)) }
            if (items.isEmpty()) null else d to items
        }
    }

    /**
     * [days] (as [upcoming]) with the routine moments the calendar shows ([Routines.calendarMoments])
     * of each of the [count] days from today put in by time, so a day with only a routine shows too.
     */
    fun withRoutines(
        days: List<Pair<LocalDate, List<AgendaItem>>>,
        count: Int,
        routines: List<Routine>,
        logs: List<RoutineLog>,
        now: java.time.LocalDateTime,
        zone: ZoneId,
        series: Set<String> = emptySet(),
    ): List<Pair<LocalDate, List<AgendaItem>>> {
        // No routines (or a widget that hides all their categories): a planned routine's event still stays out.
        if (routines.isEmpty()) return days.mapNotNull { (d, items) -> items.filter { it.event?.routineId == null }.takeIf { it.isNotEmpty() }?.let { d to it } }
        val byDay = days.toMap()
        val today = now.toLocalDate()
        return (0 until count).mapNotNull { i ->
            val d = today.plusDays(i.toLong())
            val moments = Routines.calendarMoments(routines, logs, d, now, series).map { routineItem(it, zone) }
            // A planned routine's event shows as the routine.
            val items = byDay[d].orEmpty().filter { it.event?.routineId == null }
            if (moments.isEmpty()) return@mapNotNull if (items.isEmpty()) null else d to items
            d to (items + moments).sortedWith(ORDER)
        }
    }

    /**
     * The days of [byDay] (a week, past days too) with their routine moments put in by time and a
     * planned routine's event left out, as [withRoutines] does for the coming days (the Week widget).
     */
    fun withRoutinesOn(
        byDay: Map<LocalDate, List<AgendaItem>>,
        routines: List<Routine>,
        logs: List<RoutineLog>,
        now: java.time.LocalDateTime,
        zone: ZoneId,
        series: Set<String> = emptySet(),
    ): Map<LocalDate, List<AgendaItem>> {
        if (routines.isEmpty()) return byDay.mapValues { (_, list) -> list.filter { it.event?.routineId == null } }
        return byDay.mapValues { (d, list) ->
            val items = list.filter { it.event?.routineId == null }
            val moments = Routines.calendarMoments(routines, logs, d, now, series).map { routineItem(it, zone) }
            if (moments.isEmpty()) items else (items + moments).sortedWith(ORDER)
        }
    }

    /** A routine moment as an agenda item: half an hour at its time, or the whole day without one. */
    fun routineItem(m: CalMoment, zone: ZoneId): AgendaItem {
        val day = LocalDate.parse(m.day)
        val dayStart = Dates.startOfDay(day, zone)
        val start = m.time?.let { Dates.at(day, Routines.minutes(it), zone) } ?: dayStart
        val end = if (m.time != null) start + (m.log?.event?.minutes ?: 30) * Dates.MINUTE else Dates.startOfDay(day.plusDays(1), zone)
        return AgendaItem("routine:${m.id}", m.routine.name, start, end, m.time == null, null, routine = m)
    }

    /**
     * The events for the widgets and the reminders: what the app loaded for the range it shows,
     * and the separately loaded coming days ([ahead]) outside that range. Inside the app's range
     * its own list wins, so a change made in the app shows at once.
     */
    fun withAhead(events: List<CalEvent>, rangeFrom: Long, rangeTo: Long, ahead: List<CalEvent>): List<CalEvent> {
        if (ahead.isEmpty()) return events
        val keys = events.mapTo(HashSet()) { it.key }
        return events + ahead.filter { it.key !in keys && (it.end <= rangeFrom || it.start >= rangeTo) }
    }

    /** Planned minutes per day (events that are busy plus loose tasks), for the week widget. */
    fun load(day: LocalDate, input: ScheduleInput, membership: Membership, settings: PlannerSettings, zone: ZoneId): Long {
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        return day(day, input, membership, settings, zone).filter { !it.allDay && it.event?.free != true }
            .sumOf { (minOf(it.end, to) - maxOf(it.start, from)).coerceAtLeast(0) } / Dates.MINUTE
    }

    /**
     * Tasks (by title and project) and events (by title, place and description) that hold every word of
     * [query], accents and capitals aside. Titles that begin with it come first, then those that hold
     * it; then the nearest: upcoming (and running) ones from the soonest, then past ones from the latest
     * (AI testers, 2026-12-11: a list that began weeks ago). Windows: search (lib/commands.js).
     */
    fun search(query: String, input: ScheduleInput, settings: PlannerSettings, limit: Int = 50, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Pair<List<Task>, List<CalEvent>> {
        val asked = SearchText.fold(query)
        val words = asked.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList<Task>() to emptyList()
        /** 0: the title begins with it, 1: holds it, 2: the words are spread; null: not found. */
        fun score(title: String, extra: String): Int? {
            val t = SearchText.fold(title)
            val all = t + " " + SearchText.fold(extra)
            return if (!words.all { it in all }) null else if (t.startsWith(asked)) 0 else if (asked in t) 1 else 2
        }
        /** Upcoming and running ones, soonest first, before past ones, latest first; no date last. */
        fun nearness(start: Long?, end: Long?): Long = when {
            start == null || end == null -> Long.MAX_VALUE
            end >= now -> start - now
            else -> PAST + (now - start)
        }
        fun near(t: Task): Long {
            val planned = t.ps ?: t.deadlineFull ?: t.deadline
            val start = Dates.parse(planned, zone)
            val until = if (planned == t.ps) Dates.parse(t.pe, zone) else null
            return nearness(start, until ?: if (planned != null && Dates.isDateOnly(planned)) start?.plus(Dates.DAY - 1) else start)
        }
        fun <T> found(all: List<T>, score: (T) -> Int?, near: (T) -> Long): List<T> =
            all.mapNotNull { x -> score(x)?.let { Triple(x, it, near(x)) } }.sortedWith(compareBy({ it.second }, { it.third })).take(limit).map { it.first }
        val tasks = found(input.tasks.filter { !it.done }, { score(it.title, settings.project(it.projectId)?.name.orEmpty()) }, ::near)
        val events = found(input.events.filter { visible(it, settings) }, { score(it.title, it.location + " " + it.description) }) { nearness(it.start, it.end) }
        return tasks to events
    }

    /** Puts everything past after everything to come ([search]). */
    private const val PAST = 1_000_000_000_000_000L
}

/**
 * The height of an item in the Planning list (Wim, 2026-12-03; the same as the PC's
 * `scheduleItemHeight`): it grows with the item's length, from 44 dp for a short one up to 112 dp
 * from four hours on, so a long event never takes the screen. An all-day item (`minutes` null) is
 * one slim line: 36 dp (Wim, 2026-12-29).
 */
object ScheduleItemSize {
    const val MIN = 44
    const val MAX = 112
    const val PER_HOUR = 17
    const val ALL_DAY = 36

    fun height(minutes: Long?): Int {
        if (minutes == null) return ALL_DAY
        val h = MIN + minutes.coerceAtLeast(0) / 60.0 * PER_HOUR
        return Math.round(minOf(MAX.toDouble(), h)).toInt()
    }
}
