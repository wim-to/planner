package to.wim.planner.data.model

import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Answers that get lost after the service did the work, together with changes made on another
 * device: nothing of either is lost, and nothing is there twice (audit 2026-12-22, round 4).
 * The same scenarios as windows/src/lib/outboxLost.test.js.
 */
class OutboxLostTest {
    private class MemStorage(var text: String? = null) : OutboxStorage {
        override fun load(): String? = text

        override fun save(text: String?) {
            this.text = text
        }
    }

    private enum class Lose { BEFORE, AFTER }

    private fun json(text: String): JsonObject = PlannerJson.parseToJsonElement(text).jsonObject

    /** Google and Notion; [lose]: a call that never arrives, or one that is done while its answer is lost. */
    private inner class World {
        var t = Instant.parse("2026-12-21T10:00:00Z").toEpochMilli()
        val items = LinkedHashMap<String, JsonObject>()
        var lose: (String, OutboxRequest) -> Lose? = { _, _ -> null }
        var refusePages = false
        private var made = 0

        fun edit(id: String, more: JsonObject) {
            val now = Instant.ofEpochMilli(t).toString()
            items[id] = JsonObject(items.getValue(id) + more + mapOf("updated" to JsonPrimitive(now), "last_edited_time" to JsonPrimitive(now.take(16) + ":00.000Z")))
        }

        suspend fun send(service: String, req: OutboxRequest): OutboxResponse {
            val l = lose(service, req)
            if (l == Lose.BEFORE) {
                t += 30_000
                return OutboxResponse(0)
            }
            t += 1_000
            val res = if (service == "google") google(req) else notion(req)
            if (l == Lose.AFTER) {
                t += 29_000
                return OutboxResponse(0)
            }
            return res
        }

        private fun google(req: OutboxRequest): OutboxResponse {
            val body = (req.body as? JsonObject) ?: JsonObject(emptyMap())
            if (req.method == "POST") {
                val id = body.s("id")!!
                if (id in items) return OutboxResponse(409, JsonObject(emptyMap()))
                items[id] = body
                edit(id, JsonObject(emptyMap()))
                return OutboxResponse(200, items[id])
            }
            val id = req.path.split("/")[3]
            if (id !in items) return OutboxResponse(404, JsonObject(emptyMap()))
            if (req.method == "PATCH") edit(id, body)
            if (req.method == "DELETE") {
                items.remove(id)
                return OutboxResponse(204)
            }
            return OutboxResponse(200, items[id])
        }

        private fun notion(req: OutboxRequest): OutboxResponse {
            val body = (req.body as? JsonObject) ?: JsonObject(emptyMap())
            if (req.path == "pages") {
                if (refusePages) return OutboxResponse(400, JsonObject(emptyMap()))
                made += 1
                val id = "$made".padStart(32, '0')
                items[id] = JsonObject(mapOf("id" to JsonPrimitive(id), "created_time" to JsonPrimitive(Instant.ofEpochMilli(t).toString().take(16) + ":00.000Z"), "properties" to Outbox.readProperties(body.o("properties"))))
                edit(id, JsonObject(emptyMap()))
                return OutboxResponse(200, items[id])
            }
            if (req.path.endsWith("/query") || req.path == "search") return OutboxResponse(200, JsonObject(mapOf("results" to JsonArray(items.values.filter { "properties" in it }))))
            val id = req.path.split("/")[1]
            if (id !in items) return OutboxResponse(404, JsonObject(emptyMap()))
            if (req.method == "PATCH") edit(id, json("""{"properties":${JsonObject(items.getValue(id).o("properties").orEmpty() + Outbox.readProperties(body.o("properties")))}}"""))
            return OutboxResponse(200, items[id])
        }

        fun outbox(storage: OutboxStorage = MemStorage(), current: (String, OutboxWrite) -> JsonObject? = { _, _ -> null }) =
            Outbox(storage, { s, r -> send(s, r) }, current = current, now = { t }, pause = { t += it })

        fun start(id: String) = items[id].o("start").s("dateTime")
    }

    private val page = "1".padStart(32, '0')
    private val timer = OutboxRequest(
        "POST",
        "pages",
        body = json("""{"parent":{"database_id":"db1"},"properties":{"Name":{"title":[{"text":{"content":"Work"}}]},"Datum":{"date":{"start":"2026-12-21T10:00:00Z"}}}}"""),
    )

