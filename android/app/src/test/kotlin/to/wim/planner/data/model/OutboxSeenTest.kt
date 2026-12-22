package to.wim.planner.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.api.ClickUpClient

/**
 * Two devices that change different things of the same item: for tasks and time entries too, only a
 * field that both changed has to choose. The same as windows/src/lib/outboxSeen.test.js.
 */
class OutboxSeenTest {
    private class MemStorage(var text: String? = null) : OutboxStorage {
        override fun load(): String? = text

        override fun save(text: String?) {
            this.text = text
        }
    }

    private data class Result(val sent: List<JsonElement?>, val conflicts: Int)

    private val start = Instant.parse("2026-12-21T10:00:00Z").toEpochMilli()
    private val zone = ZoneId.of("Europe/Brussels")

    private fun json(text: String): JsonObject = PlannerJson.parseToJsonElement(text).jsonObject

    /** Queues [write] offline with what the app read before, puts [there] on the item elsewhere, and sends it after a restart. */
    private fun apart(service: String, item: JsonObject, seen: JsonObject?, write: OutboxRequest, there: (Long) -> JsonObject): Result = runBlocking {
        var online = false
        var t = start
        var now = item
        val sent = mutableListOf<JsonElement?>()
        val storage = MemStorage()
        fun outbox() = Outbox(
            storage,
            send = { _, req ->
                if (!online) {
                    OutboxResponse(0)
                } else {
                    if (req.method != "GET") sent += req.body
                    OutboxResponse(200, now)
                }
            },
            seen = { _, _ -> seen },
            now = { t },
        )
        outbox().request(service, write)
        t += 600_000
        now = JsonObject(item + there(t))
        online = true
        t += 60_000
        val report = outbox().flush()
        Result(sent, report.conflicts.size)
    }

    private val clickup = json("""{"id":"t1","name":"Offerte","status":{"status":"open","type":"open"},"due_date":"1766458800000","date_updated":"${start - 1000}"}""")
    private val clickupSeen = ClickUpClient.parseTask(clickup, ClickUpSource("list", "l", "Lijst"), "p", null, zone)!!.seen

    private fun cu(body: JsonObject) = OutboxRequest("PUT", "task/t1", body = body)

    @Test
    fun `ClickUp - another field changed elsewhere stays, and so does this one`() {
        val body = json("""{"status":"klaar"}""")
        assertEquals(Result(listOf(body), 0), apart("clickup", clickup, clickupSeen, cu(body)) { json("""{"name":"Offerte 2","date_updated":"$it"}""") })
    }

    @Test
    fun `ClickUp - a new deadline goes with whether it has a time, one moved elsewhere the same day stays`() {
        val due = json("""{"due_date":${LocalDate.of(2026, 12, 24).atTime(4, 0).atZone(zone).toInstant().toEpochMilli()},"due_date_time":false}""")
        assertEquals(Result(listOf(due), 0), apart("clickup", clickup, clickupSeen, cu(due)) { json("""{"name":"x","date_updated":"$it"}""") })
        val both = JsonObject(due + ("name" to JsonPrimitive("Nieuw")))
        assertEquals(
            Result(listOf(json("""{"name":"Nieuw"}""")), 1),
            apart("clickup", clickup, clickupSeen, cu(both)) { json("""{"due_date":"${1766458800000 + 7_200_000}","date_updated":"$it"}""") },
        )
    }

    @Test
    fun `Google Tasks - another field changed elsewhere stays, the same field changed later elsewhere wins`() {
        val item = json("""{"id":"g1","title":"Bellen","status":"needsAction","updated":"${Instant.ofEpochMilli(start - 1000)}"}""")
        val seen = GoogleTasks.parseTask(item, "l", GoogleTasksSource("l", "Lijst"), "p", null)!!.seen
        val write = OutboxRequest("PATCH", "lists/l/tasks/g1", body = json("""{"title":"Bellen Jan","notes":"nummer"}"""))
        assertEquals(Result(listOf(write.body), 0), apart("gtasks", item, seen, write) { json("""{"due":"2026-12-24T00:00:00.000Z","updated":"${Instant.ofEpochMilli(it)}"}""") })
        assertEquals(
            Result(listOf(json("""{"notes":"nummer"}""")), 1),
            apart("gtasks", item, seen, write) { json("""{"title":"Mailen","updated":"${Instant.ofEpochMilli(it)}"}""") },
        )
    }

    private val id = "0123456789abcdef0123456789abcdef"

    @Test
    fun `Notion task - a status set offline goes with a deadline set elsewhere`() {
        val item = json(
            """{"id":"$id","last_edited_time":"2026-12-21T09:59:00.000Z","properties":{"Naam":{"type":"title","title":[{"plain_text":"Werk"}]},
            "Status":{"type":"status","status":{"name":"Open"}},"Deadline":{"type":"date","date":null}}}""",
        )
        val seen = NotionProps.seen(item.o("properties"), listOf("Naam", "Status", null, "Deadline"))
        val body = json("""{"properties":{"Status":{"status":{"name":"Klaar"}}}}""")
        val r = apart("notion", item, seen, OutboxRequest("PATCH", "pages/$id", body = body)) {
            json("""{"last_edited_time":"${Instant.ofEpochMilli(it)}","properties":{"Naam":{"type":"title","title":[{"plain_text":"Werk"}]},
                "Status":{"type":"status","status":{"name":"Open"}},"Deadline":{"type":"date","date":{"start":"2026-12-24"}}}}""")
        }
        assertEquals(Result(listOf(body), 0), r)
    }

    @Test
    fun `time entry - a description typed offline goes with an end time set elsewhere, a field that was not kept stays unknown`() {
        fun page(end: String, edited: String) = json(
            """{"id":"$id","last_edited_time":"$edited","properties":{"Naam":{"type":"title","title":[{"plain_text":"Werk"}]},
            "Datum":{"type":"date","date":{"start":"2026-12-21T09:00:00+01:00","end":$end}},"Status":{"type":"status","status":{"name":"Lopend"}},
            "Uren":{"type":"number","number":1},"Los":{"type":"number","number":5}}}""",
        )
        val cfg = TimeConfig("db", "Naam", "Datum", "Status", "Lopend", "Gestopt", opdracht = "Klant", extraProps = listOf(ExtraProp("Uren", "number")))
        val item = page("null", "2026-12-21T09:59:00.000Z")
        val seen = TimeTracking.parseEntry(item, cfg, "p", zone)!!.seen
        assertEquals(setOf("Naam", "Datum", "Status", "Uren"), seen.o("properties")!!.keys)
        val known = """"Naam":{"title":[{"text":{"content":"Overleg"}}]},"Uren":{"number":2}"""
        val write = OutboxRequest("PATCH", "pages/$id", body = json("""{"properties":{$known,"Los":{"number":6}}}"""))
        val r = apart("notion", item, seen, write) { page("\"2026-12-21T11:00:00+01:00\"", Instant.ofEpochMilli(it).toString()) }
        assertEquals(Result(listOf(json("""{"properties":{$known}}""")), 1), r)
    }
}
