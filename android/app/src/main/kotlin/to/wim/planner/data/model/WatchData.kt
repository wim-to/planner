package to.wim.planner.data.model

import to.wim.planner.data.repo.PlannerState
import to.wim.planner.watch.WatchDay
import to.wim.planner.watch.WatchEntry
import to.wim.planner.watch.WatchGroup
import to.wim.planner.watch.WatchItem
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
import java.time.LocalDateTime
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
        /** The Routines page ([routines]); null when Routines is not set up. */
        routines: List<WatchRoutine>? = null,
        /**
         * The routines and their log ([RoutinesState]) whose planned moments the Kalender page shows
         * as routines ([Agenda.withRoutines], Wim 2026-12-17), already without the watch's hidden
         * categories; [series] the routines planned as a series. Null while Routines is not set up or
         * not loaded (the events show as they are); empty when the Filter hides every routine (a planned
         * routine's event then still stays out, as in the widgets).
         */
        routineList: List<Routine>? = null,
        routineLogs: List<RoutineLog> = emptyList(),
        series: Set<String> = emptySet(),
    ): WatchSnapshot {
        val shownState = scope.state(st)
        val d = shownState.data
        val today = Dates.dayOf(now, zone)
        val input = ScheduleInput(d.calendars, d.events, d.tasks, d.entries)
        val days = Agenda.upcoming(now, DAYS, input, st.membership, settings, zone).let { list ->
            if (routineList == null) list
            else Agenda.withRoutines(list, DAYS, routineList, routineLogs, java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(now), zone), zone, series)
        }
        val canTime = { t: Task -> settings.project(t.projectId)?.time?.ready == true }
        fun task(t: Task): WatchTask {
            val p = settings.project(t.projectId)
            val plan = Planning.planOf(t, zone)
            return WatchTask(
                id = t.id,
                title = t.title,
                project = p?.name?.takeIf { it.isNotBlank() },
                // The colour of its tick circle, as on the phone: its task database's own, else its project's.
                color = SourceColors.taskColor(p, t.sourceKey),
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
        val worked = WidgetData.logged(all.filter { !it.running }, today, now, zone) / Dates.MINUTE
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
                WatchStart(WatchStart.TASK, t.id, t.title, p?.name?.takeIf { it.isNotBlank() }, SourceColors.taskColor(p, t.sourceKey))
            } +
                WidgetData.recent((d.recent + d.entries).distinctBy { it.id }, MAX_STARTS)
                    .filter { settings.project(it.projectId)?.time?.ready == true && !it.readOnly }
                    .map { e ->
                        val p = settings.project(e.projectId)
                        WatchStart(WatchStart.ENTRY, e.id, e.description, p?.name?.takeIf { it.isNotBlank() }, p?.color)
                    }
            ).distinctBy { it.title.trim().lowercase() to it.project }.take(MAX_STARTS)

        val rank = DayLabels.rank(settings)
        return WatchSnapshot(
            at = now,
            days = days.map { (day, items) ->
                WatchDay(day.toString(), items.map { a ->
                    val e = a.event
                    val cal = e?.let { ev -> d.calendars.firstOrNull { it.id == ev.calendarId } }
                    val project = e?.takeIf { !a.slot }?.projectId?.let(settings::project)
                    val me = e?.selfAttendee
                    val guests = e?.guests.orEmpty()
                    WatchItem(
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
                    ).let { item ->
                        // A planned routine: its own colour, icon and state, as on the phone (TickMarks.moment).
                        val m = a.routine ?: return@let item
                        item.copy(
                            color = RoutineEvents.place(m.routine, settings.routines?.cats.orEmpty(), settings.projects).color,
                            routine = m.routine.key,
                            routineIcon = m.routine.icon.ifEmpty { null },
                            routineState = m.state,
                        )
                    }
                })
            },
            tasks = shown.map(::task),
            groups = groups.map { (g, ts) -> WatchGroup(g.name, ts.map { it.id }) },
            running = timer,
            workedMinutes = worked,
            weekMinutes = week,
            weekFrom = Dates.startOfDay(Dates.weekStartOf(today, settings.weekStart), zone),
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
        )
    }

    /**
     * The routine categories the watch's Filter offers: those of the routines that aren't paused, in
     * the user's [order], "" (Geen categorie) last; none with fewer than two. A category the watch
     * hides ([hidden]) always stays in the list, so it can be shown again (as a widget's Categorieën).
     */
    fun filterCategories(routines: List<Routine>, order: RoutineOrder, hidden: Collection<String>): List<String> {
        val live = routines.filter { !it.paused }
        val cats = Routines.categories(live, order) + if (live.any { it.category.isEmpty() }) listOf("") else emptyList()
        if (cats.size < 2 && hidden.isEmpty()) return emptyList()
        return cats + hidden.filter { it !in cats }.sorted()
    }

    /** The watch's Routines page from the widget's rows ([Routines.widgetRows]), each with [Routines.rowDetail]. */
    fun routines(rows: List<WidgetRoutine>, today: String, now: LocalDateTime, cats: Map<String, RoutineCat> = emptyMap(), projects: List<Project> = emptyList(), progress: (Int, Int) -> String): List<WatchRoutine> = rows.map { row ->
        WatchRoutine(
            row.routine.key, row.routine.name, row.routine.icon, Routines.rowDetail(row, today, progress), row.finished, row.count != null,
            // The colour of its project, else of its category, as on the phone (TickMarks.routineColor).
            late = Routines.rowLate(row), color = RoutineEvents.place(row.routine, cats, projects).color,
            // How far its tick circle is filled (TickMarks.routine).
            progress = TickMarks.routine(row).progress,
            skipped = TickMarks.routine(row).skipped,
            line = Routines.rowLine(row, today, now, progress).takeIf { it != Routines.rowDetail(row, today, progress) },
        )
    }

    /** The watch's Routines page in the Routines tab's sections ([Routines.widgetSections]), each row with its section. */
    fun routineSections(sections: List<Pair<String, List<WidgetRoutine>>>, today: String, now: LocalDateTime, cats: Map<String, RoutineCat> = emptyMap(), projects: List<Project> = emptyList(), dueNow: (Routine) -> Boolean = { true }, progress: (Int, Int) -> String): List<WatchRoutine> =
        sections.flatMap { (group, rows) ->
            routines(rows, today, now, cats, projects, progress).mapIndexed { i, r ->
                // A "2x per month" routine isn't today's until its next time is due (WatchRoutine.due).
                val due = group == WatchRoutine.TODAY || group == WatchRoutine.DAY || dueNow(rows[i].routine)
                r.copy(group = group, due = due)
            }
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
            total += WidgetData.logged(stopped, day, now, zone)
            day = day.plusDays(1)
        }
        return total / Dates.MINUTE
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
    fun reminders(
        list: List<Reminder>,
        text: (Reminder) -> String,
        now: Long,
        title: (Reminder) -> String = { it.title },
        buttons: (Reminder) -> List<String> = { emptyList() },
        stored: (Reminder) -> String? = { null },
    ): WatchReminders = WatchReminders(
        at = now,
        list = list.filter { it.at > now }.distinctBy { it.id }.sortedBy { it.at }.take(ReminderRules.MAX)
            .map { WatchReminder(it.at, notice(it, text(it), title(it), buttons(it), stored(it))) },
    )

    /** What a data item for the watch may hold (Play services refuses more than 100 KB). */
    const val MAX_REMINDER_BYTES = 90 * 1024

    /**
     * [r] within [max] bytes ([size]): a list too big for the Data Layer was refused, and the watch
     * kept following an old one. First the furthest reminders lose their buttons (and the stored
     * reminder those need), then the furthest ones go.
     */
    fun fit(r: WatchReminders, size: (WatchReminders) -> Int, max: Int = MAX_REMINDER_BYTES): WatchReminders {
        if (size(r) <= max) return r
        val list = r.list.toMutableList()
        var out = r
        for (i in list.indices.reversed()) {
            list[i] = list[i].copy(notice = list[i].notice.copy(actions = emptyList(), reminder = null))
            out = r.copy(list = list.toList())
            if (size(out) <= max) return out
        }
        while (out.list.isNotEmpty() && size(out) > max) out = out.copy(list = out.list.dropLast(1))
        return out
    }

    /**
     * [s] within [max] bytes ([size]): a snapshot too big for the Data Layer was refused, and the
     * watch kept showing an old day. First the furthest days lose their notes and guests, then the
     * tasks their notes, then the furthest days go; today and the running timer always stay.
     */
    fun fit(s: WatchSnapshot, max: Int = MAX_REMINDER_BYTES, size: (WatchSnapshot) -> Int): WatchSnapshot {
        if (size(s) <= max) return s
        var out = s
        for (i in s.days.indices.reversed()) {
            out = out.copy(days = out.days.mapIndexed { n, d -> if (n != i) d else d.copy(items = d.items.map { it.copy(notes = null, guests = emptyList()) }) })
            if (size(out) <= max) return out
        }
        out = out.copy(tasks = out.tasks.map { it.copy(notes = null) })
        while (out.days.size > 1 && size(out) > max) {
            val days = out.days.dropLast(1)
            val used = days.flatMap { d -> d.items.flatMap { it.taskIds + listOfNotNull(it.taskId) } }.toSet() + out.groups.flatMap { it.ids }
            out = out.copy(days = days, tasks = out.tasks.filter { it.id in used })
        }
        return out
    }

    /** The same reminders apart from when they were built: nothing to send again. */
    fun same(a: WatchReminders?, b: WatchReminders): Boolean = a != null && a.copy(at = 0) == b.copy(at = 0)

    /**
     * [r] for the watch to show as its own notification, with the [text], [title] and buttons
     * ([buttons], QuickAction names; the watch keeps [WatchNotice.onWatch]) the phone's notification
     * shows. [stored]: the phone's reminder as it stores it, sent back with a button.
     */
    fun notice(r: Reminder, text: String, title: String = r.title, buttons: List<String> = emptyList(), stored: String? = null): WatchNotice = WatchNotice(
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
        actions = WatchNotice.onWatch(buttons),
        reminder = stored.takeIf { WatchNotice.onWatch(buttons).isNotEmpty() },
        at = r.at,
    )
}
