package to.wim.planner.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.ReminderKind

class NotifyGroupsTest {
    @Test
    fun eventsAndTasksNeverShareABundle() {
        assertNotEquals(NotifyGroups.of(ReminderKind.EVENT), NotifyGroups.of(ReminderKind.PLANNING))
        assertNotEquals(NotifyGroups.of(ReminderKind.EVENT), NotifyGroups.of(ReminderKind.DEADLINE))
        assertNotEquals(NotifyGroups.of(ReminderKind.BIRTHDAY), NotifyGroups.of(ReminderKind.LONG_RUNNING))
    }

    @Test
    fun fewerGroupsThanAndroidTakesApart() {
        // One notification of every kind must never make Android bundle them itself (app icon).
        val used = ReminderKind.entries.map { NotifyGroups.of(it) }.toSet()
        assertTrue(used.size < NotifyGroups.ANDROID_SPARSE_GROUPS)
    }

    @Test
    fun birthdaysGoWithEventsAndTheTimerWithTasks() {
        assertEquals(NotifyGroups.Group.EVENTS, NotifyGroups.of(ReminderKind.BIRTHDAY))
        assertEquals(NotifyGroups.Group.TASKS, NotifyGroups.of(ReminderKind.LONG_RUNNING))
    }

    @Test
    fun planningAndDeadlineAreBothTasks() {
        assertEquals(NotifyGroups.Group.TASKS, NotifyGroups.of(ReminderKind.PLANNING))
        assertEquals(NotifyGroups.Group.TASKS, NotifyGroups.of(ReminderKind.DEADLINE))
    }

    @Test
    fun keysAndSummaryIdsAreUnique() {
        val groups = NotifyGroups.Group.entries
        assertEquals(groups.size, groups.map { it.key }.toSet().size)
        assertEquals(groups.size, groups.map { it.summaryId }.toSet().size)
        // A summary never takes the running timer's notification id.
        groups.forEach { assertNotEquals(Notifications.TIMER_ID, it.summaryId) }
    }

    @Test
    fun theSummaryComesBeforeTheNotification() {
        // Android 16+ takes a child that arrives without its summary into its own bundle, with the app icon.
        val order = mutableListOf<String>()
        val shown = NotifyGroups.post({ order += "summary" }) { order += "child"; true }
        assertEquals(listOf("summary", "child"), order)
        assertEquals(true, shown)
    }

    @Test
    fun saysWhenTheNotificationItselfFailed() {
        assertEquals(false, NotifyGroups.post({}) { false })
    }

    @Test
    fun aBundleKeepsItsKeyWhileItsSummaryShows() {
        val tasks = NotifyGroups.Group.TASKS
        assertEquals("planner.tasks:100", NotifyGroups.keyFor(tasks, listOf("planner.events:5", "planner.tasks:100"), 999))
    }

    @Test
    fun aNewBundleGetsANewKey() {
        // Android drops a summary it took away when the app posts it again; a new tag is a new summary.
        val tasks = NotifyGroups.Group.TASKS
        assertEquals("planner.tasks:999", NotifyGroups.keyFor(tasks, emptyList(), 999))
        assertEquals("planner.tasks:999", NotifyGroups.keyFor(tasks, listOf(null, "planner.events:5"), 999))
        // A summary from before this change (no time in its key) starts a new bundle too.
        assertEquals("planner.tasks:999", NotifyGroups.keyFor(tasks, listOf("planner.tasks"), 999))
    }
}
