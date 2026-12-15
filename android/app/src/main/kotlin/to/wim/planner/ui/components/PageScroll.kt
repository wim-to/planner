package to.wim.planner.ui.components

/**
 * Where the pages behind the open one were scrolled to, for a dialog with pages ([FullScreenDialog]'s
 * pageKey, Settings): going forward opens a page at its top and remembers where the page left was;
 * going back to a page in the stack returns to that spot (Wim, 2026-12-14). Plain Kotlin, kept as
 * strings so it survives rotation and process death.
 */
object PageScroll {
    /** A page behind the open one: its key, scroll position and the large top bar's two offsets. */
    data class Spot(val key: String, val pos: Int, val barHeight: Float = 0f, val barContent: Float = 0f)

    /** The way back after moving from the page [from] (left at [left]) to [to], and where [to] opens. */
    fun move(stack: List<Spot>, left: Spot, to: String): Pair<List<Spot>, Spot> {
        val i = stack.indexOfFirst { it.key == to }
        if (i >= 0) return stack.take(i) to stack[i]
        return (stack.filter { it.key != left.key } + left) to Spot(to, 0)
    }

    fun encode(s: Spot): String = listOf(s.pos, s.barHeight, s.barContent, s.key).joinToString("\t")

    fun decode(text: String): Spot? {
        val parts = text.split("\t", limit = 4)
        if (parts.size < 4) return null
        return Spot(parts[3], parts[0].toIntOrNull() ?: return null, parts[1].toFloatOrNull() ?: 0f, parts[2].toFloatOrNull() ?: 0f)
    }
}
