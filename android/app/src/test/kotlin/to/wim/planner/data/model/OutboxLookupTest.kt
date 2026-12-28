package to.wim.planner.data.model

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** A create whose answer was lost is never made twice. The same scenarios as windows/src/lib/outbox.test.js. */
class OutboxLookupTest {
    private class MemStorage : OutboxStorage {
        var text: String? = null

        override fun load(): String? = text

        override fun save(text: String?) {
            this.text = text
        }
    }

    private fun json(text: String): JsonObject = PlannerJson.parseToJsonElement(text).jsonObject

    /** Notion, whose answers can get lost after it did the work ([lose]), or that is not reached at all ([down]). */
    private inner class Notion {
        var lose = false
        var down = false
        var refuse: OutboxResponse? = null
        var t = Instant.parse("2026-12-22T10:00:20Z").toEpochMilli()
        val pages = mutableListOf<JsonObject>()

        private fun minute() = Instant.ofEpochMilli(Math.floorDiv(t, 60_000L) * 60_000L).toString()

        fun live() = pages.count { it["archived"] != JsonPrimitive(true) }

        suspend fun send(req: OutboxRequest): OutboxResponse {
            if (down) return OutboxResponse(0)
            refuse?.let { return it }
            val body = req.body as? JsonObject
            val data = if (req.path == "pages") {
                JsonObject(
                    mapOf("id" to JsonPrimitive("page-${pages.size + 1}"), "archived" to JsonPrimitive(false), "created_time" to JsonPrimitive(minute()), "last_edited_time" to JsonPrimitive(minute()), "properties" to Outbox.readProperties(body.o("properties"))),
                ).also { pages += it }
            } else if (req.path.endsWith("/query")) {
                val times = body.o("filter").a("and").map { Instant.parse(((it as JsonObject).o("created_time")!!.values.first() as JsonPrimitive).content) }
                JsonObject(mapOf("results" to JsonArray(pages.filter { it["archived"] != JsonPrimitive(true) && Instant.parse(it.s("created_time")) in times[0]..times[1] }), "has_more" to JsonPrimitive(false)))
            } else {
                val i = pages.indexOfFirst { req.path == "pages/${it.s("id")}" }
                if (i < 0) return OutboxResponse(404)
                if (req.method == "PATCH") {
                    val props = JsonObject(pages[i].o("properties").orEmpty() + Outbox.readProperties(body.o("properties")))
                    pages[i] = JsonObject(pages[i] + body!!.filterKeys { it == "archived" } + mapOf("last_edited_time" to JsonPrimitive(minute()), "properties" to props))
                }
                pages[i]
            }
            return if (lose) OutboxResponse(0) else OutboxResponse(200, data)
        }

        fun outbox(storage: OutboxStorage = MemStorage(), onRemap: (String, String) -> Unit = { _, _ -> }) =
            Outbox(storage, { _, r -> send(r) }, onRemap = { a, b, _, _ -> onRemap(a, b) }, now = { t }, pause = { t += it })
    }

    private fun newPage(name: String) = OutboxRequest(
        "POST",
        "pages",
        body = json("""{"parent":{"database_id":"db"},"properties":{"Name":{"title":[{"text":{"content":"$name"}}]},"Datum":{"date":{"start":"2026-12-22T11:00:00+01:00"}}}}"""),
    )

    private fun patch(id: String?, body: String) = OutboxRequest("PATCH", "pages/$id", body = json(body))

    private fun idOf(res: OutboxResponse) = (res.data as JsonObject).s("id")

