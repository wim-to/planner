package to.wim.planner.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/**
 * Sits between a list in a bottom sheet and the sheet. A fling that ends in the list (it reaches its
 * top, or a sideways fling of the project chips) hands what is left of its speed to the sheet, which
 * then sprang away from where it rests and back: the drawer and its chips jumped a little each time
 * scrolling stopped (Wim, 2026-12-17). The guard keeps that speed when the sheet did not move during
 * the gesture; a sheet the finger did drag (the list pulled down at its top) still settles as before.
 *
 * [offset] is the sheet's place now (null before it is laid out); [down] is called as a finger
 * touches the list.
 */
class SheetFlingGuard(private val offset: () -> Float?) : NestedScrollConnection {
    private var start: Float? = null

    fun down() {
        start = offset()
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = Offset.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val keep = keepFling(start, offset())
        start = null
        return if (keep) available else Velocity.Zero
    }

    companion object {
        /** Whether the sheet stayed where it was when the finger came down, so it needs no settling. */
        fun keepFling(start: Float?, now: Float?): Boolean = start != null && now != null && kotlin.math.abs(now - start) < 0.5f
    }
}
