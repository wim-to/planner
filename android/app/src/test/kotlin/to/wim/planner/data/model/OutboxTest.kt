package to.wim.planner.data.model

import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The same scenarios as windows/src/lib/outbox.test.js: both platforms follow one set of rules. */
class OutboxTest {
    private class MemStorage : OutboxStorage {
        var text: String? = null

        override fun load(): String? = text

        override fun save(text: String?) {
            this.text = text
        }

        fun ops(): Int = text?.let { PlannerJson.decodeFromString(OutboxState.serializer(), it).ops.size } ?: 0
    }

    private data class Call(val service: String, val req: OutboxRequest)

    /** A fake service: [answer] decides per call; every call is recorded. */
    private class FakeSend(val answer: (String, OutboxRequest, Int) -> OutboxResponse) {
        val calls = mutableListOf<Call>()
        val send: suspend (String, OutboxRequest) -> OutboxResponse = { service, req ->
            calls += Call(service, req)
            answer(service, req, calls.size)
        }
    }

    private val offline = OutboxResponse(0, json("""{"error":"Failed to fetch"}"""))

    private fun json(text: String): JsonObject = PlannerJson.parseToJsonElement(text).jsonObject

    private fun ok(text: String) = OutboxResponse(200, json(text))

    private fun req(method: String, path: String, body: String? = null, query: Map<String, String> = emptyMap()) =
        OutboxRequest(method, path, query, body?.let(::json))

    private fun iso(ms: Long) = Instant.ofEpochMilli(ms).toString()

    @Test
    fun `describe - only item writes are queued`() {
        assertNull(Outbox.describe("google", OutboxRequest(path = "calendars/a/events")))
        assertNull(Outbox.describe("notion", req("POST", "databases/x/query")))
        assertNull(Outbox.describe("notion", req("POST", "search")))
        assertNull(Outbox.describe("google", req("POST", "users/me/calendarList")))
        assertNull(Outbox.describe("sync", req("PUT", "settings")))
        assertEquals(
            OutboxWrite("update", "e1", "calendars/me%40x.be/events/e1", "updated"),
            Outbox.describe("google", req("PATCH", "calendars/me%40x.be/events/e1")),
        )
        assertEquals(
            OutboxWrite("move", "e1", "calendars/c/events/e1", "updated"),
            Outbox.describe("google", req("POST", "calendars/c/events/e1/move")),
        )
        assertEquals("abc", Outbox.describe("google", req("POST", "calendars/c/events", """{"id":"abc"}"""))!!.target)
        assertEquals("delete", Outbox.describe("notion", req("PATCH", "pages/p1", """{"archived":true}"""))!!.action)
        assertEquals("create", Outbox.describe("notion", req("POST", "pages"))!!.action)
        assertEquals("date_updated", Outbox.describe("clickup", req("PUT", "task/t1"))!!.stamp)
        assertEquals("delete", Outbox.describe("gtasks", req("DELETE", "lists/l/tasks/t"))!!.action)
    }

    @Test
    fun `a new Google event id is base32hex`() {
        assertTrue(Outbox.newEventId().matches(Regex("^[0-9a-v]{26}$")))
    }

    @Test
    fun `Notion properties as written read back with plain_text`() {
        val p = Outbox.readProperties(
            json(
                """{"Name":{"title":[{"type":"text","text":{"content":"Hi"}}]},"Datum":{"date":{"start":"2026-01-01"}},
                "Status":{"status":{"name":"Bezig"}},"Taak":{"relation":[{"id":"r"}]}}""",
            ),
        )
        assertEquals("title", p.o("Name").s("type"))
        assertEquals("Hi", (p.o("Name").a("title")[0] as JsonObject).s("plain_text"))
        assertEquals(json("""{"type":"date","date":{"start":"2026-01-01"}}"""), p["Datum"])
        assertEquals(json("""{"type":"status","status":{"name":"Bezig"}}"""), p["Status"])
        assertEquals(json("""{"type":"relation","relation":[{"id":"r"}]}"""), p["Taak"])
    }

    @Test
    fun `made-up answers - a change keeps what the item had`() {
        val patch = req("PATCH", "calendars/c/events/e", """{"summary":"New"}""")
        val a = Outbox.optimisticAnswer("google", patch, Outbox.describe("google", patch)!!, null, json("""{"id":"e","summary":"Old","location":"Here"}"""), 0)!!
        assertEquals("New", a.s("summary"))
        assertEquals("Here", a.s("location"))
        val create = req("POST", "pages", """{"properties":{"Name":{"title":[{"text":{"content":"x"}}]}}}""")
        val n = Outbox.optimisticAnswer("notion", create, Outbox.describe("notion", create)!!, "local-1", null, 0)!!
        assertEquals("local-1", n.s("id"))
        assertEquals("x", (n.o("properties").o("Name").a("title")[0] as JsonObject).s("plain_text"))
        val del = req("DELETE", "lists/l/tasks/t")
        assertNull(Outbox.optimisticAnswer("gtasks", del, Outbox.describe("gtasks", del)!!, null, null, 0))
    }

    @Test
    fun `merge - later field wins, Notion per property`() {
        assertEquals(
            json("""{"a":1,"b":2,"properties":{"x":1,"y":2}}"""),
            Outbox.mergeBodies(json("""{"a":1,"properties":{"x":1,"y":1}}"""), json("""{"b":2,"properties":{"y":2}}""")),
        )
    }

    @Test
    fun `changed after - Notion counts whole minutes`() {
        assertTrue(Outbox.changedAfter("google", 1001, 1000))
        assertFalse(Outbox.changedAfter("google", 1000, 1000))
        assertFalse(Outbox.changedAfter("notion", 60000L * 5 + 30000, 60000L * 5 + 10000))
        assertTrue(Outbox.changedAfter("notion", 60000L * 6, 60000L * 5 + 10000))
        assertFalse(Outbox.changedAfter("notion", null, 0))
    }

