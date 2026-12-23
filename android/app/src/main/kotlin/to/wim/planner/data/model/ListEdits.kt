package to.wim.planner.data.model

/**
 * The changes Planner made to a list (the Notion time entries, the Toggl ones) while a load of that
 * list was under way: a timer started, stopped or edited then is not in what the load brings, and
 * would disappear or run on until the next one. [record] keeps what changed between two versions of
 * the list; [apply] lays it over a load that started before.
 */
class ListEdits<T : Any>(
    private val keepMs: Long = KEEP_MS,
    /** An item as a load gave it, with what "after" changed of "before" where it still has the old value ([TimeTracking.overOld]). */
    private val merge: (loaded: T, before: T, after: T) -> T = { loaded, _, _ -> loaded },
    private val key: (T) -> String,
) {
    /** A change of [before] into [after] its service took: its list may answer the old item up to [until]. */
    private class Save<T>(val until: Long, val before: T, val after: T)

    private val saves = LinkedHashMap<String, List<Save<T>>>()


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
    fun saved(now: Long, item: T, before: T? = null, until: Long = now) {
        val id = key(item)
        put(id, Edit(now, item, edits[id]?.added == true, edits[id]?.until ?: 0))
        saves.values.removeAll { list -> list.all { it.until <= now } }
        if (before != null && until > now) saves[id] = saves[id].orEmpty() + Save(until, before, item)
    }

    /** [item] is deleted at its service, whose list may still have it up to [until]. */
    @Synchronized
    fun deleted(now: Long, item: T, until: Long) {
        saves.remove(key(item))
        put(key(item), Edit(now, null, false, until))
    }

    /** Whether [id] was deleted here lately. */
    @Synchronized
    fun isDeleted(id: String): Boolean = edits[id]?.let { it.put == null } == true

    /** Whether [id] was saved here so shortly before [startedAt] that a load since may not show it. */
    @Synchronized
    fun covers(id: String, startedAt: Long): Boolean = saves[id].orEmpty().any { startedAt < it.until }

    /** [loaded] with the changes its service took shortly before the load started at [startedAt], in the order they were made. */
    @Synchronized
    fun overOld(loaded: List<T>, startedAt: Long): List<T> = if (saves.isEmpty()) loaded else loaded.map { item ->
        saves[key(item)].orEmpty().filter { startedAt < it.until }.fold(item) { now, s -> merge(now, s.before, s.after) }
    }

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
        val since = edits.filter { (id, e) -> e.at >= startedAt || (e.put == null && startedAt < e.until) || (e.put != null && now < e.until && id !in ids) }
        val over = overOld(loaded, startedAt)
        if (since.isEmpty()) return over
        return over.mapNotNull { item -> since[key(item)].let { if (it == null) item else it.put } } +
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
    fun clear() {
        edits.clear()
        saves.clear()
    }

    private companion object {
        /** Longer than any load takes. */
        const val KEEP_MS = 10 * 60_000L
    }
}
