package to.wim.planner.ui

import android.content.res.Resources
import to.wim.planner.R
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.DeadlineGroup
import to.wim.planner.data.model.AgendaItem
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.DisplayFormat
import to.wim.planner.data.model.GttError
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.Plan
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.Slots
import to.wim.planner.data.model.Task
import to.wim.planner.data.repo.LoadError
import to.wim.planner.data.repo.Notice
import to.wim.planner.data.repo.PlannerRepository
import to.wim.planner.watch.DayPart
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Dates, times and messages as the user reads them, in the app's language. */
object Format {
    private val locale: Locale get() = Locale.getDefault()
    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** The synced time format ("24h" or "12h"), set from the settings in [to.wim.planner.MainActivity] and the app. */
    @Volatile var timeFormat: String = DisplayFormat.TIME_FORMATS[0]

    /** The synced date format for numeric dates (DD/MM/YYYY, MM/DD/YYYY or YYYY-MM-DD). */
    @Volatile var dateFormat: String = DisplayFormat.DATE_FORMATS[0]

    fun time(ms: Long): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        return DisplayFormat.time(t.hour, t.minute, timeFormat)
    }

    /** A minute of the day as a stored value, always 24 hours ("08:30"); [minuteLabel] is what is shown. */
    fun minuteText(minute: Int): String = String.format(locale, "%02d:%02d", minute / 60, minute % 60)

    /** A minute of the day as the user reads it, in the chosen time format. */
    fun minuteLabel(minute: Int): String = DisplayFormat.time(minute / 60, minute % 60, timeFormat)

    /** The label of an hour line in the calendar: 14:00, or with 12h the short 2 PM. */
    fun hourLabel(hour: Int): String = DisplayFormat.hour(hour, timeFormat)

    /** A date in numbers, in the chosen date format. */
    fun numericDate(day: LocalDate): String = DisplayFormat.date(day, dateFormat)

    /** A short date for list rows: weekday, day and month, the year only when it isn't this year ("zo 29/11"). */
    fun range(start: Long, end: Long): String = time(start) + "–" + time(end)

    /**
     * The time task [t] has of its own in time slot [a] ("15:00"), shown before its title; null
     * when it has the slot's times or [a] is no slot (Wim, 2026-12-19; desktop: OwnTime).
     */
    fun slotOwnTime(a: AgendaItem, t: Task): String? =
        if (a.allDay || !Slots.inWindow(t, a.start, a.end, zone)) null else Slots.ownTime(t, a.start, a.end, zone)?.let { time(it.start) }

    /** An agenda item's time: only the start for a task planned in Google Tasks, which has no end. */
    fun range(a: AgendaItem): String = if (Planning.noEnd(a.task)) time(a.start) else range(a.start, a.end)

    /** The time of [a] as [day] lists it: "vanaf 19:30", "9 jan – 13 jan" or "tot 19:00" for one over several days ([DayPart]). */
    fun range(res: Resources, a: AgendaItem, day: LocalDate): String = when (a.part(day, zone)) {
        null -> range(a)
        DayPart.FIRST -> res.getString(R.string.time_from, time(a.start))
        DayPart.MIDDLE -> dayMonth(Dates.dayOf(a.start, zone)) + " – " + dayMonth(DayPart.lastDay(a.start, a.end, zone))
        DayPart.LAST -> res.getString(R.string.time_until, time(a.end))
    }

    /** An event's day and times in a list without days: "za 5 dec, 10:00–11:00", with both days when it ends on another. */
    fun daysAndTimes(e: CalEvent): String {
        val day = dayMedium(Dates.dayOf(e.start, zone))
        return when {
            e.allDay -> day
            Dates.overMidnight(e.start, e.end, zone) -> day + ", " + time(e.start) + " – " + dayMedium(Dates.dayOf(e.end, zone)) + ", " + time(e.end)
            else -> day + ", " + range(e.start, e.end)
        }
    }

    /**
     * A task's planning in a list row: "za 5 dec 10:00–11:00" (Wim: end times, not durations), the
     * day alone when it is all day, only the start when the task keeps no end ([Planning.noEnd]).
     */
    /**
     * The old planned day of a task shown on today because it is not done (Wim, 2026-12-08): "ma 7 dec",
     * with [withTime] its start time too ("ma 7 dec 10:00") when it was planned at a time. Lowercase like
     * every date in a row or chip (Wim, 2026-12-12); only headings start with a capital ([dayHeading]).
     */
    fun overdueSince(task: Task, withTime: Boolean = false): String {
        val plan = Planning.planOf(task, zone) ?: return ""
        val day = dayMedium(Dates.dayOf(plan.start, zone))
        return if (withTime && !plan.allDay) day + " " + time(plan.start) else day
    }

    fun planned(task: Task, plan: Plan): String {
        val day = dayMedium(Dates.dayOf(plan.start, zone))
        return when {
            plan.allDay -> day
            plan.noEnd || Planning.noEnd(task) -> day + " " + time(plan.start)
            else -> day + " " + range(plan.start, plan.end)
        }
    }

    /** A routine's planned moment: its day ("yyyy-MM-dd") and time ("HH:mm", null for the whole day), as a task's planning. */
    fun routinePlanned(day: String, time: String?): String {
        val date = LocalDate.parse(day)
        val at = time?.let { date.atTime(java.time.LocalTime.parse(it)).atZone(zone).toInstant().toEpochMilli() }
        return dayMedium(date) + if (at != null) " " + time(at) else ""
    }

    fun dayShort(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).removeSuffix(".")

    /** One letter for a day, above a column of days: "D" for "dinsdag". */
    fun dayLetter(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)

    /** "Tuesday" in the app's language. */
    fun weekday(day: LocalDate): String = day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)

    fun dayLong(day: LocalDate): String = DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(day)

    fun dayMonth(day: LocalDate): String = DateTimeFormatter.ofPattern("d MMM", locale).format(day).replace(".", "")

    fun dayMedium(day: LocalDate): String = DateTimeFormatter.ofPattern("EEE d MMM", locale).format(day).replace(".", "")

    /** A day as a heading, with short day and month names: "Za 5 dec" (the widgets, Wim 2026-12-05). */
    fun dayHeading(day: LocalDate): String = dayMedium(day).replaceFirstChar { it.titlecase(locale) }

    fun date(day: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(day)

    fun monthYear(day: LocalDate): String = DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(day).replaceFirstChar { it.titlecase(locale) }

    /** The app bar title: the month, with the year only when it isn't this year; [short] abbreviates the month for narrow phones. */
    fun monthTitle(day: LocalDate, today: LocalDate, short: Boolean = false): String {
        val month = if (short) "LLL" else "LLLL"
        val pattern = if (day.year == today.year) month else "$month yyyy"
        return DateTimeFormatter.ofPattern(pattern, locale).format(day).replace(".", "").replaceFirstChar { it.titlecase(locale) }
    }

    /**
     * Whether the app bar has no room for [title] in full: the bar is [widthDp] wide and holds [icons]
     * buttons of 48 dp next to the title and its arrow. A letter of the title takes about 13 dp.
     */
    fun titleNeedsShort(title: String, widthDp: Float, icons: Int): Boolean = title.length * 13f > widthDp - 16f - icons * 48f - 36f

    /**
     * When the next item happens, for the "Volgende" widget: the time with "nu" while it runs or a countdown in its
     * last hour, the time alone later today, "Morgen" or the day before the time on a later day.
     */
    fun nextWhen(start: Long, end: Long, now: Long, nowWord: String, inMinutes: (String) -> String, tomorrow: String): String {
        val range = range(start, end)
        val days = java.time.temporal.ChronoUnit.DAYS.between(Dates.dayOf(now, zone), Dates.dayOf(start, zone))
        val minutes = (start - now) / Dates.MINUTE
        return when {
            start <= now -> "$range · $nowWord"
            days == 0L && minutes < 60 -> "$range · " + inMinutes("${minutes.coerceAtLeast(1)} min")
            days == 0L -> range
            days == 1L -> "$tomorrow · $range"
            else -> dayMedium(Dates.dayOf(start, zone)) + " · " + range
        }
    }

    /** A logged or planned length, as on the web: "1 u 42" ([hour] is the unit word, "u" or "h"), or "42 min". */
    fun duration(minutes: Long, hour: String): String =
        if (minutes >= 60) String.format(locale, "%d %s %02d", minutes / 60, hour, minutes % 60) else "$minutes min"

    /** A deadline or planning value ("2026-12-01" or ISO with time) as a short label. */
    fun value(v: String?): String {
        val ms = Dates.parse(v, zone) ?: return ""
        val day = Dates.dayOf(ms, zone)
        return if (v != null && Dates.isDateOnly(v)) dayMedium(day) else dayMedium(day) + " " + time(ms)
    }

    fun group(res: Resources, g: DeadlineGroup): String = res.getString(
        when (g) {
            DeadlineGroup.Late -> R.string.group_late
            DeadlineGroup.Today -> R.string.group_today
            DeadlineGroup.Tomorrow -> R.string.group_tomorrow
            DeadlineGroup.RestOfWeek -> R.string.group_rest_of_week
            DeadlineGroup.NextWeek -> R.string.group_next_week
            DeadlineGroup.WeekAfter -> R.string.group_week_after
            DeadlineGroup.RestOfMonth -> R.string.group_rest_of_month
            DeadlineGroup.NextMonth -> R.string.group_next_month
            DeadlineGroup.Later -> R.string.group_later
            DeadlineGroup.NoDeadline -> R.string.group_none
            DeadlineGroup.Done -> R.string.group_done
        },
    )

    fun service(res: Resources, s: Service?): String = when (s) {
        Service.GOOGLE -> res.getString(R.string.service_google)
        Service.NOTION -> res.getString(R.string.place_notion)
        Service.CLICKUP -> res.getString(R.string.place_clickup)
        Service.TOGGL -> res.getString(R.string.place_toggl)
        null -> res.getString(R.string.app_name)
    }

    fun loadError(res: Resources, e: LoadError): String = when {
        e.label == PlannerRepository.SYNC_LABEL ->
            if (e.offline) res.getString(R.string.error_sync_offline) else res.getString(R.string.error_sync, PlannerRepository.syncReason(e.detail))
        e.offline -> res.getString(R.string.error_offline_source, e.label)
        e.detail == PlannerRepository.RATE_LIMITED -> res.getString(R.string.error_toggl_rate_limited)
        e.detail == PlannerRepository.MULTI_SOURCE -> res.getString(R.string.error_multi_source, e.label)
        e.detail?.startsWith(PlannerRepository.PROP_MISSING) == true -> res.getString(R.string.error_prop_missing, e.detail.removePrefix(PlannerRepository.PROP_MISSING), e.label)
        e.detail == PlannerRepository.GOOGLE_SCOPE -> res.getString(R.string.error_google_scope)
        e.detail == PlannerRepository.SIGNED_OUT -> res.getString(R.string.error_signed_out_source, e.label, service(res, e.service))
        e.detail == PlannerRepository.NOT_CONNECTED -> res.getString(R.string.error_not_connected_source, e.label, service(res, e.service))
        e.detail?.startsWith(PlannerRepository.ACCOUNTS_SYNC) == true ->
            res.getString(R.string.error_accounts_sync_source, e.label, PlannerRepository.syncReason(e.detail.removePrefix(PlannerRepository.ACCOUNTS_SYNC)))
        else -> res.getString(R.string.error_source, e.label)
    }

    /**
     * When a task was planned, for its snackbar: the day, and its times unless it is planned for the
     * whole day ("do 10 dec", not "do 10 dec 00:00"). With an [end] both times ("do 10 dec 10:30–11:30"),
     * so a changed end time also reads as saved (AI testers, 2026-12-19).
     */
    fun plannedWhen(start: Long, allDay: Boolean, end: Long? = null): String {
        val day = dayMedium(Dates.dayOf(start, zone))
        return if (allDay) day else if (end != null && end > start) "$day ${range(start, end)}" else "$day ${time(start)}"
    }

    /** The snackbar text for a notice; null when it needs none. */
    fun notice(res: Resources, n: Notice): String? = when (n) {
        is Notice.Planned -> res.getString(R.string.notice_planned, n.task.title, plannedWhen(n.start, n.allDay, n.end))
        is Notice.Unplanned -> res.getString(R.string.notice_unplanned, n.task.title)
        is Notice.FollowedHost -> res.getQuantityString(R.plurals.notice_followed, n.count, n.count)
        is Notice.EventMoved -> if (n.tasks > 0) res.getQuantityString(R.plurals.notice_moved_tasks, n.tasks, n.tasks) else res.getString(R.string.notice_moved)
        is Notice.EventSaved -> res.getString(R.string.notice_event_saved)
        is Notice.NoteChanged -> res.getString(
            when (n.kind) {
                "created" -> R.string.note_created
                "unlinked" -> R.string.note_unlinked
                else -> R.string.note_linked
            },
        )
        is Notice.EventCreated -> res.getString(R.string.notice_event_created)
        is Notice.SlotCreated -> res.getString(R.string.notice_slot_created)
        is Notice.SlotMade -> res.getString(R.string.notice_slot_created)
        Notice.TimerCreated -> res.getString(R.string.notice_timer_created)
        is Notice.Merged -> res.getString(R.string.notice_merged)
        is Notice.SlotAction -> res.getString(
            when (n.action) {
                "split" -> R.string.notice_split
                else -> R.string.notice_fitted
            },
        )
        is Notice.EventDeleted -> res.getString(R.string.notice_event_deleted)
        is Notice.TaskSaved -> res.getString(R.string.notice_task_saved)
        is Notice.TaskCreated -> res.getString(R.string.notice_task_created)
        is Notice.TaskCompleted -> res.getString(R.string.notice_task_completed)
        is Notice.TasksCompleted -> res.getQuantityString(R.plurals.notice_tasks_completed, n.count, n.count)
        Notice.TaskDeleted -> res.getString(R.string.notice_task_deleted)
        Notice.Responded -> res.getString(R.string.notice_responded)
        Notice.ImportNone -> res.getString(R.string.notice_import_none)
        is Notice.ImportMore -> res.getString(R.string.notice_import_more, n.n)
        Notice.EventNotFound -> res.getString(R.string.notice_event_not_found)
        is Notice.EventsAdded -> res.getQuantityString(R.plurals.notice_events_added, n.count, n.count)
        is Notice.TimerStopped -> res.getString(R.string.notice_timer_stopped)
        Notice.Undone -> res.getString(R.string.notice_undone)
        Notice.TimerSwitched -> res.getString(R.string.notice_timer_switched)
        Notice.TimerAlreadyRunning -> res.getString(R.string.notice_timer_already_running)
        Notice.EntryDeleted -> res.getString(R.string.notice_entry_deleted)
        is Notice.TimerSaved -> res.getString(R.string.notice_timer_saved)
        Notice.TimerProjectRuns -> res.getString(R.string.notice_timer_project_runs)
        Notice.TimerTogglRuns -> res.getString(R.string.notice_timer_toggl_runs)
        Notice.TimerStoppedElsewhere -> res.getString(R.string.notice_timer_stopped_elsewhere)
        Notice.PageGone -> res.getString(R.string.page_gone_title)
        is Notice.StopFailed -> res.getString(R.string.timer_stop_failed)
        Notice.NoPlanningProperty -> res.getString(R.string.notice_no_planning)
        Notice.ReadOnlyPlanning -> res.getString(R.string.notice_read_only_planning)
        Notice.GoogleDayOnly -> res.getString(R.string.gtasks_day_only)
        Notice.ReadOnlyCalendar -> res.getString(R.string.notice_read_only)
        Notice.OrganizerOnly -> res.getString(R.string.notice_organizer_only)
        Notice.NoSlotCalendar -> res.getString(R.string.notice_no_slot_calendar)
        Notice.TimeNotSetUp -> res.getString(R.string.notice_time_not_set_up)
        Notice.DescriptionRequired -> res.getString(R.string.notice_description_required)
        Notice.TaskRequired -> res.getString(R.string.notice_task_required)
        Notice.SettingsImported -> res.getString(R.string.notice_imported)
        Notice.ImportFailed -> res.getString(R.string.notice_import_failed)
        is Notice.OfflineSent -> res.getQuantityString(R.plurals.notice_offline_sent, n.count, n.count)
        is Notice.OfflineConflict -> res.getString(R.string.notice_offline_conflict, n.label)
        is Notice.OfflineGone -> res.getString(R.string.notice_offline_gone, n.label)
        is Notice.OfflineRefused -> res.getString(
            R.string.notice_offline_refused,
            n.label,
            if (n.error == Outbox.NO_ACCOUNT) res.getString(R.string.account_gone) else n.error,
        )
        Notice.EventGone -> res.getString(R.string.event_gone)
        is Notice.WriteFailed -> if (n.offline) res.getString(R.string.notice_write_offline) else res.getString(R.string.notice_write_failed, service(res, n.service))
        is Notice.GtaskTimesConnected -> res.getString(R.string.gtt_connected, res.getQuantityString(R.plurals.gtt_tasks_read, n.tasks, n.tasks), res.getQuantityString(R.plurals.gtt_with_time, n.timed, n.timed))
        is Notice.ServerDataDeleted -> res.getString(if (n.done) R.string.forget_done else R.string.forget_failed)
        is Notice.GoogleDoneFailed -> res.getString(R.string.gtt_done_failed, res.getString(gttError(n.error)))
        is Notice.GoogleDeadlineFailed -> res.getString(R.string.gtt_deadline_failed, res.getString(gttError(n.error)))
        is Notice.GoogleTimeFailed -> res.getString(R.string.gtt_write_failed, res.getString(gttError(n.error)))
        is Notice.SignInFailed -> when (n.detail) {
            // An extra Google account that is the main one, or an 11th account of a service.
            Accounts.MAIN_ACCOUNT -> res.getString(R.string.error_main_account)
            Accounts.TOO_MANY_ACCOUNTS -> res.getString(R.string.error_too_many_accounts)
            Accounts.GOOGLE_REQUIRED -> res.getString(R.string.account_needs_google)
            else -> if (n.detail.startsWith(Accounts.OTHER_MAIN + " ")) {
                // Signing in as main with another Google account than the one signed in.
                res.getString(R.string.error_other_main_account, n.detail.removePrefix(Accounts.OTHER_MAIN + " "))
            } else {
                res.getString(R.string.notice_sign_in_failed, service(res, n.service))
            }
        }
        is Notice.SignedIn -> res.getString(R.string.notice_signed_in, service(res, n.service))
        is Notice.RoutineTicked -> res.getString(if (n.skipped) R.string.routine_toast_skipped else R.string.routine_toast_done, n.name)
        is Notice.HealthDisconnected -> res.getString(R.string.hc_disconnected)
        is Notice.HealthHistory -> when (n.count) {
            null -> res.getString(R.string.hc_history_failed)
            0 -> res.getString(R.string.hc_history_none)
            else -> res.getString(R.string.hc_history_done, n.count)
        }
        is Notice.RoutineAutoTicked -> res.getString(if (n.count) R.string.routine_toast_auto_count else R.string.routine_toast_auto_done, n.name, n.label)
        is Notice.RoutinePlanned -> res.getString(if (n.unplanned) R.string.routine_unplanned_toast else R.string.routine_planned_toast, n.name)
        Notice.NoRoutineCalendar -> res.getString(R.string.routine_no_calendar)
        is Notice.RoutineReopened -> res.getString(R.string.routine_toast_open, n.name)
        is Notice.RoutineEntryChanged -> res.getString(R.string.routine_entry_changed)
        is Notice.RoutineEntryDeleted -> res.getString(R.string.routine_entry_deleted)
        is Notice.RoutinePaused -> res.getString(if (n.paused) R.string.routine_paused_toast else R.string.routine_resumed_toast, n.name)
        is Notice.RoutineDeleted -> res.getString(R.string.routine_deleted, n.name)
        is Notice.RoutineSaved -> if (n.created) res.getString(R.string.routine_toast_created, n.name) else res.getString(R.string.routine_toast_saved)
        is Notice.RoutineRestocked -> res.getString(R.string.routine_restocked_toast, n.name)
        is Notice.RoutinesMissing -> res.getString(R.string.routine_missing, n.name, n.props)
        Notice.RoutineDbsCreated -> res.getString(R.string.routine_created_dbs)
        is Notice.SignInExpired -> res.getString(R.string.notice_sign_in_expired, service(res, n.service))
    }

    /** The message for a failed Google Tasks times call. */
    fun gttError(e: GttError): Int = when (e) {
        GttError.REFUSED -> R.string.gtt_err_refused
        GttError.OTHER_ACCOUNT -> R.string.gtt_err_other_account
        GttError.EXPIRED -> R.string.gtt_err_expired
        GttError.UNREACHABLE -> R.string.gtt_err_unreachable
        GttError.INVALID -> R.string.gtt_err_invalid
        GttError.UNKNOWN -> R.string.gtt_err_unknown
        GttError.SERIES -> R.string.gtt_err_series
        GttError.OTHER -> R.string.gtt_err_other
    }
}
