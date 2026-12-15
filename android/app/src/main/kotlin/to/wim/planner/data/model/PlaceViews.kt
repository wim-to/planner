package to.wim.planner.data.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The three places of the redesign (docs/redesign/step4-6.md section 1): what Vandaag, Te plannen,
 * Overzicht and a project page show, as plain rules. The screens only draw what these return.
 * Windows/web: lib/placeViews.js, with the same test cases (PlaceViewsTest, named after the
 * section numbers). Not `Places`: that name holds the Maps place suggestions.
 */
object PlaceViews {
    // ------------------------------------------------------------------ 1.1 Vandaag

    enum class Kind { BLOCK, MEETING, EVENT, TASK, ROUTINE, TIMER }

    /** A timed item of today: an event (block, meeting or appointment), a loose planned task or a routine moment. */
    data class Item(
        val kind: Kind,
        /** The agenda item ([AgendaItem.key]: the event's key, "task:<id>" or "routine:<moment id>"). */
        val item: AgendaItem,
        /** A block's routine moments, after its tasks ([AgendaItem.tasks]). */
        val routines: List<CalMoment> = emptyList(),
    ) {
        val start: Long get() = item.start
        val end: Long get() = item.end
    }

    /**
     * What goes on now: the block or appointment ([item], [kind] BLOCK, MEETING or EVENT) with its
     * open [tasks], its [routines] still to do and the running [timer] when it belongs to it (the
     * block's project, or one of its tasks); or a running timer alone ([kind] TIMER, [item] null).
     */
    data class Now(
        val kind: Kind,
        val item: Item? = null,
        val projectId: String? = null,
        val tasks: List<Task> = emptyList(),
        val routines: List<CalMoment> = emptyList(),
        val timer: TimeEntry? = null,
    )

    /** Nothing goes on: the next timed item of today and the last two time entries (Recent chips). */
    data class Idle(val next: Item?, val recent: List<TimeEntry>)

    /** A row of Nog te doen: a [task], a count routine behind in its period ([routine], [progress]) or a whole-day routine [moment]. */
    data class Todo(val task: Task? = null, val routine: Routine? = null, val progress: CountProgress? = null, val moment: CalMoment? = null)

    /** A task in Te laat, with its red [day]: the deadline that passed, or the last day of a past planning. */
    data class LateTask(val task: Task, val day: LocalDate)

    data class Today(
        val now: Now?,
        /** The running timer shown (the newest), whether or not it belongs to [now]. */
        val timer: TimeEntry?,
        /** How many timers run (more than one: "2 timers lopen"). */
        val runningCount: Int,
        /** Only when [now] is null. */
        val idle: Idle?,
        /** Today's all-day events: compact calendars' days (holidays, birthdays), then the others. */
        val allDay: List<CalEvent>,
        /** The rest of today from now, in time order. */
        val later: List<Item>,
        val todo: List<Todo>,
        val late: List<LateTask>,
    )

    /** Out of office and a working location show nowhere in the places. */
    private fun statusApart(e: CalEvent) = e.eventType == StatusEvents.AWAY || e.eventType == StatusEvents.WORK_LOCATION

    private fun idKey(id: String?) = id.orEmpty().replace("-", "").lowercase()

    /** Whether a running time entry belongs to [projectId] or to one of [tasks]. */
    private fun belongs(timer: TimeEntry, projectId: String?, tasks: List<Task>): Boolean {
        if (projectId != null && timer.projectId == projectId) return true
        val ids = tasks.mapTo(HashSet()) { idKey(it.rawId) }
        return timer.taskIds.any { idKey(it) in ids }
    }

    /** Whether an open task is late (Te laat): its deadline passed, or it has none and its planning ended before today. */
    fun lateTask(t: Task, now: Long, zone: ZoneId): Boolean =
        !t.done && (Planning.isLate(t, now, zone) || Planning.carriesOver(t, Dates.dayOf(now, zone), zone))

