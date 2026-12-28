package to.wim.planner.watch

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * What the phone and the watch say to each other over the Wear OS Data Layer (docs/architecture.md,
 * "Watch"). The phone does every network call; the watch only shows [WatchSnapshot] and sends
 * [WatchAction]s. Compiled into both apps (android/shared), so both always speak the same version.
 * Plain Kotlin: no Android types, unit tested on the JVM.
 */

/** Everything the watch shows, built by the phone (app: data/model/WatchData.kt). Times are epoch ms. */
@Serializable
data class WatchSnapshot(
    val v: Int = WatchCodec.VERSION,
    /** When the phone built it. */
    val at: Long = 0,
    /** Today and the next days with something on them (what has ended today left out). */
    val days: List<WatchDay> = emptyList(),
    /** Every task the watch can show: those in [groups] and those planned on [days]. */
    val tasks: List<WatchTask> = emptyList(),
    /** Taken: open tasks still to plan, by deadline group, as Taken on the phone shows them. */
    val groups: List<WatchGroup> = emptyList(),
    val running: WatchTimer? = null,
    /** Time logged today without the running timer, in minutes. */
    val workedMinutes: Long = 0,
    /** Time logged this week without the running timer, in minutes; null when the phone hasn't loaded the whole week. */
    val weekMinutes: Long? = null,
    /** When this week began: a running timer from before it counts from then. */
    val weekFrom: Long? = null,
    /** Today's stopped entries, newest first. */
    val entries: List<WatchEntry> = emptyList(),
    /** What "Timer starten" offers: today's and late tasks that can be timed, then the last things timed. */
    val starts: List<WatchStart> = emptyList(),
    /** False when Planner on the phone is not signed in: the watch then asks to open the phone. */
    val signedIn: Boolean = true,
    /** The language Planner on the phone shows (a BCP 47 tag such as "nl-BE"); null: the watch's own. */
    val lang: String? = null,
    /** The phone's clock format: "24h" or "12h"; null: 24h. */
    val timeFormat: String? = null,
    /** Where a new appointment made on the watch can go: the calendars you can write to, the phone's default first. */
    val calendars: List<WatchCalendar> = emptyList(),
    /** Where a new task made on the watch can go, in the order the phone's new-task form lists them. */
    val targets: List<WatchTarget> = emptyList(),
    /** What the watch's Filter can leave out: the calendars a widget can show, in the phone's order. */
    val filterCalendars: List<WatchOption> = emptyList(),
    /** What the watch's Filter can leave out: the projects, in the phone's order. */
    val filterProjects: List<WatchOption> = emptyList(),
    /** What the watch's Filter can leave out: the routine categories, "" (named in the app's language) last. */
    val filterCategories: List<WatchOption> = emptyList(),
    /** The Routines page: today's routines and the counted ones; null when Routines is not set up on the phone. */
    val routines: List<WatchRoutine>? = null,
)

/**
 * A routine on the watch's Routines page (Wim, 2026-12-14): [detail] is written by the phone in
 * its language (today's moments, or "1 van 3"); [count] for a counted routine (its button is +1).
 * A tap sends [WatchAction.ROUTINE].
 */
@Serializable
data class WatchRoutine(
    val key: String,
    val name: String,
    val icon: String? = null,
    val detail: String = "",
    val finished: Boolean = false,
    val count: Boolean = false,
    /** A moment of today was missed: [detail] in the error colour, as an overdue task's date. */
    val late: Boolean = false,
    /** The routine's colour ("#rrggbb"): its project's, else its category's; null: none. */
    val color: String? = null,
    /**
     * How far its tick circle is filled (0..1): per moment done or skipped, per +1 of a counted one.
     * Null from a phone app before the tick circle: the watch then fills it only when [finished].
     */
    val progress: Float? = null,
    /**
     * The section it is in, as the phone's Routines tab: [TODAY], [DAY], [WEEK] or [MONTH] (Wim,
     * 2026-12-17: headings as Taken's). Null from an older phone: one list without headings.
     */
    val group: String? = null,
    /** The row's second line, short enough for one line on the watch ("20:00 · 1 van 3"); null: [detail]. */
    val line: String? = null,
    /**
     * Due today: every routine of [TODAY] and [DAY], one of [WEEK] or [MONTH] only when its next
     * time is due ([Routines.countDueNow] on the phone). What the Routines tile and complication count.
     * True from an older phone.
     */
    val due: Boolean = true,
    /** All of today was skipped: its tick circle shows a cross instead of the check. */
    val skipped: Boolean = false,
) {
    companion object {
        const val TODAY = "today"
        const val DAY = "day"
        const val WEEK = "week"
        const val MONTH = "month"
    }
}

