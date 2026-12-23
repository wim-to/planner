package to.wim.planner.data.repo

/**
 * Which device-only values (the DataStore `planner_device`) point into the signed-in account:
 * projects left out of Taken and Tijd, their filters, the project of the last timer and the
 * opdracht remembered per task, the calendar push channels. They go when the main Google account signs out; the view, the
 * date and the phone's own choices stay.
 */
object DeviceKeys {
    const val TASKS_HIDDEN = "tasks_hidden"
    const val TIME_HIDDEN = "time_hidden"
    /** Calendars the calendar's filter leaves out on this device (Wim, 2026-12-07, #171). */
    const val CAL_HIDDEN = "cal_filter"
    const val TASKS_FILTER = "tasks_filter"
    const val TASKS_DATES = "tasks_dates"
    /** Taken's Niet ingepland / Alle toggle: "unplanned" or "all" (a view choice, not tied to an account). */
    const val TASKS_SCOPE = "tasks_scope"
    const val TIME_FILTER = "time_filter"
    const val ROUTINES_FILTER = "routines_filter"
    /** Each summary's own filter and the folded sections: they name statuses, people and projects. */
    const val TASKS_STATS_FILTER = "tasks_stats_filter"
    const val TIME_STATS_FILTER = "time_stats_filter"
    const val ROUTINES_STATS_FILTER = "routines_stats_filter"
    const val TASKS_COLLAPSED = "tasks_collapsed"
    const val TIME_COLLAPSED = "time_collapsed"
    const val ROUTINES_COLLAPSED = "routines_collapsed"
    /** "0" when Tijd's filter leaves invoiced entries out (Windows' device.timeInvoiced; a view choice, not tied to an account). */
    const val TIME_INVOICED = "time_invoiced"
    const val LAST_PROJECT = "last_time_project"
    const val OPDRACHT = "opdracht_"
    /** The Google Calendar push channels this phone made ([CalendarWatcher]). */
    const val CALENDAR_WATCH = "calendar_watch"
    /** The ClickUp and Toggl webhooks this phone checked ([HookWatcher]). */
    const val SERVICE_HOOKS = "service_hooks"
    /** "1" when Appearance > Dynamic color is on: the app and its windows over the home screen follow it. */
    const val DYNAMIC_COLOR = "dynamic_color"

    /** What Health Connect already ticked off per routine on this phone ([to.wim.planner.data.model.HealthLedger]). */
    const val HC_LEDGER = "hc_ledger"

    /** The routines whose Health Connect history was ticked off once on this phone (comma-separated keys). */
    const val HC_BACKFILLED = "hc_backfilled"

    /** Which notifications come on this phone (and its watch): [to.wim.planner.data.model.DeviceNotify] as JSON (Wim, 2026-12-18). */
    const val NOTIFY = "notify"

    /** Set while a sign-out of the main account runs, so a start after an interruption finishes it. */
    const val SIGNING_OUT = "signing_out"

    private val exact = setOf(TASKS_HIDDEN, TIME_HIDDEN, CAL_HIDDEN, TASKS_FILTER, TIME_FILTER, LAST_PROJECT, CALENDAR_WATCH, SERVICE_HOOKS, HC_LEDGER, HC_BACKFILLED, NOTIFY,
        ROUTINES_FILTER, TASKS_STATS_FILTER, TIME_STATS_FILTER, ROUTINES_STATS_FILTER, TASKS_COLLAPSED, TIME_COLLAPSED, ROUTINES_COLLAPSED)

    /** Each widget's own calendars and projects ([to.wim.planner.data.model.WidgetScope]): they point into the account too. */
    fun accountBound(key: String): Boolean = key in exact || key.startsWith(OPDRACHT) || key.startsWith(to.wim.planner.data.model.WidgetScope.PREFIX)
}
