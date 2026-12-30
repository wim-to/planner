package to.wim.planner.data.model

/**
 * The weeks the app keeps loaded (plain, so it is unit tested). Each load asks for the month(s)
 * around what is shown; what was loaded before stays when it touches the new stretch, up to
 * [EVENT_DAYS] of events and [MAX_DAYS] of tracked time in all, so going back to a week seen a
 * moment ago shows it at once instead of loading it again (2026-12-03). The events of the
 * [AHEAD_DAYS] before and after what is shown are loaded in the background ([around]), so scrolling
 * lands on days that are there already (2026-12-30).
 */
object LoadedSpan {
    const val MAX_DAYS = 120
    const val EVENT_DAYS = 400

    /** How far around what is shown events are loaded ahead, and how little of that is left when it is filled up again. */
    const val AHEAD_DAYS = 92L
    const val REFILL_DAYS = 46L

    const val PREFETCH_DAYS = 7L

    /**
     * The stretch that is loaded after loading [from, to) on top of [oldFrom, oldTo) (0, 0 = none):
     * both together when they overlap or touch, else only the new one; never more than [maxMs],
     * cut on the side away from the new stretch.
     */
    fun span(oldFrom: Long, oldTo: Long, from: Long, to: Long, maxMs: Long = MAX_DAYS * Dates.DAY): Pair<Long, Long> {
        if (oldTo <= oldFrom || oldTo < from || oldFrom > to) return from to to
        val start = minOf(oldFrom, from)
        val end = maxOf(oldTo, to)
        if (end - start <= maxMs) return start to end
        // The new stretch always stays whole; the old one gives way.
        return if (oldFrom < from) minOf(from, maxOf(start, to - maxMs)) to to else from to maxOf(to, minOf(end, from + maxMs))
    }

    /**
     * The stretch tracked time is loaded for with events of [from, to): that one and [nowFrom, nowTo) (this
     * week) as well, which Tijd, the widgets and the watch count whatever the calendar shows. Too far apart
     * for one load ([maxMs]): only this week.
     */
    fun withNow(from: Long, to: Long, nowFrom: Long, nowTo: Long, maxMs: Long = MAX_DAYS * Dates.DAY): Pair<Long, Long> {
        val start = minOf(from, nowFrom)
        val end = maxOf(to, nowTo)
        return if (end - start <= maxOf(maxMs, to - from)) start to end else nowFrom to nowTo
    }

    /**
     * [loaded] (what [from, to) gave now) plus what [old] had outside it and still inside [span]:
     * an old item that overlaps [from, to) or that was loaded again ([key]) gives way to the new
     * load; [keep] leaves out old items that must come from the new load only (a running timer);
     * [always] keeps an item that started outside [from, to), however far away: this load wasn't
     * asked for it (a running Toggl timer).
     */
    fun <T> merge(
        old: List<T>,
        loaded: List<T>,
        from: Long,
        to: Long,
        span: Pair<Long, Long>,
        start: (T) -> Long,
        end: (T) -> Long,
        key: (T) -> String,
        keep: (T) -> Boolean = { true },
        always: (T) -> Boolean = { false },
    ): List<T> {
        val keys = loaded.mapTo(HashSet(), key)
        val kept = old.filter { o ->
            val s = start(o)
            val e = maxOf(end(o), s + 1)
            if (always(o)) return@filter key(o) !in keys && (s < from || s >= to)
            keep(o) && key(o) !in keys && (e <= from || s >= to) && e > span.first && s < span.second
        }
        return kept + loaded
    }

    /**
     * What a source that could not be loaded keeps for [from, to): every item it had before that
     * overlaps that stretch, whatever stretch was loaded then. Stale beats empty: an offline
     * refresh in the background must never wipe the widgets (Wim, 2026-12-03).
     */
    fun <T> keptOnError(old: List<T>, from: Long, to: Long, start: (T) -> Long, end: (T) -> Long, key: (T) -> String): List<T> {
        val seen = HashSet<String>()
        return old.filter { o ->
            val s = start(o)
            maxOf(end(o), s + 1) > from && s < to && seen.add(key(o))
        }
    }

    /** The part of [from, to) that is still missing next to what is loaded, on one side at a time; null when all of it is there. */
    fun missing(loadedFrom: Long, loadedTo: Long, from: Long, to: Long): Pair<Long, Long>? = when {
        from < loadedFrom -> from to loadedFrom
        to > loadedTo -> loadedTo to to
        else -> null
    }

    /**
     * What to ask for so [from, to) is there next to what is loaded: only the side that is missing, with
     * the days in between when it lies a little further; the whole of it when it is far away or sticks out
     * on both sides. Null when all of it is loaded.
     */
    fun toLoad(loadedFrom: Long, loadedTo: Long, from: Long, to: Long, gapMs: Long = AHEAD_DAYS * Dates.DAY): Pair<Long, Long>? = when {
        loadedTo <= loadedFrom || from > loadedTo + gapMs || to < loadedFrom - gapMs -> from to to
        from < loadedFrom && to > loadedTo -> from to to
        else -> missing(loadedFrom, loadedTo, from, to)
    }

    /** The stretches to load ahead around the shown [from, to), the later one first; empty while [REFILL_DAYS] are left on both sides. */
    fun around(loadedFrom: Long, loadedTo: Long, from: Long, to: Long): List<Pair<Long, Long>> {
        if (from < loadedFrom || to > loadedTo) return emptyList()
        val ahead = AHEAD_DAYS * Dates.DAY
        val refill = REFILL_DAYS * Dates.DAY
        return listOfNotNull(
            (loadedTo to to + ahead).takeIf { loadedTo - to < refill },
            (from - ahead to loadedFrom).takeIf { from - loadedFrom < refill },
        )
    }

    /** True when the days [dayFrom, dayTo) are loaded but come within [marginMs] of an edge of what is loaded. */
    fun nearEdge(dayFrom: Long, dayTo: Long, spanFrom: Long, spanTo: Long, marginMs: Long = PREFETCH_DAYS * Dates.DAY): Boolean =
        spanTo > spanFrom && dayFrom >= spanFrom && dayTo <= spanTo && (dayFrom - spanFrom < marginMs || spanTo - dayTo < marginMs)
}