/** A calendar or a project in the watch's Filter. */
@Serializable
data class WatchOption(
    val id: String,
    val name: String,
    /** #rrggbb */
    val color: String? = null,
)

/**
 * What the watch leaves out (Wim, 2026-12-14): its own calendars and projects, chosen on the watch
 * like a widget's on the phone. The watch puts it on the Data Layer ([WatchCodec.FILTER_PATH]); the
 * phone leaves those out before it builds the snapshot, so the watch's lists, tiles and complications
 * all follow it and the few places the snapshot holds go to what is shown. A running timer always
 * stays.
 */
@Serializable
data class WatchFilter(val hiddenCals: List<String> = emptyList(), val hiddenProjects: List<String> = emptyList(), val hiddenCategories: List<String> = emptyList()) {
    fun calShown(id: String) = id !in hiddenCals

    fun projectShown(id: String) = id !in hiddenProjects

    fun withCal(id: String, shown: Boolean) = copy(hiddenCals = (if (shown) hiddenCals - id else hiddenCals + id).distinct().sorted())

    fun withProject(id: String, shown: Boolean) = copy(hiddenProjects = (if (shown) hiddenProjects - id else hiddenProjects + id).distinct().sorted())

    /** Routines of [category] ("" = none) on the Routines page. */
    fun categoryShown(category: String) = category !in hiddenCategories

    fun withCategory(category: String, shown: Boolean) = copy(hiddenCategories = (if (shown) hiddenCategories - category else hiddenCategories + category).distinct().sorted())

    /** How many of the snapshot's calendars, projects and routine categories are shown, and how many there are. */
    fun count(snapshot: WatchSnapshot): Pair<Int, Int> {
        val total = snapshot.filterCalendars.size + snapshot.filterProjects.size + snapshot.filterCategories.size
        val shown = snapshot.filterCalendars.count { calShown(it.id) } + snapshot.filterProjects.count { projectShown(it.id) } + snapshot.filterCategories.count { categoryShown(it.id) }
        return shown to total
    }
}

/** A calendar a new appointment from the watch can go in. */
@Serializable
data class WatchCalendar(
    val id: String,
    val name: String,
    /** #rrggbb: the colour set in Planner, else Google's. */
    val color: String? = null,
)

/** Where a new task from the watch can go: a project's Notion database, ClickUp list or Google Tasks list. */
@Serializable
data class WatchTarget(
    val project: String,
    /** The source's key in the project. */
    val source: String,
    /** The project's name. */
    val name: String,
    /** The database's or list's name, shown under the project's. */
    val list: String? = null,
    val color: String? = null,
) {
    val key: String get() = "$project/$source"
}

@Serializable
data class WatchDay(
    /** YYYY-MM-DD. */
    val date: String,
    val items: List<WatchItem>,
)

