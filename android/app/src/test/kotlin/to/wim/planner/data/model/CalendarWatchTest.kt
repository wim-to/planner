package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarWatchTest {
    private val now = 1_800_000_000_000L
    private val work = WatchTarget("work@group.calendar.google.com", null)
    private val home = WatchTarget("home@gmail.com", "acct-2")

    private fun channel(t: WatchTarget, expiresIn: Long, resource: String? = "r") =
        WatchChannel(t.calendarId, t.acct, "id-${t.calendarId}-$expiresIn", resource, now + expiresIn)

    @Test
    fun `a calendar without a channel gets one`() {
        val plan = CalendarWatch.plan(listOf(work, home), emptyList(), now)
        assertEquals(listOf(work, home), plan.create)
        assertTrue(plan.stop.isEmpty())
    }

    @Test
    fun `a channel with days left stays as it is`() {
        val c = channel(work, 3 * Dates.DAY)
        val plan = CalendarWatch.plan(listOf(work), listOf(c), now)
        assertTrue(plan.create.isEmpty())
        assertEquals(listOf(c), plan.keep)
    }

    @Test
    fun `on its last day a channel is renewed and kept until the new one exists`() {
        val c = channel(work, 20 * Dates.MINUTE * 60)
        val plan = CalendarWatch.plan(listOf(work), listOf(c), now)
        assertEquals(listOf(work), plan.create)
        assertEquals(listOf(c), plan.keep)
        assertTrue(plan.stop.isEmpty())
    }

    @Test
    fun `an expired channel is dropped and replaced`() {
        val plan = CalendarWatch.plan(listOf(work), listOf(channel(work, -Dates.MINUTE)), now)
        assertEquals(listOf(work), plan.create)
        assertTrue(plan.keep.isEmpty())
    }

    @Test
    fun `after a refused attempt it waits instead of asking Google on every run`() {
        val failed = channel(work, CalendarWatch.RETRY_MS, resource = null)
        val old = channel(work, 2 * 60 * Dates.MINUTE)
        val plan = CalendarWatch.plan(listOf(work), listOf(failed, old), now)
        assertTrue(plan.create.isEmpty())
        assertEquals(setOf(failed, old), plan.keep.toSet())
        assertTrue(CalendarWatch.plan(listOf(work), listOf(failed), now + CalendarWatch.RETRY_MS).create.isNotEmpty())
    }

    @Test
    fun `a calendar that is off now, or older duplicates, end`() {
        val off = channel(home, 3 * Dates.DAY)
        val newer = channel(work, 6 * Dates.DAY)
        val older = channel(work, 2 * Dates.DAY)
        val plan = CalendarWatch.plan(listOf(work), listOf(off, older, newer), now)
        assertEquals(setOf(off, older), plan.stop.toSet())
        assertEquals(listOf(newer), plan.keep)
        assertTrue(plan.create.isEmpty())
    }

    @Test
    fun `the channel id is the same for every phone of the account on one day and new the next`() {
        val a = CalendarWatch.channelId("sub.sig", work, now)
        assertEquals(a, CalendarWatch.channelId("sub.sig", work, now + 1))
        assertNotEquals(a, CalendarWatch.channelId("sub.sig", work, now + Dates.DAY))
        assertNotEquals(a, CalendarWatch.channelId("other.sig", work, now))
        assertNotEquals(a, CalendarWatch.channelId("sub.sig", home, now))
        assertTrue(a.length <= 64 && a.all { it.isLetterOrDigit() })
    }

    @Test
    fun `no more calendars are watched than the limit`() {
        val many = (1..40).map { WatchTarget("c$it", null) }
        assertEquals(CalendarWatch.MAX_TARGETS, CalendarWatch.plan(many, emptyList(), now).create.size)
    }
}