    @Test
    fun `a page whose answer got lost is found again, its later changes are written`() = runBlocking {
        val n = Notion()
        val remaps = mutableListOf<Pair<String, String>>()
        val ob = n.outbox { a, b -> remaps += a to b }
        n.lose = true
        val id = idOf(ob.request("notion", newPage("Taak")))
        ob.request("notion", patch(id, """{"properties":{"Status":{"status":{"name":"Klaar"}}}}"""))
        n.lose = false
        n.t += 3 * 3_600_000L
        val r = ob.flush()
        assertEquals(listOf(1, 0, 0, 0), listOf(r.sent, r.conflicts.size, r.failed.size, r.remaining))
        assertEquals(1, n.pages.size)
        assertEquals("Klaar", n.pages[0].o("properties").o("Status").o("status").s("name"))
        assertEquals(listOf(id to "page-1"), remaps)
    }

    @Test
    fun `a page that never arrived is made once`() = runBlocking {
        val n = Notion()
        val ob = n.outbox()
        n.down = true
        ob.request("notion", newPage("Taak"))
        ob.flush()
        n.down = false
        val r = ob.flush()
        assertEquals(listOf(1, 0, 1), listOf(r.sent, r.remaining, n.pages.size))
    }

    @Test
    fun `the app is stopped between sending a page and its answer - still one page`() = runBlocking {
        val n = Notion()
        val storage = MemStorage()
        n.down = true
        n.outbox(storage).request("notion", newPage("Taak"))
        n.down = false
        val never = CompletableDeferred<OutboxResponse>()
        val stopped = Outbox(storage, { _, r -> val res = n.send(r); if (r.path == "pages") never.await() else res }, now = { n.t }, pause = { n.t += it })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { stopped.flush() }
        assertEquals(1, n.pages.size)
        val kept = storage.text
        job.cancel()
        n.t += 600_000L
        val r = n.outbox(MemStorage().apply { text = kept }).flush()
        assertEquals(listOf(1, 0, 1), listOf(r.sent, r.remaining, n.pages.size))
    }

    @Test
    fun `pages with the same content stay separate pages`() = runBlocking {
        val n = Notion()
        val ob = n.outbox()
        ob.request("notion", newPage("Taak"))
        n.down = true
        ob.request("notion", newPage("Taak"))
        ob.request("notion", newPage("Taak"))
        n.down = false
        ob.flush()
        assertEquals(3, n.pages.size)
    }

    @Test
    fun `a page made and deleted offline - deleted when it had arrived, never made when not`() = runBlocking {
        for (arrived in listOf(true, false)) {
            val n = Notion()
            val ob = n.outbox()
            if (arrived) n.lose = true else n.down = true
            val id = idOf(ob.request("notion", newPage("Taak")))
            ob.request("notion", patch(id, """{"archived":true}"""))
            assertEquals(mapOf(id to "delete"), ob.targets("notion"))
            n.lose = false
            n.down = false
            val r = ob.flush()
            assertEquals(listOf(0, 0, 0, if (arrived) 1 else 0), listOf(r.failed.size, r.remaining, n.live(), n.pages.size))
        }
    }

    @Test
    fun `time tracked on a task that was made and deleted offline is kept, without the task`() = runBlocking {
        for (tried in listOf(false, true)) {
            val n = Notion()
            val ob = n.outbox()
            n.down = true
            // Behind a write that waits, so the create itself was never sent.
            if (!tried) ob.request("notion", newPage("Eerst"))
            val id = idOf(ob.request("notion", newPage("Taak")))
            ob.request("notion", OutboxRequest("POST", "pages", body = json("""{"parent":{"database_id":"time"},"properties":{"Name":{"title":[{"text":{"content":"Werk"}}]},"Task":{"relation":[{"id":"$id"}]}}}""")))
            ob.request("notion", patch(id, """{"archived":true}"""))
            n.down = false
            val r = ob.flush()
            assertEquals(listOf(0, 0), listOf(r.failed.size, r.remaining))
            assertEquals(false, n.pages.toString().contains(id!!))
            assertEquals(1, n.pages.count { it.toString().contains("Werk") })
        }
    }