    /** The red day of a late task: its deadline's day, or the last day of a planning that ended before today. */
    private fun lateDay(t: Task, now: Long, zone: ZoneId): LocalDate? {
        if (!t.deadline.isNullOrBlank() && Planning.isLate(t, now, zone)) {
            val v = t.deadlineFull ?: t.deadline
            return if (Dates.isDateOnly(v)) Dates.parseDay(v) else Dates.parse(v, zone)?.let { Dates.dayOf(it, zone) }
        }
        val p = Planning.planOf(t, zone) ?: return null
        return Dates.dayOf(Planning.shownEnd(t, p) - 1, zone)
    }

    /** Whether an open task is due today: its deadline is today (a day, or a moment not passed yet). */
    private fun dueToday(t: Task, now: Long, zone: ZoneId): Boolean {
        val v = t.deadlineFull ?: t.deadline ?: return false
        if (Planning.isLate(t, now, zone)) return false
        val day = if (Dates.isDateOnly(v)) Dates.parseDay(v) else Dates.parse(v, zone)?.let { Dates.dayOf(it, zone) }
        return day == Dates.dayOf(now, zone)
    }

    /** Whether a task is planned today for the whole day (no time). */
    private fun plannedTodayAllDay(t: Task, now: Long, zone: ZoneId): Boolean {
        val p = Planning.planOf(t, zone) ?: return false
        val d0 = Dates.startOfDay(Dates.dayOf(now, zone), zone)
        return p.allDay && p.start <= d0 && p.end > d0
    }

    /**
     * The routine moments of [day] for Vandaag: the planned ones of the calendar
     * ([Routines.calendarMoments], Altijd inplannen too) and today's fixed moments without a page
     * that are still open (in the hour before they count as missed too).
     */
    private fun todayMoments(routines: List<Routine>, logs: List<RoutineLog>, day: LocalDate, now: LocalDateTime): List<CalMoment> {
        val planned = Routines.calendarMoments(routines, logs, day, now)
        val shown = planned.mapTo(HashSet()) { "${it.routine.key}|${it.time.orEmpty()}" }
        val key = day.toString()
        val extra = mutableListOf<CalMoment>()
        for (r in routines) {
            if (r.paused || r.isCount || r.always) continue
            Routines.momentStates(r, day, logs, now).forEachIndexed { i, s ->
                if (s.state != "open" || s.log != null || "${r.key}|${s.time.orEmpty()}" in shown) return@forEachIndexed
                extra += CalMoment("rt:${r.key}:$key:$i", key, r, s.time, "open", null)
            }
        }
        return (planned + extra).sortedWith(compareBy<CalMoment> { it.time.orEmpty() }.thenBy { it.routine.name })
    }

    /** The kind of an event: a block (it has a project, or is a former time slot), a meeting (guests) or an appointment. */
    private fun kindOf(e: CalEvent, settings: PlannerSettings) = when {
        Slots.isSlot(e, settings) || WeekGoal.blockProjectId(e, settings) != null -> Kind.BLOCK
        e.guests.isNotEmpty() -> Kind.MEETING
        else -> Kind.EVENT
    }

    /** One restart chip per project, task and description (ignoring case): the same timer twice is one chip. */
    private fun recentKey(e: TimeEntry) = "${e.projectId}|${e.taskIds.firstOrNull()?.let(::idKey).orEmpty()}|${e.description.trim().lowercase()}"

    /**
     * 1.1 Vandaag at [now]. [input]: the loaded events, tasks and time entries (the running ones
     * and the recent ones); [membership]: the tasks in each event; [hiddenCalendars]: the calendars
     * the device's filter leaves out. Done tasks, paused routines, events of calendars that are off,
     * declined events, out of office and working locations never show.
     */
    fun today(
        now: Long,
        input: ScheduleInput,
        membership: Membership,
        routines: List<Routine>,
        logs: List<RoutineLog>,
        settings: PlannerSettings,
        zone: ZoneId,
        hiddenCalendars: Set<String> = emptySet(),
    ): Today {
        val day = Dates.dayOf(now, zone)
        val nowAt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone)
        val open = input.tasks.filter { !it.done }
        val events = input.events.filter { Agenda.visible(it, settings) && it.calendarId !in hiddenCalendars && !statusApart(it) }
        val active = routines.filter { !it.paused }
        val moments = todayMoments(active, logs, day, nowAt)
        val hosts = TimeBlock.routineHosts(moments, events, settings, zone)
        val agenda = Agenda.day(day, input.copy(events = events, tasks = open), membership, settings, zone)

