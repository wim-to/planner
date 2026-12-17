package to.wim.planner.data.model

/**
 * The menu of a block in the calendar (long-press and let go on the phone, right-click on the PC).
 * It holds a time slot's Opsplitsen and Lengte aanpassen; Omzetten naar projecttijd and Kopiëren
 * als projecttijd are gone on every platform (Wim, 2026-12-17). Desktop: blockMenu / slotSequence
 * in planning.js.
 */
object BlockMenu {
    enum class Action { SPLIT, FIT }

    /** [STATUS]: out of office, focus time, a working location ([StatusEvents]): no menu. */
    enum class Kind { EVENT, MEETING, SLOT, STATUS }

    /** A time slot split into its tasks or fitted to them, when it is writable and holds tasks. All-day: no menu. */
    fun actions(kind: Kind, allDay: Boolean, writable: Boolean, tasks: Int): List<Action> =
        if (!allDay && kind == Kind.SLOT && writable && tasks > 0) listOf(Action.SPLIT, Action.FIT) else emptyList()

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
}
