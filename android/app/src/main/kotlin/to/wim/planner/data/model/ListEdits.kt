package to.wim.planner.data.model

/**
 * The changes Planner made to a list (the Notion time entries, the Toggl ones) while a load of that
 * list was under way: a timer started, stopped or edited then is not in what the load brings, and
 * would disappear or run on until the next one. [record] keeps what changed between two versions of
 * the list; [apply] lays it over a load that started before.
 */
class ListEdits<T : Any>(private val keepMs: Long = KEEP_MS, private val key: (T) -> String) {
    /**
     * [put] is how it is now, null when it is gone; [added]: it wasn't in the list before the change;
     * [until]: up to then a load that misses it gets it, whenever that load started ([sent]).
     */
    private class Edit<T>(val at: Long, val put: T?, val added: Boolean, val until: Long = 0)

    private val edits = LinkedHashMap<String, Edit<T>>()

    /** The list went from [before] to [after] here at [now]. */
    @Synchronized
    fun record(now: Long, before: List<T>, after: List<T>) {
        val old = before.associateBy(key)
        val new = after.associateBy(key)
        for ((id, item) in new) if (old[id] != item) put(id, Edit(now, item, id !in old || edits[id]?.added == true, edits[id]?.until ?: 0))
        for (id in old.keys - new.keys) put(id, Edit(now, null, false))
        edits.values.removeAll { now - it.at > keepMs }
    }

    /** A change shown before its service had it is saved now: a load that started in between doesn't know it either. */
    @Synchronized
    fun saved(now: Long, item: T) = put(key(item), Edit(now, item, edits[key(item)]?.added == true, edits[key(item)]?.until ?: 0))

    private fun put(id: String, edit: Edit<T>) {
        edits.remove(id)
        edits[id] = edit
    }

    /** The items changed since [startedAt], as they are now. */
    @Synchronized
    fun since(startedAt: Long): List<T> = edits.values.filter { it.at >= startedAt }.mapNotNull { it.put }

    /**
     * [loaded] by a load that started at [startedAt], with what changed here since. A changed item the
     * load doesn't have is only added when it was made here: else its service decides what exists.
     */
    @Synchronized
    fun apply(loaded: List<T>, startedAt: Long, now: Long): List<T> {
        val ids = loaded.mapTo(HashSet(), key)
        val since = edits.filter { (id, e) -> e.at >= startedAt || now < e.until && id !in ids }
        if (since.isEmpty()) return loaded
        return loaded.mapNotNull { item -> since[key(item)].let { if (it == null) item else it.put } } +
            since.filter { (id, e) -> e.added && id !in ids }.mapNotNull { it.value.put }
    }

    /**
     * The item made offline as [from] is at its service now, as [item]: a load that started before
     * that doesn't know it, and until [until] the service's own list may miss it too.
     */
    @Synchronized
    fun sent(now: Long, from: String, item: T, until: Long) {
        edits.remove(from)
        put(key(item), Edit(now, item, true, until))
    }

    @Synchronized
    fun clear() = edits.clear()

    private companion object {
        /** Longer than any load takes. */
        const val KEEP_MS = 10 * 60_000L
    }
}