    @Test
    fun `stamps - numbers and ISO times`() {
        assertEquals(1700000000000L, Outbox.stampMs(JsonPrimitive("1700000000000")))
        assertEquals(5000L, Outbox.stampMs(JsonPrimitive(iso(5000))))
        assertEquals(0L, Outbox.stampMs(JsonPrimitive("1970-01-01T01:00:00.000+01:00")))
        assertNull(Outbox.stampMs(null))
        assertNull(Outbox.stampMs(JsonPrimitive("")))
    }

    @Test
    fun `online - writes go straight through, a Google insert gets an id`() = runBlocking {
        val f = FakeSend { _, _, _ -> ok("""{"id":"x"}""") }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("google", req("POST", "calendars/c/events", """{"summary":"A"}"""))
        assertTrue((f.calls[0].req.body as JsonObject).s("id")!!.matches(Regex("^[0-9a-v]{26}$")))
        ob.request("google", OutboxRequest(path = "calendars/c/events"))
        assertEquals(2, f.calls.size)
        assertEquals(0, ob.count())
    }

    @Test
    fun `offline - a write is queued, answered at once and kept in storage`() = runBlocking {
        val storage = MemStorage()
        val f = FakeSend { _, _, _ -> offline }
        val counts = mutableListOf<Int>()
        val ob = Outbox(
            storage,
            f.send,
            current = { _, _ -> json("""{"id":"e","summary":"Old"}""") },
            label = { _, _, _ -> "Old" },
            onChange = { counts += it },
        )
        val res = ob.request("google", req("PATCH", "calendars/c/events/e", """{"summary":"New"}""", mapOf("sendUpdates" to "none")))
        assertEquals(200, res.status)
        assertTrue(res.queued)
        assertEquals("New", (res.data as JsonObject).s("summary"))
        assertEquals(1, ob.count())
        assertEquals(1, ob.waiting.value)
        assertEquals(listOf(1), counts)
        assertEquals(1, storage.ops())
        // A new outbox on the same storage (the app restarted) has the write.
        assertEquals(1, Outbox(storage, f.send).count())
    }

    @Test
    fun `two changes of one item become one write`() = runBlocking {
        val f = FakeSend { _, _, _ -> offline }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("notion", req("PATCH", "pages/p", """{"properties":{"A":{"number":1}}}"""))
        ob.request("notion", req("PATCH", "pages/p", """{"properties":{"B":{"number":2},"A":{"number":3}}}"""))
        assertEquals(1, ob.count())
        assertEquals(json("""{"A":{"number":3},"B":{"number":2}}"""), (ob.list()[0].req.body as JsonObject).o("properties"))
    }

    @Test
    fun `an item made offline - changes go into its create, deleted it is never made unless the delete is undone`() = runBlocking {
        var online = false
        var made0 = 0
        val f = FakeSend { _, r, _ ->
            if (!online) offline
            else {
                if (r.method == "POST") made0++
                OutboxResponse(200, PlannerJson.parseToJsonElement("""{"id":"other"}"""))
            }
        }
        val ob = Outbox(MemStorage(), f.send)
        // Behind a write that waits, so the create itself was never sent.
        ob.request("notion", req("PATCH", "pages/other", """{"properties":{}}"""))
        val made = ob.request("notion", req("POST", "pages", """{"parent":{"database_id":"db"},"properties":{"Name":{"title":[{"text":{"content":"T"}}]}}}"""))
        val id = (made.data as JsonObject).s("id")!!
        assertTrue(Outbox.isTempId(id))
        ob.request("notion", req("PATCH", "pages/$id", """{"properties":{"Status":{"status":{"name":"Klaar"}}}}"""))
        assertEquals(2, ob.count())
        assertEquals(listOf("Name", "Status"), (ob.list()[1].req.body as JsonObject).o("properties")!!.keys.toList())
        ob.request("notion", req("PATCH", "pages/$id", """{"archived":true}"""))
        assertTrue(ob.list()[1].deleted)
        // Undo: the page is made after all, with everything it held.
        ob.request("notion", req("PATCH", "pages/$id", """{"archived":false}"""))
        assertFalse(ob.list()[1].deleted)
        assertEquals(listOf("Name", "Status"), (ob.list()[1].req.body as JsonObject).o("properties")!!.keys.toList())
        ob.request("notion", req("PATCH", "pages/$id", """{"archived":true}"""))
        online = true
        ob.flush()
        assertEquals(0, ob.count())
        assertEquals("never made", 0, made0)
    }

    @Test
    fun `moving an event made offline creates it in the other calendar`() = runBlocking {
        val f = FakeSend { _, _, _ -> offline }
        val ob = Outbox(MemStorage(), f.send)
        // Behind a write that waits, so the create itself was never sent.
        ob.request("google", req("PATCH", "calendars/a/events/other", """{"summary":"Y"}"""))
        val made = ob.request("google", req("POST", "calendars/a/events", """{"summary":"X"}"""))
        val id = (made.data as JsonObject).s("id")
        ob.request("google", req("POST", "calendars/a/events/$id/move", query = mapOf("destination" to "b@x.be")))
        assertEquals(2, ob.count())
        assertEquals("calendars/b%40x.be/events", ob.list()[1].req.path)
    }

    @Test
    fun `while writes wait, new writes queue behind them (order kept)`() = runBlocking {
        var online = false
        val f = FakeSend { _, _, _ -> if (online) ok("""{"id":"real","updated":"${iso(0)}"}""") else offline }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("clickup", req("PUT", "task/1", """{"name":"a"}"""))
        online = true
        val res = ob.request("clickup", req("PUT", "task/2", """{"name":"b"}"""))
        assertTrue(res.queued)
        ob.flush()
        val puts = f.calls.filter { it.req.method == "PUT" }.map { it.req.path }
        assertEquals(listOf("task/1", "task/2"), puts.takeLast(2))
        assertEquals(0, ob.count())
    }

