package to.wim.planner.data.model

/**
 * The menu of a block in the calendar (long-press and let go on the phone, right-click on the PC).
 * It only holds actions found nowhere else; desktop: blockMenu / slotSequence / defaultSlotProject
 * in planning.js.
 */
object BlockMenu {
    enum class Action { CONVERT, CLONE, SPLIT, FIT }

    /** [STATUS]: out of office, focus time, a working location ([StatusEvents]): no menu. */
    enum class Kind { EVENT, MEETING, SLOT, STATUS }

    /**
     * An event without guests can be converted into a time slot or cloned as one (only cloned when
     * it is read-only or repeats), an event with guests only cloned, a time slot split into its
     * tasks or fitted to them (when it is writable and holds tasks). All-day events have no menu.
     */
    fun actions(kind: Kind, allDay: Boolean, recurring: Boolean, writable: Boolean, tasks: Int): List<Action> = when {
        allDay || kind == Kind.STATUS -> emptyList()
        kind == Kind.SLOT -> if (writable && tasks > 0) listOf(Action.SPLIT, Action.FIT) else emptyList()
        kind == Kind.MEETING -> listOf(Action.CLONE)
        writable && !recurring -> listOf(Action.CONVERT, Action.CLONE)
        else -> listOf(Action.CLONE)
    }

    /**
     * A slot's tasks one after another from [start], each for its own length ([minutes] by task id;
     * unknown: an equal share of [slotMinutes], at least 15). Returns (id, start, end) in epoch ms.
     */
    fun sequence(start: Long, ids: List<String>, minutes: Map<String, Int>, slotMinutes: Int): List<Triple<String, Long, Long>> {
        val share = maxOf(15, Math.round(slotMinutes.toDouble() / maxOf(1, ids.size)).toInt())
        var at = start
        return ids.map { id ->
            val s = at
            at += (minutes[id] ?: share) * Dates.MINUTE
            Triple(id, s, at)
        }
    }

    /** The project a slot made from an event gets by default: the one named like the event, else the first. */
    fun defaultProject(projects: List<Project>, title: String): Project? =
        projects.firstOrNull { it.name.trim().equals(title.trim(), ignoreCase = true) } ?: projects.firstOrNull()
}
