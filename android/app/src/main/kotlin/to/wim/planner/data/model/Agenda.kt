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
     * A task planned before today and not done, shown on today (Wim, 2026-12-08): its old day shows
     * in the error colour where the time would be. [slotName]: the time slot it was in, if known.
     */
    val overdue: Boolean = false,
    val slotName: String? = null,
    /** On the day line instead of in the list ([DayLabels]): an all-day event of a compact calendar, a whole day away or a working location. */
    val label: DayLabels.Kind? = null,
    /**
     * The day line icon's key and colour: a compact calendar's own icon ([DayLabels.calIcon]) in the
     * item's colour, out of office and working location in their calendar's colour (Wim, 2026-12-10).
     */
    val labelIcon: String? = null,
    val labelColor: String? = null,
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

    /** On in Settings, or a time slot in a project's slot calendar (shown even when that calendar is off). */
    fun visible(e: CalEvent, s: PlannerSettings) = (s.cal[e.calendarId]?.on != false || Slots.isSlot(e, s)) && !e.declined

    /**
     * The tasks [Planning.carriesOver] brings to [today], oldest planning first, each with the name of
     * the time slot it was in (from the loaded events; null when it was loose or the slot isn't loaded).
     */
    fun overdue(today: LocalDate, input: ScheduleInput, membership: Membership, settings: PlannerSettings, zone: ZoneId): List<Pair<Task, String?>> =
        input.tasks.filter { Planning.carriesOver(it, today, zone) }
            .sortedWith(compareBy({ Planning.planOf(it, zone)?.start ?: 0L }, { it.title.lowercase() }))
            .map { t ->
                val host = membership.hostOf[t.id]?.let { k -> input.events.firstOrNull { it.key == k } }?.takeIf { Slots.isSlot(it, settings) }
                t to host?.let { e -> settings.project(Slots.parse(e.description, e.title, settings).projectId)?.name ?: e.title }
            }

    /**
     * Events and loose tasks on [day], all-day first, then by start. With [today], an open task whose
     * planning ended before today leaves its old day, also its time slot or meeting there (Wim,
     * 2026-12-12), and one without a deadline ([Planning.carriesOver]) shows on today first, loose,
     * among the all-day items, as an item with `overdue` (Wim, 2026-12-08). One with a deadline shows
     * only in Taken.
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
            val slot = Slots.isSlot(e, settings)
            val project = if (slot) settings.project(Slots.parse(e.description, e.title, settings).projectId) else null
            val color = project?.color ?: EventStyle.color(e, settings.project(e.projectId)?.color, calColor(e))
            AgendaItem(
                e.key, e.title, e.start, e.end, e.allDay, color, event = e, tasks = Planning.shownIn(membership.members[e.key].orEmpty(), today, zone), slot = slot,
                label = if (slot) null else DayLabels.kind(e, from, to, settings),
                labelIcon = DayLabels.calIcon(settings, e.calendarId),
                labelColor = if (e.eventType == StatusEvents.AWAY || e.eventType == StatusEvents.WORK_LOCATION) calColor(e) ?: color else color,
            )
        }
        val tasks = input.tasks.filter { !it.done && membership.hostOf[it.id] == null && (today == null || !Planning.plannedPast(it, today, zone)) }.mapNotNull { t ->
            val p = Planning.planOf(t, zone) ?: return@mapNotNull null
            val end = Planning.shownEnd(t, p)
            if (p.start >= to || end <= from) return@mapNotNull null
            AgendaItem("task:${t.id}", t.title, p.start, end, p.allDay, settings.project(t.projectId)?.color, task = t)
        }
        val hereKeys = events.mapTo(HashSet()) { it.key }
        val overdue = if (today == null || day != today) emptyList() else overdue(today, input, membership, settings, zone)
            .filter { (t, _) -> membership.hostOf[t.id] !in hereKeys }
            .map { (t, slot) -> AgendaItem("task:${t.id}", t.title, from, to, true, settings.project(t.projectId)?.color, task = t, overdue = true, slotName = slot) }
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
     * Whether [a] fades as over at [now]: an event once it has ended; a time slot that holds open
     * tasks only after the day it ends on (Wim, 2026-12-12). An open task never fades.
     */
    fun past(a: AgendaItem, now: Long, zone: ZoneId): Boolean =
        a.task == null && a.event != null && Planning.fadeAt(a.event.end, a.slot && a.tasks.any { !it.done }, zone) <= now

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
