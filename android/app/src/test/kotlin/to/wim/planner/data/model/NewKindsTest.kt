package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewKindsTest {
    @Test
    fun `plus offers event, slot, task and, with time tracking, timer`() {
        assertEquals(listOf(NewKind.EVENT, NewKind.SLOT, NewKind.TASK, NewKind.TIMER), NewKinds.offered(canTime = true))
        assertEquals(listOf(NewKind.EVENT, NewKind.SLOT, NewKind.TASK), NewKinds.offered(canTime = false))
    }

    @Test
    fun `a timer starts now unless a time was picked`() {
        assertTrue(NewKinds.timerStartsNow(null))
        assertFalse(NewKinds.timerStartsNow(0L))
        assertFalse(NewKinds.timerStartsNow(1_700_000_000_000L))
    }

    @Test
    fun `a picked time stands for one hour`() {
        assertEquals(1_000L to 1_000L + Dates.HOUR, NewKinds.pickedRange(1_000L))
    }
}
