package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId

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
     * A task not done on its planned day, shown on a following day up to today (Wim, 2026-12-08 and
     * 2026-12-22): its old day shows in the error colour where the time would be.
     */
    val overdue: Boolean = false,
    /** A planned routine moment (docs/planner-spec.md, "Routines"): neutral, with the routine's icon. */
    val routine: CalMoment? = null,
    /** On the day line instead of in the list ([DayLabels]): an all-day event of a compact calendar, a whole day away or a working location. */
    val label: DayLabels.Kind? = null,
    /**
     * The day line icon's key and colour: a compact calendar's own icon ([DayLabels.calIcon]) in the
     * item's colour, out of office and working location in their calendar's colour (Wim, 2026-12-10).
     */
    val labelIcon: String? = null,
    val labelColor: String? = null,
) {
    /**
     * What makes days share one bar ([to.wim.planner.ui.calendar.MonthLayout]): an [overdue] task is a
     * separate item on each day, never one bar over them (Wim, 2026-12-22).
     */
    val barKey: String get() = if (overdue) "$key@$start" else key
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
     * The tasks [Planning.carriesOver] brings to [day] (today, or a day before it the task was already
     * open on), oldest planning first, loose: without the time slot they were in (Wim, 2026-12-12: its
     * name isn't needed).
     */
    fun overdue(day: LocalDate, input: ScheduleInput, zone: ZoneId): List<Task> =
        input.tasks.filter { Planning.carriesOver(it, day, zone) }
            .sortedWith(compareBy({ Planning.planOf(it, zone)?.start ?: 0L }, { it.title.lowercase() }))

    /**
     * Events and loose tasks on [day], all-day first, then by start. An open task stays on its own day,
     * in its time slot or meeting too (Wim, 2026-12-12). With [today], one without a deadline whose
     * planning is over ([Planning.carriesOver]) also shows on every following day up to today, first,
     * loose, among the all-day items, as an item with `overdue` (Wim, 2026-12-08 and 2026-12-22).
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
        val calColor = { e: CalEvent -> settings.cal[e.calendarId]?.color ?: input.calendars.firstOrNull { it.id == e.calendarId }?.color }
        val events = input.events.filter { visible(it, settings) && it.start < to && it.end > from }.map { e ->
            val slot = EventKinds.of(e, settings) == EventKinds.Kind.SLOT
            val project = if (slot) settings.project(EventKinds.projectId(e, settings)) else null
            val color = project?.color ?: EventStyle.color(e, settings.project(e.projectId)?.color, calColor(e))
            AgendaItem(
                e.key, e.title, e.start, e.end, e.allDay, color, event = e, tasks = membership.members[e.key].orEmpty(), slot = slot,
                label = if (slot) null else DayLabels.kind(e, from, to, settings),
                labelIcon = DayLabels.calIcon(settings, e.calendarId),
                labelColor = if (e.eventType == StatusEvents.AWAY || e.eventType == StatusEvents.WORK_LOCATION) calColor(e) ?: color else color,
            )
        }
        val tasks = input.tasks.filter { !it.done && membership.hostOf[it.id] == null }.mapNotNull { t ->
            val p = Planning.planOf(t, zone) ?: return@mapNotNull null
            val end = Planning.shownEnd(t, p)
            if (p.start >= to || end <= from) return@mapNotNull null
            AgendaItem("task:${t.id}", t.title, p.start, end, p.allDay, settings.project(t.projectId)?.color, task = t)
        }
        val hereKeys = events.mapTo(HashSet()) { it.key }
        val overdue = if (today == null || day > today) emptyList() else overdue(day, input, zone)
            .filter { t -> membership.hostOf[t.id] !in hereKeys }
            .map { t -> AgendaItem("task:${t.id}", t.title, from, to, true, settings.project(t.projectId)?.color, task = t, overdue = true) }
        return overdue + (events + tasks).sortedWith(compareBy({ !it.allDay }, { it.start }, { it.title.lowercase() }))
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
        // The last shown day an open task still comes to.
        val lastCarried = today?.let { t -> days.filter { it <= t }.maxOrNull() }
        val near = input.copy(
            // The events stay whole when today or a day before it is shown: an overdue task's slot may lie before these days.
            events = if (lastCarried != null) input.events else input.events.filter { it.start < to && it.end > from },
            tasks = input.tasks.filter { t ->
                Planning.planOf(t, zone)?.let { it.start < to && it.end > from } == true || (lastCarried != null && Planning.carriesOver(t, lastCarried, zone))
            },
        )
        return days.associateWith { day(it, near, membership, settings, zone, today) }
    }

    /**
     * The Planning view (as Google Calendar's schedule): [days] that have something on them, each
     * with its agenda; [today] always shows, even when empty. Days whose events are not loaded yet
     * ([loaded] false) are left out, so nothing flashes up in the wrong place.
     */
    fun schedule(
        days: List<LocalDate>,
        today: LocalDate,
        input: ScheduleInput,
        membership: Membership,
        settings: PlannerSettings,
        zone: ZoneId,
        loaded: (LocalDate) -> Boolean,
    ): List<Pair<LocalDate, List<AgendaItem>>> = days.filter(loaded).mapNotNull { d ->
        val items = day(d, input, membership, settings, zone, today)
        if (items.isEmpty() && d != today) null else d to items
    }

    /** The day line's groups of a day's items in the icon order ([DayLabels.groups]); the rest is [unlabelled]. */
    fun labelGroups(items: List<AgendaItem>, settings: PlannerSettings): List<DayLabels.Group<AgendaItem>> =
        DayLabels.groups(items.filter { it.label != null && it.event != null }, { it.label!! }, { it.event!!.calendarId }, DayLabels.rank(settings))

    fun unlabelled(items: List<AgendaItem>): List<AgendaItem> = items.filter { it.label == null }

    /** The next thing that has not ended yet (timed items only), for the "Volgende" widget. */
    fun next(now: Long, input: ScheduleInput, membership: Membership, settings: PlannerSettings, zone: ZoneId): AgendaItem? {
        val today = Dates.dayOf(now, zone)
        return (0L..1L).asSequence().flatMap { day(today.plusDays(it), input, membership, settings, zone, today) }
            .filter { !it.allDay && it.label == null && it.end > now }.minByOrNull { it.start }
    }

    /**
     * Whether an item of today still shows in the widgets' lists at [now]: all day, not ended yet, or
     * holding a task that is not done (Wim, 2026-12-08: a Google task planned at 12:00 and not ticked
     * off vanished from the widget at 12:00). An ended time slot or meeting stays with its open tasks.
     */
    fun stillShown(a: AgendaItem, now: Long): Boolean =
        a.allDay || a.end > now || a.task?.done == false || a.tasks.any { !it.done }

    /**
     * Whether [a] fades as over at [now]: an event once it has ended; an open task, and a time slot or
     * meeting that holds open tasks, only after the day they end on (Wim, 2026-12-12). A task brought
     * to a later day ([AgendaItem.overdue]) never fades. Windows: lib/planning.js blockPast.
     */
    fun past(a: AgendaItem, now: Long, zone: ZoneId): Boolean = when {
        a.task != null -> !a.overdue && !a.task.done && Planning.fadeAt(a.end, true, zone) <= now
        a.event != null -> Planning.fadeAt(a.event.end, a.tasks.any { !it.done }, zone) <= now
        else -> false
    }

    /** What is coming up, day by day, for the "Planning" widget: the next [days] days from [now],
     *  only days with something on them, and today without what has already ended. */
    fun upcoming(now: Long, days: Int, input: ScheduleInput, membership: Membership, settings: PlannerSettings, zone: ZoneId): List<Pair<LocalDate, List<AgendaItem>>> {
        val today = Dates.dayOf(now, zone)
        return (0 until days).mapNotNull { i ->
            val d = today.plusDays(i.toLong())
            // A multi-day item shows once, on the first day it is still on.
            val items = day(d, input, membership, settings, zone, today).filter { stillShown(it, now) && (i == 0 || it.start >= Dates.startOfDay(d, zone) || it.allDay || it.label != null) }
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
            val overdue = items.filter { it.overdue }
            d to overdue + (items - overdue.toSet() + moments).sortedWith(compareBy({ !it.allDay }, { it.start }, { it.title.lowercase() }))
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
            if (moments.isEmpty()) items else (items + moments).sortedWith(compareBy({ !it.allDay }, { it.start }, { it.title.lowercase() }))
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
     * Tasks and events whose title (or a task's project name) holds every word of [query]. Events
     * nearest first: upcoming (and running) ones from the soonest, then past ones from the latest
     * (AI testers, 2026-12-11: a list that began weeks ago; as on Windows).
     */
    fun search(query: String, input: ScheduleInput, settings: PlannerSettings, limit: Int = 50, now: Long = System.currentTimeMillis()): Pair<List<Task>, List<CalEvent>> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList<Task>() to emptyList()
        fun hit(text: String) = text.lowercase().let { t -> words.all { it in t } }
        val tasks = input.tasks.filter { !it.done && hit(it.title + " " + settings.project(it.projectId)?.name.orEmpty()) }.take(limit)
        val events = input.events.filter { visible(it, settings) && hit(it.title + " " + it.location) }
            .sortedWith(compareBy<CalEvent> { it.end < now }.thenBy { if (it.end < now) now - it.start else it.start - now })
            .take(limit)
        return tasks to events
    }
}

/**
 * The height of an item in the Planning list (Wim, 2026-12-03; the same as the PC's
 * `scheduleItemHeight`): it grows with the item's length, from 44 dp for a short one up to 112 dp
 * from four hours on, so a long event never takes the screen. An all-day item (`minutes` null) is
 * medium high: 64 dp.
 */
object ScheduleItemSize {
    const val MIN = 44
    const val MAX = 112
    const val PER_HOUR = 17
    const val ALL_DAY = 64

    fun height(minutes: Long?): Int {
        if (minutes == null) return ALL_DAY
        val h = MIN + minutes.coerceAtLeast(0) / 60.0 * PER_HOUR
        return Math.round(minOf(MAX.toDouble(), h)).toInt()
    }
}