    @Test
    fun `flush - sends, swaps the temporary id in later writes and tells the app`() = runBlocking {
        var online = false
        val remaps = mutableListOf<Pair<String, String>>()
        val f = FakeSend { _, _, _ -> if (!online) offline else ok("""{"id":"real-1","last_edited_time":"${iso(0)}"}""") }
        val ob = Outbox(MemStorage(), f.send, onRemap = { a, b, _, _ -> remaps += a to b })
        val made = ob.request("notion", req("POST", "pages", """{"properties":{}}"""))
        val temp = (made.data as JsonObject).s("id")!!
        // A write that names the new page (a relation) is queued separately and gets the real id.
        ob.request("notion", req("PATCH", "pages/other", """{"properties":{"Taak":{"relation":[{"id":"$temp"}]}}}"""))
        online = true
        val r = ob.flush()
        assertEquals(2, r.sent)
        assertEquals(0, r.remaining)
        assertEquals(listOf(temp to "real-1"), remaps)
        val patch = f.calls.first { it.req.method == "PATCH" }
        assertEquals(json("""{"relation":[{"id":"real-1"}]}"""), (patch.req.body as JsonObject).o("properties").o("Taak"))
    }

    @Test
    fun `an event that names a routine by its id without dash gets the real one`() = runBlocking {
        var online = false
        var busy = false
        val f = FakeSend { _, _, _ -> if (!online) offline else if (busy) OutboxResponse(503, json("{}")) else ok("""{"id":"real-1","last_edited_time":"${iso(0)}","updated":"${iso(0)}"}""") }
        val ob = Outbox(MemStorage(), f.send)
        val bare = (ob.request("notion", req("POST", "pages", """{"properties":{}}""")).data as JsonObject).s("id")!!.replace("-", "")
        ob.request("google", req("POST", "calendars/c/events", """{"id":"rt${bare}0700","summary":"Pil","extendedProperties":{"private":{"plannerRoutine":"$bare"}}}"""))
        // Notion can't take the routine yet: the event waits for its real id.
        online = true
        busy = true
        f.calls.clear()
        ob.flush()
        assertEquals(emptyList<Call>(), f.calls.filter { it.service == "google" })
        busy = false
        f.calls.clear()
        ob.flush()
        val event = f.calls.single { it.service == "google" && it.req.method == "POST" }.req.body as JsonObject
        assertEquals("real1", event.o("extendedProperties").o("private").s("plannerRoutine"))
        assertFalse(bare in event.toString())
    }

    @Test
    fun `flush - a change made elsewhere later wins, the user is told`() = runBlocking {
        var online = false
        var t = 1000L
        val f = FakeSend { _, r, _ ->
            when {
                !online -> offline
                r.method == "GET" -> ok("""{"id":"e","summary":"Theirs","updated":"${iso(5000)}"}""")
                else -> ok("{}")
            }
        }
        val ob = Outbox(MemStorage(), f.send, now = { t }, label = { _, _, _ -> "Mine" })
        ob.request("google", req("PATCH", "calendars/c/events/e", """{"summary":"Mine"}"""))
        online = true
        t = 9000
        val r = ob.flush()
        assertEquals(0, r.sent)
        assertEquals(listOf(OutboxItem("google", "Mine")), r.conflicts)
        assertEquals(1, f.calls.count { it.req.method == "PATCH" })
        assertEquals(0, ob.count())
    }

    @Test
    fun `flush - a change made elsewhere before ours is overwritten by ours`() = runBlocking {
        var online = false
        val f = FakeSend { _, r, _ ->
            when {
                !online -> offline
                r.method == "GET" -> ok("""{"id":"e","updated":"${iso(500)}"}""")
                else -> ok("""{"updated":"${iso(9000)}"}""")
            }
        }
        val ob = Outbox(MemStorage(), f.send, now = { 1000 })
        ob.request("google", req("PATCH", "calendars/c/events/e", """{"summary":"Mine"}"""))
        online = true
        val r = ob.flush()
        assertEquals(1, r.sent)
        assertEquals(0, r.conflicts.size)
    }

    @Test
    fun `flush - a queued write and its check go with the account it was made with`() = runBlocking {
        var online = false
        val f = FakeSend { _, r, _ ->
            when {
                !online -> offline
                r.method == "GET" -> ok("""{"id":"e","updated":"${iso(500)}"}""")
                else -> ok("""{"updated":"${iso(9000)}"}""")
            }
        }
        val ob = Outbox(MemStorage(), f.send, now = { 1000 })
        ob.request("google", req("PATCH", "calendars/c/events/e", """{"summary":"Mine"}""").copy(acct = "a0123456789"))
        online = true
        assertEquals(1, ob.flush().sent)
        val replayed = f.calls.drop(1)
        assertTrue(replayed.isNotEmpty())
        assertTrue(replayed.all { it.req.acct == "a0123456789" })
    }

    @Test
    fun `flush - our own earlier write is not a change made elsewhere`() = runBlocking {
        var online = false
        var t = 1000L
        var serverStamp = 0L
        val f = FakeSend { _, r, _ ->
            when {
                !online -> offline
                r.method == "GET" -> ok("""{"updated":"${iso(serverStamp)}"}""")
                else -> {
                    serverStamp = t + 50
                    ok("""{"updated":"${iso(serverStamp)}"}""")
                }
            }
        }
        val ob = Outbox(MemStorage(), f.send, now = { t })
        ob.request("google", req("PATCH", "calendars/c/events/e", """{"summary":"A"}""", mapOf("sendUpdates" to "none")))
        t = 1100
        // A different query cannot be merged: two writes for one item.
        ob.request("google", req("PATCH", "calendars/c/events/e", """{"summary":"B"}""", mapOf("sendUpdates" to "all")))
        assertEquals(2, ob.count())
        online = true
        t = 5000
        val r = ob.flush()
        assertEquals(2, r.sent)
        assertEquals(0, r.conflicts.size)
    }

