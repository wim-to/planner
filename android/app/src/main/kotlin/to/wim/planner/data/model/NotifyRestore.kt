package to.wim.planner.data.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * What comes back after Android took Planner's notifications and alarms away: a restart of the
 * phone, Planner stopped by the user or the system, or a crash (Wim, 2026-12-16). Plain, so it runs
 * on the JVM; the phone keeps the lists in a device-only file ([to.wim.planner.notify.Alarms]).
 *
 * - A reminder that was showing and was not swiped away, tapped or answered with a button shows
 *   again, quietly, while it still matters ([keep]).
 * - A snoozed reminder still comes, at its time or at once when that passed ([snoozeAt]).
 * - A routine's reminder whose moment passed while the phone was off comes once, while the moment
 *   is still open ([lateRoutines]); tasks and events already do this ([Reminders.build]).
 */
object NotifyRestore {
    /** A notification shown longer ago than this does not come back. */
    const val SHOWN_KEEP_MS = Dates.DAY

    /** How far back a routine's missed reminder is looked for (the moment itself turns missed after an hour). */
    const val LATE_ROUTINE_MS = 6 * Dates.HOUR

    /**
     * Whether [r], shown at [shownAt], is still worth showing again at [now]: not after a day, and an
     * event's or birthday's not once it has started (a whole-day one: once its day is over).
     */
    fun keep(r: Reminder, shownAt: Long, now: Long, zone: ZoneId): Boolean {
        if (now - shownAt >= SHOWN_KEEP_MS) return false
        return when (r.kind) {
            ReminderKind.EVENT, ReminderKind.BIRTHDAY ->
                if (r.allDay || r.kind == ReminderKind.BIRTHDAY) now < Dates.startOfDay(Dates.dayOf(r.whenMs, zone).plusDays(1), zone) else now < r.whenMs
            else -> true
        }
    }

    /**
     * The reminders of [list] that still come while [snoozed] (each reminder with when its snooze
     * brings it back) wait: a "Blijven herinneren" repeat of a routine moment that was snoozed stays
     * away until the snooze is over, else it came a few minutes after Snooze was tapped.
     */
    fun withoutSnoozed(list: List<Reminder>, snoozed: List<Pair<Reminder, Long>>): List<Reminder> {
        val until = HashMap<String, Long>()
        for ((r, due) in snoozed) {
            for (id in Reminders.partIds(r)) {
                val m = momentOf(id) ?: continue
                until[m] = maxOf(until[m] ?: Long.MIN_VALUE, due)
            }
        }
        if (until.isEmpty()) return list
        return list.filter { r -> Reminders.partIds(r).none { id -> momentOf(id)?.let { m -> until[m]?.let { r.at < it } } == true } }
    }

    /**
     * Whether the event of [r] still stands as [r] says it: in [events], not declined and not moved
     * to another time. One that isn't there is gone only where the events are [loaded] (asked with
     * the start [r] names); one made offline may have its real id by now.
     */
    fun eventStands(r: Reminder, events: List<CalEvent>, loaded: (Long) -> Boolean): Boolean {
        val e = events.firstOrNull { "event:${it.key}" == r.target }
        // A whole day starts at another moment in another time zone: moved is a day or more.
        if (e != null) return !e.declined && if (r.allDay) kotlin.math.abs(e.start - r.whenMs) < Dates.DAY else e.start == r.whenMs
        return events.isEmpty() || Outbox.TEMP in r.target || !loaded(r.whenMs)
    }

    /**
     * Whether the reminder [r] still says something true about [t]: its task, not done and still
     * planned or due then. Planned on another day or without a deadline since, it goes
     * (audit 2026-12-23, round 4).
     */
    fun taskStands(r: Reminder, t: Task): Boolean {
        if ("task:${t.id}" != r.target || t.done) return false
        // The moment, not its text: Notion writes a time back in another way than it was sent.
        return when (r.kind) {
            ReminderKind.PLANNING -> OutboxFields.sameMoment(r.id.removePrefix("plan:${t.id}:"), t.ps)
            ReminderKind.OVERDUE -> OutboxFields.sameMoment(r.id.removePrefix("late:${t.id}:").substringBeforeLast(':'), t.ps)
            ReminderKind.DEADLINE -> OutboxFields.sameMoment(r.id.removePrefix("due:${t.id}:"), t.deadlineFull ?: t.deadline)
            else -> true
        }
    }

    /**
     * [r] as it is for its event that was moved ([eventStands] says no) while that still lies ahead of
     * [now] and no reminder of its new time is still to come: it says the new time instead of going.
     */
    fun eventMoved(r: Reminder, events: List<CalEvent>, now: Long): Reminder? {
        if (r.kind != ReminderKind.EVENT || r.combined) return null
        val e = events.firstOrNull { "event:${it.key}" == r.target }?.takeIf { !it.declined && it.start > now } ?: return null
        val minutes = r.id.substringAfterLast(':').toLongOrNull() ?: return null
        return if (e.start - minutes * Dates.MINUTE > now) null else r.copy(whenMs = e.start, allDay = e.allDay)
    }

