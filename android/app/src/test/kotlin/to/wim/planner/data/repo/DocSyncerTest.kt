package to.wim.planner.data.repo

import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.ApiException
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.api.SyncedDoc
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.SettingsCodec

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
    fun `a change the server doesn't have yet counts until it is sent (audit 2026-12-23)`() = runBlocking {
        val sync = syncer(FakeServer(SyncedDoc(3, json("""{"theme":"dark"}"""))), MemoryState())
        assertEquals(false, sync.dirty())
        sync.sync()
        assertEquals(false, sync.dirty())
        sync.update(json("""{"theme":"light"}"""))
        assertEquals(true, sync.dirty())
        sync.sync()
        assertEquals(false, sync.dirty())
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

    @Test
    fun `a change made while the server is asked is kept and pushed`() = runBlocking {
        val store = MemoryState()
        lateinit var s: DocSyncer
        val server = object : DocApi {
            val inner = FakeServer(SyncedDoc(3, json("""{"theme":"dark","lang":"nl"}""")))
            var changeDuringGet: JsonObject? = null

            override suspend fun get(): SyncedDoc? {
                changeDuringGet?.let {
                    changeDuringGet = null
                    s.update(it)
                }
                return inner.get()
            }

            override suspend fun put(data: JsonObject, baseUpdatedAt: Long) = inner.put(data, baseUpdatedAt)
        }
        s = syncer(server, store)
        s.sync()
        server.changeDuringGet = json("""{"theme":"light","lang":"nl"}""")
        val out = s.sync()
        assertEquals("\"light\"", out["theme"].toString())
        assertEquals("\"light\"", server.inner.doc!!.data["theme"].toString())
        assertTrue(!store.state.dirty)
    }

    @Test
    fun `a change made from an older copy only puts back what was changed`() = runBlocking {
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"dark","lang":"nl"}""")))
        val store = MemoryState()
        val s = syncer(server, store)
        val seen = s.sync()
        // Another device changes the language; a sync here takes it in.
        server.doc = SyncedDoc(5, json("""{"theme":"dark","lang":"en"}"""))
        s.sync()
        // A change made from the copy before that sync (the screen hadn't caught up yet).
        s.update(json("""{"theme":"light","lang":"nl"}"""), from = seen)
        s.sync()
        assertEquals(json("""{"theme":"light","lang":"en"}"""), server.doc!!.data.let { JsonObject(it.filterKeys { k -> k == "theme" || k == "lang" }) })
    }

    @Test
    fun `two syncs at once run one after the other`() = runBlocking {
        val store = MemoryState()
        var inside = 0
        var most = 0
        val server = object : DocApi {
            val inner = FakeServer(SyncedDoc(3, json("""{"theme":"dark"}""")))

            override suspend fun get(): SyncedDoc? {
                inside++
                most = maxOf(most, inside)
                kotlinx.coroutines.delay(20)
                inside--
                return inner.get()
            }

            override suspend fun put(data: JsonObject, baseUpdatedAt: Long) = inner.put(data, baseUpdatedAt)
        }
        val s = syncer(server, store)
        val a = launch { s.sync() }
        val b = launch { s.sync() }
        a.join()
        b.join()
        assertEquals(1, most)
    }

    @Test
    fun `clearing forgets the document and its base, so the next account starts fresh`() = runBlocking {
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"dark"}""")))
        val store = MemoryState()
        val s = syncer(server, store)
        s.sync()
        s.update(json("""{"theme":"light"}"""))
        s.clear()
        assertEquals(SyncState(), store.state)
        assertEquals(JsonObject(emptyMap()), s.current())
        // The next account's document is taken as it is and nothing of the old one is uploaded.
        server.doc = SyncedDoc(1, json("""{"theme":"system","lang":"en"}"""))
        assertEquals(json("""{"theme":"system","lang":"en"}"""), s.sync())
        assertEquals(0, server.puts)
    }

    @Test
    fun `a backup of another account never reaches the account that signs in`() = runBlocking {
        val a = DocSyncer.ownerOf("A@x.nl")
        assertEquals(a, DocSyncer.ownerOf("a@x.nl "))
        assertEquals(null, DocSyncer.ownerOf("Werk"))
        val restored = SyncState(json("""{"theme":"dark","lang":"nl"}"""), json("""{"theme":"light"}"""), 9, a)

        // Android put back A's settings with a change that was never sent, and B signs in.
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"light"}""")))
        val store = MemoryState(restored)
        val syncer = syncer(server, store)
        assertTrue(syncer.claim(DocSyncer.ownerOf("b@x.nl")))
        assertEquals(json("""{"theme":"light"}"""), syncer.sync())
        assertEquals(0, server.puts)
        assertEquals(DocSyncer.ownerOf("b@x.nl"), store.state.owner)

        // From before the owner was kept: nobody knows whose it is.
        store.state = restored.copy(owner = null)
        assertTrue(syncer.claim(a))
        assertEquals(SyncState(owner = a), store.state)

        // The same account again keeps its change, and settings made without an account go along.
        store.state = restored
        assertEquals(false, syncer.claim(a))
        assertEquals(restored, store.state)
        store.state = SyncState(json("""{"theme":"dark"}"""))
        assertEquals(false, syncer.claim(a))
        assertEquals("dark", (store.state.local["theme"] as kotlinx.serialization.json.JsonPrimitive).content)
    }

    @Test
    fun `a document the server lost is made again, but not while an old sign-in may still work`() = runBlocking {
        val server = object : DocApi {
            var doc: SyncedDoc? = null
            var refused = false

            override suspend fun get() = if (refused) throw ApiException(null, 401, "unauthorized") else doc

            override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult {
                if (doc == null && baseUpdatedAt > 0) return PutResult.Gone(ApiException(null, 503, "no_document"))
                return PutResult.Saved(1).also { doc = SyncedDoc(1, data) }
            }
        }
        var t = 1_000L
        val start = SyncState(json("""{"theme":"dark"}"""), json("""{"theme":"light"}"""), 9)
        val store = MemoryState(start)
        val syncer = DocSyncer(server, store, PlannerRepository::settingsMerge, { it }, now = { t })
        suspend fun fails() = assertTrue(runCatching { syncer.sync() }.exceptionOrNull() is ApiException)
        fails()
        t += DocSyncer.GONE_MS - 1
        fails()
        // The sign-in ended: the data was deleted on purpose. The count starts again.
        server.refused = true
        fails()
        assertEquals(start, store.state)
        server.refused = false
        fails()
        assertEquals(null, server.doc)
        t += DocSyncer.GONE_MS
        assertEquals(json("""{"theme":"dark"}"""), syncer.sync())
        assertEquals(json("""{"theme":"dark"}"""), server.doc?.data)
        assertEquals(SyncState(json("""{"theme":"dark"}"""), json("""{"theme":"dark"}"""), 1), store.state)
    }

    private fun projects(vararg sources: String, more: String = "") =
        PlannerRepository.settingsNormalize(json("""{"projects":[{"id":"p1","name":"P","color":"#112233","sources":[${sources.joinToString(",")}]$more}]}"""))

    private fun JsonObject.sources() = (this["projects"] as JsonArray)[0].jsonObject["sources"] as JsonArray

    /** Fourth audit round: the same cases as lib/syncDoc.test.js. */
    @Test
    fun `two devices that each change the sources of one project both keep their change`() = runBlocking {
        val a = """{"type":"notion","db":"A","title":"A"}"""
        val b = """{"type":"notion","db":"B","title":"B"}"""
        val base = projects(a)
        val server = FakeServer(SyncedDoc(2, projects(a, b)))
        val store = MemoryState(SyncState(local = projects("""{"type":"notion","db":"A","title":"New name"}"""), base = base, baseUpdatedAt = 1))
        syncer(server, store).sync()
        val out = server.doc!!.data.sources().map { it.jsonObject["title"].toString() }
        assertEquals(listOf("\"New name\"", "\"B\""), out)
    }

    @Test
    fun `what a newer version of the app stores survives a change made here`() = runBlocking {
        val doc = json("""{"theme":"light","future":{"a":1},"projects":[{"id":"p1","name":"P","color":"#112233","sources":[{"type":"future","id":"x","title":"New"}]}],"routines":{"db":"d","log":"l","cats":{},"future":1}}""")
        val server = FakeServer(SyncedDoc(2, doc))
        val sync = syncer(server, MemoryState())
        val was = SettingsCodec.encode(SettingsCodec.decode(sync.sync()))
        sync.update(JsonObject(was + ("theme" to JsonPrimitive("dark"))), from = was)
        sync.sync()
        val out = server.doc!!.data
        assertEquals("\"dark\"", out["theme"].toString())
        assertEquals("{\"a\":1}", out["future"].toString())
        assertEquals(1, out.sources().size)
        assertEquals("1", out["routines"]!!.jsonObject["future"].toString())
    }

    @Test
    fun `category settings stay when the last routine source goes`() {
        val doc = json("""{"routines":{"db":null,"log":null,"cats":{"Gezondheid":{"color":"#112233"}}}}""")
        val out = PlannerRepository.settingsNormalize(doc)["routines"]!!.jsonObject["cats"]!!.jsonObject
        assertEquals(setOf("Gezondheid"), out.keys)
    }

    @Test
    fun `a change undone after the answer to its save got lost stays undone`() = runBlocking {
        val server = FakeServer(SyncedDoc(3, json("""{"theme":"dark"}""")))
        var lose = false
        val shaky = object : DocApi by server {
            override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult {
                val r = server.put(data, baseUpdatedAt)
                if (lose) throw ApiException(null, 0, "offline").also { lose = false }
                return r
            }
        }
        val store = MemoryState()
        val s = syncer(shaky, store)
        s.sync()
        s.update(json("""{"theme":"light"}"""))
        lose = true
        runCatching { s.sync() }
        assertEquals("light", (server.doc!!.data["theme"] as JsonPrimitive).content)
        s.update(json("""{"theme":"dark"}"""))
        s.sync()
        assertEquals("dark", (server.doc!!.data["theme"] as JsonPrimitive).content)
        assertTrue(store.state.lost.isEmpty())
    }

    @Test
    fun `the server writing 8 for 8,0 is still what this phone sent`() = runBlocking {
        fun asServer(d: JsonObject) = json(d.toString().replace("8.0", "8"))
        val server = FakeServer(SyncedDoc(3, json("""{"goal":8,"theme":"dark"}""")))
        var lose = false
        val shaky = object : DocApi by server {
            override suspend fun put(data: JsonObject, baseUpdatedAt: Long): PutResult {
                val r = server.put(asServer(data), baseUpdatedAt)
                if (lose) throw ApiException(null, 0, "offline").also { lose = false }
                return r
            }
        }
        val store = MemoryState()
        // As the settings: a goal is written as 8.0.
        val s = DocSyncer(shaky, store, PlannerRepository::settingsMerge, { d -> JsonObject(d + ("goal" to JsonPrimitive(8.0))) })
        s.sync()
        s.update(json("""{"goal":8.0,"theme":"light"}"""))
        lose = true
        runCatching { s.sync() }
        s.update(json("""{"goal":8.0,"theme":"dark"}"""))
        s.sync()
        assertEquals("dark", (server.doc!!.data["theme"] as JsonPrimitive).content)
    }
}
