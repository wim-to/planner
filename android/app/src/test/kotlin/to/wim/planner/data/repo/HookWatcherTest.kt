package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.ClickUpHookTarget
import to.wim.planner.data.model.CuHook
import to.wim.planner.data.model.ServiceHooks
import to.wim.planner.data.model.TogglHook
import to.wim.planner.data.model.TogglHookTarget

class HookWatcherTest {
    private class Fake(var now: Long = 1_800_000_000_000L) {
        val calls = mutableListOf<String>()
        var state = HookState()
        val cu = mutableMapOf<String, MutableList<CuHook>>()
        val tg = mutableMapOf<Long, MutableList<TogglHook>>()
        var offline = false
        var n = 0

        private fun check() {
            if (offline) throw ApiException(Service.CLICKUP, 0, "network")
        }

        val watcher = HookWatcher(
            api = object : HookApi {
                override suspend fun address() = WatchAddress("sub.sig", "https://planner.wim.to/push/calendar")

                override suspend fun clickupHooks(acct: String?, team: String): List<CuHook> {
                    check()
                    calls += "cu list $team"
                    return cu[team].orEmpty().toList()
                }

                override suspend fun clickupCreate(acct: String?, team: String, endpoint: String, location: Pair<String, String>?) {
                    calls += "cu create $team ${location?.second}"
                    n += 1
                    cu.getOrPut(team) { mutableListOf() } += CuHook("h$n", endpoint, listId = location?.second)
                }

                override suspend fun clickupReactivate(acct: String?, hook: CuHook) {
                    calls += "cu on ${hook.id}"
                }

                override suspend fun clickupDelete(acct: String?, hook: CuHook) {
                    calls += "cu delete ${hook.id}"
                    cu.values.forEach { l -> l.removeAll { it.id == hook.id } }
                }

                override suspend fun togglHooks(acct: String?, workspace: Long): List<TogglHook> {
                    check()
                    calls += "tg list $workspace"
                    return tg[workspace].orEmpty().toList()
                }

                override suspend fun togglCreate(acct: String?, workspace: Long, endpoint: String) {
                    calls += "tg create $workspace"
                    tg.getOrPut(workspace) { mutableListOf() } += TogglHook(9, endpoint, enabled = true, validated = true)
                }

                override suspend fun togglEnable(acct: String?, workspace: Long, hook: TogglHook) {
                    calls += "tg on ${hook.id}"
                }

                override suspend fun togglPing(acct: String?, workspace: Long, hook: TogglHook) {
                    calls += "tg ping ${hook.id}"
                }

                override suspend fun togglDelete(acct: String?, workspace: Long, hook: TogglHook) {
                    calls += "tg delete ${hook.id}"
                    tg[workspace]?.removeAll { it.id == hook.id }
                }
            },
            store = object : HookStore {
                override suspend fun load() = state

                override suspend fun save(state: HookState) {
                    this@Fake.state = state
                }
            },
            clock = { now },
        )
    }

    private val list = ClickUpHookTarget(null, "9", "list", "11")
    private val toggl = TogglHookTarget(null, 77)

    @Test
    fun `makes the hooks once and checks again only after half a day`() = runBlocking {
        val f = Fake()
        f.watcher.ensure(listOf(list, toggl))
        assertEquals(listOf("cu list 9", "cu create 9 11", "tg list 77", "tg create 77"), f.calls)
        f.calls.clear()
        f.now += 60_000
        f.watcher.ensure(listOf(list, toggl))
        assertTrue(f.calls.isEmpty())
        f.now += ServiceHooks.CHECK_MS
        f.watcher.ensure(listOf(list, toggl))
        assertEquals(listOf("cu list 9", "tg list 77"), f.calls)
    }

    @Test
    fun `a source taken away loses its hooks`() = runBlocking {
        val f = Fake()
        f.watcher.ensure(listOf(list, toggl))
        f.calls.clear()
        f.watcher.ensure(listOf(list))
        assertEquals(listOf("cu list 9", "tg list 77", "tg delete 9"), f.calls)
        assertEquals(listOf(HookPlace(ServiceHooks.CLICKUP, null, "9")), f.state.places)
    }

    @Test
    fun `without a network nothing counts as checked`() = runBlocking {
        val f = Fake()
        f.offline = true
        f.watcher.ensure(listOf(list))
        assertEquals(0L, f.state.checkedAt)
        f.offline = false
        f.watcher.ensure(listOf(list))
        assertEquals(listOf("cu list 9", "cu create 9 11"), f.calls)
    }

    /** Audit 2026-12-23: the hooks stayed at ClickUp and Toggl after a sign-out of them or a deletion. */
    @Test
    fun `the hooks go before an account is disconnected or its data deleted`() = runBlocking {
        val f = Fake()
        f.watcher.ensure(listOf(list, toggl))
        f.watcher.forget(ServiceHooks.TOGGL, "0")
        assertEquals(0, f.tg[77]!!.size)
        assertEquals(1, f.cu["9"]!!.size)
        f.watcher.forget()
        assertEquals(0, f.cu["9"]!!.size)
        assertEquals(emptyList<HookPlace>(), f.state.places)
        f.watcher.ensure(listOf(list))
        assertEquals("still used: made again", 1, f.cu["9"]!!.size)
        f.offline = true
        f.watcher.forget()
        assertEquals("tried again later", 1, f.state.places.size)
    }
}
