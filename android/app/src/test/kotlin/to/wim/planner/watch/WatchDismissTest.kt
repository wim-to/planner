package to.wim.planner.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Taking a reminder away on the phone or the watch takes it away on the other too (Wim, 2026-12-18). */
class WatchDismissTest {
    @Test
    fun `the same reminder goes on the other device`() {
        assertTrue(ReminderRules.dismissedBy(listOf("a"), "a", listOf("a")))
        assertFalse(ReminderRules.dismissedBy(listOf("a"), "b", listOf("b")))
    }

    @Test
    fun `a single reminder goes when the other side's combined one with it is taken away`() {
        assertTrue(ReminderRules.dismissedBy(listOf("grp:t:1:w", "a", "b"), "a", listOf("a")))
    }

    @Test
    fun `a combined one goes only when everything it reminds of is gone`() {
        assertTrue(ReminderRules.dismissedBy(listOf("a", "b"), "grp:x", listOf("a", "b")))
        assertFalse(ReminderRules.dismissedBy(listOf("a"), "grp:x", listOf("a", "b")))
        // The phone only knows a notification's parts, not its id.
        assertTrue(ReminderRules.dismissedBy(listOf("a", "b", "grp:y"), null, listOf("a", "b")))
        assertFalse(ReminderRules.dismissedBy(listOf("a"), null, emptyList()))
    }

    @Test
    fun `the message reads back`() {
        val d = WatchDismiss(listOf("a", "grp:t:1:w"))
        assertEquals(d, WatchCodec.dismiss(WatchCodec.encode(d)))
    }
}
