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

    /**
     * Whether every option of a full-width row can show its label, each button as wide as its label
     * plus [padding] and [gap] between them (the calendar's view row on a phone). When not, only the
     * chosen option shows its label and the others an icon.
     */
    fun labelsFit(labelWidths: List<Float>, width: Float, padding: Float, gap: Float): Boolean =
        labelWidths.sum() + labelWidths.size * padding + (labelWidths.size - 1).coerceAtLeast(0) * gap <= width
}