    @Test
    fun `flush - gone items drop the change, a delete of a gone item counts as done`() = runBlocking {
        var online = false
        val f = FakeSend { _, _, _ -> if (online) OutboxResponse(404, json("{}")) else offline }
        val ob = Outbox(MemStorage(), f.send, label = { _, _, _ -> "T" })
        ob.request("gtasks", req("PATCH", "lists/l/tasks/a", """{"title":"x"}"""))
        ob.request("gtasks", req("DELETE", "lists/l/tasks/b"))
        online = true
        val r = ob.flush()
        assertEquals(listOf(OutboxItem("gtasks", "T")), r.gone)
        assertEquals(0, r.remaining)
    }

    @Test
    fun `flush - no answer keeps the write, that service waits, others go on`() = runBlocking {
        val f = FakeSend { s, _, _ -> if (s == "notion") offline else ok("""{"id":"x","date_updated":"0"}""") }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("notion", req("PATCH", "pages/p", """{"properties":{}}"""))
        ob.request("clickup", req("POST", "list/l/task", """{"name":"n"}"""))
        assertEquals("clickup was online, so it went straight through", 1, ob.count())
        val r = ob.flush()
        assertEquals(1, r.remaining)
        assertEquals(1, ob.pending("notion"))
    }

    @Test
    fun `flush - a refused write is dropped and reported, with the writes for an unsent new item`() = runBlocking {
        var online = false
        val f = FakeSend { _, _, _ -> if (online) OutboxResponse(400, json("""{"message":"bad"}""")) else offline }
        val ob = Outbox(MemStorage(), f.send, label = { _, _, _ -> "Nieuw" })
        val made = ob.request("clickup", req("POST", "list/l/task", """{"name":"Nieuw"}"""))
        val id = (made.data as JsonObject).s("id")
        ob.request("notion", req("PATCH", "pages/p", """{"properties":{"Link":{"url":"$id"}}}"""))
        online = true
        val r = ob.flush()
        assertEquals("bad", r.failed[0].error)
        assertEquals(0, r.remaining)
    }

    @Test
    fun `flush - Notion busy with another change (409) is tried again, not dropped`() = runBlocking {
        var answer = offline
        val f = FakeSend { _, _, _ -> answer }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("notion", req("PATCH", "pages/p", """{"properties":{"Name":{"title":[]}}}"""))
        answer = OutboxResponse(409, json("""{"code":"conflict_error"}"""))
        val busy = ob.flush()
        assertEquals(0, busy.failed.size)
        assertEquals(1, busy.remaining)
        answer = ok("""{"id":"p"}""")
        assertEquals(0, ob.flush().remaining)
    }

    @Test
    fun `what was lost without a screen open is kept until it is told, once`() {
        val storage = MemStorage()
        Outbox(storage, FakeSend { _, _, _ -> offline }.send).keepUntold(
            OutboxReport(conflicts = listOf(OutboxItem("google", "Tandarts")), failed = listOf(OutboxFailure("notion", "Boodschappen", "bad"))),
        )
        // The app was stopped in between.
        val later = Outbox(storage, FakeSend { _, _, _ -> offline }.send)
        assertEquals(listOf("conflict" to "Tandarts", "failed" to "Boodschappen"), later.takeUntold().map { it.kind to it.label })
        assertEquals(emptyList<OutboxUntold>(), later.takeUntold())
        assertNull(storage.text)
    }

    @Test
    fun `flush - a Google insert already made (409) counts as done`() = runBlocking {
        var online = false
        val f = FakeSend { _, r, _ -> if (!online) offline else if (r.method == "POST") OutboxResponse(409, json("{}")) else ok("{}") }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("google", req("POST", "calendars/c/events", """{"summary":"x"}"""))
        online = true
        val r = ob.flush()
        assertEquals(1, r.sent)
        assertEquals(0, r.failed.size)
    }

    @Test
    fun `flush - a Google insert already made (409) still gets the change made while it waited`() = runBlocking {
        // The event reached Google at 20:00 but its answer was lost; then it was moved to 19:40.
        var online = false
        val f = FakeSend { _, r, _ ->
            when {
                !online -> offline
                r.method == "POST" -> OutboxResponse(409, json("""{"error":{"code":409,"message":"The requested identifier already exists."}}"""))
                else -> ok("""{"id":"x","summary":"Test","start":{"dateTime":"2026-12-07T20:00:00+01:00"},"updated":"2026-12-07T18:28:00Z"}""")
            }
        }
        val ob = Outbox(MemStorage(), f.send)
        val made = ob.request("google", req("POST", "calendars/c/events", """{"summary":"Test","start":{"dateTime":"2026-12-07T20:00:00+01:00"}}""", mapOf("sendUpdates" to "none")))
        val id = (made.data as JsonObject).s("id")!!
        ob.request("google", req("PATCH", "calendars/c/events/$id", """{"start":{"dateTime":"2026-12-07T19:40:00+01:00"}}"""))
        assertEquals("the move waits in the create", 1, ob.count())
        online = true
        val r = ob.flush()
        assertEquals(1, r.sent)
        assertEquals(0, r.failed.size)
        assertEquals(0, r.remaining)
        val patch = f.calls.last().req
        assertEquals("PATCH", patch.method)
        assertEquals("calendars/c/events/$id", patch.path)
        assertEquals(mapOf("sendUpdates" to "none"), patch.query)
        val body = patch.body as JsonObject
        assertEquals("2026-12-07T19:40:00+01:00", body.o("start").s("dateTime"))
        // Only the move: the rest may have been changed elsewhere since (2026-12-22).
        assertEquals(setOf("start"), body.keys)
    }

