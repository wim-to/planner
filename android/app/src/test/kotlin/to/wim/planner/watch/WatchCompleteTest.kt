package to.wim.planner.watch

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Voltooien from the watch (Wim, 2026-12-19): confirmed on the watch, also when the database still
 * has to get its done status, and the watch's own notification instead of the phone's copy.
 */
class WatchCompleteTest {
    private val statuses = listOf("Gereed", "Gearchiveerd")

    @Test
    fun `a task whose database has its done status is ticked off at once`() {
        assertEquals(WatchComplete.Go(null), WatchComplete.step(true, listOf(emptyList()), null))
    }

    @Test
    fun `without a done status the watch asks which one`() {
        assertEquals(WatchComplete.Choose(statuses), WatchComplete.step(true, listOf(statuses), null))
    }

    @Test
    fun `the status picked on the watch ticks it off`() {
        assertEquals(WatchComplete.Go("Gereed"), WatchComplete.step(true, listOf(statuses), "Gereed"))
    }

    @Test
    fun `a status that is no longer offered asks again`() {
        assertEquals(WatchComplete.Choose(statuses), WatchComplete.step(true, listOf(statuses), "Klaar"))
    }

    @Test
    fun `several tasks of one database ask once`() {
        assertEquals(WatchComplete.Choose(statuses), WatchComplete.step(true, listOf(statuses, emptyList(), statuses), null))
        assertEquals(WatchComplete.Go("Gereed"), WatchComplete.step(true, listOf(statuses, emptyList(), statuses), "Gereed"))
    }

    @Test
    fun `databases that ask different things or a task that can't be ticked off stay on the phone`() {
        assertEquals(WatchComplete.OnPhone, WatchComplete.step(true, listOf(statuses, listOf("Done", "Closed")), null))
        assertEquals(WatchComplete.OnPhone, WatchComplete.step(false, listOf(emptyList()), null))
    }

    @Test
    fun `the watch that says it shows reminders gets them`() {
        assertEquals(listOf("w1"), ReminderRules.noticeNodes(listOf("w1"), listOf("w1", "w2"), listOf("w2")))
    }

    @Test
    fun `without that a connected watch that shows its own reminders gets them`() {
        assertEquals(listOf("w2"), ReminderRules.noticeNodes(emptyList(), listOf("w1", "w2"), listOf("w2", "w3")))
    }

    @Test
    fun `a connected watch without reminders of its own gets none, so the phone's copy comes`() {
        assertEquals(emptyList<String>(), ReminderRules.noticeNodes(emptyList(), listOf("w1"), emptyList()))
    }
}
