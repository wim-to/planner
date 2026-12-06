package to.wim.planner.ui.components

/**
 * How a connected button group ([ConnectedChoice]) fits its labels on one line, the same for every
 * button so they stay one height: the chosen button's check and Material's 24dp padding when the
 * widest label fits with both, else no check, else small padding as well. Widths in pixels.
 */
object ConnectedFit {
    enum class Padding { FULL, SMALL }

    data class Fit(val check: Boolean, val padding: Padding)

    fun fit(labelWidth: Float, slotWidth: Float, iconWidth: Float, fullPadding: Float, smallPadding: Float): Fit = when {
        labelWidth + iconWidth + fullPadding <= slotWidth -> Fit(check = true, padding = Padding.FULL)
        labelWidth + fullPadding <= slotWidth -> Fit(check = false, padding = Padding.FULL)
        else -> Fit(check = false, padding = Padding.SMALL)
    }
}
