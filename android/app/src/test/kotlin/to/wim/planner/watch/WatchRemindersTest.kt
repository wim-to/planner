package to.wim.planner.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.Reminder
import to.wim.planner.data.model.ReminderKind
import to.wim.planner.data.model.WatchData

/** The watch's own alarms for the phone's reminders, without showing any of them twice (Wim, 2026-12-12). */
class WatchRemindersTest {
    private val min = 60_000L
    private val now = 1_000_000_000_000L

    private fun r(id: String, at: Long, kind: ReminderKind = ReminderKind.EVENT) =
        Reminder(id, at, kind, "Titel $id", at + 10 * min, false, "event:c|$id")

    @Test
    fun `the watch gets the reminders still ahead, soonest first, each with its own text`() {
        val list = listOf(r("b", now + 30 * min), r("past", now - min), r("a", now + 5 * min), r("a", now + 5 * min))
        val out = WatchData.reminders(list, { "tekst ${it.id}" }, now)
        assertEquals(listOf("a", "b"), out.list.map { it.notice.id })
        assertEquals(now + 5 * min, out.list[0].at)
        assertEquals("tekst a", out.list[0].notice.text)
        assertEquals(WatchNotice.EVENT, out.list[0].notice.kind)
        assertEquals(now, out.at)
    }

    @Test
    fun `the list is capped and only sent again when the reminders changed`() {
        val many = (1..100).map { r("r$it", now + it * min) }
        val out = WatchData.reminders(many, { "" }, now)
        assertEquals(ReminderRules.MAX, out.list.size)
        assertEquals("r1", out.list.first().notice.id)
        val later = WatchData.reminders(many, { "" }, now).copy(at = now + min)
        assertTrue(WatchData.same(out, later))
        assertFalse(WatchData.same(null, later))
        assertFalse(WatchData.same(out, WatchData.reminders(many.drop(1), { "" }, now)))
    }

    @Test
    fun `the watch sets alarms only for what is still ahead`() {
        val n = WatchNotice("x", WatchNotice.EVENT, "T", "", now, target = "event:c|x")
        val list = listOf(WatchReminder(now + 2 * min, n.copy(id = "late")), WatchReminder(now - min, n.copy(id = "gone")), WatchReminder(now + min, n))
        assertEquals(listOf("x", "late"), ReminderRules.due(list, now).map { it.notice.id })
    }

    @Test
    fun `the watch's own alarm shows a reminder the phone did not bring`() {
        val at = now
        assertTrue(ReminderRules.showOwn(at, now, shownAt = null))
        // Shown a day earlier for the same id (a moved event): shows again.
        assertTrue(ReminderRules.showOwn(at, now, shownAt = now - 24 * 60 * min))
        // A few minutes late (no exact alarms) still shows.
        assertTrue(ReminderRules.showOwn(at, now + 5 * min, shownAt = null))
    }

    @Test
    fun `the watch's own alarm stays quiet when the phone's copy already came`() {
        assertFalse(ReminderRules.showOwn(now, now + 2_000, shownAt = now))
        // The phone was a little early, the watch's alarm was late.
        assertFalse(ReminderRules.showOwn(now, now + 8 * min, shownAt = now - 30_000))
        // Long past (the watch was off): left out.
        assertFalse(ReminderRules.showOwn(now, now + 2 * 60 * min, shownAt = null))
    }

    @Test
    fun `the phone's copy stays quiet right after the watch showed it, but a snooze shows again`() {
        assertTrue(ReminderRules.showFromPhone(now, shownAt = null))
        assertFalse(ReminderRules.showFromPhone(now + 3_000, shownAt = now))
        assertTrue(ReminderRules.showFromPhone(now + 15 * min, shownAt = now))
    }

    @Test
    fun `reminders and the watch's list survive the trip over the Data Layer`() {
        val out = WatchData.reminders(listOf(r("a", now + min, ReminderKind.BIRTHDAY)), { "Morgen" }, now)
        assertEquals(out, WatchCodec.reminders(WatchCodec.encode(out)))
        val scheduled = WatchScheduled(listOf("a", "b"))
        assertEquals(scheduled, WatchCodec.scheduled(WatchCodec.encode(scheduled)))
        assertNull(WatchCodec.reminders("nonsense".toByteArray()))
        assertNull(WatchCodec.scheduled("nonsense".toByteArray()))
    }
}