    @Test
    fun `undo of deleting a page that may have arrived keeps it`() = runBlocking {
        val n = Notion()
        val ob = n.outbox()
        n.lose = true
        val id = idOf(ob.request("notion", newPage("Taak")))
        ob.request("notion", patch(id, """{"archived":true}"""))
        ob.request("notion", patch(id, """{"archived":false}"""))
        n.lose = false
        ob.flush()
        assertEquals(listOf(1, 1, 0), listOf(n.live(), n.pages.size, ob.count()))
    }

    @Test
    fun `no answer to the lookup keeps the page waiting, too many calls is not a lost answer`() = runBlocking {
        val n = Notion()
        val ob = n.outbox()
        n.lose = true
        ob.request("notion", newPage("Taak"))
        assertEquals(1, ob.flush().remaining)
        n.lose = false
        ob.flush()
        assertEquals(1, n.pages.size)

        val m = Notion()
        val other = m.outbox()
        m.down = true
        other.request("notion", newPage("Nieuw"))
        assertTrue(other.list()[0].tried != null)
        m.down = false
        val limited = Outbox(MemStorage(), { _, r -> if (r.path == "pages") OutboxResponse(if (m.pages.isEmpty() && !m.lose) 0 else 429) else OutboxResponse(200, json("""{"results":[]}""")) }, pause = { })
        limited.request("notion", newPage("Nieuw"))
        m.lose = true
        limited.flush()
        assertNull(limited.list()[0].tried)
    }

    @Test
    fun `signing out while a page is looked for - nothing of it is sent or shown afterwards`() = runBlocking {
        val n = Notion()
        val remaps = mutableListOf<String>()
        var ob: Outbox? = null
        ob = Outbox(MemStorage(), { _, r -> n.send(r).also { if (r.path.endsWith("/query")) ob!!.clear() } }, onRemap = { a, _, _, _ -> remaps += a }, now = { n.t }, pause = { })
        n.lose = true
        ob.request("notion", newPage("Taak"))
        n.lose = false
        ob.flush()
        assertEquals(listOf(0, 1, 0), listOf(remaps.size, n.pages.size, ob.count()))
    }

    @Test
    fun `an event made without an answer and then deleted or moved - gone, or in one calendar only`() = runBlocking {
        suspend fun run(after: (String?) -> OutboxRequest): List<Int> {
            var up = false
            // The first insert arrives, its answer is lost.
            val cals = mapOf("a" to mutableSetOf<String>(), "b" to mutableSetOf())
            val ob = Outbox(MemStorage(), { _, r ->
                val parts = r.path.split("/")
                val cal = cals.getValue(parts[1])
                val id = parts.getOrNull(3) ?: (r.body as JsonObject).s("id")!!
                val status = when {
                    !up && parts.size > 3 -> 0
                    parts.size > 4 -> 200.also { cal -= id; cals.getValue(r.query.getValue("destination")) += id }
                    r.method == "POST" -> if (cal.add(id)) 200 else 409
                    id !in cal -> 404
                    else -> 200.also { if (r.method == "DELETE") cal -= id }
                }
                if (up) OutboxResponse(status, json("""{"id":"$id","updated":"1970-01-01T00:00:00Z"}""")) else OutboxResponse(0)
            })
            val id = idOf(ob.request("google", OutboxRequest("POST", "calendars/a/events", body = json("""{"summary":"X"}"""))))
            ob.request("google", after(id))
            up = true
            val r = ob.flush()
            return listOf(cals.getValue("a").size, cals.getValue("b").size, r.remaining, r.failed.size)
        }
        assertEquals(listOf(0, 0, 0, 0), run { OutboxRequest("DELETE", "calendars/a/events/$it") })
        assertEquals(listOf(0, 1, 0, 0), run { OutboxRequest("POST", "calendars/a/events/$it/move", mapOf("destination" to "b")) })
    }