@Serializable
data class WatchItem(
    val key: String,
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean = false,
    /** #rrggbb: the calendar's or the project's colour. */
    val color: String? = null,
    val place: String? = null,
    /** A time slot of a project. */
    val slot: Boolean = false,
    /** A planned task: its id in [WatchSnapshot.tasks]. */
    val taskId: String? = null,
    /** The tasks in a time slot or meeting, ids in [WatchSnapshot.tasks]. */
    val taskIds: List<String> = emptyList(),
    /** A planned task that keeps only a start (Google Tasks): only [start] is shown, [end] is for the order. */
    val noEnd: Boolean = false,
    /** An event with a video call link. */
    val call: Boolean = false,
    /** An event's calendar: its name and #rrggbb colour (the colour set in Planner, else Google's). */
    val calendar: String? = null,
    val calendarColor: String? = null,
    /** The Planner project an event belongs to (not a time slot's: that is its title). */
    val project: String? = null,
    val projectColor: String? = null,
    /** An event's description as plain text, shortened to [WatchItem.NOTES_MAX] characters. */
    val notes: String? = null,
    /** The event shows as free instead of busy. */
    val free: Boolean = false,
    /** Your answer to an invitation: [ACCEPTED], [DECLINED], [TENTATIVE] or [NEEDS_ACTION]; null: not invited. */
    val response: String? = null,
    /** The guests (name, else e-mail), at most [GUESTS_MAX]; [guestCount] is how many there are in all. */
    val guests: List<String> = emptyList(),
    val guestCount: Int = 0,
    /**
     * On the day line instead of in the list (Wim, 2026-12-09): [CALENDAR] (an all-day event of a
     * compact calendar), [LOCATION] or [AWAY]; [HOLIDAY] and [BIRTHDAY] from phones of before
     * 2026-12-10. Null for an ordinary item.
     */
    val label: String? = null,
    /** A [CALENDAR] label's icon (CompactIcons' keys, the calendar's choice). */
    val labelIcon: String? = null,
    /** The day line entry the label belongs to (one icon per entry) and its place in the icon order (Wim, 2026-12-10). */
    val labelKey: String? = null,
    val labelRank: Int = 0,
    /** The icon's colour: the item's, or for out of office and working location their calendar's. */
    val labelColor: String? = null,
    /** Its project keeps time (EventTimer, Wim 2026-12-10): Starten starts a timer for it. */
    val canTime: Boolean = false,
    /**
     * A planned routine moment (Wim, 2026-12-17: it looks like the routine, not an appointment): the
     * routine's key ([WatchRoutine.key]), its icon and the moment's state ("planned", "open", "done",
     * "skipped", "missed"); [color] is the routine's. Null for anything else.
     */
    val routine: String? = null,
    val routineIcon: String? = null,
    val routineState: String? = null,
) {
    companion object {
        const val CALENDAR = "calendar"
        const val HOLIDAY = "holiday"
        const val LOCATION = "location"
        const val AWAY = "away"
        const val BIRTHDAY = "birthday"
        const val ACCEPTED = "accepted"
        const val DECLINED = "declined"
        const val TENTATIVE = "tentative"
        const val NEEDS_ACTION = "needsAction"
        const val NOTES_MAX = 300
        const val GUESTS_MAX = 8
    }
}

@Serializable
data class WatchTask(
    val id: String,
    val title: String,
    val project: String? = null,
    val color: String? = null,
    /** YYYY-MM-DD. */
    val deadline: String? = null,
    val late: Boolean = false,
    val planStart: Long? = null,
    val planEnd: Long? = null,
    val planAllDay: Boolean = false,
    /** The planning keeps only a start (Google Tasks): no end is shown. */
    val planNoEnd: Boolean = false,
    val status: String? = null,
    /** The phone's status group ("to_do", "in_progress", "custom", "complete", …): the status circle. */
    val statusGroup: String? = null,
    /** Its project keeps time: ▶ starts a timer on it. */
    val canTime: Boolean = false,
    /** Its service can hold a done state: it can be ticked off (after a confirmation on the watch). */
    val canComplete: Boolean = false,
    /** The deadline's time of day in minutes, when the service keeps one (Notion, ClickUp). */
    val deadlineMinute: Int? = null,
    /** Its notes (Google Tasks) as plain text, at most [NOTES_MAX] characters. */
    val notes: String? = null,
    /** Who it is assigned to (ClickUp, Notion people), by name. */
    val people: List<String> = emptyList(),
) {
    companion object {
        const val NOTES_MAX = 300
    }
}

/** [group] is the phone's DeadlineGroup name (Late, Today, Tomorrow, …). */
@Serializable
data class WatchGroup(val group: String, val ids: List<String>)

@Serializable
data class WatchTimer(
    val entryId: String,
    val title: String,
    val project: String? = null,
    val color: String? = null,
    val start: Long,
    /** The linked task's planned length, for the ring; null: no ring. */
    val plannedMs: Long? = null,
)

@Serializable
data class WatchEntry(
    val title: String,
    val project: String? = null,
    val color: String? = null,
    val start: Long,
    val end: Long,
)

