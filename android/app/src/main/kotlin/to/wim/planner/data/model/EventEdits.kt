package to.wim.planner.data.model

/**
 * A change made to an event in Planner: [removeKey] (and, for a series, every occurrence of
 * [series] = calendar id to series id, from [seriesFrom] on when set) is gone, [put] is there now.
 */
data class EventEdit(
    val seq: Long,
    val at: Long,
    val removeKey: String? = null,
    val series: Pair<String, String>? = null,
    val seriesFrom: Long? = null,
    val put: CalEvent? = null,
) {
    fun removes(e: CalEvent): Boolean =
        e.key == removeKey || (
            series != null && e.calendarId == series.first && e.recurringEventId == series.second &&
                (seriesFrom == null || (e.originalStart ?: e.start) >= seriesFrom)
            )
}

/**
 * The event changes made in Planner, so that a load that was already under way when one was made
 * doesn't bring the old version back (Wim, 2026-12-05: the widget still showed an event he had just
 * deleted). A load notes [seq] when it starts and, when it is done, applies what came after.
 */
class EventEdits(private val keepMs: Long = KEEP_MS) {
    private val list = ArrayList<EventEdit>()
    private var last = 0L

    /** The number of the latest change; a load starting now passes it to [since]. */
    @get:Synchronized val seq: Long get() = last

    @Synchronized
    fun record(now: Long, removeKey: String? = null, series: Pair<String, String>? = null, seriesFrom: Long? = null, put: CalEvent? = null) {
        last += 1
        list += EventEdit(last, now, removeKey, series, seriesFrom, put)
        list.removeAll { now - it.at > keepMs }
        while (list.size > MAX) list.removeAt(0)
    }

    @Synchronized
    fun since(seq: Long): List<EventEdit> = list.filter { it.seq > seq }

    @Synchronized
    fun clear() {
        list.clear()
    }

    companion object {
        /** Longer than any load takes. */
        const val KEEP_MS = 10 * 60_000L
        private const val MAX = 200

        /** [events] as a load gave them, with the [edits] made meanwhile applied in order. */
        fun apply(events: List<CalEvent>, edits: List<EventEdit>): List<CalEvent> {
            if (edits.isEmpty()) return events
            var out = events
            for (e in edits) {
                out = out.filterNot { e.removes(it) }
                e.put?.let { p -> out = out.filter { it.key != p.key } + p }
            }
            return out
        }
    }
}
