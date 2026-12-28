package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId

/** What a notification is about; [target] opens the right panel when it is tapped. */
enum class ReminderKind { EVENT, BIRTHDAY, PLANNING, OVERDUE, DEADLINE, LONG_RUNNING, ROUTINE }

data class Reminder(
    /** Stable id: the same reminder keeps its id across reschedules. */
    val id: String,
    val at: Long,
    val kind: ReminderKind,
    val title: String,
    /** When the event, planning or deadline itself starts. */
    val whenMs: Long,
    val allDay: Boolean,
    /** "event:<cal|id>", "task:<id>", "time:<entry id>" or "routine:<id>" (a routine opens its details, as a task; [id] names its moment). */
    val target: String,
    /** A long-running timer's hours; for a count routine's reminder the number still to go. */
    val hours: Int = 0,
    /** A low-supply reminder's stock with its unit ("6 pil(len)"). */
    val detail: String = "",
    /**
     * What reminders of the same moment are combined by ([Reminders.combine]): a task's project id,
     * a routine's category ("" for none); empty for the other kinds.
     */
    val group: String = "",
    /** A combined reminder's own reminders, in order ([Reminders.combine]); empty for a single one. */
    val parts: List<Reminder> = emptyList(),
) {
    /** Several reminders of the same moment as one notification ([Reminders.combine]). */
    val combined: Boolean get() = parts.isNotEmpty()

    /** A combined reminder of routines (else of tasks). */
    val routinesGroup: Boolean get() = combined && kind == ReminderKind.ROUTINE
}

/**
 * Notifications (spec section 6, "Meldingen"), computed from the cached data and rescheduled
 * after every refresh. Plain, so it runs on the JVM; the same rules as the web app's notify.js.
 */


object Reminders {
    /** The moment to notify for a date-only value: on [day] (or the day before for a 1-day lead) at [minute]. */
    fun allDayMoment(day: LocalDate, minute: Int, lead: Int, zone: ZoneId): Long =
        Dates.at(if (lead >= 1440) day.minusDays(1) else day, minute, zone)

    /** Popup reminder minutes of [e]: its own, or its calendar's defaults. */
    fun eventMinutes(e: CalEvent, calendars: List<CalendarInfo>): List<Int> =
        e.reminders ?: calendars.firstOrNull { it.id == e.calendarId }?.defaultReminders.orEmpty()

    /**
     * When to notify for the birthday [e]: the reminders set on it in Google when it has any, else
     * Planner's own setting [n] (Google does not share its birthday notification setting). Pairs of
     * an id part and the moment. Same rules as notify.js birthdayMoments.
     */
    fun birthdayMoments(e: CalEvent, n: NotifySettings, zone: ZoneId): List<Pair<String, Long>> {
        val own = e.reminders.orEmpty()
        if (own.isNotEmpty()) return own.map { m -> m.toString() to e.start - m * Dates.MINUTE }
        val day = Dates.dayOf(e.start, zone)
        return n.birthdayAlerts.map { a -> "b${a.days}@${a.time}" to Dates.at(day.minusDays(a.days.toLong()), a.minute, zone) }
    }

