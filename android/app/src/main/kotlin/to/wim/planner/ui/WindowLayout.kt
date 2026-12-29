package to.wim.planner.ui

/** Which layout a window gets (dp, plain so it is unit tested). */
object WindowLayout {
    /**
     * The rail with the tasks beside the calendar: on a tablet, and on a phone on its side, where the bars
     * above and below each other would leave the calendar no height.
     */
    fun wide(width: Float, height: Float): Boolean = width >= TABLET || (height < SHORT && width >= SIDEWAYS)

    /**
     * The running timer as a bar under a wide screen's tabs. On a phone on its side it would take half of
     * the hours: there it is in Tijd, with a dot on its place, as on a phone upright.
     */
    fun timerBar(width: Float, height: Float): Boolean = wide(width, height) && height >= SHORT

    /** The tasks beside the calendar: never more than half of the [room] the two share (beside the rail). */
    fun listWidth(room: Float): Float = minOf(LIST, room / 2)

    private const val TABLET = 840f
    private const val SIDEWAYS = 560f
    private const val SHORT = 480f
    private const val LIST = 360f
}
