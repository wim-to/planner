package to.wim.planner.data.model

/** A change made to a task in Planner: [put] is how it is now, or null when it is gone (deleted, or ticked off and out of the lists). */
data class TaskEdit(
    val id: String,
    val at: Long,
    val put: Task? = null,
    /** The task was made here: a load that can't know it yet gets it added. */
    val made: Boolean = false,
)

/**
 * The task changes made in Planner, laid over what a load brings (Wim, 2026-12-06: a task he had
 * just deleted came back with the next sync, until the sync after). A load that started before a
 * change doesn't know it, and a load that starts just after can still get the old answer: Notion's
 * database query catches up a little later. So a change counts for every load that started before
 * it and, for [lagMs] after it, for every load. The same rules as Windows' `lib/taskEdits.js`,
 * plus the task made here, which a load that can't know it yet would otherwise take away again.
 */
class TaskEdits(private val lagMs: Long = LAG_MS, private val keepMs: Long = KEEP_MS) {
    private val list = ArrayList<TaskEdit>()

    @Synchronized
    fun record(now: Long, id: String, put: Task? = null, made: Boolean = false) {
        list += TaskEdit(id, now, put, made)
        list.removeAll { now - it.at > keepMs }
        while (list.size > MAX) list.removeAt(0)
    }

    /** [tasks] as a load that started at [startedAt] gave them at [now], with the changes it can't know about. */
    @Synchronized
    fun apply(tasks: List<Task>, startedAt: Long, now: Long): List<Task> =
        apply(tasks, list.filter { it.at >= startedAt || now - it.at < lagMs })

    /** A task made offline got its real id: the changes under the temporary [ids] are of no task any more. */
    @Synchronized
    fun forget(ids: Collection<String>) {
        list.removeAll { it.id in ids }
    }

    /** The changes of tasks that no longer exist anywhere, told by their id. */
    @Synchronized
    fun forgetIf(gone: (String) -> Boolean) {
        list.removeAll { gone(it.id) }
    }

    @Synchronized
    fun clear() {
        list.clear()
    }

    companion object {
        /** Longer than Notion's query takes to catch up. */
        const val LAG_MS = 2 * 60_000L

        /** Longer than any load takes. */
        const val KEEP_MS = 10 * 60_000L
        private const val MAX = 200

        /**
         * [tasks] with the latest of [edits] per task (an undo after a delete puts it back): a task
         * that is gone leaves, a changed one is shown as changed. A changed task the load doesn't have
         * isn't added (its service decides what exists), except one that was made here among these
         * [edits]: the load started before it was made, or its service doesn't list it yet. A load
         * that does have a task made here counts: it can hold what another device changed since.
         */
        private fun Task.sameDates(o: Task) = planWhere == o.planWhere && planField == o.planField && dueWhere == o.dueWhere && dueField == o.dueField && planProp == o.planProp && deadlineProp == o.deadlineProp

        fun apply(tasks: List<Task>, edits: List<TaskEdit>): List<Task> {
            if (edits.isEmpty()) return tasks
            val last = edits.associateBy { it.id }
            val out = tasks.mapNotNull { t ->
                val edit = last[t.id]
                // A task made here that the load does have: the load knows it, and what changed since.
                // Its source keeps the dates somewhere else since that change: the load has them right.
                if (edit == null || edit.made || edit.put?.sameDates(t) == false) t else edit.put
            }
            val made = edits.filter { it.made }.mapTo(LinkedHashSet()) { it.id }
            if (made.isEmpty()) return out
            val have = tasks.mapTo(HashSet()) { it.id }
            return out + made.filter { it !in have }.mapNotNull { last.getValue(it).put }
        }
    }
}
