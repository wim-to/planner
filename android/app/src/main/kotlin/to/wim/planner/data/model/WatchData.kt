package to.wim.planner.data.model

import to.wim.planner.data.repo.PlannerState
import to.wim.planner.watch.WatchDay
import to.wim.planner.watch.WatchEntry
import to.wim.planner.watch.WatchGoal
import to.wim.planner.watch.WatchGroup
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchNow
import to.wim.planner.watch.WatchOverview
import to.wim.planner.watch.WatchToday
import to.wim.planner.watch.WatchTodo
import to.wim.planner.watch.ReminderRules
import to.wim.planner.watch.WatchNotice
import to.wim.planner.watch.WatchOption
import to.wim.planner.watch.WatchRoutine
import to.wim.planner.watch.WatchReminder
import to.wim.planner.watch.WatchReminders
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchTask
import to.wim.planner.watch.WatchCalendar
import to.wim.planner.watch.WatchTarget
import to.wim.planner.watch.WatchTimer
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the watch shows ([WatchSnapshot]), worked out from the phone's data without Android so it
 * is unit tested. The phone sends it over the Data Layer (watch/WatchSync.kt) whenever the widgets
 * are redrawn.
 */
object WatchData {
    /** Today and the days after it that the Kalender page shows: a week (Wim, 2026-12-09). */
    const val DAYS = 7
    /** At most this many tasks in Taken, so the snapshot stays small (the Data Layer takes about 100 KB). */
    const val MAX_TASKS = 40
    /** The answers the watch can send to an invitation, as Google writes them. */
    val ANSWERS = setOf(WatchItem.ACCEPTED, WatchItem.DECLINED, WatchItem.TENTATIVE)
    /** At most this many lines in "Timer starten". */
    const val MAX_STARTS = 8