    @Test
    fun `flush - an event made by its second try, then changed back, gets the last title (audit 2026-12-23)`() = runBlocking {
        var mode = "offline"
        var event: JsonObject? = null
        val f = FakeSend { _, r, _ ->
            val now = event
            when {
                mode == "offline" -> offline
                r.method == "POST" && now != null -> OutboxResponse(409, json("{}"))
                r.method == "GET" -> OutboxResponse(200, now)
                else -> {
                    val next = JsonObject(now.orEmpty() + (r.body as JsonObject) + ("updated" to JsonPrimitive(java.time.Instant.now().toString())))
                    event = next
                    if (mode == "lost") offline else OutboxResponse(200, next)
                }
            }
        }
        val ob = Outbox(MemStorage(), f.send)
        val id = (ob.request("google", req("POST", "calendars/c/events", """{"summary":"Overleg","location":"Gent"}""")).data as JsonObject).s("id")!!
        ob.request("google", req("PATCH", "calendars/c/events/$id", """{"summary":"Middag"}"""))
        mode = "lost"
        ob.flush()
        assertEquals("Middag", event.s("summary"))
        mode = "offline"
        ob.request("google", req("PATCH", "calendars/c/events/$id", """{"summary":"Overleg"}"""))
        mode = "online"
        val r = ob.flush()
        assertEquals(listOf(1, 0, 0), listOf(r.sent, r.conflicts.size, r.remaining))
        assertEquals("Overleg", event.s("summary"))
    }

    /** Found by the audit of 2026-12-22 (round 12). */
    @Test
    fun `flush - an Altijd inplannen series ended elsewhere since isn't brought back`() = runBlocking {
        for ((id, minutes, back) in listOf(Triple("rtaaaabbbb0800", 10L, false), Triple("rtaaaabbbb0800", -10L, true), Triple("abcdef0800", 10L, true))) {
            var online = false
            val updated = java.time.Instant.now().plusSeconds(minutes * 60)
            val methods = mutableListOf<String>()
            val f = FakeSend { _, r, _ ->
                if (online) methods += r.method
                if (!online) offline else if (r.method == "POST") OutboxResponse(409, json("{}")) else OutboxResponse(200, json("""{"id":"$id","status":"${if (r.method == "GET") "cancelled" else "confirmed"}","updated":"$updated"}"""))
            }
            val ob = Outbox(MemStorage(), f.send, label = { _, _, _ -> "Pillen" })
            ob.request("google", req("POST", "calendars/c/events", """{"id":"$id","status":"confirmed","summary":"Pillen"}"""))
            online = true
            assertEquals(0, ob.flush().remaining)
            assertEquals("$id $minutes", back, "PATCH" in methods)
        }
    }

    @Test
    fun `flush - a Google insert already made (409) and since deleted in Google is reported gone`() = runBlocking {
        var online = false
        val f = FakeSend { _, r, _ -> if (!online) offline else if (r.method == "POST") OutboxResponse(409, json("{}")) else OutboxResponse(404, json("{}")) }
        val ob = Outbox(MemStorage(), f.send, label = { _, _, _ -> "Test" })
        ob.request("google", req("POST", "calendars/c/events", """{"summary":"Test"}"""))
        online = true
        val r = ob.flush()
        assertEquals(listOf(OutboxItem("google", "Test")), r.gone)
        assertEquals(0, r.remaining)
    }

    @Test
    fun `flush - no answer to the patch after a 409 keeps the write for the next try`() = runBlocking {
        var answer: (OutboxRequest) -> OutboxResponse = { offline }
        val f = FakeSend { _, r, _ -> answer(r) }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("google", req("POST", "calendars/c/events", """{"summary":"Test"}"""))
        answer = { r -> if (r.method == "POST") OutboxResponse(409, json("{}")) else offline }
        assertEquals(1, ob.flush().remaining)
        answer = { r -> if (r.method == "POST") OutboxResponse(409, json("{}")) else ok("""{"id":"x"}""") }
        val r = ob.flush()
        assertEquals(1, r.sent)
        assertEquals(0, r.remaining)
    }

    @Test
    fun `targets - which items have a queued write`() = runBlocking {
        val f = FakeSend { _, _, _ -> offline }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("google", req("DELETE", "calendars/c/events/e1"))
        ob.request("google", req("POST", "calendars/c/events/e2/move", query = mapOf("destination" to "d")))
        assertEquals(listOf("e1" to "delete", "e2" to "update"), ob.targets("google").toList())
    }

    @Test
    fun `an event that sits in two calendars - a waiting change to one copy leaves the other as loaded`() = runBlocking {
        // An invitation between two accounts of one person: Google gives both copies the same id.
        data class Ev(val cal: String, val id: String, val v: Int) {
            val key get() = "$cal|$id"
        }
        val ob = Outbox(MemStorage(), FakeSend { _, _, _ -> offline }.send)
        ob.request("google", req("PATCH", "calendars/work%40x.be/events/e1", """{"summary":"x"}"""))
        assertEquals(mapOf("work@x.be|e1" to "update"), ob.eventTargets())
        val loaded = listOf(Ev("work@x.be", "e1", 1), Ev("home@x.be", "e1", 1), Ev("home@x.be", "e2", 1))
        val local = listOf(Ev("work@x.be", "e1", 2), Ev("home@x.be", "e1", 1), Ev("home@x.be", "e2", 1))
        assertEquals(
            listOf(Ev("work@x.be", "e1", 2), Ev("home@x.be", "e1", 1), Ev("home@x.be", "e2", 1)),
            Outbox.keepLocal(loaded, local, ob.eventTargets()) { it.key },
        )
        // Deleted in one calendar: the other calendar's copy stays.
        ob.request("google", req("DELETE", "calendars/work%40x.be/events/e1"))
        assertEquals(listOf(Ev("home@x.be", "e1", 1), Ev("home@x.be", "e2", 1)), Outbox.keepLocal(loaded, local.drop(1), ob.eventTargets()) { it.key })
    }

