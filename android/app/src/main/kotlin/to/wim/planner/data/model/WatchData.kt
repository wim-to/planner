package to.wim.planner.data.model

import to.wim.planner.data.repo.PlannerState
import to.wim.planner.watch.WatchDay
import to.wim.planner.watch.WatchEntry
import to.wim.planner.watch.WatchGroup
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchNotice
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchStart
import to.wim.planner.watch.WatchTask
import to.wim.planner.watch.WatchTimer
import java.time.ZoneId

/**
 * What the watch shows ([WatchSnapshot]), worked out from the phone's data without Android so it
 * is unit tested. The phone sends it over the Data Layer (watch/WatchSync.kt) whenever the widgets
 * are redrawn.
 */
object WatchData {
    /** Today and the days after it that the Kalender page shows. */
    const val DAYS = 3
    /** At most this many tasks in Taken, so the snapshot stays small (the Data Layer takes about 100 KB). */
    const val MAX_TASKS = 40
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
    ): WatchSnapshot {
        val d = st.data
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

        val byId = d.tasks.associateBy { it.id }
        val dayTasks = days.flatMap { (_, items) -> items.flatMap { listOfNotNull(it.task) + it.tasks } }
        val shown = (groups.flatMap { it.second } + dayTasks).distinctBy { it.id }

        val run = d.running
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
                stopOnPhone = TimeTracking.stopNeedsApp(p?.time, r),
            )
        }

        val all = (d.entries + st.toggl).distinctBy { it.id }
        val worked = WidgetData.worked(all.filter { !it.running }, today, now, zone).sumOf { (it.to - it.from).toLong() }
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
                        title = a.title,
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
                    )
                })
            },
            tasks = shown.map(::task),
            groups = groups.map { (g, ts) -> WatchGroup(g.name, ts.map { it.id }) },
            running = timer,
            workedMinutes = worked,
            entries = entries,
            starts = starts,
            signedIn = signedIn,
            lang = lang,
            timeFormat = settings.timeFormat,
        )
    }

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

    /** [r] for the watch to show as its own notification, with the [text] the phone's notification shows. */
    fun notice(r: Reminder, text: String): WatchNotice = WatchNotice(
        id = r.id,
        kind = when (r.kind) {
            ReminderKind.EVENT -> WatchNotice.EVENT
            ReminderKind.BIRTHDAY -> WatchNotice.BIRTHDAY
            ReminderKind.PLANNING, ReminderKind.OVERDUE, ReminderKind.DEADLINE -> WatchNotice.TASK
            ReminderKind.LONG_RUNNING -> WatchNotice.TIMER
        },
        title = r.title,
        text = text,
        whenMs = r.whenMs,
        showWhen = r.kind != ReminderKind.LONG_RUNNING && r.kind != ReminderKind.BIRTHDAY,
        target = r.target,
    )
}