    /**
     * [st] holds the coming days ([to.wim.planner.data.repo.PlannerRepository.withAhead]); [filter]
     * is Taken's own filter on this phone, so the watch shows the same tasks; [canComplete] tells
     * which tasks their service lets tick off.
     */
    fun build(
        st: PlannerState,
        settings: PlannerSettings,
        filter: PanelTaskFilter,
        now: Long,
        zone: ZoneId,
        signedIn: Boolean,
        canComplete: (Task) -> Boolean,
        /** The language the phone's screens use ([AppLanguage.locale] as a tag), so the watch reads the same. */
        lang: String? = null,
        /** What the watch's own Filter leaves out ([to.wim.planner.watch.WatchFilter]); the running timer always stays. */
        scope: WidgetScope = WidgetScope(),
        /** The routines the watch can tick ([routines]); null when Routines is not set up. */
        routines: List<WatchRoutine>? = null,
        /** Vandaag ([PlaceViews.today], with the watch's Filter applied); null: the watch shows none. */
        place: PlaceViews.Today? = null,
        /** Overzicht for this week ([PlaceViews.overview]); null: the watch shows none. */
        overview: PlaceViews.Overview? = null,
    ): WatchSnapshot {
        val shownState = scope.state(st)
        val d = shownState.data
        val today = Dates.dayOf(now, zone)
        val input = ScheduleInput(d.calendars, d.events, d.tasks, d.entries)
        val days = Agenda.upcoming(now, DAYS, input, st.membership, settings, zone)
        val canTime = { t: Task -> settings.project(t.projectId)?.time?.ready == true }
        fun task(t: Task): WatchTask {
            val p = settings.project(t.projectId)
            val plan = Planning.planOf(t, zone)
            return WatchTask(
                id = t.id,
                title = t.title,
                project = p?.name?.takeIf { it.isNotBlank() },
                color = p?.color,
                deadline = t.deadline,
                late = Planning.isLate(t, now, zone),
                planStart = plan?.start,
                planEnd = plan?.let { Planning.shownEnd(t, it) },
                planAllDay = plan?.allDay == true,
                planNoEnd = plan != null && !plan.allDay && Planning.noEnd(t),
                status = t.status,
                statusGroup = t.statusGroup,
                canTime = canTime(t),
                canComplete = !t.done && canComplete(t),
                deadlineMinute = t.deadline?.let { NewKinds.deadlineMinute(t.deadlineFull, zone) },
                notes = shortNotes(t.notes),
                people = t.people.map { it.name }.filter { it.isNotBlank() },
            )
        }

        val inPanel = d.tasks.filter { TaskGrouping.inPanel(it, filter, today, settings.weekStart, zone) }
        var left = MAX_TASKS
        val groups = TaskGrouping.forWidget(TaskGrouping.group(inPanel, today, settings.weekStart, settings.projects.map { it.id }, zone) { !Planning.inTaken(it, now, zone) })
            .mapNotNull { g ->
                val open = g.open.take(left)
                left -= open.size
                if (open.isEmpty()) null else g.group to open
            }

        val byId = st.data.tasks.associateBy { it.id }
        val dayTasks = days.flatMap { (_, items) -> items.flatMap { listOfNotNull(it.task) + it.tasks } }
        val shown = (groups.flatMap { it.second } + dayTasks).distinctBy { it.id }

        // The running timer always stays, whatever the watch's Filter leaves out.
        val run = st.data.running
        val runTask = run?.taskIds?.firstOrNull()?.let { byId[it] }
        val timer = run?.let { r ->
            val p = settings.project(r.projectId)
            val planned = runTask?.let { t -> Planning.planOf(t, zone)?.takeIf { !it.allDay && !Planning.noEnd(t) }?.let { it.end - it.start } }
            WatchTimer(
                entryId = r.id,
                title = r.description.ifBlank { runTask?.title ?: p?.name.orEmpty() },
                project = p?.name?.takeIf { it.isNotBlank() },
                color = p?.color,
                start = r.start,
                plannedMs = planned,
            )
        }

        val all = (d.entries + shownState.toggl).distinctBy { it.id }
        val worked = WidgetData.worked(all.filter { !it.running }, today, now, zone).sumOf { (it.to - it.from).toLong() }
        val week = weekMinutes(all, st.data.rangeFrom, st.data.rangeTo, today, settings.weekStart, now, zone)
        val dayStart = Dates.startOfDay(today, zone)
        val entries = all.filter { !it.running && it.end != null && it.end > dayStart }.sortedByDescending { it.start }.take(10).map { e ->
            val p = settings.project(e.projectId)
            WatchEntry(e.description.ifBlank { p?.name.orEmpty() }, p?.name?.takeIf { it.isNotBlank() }, p?.color, maxOf(e.start, dayStart), e.end ?: e.start)
        }

        val startTasks = groups.filter { it.first == DeadlineGroup.Late || it.first == DeadlineGroup.Today }.flatMap { it.second } +
            dayTasks.filter { t -> Planning.planOf(t, zone)?.let { Dates.dayOf(it.start, zone) == today } == true }
        val starts = (
            startTasks.filter(canTime).filter { t -> run == null || t.id !in run.taskIds }.distinctBy { it.id }.map { t ->
                val p = settings.project(t.projectId)
                WatchStart(WatchStart.TASK, t.id, t.title, p?.name?.takeIf { it.isNotBlank() }, p?.color)
            } +
                WidgetData.recent((d.recent + d.entries).distinctBy { it.id }, MAX_STARTS)
                    .filter { settings.project(it.projectId)?.time?.ready == true && !it.readOnly }
                    .map { e ->
                        val p = settings.project(e.projectId)
                        WatchStart(WatchStart.ENTRY, e.id, e.description, p?.name?.takeIf { it.isNotBlank() }, p?.color)
                    }
            ).distinctBy { it.title.trim().lowercase() to it.project }.take(MAX_STARTS)

        val rank = DayLabels.rank(settings)
        val itemOf = { a: AgendaItem -> item(a, d.calendars, settings, rank) }
        // Vandaag's tasks are on the watch too (its rows open them).
        val todayTasks = place?.let { t ->
            t.todo.mapNotNull { it.task } + t.late.map { it.task } + (t.now?.tasks.orEmpty()) +
                t.later.flatMap { listOfNotNull(it.item.task) + it.item.tasks }
        }.orEmpty().filter { scope.projectShown(it.projectId) }
        return WatchSnapshot(
            at = now,
            days = days.map { (day, items) -> WatchDay(day.toString(), items.map(itemOf)) },
            tasks = (shown + todayTasks).distinctBy { it.id }.map(::task),
            groups = groups.map { (g, ts) -> WatchGroup(g.name, ts.map { it.id }) },
            running = timer,
            workedMinutes = worked,
            weekMinutes = week,
            entries = entries,
            starts = starts,
            signedIn = signedIn,
            lang = lang,
            timeFormat = settings.timeFormat,
            calendars = calendars(d.calendars, settings),
            filterCalendars = WidgetScope.calendars(d.calendars, settings).map { c -> WatchOption(c.id, c.name, settings.cal[c.id]?.color ?: c.color) },
            filterProjects = settings.projects.map { p -> WatchOption(p.id, p.name, p.color) },
            routines = routines,
            targets = NewKinds.taskTargets(settings.projects).map { (p, src) ->
                WatchTarget(p.id, src.key, p.name, src.title.takeIf { it.isNotBlank() && it != p.name }, p.color)
            },
            projects = settings.projects.map { p -> WatchOption(p.id, p.name, p.color) },
            today = place?.let { today(it, itemOf, routines) },
            overview = overview?.let(::overview),
        )
    }