    @Test
    fun `event targets - a waiting move shows the event in the calendar it goes to only`() = runBlocking {
        data class Ev(val cal: String, val id: String) {
            val key get() = "$cal|$id"
        }
        val ob = Outbox(MemStorage(), FakeSend { _, _, _ -> offline }.send)
        ob.request("google", req("POST", "calendars/a/events/e2/move", query = mapOf("destination" to "b")))
        ob.request("google", req("POST", "calendars/a/events", """{"id":"new1","summary":"x"}"""))
        ob.request("notion", req("PATCH", "pages/p1", """{"properties":{}}"""))
        assertEquals(mapOf("a|e2" to "delete", "b|e2" to "update", "a|new1" to "create"), ob.eventTargets())
        // Google still has it in the calendar it leaves; this phone already shows it in the other.
        val out = Outbox.keepLocal(listOf(Ev("a", "e2"), Ev("a", "e3")), listOf(Ev("b", "e2"), Ev("a", "e3"), Ev("a", "new1")), ob.eventTargets()) { it.key }
        assertEquals(listOf(Ev("a", "e3"), Ev("b", "e2"), Ev("a", "new1")), out)
        // Changed again where it is now, then moved back.
        ob.request("google", req("PATCH", "calendars/b/events/e2", """{"summary":"y"}"""))
        assertEquals("update", ob.eventTargets()["b|e2"])
        ob.request("google", req("POST", "calendars/b/events/e2/move", query = mapOf("destination" to "a")))
        assertEquals("update", ob.eventTargets()["a|e2"])
        assertEquals("delete", ob.eventTargets()["b|e2"])
    }

    // ------------------------------------------------------------ Android only

    @Test
    fun `route - full URLs map to a service, path and query`() {
        val bases = mapOf("google" to "https://www.googleapis.com/calendar/v3", "gtasks" to "https://www.googleapis.com/tasks/v1")
        val (service, r) = Outbox.route(bases, "https://www.googleapis.com/calendar/v3/calendars/me%40x.be/events/e1?sendUpdates=none")!!
        assertEquals("google", service)
        assertEquals("calendars/me%40x.be/events/e1", r.path)
        assertEquals(mapOf("sendUpdates" to "none"), r.query)
        assertEquals("gtasks", Outbox.route(bases, "https://www.googleapis.com/tasks/v1/lists/l/tasks")!!.first)
        assertNull(Outbox.route(bases, "https://planner.wim.to/sync/settings"))
        assertEquals(
            "https://www.googleapis.com/calendar/v3/calendars/b%40x.be/events?sendUpdates=all",
            Outbox.urlOf(bases.getValue("google"), OutboxRequest("POST", "calendars/b%40x.be/events", mapOf("sendUpdates" to "all"))),
        )
        assertEquals("me@x.be", Outbox.calendarOf(Outbox.describe("google", OutboxRequest("PATCH", r.path))!!))
    }

    @Test
    fun `route - only writes to items go through the queue`() {
        val ob = Outbox(MemStorage(), { _, _ -> offline }, bases = mapOf("notion" to "https://api.notion.com/v1"))
        assertNull(ob.route("GET", "https://api.notion.com/v1/pages/p", null))
        assertNull(ob.route("POST", "https://api.notion.com/v1/databases/d/query", null))
        assertNotNull(ob.route("PATCH", "https://api.notion.com/v1/pages/p", json("{}")))
    }

    @Test
    fun `answers tell online from offline`() {
        val ob = Outbox(MemStorage(), { _, _ -> offline })
        assertFalse(ob.offline.value)
        ob.answered(false)
        assertTrue(ob.offline.value)
        ob.answered(true)
        assertFalse(ob.offline.value)
    }

    @Test
    fun `a stop of a timer started offline goes into its create`() = runBlocking {
        val ob = Outbox(MemStorage(), { _, _ -> offline })
        val made = ob.request("notion", req("POST", "pages", """{"properties":{"Status":{"status":{"name":"Bezig"}}}}"""))
        val id = (made.data as JsonObject).s("id")!!
        val stop = ob.request("notion", req("PATCH", "pages/$id", """{"properties":{"Status":{"status":{"name":"Klaar"}}}}"""))
        assertEquals(200, stop.status)
        assertEquals(1, ob.count())
        assertEquals("Klaar", (ob.list()[0].req.body as JsonObject).o("properties").o("Status").o("status").s("name"))
        assertEquals(mapOf(id to "create"), ob.targets("notion"))
    }

    @Test
    fun `nothing is merged into the write being sent`() = runBlocking {
        lateinit var ob: Outbox
        var online = false
        var during: OutboxResponse? = null
        val f = FakeSend { _, r, _ ->
            when {
                !online -> offline
                r.method == "GET" -> ok("{}")
                else -> {
                    // A change made while the first one is on its way.
                    if (during == null) during = runBlocking { ob.request("clickup", req("PUT", "task/1", """{"name":"b"}""")) }
                    ok("""{"id":"1","date_updated":"0"}""")
                }
            }
        }
        ob = Outbox(MemStorage(), f.send)
        ob.request("clickup", req("PUT", "task/1", """{"name":"a"}"""))
        online = true
        val r = ob.flush()
        assertTrue(during!!.queued)
        // The second change was queued on its own and sent in the same run.
        assertEquals(2, r.sent)
        // The first "a" is the try that got no answer.
        assertEquals(listOf("a", "a", "b"), f.calls.filter { it.req.method == "PUT" }.map { (it.req.body as JsonObject).s("name") })
    }

