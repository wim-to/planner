package to.wim.planner.ui.calendar

/**
 * How a day's logged time shows under its date in the calendar's head (TimeGrid's LoggedCell):
 * the timer icon in front of the length wherever both fit, so the length never reads as a clock
 * time ("4u11" alone looked like 4:11; Wim, 2026-12-16). Below [CLOSED_UP_BELOW] dp the length is
 * closed up ("4u11"); only below [ICON_BELOW] dp, or where icon and length don't fit side by side
 * (German's "2Std.30"), the icon goes.
 */
data class LoggedLook(val icon: Boolean, val closedUp: Boolean) {
    companion object {
        const val CLOSED_UP_BELOW = 64f
        const val ICON_BELOW = 40f

        /** [fullDp] and [closedDp]: how wide the length is as "4 u 11" and as "4u11". */
        fun of(columnDp: Float, fullDp: Float = 0f, closedDp: Float = 0f): LoggedLook {
            val closedUp = columnDp < CLOSED_UP_BELOW || fullDp + ICON > columnDp
            return LoggedLook(icon = columnDp >= ICON_BELOW && (if (closedUp) closedDp + ICON_CLOSED_UP else fullDp + ICON) <= columnDp, closedUp = closedUp)
        }

        /** The icon with the space after it. */
        private const val ICON = 14f
        private const val ICON_CLOSED_UP = 11f
    }
}