        // Timed items: events, loose tasks, routine moments not inside a block.
        val timed = agenda.filter { !it.allDay && it.label == null }.map { a ->
            when {
                a.event != null -> Item(kindOf(a.event, settings), a, moments.filter { hosts[it.id] == a.event.key })
                else -> Item(Kind.TASK, a)
            }
        } + moments.filter { it.time != null && it.id !in hosts }.map { Item(Kind.ROUTINE, Agenda.routineItem(it, zone)) }

        // Now: the block or appointment going on, a block first, the latest start first.
        val going = timed.filter { it.item.event != null && it.start <= now && it.end > now }
            .sortedWith(compareByDescending<Item> { it.kind == Kind.BLOCK }.thenByDescending { it.start })
            .firstOrNull()
        val running = input.entries.filter { it.running }.sortedByDescending { it.start }
        val timer = running.firstOrNull()
        val current = when {
            going != null -> {
                val e = going.item.event!!
                val projectId = EventKinds.projectId(e, settings) ?: e.projectId
                val tasks = going.item.tasks.filter { !it.done }
                Now(
                    going.kind, going, projectId, tasks,
                    going.routines.filter { it.state != "done" && it.state != "skipped" },
                    timer?.takeIf { belongs(it, projectId, tasks) },
                )
            }
            timer != null -> Now(Kind.TIMER, timer = timer)
            else -> null
        }

        // Straks: what is still to come today, the current item left out.
        val later = mutableListOf<Item>()
        val ended = mutableListOf<Task>()
        for (it in timed) {
            if (going != null && it.item.key == going.item.key) continue
            val m = it.item.routine
            if (m != null && (m.state == "done" || m.state == "skipped" || m.state == "missed")) continue
            if (m == null && it.end <= now) {
                it.item.task?.let(ended::add)
                // An ended block's open tasks stay in sight: they move to Nog te doen, as a planned task does.
                ended += it.item.tasks
                continue
            }
            later += it
        }
        later.sortWith(compareBy<Item> { it.start }.thenBy { it.end })
        val allDay = agenda.filter { it.allDay && it.event != null && it.label == DayLabels.Kind.CALENDAR }.map { it.event!! } +
            agenda.filter { it.allDay && it.event != null && it.label == null }.map { it.event!! }

        // Te laat: deadline passed, or planned on a past day without a deadline.
        val late = open.filter { lateTask(it, now, zone) }
            .map { LateTask(it, lateDay(it, now, zone) ?: day) }
            .sortedWith(compareBy<LateTask> { it.day }.thenBy { it.task.title })
        val lateIds = late.mapTo(HashSet()) { it.task.id }

        // Nog te doen: tasks of today not drawn at a time, count routines still behind, whole-day moments.
        val atTime = HashSet<String>()
        for (it in later + listOfNotNull(going)) {
            it.item.task?.let { t -> atTime += t.id }
            it.item.tasks.forEach { t -> atTime += t.id }
        }
        val endedIds = ended.mapTo(HashSet()) { it.id }
        val todoTasks = TaskOrder.sorted(
            open.filter { t -> t.id !in lateIds && t.id !in atTime && (dueToday(t, now, zone) || plannedTodayAllDay(t, now, zone) || t.id in endedIds) },
            zone,
        )
        val rank = Routines.rank(RoutineOrder.of(settings))
        val counts = active.filter { it.isCount }
            .map { Todo(routine = it, progress = Routines.countProgress(it, day, logs, settings.weekStart)) }
            .filter { it.progress!!.done < it.progress.target }
            .sortedWith(compareBy(rank) { it.routine!! })
        val wholeDay = moments.filter { it.time == null && it.state != "done" && it.state != "skipped" }.map { Todo(moment = it) }
        val todo = todoTasks.map { Todo(task = it) } + counts + wholeDay