/** One line in "Timer starten". [kind]: [TASK] (a task's id) or [ENTRY] (an entry to start again). */
@Serializable
data class WatchStart(
    val kind: String,
    val id: String,
    val title: String,
    val project: String? = null,
    val color: String? = null,
) {
    companion object {
        const val TASK = "task"
        const val ENTRY = "entry"
        /** An event or time slot ([WatchItem.key]): the timer its "Timer starten" fills in (EventTimer). */
        const val EVENT = "event"
    }
}

/** A tap on the watch, done by the phone. [id] comes back in [WatchResult]. */
@Serializable
data class WatchAction(
    val id: String,
    val type: String,
    /** The task id ([COMPLETE], [START] with a task), the entry id ([STOP], [START] with an entry). */
    val target: String? = null,
    /** [START] of a task or an entry: [WatchStart.TASK] or [WatchStart.ENTRY]. */
    val kind: String? = null,
    /** [START] while a timer runs: stop that one first (confirmed on the watch). */
    val switch: Boolean = false,
    /** [NEW_EVENT], [NEW_TASK]: the title, as spoken or typed on the watch. */
    val title: String? = null,
    /** [NEW_EVENT]: the calendar's id ([WatchCalendar.id]). */
    val calendar: String? = null,
    /** [NEW_EVENT] at a time: its start and end (epoch ms). */
    val start: Long? = null,
    val end: Long? = null,
    /**
     * [NEW_EVENT] for the whole day, [NEW_TASK] for a day (YYYY-MM-DD): the phone turns it into
     * times in its own time zone. A task without one gets no date.
     */
    val date: String? = null,
    /** [RESPOND]: your answer, [WatchItem.ACCEPTED], [WatchItem.DECLINED] or [WatchItem.TENTATIVE]; [target] is the event's key. */
    val response: String? = null,
    /** [NEW_TASK]: where it goes ([WatchTarget.project] and [WatchTarget.source]). */
    val project: String? = null,
    val source: String? = null,
    /** [QUICK]: the button ([WatchNotice.BUTTONS]); [target] is then the notice's [WatchNotice.reminder]. */
    val button: String? = null,
    /** [COMPLETE] or [QUICK] Voltooien: the done status picked on the watch after [WatchResult.CHOOSE]. */
    val status: String? = null,
) {
    companion object {
        const val STOP = "stop"
        const val START = "start"
        const val COMPLETE = "complete"
        /** A new appointment, made on the watch. */
        const val NEW_EVENT = "new_event"
        /** A new task, made on the watch. */
        const val NEW_TASK = "new_task"
        /** Your answer to an invitation (confirmed on the watch). */
        const val RESPOND = "respond"
        /** A routine ([target] its key): the next moment of today done, or one more for a counted one. */
        const val ROUTINE = "routine"
        /** Send a fresh snapshot (the watch app opened). */
        const val REFRESH = "refresh"
        /** A button on a reminder's notification on the watch ([button]): as the same button on the phone. */
        const val QUICK = "quick"
    }
}

/** The phone's answer to a [WatchAction]. [problem]: one of the constants below, null when [ok]. */
@Serializable
data class WatchResult(
    val id: String,
    val ok: Boolean,
    val problem: String? = null,
    /** [CHOOSE]: the done statuses to pick from. */
    val choices: List<String> = emptyList(),
) {
    companion object {
        /**
         * Ticking off needs a done status that isn't chosen yet ([choices]): the watch asks which one
         * and sends the action again with it ([WatchAction.status], Wim 2026-12-19).
         */
        const val CHOOSE = "choose"
        /** Something still has to be filled in: only Planner on the phone can do it. */
        const val ON_PHONE = "on_phone"
        /** The service refused or could not be reached. */
        const val FAILED = "failed"
        /** The task or the entry is no longer there. */
        const val GONE = "gone"
    }
}

/**
 * A reminder the phone just showed, for the watch to show as its own notification: a tap opens it in
 * the watch app instead of "Open on phone" (Wim, 2026-12-07). The phone's own notification then
 * stays off the watch (local only), so it isn't there twice. [title] and [text] are as the phone wrote
 * them, in the phone's language.
 */
