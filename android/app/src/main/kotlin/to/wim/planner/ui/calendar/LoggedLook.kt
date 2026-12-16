package to.wim.planner.ui.calendar

/**
 * How a day's logged time shows under its date in the calendar's head (TimeGrid's LoggedCell):
 * the timer icon in front of the length wherever both fit, so the length never reads as a clock
 * time ("4u11" alone looked like 4:11; Wim, 2026-12-16). Below [CLOSED_UP_BELOW] dp the length is
 * closed up ("4u11"); only below [ICON_BELOW] dp, where icon and length don't fit side by side,
 * the icon goes.
 */
data class LoggedLook(val icon: Boolean, val closedUp: Boolean) {
    companion object {
        const val CLOSED_UP_BELOW = 64f
        const val ICON_BELOW = 40f

        fun of(columnDp: Float) = LoggedLook(icon = columnDp >= ICON_BELOW, closedUp = columnDp < CLOSED_UP_BELOW)
    }
}