    /** One item of a day as the watch shows it ([WatchItem]); [rank]: the day line's icon order. */
    private fun item(a: AgendaItem, calendars: List<CalendarInfo>, settings: PlannerSettings, rank: (String) -> Int): WatchItem {
        val e = a.event
        val cal = e?.let { ev -> calendars.firstOrNull { it.id == ev.calendarId } }
        val project = e?.takeIf { !a.slot }?.projectId?.let(settings::project)
        val me = e?.selfAttendee
        val guests = e?.guests.orEmpty()
        return WatchItem(
            key = a.key,
            // A working location's own label when it has one (the watch has words for the rest).
            title = a.event?.takeIf { a.label == DayLabels.Kind.LOCATION && it.place != StatusEvents.HOME }?.placeLabel?.ifEmpty { null } ?: a.title,
            start = a.start,
            end = a.end,
            allDay = a.allDay,
            color = a.color,
            place = a.event?.location?.takeIf { it.isNotBlank() },
            slot = a.slot,
            taskId = a.task?.id,
            taskIds = a.tasks.map { it.id },
            noEnd = Planning.noEnd(a.task),
            call = !a.event?.joinUrl.isNullOrBlank(),
            calendar = cal?.name?.takeIf { it.isNotBlank() },
            calendarColor = e?.let { settings.cal[it.calendarId]?.color ?: cal?.color },
            project = project?.name?.takeIf { it.isNotBlank() },
            projectColor = project?.color,
            notes = if (a.slot) null else e?.let { notes(it.description) },
            free = e?.free == true,
            response = me?.let { it.response ?: WatchItem.NEEDS_ACTION },
            guests = guests.take(WatchItem.GUESTS_MAX).map { g -> g.name?.takeIf { it.isNotBlank() } ?: g.email },
            guestCount = guests.size,
            label = when (a.label) {
                DayLabels.Kind.CALENDAR -> WatchItem.CALENDAR
                DayLabels.Kind.LOCATION -> WatchItem.LOCATION
                DayLabels.Kind.AWAY -> WatchItem.AWAY
                null -> null
            },
            labelIcon = a.labelIcon?.takeIf { a.label == DayLabels.Kind.CALENDAR },
            labelKey = a.label?.let { k -> e?.let { DayLabels.entryKey(it.calendarId, k) } },
            labelRank = a.label?.let { k -> e?.let { rank(DayLabels.entryKey(it.calendarId, k)) } } ?: 0,
            labelColor = a.labelColor.takeIf { a.label != null },
            canTime = e != null && eventTimeProject(e, a.slot, a.tasks, settings) != null,
            routine = a.routine?.routine?.key,
        )
    }

