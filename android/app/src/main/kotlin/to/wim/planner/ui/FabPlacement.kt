package to.wim.planner.ui

/** Where "+" sits on a phone, above the Taken sheet (plain, so it is unit tested). */
object FabPlacement {
    /**
     * How far "+" moves up (negative pixels) when the Taken sheet's top edge is at [sheetTop] in a
     * screen [height] high with a [peek] high sheet: as far as the sheet rose above its peek, so the
     * sheet never slides under "+". Never down, below its own place.
     */
    fun rise(height: Int, peek: Int, sheetTop: Float): Int = minOf(0, (sheetTop - (height - peek)).toInt())
}
