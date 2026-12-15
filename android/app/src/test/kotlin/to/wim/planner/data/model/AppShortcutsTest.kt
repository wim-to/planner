package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.AppShortcuts.Kind

class AppShortcutsTest {
    @Test
    fun `four shortcuts in the Windows tray's order`() {
        assertEquals(listOf(Kind.TODAY, Kind.TIMER_START, Kind.NEW_EVENT, Kind.NEW_TASK), AppShortcuts.list(running = false, canTime = true))
        assertEquals(listOf(Kind.TODAY, Kind.TIMER_STOP, Kind.NEW_EVENT, Kind.NEW_TASK), AppShortcuts.list(running = true, canTime = true))
        // Vandaag (was Taken) opens the place.
        assertEquals(NavTarget(Place.TODAY), Navigation.target(Kind.TODAY.target))
    }

    @Test
    fun `never more than the launcher shows`() {
        for (running in listOf(false, true)) for (canTime in listOf(false, true)) {
            assertTrue(AppShortcuts.list(running, canTime).size <= AppShortcuts.MAX)
        }
    }

    @Test
    fun `no time tracking leaves the timer out, but a running timer can still be stopped`() {
        assertEquals(listOf(Kind.TODAY, Kind.NEW_EVENT, Kind.NEW_TASK), AppShortcuts.list(running = false, canTime = false))
        assertEquals(Kind.TIMER_STOP, AppShortcuts.list(running = true, canTime = false)[1])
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
