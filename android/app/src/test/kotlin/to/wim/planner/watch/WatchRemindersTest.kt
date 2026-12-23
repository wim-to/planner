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

    private fun w(id: String, at: Long) = WatchReminder(at, WatchNotice(id, WatchNotice.BIRTHDAY, "T", "Vandaag", at, target = "event:c|$id"))

    @Test
    fun `the watch sets alarms for what is ahead and for what is due but not shown yet`() {
        val list = listOf(w("late", now + 2 * min), w("shown", now - min), w("x", now + min), w("held", now - 5 * min), w("old", now - 2 * 60 * min))
        val shown = mapOf("shown" to now - min)
        assertEquals(listOf("held", "x", "late"), ReminderRules.due(list, now) { shown[it] }.map { it.notice.id })
    }

    @Test
    fun `a newer list from the phone keeps a due reminder the watch held back`() {
        // The birthday was due at 8:00; the watch's alarm hadn't gone off when the phone's next list
        // (without it, its moment had passed) came at 8:03 (Wim, 2026-12-14).
        val stored = listOf(w("birthday", now - 3 * min), w("old", now - 2 * 60 * min), w("next", now + 60 * min))
        val incoming = listOf(w("next", now + 60 * min), w("later", now + 90 * min))
        val merged = ReminderRules.merge(stored, incoming, now)
        assertEquals(listOf("next", "later", "birthday"), merged.map { it.notice.id })
        assertEquals(listOf("birthday", "next", "later"), ReminderRules.due(merged, now) { null }.map { it.notice.id })
    }

    @Test
    fun `one alarm going off shows every due reminder that was held back, once`() {
        val list = listOf(w("a", now - 9 * min), w("b", now), w("shown", now - min), w("ahead", now + min), w("old", now - 2 * 60 * min))
        val shown = mapOf("shown" to now - min)
        assertEquals(listOf("a", "b"), ReminderRules.toShow(list, now) { shown[it] }.map { it.notice.id })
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

    @Test
    fun `Blijven herinneren - a new reminder of the same routine moment takes the place of the earlier notification`() {
        assertEquals("rt:r5:2026-12-14:20:00", ReminderRules.routineMoment("rt:r5:2026-12-14:20:00:3"))
        assertNull(ReminderRules.routineMoment("rt:r5:2026-12-14:20:00:c"))
        assertNull(ReminderRules.routineMoment("rt:r5:2026-12-14:20:00:s"))
        assertNull(ReminderRules.routineMoment("plan:t1:123"))
        val first = listOf("rt:r5:2026-12-14:20:00:0")
        assertTrue(ReminderRules.replaces(listOf("rt:r5:2026-12-14:20:00:1"), first))
        // Another moment, another routine, another day, or not a repeating reminder: stays.
        assertFalse(ReminderRules.replaces(listOf("rt:r5:2026-12-14:21:00:0"), first))
        assertFalse(ReminderRules.replaces(listOf("rt:r6:2026-12-14:20:00:1"), first))
        assertFalse(ReminderRules.replaces(listOf("rt:r5:2026-12-15:20:00:0"), first))
        assertFalse(ReminderRules.replaces(listOf("rt:r5:2026-12-14:20:00:c"), listOf("rt:r5:2026-12-14:20:00:c")))
        assertFalse(ReminderRules.replaces(listOf("rt:r5:2026-12-14:20:00:1"), emptyList()))
        // Combined (same moment, same category): the repeat of both replaces it; one of the two alone
        // doesn't, so the other routine's reminder isn't lost.
        val both = listOf("rt:r5:2026-12-14:20:00:0", "rt:r6:2026-12-14:20:00:0")
        assertTrue(ReminderRules.replaces(listOf("rt:r5:2026-12-14:20:00:1", "rt:r6:2026-12-14:20:00:1"), both))
        assertFalse(ReminderRules.replaces(listOf("rt:r5:2026-12-14:20:00:1"), both))
        // A repeat that is now combined with another routine replaces the one shown on its own.
        assertTrue(ReminderRules.replaces(listOf("rt:r5:2026-12-14:20:00:1", "rt:r7:2026-12-14:20:30:0"), first))
        assertFalse(ReminderRules.replaces(listOf("rt:r5:2026-12-14:20:00:1"), listOf("rt:r5:2026-12-14:20:00:0", "plan:t1:1")))
    }

    @Test
    fun `a combined reminder tells the watch its parts, so a repeat there replaces it too`() {
        val a = Reminder("rt:r5:2026-12-14:20:00:0", now, ReminderKind.ROUTINE, "Pillen", now, false, "tab:routines", group = "Gezondheid")
        val b = a.copy(id = "rt:r6:2026-12-14:20:00:0", title = "Vitamines")
        val grp = to.wim.planner.data.model.Reminders.combine(listOf(a, b)) { null }.single()
        val notice = WatchData.notice(grp, "Pillen, Vitamines")
        assertEquals(listOf(a.id, b.id), ReminderRules.ids(notice))
        assertEquals(notice, WatchCodec.notice(WatchCodec.encode(notice)))
        assertEquals(listOf(a.id), ReminderRules.ids(WatchData.notice(a, "20:00")))
        assertEquals(listOf(a.id, b.id), to.wim.planner.data.model.Reminders.partIds(grp))
    }

    @Test
    fun `a reminder of an event that was moved shows again with its new time (audit 2026-12-23)`() {
        val n = WatchNotice("ev:c|e:10", WatchNotice.EVENT, "E", "", now + 10 * min, target = "event:c|e")
        val moved = n.copy(whenMs = now + 18 * min)
        val shown = { id: String -> now.takeIf { id == n.id } }
        val start = { id: String -> n.whenMs.takeIf { id == n.id } }
        assertEquals("the same one", now, ReminderRules.shownAt(n, start, shown))
        assertNull(ReminderRules.shownAt(moved, start, shown))
        assertEquals("an older watch app's mark", now, ReminderRules.shownAt(moved, shownAt = shown))
        val later = now + 8 * min
        assertEquals(1, ReminderRules.toShow(listOf(WatchReminder(later, moved)), later, start, shown).size)
        assertEquals(0, ReminderRules.toShow(listOf(WatchReminder(later, n)), later, start, shown).size)
        val task = moved.copy(kind = WatchNotice.TASK)
        assertEquals("only events", now, ReminderRules.shownAt(task, start, shown))
    }

    @Test
    fun `a reminder the phone and the watch combine differently shows once (Wim, 2026-12-17)`() {
        val task = { id: String -> WatchNotice(id, WatchNotice.TASK, "T", "", now, target = "task:$id") }
        val alone = task("a")
        val combined = WatchNotice("grp:t:$now:p", WatchNotice.TASK, "2 taken", "", now, target = "tab:tasks", parts = listOf("a", "b"))
        // The watch's own alarm showed "a" alone; the phone's combined copy also has "b": it shows and takes its place.
        val shown = mutableMapOf("a" to now)
        assertNull(ReminderRules.shownAt(combined) { shown[it] })
        assertTrue(ReminderRules.covers(ReminderRules.ids(combined), ReminderRules.ids(alone)))
        // The watch showed the combined one; the phone's "a" alone comes a moment later: it stays out.
        shown["b"] = now
        assertEquals(now, ReminderRules.shownAt(alone) { shown[it] })
        assertFalse(ReminderRules.showFromPhone(now + 3_000, ReminderRules.shownAt(alone) { shown[it] }))
        assertFalse(ReminderRules.showOwn(now, now + 3_000, ReminderRules.shownAt(combined) { shown[it] }))
        // Something else of the same moment is not taken away.
        assertFalse(ReminderRules.covers(listOf("a"), listOf("a", "c")))
        assertFalse(ReminderRules.covers(listOf("a"), emptyList()))
        // The phone keeps its copy off the watch when the watch has an alarm for the id or for all its parts.
        assertTrue(ReminderRules.watchHas(setOf("a", "b"), "grp:t:$now:p", listOf("a", "b")))
        assertTrue(ReminderRules.watchHas(setOf("grp:t:$now:p", "a", "b"), "a", emptyList()))
        assertFalse(ReminderRules.watchHas(setOf("a"), "grp:t:$now:p", listOf("a", "b")))
        assertFalse(ReminderRules.watchHas(emptySet(), "a", emptyList()))
    }
}