    @Test
    fun `keep local - a refresh never undoes a waiting change`() {
        data class Item(val id: String, val v: Int)
        val loaded = listOf(Item("a", 1), Item("b", 1), Item("c", 1))
        val local = listOf(Item("a", 2), Item("c", 2), Item("local-x", 2))
        val out = Outbox.keepLocal(loaded, local, mapOf("a" to "update", "b" to "delete", "local-x" to "create")) { it.id }
        assertEquals(listOf(Item("a", 2), Item("c", 1), Item("local-x", 2)), out)
        assertEquals(loaded, Outbox.keepLocal(loaded, local, emptyMap()) { it.id })
    }

    @Test
    fun `notion title of a page body`() {
        assertEquals("Hi", Outbox.notionTitle(json("""{"properties":{"Name":{"title":[{"text":{"content":"Hi"}}]}}}""")))
        assertNull(Outbox.notionTitle(json("""{"properties":{}}""")))
    }

    @Test
    fun `refusal messages as the services word them`() {
        assertEquals("a", Outbox.errorOf(json("""{"error":{"message":"a"}}""")))
        assertEquals("b", Outbox.errorOf(json("""{"message":"b"}""")))
        assertEquals("c", Outbox.errorOf(json("""{"err":"c"}""")))
        assertEquals("d", Outbox.errorOf(json("""{"error":"d"}""")))
        assertNull(Outbox.errorOf(null as JsonElement?))
    }

    @Test
    fun `flush - one account that can't send does not hold up another account of the service`() = runBlocking {
        var online = false
        val f = FakeSend { _, req, _ -> if (!online || req.acct == "a0000000001") offline else ok("""{"id":"x"}""") }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("notion", req("PATCH", "pages/p1", """{"properties":{}}""").copy(acct = "a0000000001"))
        ob.request("notion", req("PATCH", "pages/p2", """{"properties":{}}""").copy(acct = "a0000000002"))
        ob.request("notion", req("PATCH", "pages/p3", """{"properties":{}}""").copy(acct = "a0000000001"))
        assertEquals(3, ob.count())
        online = true
        val r = ob.flush()
        assertEquals(1, r.sent)
        assertEquals(listOf("pages/p1", "pages/p3"), ob.list().map { it.req.path })
    }

    @Test
    fun `a write only queues behind waiting writes of its own account`() = runBlocking {
        val f = FakeSend { _, req, _ -> if (req.acct == "a0000000001") offline else ok("""{"id":"x"}""") }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("notion", req("PATCH", "pages/p1", """{"properties":{}}""").copy(acct = "a0000000001"))
        val other = ob.request("notion", req("PATCH", "pages/p2", """{"properties":{}}""").copy(acct = "a0000000002"))
        assertFalse(other.queued)
        assertEquals(1, ob.count())
    }

    @Test
    fun `flush - a write of an account that is gone is dropped and reported`() = runBlocking {
        var online = false
        val f = FakeSend { _, _, _ -> if (online) ok("""{"id":"x"}""") else offline }
        val ob = Outbox(MemStorage(), f.send, label = { _, _, _ -> "Taak" })
        ob.request("clickup", req("PUT", "task/t1", """{"name":"a"}""").copy(acct = "a0000000001"))
        ob.request("clickup", req("PUT", "task/t2", """{"name":"b"}""").copy(acct = "a0000000002"))
        online = true
        ob.accountExists = { _, acct, _ -> acct != "a0000000001" }
        val sentBefore = f.calls.size
        val r = ob.flush()
        assertEquals(listOf(OutboxFailure("clickup", "Taak", Outbox.NO_ACCOUNT)), r.failed)
        assertEquals(1, r.sent)
        assertEquals(0, r.remaining)
        assertTrue(f.calls.drop(sentBefore).none { it.req.acct == "a0000000001" })
    }

    @Test
    fun `flush - a write made as one person is not sent as the next one under the same id`() = runBlocking {
        var online = false
        var person = "a@example.com"
        val f = FakeSend { _, _, _ -> if (online) ok("""{"id":"x"}""") else offline }
        val ob = Outbox(MemStorage(), f.send, label = { _, _, _ -> "Taak" })
        ob.accountWho = { _, _ -> person }
        ob.accountExists = { _, _, who -> who == null || who == person }
        ob.request("clickup", req("PUT", "task/t1", """{"name":"a"}"""))
        online = true
        person = "b@example.com"
        val before = f.calls.size
        assertEquals(listOf(OutboxFailure("clickup", "Taak", Outbox.NO_ACCOUNT)), ob.flush().failed)
        assertEquals(before, f.calls.size)
    }

    @Test
    fun `Google's 403 for too many calls waits, another 403 is a refusal`() = runBlocking {
        val rate = OutboxResponse(403, json("""{"error":{"code":403,"message":"Rate Limit Exceeded","errors":[{"domain":"usageLimits","reason":"rateLimitExceeded"}]}}"""))
        val user = OutboxResponse(403, json("""{"error":{"errors":[{"reason":"userRateLimitExceeded"}]}}"""))
        val forbidden = OutboxResponse(403, json("""{"error":{"message":"Forbidden","errors":[{"reason":"forbidden"}]}}"""))
        assertTrue(Outbox.isTransient("google", rate))
        assertTrue(Outbox.isTransient("gtasks", user))
        assertFalse(Outbox.isTransient("google", forbidden))
        assertFalse(Outbox.isTransient("notion", rate))
        assertTrue(Outbox.isTransient("notion", OutboxResponse(429)))

        var answer = offline
        val f = FakeSend { _, _, _ -> answer }
        val ob = Outbox(MemStorage(), f.send)
        ob.request("google", req("PATCH", "calendars/c/events/e", """{"summary":"x"}"""))
        answer = rate
        assertEquals(1, ob.flush().remaining)
        answer = forbidden
        val r = ob.flush()
        assertEquals("Forbidden", r.failed.single().error)
        assertEquals(0, r.remaining)
    }