@Serializable
data class WatchNotice(
    /** The reminder's id: dismissing it on one device dismisses it on the other. */
    val id: String,
    /** [EVENT], [BIRTHDAY], [TASK], [ROUTINE] or [TIMER]: the channel and icon (an older watch shows an unknown one as a task). */
    val kind: String,
    val title: String,
    val text: String,
    val whenMs: Long,
    val showWhen: Boolean = true,
    /** What it is about, as the phone's notification opens it: "event:<key>", "task:<id>" or "time:<entry id>". */
    val target: String,
    /** A combined reminder's parts' ids ([ReminderRules.replaces]); empty for one on its own. */
    val parts: List<String> = emptyList(),
    /**
     * The phone notification's buttons the watch shows too ([BUTTONS]), in the phone's order (Wim,
     * 2026-12-18): a tap sends [WatchAction.QUICK] and the phone does what its own button does.
     */
    val actions: List<String> = emptyList(),
    /** The phone's own reminder, as it stores it: sent back with a button, so the phone knows what it is about. */
    val reminder: String? = null,
    /**
     * The moment this showing is for (the reminder's time, or when a snooze brings it back); part of
     * its dismissal id ([WatchCodec.dismissalId]). 0 from a phone app before 3.11.2.
     */
    val at: Long = 0,
    /** Shown already, with other words now (its event was moved): it comes without a sound. */
    val quiet: Boolean = false,
) {
    companion object {
        const val SNOOZE = "SNOOZE"
        const val START = "START"
        const val COMPLETE = "COMPLETE"
        const val TOMORROW = "TOMORROW"
        const val STOP = "STOP"
        const val DONE = "DONE"
        const val SKIP = "SKIP"
        const val ADD = "ADD"

        /**
         * The phone's buttons that also work on the watch. Deelnemen and Route open a link and
         * Inplannen the phone's planner: those only on the phone.
         */
        val BUTTONS = listOf(SNOOZE, START, COMPLETE, TOMORROW, STOP, DONE, SKIP, ADD)

        /** Snooze on an event or birthday is 15 minutes, on the rest 30 (as the phone's QuickActions.snoozesShort). */
        fun snoozesShort(kind: String): Boolean = kind == EVENT || kind == BIRTHDAY

        /** Of the phone's buttons [phone] (QuickAction names), those the watch shows, in the same order. */
        fun onWatch(phone: List<String>): List<String> = phone.filter { it in BUTTONS }.distinct()

        const val EVENT = "event"
        const val BIRTHDAY = "birthday"
        const val TASK = "task"
        const val ROUTINE = "routine"
        const val TIMER = "timer"
    }
}

/**
 * The reminders the phone expects in the coming days, each with the words its notification will
 * show, so the watch can show them on its own while the phone is out of reach (Wim, 2026-12-12).
 * A Data Layer item of its own ([WatchCodec.REMINDERS_PATH]), apart from the snapshot.
 */
@Serializable
data class WatchReminders(
    val v: Int = WatchCodec.VERSION,
    /** When the phone built it. */
    val at: Long = 0,
    val list: List<WatchReminder> = emptyList(),
)

/** One reminder: [at] is when it goes off, [notice] what the watch shows then. */
@Serializable
data class WatchReminder(val at: Long, val notice: WatchNotice)

/**
 * The reminders the watch has its own alarm for ([WatchCodec.SCHEDULED_PATH], written by the
 * watch). The phone keeps its notification of those off the watch even when the watch can't be
 * reached, so it doesn't arrive there a second time when they meet again.
 */
@Serializable
data class WatchScheduled(val ids: List<String> = emptyList())

/**
 * When the watch shows a reminder of its own and when it lets one through from the phone, so each
 * shows once (Wim, 2026-12-12). Plain, so it is tested on the JVM.
 */
object ReminderRules {
    /** How far ahead the phone hands the watch its reminders: a long weekend without the phone. */
    const val HORIZON_MS = 4 * 24 * 60 * 60_000L
    /** At most this many alarms on the watch (the phone keeps the same number). */
    const val MAX = 64
    /** A reminder of the watch's own that comes this much later (watch off, asleep) is left out. */
    const val LATE_MS = 60 * 60_000L
    /** The phone's alarm and the watch's own for the same reminder come within this of each other. */
    const val SAME_MS = 10 * 60_000L

