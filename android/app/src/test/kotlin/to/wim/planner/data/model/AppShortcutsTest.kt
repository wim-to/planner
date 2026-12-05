package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.model.AppShortcuts.Kind

class AppShortcutsTest {
    @Test
    fun `four shortcuts with the timer in the middle`() {
        assertEquals(listOf(Kind.NEW_EVENT, Kind.NEW_TASK, Kind.TIMER_START, Kind.TASKS), AppShortcuts.list(running = false, canTime = true))
        assertEquals(listOf(Kind.NEW_EVENT, Kind.NEW_TASK, Kind.TIMER_STOP, Kind.TASKS), AppShortcuts.list(running = true, canTime = true))
    }

    @Test
    fun `no time tracking leaves the timer out, but a running timer can still be stopped`() {
        assertEquals(listOf(Kind.NEW_EVENT, Kind.NEW_TASK, Kind.TASKS), AppShortcuts.list(running = false, canTime = false))
        assertEquals(Kind.TIMER_STOP, AppShortcuts.list(running = true, canTime = false)[2])
    }

    @Test
    fun `start and stop replace each other and open what the app opens`() {
        assertEquals(Kind.TIMER_START.id, Kind.TIMER_STOP.id)
        assertEquals(Kind.entries.size - 1, Kind.entries.map { it.id }.toSet().size)
        assertEquals(NewKind.EVENT, NewKinds.ofTarget(Kind.NEW_EVENT.target.substringAfter(':')))
        assertEquals(NewKind.TASK, NewKinds.ofTarget(Kind.NEW_TASK.target.substringAfter(':')))
        assertEquals(NewKind.TIMER, NewKinds.ofTarget(Kind.TIMER_START.target.substringAfter(':')))
    }
}
