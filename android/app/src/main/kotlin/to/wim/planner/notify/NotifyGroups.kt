package to.wim.planner.notify

import to.wim.planner.data.model.ReminderKind

/**
 * Which bundle a reminder goes in (Wim, 2026-12-07, issue #175): Android bundles an app's
 * notifications into one stack, so events and tasks ended up together. The calendar (events and
 * birthdays) and tasks (with the long-running timer) each get a group with a summary of its own,
 * so the shade keeps them apart, each with its own icon.
 *
 * Never more than two groups (2026-12-14): Android 16 and later take apart an app's groups once
 * three or more of them hold only one or two notifications each ("sparse groups") and put them all
 * in one bundle of its own, with the app icon, and it doesn't take the summaries back until those
 * notifications are gone. With four groups (events, birthdays, tasks, timer) one of each was enough.
 */
object NotifyGroups {
    enum class Group(val key: String, val summaryId: Int) {
        EVENTS("planner.events", 0x5ee1),
        TASKS("planner.tasks", 0x5ee3),
    }

    /** Android 16+ force-groups an app's groups from this many sparse ones on (GroupHelper). */
    const val ANDROID_SPARSE_GROUPS = 3

    fun of(kind: ReminderKind): Group = when (kind) {
        ReminderKind.EVENT, ReminderKind.BIRTHDAY -> Group.EVENTS
        ReminderKind.PLANNING, ReminderKind.OVERDUE, ReminderKind.DEADLINE, ReminderKind.LONG_RUNNING, ReminderKind.ROUTINE -> Group.TASKS
    }

    /**
     * The group key a new notification of [group] gets. A bundle keeps its key while its summary
     * shows ([showing]: the groups of the summaries with [Group.summaryId] that show now); a new
     * bundle gets a key of its own ([now]). Android 16 and later remember a summary they took away
     * (by its id and tag) and drop it every time the app posts it again, so the bundle would stay in
     * Android's own one, with the app icon. The summary's tag is this key, so a new bundle is a new
     * summary as far as Android knows.
     */
    fun keyFor(group: Group, showing: List<String?>, now: Long): String =
        showing.firstOrNull { it != null && it.startsWith(group.key + ":") } ?: "${group.key}:$now"

    /**
     * Posts one notification of a bundle: the bundle's summary first, then the notification itself.
     * Android 16 and later move a group whose summary is missing at the moment a child arrives into
     * its own "Planner" bundle, which shows the app icon instead of the kind's (Wim, 2026-12-14).
     * That happens once the last notification of a kind was cleared, since Android then removes the
     * summary too. False when the notification itself could not be shown.
     */
    fun post(summary: () -> Unit, child: () -> Boolean): Boolean {
        summary()
        return child()
    }

    /** A notification that shows now, as far as these rules need it. */
    data class Shown(val id: Int, val tag: String?, val group: String?, val summary: Boolean, val channel: String? = null)

    /**
     * The summaries to take away together with Planner's notification [id] (tag null): its bundle's,
     * when nothing else shows in it. Otherwise the summary stays alone for a moment before Android
     * removes it, an empty "Taken" notification (Wim, 2026-12-14, ticking off routines). A new
     * bundle then gets a new key ([keyFor]), so Android never drops it as one it took away.
     */
    fun summariesLeft(shown: List<Shown>, id: Int): List<Shown> {
        val group = shown.firstOrNull { it.id == id && it.tag == null && !it.summary }?.group ?: return emptyList()
        if (shown.any { it.group == group && !it.summary && !(it.id == id && it.tag == null) }) return emptyList()
        return shown.filter { it.group == group && it.summary }
    }

    /** A reminder Planner showed that nobody took away ([Alarms.shown]): its notification id and the bundle it went in. */
    data class Kept(val id: Int, val bundle: String?)

    /**
     * The bundle of notification [id] when it is out of sight without being taken away: snoozed,
     * by Android's own Snooze or by any app with notification access. Shown again it has to go in that same bundle:
     * Android only updates the hidden copy, so a summary with a new key would show on its own, an
     * empty "Routines" (Wim, 2026-12-24).
     */
    fun hiddenBundle(kept: List<Kept>, shown: List<Shown>, id: Int): String? =
        if (shown.any { it.id == id && it.tag == null }) null else kept.firstOrNull { it.id == id }?.bundle

    /**
     * The bundle whose hidden summary goes together with the hidden notification [id]: nothing else is
     * left in it. Android doesn't do this for hidden ones, so the summary would come back alone.
     */
    fun hiddenSummaryLeft(kept: List<Kept>, shown: List<Shown>, id: Int): String? {
        val bundle = hiddenBundle(kept, shown, id) ?: return null
        val others = kept.any { it.id != id && it.bundle == bundle } || shown.any { it.group == bundle && !it.summary }
        return if (others) null else bundle
    }

    /** The group a bundle's key belongs to ([keyFor]). */
    fun ofBundle(bundle: String): Group? = Group.entries.firstOrNull { bundle.startsWith(it.key + ":") }

    /**
     * The tasks bundle's summary is the Routines one (channel, icon and name) while only routines
     * show in it: the one about to be posted is a routine ([routine]) and so is every other
     * notification in [bundle] ([routinesChannel]); with a task among them it is Taken.
     */
    fun routinesOnly(shown: List<Shown>, bundle: String, routine: Boolean, routinesChannel: String): Boolean =
        routine && shown.filter { it.group == bundle && !it.summary }.all { it.channel == routinesChannel }
}