    /**
     * The reminders to set alarms for at [now], soonest first: those still ahead, and those whose
     * moment passed less than [LATE_MS] ago without showing here yet ([shownAt]). An alarm the watch
     * holds back (no exact alarms, asleep) must not be lost when a newer list comes in meanwhile; its
     * alarm in the past goes off at once. The phone keeps its copy off the watch for those too.
     */
    fun due(list: List<WatchReminder>, now: Long, shownFor: (String) -> Long? = { null }, shownAt: (String) -> Long?): List<WatchReminder> =
        list.distinctBy { it.notice.id }
            .filter { it.at > now || showOwn(it.at, now, shownAt(it.notice, shownFor, shownAt)) }
            .sortedBy { it.at }
            .take(MAX)

    /**
     * The phone's [incoming] list replaces the watch's [stored] one, but a reminder whose moment
     * passed less than [LATE_MS] before [now] stays: the phone leaves those out as soon as their
     * moment passes, which used to cancel the watch's alarm for one that had not gone off yet.
     */
    fun merge(stored: List<WatchReminder>, incoming: List<WatchReminder>, now: Long): List<WatchReminder> {
        val ids = incoming.mapTo(HashSet()) { it.notice.id }
        return incoming + stored.filter { it.at <= now && now - it.at <= LATE_MS && it.notice.id !in ids }
    }

    /**
     * Every stored reminder whose moment has come at [now] and that hasn't shown here yet. When one
     * alarm goes off these show with it: Android lets an app's alarms through only now and then
     * while the watch sleeps, so two reminders at the same minute can't wait for their own.
     */
    fun toShow(list: List<WatchReminder>, now: Long, shownFor: (String) -> Long? = { null }, shownAt: (String) -> Long?): List<WatchReminder> =
        list.distinctBy { it.notice.id }.filter { it.at <= now && showOwn(it.at, now, shownAt(it.notice, shownFor, shownAt)) }.sortedBy { it.at }

    /**
     * The watch's own alarm for a reminder due at [at] went off at [now]: show it, unless it is long
     * past or it was already shown ([shownAt], from the phone or the watch) around that time.
     */
    fun showOwn(at: Long, now: Long, shownAt: Long?): Boolean =
        now - at <= LATE_MS && (shownAt == null || shownAt < at - SAME_MS)

    /**
     * The phone sent a reminder at [now]: show it, unless the watch's own alarm already showed it
     * just now ([shownAt]). A snooze from the phone (15 or 30 minutes later) shows again.
     */
    fun showFromPhone(now: Long, shownAt: Long?): Boolean = shownAt == null || now - shownAt > SAME_MS

    /**
     * The routine moment "rt:<key>:<day>:<time>" a reminder's [id] is about when it is one of
     * "Blijven herinneren"'s reminders ("rt:<key>:<day>:<time>:<n>", n counting the repeats); null
     * for any other reminder (a count routine's ":c", a low supply's ":s", tasks, events).
     */
    fun routineMoment(id: String): String? {
        val p = id.split(':')
        if (p.size != 6 || p[0] != "rt" || p[5].toIntOrNull() == null) return null
        return p.take(5).joinToString(":")
    }

    /**
     * A new notification for the reminders [new] takes the place of a showing one for [old] (each a
     * reminder's id, or a combined one's parts' ids): "Blijven herinneren" reminds again every 30
     * minutes, and the earlier notification then goes (Wim, 2026-12-14). Only when every routine
     * moment [old] reminds of is in [new]; one that also reminds of something else stays.
     * Windows: lib/notify.js replacedNotifications.
     */
    fun replaces(new: Collection<String>, old: Collection<String>): Boolean {
        if (old.isEmpty()) return false
        val olds = old.map { routineMoment(it) ?: return false }
        val news = new.mapNotNullTo(HashSet()) { routineMoment(it) }
        return news.containsAll(olds)
    }

    /** The reminder ids a notice stands for: a combined one's parts, else its own. */
    fun ids(n: WatchNotice): List<String> = n.parts.ifEmpty { listOf(n.id) }

