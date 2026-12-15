package to.wim.planner.ui

/** Where "+" sits: beside the timer bar, above the Taken sheet (plain, so it is unit tested). */
object FabPlacement {
    /**
     * How far "+" moves up (negative pixels) when the Taken sheet's top edge is at [sheetTop] in a
     * screen [height] high with a [peek] high sheet: as far as the sheet rose above its peek, so the
     * sheet never slides under "+". Never down, below its own place.
     */
    fun rise(height: Int, peek: Int, sheetTop: Float): Int = minOf(0, (sheetTop - (height - peek)).toInt())

    /**
     * "+" sits on the timer bar's line, at its right end (Wim, 2026-12-08), wherever the two share the
     * screen's bottom edge: every tab on a phone, Taken and Tijd on a tablet. Kalender on a tablet keeps
     * the bar under the calendar and "+" over the tasks panel beside it.
     */
    fun besideTimerBar(wide: Boolean, onCalendar: Boolean): Boolean = !(wide && onCalendar)

    /**
     * "+"'s distance in dp above [base], the bottom of the area it shares with the timer bar: 16dp,
     * centred on the timer bar's line while that shows beside it, else 16dp above the bar.
     */
    fun bottom(base: Int, timerShown: Boolean, besideBar: Boolean): Int = when {
        !timerShown -> base + MARGIN
        besideBar -> base + BAR_MARGIN + (BAR_HEIGHT - FAB) / 2
        else -> base + BAR_MARGIN * 2 + BAR_HEIGHT + MARGIN
    }

    /**
     * How far (dp) a snackbar keeps above the bottom of the tab's screen: above "+" while it shows
     * ([fabAbove]: "+"'s distance above that bottom), so its action is never under "+"; else 0.
     */
    fun snackbarLift(fabVisible: Boolean, fabAbove: Int): Int = if (fabVisible) fabAbove + FAB + BAR_MARGIN else 0

    /**
     * The same lift on Kalender, where the Taken sheet's scaffold already puts the snackbar on the
     * sheet's top edge, [peek] dp up: only what is left above that, so it is not lifted twice into
     * the middle of the calendar (issue #255).
     */
    fun overSheet(lift: Int, peek: Int): Int = maxOf(0, lift - peek)

    /** "+"'s size and margin, and the timer bar's height and its margin above and below. */
    const val FAB = 56
    const val MARGIN = 16
    const val BAR_HEIGHT = 64
    const val BAR_MARGIN = 8
}