    private fun at(h: Int) = """"start":{"dateTime":"2026-12-22T$h:00:00Z"},"end":{"dateTime":"2026-12-22T${h + 1}:00:00Z"}"""

    private fun g(method: String, body: String? = null, id: String? = "e1", query: Map<String, String> = emptyMap()) =
        OutboxRequest(method, "calendars/c/events" + (id?.let { "/$it" } ?: ""), query, body?.let(::json))

    private fun seeded() = World().apply {
        items["e1"] = json("""{"id":"e1","summary":"Old",${at(12)},"updated":"2026-12-21T09:00:00Z"}""")
    }

    private fun idOf(res: OutboxResponse) = (res.data as JsonObject).s("id")!!

    @Test
    fun `an event made with a lost answer keeps the move made on another device`() = runBlocking {
        val w = World()
        val ob = w.outbox()
        w.lose = { _, r -> if (r.method == "POST") Lose.AFTER else null }
        val id = idOf(ob.request("google", g("POST", """{"summary":"Dentist",${at(10)}}""", null)))
        w.lose = { _, _ -> null }
        w.t += 600_000
        w.edit(id, json("{${at(15)}}"))
        w.t += 60_000
        ob.flush()
        assertEquals("2026-12-22T15:00:00Z", w.start(id))
    }

    @Test
    fun `a timer made with a lost answer and stopped on another device is not made again`() = runBlocking {
        val w = World()
        val ob = w.outbox()
        w.lose = { _, r -> if (r.path == "pages") Lose.AFTER else null }
        ob.request("notion", timer)
        w.lose = { _, _ -> null }
        w.t += 600_000
        w.edit(page, json("""{"properties":{"Name":{"title":[{"plain_text":"Better"}]},"Datum":{"date":{"start":"2026-12-21T10:00:00Z","end":"2026-12-21T10:10:00Z"}}}}"""))
        ob.flush()
        assertEquals(1, w.items.size)
    }