    /**
     * Vandaag on the watch from the phone's [PlaceViews.Today]: the routine rows refer to
     * [routines] (the watch's routine list), so a routine the watch doesn't have is left out.
     */
    fun today(t: PlaceViews.Today, item: (AgendaItem) -> WatchItem, routines: List<WatchRoutine>?): WatchToday {
        val known = routines.orEmpty().mapTo(HashSet()) { it.key }
        val later = t.later.filter { it.item.routine == null || it.item.routine.routine.key in known }.map { item(it.item) }
        val now = t.now?.let { n ->
            val a = n.item?.item
            WatchNow(
                item = a?.key,
                title = a?.title.orEmpty(),
                color = a?.color,
                start = a?.start ?: n.timer?.start ?: 0,
                end = a?.end ?: 0,
                taskIds = n.tasks.map { it.id },
                routines = n.routines.map { it.routine.key }.filter { it in known }.distinct(),
                timer = n.timer != null,
            )
        }
        val todo = t.todo.mapNotNull { r ->
            when {
                r.task != null -> WatchTodo(task = r.task.id)
                r.routine != null -> r.routine.key.takeIf { it in known }?.let { WatchTodo(routine = it) }
                r.moment != null -> r.moment.routine.key.takeIf { it in known }?.let { WatchTodo(routine = it) }
                else -> null
            }
        }.distinct()
        return WatchToday(now, t.idle?.next?.item?.key, later, todo, t.late.map { it.task.id }, t.runningCount)
    }

    /** Overzicht on the watch from the phone's week [PlaceViews.Overview]: the weekly goals in project order. */
    fun overview(o: PlaceViews.Overview): WatchOverview = WatchOverview(
        openTasks = o.totals.tasks.open,
        lateTasks = o.totals.tasks.late,
        routinesDone = o.totals.routines?.done,
        routinesDue = o.totals.routines?.total,
        goals = o.cards.mapNotNull { c -> c.goal?.let { g -> WatchGoal(c.project.name, c.project.color, g.tracked, g.goal) } },
    )

    /** The watch's Routines page from the widget's rows ([Routines.widgetRows]), each with [Routines.rowDetail]. */
    fun routines(rows: List<WidgetRoutine>, today: String, projects: List<Project> = emptyList(), progress: (Int, Int) -> String): List<WatchRoutine> = rows.map { row ->
        WatchRoutine(
            row.routine.key, row.routine.name, row.routine.icon, Routines.rowDetail(row, today, progress), row.finished, row.count != null,
            late = Routines.rowLate(row), color = Routines.colorOf(row.routine, projects),
        )
    }

    /**
     * The project a timer started for [e] from the watch or a reminder goes in (EventTimer), only
     * when it keeps time in Notion: a Toggl timer and its choices are started in the app.
     */
    fun eventTimeProject(e: CalEvent, slot: Boolean, tasks: List<Task>, settings: PlannerSettings): Project? =
        EventTimer.of(e, slot, if (slot) Slots.parse(e, settings).projectId else null, tasks, settings.projects)
            ?.let { settings.project(it.projectId) }?.takeIf { it.time?.ready == true }

    /**
     * The calendars a new appointment from the watch can go in: those you can write to and show in
     * Planner, not birthdays nor a project's time slot calendar (a slot is made on the phone). The
     * phone's new-appointment form starts in the main account's primary calendar: that one first.
     */
    fun calendars(all: List<CalendarInfo>, settings: PlannerSettings): List<WatchCalendar> {
        val slots = settings.slotCalendars
        val usable = all.filter { it.writable && !it.birthdays && it.id !in slots && settings.cal[it.id]?.on != false }
        val first = usable.firstOrNull { it.primary && it.acct == "main" } ?: usable.firstOrNull { it.primary }
        return (listOfNotNull(first) + usable.filter { it !== first }).map { c ->
            WatchCalendar(c.id, c.name, settings.cal[c.id]?.color ?: c.color)
        }
    }

