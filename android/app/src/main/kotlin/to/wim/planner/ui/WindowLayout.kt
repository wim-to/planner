package to.wim.planner.ui

/** Which layout a window gets (dp, plain so it is unit tested). */
object WindowLayout {
    /**
     * The rail with the tasks beside the calendar: on a tablet, and on a phone on its side, where the bars
     * above and below each other would leave the calendar no height.
     */
    fun wide(width: Float, height: Float): Boolean = width >= TABLET || (height < SHORT && width >= SIDEWAYS)

    /** The tasks beside the calendar: never more than half of what the rail leaves. */
    fun listWidth(width: Float): Float = minOf(LIST, (width - RAIL) / 2)

    private const val TABLET = 840f
    private const val SIDEWAYS = 560f
    private const val SHORT = 480f
    private const val RAIL = 80f
    private const val LIST = 360f
}