        // Idle: the next timed item and two restart chips.
        val idle = if (current != null) null else {
            val seen = HashSet<String>()
            val recent = input.entries.filter { !it.running }.sortedByDescending { it.end ?: it.start }
                .filter { seen.add(recentKey(it)) }.take(2)
            Idle(later.firstOrNull { it.start >= now }, recent)
        }
        return Today(current, timer, running.size, idle, allDay, later, todo, late)
    }

    // ------------------------------------------------------------------ 1.2 Te plannen

    /**
     * The Te plannen filter (`planFilter`, this device only): the projects left out ("" = Zonder
     * project). Stored as "1" and then one id per line (an empty line: Zonder project).
     */
    data class PlanFilter(val hidden: Set<String> = emptySet()) {
        val on: Boolean get() = hidden.isNotEmpty()

        fun encode(): String? = if (hidden.isEmpty()) null else (listOf("1") + hidden.sorted()).joinToString("\n")

        companion object {
            fun decode(s: String?): PlanFilter =
                if (s.isNullOrEmpty() || !s.startsWith("1")) PlanFilter() else PlanFilter(s.split("\n").drop(1).toSet())
        }
    }

    /**
     * What of routine [r] is still to plan: a count routine's first period from today with fewer
     * Ingepland and Gedaan pages (Gedaan with its Aantal) than its count ([left], [from]: the
     * period's first day); a fixed-moment one without Altijd inplannen: its due [days] without any
     * page (Overgeslagen counts as dealt with).
     */
    data class PlanRoutine(val routine: Routine, val left: Int = 0, val from: String? = null, val days: List<String> = emptyList())

    /** [r]'s plan from [from] up to [to] (exclusive), never before [today]; null when nothing is still to plan. */
    fun routineToPlan(r: Routine, logs: List<RoutineLog>, from: LocalDate, to: LocalDate, today: LocalDate, weekStart: Int = 1): PlanRoutine? {
        if (r.paused || (!r.isCount && r.always)) return null
        val key = Routines.pageKey(r.id)
        val mine = logs.filter { Routines.pageKey(it.routine) == key }
        val start = maxOf(from, today)
        if (r.isCount) {
            var d = start
            while (d.isBefore(to)) {
                val (pf, pt) = Routines.periodRange(r.period, d, weekStart)
                val pages = mine.filter { (it.state == "planned" || it.state == "done") && it.day >= pf && it.day < pt }
                    .sumOf { if (it.state == "done") it.count.coerceAtLeast(1) else 1 }
                if (pages < r.count) return PlanRoutine(r, left = r.count - pages, from = pf)
                d = LocalDate.parse(pt)
            }
            return null
        }
        val days = generateSequence(start) { it.plusDays(1) }.takeWhile { it.isBefore(to) }
            .filter { d -> Routines.isDue(r, d) && mine.none { it.day == d.toString() } }.map { it.toString() }.toList()
        return if (days.isEmpty()) null else PlanRoutine(r, days = days)
    }

    /** One group of Te plannen: a [project] (null: Zonder project) with its weekly [goal], [tasks] and [routines]. */
    data class PlanGroup(val project: Project?, val goal: GoalRow?, val tasks: List<Task>, val routines: List<PlanRoutine>) {
        val key: String get() = project?.id.orEmpty()
    }

    /**
     * 1.2 Te plannen: one group per project in project order, then Zonder project; groups with
     * nothing (no goal, tasks or routines) are left out. [from]..[to] (exclusive): the shown period;
     * [minutes]: tracked minutes this week per project and [events] with [loadedFrom]/[loadedTo]
     * for the weekly goals; [showPlanned]: also planned tasks; [filter]: `planFilter`.
     */
    fun toPlan(
        now: Long,
        tasks: List<Task>,
        routines: List<Routine>,
        logs: List<RoutineLog>,
        settings: PlannerSettings,
        zone: ZoneId,
        from: LocalDate? = null,
        to: LocalDate? = null,
        showPlanned: Boolean = false,
        filter: PlanFilter = PlanFilter(),
        minutes: Map<String, Long> = emptyMap(),
        events: List<CalEvent> = emptyList(),
        loadedFrom: Long = 0,
        loadedTo: Long = 0,
    ): List<PlanGroup> {
        val today = Dates.dayOf(now, zone)
        val a = from ?: today
        val b = to ?: today.plusDays(7)
        val (wf, wt) = Routines.periodRange("week", today, settings.weekStart)
        val goals = WeekGoal.week(
            settings, minutes, events, TimePeriod(TimePeriod.Kind.WEEK),
            Dates.startOfDay(LocalDate.parse(wf), zone), Dates.startOfDay(LocalDate.parse(wt), zone), now, loadedFrom, loadedTo,
        ).rows
        val open = tasks.filter { !it.done && (showPlanned || Planning.stillToPlan(it, today, zone)) }
        val plannable = Routines.sorted(routines.filter { !it.paused }, RoutineOrder.of(settings))
            .mapNotNull { routineToPlan(it, logs, a, b, today, settings.weekStart) }
        val known = settings.projects.mapTo(HashSet()) { it.id }
        val groups = settings.projects.map { p ->
            PlanGroup(p, goals[p.id], TaskOrder.sorted(open.filter { it.projectId == p.id }, zone), plannable.filter { Routines.projectOf(it.routine, settings.projects)?.id == p.id })
        } + PlanGroup(null, null, TaskOrder.sorted(open.filter { it.projectId !in known }, zone), plannable.filter { Routines.projectOf(it.routine, settings.projects) == null })
        return groups.filter { it.key !in filter.hidden && (it.goal != null || it.tasks.isNotEmpty() || it.routines.isNotEmpty()) }
    }

    // ------------------------------------------------------------------ 1.3 Overzicht

    /** The periods Overzicht offers, in this order. */
    val PERIODS = listOf(TimePeriod.Kind.WEEK, TimePeriod.Kind.MONTH, TimePeriod.Kind.CUSTOM)

    /** Overzicht's periods: Week (the start), Maand, Aangepast; any other is Week. */
    fun overviewPeriod(p: TimePeriod?): TimePeriod {
        val n = p?.let { TimePeriods.normalize(it) } ?: return TimePeriod(TimePeriod.Kind.WEEK)
        return if (n.kind == TimePeriod.Kind.MONTH || n.kind == TimePeriod.Kind.CUSTOM) n else TimePeriod(TimePeriod.Kind.WEEK)
    }

    data class TaskPart(val open: Int, val late: Int)

    /** Routines' [done] and [total] (due) moments in the period, [pct] done (null: none due yet), [missed] (due, not done; skipped don't count) and [low] supplies. */
    data class RoutinePart(val done: Int, val total: Int, val pct: Int?, val missed: Int, val low: Int? = null)

    /** Worked [minutes], the stretch before ([prev]) and the difference ([diff]); null without one. */
    data class TimePart(val minutes: Long, val prev: Long?, val diff: Long?)

    data class Totals(val tasks: TaskPart, val routines: RoutinePart?, val time: TimePart?)

    /** A project card: only the parts the project has (task sources or tasks, active routines, time tracking). */
    data class Card(val project: Project, val tasks: TaskPart?, val routines: RoutinePart?, val tracked: Long?, val goal: GoalRow?)

    data class Rows(val tasks: TaskPart, val routines: Int, val paused: Int, val minutes: Long?)

    data class Overview(val period: TimePeriod, val window: StatsWindow, val totals: Totals, val cards: List<Card>, val rows: Rows)

    /** Whether [p] tracks time (Notion or Toggl). */
    private fun tracks(p: Project) = p.time != null || p.toggl != null

    private fun routinePart(list: List<Routine>, logs: List<RoutineLog>, w: StatsWindow, now: LocalDateTime, weekStart: Int): RoutinePart? {
        if (list.isEmpty()) return null
        val s = Stats.routines(list, logs, w, now, weekStart)
        return RoutinePart(s.done, s.total, s.value, s.total - s.done, list.count(Routines::supplyLow))
    }

    /**
     * 1.3 Overzicht for [period] (Week, Maand, Aangepast) at [now]: the totals in the app's order
     * (tasks, routines, time: only when a project tracks time), one card per project in project
     * order with only the parts it has (the weekly goal in a Week only; without parts no card), and
     * the three rows (Alle taken, Alle routines, Alle registraties).
     */
    fun overview(
        period: TimePeriod?,
        now: Long,
        tasks: List<Task>,
        routines: List<Routine>,
        logs: List<RoutineLog>,
        entries: List<TimeEntry>,
        settings: PlannerSettings,
        zone: ZoneId,
        events: List<CalEvent> = emptyList(),
        loadedFrom: Long = 0,
        loadedTo: Long = 0,
    ): Overview {
        val p = overviewPeriod(period)
        val nowAt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone)
        val w = Stats.window(p, nowAt, settings.weekStart)
        val open = tasks.filter { !it.done }
        val late = open.filter { lateTask(it, now, zone) }
        val active = routines.filter { !it.paused }
        val timing = settings.projects.any(::tracks)
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        val from = ms(w.from)
        val end = minOf(ms(w.to), now + 1)
        val tracked = HashMap<String, Long>()
        var total = 0L
        var prev = 0L
        for (e in entries) {
            val m = ((e.end ?: now) - e.start).coerceAtLeast(0) / Dates.MINUTE
            if (e.start in from until end) {
                total += m
                tracked[e.projectId] = (tracked[e.projectId] ?: 0) + m
            } else if (w.prevFrom != null && e.start >= ms(w.prevFrom) && e.start < ms(w.prevTo!!)) {
                prev += m
            }
        }
        val goals = if (p.kind == TimePeriod.Kind.WEEK) WeekGoal.week(settings, tracked, events, p, from, ms(w.to), now, loadedFrom, loadedTo).rows else emptyMap()
        val cards = settings.projects.mapNotNull { proj ->
            val own = open.filter { it.projectId == proj.id }
            val hasTasks = proj.sources.isNotEmpty() || own.isNotEmpty()
            val rs = active.filter { Routines.projectOf(it, settings.projects)?.id == proj.id }
            val card = Card(
                proj,
                if (hasTasks) TaskPart(own.size, own.count { lateTask(it, now, zone) }) else null,
                routinePart(rs, logs, w, nowAt, settings.weekStart),
                if (tracks(proj)) tracked[proj.id] ?: 0 else null,
                if (tracks(proj) && WeekGoal.normalize(proj.weekGoal) != null) goals[proj.id] else null,
            )
            card.takeIf { it.tasks != null || it.routines != null || it.tracked != null }
        }
        val time = if (timing) TimePart(total, if (w.prevFrom != null) prev else null, if (w.prevFrom != null) total - prev else null) else null
        val taskPart = TaskPart(open.size, late.size)
        return Overview(
            p, w,
            // As the PC: the totals have no low supplies (only the cards do).
            Totals(taskPart, routinePart(active, logs, w, nowAt, settings.weekStart)?.copy(low = null), time),
            cards,
            Rows(taskPart, active.size, routines.size - active.size, if (timing) total else null),
        )
    }

    // ------------------------------------------------------------------ 1.4 Project page

    enum class Tab { TASKS, ROUTINES, TIME, NOTES }

    /** A project page's [tabs] and the [first], which opens first (null: none). */
    data class ProjectPage(val tabs: List<Tab>, val first: Tab?)

    /**
     * 1.4 [p]'s page: Taken when it has task sources, Routines when it has routines, Tijd when it
     * tracks time (Notion or Toggl), Verslagen when it has a meeting-notes database; in that order.
     */
    fun projectPage(p: Project?, routines: List<Routine>, projects: List<Project> = listOfNotNull(p)): ProjectPage {
        if (p == null) return ProjectPage(emptyList(), null)
        val tabs = buildList {
            if (p.sources.isNotEmpty()) add(Tab.TASKS)
            if (routines.any { Routines.projectOf(it, projects)?.id == p.id }) add(Tab.ROUTINES)
            if (tracks(p)) add(Tab.TIME)
            if (p.notes?.db?.isNotBlank() == true) add(Tab.NOTES)
        }
        return ProjectPage(tabs, tabs.firstOrNull())
    }
}
