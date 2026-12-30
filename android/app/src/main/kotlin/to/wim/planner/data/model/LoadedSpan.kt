package to.wim.planner.data.model

/**
 * The weeks the app keeps loaded (plain, so it is unit tested). Each load asks for the month(s)
 * around what is shown; what was loaded before stays when it touches the new stretch, up to
 * [MAX_DAYS] in all, so going back to a week seen a moment ago shows it at once instead of
 * loading it again (2026-12-03). Within [PREFETCH_DAYS] of the edge the next stretch is loaded
 * already, so a sideways swipe never lands on days that still have to come.
 */
object LoadedSpan {
    const val MAX_DAYS = 120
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

    /** True when the days [dayFrom, dayTo) are loaded but come within [marginMs] of an edge of what is loaded. */
    fun nearEdge(dayFrom: Long, dayTo: Long, spanFrom: Long, spanTo: Long, marginMs: Long = PREFETCH_DAYS * Dates.DAY): Boolean =
        spanTo > spanFrom && dayFrom >= spanFrom && dayTo <= spanTo && (dayFrom - spanFrom < marginMs || spanTo - dayTo < marginMs)
}