    /**
     * Every notification due in [now, now + horizon). With [fired] (the ids already shown), one
     * whose moment passed while the thing itself still lies ahead comes now instead of never: a
     * task planned in Google Tasks for noon that the phone only heard of at 11:50 (Wim, 2026-12-05).
     * Per item only the latest passed one, and only when that one didn't show, and only from [since]
     * on ([firedSince]): what showed before the phone kept track is unknown. One about a whole day is
     * still about something until that day is over, but comes late only when the phone was off at its
     * moment ([gap]): a task planned for today this afternoon doesn't remind at once.
     */
    fun build(
        data: ScheduleInput,
        settings: PlannerSettings,
        now: Long,
        zone: ZoneId,
        horizon: Long = 2 * Dates.DAY,
        fired: Set<String>? = null,
        since: Long = Long.MIN_VALUE,
        gap: Gap? = null,
    ): List<Reminder> {
        val n = settings.notify
        val end = now + horizon
        val out = ArrayList<Reminder>()
        val late = HashMap<String, Pair<Reminder, Long>>()
        fun dayAfter(ms: Long) = Dates.startOfDay(Dates.dayOf(ms, zone).plusDays(1), zone)
        fun wasOff(at: Long, until: Long) = until > now && gap != null && at in gap.from..gap.to && now <= gap.seen + GAP_LATE_MS
        // [until]: when the whole day the reminder is about is over; 0 for one with a time.
        fun add(r: Reminder, until: Long = if (r.allDay) dayAfter(r.whenMs) else 0) {
            if (r.at in now until end) {
                out.add(r)
            } else if (fired != null && r.at < now && r.at >= now - LATE_LOOKBACK_MS && r.at >= since && (r.whenMs > now || wasOff(r.at, until))) {
                val other = late[r.target]?.first
                if (other == null || r.at > other.at) late[r.target] = r to until
            }
        }
        if (n.events) {
            for (e in data.events) {
                val visible = settings.cal[e.calendarId]?.on != false || Slots.isSlot(e, settings)
                if (!visible || e.declined || e.eventType == BIRTHDAY || e.eventType == StatusEvents.WORK_LOCATION || !calNotify(settings, e.calendarId)) continue
                for (m in eventMinutes(e, data.calendars)) {
                    add(Reminder("ev:${e.key}:$m", e.start - m * Dates.MINUTE, ReminderKind.EVENT, e.title, e.start, e.allDay, "event:${e.key}"))
                }
            }
        }
        if (n.birthdays) {
            for (e in data.events) {
                // Birthdays follow their own switch, not a calendar's (Wim, 2026-12-18: Verjaardagen under Afspraken).
                if (e.eventType != BIRTHDAY || settings.cal[e.calendarId]?.on == false) continue
                for ((part, at) in birthdayMoments(e, n, zone)) {
                    add(Reminder("ev:${e.key}:$part", at, ReminderKind.BIRTHDAY, e.title, e.start, true, "event:${e.key}"))
                }
            }
        }
        for (t in data.tasks) {
            if (t.done || !NotifySources.taskOn(settings, t.projectId, t.sourceKey)) continue
            if (n.taskPlanning && t.ps != null) {
                val plan = Planning.planOf(t, zone)
                if (plan != null) {
                    val at = if (plan.allDay) allDayMoment(Dates.dayOf(plan.start, zone), n.allDayMinute, n.lead, zone) else plan.start - n.lead * Dates.MINUTE
                    add(Reminder("plan:${t.id}:${t.ps}", at, ReminderKind.PLANNING, t.title, plan.start, plan.allDay, "task:${t.id}", group = t.projectId))
                    // Every day after its planning ended, again at the all-day time until it is ticked off
                    // or planned again (issue #216); only without a deadline (Wim, 2026-12-12). The same rule as notify.js.
                    var day = Dates.dayOf(now, zone)
                    while (Dates.startOfDay(day, zone) < end) {
                        if (Planning.carriesOver(t, day, zone)) {
                            add(Reminder("late:${t.id}:${t.ps}:$day", allDayMoment(day, n.allDayMinute, 0, zone), ReminderKind.OVERDUE, t.title, plan.start, plan.allDay, "task:${t.id}", group = t.projectId), Dates.startOfDay(day.plusDays(1), zone))
                        }
                        day = day.plusDays(1)
                    }
                }
            }
            val due = t.deadlineFull ?: t.deadline
            if (n.taskDeadline && due != null) {
                val ms = Dates.parse(due, zone)
                if (ms != null) {
                    val allDay = Dates.isDateOnly(due)
                    val at = if (allDay) allDayMoment(Dates.dayOf(ms, zone), n.allDayMinute, n.lead, zone) else ms - n.lead * Dates.MINUTE
                    add(Reminder("due:${t.id}:$due", at, ReminderKind.DEADLINE, t.title, ms, allDay, "task:${t.id}", group = t.projectId))
                }
            }
        }
        if (n.longRunningHours > 0) {
            for (e in data.entries) {
                // A project's switch covers its tasks only, not the timer (Wim, 2026-12-18).
                if (!e.running) continue
                add(Reminder("long:${e.id}", e.start + n.longRunningHours * Dates.HOUR, ReminderKind.LONG_RUNNING, e.description, e.start, false, "time:${e.id}", n.longRunningHours))
            }
        }
        // Only where nothing for the same item is still to come.
        val coming = out.groupBy { it.target }
        // And not when the latest passed one showed: an earlier one that didn't never comes after it.
        // Tomorrow's notice of an overdue task doesn't stand for today's.
        for ((r, until) in late.values) {
            val ahead = coming[r.target].orEmpty().any { r.whenMs > now || it.at < until }
            if (!ahead && r.id !in fired.orEmpty()) out.add(r.copy(at = now + LATE_DELAY_MS))
        }
        return out.sortedBy { it.at }
    }

