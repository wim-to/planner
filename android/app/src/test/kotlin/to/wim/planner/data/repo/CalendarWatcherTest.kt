package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.CalendarWatch
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.WatchChannel
import to.wim.planner.data.model.WatchTarget

class CalendarWatcherTest {
    private class Fake(var now: Long = 1_800_000_000_000L) {
        val calls = mutableListOf<String>()
        var state = WatchState()
        var failWith: Int? = null
        var addressCalls = 0
        var n = 0

        val watcher = CalendarWatcher(
            api = object : WatchApi {
                override suspend fun address(): WatchAddress {
                    addressCalls += 1
                    return WatchAddress("sub.sig", "https://planner.wim.to/push/calendar")
                }

                override suspend fun watch(target: WatchTarget, id: String, at: WatchAddress, expiration: Long): WatchChannel {
                    failWith?.let { throw ApiException(Service.GOOGLE, it, "refused") }
                    calls += "watch ${target.calendarId}"
                    n += 1
                    return WatchChannel(target.calendarId, target.acct, id, "res-$n", expiration)
                }

                override suspend fun stop(channel: WatchChannel) {
                    calls += "stop ${channel.resourceId}"
                }
            },
            store = object : WatchStore {
                override suspend fun load() = state

                override suspend fun save(state: WatchState) {
                    this@Fake.state = state
                }
            },
            clock = { now },
        )
    }

    private val work = WatchTarget("work", null)
    private val home = WatchTarget("home", "acct-2")

    @Test
    fun `watches every shown calendar once and asks the server for the address once`() = runBlocking {
        val f = Fake()
        f.watcher.ensure(listOf(work, home))
        f.watcher.ensure(listOf(work, home))
        assertEquals(listOf("watch work", "watch home"), f.calls)
        assertEquals(1, f.addressCalls)
        assertEquals(2, f.state.channels.size)
        assertEquals(f.now + CalendarWatch.TTL_MS, f.state.channels[0].expiration)
    }

    @Test
    fun `renews on the last day and ends the old channel after the new one is made`() = runBlocking {
        val f = Fake()
        f.watcher.ensure(listOf(work))
        f.now += CalendarWatch.TTL_MS - 60 * Dates.MINUTE
        f.watcher.ensure(listOf(work))
        assertEquals(listOf("watch work", "watch work", "stop res-1"), f.calls)
        assertEquals(listOf("res-2"), f.state.channels.map { it.resourceId })
    }

    @Test
    fun `a calendar turned off loses its channel`() = runBlocking {
        val f = Fake()
        f.watcher.ensure(listOf(work, home))
        f.watcher.ensure(listOf(work))
        assertEquals("stop res-2", f.calls.last())
        assertEquals(listOf("work"), f.state.channels.map { it.calendarId })
    }

    @Test
    fun `offline it simply tries again next time, refused it waits`() = runBlocking {
        val f = Fake()
        f.failWith = 0
        f.watcher.ensure(listOf(work))
        assertTrue(f.state.channels.isEmpty())
        f.failWith = 400
        f.watcher.ensure(listOf(work))
        assertNull(f.state.channels.single().resourceId)
        f.failWith = null
        f.watcher.ensure(listOf(work))
        assertTrue(f.calls.isEmpty())
        f.now += CalendarWatch.RETRY_MS + 1
        f.watcher.ensure(listOf(work))
        assertEquals(listOf("watch work"), f.calls)
        assertEquals(listOf("res-1"), f.state.channels.map { it.resourceId })
    }
}
