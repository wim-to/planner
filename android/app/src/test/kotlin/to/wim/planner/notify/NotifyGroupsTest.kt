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

    @Test
    fun theLastNotificationOfABundleTakesItsSummaryAlong() {
        val b = "planner.tasks:1"
        val summary = NotifyGroups.Shown(NotifyGroups.Group.TASKS.summaryId, b, b, summary = true)
        val routine = NotifyGroups.Shown(11, null, b, summary = false, channel = "routines")
        val task = NotifyGroups.Shown(12, null, b, summary = false, channel = "tasks")
        val event = NotifyGroups.Shown(13, null, "planner.events:1", summary = false, channel = "events")
        // Alone in its bundle: the summary goes with it, no empty "Taken" for a moment.
        assertEquals(listOf(summary), NotifyGroups.summariesLeft(listOf(summary, routine, event), 11))
        // Another one still shows: the summary stays.
        assertEquals(emptyList<NotifyGroups.Shown>(), NotifyGroups.summariesLeft(listOf(summary, routine, task), 11))
        // Not showing (already gone): nothing.
        assertEquals(emptyList<NotifyGroups.Shown>(), NotifyGroups.summariesLeft(listOf(summary, task), 11))
    }

    @Test
    fun aBundleOfOnlyRoutinesHasTheRoutinesSummary() {
        val b = "planner.tasks:1"
        val summary = NotifyGroups.Shown(NotifyGroups.Group.TASKS.summaryId, b, b, summary = true, channel = "tasks")
        val routine = NotifyGroups.Shown(11, null, b, summary = false, channel = "routines")
        val task = NotifyGroups.Shown(12, null, b, summary = false, channel = "tasks")
        assertTrue(NotifyGroups.routinesOnly(listOf(summary), b, routine = true, routinesChannel = "routines"))
        assertTrue(NotifyGroups.routinesOnly(listOf(summary, routine), b, routine = true, routinesChannel = "routines"))
        assertEquals(false, NotifyGroups.routinesOnly(listOf(summary, routine, task), b, routine = true, routinesChannel = "routines"))
        assertEquals(false, NotifyGroups.routinesOnly(listOf(summary, routine), b, routine = false, routinesChannel = "routines"))
    }

    private val hiddenIn = "planner.tasks:1"
    private val kept = listOf(NotifyGroups.Kept(11, hiddenIn), NotifyGroups.Kept(12, "planner.tasks:2"), NotifyGroups.Kept(13, null))

    @Test
    fun aHiddenReminderShownAgainKeepsItsBundle() {
        // Snoozed by Android or another app: a summary with a new key would show alone, an empty "Routines".
        assertEquals(hiddenIn, NotifyGroups.hiddenBundle(kept, emptyList(), 11))
        // Still in sight, new, or shown by a version that didn't keep the bundle: as before.
        assertEquals(null, NotifyGroups.hiddenBundle(kept, listOf(NotifyGroups.Shown(11, null, hiddenIn, summary = false)), 11))
        assertEquals(null, NotifyGroups.hiddenBundle(kept, emptyList(), 99))
        assertEquals(null, NotifyGroups.hiddenBundle(kept, emptyList(), 13))
    }

    @Test
    fun theLastReminderOfABundleTakesItsSummaryAlongAlsoWhenSnoozed() {
        assertEquals(hiddenIn, NotifyGroups.bundleLeft(kept, emptyList(), 11))
        // The reminder is in sight, its summary may be snoozed.
        assertEquals(hiddenIn, NotifyGroups.bundleLeft(kept, listOf(NotifyGroups.Shown(11, null, hiddenIn, summary = false)), 11))
        // Another one of the bundle is snoozed too, or shows: the summary stays.
        assertEquals(null, NotifyGroups.bundleLeft(kept + NotifyGroups.Kept(14, hiddenIn), emptyList(), 11))
        assertEquals(null, NotifyGroups.bundleLeft(kept, listOf(NotifyGroups.Shown(14, null, hiddenIn, summary = false)), 11))
        assertEquals(null, NotifyGroups.bundleLeft(kept, emptyList(), 99))
    }

    @Test
    fun remindersTakenAwayTogetherLeaveNoEmptySummary() {
        val summary = NotifyGroups.Shown(NotifyGroups.Group.TASKS.summaryId, hiddenIn, hiddenIn, summary = true)
        val one = NotifyGroups.Shown(11, null, hiddenIn, summary = false)
        val two = NotifyGroups.Shown(14, null, hiddenIn, summary = false)
        // Android still lists all three while the first one goes.
        val listed = listOf(summary, one, two)
        val leaving = NotifyGroups.Leaving()
        assertEquals(emptyList<NotifyGroups.Shown>(), NotifyGroups.summariesLeft(leaving.without(listed, 0), 11))
        leaving.add(null, 11, 0)
        assertEquals(listOf(summary), NotifyGroups.summariesLeft(leaving.without(listed, 10), 14))
        // Shown again it counts again, and so does one Android didn't take away after all.
        leaving.back(null, 11)
        assertEquals(listed, leaving.without(listed, 20))
        leaving.add(null, 11, 20)
        assertEquals(listed, leaving.without(listed, 20 + NotifyGroups.LEAVING_MS + 1))
    }

    @Test
    fun aBundleKeyTellsItsGroup() {
        for (g in NotifyGroups.Group.entries) assertEquals(g, NotifyGroups.ofBundle(NotifyGroups.keyFor(g, emptyList(), 5)))
        assertEquals(null, NotifyGroups.ofBundle("other:5"))
    }
}
