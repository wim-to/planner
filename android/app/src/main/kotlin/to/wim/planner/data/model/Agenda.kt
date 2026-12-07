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
)

/** Day agendas for the widgets and the month view, and search. Plain, so it is unit tested. */
object Agenda {
    /**
     * True when the events of [dayStart, dayEnd) are loaded ([rangeFrom, rangeTo) is the loaded
     * range; 0, 0 = nothing loaded yet). Until then planned tasks stay hidden on that day, so a task
     * that belongs in a time slot or meeting does not flash up as a loose block first.
     */
    fun eventsLoaded(rangeFrom: Long, rangeTo: Long, dayStart: Long, dayEnd: Long): Boolean =
        rangeTo > rangeFrom && dayStart >= rangeFrom && dayEnd <= rangeTo

    fun visible(e: CalEvent, s: PlannerSettings) = (s.cal[e.calendarId]?.on != false || e.calendarId == s.slotCal) && !e.declined

    fun projectVisible(t: Task, s: PlannerSettings) = s.project(t.projectId)?.hidden != true

    /** Events and loose tasks on [day], all-day first, then by start. */
    fun day(
        day: LocalDate,
        input: ScheduleInput,
        membership: Membership,
        settings: PlannerSettings,
        zone: ZoneId,
    ): List<AgendaItem> {
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        val calColor = { e: CalEvent -> settings.cal[e.calendarId]?.color ?: input.calendars.firstOrNull { it.id == e.calendarId }?.color }
        val events = input.events.filter { visible(it, settings) && it.start < to && it.end > from }.map { e ->
            val slot = e.calendarId == settings.slotCal && !StatusEvents.isStatus(e)
            val project = if (slot) settings.project(Slots.parse(e.description, e.title, settings).projectId) else null
            val color = project?.color ?: EventStyle.color(e, settings.project(e.projectId)?.color, calColor(e))
            AgendaItem(e.key, e.title, e.start, e.end, e.allDay, color, event = e, tasks = membership.members[e.key].orEmpty(), slot = slot)
        }
        val tasks = input.tasks.filter { !it.done && projectVisible(it, settings) && membership.hostOf[it.id] == null }.mapNotNull { t ->
            val p = Planning.planOf(t, zone) ?: return@mapNotNull null
            val end = Planning.shownEnd(t, p)
            if (p.start >= to || end <= from) return@mapNotNull null
            AgendaItem("task:${t.id}", t.title, p.start, end, p.allDay, settings.project(t.projectId)?.color, task = t)
        }
        return (events + tasks).sortedWith(compareBy({ !it.allDay }, { it.start }, { it.title.lowercase() }))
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
    ): Map<LocalDate, List<AgendaItem>> {
        if (days.isEmpty()) return emptyMap()
        val from = Dates.startOfDay(days.min(), zone)
        val to = Dates.startOfDay(days.max().plusDays(1), zone)
        val near = input.copy(
            events = input.events.filter { it.start < to && it.end > from },
            tasks = input.tasks.filter { t -> Planning.planOf(t, zone)?.let { it.start < to && it.end > from } == true },
        )
        return days.associateWith { day(it, near, membership, settings, zone) }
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
        val items = day(d, input, membership, settings, zone)
        if (items.isEmpty() && d != today) null else d to items
    }

    /** The next thing that has not ended yet (timed items only), for the "Volgende" widget. */
    fun next(now: Long, input: ScheduleInput, membership: Membership, settings: PlannerSettings, zone: ZoneId): AgendaItem? {
        val today = Dates.dayOf(now, zone)
        return (0L..1L).asSequence().flatMap { day(today.plusDays(it), input, membership, settings, zone) }
            .filter { !it.allDay && it.end > now }.minByOrNull { it.start }
    }

    /** What is coming up, day by day, for the "Planning" widget: the next [days] days from [now],
     *  only days with something on them, and today without what has already ended. */
    fun upcoming(now: Long, days: Int, input: ScheduleInput, membership: Membership, settings: PlannerSettings, zone: ZoneId): List<Pair<LocalDate, List<AgendaItem>>> {
        val today = Dates.dayOf(now, zone)
        return (0 until days).mapNotNull { i ->
            val d = today.plusDays(i.toLong())
            // A multi-day item shows once, on the first day it is still on.
            val items = day(d, input, membership, settings, zone).filter { (it.allDay || it.end > now) && (i == 0 || it.start >= Dates.startOfDay(d, zone) || it.allDay) }
            if (items.isEmpty()) null else d to items
        }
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

    /** Tasks and events whose title (or a task's project name) holds every word of [query]. */
    fun search(query: String, input: ScheduleInput, settings: PlannerSettings, limit: Int = 50): Pair<List<Task>, List<CalEvent>> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList<Task>() to emptyList()
        fun hit(text: String) = text.lowercase().let { t -> words.all { it in t } }
        val tasks = input.tasks.filter { !it.done && hit(it.title + " " + settings.project(it.projectId)?.name.orEmpty()) }.take(limit)
        val events = input.events.filter { visible(it, settings) && hit(it.title + " " + it.location) }.sortedBy { it.start }.take(limit)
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