    /** Off for a calendar switched off under Settings › Notifications (spec section 3, `cal.<id>.notify`). */
    /**
     * [Routines.reminders] as reminders: the routine's name, "Routine om 20:00" and the buttons
     * Gedaan, Snooze and Overslaan. The id holds the routine and its moment ([routineMoment]). A
     * count routine that is behind ([isCount]) says how many are left (in [Reminder.hours]) and has +1 and Snooze.
     * A low supply ([isSupply]) says what is left ([Reminder.detail]).
     */
    fun routines(list: List<Routines.Due>, zone: ZoneId, n: NotifySettings = NotifySettings()): List<Reminder> = list.filter { d ->
        // Settings › Notifications › Routines (synced): all of them, the low supply, a category.
        n.routines && d.routine.category !in n.routinesMuted && (!d.supply || n.routineSupply)
    }.map { d ->
        val whenMs = Dates.at(java.time.LocalDate.parse(d.day), Routines.minutes(d.time), zone)
        Reminder(d.id, d.at, ReminderKind.ROUTINE, d.routine.name, whenMs, false, Routines.openTarget(d.routine), if (d.count) d.left else 0, if (d.supply) d.routine.supply?.let { Routines.stockText(it) }.orEmpty() else "", group = d.routine.category)
    }

    /**
     * Reminders of the same moment as one notification (Wim, 2026-12-14): tasks of the same project
     * (planning, overdue and deadline) and routines of the same category (also all without one). A
     * count routine's and a low supply's reminder stay apart, as do events, birthdays and timers.
     * Android's own bundles are not used for this: Android 16 and later take an app's bundles apart
     * from three small ones on ([to.wim.planner.notify.NotifyGroups]). A combined reminder's id is
     * "grp:<t|r>:<at>:<group>", so it keeps its id when one of its parts goes; [Reminder.title] is the
     * project's name ([projectName]) or the category, the notification counts the parts. The same
     * rules as notify.js combineSchedule.
     */
    fun combine(list: List<Reminder>, projectName: (String) -> String?): List<Reminder> {
        fun family(r: Reminder): String? = when {
            r.group.isEmpty() && r.kind != ReminderKind.ROUTINE -> null
            r.combined -> null
            r.kind == ReminderKind.PLANNING || r.kind == ReminderKind.OVERDUE || r.kind == ReminderKind.DEADLINE -> "t"
            r.kind == ReminderKind.ROUTINE && !isSupply(r) && !isCount(r) -> "r"
            else -> null
        }
        val groups = list.groupBy { r -> family(r)?.let { Triple(it, r.at, r.group) } }
        val out = ArrayList<Reminder>()
        val done = HashSet<Triple<String, Long, String>>()
        for (r in list) {
            val key = family(r)?.let { Triple(it, r.at, r.group) }
            val parts = key?.let { groups[it] }.orEmpty()
            if (key == null || parts.size < 2) {
                out.add(r)
                continue
            }
            if (!done.add(key)) continue
            val tasks = key.first == "t"
            out.add(
                Reminder(
                    id = "grp:${key.first}:${key.second}:${key.third}",
                    at = r.at,
                    kind = parts.first().kind,
                    title = if (tasks) projectName(key.third).orEmpty() else key.third,
                    whenMs = parts.minOf { it.whenMs },
                    allDay = parts.all { it.allDay },
                    target = if (tasks) "tab:tasks" else "tab:routines",
                    group = key.third,
                    parts = parts,
                ),
            )
        }
        return out
    }

    /** The ids a shown [r] stands for: its own, and those of its parts when it is combined. */
    fun shownIds(r: Reminder): List<String> = listOf(r.id) + r.parts.map { it.id }

    /** The reminders a notification for [r] is about: a combined one's parts, else [r] itself ([to.wim.planner.watch.ReminderRules.replaces]). */
    fun partIds(r: Reminder): List<String> = if (r.combined) r.parts.map { it.id } else listOf(r.id)

    /** A low-supply reminder (its id ends in ":s"): no buttons, Aangevuld is on the routine's page. */
    fun isSupply(r: Reminder): Boolean = r.kind == ReminderKind.ROUTINE && r.id.endsWith(":s")

    /** A count routine's "behind" reminder (its id ends in ":c"). */
    fun isCount(r: Reminder): Boolean = r.kind == ReminderKind.ROUTINE && r.id.endsWith(":c")

    /** The routine key, day and time a routine reminder's [id] ("rt:<key>:<day>:<time>:<n>", or ":c" for a count routine) is about. */
    fun routineMoment(id: String): Triple<String, String, String>? {
        val p = id.split(':')
        if (p.size != 6 || p[0] != "rt") return null
        return Triple(p[1], p[2], p[3] + ":" + p[4])
    }

