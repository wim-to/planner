package to.wim.planner.data.model

import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId

/** A button on a reminder notification (spec section 6, "Meldingen", quick actions). */
enum class QuickAction { JOIN, ROUTE, SNOOZE, START, COMPLETE, TOMORROW, PLAN, STOP, DONE, SKIP, ADD }

/**
 * Which buttons a reminder gets and what they change. Plain, so it runs on the JVM. Android shows
 * three buttons at most, so each kind keeps its three most useful ones.
 */
object QuickActions {
    /** Snooze on an event or birthday shows it again this much later (Wim, 2026-12-09: 15 minutes). */
    const val SNOOZE_EVENT_MS = 15 * Dates.MINUTE

    /** Snooze on a task or routine (Wim, 2026-12-16: 30 minutes). */
    const val SNOOZE_MS = 30 * Dates.MINUTE

    /** How much later Snooze shows a reminder of [kind] again: 15 minutes for events and birthdays, else 30. */
    fun snoozeMs(kind: ReminderKind): Long = if (snoozesShort(kind)) SNOOZE_EVENT_MS else SNOOZE_MS

    /**
     * [r] snoozed at [now]: the same reminder, due again [snoozeMs] later. Its moment moves with it,
     * so the notification that comes back has a dismissal id of its own (WatchCodec.dismissalId):
     * Wear OS takes away a new notification with an id that was dismissed, on the phone and the
     * watch, and the snoozed one vanished as soon as it came back (Wim, 2026-12-20).
     */
    fun snoozed(r: Reminder, now: Long): Reminder = r.copy(at = now + snoozeMs(r.kind))

    /** [r] shown again at [now] (after a button that failed, or a restart): a new showing, so a moment of its own. */
    fun reshown(r: Reminder, now: Long): Reminder = r.copy(at = if (now > r.at) now else r.at + 1)

    /** Events and birthdays keep the short snooze ("Snooze 15 min"), the rest says 30. */
    fun snoozesShort(kind: ReminderKind): Boolean = kind == ReminderKind.EVENT || kind == ReminderKind.BIRTHDAY

    /** How long "Taak voltooid" / "Gepland voor morgen" with Ongedaan maken stays. */
    const val UNDO_MS = 10_000L

    /**
     * The buttons for a reminder of [kind]. [hasJoin]: the event has a video call link,
     * [hasLocation]: a location, [canComplete]: the task can be ticked off from Planner,
     * [canStart]: its project tracks time (an event's or slot's: EventTimer, Wim 2026-12-10). An
     * event with a call link, a place and a project drops Snooze for Timer starten. [count]: a count
     * routine that is behind ("+1" and Later).
     */
    /** The buttons of several tasks of one project at the same moment ([Reminders.combine]): Alles voltooien and Morgen. */
    fun combined(canComplete: Boolean): List<QuickAction> = listOfNotNull(QuickAction.COMPLETE.takeIf { canComplete }, QuickAction.TOMORROW)

    fun of(kind: ReminderKind, hasJoin: Boolean = false, hasLocation: Boolean = false, canComplete: Boolean = false, canStart: Boolean = false, count: Boolean = false): List<QuickAction> {
        val list = when (kind) {
            ReminderKind.EVENT -> listOfNotNull(QuickAction.JOIN.takeIf { hasJoin }, QuickAction.START.takeIf { canStart }, QuickAction.ROUTE.takeIf { hasLocation }, QuickAction.SNOOZE)
            ReminderKind.BIRTHDAY -> listOf(QuickAction.SNOOZE)
            ReminderKind.PLANNING -> listOfNotNull(QuickAction.START.takeIf { canStart }, QuickAction.COMPLETE.takeIf { canComplete }, QuickAction.TOMORROW, QuickAction.PLAN)
            ReminderKind.DEADLINE, ReminderKind.OVERDUE -> listOfNotNull(QuickAction.COMPLETE.takeIf { canComplete }, QuickAction.TOMORROW, QuickAction.PLAN)
            ReminderKind.LONG_RUNNING -> listOf(QuickAction.STOP)
            // A routine: Gedaan, Later (30 min) and Overslaan, without asking (docs/planner-spec.md, "Routines").
            ReminderKind.ROUTINE -> if (count) listOf(QuickAction.ADD, QuickAction.SNOOZE) else listOf(QuickAction.DONE, QuickAction.SNOOZE, QuickAction.SKIP)
        }
        return list.take(3)
    }

    /**
     * What Voltooien on [r] opens in the app (Wim, 2026-12-17): "complete:<task id>", or for a
     * combined reminder its tasks' ids with commas ("complete:a,b"). The app opens the task with
     * "Taak voltooien?" (several: one question for all of them), as its own Voltooien button does.
     */
    fun completeTarget(r: Reminder): String {
        val targets = if (r.combined) r.parts.map { it.target } else listOf(r.target)
        return "complete:" + targets.filter { it.startsWith("task:") }.map { it.removePrefix("task:") }.distinct().joinToString(",")
    }

    /** The task ids of a [completeTarget] (what follows "complete:"). */
    fun completeIds(ids: String): List<String> = ids.split(',').filter { it.isNotBlank() }.distinct()

    /**
     * The planning that Morgen gives: a timed [plan] keeps its time of day and length on the day
     * after [now]; a whole-day one, or a task without planning (a deadline), the whole day tomorrow.
     */
    fun tomorrow(plan: Plan?, now: Long, zone: ZoneId): Plan {
        val day = Dates.dayOf(now, zone).plusDays(1)
        if (plan == null || plan.allDay) {
            val start = Dates.startOfDay(day, zone)
            return Plan(start, Dates.startOfDay(day.plusDays(1), zone), true)
        }
        val time = Instant.ofEpochMilli(plan.start).atZone(zone).toLocalTime()
        val start = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
        return plan.copy(start = start, end = start + (plan.end - plan.start))
    }

    /**
     * [location] in Google Maps, a search for its text (the app when installed, else the browser);
     * a location that is itself a web address (a video call link) opens that address; null when
     * empty (Wim, 2026-12-10). Windows/web: lib/maps.js placeUrl.
     */
    /**
     * The meeting link of an event: Google Meet's link, or the first video entry point that is an
     * https address (Windows: commands.js joinLink). Anything else is never opened.
     */
    fun joinUrl(hangoutLink: String?, videoUris: List<String?>): String? =
        hangoutLink ?: videoUris.firstOrNull { it != null && it.startsWith("https://") }

    fun placeUrl(location: String?): String? {
        val text = location?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (Regex("^https://\\S+$", RegexOption.IGNORE_CASE).matches(text)) return text
        return "https://www.google.com/maps/search/?api=1&query=" + URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }

    /** Directions to [location] in Google Maps (the app when installed, else the browser). */
    fun routeUrl(location: String): String =
        "https://www.google.com/maps/dir/?api=1&destination=" + URLEncoder.encode(location.trim(), "UTF-8")
}