    /**
     * When [n] showed here: when every reminder it stands for ([ids]) showed, the earliest of those
     * times; null when one of them didn't. The phone and the watch can combine the same moment's
     * reminders differently (one side knows a reminder more, so "grp:…" on one side is a single
     * reminder on the other): the parts, not the notice's own id, tell whether it already showed.
     * One of an event that was moved since ([shownFor]: the start it showed with) didn't show yet.
     */
    fun shownAt(n: WatchNotice, shownFor: (String) -> Long? = { null }, shownAt: (String) -> Long?): Long? =
        if (n.kind == WatchNotice.EVENT && n.parts.isEmpty() && shownFor(n.id).let { it != null && it != n.whenMs }) null
        else ids(n).map { shownAt(it) ?: return null }.minOrNull()

    /**
     * A notification for the reminders [new] makes a showing one for [old] superfluous: everything
     * [old] reminds of is in [new] (the phone's combined copy of a reminder the watch's own alarm
     * just showed alone), or "Blijven herinneren" reminds of the same routine moment again ([replaces]).
     */
    fun covers(new: Collection<String>, old: Collection<String>): Boolean =
        old.isNotEmpty() && (new.containsAll(old) || replaces(new, old))

    /**
     * The watch has its own alarm for the phone's reminder [id] (combined from [parts], else empty):
     * for that id, or for every one of its parts (the watch may combine them differently).
     */
    fun watchHas(scheduled: Collection<String>, id: String, parts: Collection<String>): Boolean =
        id in scheduled || (parts.isNotEmpty() && scheduled.containsAll(parts))

    /**
     * The watches to hand a reminder to: those that say their Planner app can show notifications
     * ([WatchCodec.WATCH_CAPABILITY]). When none says so, the connected watches that set alarms for
     * reminders of their own ([showing]: a non-empty [WatchCodec.SCHEDULED_PATH] item, which a watch
     * only writes while it may show notifications), as the watch finds the phone (PR 372, Wim
     * 2026-12-19: Voltooien on the phone's copy asked on the phone).
     */
    fun noticeNodes(capable: Collection<String>, connected: Collection<String>, showing: Collection<String>): List<String> =
        if (capable.isNotEmpty()) capable.distinct() else connected.filter { it in showing }.distinct()

    /**
     * The other device took away the notification for the reminders [gone] (swiped, tapped or a
     * button, Wim 2026-12-18): a notification here for [id] (combined from [parts]) goes too when it
     * is that one, or everything it reminds of is in [gone]. A combined one with a reminder more
     * than the other side's stays.
     */
    fun dismissedBy(gone: Collection<String>, id: String?, parts: Collection<String>): Boolean =
        (id != null && id in gone) || (parts.isNotEmpty() && gone.containsAll(parts))
}

/**
 * A reminder's notification was taken away on one device ([WatchCodec.DISMISS_PATH]): its own id
 * and every reminder it stands for, so the other device takes its copy away too.
 */
@Serializable
data class WatchDismiss(val ids: List<String> = emptyList())

/** The Data Layer paths and capabilities, and the JSON both sides write. */
object WatchCodec {
    const val VERSION = 1
    /** A DataItem: the phone's latest [WatchSnapshot]. */
    const val SNAPSHOT_PATH = "/planner/snapshot"
    /** A message from the watch: a [WatchAction]. */
    const val ACTION_PATH = "/planner/action"
    /** A message from the phone: a [WatchResult]. */
    const val RESULT_PATH = "/planner/result"
    /** A message from the phone: a [WatchNotice]. */
    const val NOTICE_PATH = "/planner/notice"
    /** A DataItem from the phone: the coming [WatchReminders]. */
    const val REMINDERS_PATH = "/planner/reminders"
    /** A DataItem from the watch: the reminders it has its own alarm for ([WatchScheduled]). */
    const val SCHEDULED_PATH = "/planner/scheduled"
    /** A message either way: a reminder's notification was taken away there ([WatchDismiss]). */
    const val DISMISS_PATH = "/planner/dismiss"
    /** A DataItem from the watch: what it leaves out ([WatchFilter]). */
    const val FILTER_PATH = "/planner/filter"
    /** What the phone app declares (res/values/wear.xml), so the watch can find it. */
    const val PHONE_CAPABILITY = "planner_phone"
    /**
     * What the watch app declares while it can show notifications (wear: Notices.advertise), so the
     * phone sends reminders only where they will show; elsewhere Android copies the phone's own.
     */
    const val WATCH_CAPABILITY = "planner_watch_notices"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    fun encode(s: WatchSnapshot): ByteArray = json.encodeToString(WatchSnapshot.serializer(), s).toByteArray()
    fun encode(a: WatchAction): ByteArray = json.encodeToString(WatchAction.serializer(), a).toByteArray()
    fun encode(r: WatchResult): ByteArray = json.encodeToString(WatchResult.serializer(), r).toByteArray()
    fun encode(n: WatchNotice): ByteArray = json.encodeToString(WatchNotice.serializer(), n).toByteArray()
    fun encode(r: WatchReminders): ByteArray = json.encodeToString(WatchReminders.serializer(), r).toByteArray()
    fun encode(s: WatchScheduled): ByteArray = json.encodeToString(WatchScheduled.serializer(), s).toByteArray()
    fun encode(f: WatchFilter): ByteArray = json.encodeToString(WatchFilter.serializer(), f).toByteArray()
    fun encode(d: WatchDismiss): ByteArray = json.encodeToString(WatchDismiss.serializer(), d).toByteArray()
    fun dismiss(bytes: ByteArray): WatchDismiss? = runCatching { json.decodeFromString(WatchDismiss.serializer(), bytes.decodeToString()) }.getOrNull()

