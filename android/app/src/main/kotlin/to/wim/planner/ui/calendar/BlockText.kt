package to.wim.planner.ui.calendar

import kotlin.math.floor

/**
 * How a block's title fits a narrow column (Wim, 2026-12-14: in the phone's Week view no title could
 * be read). Same width as the narrow rule in windows/src/index.css (@container max-width: 72px).
 */
object BlockText {
    /** Below this width (dp) a block drops its icon to the title's first line. */
    const val NARROW = 72f

    fun narrow(width: Float): Boolean = width < NARROW

    /** The logged-time lane beside each day (dp): thinner in Week, so the seven days keep room for their titles. */
    fun lane(days: Int): Float = if (days >= 7) 5f else 7f

    /** How many title lines fit a block [height] high with [line]-high lines and [padding] above and below: at least one. */
    fun lines(height: Float, line: Float, padding: Float): Int =
        if (line <= 0f) 1 else floor((height - 2 * padding) / line).toInt().coerceAtLeast(1)

    /**
     * What a screen reader says for the icon inside a narrow title: its [label] before the title, or a
     * space for an icon without one. Never empty: Compose refuses an empty alternate text, and that
     * crashed every Week view with such a block (1.58.0, Wim 2026-12-15).
     */
    fun iconAlt(label: String): String = if (label.isBlank()) " " else "$label: "

    /**
     * Whether a title laid out over several lines ending at [lineEnds] (character offsets) was cut
     * inside a word, as "Ru / n" in a narrow week column: then one clipped line reads better
     * (Wim, 2026-12-16). Breaks after a space or a hyphen the title itself has are fine.
     */
    fun cutsWord(text: String, lineEnds: List<Int>): Boolean = lineEnds.dropLast(1).any { end ->
        end in 1 until text.length && !text[end - 1].isWhitespace() && text[end - 1] != '-' && !text[end].isWhitespace()
    }

    /** Over how many of [lines] a title breaking at [lineEnds] is shown: one when a word would be cut on them. */
    fun fitting(text: String, lineEnds: List<Int>, lines: Int): Int =
        if (lines <= 1 || cutsWord(text, lineEnds.take(lines))) 1 else lines
}
