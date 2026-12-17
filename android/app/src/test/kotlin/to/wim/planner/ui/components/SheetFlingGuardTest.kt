package to.wim.planner.ui.components

import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetFlingGuardTest {
    @Test
    fun aFlingThatEndsInTheListLeavesTheRestingSheetAlone() = runBlocking {
        var at: Float? = 400f
        val guard = SheetFlingGuard { at }
        guard.down()
        // The list hit its top with speed left: the guard keeps it, the sheet gets none.
        assertEquals(Velocity(0f, 1200f), guard.onPostFling(Velocity.Zero, Velocity(0f, 1200f)))
        // A sideways fling of the chips too.
        guard.down()
        assertEquals(Velocity(900f, 0f), guard.onPostFling(Velocity.Zero, Velocity(900f, 0f)))
        at = 400f
    }

    @Test
    fun aSheetTheFingerDraggedStillSettles() = runBlocking {
        var at: Float? = 400f
        val guard = SheetFlingGuard { at }
        guard.down()
        at = 460f
        assertEquals(Velocity.Zero, guard.onPostFling(Velocity.Zero, Velocity(0f, 800f)))
    }

    @Test
    fun withoutAFingerOrALaidOutSheetNothingIsKept() {
        assertFalse(SheetFlingGuard.keepFling(null, 10f))
        assertFalse(SheetFlingGuard.keepFling(10f, null))
        assertTrue(SheetFlingGuard.keepFling(10f, 10.2f))
        assertFalse(SheetFlingGuard.keepFling(10f, 12f))
    }
}
