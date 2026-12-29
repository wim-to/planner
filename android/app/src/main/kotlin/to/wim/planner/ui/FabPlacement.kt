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
     * also while the bar shows beside it (the bar is as high as "+", so their tops and bottoms line up,
     * Wim 2026-12-16), else 16dp above the bar.
     */
    fun bottom(base: Int, timerShown: Boolean, besideBar: Boolean): Int = when {
        !timerShown || besideBar -> base + MARGIN
        else -> above(base)
    }

    /** Just above a timer bar that stands [MARGIN] above [base]. */
    private fun above(base: Int): Int = base + MARGIN + BAR_HEIGHT + MARGIN

    /** The timer bar's distance in dp below its own place's bottom: level with "+" beside it, else the usual small gap. */
    fun barBottom(besideFab: Boolean): Int = if (besideFab) MARGIN else BAR_MARGIN

    /** The room (dp) the timer bar takes over the bottom of the screen under it: its height and its distance. */
    fun barRoom(besideFab: Boolean): Int = BAR_HEIGHT + barBottom(besideFab)

    /**
     * How visible the toolbar and "+" are with the drawer pulled up by [rise] (negative pixels, [rise]) of
     * the [travel] it can go: they fade together over the middle of the way and are gone before it is open.
     */
    fun overSheetAlpha(rise: Int, travel: Int): Float {
        if (rise >= 0) return 1f
        if (travel <= 0) return 0f
        return (1f - (-rise.toFloat() / travel - FADE_FROM) / (FADE_TO - FADE_FROM)).coerceIn(0f, 1f)
    }

    private const val FADE_FROM = 0.2f
    private const val FADE_TO = 0.8f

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

    /**
     * Material's FAB menu keeps 16dp around its button inside its own box; "+" moves back by this
     * much so it stands where a plain FAB stands, on every tab.
     */
    const val MENU_INSET = 16

    /** "+"'s size and margin, and the timer bar's height (as "+") and its usual small margin. */
    const val FAB = 56
    const val MARGIN = 16
    const val BAR_HEIGHT = FAB
    const val BAR_MARGIN = 8
}