    /**
     * Whether the routine reminder [r] still says something true: a low supply while it is low, a count
     * while something is left to do, a moment while it isn't ticked off; never one of a routine that is gone or paused.
     */
    fun routineStands(r: Reminder, routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int): Boolean {
        val (key, day, _) = Reminders.routineMoment(r.id) ?: return true
        if (!Reminders.isSupply(r) && !Reminders.isCount(r)) return notTicked(momentState(r, routines, logs, now))
        val routine = routines.firstOrNull { it.key == key }?.takeIf { !it.paused } ?: return false
        return if (Reminders.isSupply(r)) Routines.supplyLow(routine) else Routines.countLeft(routine, LocalDate.parse(day), logs, weekStart) > 0
    }

    /**
     * Whether everything [r] is about was surely done: its tasks are there and done, its routine moments
     * ticked off or skipped, a count reached. A low supply never is: ticking off the dose doesn't fill it. Something that can't be found (not loaded, an account that is signed
     * out for a moment) is not: a reminder nobody saw yet must not be lost (Wim, 2026-12-25).
     */
    fun over(r: Reminder, tasks: List<Task>, routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime, weekStart: Int): Boolean =
        (if (r.combined) r.parts else listOf(r)).all { p ->
            if (p.target.startsWith("task:")) {
                tasks.any { "task:${it.id}" == p.target && it.done }
            } else if (Reminders.isSupply(p) || Reminders.isCount(p)) {
                // Gone only when its routine is there and it no longer says something true.
                val key = Reminders.routineMoment(p.id)?.first
                routines.any { it.key == key && !it.paused } && !routineStands(p, routines, logs, now, weekStart)
            } else {
                momentState(p, routines, logs, now).let { it == "done" || it == "skipped" }
            }
        }

    /** When a snooze that was due at [at] shows: then, or a moment after [now] when that passed while the phone was off. */
    fun snoozeAt(at: Long, now: Long): Long = maxOf(at, now + Reminders.LATE_DELAY_MS)

    /** The moment a routine reminder's id is about ("rt:<key>:<day>:<HH>:<MM>"), without its repeat number. */
    private fun momentOf(id: String): String? {
        val p = id.split(':')
        if (p.size != 6 || p[0] != "rt" || p[5].toIntOrNull() == null) return null
        return p.subList(0, 5).joinToString(":")
    }

    /**
     * Routine reminders ([past], computed from [LATE_ROUTINE_MS] ago) whose time passed before [now]
     * without showing: the phone was off or Planner was stopped. One per moment (the latest), only
     * where nothing of that moment showed ([fired]; null the very first time: nothing) or is still
     * to come ([coming]), only from [since] on ([Reminders.firedSince]), and only while the moment
     * is still open ([open]). They come a moment after [now]. Low-supply and count reminders don't come late.
     */
    fun lateRoutines(past: List<Reminder>, coming: List<Reminder>, fired: Set<String>?, now: Long, since: Long = Long.MIN_VALUE, open: (Reminder) -> Boolean): List<Reminder> {
        if (fired == null) return emptyList()
        val shown = fired.mapNotNullTo(HashSet()) { momentOf(it) }
        val ahead = coming.flatMap { Reminders.partIds(it) }.mapNotNullTo(HashSet()) { momentOf(it) }
        return past
            .filter { it.kind == ReminderKind.ROUTINE && it.at < now && it.at >= since }
            .mapNotNull { r -> momentOf(r.id)?.let { it to r } }
            .filter { (m, _) -> m !in shown && m !in ahead }
            .groupBy({ it.first }, { it.second })
            .mapNotNull { (_, list) -> list.maxByOrNull { it.at } }
            .filter(open)
            .map { it.copy(at = now + Reminders.LATE_DELAY_MS) }
            .sortedBy { it.id }
    }

    /**
     * The state of [r]'s routine moment at [now] ("open", "planned", "missed", "done", "skipped"):
     * [GONE] when its routine is gone or paused, null when [r] is no routine moment or the moment
     * isn't there any more.
     */
    fun momentState(r: Reminder, routines: List<Routine>, logs: List<RoutineLog>, now: LocalDateTime): String? {
        val (key, day, time) = Reminders.routineMoment(r.id) ?: return null
        val routine = routines.firstOrNull { it.key == key }?.takeIf { !it.paused } ?: return GONE
        return Routines.reminderState(routine, LocalDate.parse(day), time, logs, now)
    }

    /** [momentState] of a routine that is gone or paused. */
    const val GONE = "gone"

    /** A routine's late reminder comes only while its moment is still to do. */
    fun stillOpen(state: String?): Boolean = state == "open" || state == "planned"

    /** A shown routine reminder comes back unless its moment was ticked off or skipped, or its routine is gone. */
    fun notTicked(state: String?): Boolean = state != "done" && state != "skipped" && state != GONE
}