    @Test
    fun `lookups - the items made around the try, with the account of the create`() {
        val at = Instant.parse("2026-12-22T10:00:00Z").toEpochMilli()
        val q = OutboxLookup.request("notion", newPage("x").copy(acct = "a0123456789"), at)!!
        assertEquals("databases/db/query", q.path)
        assertEquals("a0123456789", q.acct)
        assertEquals(
            listOf("""{"on_or_after":"2026-12-22T09:58:00Z"}""", """{"on_or_before":"2026-12-22T10:05:00Z"}"""),
            (q.body as JsonObject).o("filter").a("and").map { (it as JsonObject)["created_time"].toString() },
        )
        assertNull(OutboxLookup.request("notion", OutboxRequest("POST", "pages", body = json("""{"parent":{"page_id":"p"}}""")), at))
        val c = OutboxLookup.request("clickup", OutboxRequest("POST", "list/9/task"), at)!!
        assertEquals(listOf("list/9/task", "${at - 120_000}", "true"), listOf(c.path, c.query["date_created_gt"], c.query["include_closed"]))
        assertEquals("2026-12-22T09:58:00Z", OutboxLookup.request("gtasks", OutboxRequest("POST", "lists/l/tasks"), at)!!.query["updatedMin"])
        assertEquals("1", OutboxLookup.next("clickup", c, json("""{"last_page":false}"""))!!.query["page"])
        assertNull(OutboxLookup.next("clickup", c, json("""{"last_page":true}""")))
    }

    @Test
    fun `made from - everything written has to match`() {
        val item = """{"id":"p","properties":{"Name":{"type":"title","title":[{"plain_text":"Ta"},{"plain_text":"ak"}]},"Rel":{"relation":[{"id":"ab-cd"}]},"D":{"date":{"start":"2026-12-22","end":null}},"S":{"status":{"id":"1","name":"Bezig"}}}}"""
        fun made(d: String = """{"start":"2026-12-22"}""", s: String = "Bezig", of: String = item) = OutboxLookup.isMadeFrom(
            "notion",
            json("""{"properties":{"Name":{"title":[{"text":{"content":"Taak"}}]},"Rel":{"relation":[{"id":"abcd"}]},"D":{"date":$d},"S":{"status":{"name":"$s"}}}}"""),
            json(of),
        )
        assertTrue(made())
        assertFalse(made(d = """{"start":"2026-12-22T10:00:00Z"}"""))
        assertFalse(made(d = "null"))
        assertFalse(made(s = "Klaar"))
        assertFalse(made(of = item.replaceFirst("{", """{"archived":true,""")))
        fun task(service: String, body: String, it: String) = OutboxLookup.isMadeFrom(service, json(body), json(it))
        assertTrue(task("clickup", """{"name":"n ","due_date":1000}""", """{"id":"t","name":"n","due_date":"15000000"}"""))
        assertFalse(task("clickup", """{"name":"n","due_date":1000,"due_date_time":true}""", """{"id":"t","name":"n","due_date":"15000000"}"""))
        assertFalse(task("clickup", """{"name":"n"}""", """{"id":"t","name":"n","due_date":"1"}"""))
        assertTrue(task("gtasks", """{"title":"n","due":"2026-12-22T00:00:00.000Z"}""", """{"id":"t","title":"n","due":"2026-12-22T00:00:00.000Z","status":"needsAction"}"""))
        assertFalse(task("gtasks", """{"title":"n"}""", """{"id":"t","title":"n","status":"completed"}"""))
    }

    @Test
    fun `times match to the minute - Notion drops the seconds of a timer`() {
        fun made(start: String) = OutboxLookup.isMadeFrom(
            "notion",
            json("""{"properties":{"D":{"date":{"start":"2026-12-22T11:00:37+01:00"}}}}"""),
            json("""{"id":"p","properties":{"D":{"type":"date","date":{"start":"$start","end":null}}}}"""),
        )
        assertTrue(made("2026-12-22T11:00:00.000+01:00"))
        assertFalse(made("2026-12-22T11:02:00.000+01:00"))
        assertFalse(made("2026-12-22"))
    }

