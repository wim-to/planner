package to.wim.planner.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import to.wim.planner.data.model.ReminderKind

class NotifyGroupsTest {
    @Test
    fun eventsAndTasksNeverShareABundle() {
        assertNotEquals(NotifyGroups.of(ReminderKind.EVENT), NotifyGroups.of(ReminderKind.PLANNING))
        assertNotEquals(NotifyGroups.of(ReminderKind.EVENT), NotifyGroups.of(ReminderKind.DEADLINE))
        assertNotEquals(NotifyGroups.of(ReminderKind.EVENT), NotifyGroups.of(ReminderKind.BIRTHDAY))
        assertNotEquals(NotifyGroups.of(ReminderKind.PLANNING), NotifyGroups.of(ReminderKind.LONG_RUNNING))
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
}