    @Test
    fun `an update resent after a lost answer is no change of somebody else, its delete still goes`() = runBlocking {
        val w = seeded()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("PATCH", """{"summary":"New"}"""))
        ob.request("google", g("DELETE"))
        w.t += 60_000
        w.lose = { _, r -> if (r.method == "PATCH") Lose.AFTER else null }
        ob.flush()
        w.lose = { _, _ -> null }
        val r = ob.flush()
        assertTrue(r.conflicts.isEmpty())
        assertFalse("e1" in w.items)
    }

    @Test
    fun `a move elsewhere between two changes here survives`() = runBlocking {
        val w = seeded()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("PATCH", "{${at(11)}}"))
        w.t += 600_000
        w.edit("e1", json("{${at(15)}}"))
        w.t += 600_000
        ob.request("google", g("PATCH", """{"summary":"Renamed"}"""))
        w.lose = { _, _ -> null }
        val r = ob.flush()
        assertEquals(listOf("2026-12-22T15:00:00Z", "Renamed", 1), listOf(w.start("e1"), w.items["e1"].s("summary"), r.conflicts.size))
    }

    @Test
    fun `two devices change different things of one event, both stay`() = runBlocking {
        val w = seeded()
        val ob = w.outbox { _, _ -> json("""{"id":"e1","summary":"Old",${at(12)}}""") }
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("PATCH", """{"summary":"Renamed"}"""))
        w.t += 600_000
        w.edit("e1", json("{${at(15)}}"))
        w.lose = { _, _ -> null }
        val r = ob.flush()
        assertEquals(listOf(1, 0, "Renamed", "2026-12-22T15:00:00Z"), listOf(r.sent, r.conflicts.size, w.items["e1"].s("summary"), w.start("e1")))
    }

    @Test
    fun `deleted and brought back offline keeps a move made elsewhere`() = runBlocking {
        val w = seeded()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("DELETE"))
        ob.request("google", g("POST", """{"id":"e1","summary":"Old",${at(12)}}""", null))
        w.t += 600_000
        w.edit("e1", json("{${at(15)}}"))
        w.lose = { _, _ -> null }
        ob.flush()
        assertEquals("2026-12-22T15:00:00Z", w.start("e1"))
    }

    @Test
    fun `made with no answer, deleted and brought back is made after all`() = runBlocking {
        val w = World()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        val id = idOf(ob.request("google", g("POST", """{"summary":"New","recurrence":["RRULE:FREQ=DAILY"],${at(12)}}""", null)))
        ob.request("google", g("DELETE", id = id))
        ob.request("google", g("POST", """{"id":"$id","summary":"New","status":"confirmed",${at(12)}}""", null))
        w.lose = { _, _ -> null }
        val r = ob.flush()
        assertEquals(listOf(0, 0, "New"), listOf(r.remaining, r.conflicts.size, w.items[id].s("summary")))
        assertTrue("the repeat is kept", "recurrence" in w.items.getValue(id))
    }

    @Test
    fun `a server error after the page was made waits instead of failing`() = runBlocking<Unit> {
        listOf(502, 408, 520, 524).forEach { lostAnswer(it) }
    }

    private suspend fun lostAnswer(status: Int) {
        val w = World()
        var first = true
        val ob = Outbox(MemStorage(), { s, r ->
            val a = w.send(s, r)
            if (first && r.path == "pages") OutboxResponse(status).also { first = false } else a
        }, now = { w.t }, pause = { w.t += it })
        assertEquals(200, ob.request("notion", timer).status)
        ob.flush()
        assertEquals(1, w.items.size)
    }

    @Test
    fun `no temporary id reaches another service, also over a restart`() = runBlocking {
        val w = seeded()
        val storage = MemStorage()
        val ob = w.outbox(storage)
        w.lose = { _, _ -> Lose.BEFORE }
        val p = ob.request("notion", timer).data as JsonObject
        val temp = p.s("id")!!
        val slot = Slots.format("P", listOf("Work" to p.s("url")!!), listOf(30))
        assertEquals(listOf(temp), Slots.parse(slot, "", PlannerSettings()).taskIds)
        ob.request("google", g("PATCH", JsonObject(mapOf("description" to JsonPrimitive(slot))).toString()))
        w.lose = { s, _ -> if (s == "notion") Lose.BEFORE else null }
        ob.flush()
        assertFalse("description" in w.items.getValue("e1"))
        w.lose = { _, _ -> null }
        assertEquals(0, ob.flush().remaining)
        val text = w.items["e1"].s("description")!!
        assertFalse("local-" in text)
        assertEquals(listOf(page), Slots.parse(text, "", PlannerSettings()).taskIds)
        // A screen that was open all along still writes with the temporary id.
        w.outbox(storage).request("notion", OutboxRequest("PATCH", "pages/$temp", body = json("""{"properties":{"Done":{"checkbox":true}}}""")))
        assertTrue("Done" in w.items[page].o("properties")!!)
    }

    @Test
    fun `a move whose answer was lost is not reported as gone`() = runBlocking {
        var cal = "a"
        var lose = true
        val ob = Outbox(MemStorage(), { _, r ->
            if (r.path.split("/")[1] != cal) {
                OutboxResponse(404)
            } else {
                if (r.path.endsWith("/move")) cal = r.query.getValue("destination")
                if (lose) OutboxResponse(0) else OutboxResponse(200, json("""{"id":"e1","updated":"2026-12-21T10:00:00Z"}"""))
            }
        })
        ob.request("google", OutboxRequest("POST", "calendars/a/events/e1/move", mapOf("destination" to "b")))
        lose = false
        val r = ob.flush()
        assertEquals(listOf("b", 1, 0, 0), listOf(cal, r.sent, r.gone.size, r.remaining))
    }

    @Test
    fun `mailing the guests is kept when a change goes into an event that still waits`() = runBlocking {
        val w = World()
        val sent = mutableListOf<OutboxRequest>()
        val ob = Outbox(MemStorage(), { s, r ->
            sent += r
            w.send(s, r)
        }, now = { w.t }, pause = {})
        w.lose = { _, _ -> Lose.BEFORE }
        val id = idOf(ob.request("google", g("POST", """{"summary":"New"}""", null, mapOf("sendUpdates" to "none"))))
        ob.request("google", g("PATCH", """{"attendees":[{"email":"a@x.be"}]}""", id, mapOf("sendUpdates" to "all")))
        w.lose = { _, _ -> null }
        ob.flush()
        assertEquals("all", sent.last().query["sendUpdates"])
    }

    @Test
    fun `a refused page only takes along what names it`() = runBlocking {
        val w = seeded()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        val p = ob.request("notion", timer).data as JsonObject
        ob.request("google", g("PATCH", JsonObject(mapOf<String, JsonElement>("summary" to JsonPrimitive("New"), "description" to JsonPrimitive(p.s("url")!!))).toString()))
        w.lose = { _, _ -> null }
        w.refusePages = true
        val r = ob.flush()
        assertEquals(listOf(1, "New", null), listOf(r.failed.size, w.items["e1"].s("summary"), w.items["e1"].s("description")))
    }

    @Test
    fun `a queue kept by an older version is still sent`() = runBlocking {
        val w = seeded()
        val storage = MemStorage("""{"ops":[{"n":3,"service":"google","req":{"method":"PATCH","path":"calendars/c/events/e1","body":{"summary":"New"}},"d":{"action":"update","target":"e1","check":"calendars/c/events/e1","stamp":"updated"},"at":${w.t},"tried":{"at":${w.t},"body":{"summary":"New"}}}]}""")
        val r = w.outbox(storage).flush()
        assertEquals(listOf(1, "New"), listOf(r.sent, w.items["e1"].s("summary")))
    }

    private fun note(due: String) = OutboxRequest("POST", "pages", body = json("""{"parent":{"database_id":"db1"},"properties":{"Name":{"title":[{"text":{"content":"Call Bob"}}]},"Due":{"date":{"start":"$due"}}}}"""))

    @Test
    fun `a delete, its undo and a move all made offline end in the move`() = runBlocking {
        val w = seeded()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("DELETE"))
        ob.request("google", g("PATCH", """{"status":"confirmed"}"""))
        ob.request("google", g("POST", """{"id":"e1","summary":"Old","status":"confirmed",${at(12)}}""", null))
        ob.request("google", g("PATCH", "{${at(15)}}"))
        w.t += 60_000
        w.edit("e1", json("""{"description":"phone"}"""))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = ob.flush()
        assertEquals("$r", "2026-12-22T15:00:00Z", w.start("e1"))
    }

    @Test
    fun `a rename and delete, edited later elsewhere`() = runBlocking {
        val w = seeded()
        val base = w.items["e1"]
        val ob = w.outbox { _, _ -> base }
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("PATCH", """{"summary":"X"}"""))
        ob.request("google", g("DELETE"))
        w.t += 600_000
        w.edit("e1", json("""{"description":"important"}"""))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = ob.flush()
        assertTrue("$r", "e1" in w.items)
    }

    @Test
    fun `a move is not written over a later one after a rename that had arrived`() = runBlocking {
        val w = seeded()
        val base = w.items["e1"]
        val ob = w.outbox { _, _ -> base }
        w.lose = { _, r -> if (r.method == "PATCH") Lose.AFTER else null }
        ob.request("google", g("PATCH", """{"summary":"X"}"""))
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("PATCH", "{${at(11)}}"))
        w.t += 600_000
        w.edit("e1", json("{${at(15)}}"))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = ob.flush()
        assertEquals("$r", "2026-12-22T15:00:00Z", w.start("e1"))
    }

    @Test
    fun `a series put again under its own id`() = runBlocking {
        val w = seeded()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("POST", """{"id":"e1","summary":"Walk","status":"confirmed",${at(15)}}""", null))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = ob.flush()
        assertEquals("$r", "Walk", w.items["e1"].s("summary"))
    }

    @Test
    fun `another page with the same title is not deleted`() = runBlocking {
        val w = World()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.BEFORE }
        val id = idOf(ob.request("notion", note("2026-12-22")))
        w.lose = { _, _ -> null }
        w.t += 60_000
        w.send("notion", note("2026-12-24"))
        var archived = false
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("notion", OutboxRequest("PATCH", "pages/$id", body = json("""{"archived":true}""")))
        w.lose = { _, r -> if ((r.body as? JsonObject)?.containsKey("archived") == true) archived = true; null }
        w.t += 60_000
        ob.flush()
        assertFalse(archived)
    }

    @Test
    fun `a second page with the same title after a restart is made`() = runBlocking {
        val w = World()
        val s = MemStorage()
        val ob = w.outbox(s)
        ob.request("notion", note("2026-12-22"))
        w.t += 60_000
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("notion", note("2026-12-24"))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = w.outbox(s).flush()
        assertEquals("$r", 2, w.items.size)
    }

    @Test
    fun `a place added to an event whose create got lost stays when only its color changed elsewhere`() = runBlocking {
        val w = World()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.AFTER }
        val id = idOf(ob.request("google", g("POST", """{"summary":"D",${at(10)}}""", null)))
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("PATCH", """{"location":"Ghent","reminders":{"useDefault":false,"overrides":[]}}""", id))
        w.t += 600_000
        w.edit(id, json("""{"colorId":"5","reminders":{"useDefault":true}}"""))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = ob.flush()
        assertEquals(listOf("Ghent", "5", 0), listOf(w.items[id].s("location"), w.items[id].s("colorId"), r.conflicts.size))
        assertEquals("false", w.items[id].o("reminders")?.get("useDefault").toString())
    }

    @Test
    fun `a clock that is behind doesn't stop the delete of an event whose create got lost`() = runBlocking {
        val w = World()
        val ob = w.outbox()
        w.lose = { _, _ -> Lose.AFTER }
        val id = idOf(ob.request("google", g("POST", """{"summary":"D",${at(10)}}""", null)))
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("DELETE", id = id))
        // Google's clock is ahead of this phone's.
        val stamp = Instant.ofEpochMilli(w.t + 60_000).toString()
        w.items[id] = JsonObject(w.items.getValue(id) + mapOf("created" to JsonPrimitive(stamp), "updated" to JsonPrimitive(stamp)))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = ob.flush()
        assertEquals(listOf(false, 0), listOf(id in w.items, r.conflicts.size))
    }

    @Test
    fun `an event that ends in another time zone is moved while its text changed elsewhere`() = runBlocking {
        fun zoned(h: Int, end: String) = """"start":{"dateTime":"2026-12-22T$h:00:00Z","timeZone":"Europe/Brussels"},"end":{"dateTime":"2026-12-22T${h + 1}:00:00Z","timeZone":"$end"}"""
        val w = seeded()
        w.items["e1"] = json("""{"id":"e1","summary":"Old",${zoned(12, "America/New_York")},"updated":"2026-12-21T09:00:00Z"}""")
        val ob = w.outbox { _, _ -> json("""{"id":"e1","summary":"Old",${zoned(12, "Europe/Brussels")}}""") }
        w.lose = { _, _ -> Lose.BEFORE }
        ob.request("google", g("PATCH", "{${zoned(14, "Europe/Brussels")}}"))
        w.t += 600_000
        w.edit("e1", json("""{"description":"gate 4"}"""))
        w.lose = { _, _ -> null }
        w.t += 60_000
        val r = ob.flush()
        assertEquals(listOf("2026-12-22T14:00:00Z", "gate 4", 0), listOf(w.start("e1"), w.items["e1"].s("description"), r.conflicts.size))
    }

    @Test
    fun `Undo of a delete that had arrived, its answer lost, keeps text typed elsewhere before`() = runBlocking {
        val w = seeded()
        val base = w.items["e1"]
        val ob = w.outbox { _, _ -> base }
        w.edit("e1", json("""{"description":"typed on the PC"}"""))
        w.lose = { _, _ -> Lose.AFTER }
        ob.request("google", g("PATCH", """{"status":"confirmed"}"""))
        ob.request("google", g("POST", """{"id":"e1","summary":"Old","description":"","status":"confirmed",${at(12)}}""", null))
        w.lose = { _, _ -> null }
        w.t += 60_000
        ob.flush()
        assertEquals("typed on the PC", w.items["e1"].s("description"))
    }

    @Test
    fun `a try that emptied fields does not win from the one that arrived (audit 2026-12-23)`() {
        val body = { json: String -> PlannerJson.parseToJsonElement(json) as JsonObject }
        val tried = OutboxTry(1, body("""{"summary":"Overleg"}""")).again(body("""{"summary":"Nieuw","description":"","location":""}"""), 2)
        assertEquals(1L, tried.madeBy("google", body("""{"id":"e","summary":"Overleg"}""")).at)
        assertEquals(2L, tried.madeBy("google", body("""{"id":"e","summary":"Nieuw"}""")).at)
    }

    @Test
    fun `a text with a mention that arrived is recognized without the words Notion shows for it`() {
        val sent = PlannerJson.parseToJsonElement("""{"rich_text":[{"type":"text","text":{"content":"Bel "}},{"type":"mention","mention":{"type":"user","user":{"id":"u"}}}]}""")
        val got = { first: String -> PlannerJson.parseToJsonElement("""{"type":"rich_text","rich_text":[{"type":"text","text":{"content":"$first"},"plain_text":"$first"},{"type":"mention","mention":{"type":"user","user":{"id":"u"}},"plain_text":"@An"}]}""") }
        assertEquals(true, OutboxFields.sameProperty(sent, got("Bel ")))
        assertEquals(false, OutboxFields.sameProperty(sent, got("Mail ")))
    }
}
