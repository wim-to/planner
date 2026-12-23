package to.wim.planner.data.model

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/** Deleted, undone and moved offline: as windows/src/lib/outbox.test.js ("offline: deleted, undone ..."). */
class OutboxMoveTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text) as JsonObject

    /** Two calendars that hold event e1 in the first. */
    private inner class Calendars {
        val cals = mapOf("a" to mutableMapOf("e1" to json("""{"id":"e1","status":"confirmed","summary":"X","updated":"2026-01-02T10:00:00Z"}""")), "b" to mutableMapOf())
        var up = false
        var refuse = false

        fun shown() = cals.filterValues { c -> c["e1"]?.let { it.s("status") != "cancelled" } == true }.keys.joinToString("")

        private val send: suspend (String, OutboxRequest) -> OutboxResponse = send@{ _, req ->
            if (!up) return@send OutboxResponse(0, json("{}"))
            val parts = req.path.split("/")
            val cal = cals.getValue(parts[1])
            val id = parts.getOrNull(3)
            val moves = parts.size == 5
            if (refuse && moves) return@send OutboxResponse(403, json("{}"))
            if (id == null) {
                val made = req.body as JsonObject
                if ("e1" in cal) return@send OutboxResponse(409, json("{}"))
                cal["e1"] = made
                return@send OutboxResponse(200, made)
            }
            val e = cal[id] ?: return@send OutboxResponse(404, json("{}"))
            val cancelled = JsonObject(e + ("status" to JsonPrimitive("cancelled")))
            if (moves) {
                cals.getValue(req.query.getValue("destination"))[id] = e
                cal[id] = cancelled
                return@send OutboxResponse(200, e)
            }
            if (req.method == "DELETE") cal[id] = cancelled
            if (req.method == "PATCH") cal[id] = JsonObject(e + (req.body as JsonObject))
            OutboxResponse(200, cal[id])
        }

        val ob = Outbox(
            object : OutboxStorage {
                var text: String? = null

                override fun load() = text

                override fun save(text: String?) {
                    this.text = text
                }
            },
            send = send,
            // The event as the app shows it, as in the app itself and in the PC's test.
            current = { _, _ -> cals.getValue("a")["e1"] },
            now = { Instant.parse("2026-01-10T10:00:00Z").toEpochMilli() },
        )

        private suspend fun ask(method: String, path: String, body: String? = null, query: Map<String, String> = emptyMap()) =
            ob.request("google", OutboxRequest(method, path, query, body?.let(::json)))

        suspend fun delete(cal: String) = ask("DELETE", "calendars/$cal/events/e1")

        suspend fun undo(cal: String) {
            ask("PATCH", "calendars/$cal/events/e1", """{"status":"confirmed"}""")
            ask("POST", "calendars/$cal/events", """{"id":"e1","summary":"X","status":"confirmed"}""")
        }

        suspend fun move(from: String, to: String) = ask("POST", "calendars/$from/events/e1/move", query = mapOf("destination" to to))

        suspend fun rename(cal: String) = ask("PATCH", "calendars/$cal/events/e1", """{"summary":"New"}""")
    }

    @Test
    fun `deleted, undone and deleted again is deleted - moved in between it stays one event`() = runBlocking {
        for ((steps, want) in listOf("DUD" to "", "DUDU" to "a", "DUM" to "b", "DUMD" to "", "DUMDU" to "b", "DUMDUM" to "a")) {
            val f = Calendars()
            var cal = "a"
            for (x in steps) {
                val other = if (cal == "a") "b" else "a"
                when (x) {
                    'D' -> f.delete(cal)
                    'U' -> f.undo(cal)
                    else -> f.move(cal, other).also { cal = other }
                }
            }
            f.up = true
            val r = f.ob.flush()
            assertEquals(steps, listOf(want, 0, 0), listOf(f.shown(), f.ob.count(), r.failed.size))
        }
    }

    @Test
    fun `a move goes through when somebody changed something else of the event meanwhile`() = runBlocking {
        val f = Calendars()
        f.move("a", "b")
        f.rename("b")
        val a = f.cals.getValue("a")
        a["e1"] = JsonObject(a.getValue("e1") + json("""{"updated":"2026-01-10T11:00:00Z","location":"There"}"""))
        f.up = true
        val r = f.ob.flush()
        val e = f.cals.getValue("b").getValue("e1")
        assertEquals(listOf("b", "New", "There", 0, 0), listOf(f.shown(), e.s("summary"), e.s("location"), r.conflicts.size, r.gone.size))
    }

    @Test
    fun `a move, then a rename or a delete - what somebody changed elsewhere meanwhile stays`() = runBlocking {
        for (then in listOf<suspend Calendars.() -> Unit>({ rename("b") }, { delete("b") })) {
            val f = Calendars()
            f.move("a", "b")
            f.then()
            val a = f.cals.getValue("a")
            a["e1"] = JsonObject(a.getValue("e1") + json("""{"updated":"2026-01-10T11:00:00Z","summary":"Theirs"}"""))
            f.up = true
            val r = f.ob.flush()
            assertEquals(listOf("b", "Theirs", 1), listOf(f.shown(), f.cals.getValue("b").getValue("e1").s("summary"), r.conflicts.size))
        }
    }

    @Test
    fun `a refused move - the changes that came after it reach the event where it still is`() = runBlocking {
        val f = Calendars()
        f.move("a", "b")
        f.rename("b")
        f.up = true
        f.refuse = true
        val r = f.ob.flush()
        assertEquals(listOf("a", "New", 1, 0), listOf(f.shown(), f.cals.getValue("a").getValue("e1").s("summary"), r.failed.size, r.gone.size))
    }
}