    @Test
    fun `a whole event written under its own id replaces the changes to it that wait`() = runBlocking {
        val ob = Outbox(MemStorage(), FakeSend { _, _, _ -> offline }.send)
        ob.request("google", req("DELETE", "calendars/c/events/e"))
        ob.request("google", req("PATCH", "calendars/c/events/e", """{"status":"confirmed"}"""))
        ob.request("google", req("PATCH", "calendars/c/events/other", """{"summary":"y"}"""))
        ob.request("google", req("POST", "calendars/c/events", """{"id":"e","summary":"x"}"""))
        assertEquals(mapOf("e" to "create", "other" to "update"), ob.targets("google"))
        assertEquals(3, ob.count())
    }

    @Test
    fun `clear empties the queue and its file`() = runBlocking {
        val storage = MemStorage()
        val ob = Outbox(storage, FakeSend { _, _, _ -> offline }.send)
        ob.request("notion", req("PATCH", "pages/p", """{"properties":{}}"""))
        assertEquals(1, storage.ops())
        ob.clear()
        assertEquals(0, ob.count())
        assertEquals(0, ob.waiting.value)
        assertNull(storage.text)
    }

    @Test
    fun `a write whose screen closes while it is on its way is still queued when no answer comes`() = runBlocking {
        val answer = kotlinx.coroutines.CompletableDeferred<OutboxResponse>()
        val ob = Outbox(MemStorage(), { _, _ -> answer.await() })
        val asking = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { ob.request("google", req("PATCH", "calendars/c/events/e1", """{"summary":"x"}""")) }
        asking.cancel()
        kotlinx.coroutines.yield()
        answer.complete(offline)
        asking.join()
        assertEquals(1, ob.count())
    }

    /** A meeting two accounts of one person are invited to: one id, a copy in each calendar (audit round 5, 2026-12-23). */
    @Test
    fun `one meeting in two calendars is two items`() = runBlocking {
        val storage = MemStorage()
        val ob = Outbox(storage, FakeSend { _, _, _ -> offline }.send)
        fun ops() = PlannerJson.decodeFromString(OutboxState.serializer(), storage.text!!).ops
        ob.request("google", req("PATCH", "calendars/a/events/e1", """{"summary":"In A"}"""))
        ob.request("google", req("PATCH", "calendars/b/events/e1", """{"location":"In B"}"""))
        assertEquals(listOf("""{"summary":"In A"}""", """{"location":"In B"}"""), ops().map { it.req.body.toString() })
        ob.request("google", req("PATCH", "calendars/a/events/e1", """{"summary":"Again"}"""))
        assertEquals(listOf("""{"summary":"Again"}""", """{"location":"In B"}"""), ops().map { it.req.body.toString() })
        ob.request("google", req("DELETE", "calendars/b/events/e1"))
        assertEquals(mapOf("a|e1" to "update", "b|e1" to "delete"), ob.eventTargets())
    }

    @Test
    fun `a moved event stays one item`() = runBlocking {
        val ob = Outbox(MemStorage(), FakeSend { _, _, _ -> offline }.send)
        ob.request("google", req("PATCH", "calendars/a/events/e1", """{"summary":"x"}"""))
        ob.request("google", req("POST", "calendars/a/events/e1/move", query = mapOf("destination" to "b")))
        assertEquals(mapOf("a|e1" to "delete", "b|e1" to "update"), ob.eventTargets())
        ob.request("google", req("DELETE", "calendars/b/events/e1"))
        assertEquals("delete", ob.eventTargets()["b|e1"])
    }

    @Test
    fun `a change made here to one copy of a meeting says nothing about the other copy`() = runBlocking {
        for (writeToA in listOf(false, true)) {
            var online = true
            // Somebody else changed copy b after the delete was asked for; copy a was written here even later.
            val f = FakeSend { _, r, _ ->
                if (!online) offline else ok("""{"id":"e1","summary":"x","updated":"${iso(if ("calendars/b/" in r.path) 500_000 else 900_000)}"}""")
            }
            val ob = Outbox(MemStorage(), f.send, now = { 1000 })
            if (writeToA) ob.request("google", req("PATCH", "calendars/a/events/e1", """{"summary":"In A"}"""))
            online = false
            ob.request("google", req("DELETE", "calendars/b/events/e1"))
            online = true
            f.calls.clear()
            assertEquals(1, ob.flush().conflicts.size)
            assertEquals(0, f.calls.count { it.req.method == "DELETE" })
        }
    }

    @Test
    fun `what somebody else changed before an offline move still holds after it`() = runBlocking {
        var online = false
        val f = FakeSend { _, r, _ ->
            when {
                !online -> offline
                r.method == "GET" -> ok("""{"id":"e1","summary":"Theirs","updated":"${iso(if ("calendars/a/" in r.path) 500_000 else 900_000)}"}""")
                else -> ok("""{"id":"e1","summary":"Theirs","updated":"${iso(900_000)}"}""")
            }
        }
        val ob = Outbox(MemStorage(), f.send, now = { 1000 })
        ob.request("google", req("POST", "calendars/a/events/e1/move", query = mapOf("destination" to "b")))
        ob.request("google", req("PATCH", "calendars/b/events/e1", """{"summary":"Mine"}"""))
        online = true
        f.calls.clear()
        assertEquals(1, ob.flush().conflicts.size)
        assertEquals(0, f.calls.count { it.req.method == "PATCH" })
    }
}