    @Test
    fun `an older change without an answer never ends up over a newer one of the same item`() = runBlocking {
        var start = "09:00"
        var updated = 1000L
        var t = 2000L
        val hung = CompletableDeferred<OutboxResponse>()
        val ob = Outbox(MemStorage(), { _, r ->
            val to = (r.body as? JsonObject).s("start")
            if (to == "10:00" && !hung.isCompleted) {
                hung.await()
            } else {
                if (to != null) { start = to; updated = t }
                OutboxResponse(200, json("""{"id":"e1","start":"$start","updated":"${Instant.ofEpochMilli(updated)}"}"""))
            }
        }, now = { t })
        fun move(id: String, to: String) = OutboxRequest("PATCH", "calendars/c/events/$id", body = json("""{"start":"$to"}"""))
        val first = launch(start = CoroutineStart.UNDISPATCHED) { ob.request("google", move("e1", "10:00")) }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { ob.request("google", move("e1", "11:00")) }
        assertEquals("09:00", start)
        t += 30_000L
        hung.complete(OutboxResponse(0))
        first.join()
        second.join()
        assertEquals(1, ob.count())
        t += 1000L
        ob.flush()
        assertEquals("11:00" to 0, start to ob.count())
    }

    @Test
    fun `signing out while a change is sent - nothing is kept or sent for the next account`() = runBlocking {
        val sent = mutableListOf<String?>()
        val hung = CompletableDeferred<OutboxResponse>()
        val ob = Outbox(MemStorage(), { _, r -> sent += (r.body as? JsonObject).s("a"); hung.await() })
        fun patch(a: String) = OutboxRequest("PATCH", "calendars/c/events/e1", body = json("""{"a":"$a"}"""))
        val first = launch(start = CoroutineStart.UNDISPATCHED) { ob.request("google", patch("1")) }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { ob.request("google", patch("2")) }
        ob.clear()
        hung.complete(OutboxResponse(0))
        first.join()
        second.join()
        assertEquals(listOf("1"), sent)
        assertEquals(0, ob.count())
    }

    @Test
    fun `a change that still names the temporary id goes to the page that was made`() = runBlocking {
        val n = Notion()
        val ob = n.outbox()
        n.down = true
        val id = idOf(ob.request("notion", newPage("Taak")))
        n.down = false
        ob.flush()
        assertEquals(200, ob.request("notion", patch(id, """{"properties":{"Status":{"status":{"name":"Klaar"}}}}""")).status)
        assertEquals("Klaar", n.pages[0].o("properties").o("Status").o("status").s("name"))
    }

    @Test
    fun `another entry at the same moment is not what a lost create made (audit 2026-12-23, round 8)`() {
        val body = json("""{"properties":{"Name":{"title":[{"text":{"content":"Mail"}}]},"Date":{"date":{"start":"2026-12-21T11:00:00+01:00"}}}}""")
        fun item(title: String, edited: String) = json("""{"id":"x","created_time":"2026-12-21T10:00:00.000Z","last_edited_time":"2026-12-21T10:$edited:00.000Z","properties":{"Name":{"type":"title","title":[{"plain_text":"$title","text":{"content":"$title"}}]},"Date":{"type":"date","date":{"start":"2026-12-21T11:00:00+01:00"}}}}""")
        assertFalse(OutboxLookup.isLikelyFrom("notion", body, item("Bellen", "00")))
        assertTrue(OutboxLookup.isLikelyFrom("notion", body, item("Mail", "00")))
        assertTrue(OutboxLookup.isLikelyFrom("notion", body, item("Bellen", "20")))
        assertEquals(listOf(listOf("due_date"), listOf("due_date_time")), OutboxFields.withPair(listOf("due_date")))
        assertEquals(listOf(listOf("name")), OutboxFields.withPair(listOf("name")))
    }
}
