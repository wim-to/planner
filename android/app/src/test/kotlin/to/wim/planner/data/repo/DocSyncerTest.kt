package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.model.PlannerJson

class DocSyncerTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private class FakeServer(var doc: SyncedDoc?) : DocApi {
        var puts = 0
        var conflictOnce: SyncedDoc? = null

        override suspend fun get() = doc

        override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult {
            puts++
            conflictOnce?.let {
                conflictOnce = null
                doc = it
                return PutResult.Conflict(it)
            }
            val current = doc
            if (current != null && current.updatedAt > baseUpdatedAt) return PutResult.Conflict(current)
            val at = (current?.updatedAt ?: 0) + 1
            doc = SyncedDoc(at, data)
            return PutResult.Saved(at)
        }
    }

    private class MemoryState(var state: SyncState = SyncState()) : SyncStateStore {
        override suspend fun load() = state

        override suspend fun save(state: SyncState) {
            this.state = state
        }
    }

    private fun syncer(server: DocApi, store: SyncStateStore) = DocSyncer(
        server, store, PlannerRepository::settingsMerge, PlannerRepository::settingsNormalize, PlannerRepository.settingsDefaults,
    )

    @Test
    fun `a fresh device takes the remote settings`() = runBlocking {
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"dark","calsync":{"x":1}}""")))
        val store = MemoryState()
        val out = syncer(server, store).sync()
        assertEquals(json("""{"theme":"dark","calsync":{"x":1}}"""), out)
        assertEquals(0, server.puts)
        assertEquals(3, store.state.baseUpdatedAt)
    }

    @Test
    fun `a local change is pushed with the base and becomes the new base`() = runBlocking {
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"dark"}""")))
        val store = MemoryState()
        val s = syncer(server, store)
        s.sync()
        s.update(json("""{"theme":"light"}"""))
        s.sync()
        assertEquals(1, server.puts)
        assertEquals("light", server.doc!!.data["theme"].toString().trim('"'))
        assertTrue(!store.state.dirty)
    }

    @Test
    fun `on 409 the remote document is merged with the local change and the unknown calsync key survives`() = runBlocking {
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"dark","lang":"nl"}""")))
        val store = MemoryState()
        val s = syncer(server, store)
        s.sync()
        s.update(json("""{"theme":"light","lang":"nl"}"""))
        server.conflictOnce = SyncedDoc(9, json("""{"theme":"dark","lang":"en","calsync":{"sources":[1]}}"""))
        val out = s.sync()
        assertEquals("\"light\"", out["theme"].toString())
        assertEquals("\"en\"", out["lang"].toString())
        assertEquals(json("""{"sources":[1]}"""), out["calsync"])
        assertEquals(out, server.doc!!.data)
        assertEquals(2, server.puts)
    }

    @Test
    fun `nothing is pushed when nothing changed, even with defaults filled in`() = runBlocking {
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"dark"}""")))
        val store = MemoryState()
        val s = syncer(server, store)
        s.sync()
        s.update(PlannerRepository.settingsNormalize(store.state.local))
        s.sync()
        assertEquals(0, server.puts)
    }
}