    /** Null for bytes that are not a snapshot (an older or newer app writes the same path). */
    fun snapshot(bytes: ByteArray): WatchSnapshot? = runCatching { json.decodeFromString(WatchSnapshot.serializer(), bytes.decodeToString()) }.getOrNull()
    fun action(bytes: ByteArray): WatchAction? = runCatching { json.decodeFromString(WatchAction.serializer(), bytes.decodeToString()) }.getOrNull()
    fun result(bytes: ByteArray): WatchResult? = runCatching { json.decodeFromString(WatchResult.serializer(), bytes.decodeToString()) }.getOrNull()
    /**
     * The dismissal id of a reminder's notification on the phone and on the watch: the same on both
     * for the same showing ([at]: the moment it shows for). Wear OS remembers dismissed ids for days
     * and takes a new notification with one of them away at once, on the phone and the watch: a
     * snoozed reminder that came back with its old id vanished (Wim, 2026-12-20). So every showing
     * (its time, a snooze's return, a moved appointment) has an id of its own.
     */
    fun dismissalId(reminderId: String, at: Long = 0) = if (at > 0) "planner.reminder.$reminderId@$at" else "planner.reminder.$reminderId"

    fun reminders(bytes: ByteArray): WatchReminders? = runCatching { json.decodeFromString(WatchReminders.serializer(), bytes.decodeToString()) }.getOrNull()
    fun filter(bytes: ByteArray): WatchFilter? = runCatching { json.decodeFromString(WatchFilter.serializer(), bytes.decodeToString()) }.getOrNull()
    fun scheduled(bytes: ByteArray): WatchScheduled? = runCatching { json.decodeFromString(WatchScheduled.serializer(), bytes.decodeToString()) }.getOrNull()

    fun notice(bytes: ByteArray): WatchNotice? = runCatching { json.decodeFromString(WatchNotice.serializer(), bytes.decodeToString()) }.getOrNull()
}

/**
 * Ticking tasks off from the watch (its task screen or a reminder's Voltooien): what the phone does
 * with what it knows ([can]: every task can be ticked off; [choices]: per task the done statuses its
 * database still asks for, empty when it has one). Plain, so it is tested on the JVM.
 */
object WatchComplete {
    sealed interface Step
    /** Tick them off ([status] for the tasks that ask). */
    data class Go(val status: String?) : Step
    /** The watch asks which done status first. */
    data class Choose(val choices: List<String>) : Step
    /** Only Planner on the phone can do it ([WatchResult.ON_PHONE]). */
    data object OnPhone : Step

    fun step(can: Boolean, choices: List<List<String>>, status: String?): Step {
        if (!can) return OnPhone
        val asks = choices.filter { it.isNotEmpty() }.distinct()
        return when {
            asks.isEmpty() -> Go(null)
            // Databases that differ: one list can't answer both.
            asks.size > 1 -> OnPhone
            status != null && status in asks.single() -> Go(status)
            else -> Choose(asks.single())
        }
    }
}