    fun calNotify(settings: PlannerSettings, calendarId: String): Boolean = settings.cal[calendarId]?.notify != false

    private const val BIRTHDAY = "birthday"

    /** At most this many reminder alarms are set at once ([to.wim.planner.notify.Alarms.schedule]). */
    const val MAX_ALARMS = 64

    /** The longest the reminders go without being planned again from what the phone has stored. */
    const val RENEW_MS = 6 * Dates.HOUR

    /** The entry in the kept shown reminders ("<id>\t<time>") that holds when the phone started keeping them. */
    const val FIRED_SINCE = "@since"

    /** The ids of the reminders shown lately, from the kept "<id>\t<time>" entries. */
    fun firedIds(kept: Set<String>): Set<String> = kept.mapTo(HashSet()) { it.substringBefore('\t') }.apply { remove(FIRED_SINCE) }

    /** From when on [kept] knows what showed ([startFired]): a passed reminder before that never comes late. */
    fun firedSince(kept: Set<String>): Long =
        kept.firstOrNull { it.substringBefore('\t') == FIRED_SINCE }?.substringAfter('\t', "")?.toLongOrNull() ?: Long.MIN_VALUE

    /**
     * What to keep the very first time ([kept] null: a new phone or the first start of a version
     * that keeps them): nothing shown yet, from [now] on. Whether the reminders that passed before
     * showed is unknown, so they never come late ([firedSince]).
     */
    fun startFired(kept: Set<String>?, now: Long): Set<String> = kept ?: setOf("$FIRED_SINCE\t$now")

    /**
     * When the reminders are planned again from the stored data, without a network or the periodic
     * refresh (which Doze can hold back for hours, and which waits for a network): within
     * [RENEW_MS], and no later than the last alarm set when [total] reminders didn't all fit. Also just
     * after midnight in [zone]: the widgets then show the new day, on a phone without a network too.
     */
    fun renewAt(kept: List<Reminder>, total: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val cap = minOf(now + RENEW_MS, Dates.startOfDay(Dates.dayOf(now, zone).plusDays(1), zone) + Dates.MINUTE)
        if (total <= kept.size || kept.isEmpty()) return cap
        // A minute after the last one, so that one has shown and is marked before the renewal looks for missed ones.
        return minOf(cap, maxOf(kept.maxOf { it.at } + Dates.MINUTE, now + Dates.MINUTE))
    }

    /**
     * How far back a missed reminder is looked for: well inside the days the shown ids are kept
     * ([to.wim.planner.notify.Alarms.fired]), else one set days ahead (a birthday a week before) came again.
     */
    const val LATE_LOOKBACK_MS = Dates.DAY

    /**
     * When the phone was off: from the last time the reminders were planned before it, to its start.
     * [seen]: the first time after that start that they were planned on data just loaded.
     */
    data class Gap(val from: Long, val to: Long, val seen: Long = to)

    /** How long after that first load ([Gap.seen]) a whole day's reminder may still come late. */
    const val GAP_LATE_MS = 15 * Dates.MINUTE

    /**
     * What to keep now that the reminders are planned at [now] on a phone that started at [boot]:
     * the time ("<now>") and the last time it was off ("<now>,<from>,<to>", with ",<seen>" once a load
     * ended: [loaded], [gapOf]). Alarms stand while the phone is on, also with Planner closed: only a
     * restart takes them away.
     */
    fun markRun(kept: String?, now: Long, boot: Long, loaded: Boolean): String {
        val last = kept?.split(',')?.map { it.toLongOrNull() ?: return "$now" }.orEmpty()
        // The time since the start is told in steps apart from the clock: a second or so is no restart.
        if (last.isNotEmpty() && last[0] < boot - Dates.MINUTE / 2) return "$now,${last[0]},$boot" + if (loaded) ",$now" else ""
        return when (last.size) {
            4 -> "$now,${last[1]},${last[2]},${last[3]}"
            3 -> "$now,${last[1]},${last[2]}" + if (loaded) ",$now" else ""
            else -> "$now"
        }
    }

    /** The last time the phone was off, as [markRun] kept it; null until something was loaded since. */
    fun gapOf(kept: String): Gap? = kept.split(',').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 4 }?.let { Gap(it[1], it[2], it[3]) }

    /** A late notification comes a moment after it is found, not in the same instant as the load. */
    const val LATE_DELAY_MS = 2_000L
}

/** The parts of the loaded data that notifications and widgets read. */
data class ScheduleInput(
    val calendars: List<CalendarInfo>,
    val events: List<CalEvent>,
    val tasks: List<Task>,
    val entries: List<TimeEntry>,
)
