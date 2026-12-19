package to.wim.planner.ui.drag

/**
 * Scrolling on while a dragged item is held near the top or bottom of a list or the hours
 * (Dag, 3 dagen, Week, Planning), so a time or day off screen can be reached. Plain numbers in
 * window pixels, no Android types, so it runs on the JVM. Windows: lib/edgeScroll.js.
 */
object EdgeScroll {
    /**
     * How far (pixels, negative up) to scroll this frame with the finger at [y] in a visible part
     * from [top] to [bottom]: within [edge] of an end it scrolls that way, faster the closer the
     * finger is to the end, up to [max]. Outside the part (over the all-day row, the folded list,
     * the top bar) and in a part too short for two edges it stays put.
     */
    fun step(y: Float, top: Float, bottom: Float, edge: Float, max: Float): Float {
        if (edge <= 0f || bottom - top <= edge * 2 || y < top || y > bottom) return 0f
        val up = top + edge - y
        if (up > 0f) return -max * speed(up / edge)
        val down = y - (bottom - edge)
        if (down > 0f) return max * speed(down / edge)
        return 0f
    }

    /**
     * Where the visible part ends for a finger at [y]: the first of the points below it, [stride]
     * apart up to [reach] further (the edge; only there it matters) and no further than [bottom],
     * that something else covers (the folded list over the calendar on a phone), else [bottom]. Null when the finger itself is over what covers it: that takes the
     * drop, nothing scrolls.
     */
    fun coveredBottom(y: Float, bottom: Float, stride: Float, reach: Float, covered: (Float) -> Boolean): Float? {
        if (covered(y)) return null
        if (stride <= 0f) return bottom
        val end = minOf(bottom, y + reach)
        var at = y + stride
        while (at <= end) {
            if (covered(at)) return at
            at += stride
        }
        return bottom
    }

    /** How long a finger stays in an edge before it scrolls: passing through on the way to the all-day row or the list doesn't. */
    const val DWELL_NANOS = 250_000_000L

    /** Whether a finger that came into an edge at [since] (frame time, nanoseconds; negative: not in one) has stayed there long enough at [now]. */
    fun dwelt(since: Long, now: Long): Boolean = since >= 0L && now - since >= DWELL_NANOS

    // A quarter of full speed as the finger enters the edge, full speed at the very end.
    private fun speed(depth: Float): Float = 0.25f + 0.75f * depth.coerceIn(0f, 1f)
}
