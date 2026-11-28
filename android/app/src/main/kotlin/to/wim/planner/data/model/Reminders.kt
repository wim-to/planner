package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId

/** What a notification is about; [target] opens the right panel when it is tapped. */
enum class ReminderKind { EVENT, PLANNING, DEADLINE, LONG_RUNNING }

data class Reminder(
    /** Stable id: the same reminder keeps its id across reschedules. */
    val id: String,
    val at: Long,
    val kind: ReminderKind,
    val title: String,
    /** When the event, planning or deadline itself starts. */
    val whenMs: Long,
    val allDay: Boolean,
    /** "event:<cal|id>", "task:<id>" or "time:<entry id>". */
    val target: String,
    val hours: Int = 0,
)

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

    /** Every notification due in [now, now + horizon). */
    fun build(
        data: ScheduleInput,
        settings: PlannerSettings,
        now: Long,
        zone: ZoneId,
        horizon: Long = 2 * Dates.DAY,
    ): List<Reminder> {
        val n = settings.notify
        val end = now + horizon
        val out = ArrayList<Reminder>()
        fun add(r: Reminder) {
            if (r.at in now until end) out.add(r)
        }
        if (n.events) {
            for (e in data.events) {
                val visible = settings.cal[e.calendarId]?.on != false || e.calendarId == settings.slotCal
                if (!visible || e.declined) continue
                for (m in eventMinutes(e, data.calendars)) {
                    add(Reminder("ev:${e.key}:$m", e.start - m * Dates.MINUTE, ReminderKind.EVENT, e.title, e.start, e.allDay, "event:${e.key}"))
                }
            }
        }
        for (t in data.tasks) {
            if (t.done) continue
            if (n.taskPlanning && t.ps != null) {
                val plan = Planning.planOf(t, zone)
                if (plan != null) {
                    val at = if (plan.allDay) allDayMoment(Dates.dayOf(plan.start, zone), n.allDayMinute, n.lead, zone) else plan.start - n.lead * Dates.MINUTE
                    add(Reminder("plan:${t.id}:${t.ps}", at, ReminderKind.PLANNING, t.title, plan.start, plan.allDay, "task:${t.id}"))
                }
            }
            val due = t.deadlineFull ?: t.deadline
            if (n.taskDeadline && due != null) {
                val ms = Dates.parse(due, zone)
                if (ms != null) {
                    val allDay = Dates.isDateOnly(due)
                    val at = if (allDay) allDayMoment(Dates.dayOf(ms, zone), n.allDayMinute, n.lead, zone) else ms - n.lead * Dates.MINUTE
                    add(Reminder("due:${t.id}:$due", at, ReminderKind.DEADLINE, t.title, ms, allDay, "task:${t.id}"))
                }
            }
        }
        if (n.longRunningHours > 0) {
            for (e in data.entries) {
                if (!e.running) continue
                add(Reminder("long:${e.id}", e.start + n.longRunningHours * Dates.HOUR, ReminderKind.LONG_RUNNING, e.description, e.start, false, "time:${e.id}", n.longRunningHours))
            }
        }
        return out.sortedBy { it.at }
    }
}

/** The parts of the loaded data that notifications and widgets read. */
data class ScheduleInput(
    val calendars: List<CalendarInfo>,
    val events: List<CalEvent>,
    val tasks: List<Task>,
    val entries: List<TimeEntry>,
)
