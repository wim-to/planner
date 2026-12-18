package to.wim.planner.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.QuickAction
import to.wim.planner.data.model.QuickActions
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.ReminderKind
import to.wim.planner.data.model.WatchData

/** The watch's copy of a reminder gets the phone's buttons that work there (Wim, 2026-12-18). */
class WatchNoticeButtonsTest {
    private val at = 1_000_000_000_000L

    private fun r(kind: ReminderKind, target: String) = Reminder("id", at, kind, "Titel", at, false, target)

    @Test
    fun `an event keeps Timer starten and Snooze, Deelnemen and Route stay on the phone`() {
        val phone = QuickActions.of(ReminderKind.EVENT, hasJoin = true, canStart = true, hasLocation = true).map { it.name }
        val n = WatchData.notice(r(ReminderKind.EVENT, "event:k"), "10:00", buttons = phone, stored = "{}")
        assertEquals(listOf(WatchNotice.START), n.actions)
        val plain = WatchData.notice(r(ReminderKind.EVENT, "event:k"), "10:00", buttons = QuickActions.of(ReminderKind.EVENT).map { it.name }, stored = "{}")
        assertEquals(listOf(WatchNotice.SNOOZE), plain.actions)
    }

    @Test
    fun `a task keeps Timer starten, Voltooien and Morgen, without Inplannen`() {
        val phone = QuickActions.of(ReminderKind.DEADLINE, canComplete = true).map { it.name }
        val n = WatchData.notice(r(ReminderKind.DEADLINE, "task:t"), "", buttons = phone, stored = "{}")
        assertEquals(listOf(WatchNotice.COMPLETE, WatchNotice.TOMORROW), n.actions)
        assertEquals("{}", n.reminder)
    }

    @Test
    fun `a routine and a long-running timer keep all their buttons`() {
        assertEquals(listOf(WatchNotice.DONE, WatchNotice.SNOOZE, WatchNotice.SKIP), WatchNotice.onWatch(QuickActions.of(ReminderKind.ROUTINE).map { it.name }))
        assertEquals(listOf(WatchNotice.ADD, WatchNotice.SNOOZE), WatchNotice.onWatch(QuickActions.of(ReminderKind.ROUTINE, count = true).map { it.name }))
        assertEquals(listOf(WatchNotice.STOP), WatchNotice.onWatch(QuickActions.of(ReminderKind.LONG_RUNNING).map { it.name }))
    }

    @Test
    fun `every watch button is a phone button of the same name`() {
        WatchNotice.BUTTONS.forEach { QuickAction.valueOf(it) }
        assertTrue(WatchNotice.snoozesShort(WatchNotice.BIRTHDAY))
        assertTrue(!WatchNotice.snoozesShort(WatchNotice.TASK))
    }

    @Test
    fun `without buttons the phone's reminder is not sent along`() {
        val n = WatchData.notice(r(ReminderKind.EVENT, "event:k"), "", buttons = listOf(QuickAction.JOIN.name), stored = "{}")
        assertEquals(emptyList<String>(), n.actions)
        assertNull(n.reminder)
    }

    @Test
    fun `an older watch reads a notice with buttons, a newer one reads an older notice`() {
        val n = WatchData.notice(r(ReminderKind.ROUTINE, "routine:k"), "", buttons = listOf("DONE"), stored = "{\"x\":1}")
        assertEquals(n, WatchCodec.notice(WatchCodec.encode(n)))
        val old = """{"id":"a","kind":"event","title":"T","text":"","whenMs":1,"target":"event:k"}"""
        assertEquals(emptyList<String>(), WatchCodec.notice(old.toByteArray())!!.actions)
        val action = WatchAction("1", WatchAction.QUICK, target = "{}", button = WatchNotice.SKIP)
        assertEquals(action, WatchCodec.action(WatchCodec.encode(action)))
    }
}