    /**
     * A new task's day from the watch ([day], null: none) as the source can keep it: its deadline
     * when the source has one ([hasDeadline]), else planned for that whole day (Google Tasks' and
     * ClickUp's one date, a Notion database without a deadline property).
     */
    fun newTaskDates(day: LocalDate?, hasDeadline: Boolean, zone: ZoneId): Pair<LocalDate?, Plan?> = when {
        day == null -> null to null
        hasDeadline -> day to null
        else -> null to Plan(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(1), zone), true)
    }

    /**
     * Time logged this week up to now without the running timer, in minutes; null when the loaded
     * entries ([from], [to]: the range the app loaded) don't reach back to the week's first day,
     * so the watch never shows a total that is too low.
     */
    fun weekMinutes(entries: List<TimeEntry>, from: Long, to: Long, today: LocalDate, weekStart: Int, now: Long, zone: ZoneId): Long? {
        val first = Dates.weekStartOf(today, weekStart)
        if (from > Dates.startOfDay(first, zone) || to < now) return null
        val stopped = entries.filter { !it.running }
        var day = first
        var total = 0L
        while (day <= today) {
            total += WidgetData.worked(stopped, day, now, zone).sumOf { (it.to - it.from).toLong() }
            day = day.plusDays(1)
        }
        return total
    }

    /** A task's notes for the watch: without empty lines, at most [WatchTask.NOTES_MAX] characters; null when there are none. */
    fun shortNotes(notes: String?): String? {
        val text = notes.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        if (text.isEmpty()) return null
        return if (text.length <= WatchTask.NOTES_MAX) text else text.take(WatchTask.NOTES_MAX - 1).trimEnd() + "…"
    }

    /** An all-day appointment on [day] from the watch: from that day's start to the next day's, in the phone's time zone. */
    fun allDay(day: LocalDate, zone: ZoneId): Pair<Long, Long> = Dates.startOfDay(day, zone) to Dates.startOfDay(day.plusDays(1), zone)

    /**
     * An event's description for the watch: plain text (Google may store HTML), without empty lines,
     * at most [WatchItem.NOTES_MAX] characters so the snapshot stays small; null when there is none.
     */
    fun notes(description: String): String? {
        val text = Slots.plainText(description)
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .lines()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
        if (text.isEmpty()) return null
        return if (text.length <= WatchItem.NOTES_MAX) text else text.take(WatchItem.NOTES_MAX - 1).trimEnd() + "…"
    }

    /** The same snapshot apart from when it was built: nothing to send again. */
    fun same(a: WatchSnapshot?, b: WatchSnapshot): Boolean = a != null && a.copy(at = 0) == b.copy(at = 0)

    /**
     * The coming reminders for the watch's own alarms (Wim, 2026-12-12): those still ahead of [now],
     * soonest first, each with the [text] its notification will show.
     */
    fun reminders(list: List<Reminder>, text: (Reminder) -> String, now: Long, title: (Reminder) -> String = { it.title }): WatchReminders = WatchReminders(
        at = now,
        list = list.filter { it.at > now }.distinctBy { it.id }.sortedBy { it.at }.take(ReminderRules.MAX)
            .map { WatchReminder(it.at, notice(it, text(it), title(it))) },
    )

    /** The same reminders apart from when they were built: nothing to send again. */
    fun same(a: WatchReminders?, b: WatchReminders): Boolean = a != null && a.copy(at = 0) == b.copy(at = 0)

    /** [r] for the watch to show as its own notification, with the [text] and [title] the phone's notification shows. */
    fun notice(r: Reminder, text: String, title: String = r.title): WatchNotice = WatchNotice(
        id = r.id,
        kind = when (r.kind) {
            ReminderKind.EVENT -> WatchNotice.EVENT
            ReminderKind.BIRTHDAY -> WatchNotice.BIRTHDAY
            ReminderKind.PLANNING, ReminderKind.OVERDUE, ReminderKind.DEADLINE -> WatchNotice.TASK
            ReminderKind.ROUTINE -> WatchNotice.ROUTINE
            ReminderKind.LONG_RUNNING -> WatchNotice.TIMER
        },
        title = title,
        text = text,
        whenMs = r.whenMs,
        showWhen = r.kind != ReminderKind.LONG_RUNNING && r.kind != ReminderKind.BIRTHDAY,
        target = r.target,
        parts = r.parts.map { it.id },
    )
}
