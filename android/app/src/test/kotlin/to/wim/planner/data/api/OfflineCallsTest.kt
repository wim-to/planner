package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.Attendee
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.NotionSource
import to.wim.planner.data.model.Outbox
import to.wim.planner.data.model.OutboxState
import to.wim.planner.data.model.OutboxStorage
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.Slots
import java.io.IOException
import java.time.ZoneId

/** The API clients with the offline queue: writes that get no answer wait and are answered at once. */
class OfflineCallsTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private class MemStorage : OutboxStorage {
        var text: String? = null

        override fun load() = text

        override fun save(text: String?) {
            this.text = text
        }
    }

    /** A phone with Google and Notion signed in; [online] decides whether calls get through. */
    private inner class Phone {
        var online = false
        val sent = mutableListOf<String>()
        val store = MemoryTokenStore().apply {
            save(Service.GOOGLE, StoredAccount("g", "r", null))
            save(Service.NOTION, StoredAccount("n", "r", null))
        }
        val accounts = Accounts(store, FakeAuthApi())
        val http = object : HttpTransport {
            override suspend fun send(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
                if (!online) throw IOException("no network")
                sent += "$method $url"
                return when {
                    method == "GET" -> HttpResponse(200, """{"id":"x"}""")
                    url.endsWith("/pages") -> HttpResponse(200, """{"id":"aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee","last_edited_time":"2026-01-01T00:00:00.000Z"}""")
                    else -> HttpResponse(200, body ?: "{}")
                }
            }
        }
        val callers: Map<String, ServiceCaller>
        val bases = mapOf("google" to GoogleCalendarClient.BASE, "gtasks" to GoogleTasksClient.BASE, "notion" to NotionClient.BASE)
        val storage = MemStorage()
        val outbox = Outbox(storage, { s, r -> callers.getValue(s).raw(r.method, Outbox.urlOf(bases.getValue(s), r), r.body) }, bases = bases, pause = {})
        val google = ServiceCaller(http, accounts, Service.GOOGLE, outbox = outbox)
        val notion = ServiceCaller(http, accounts, Service.NOTION, outbox = outbox)

        init {
            callers = mapOf("google" to google, "gtasks" to google, "notion" to notion)
        }
    }

    @Test
    fun `offline - a new event is queued with its own id and shown at once`() = runBlocking {
        val p = Phone()
        val start = Dates.parse("2026-11-28T10:00:00+01:00", zone)!!
        val ev = GoogleCalendarClient(p.google).insert("me@x.be", EventDraft("Overleg", start, start + Dates.HOUR, false), zone)!!
        assertTrue(ev.id.matches(Regex("^[0-9a-v]{26}$")))
        assertEquals("Overleg", ev.title)
        assertEquals(1, p.outbox.count())
        assertTrue(p.outbox.offline.value)
        // The queue is stored with the path relative to the calendar API and the query apart.
        val op = PlannerJson.decodeFromString(OutboxState.serializer(), p.storage.text!!).ops.single()
        assertEquals("calendars/me%40x.be/events", op.req.path)
        assertEquals(mapOf("sendUpdates" to "none", "conferenceDataVersion" to "1", "supportsAttachments" to "true"), op.req.query)
        p.online = true
        val r = p.outbox.flush()
        assertEquals(1, r.sent)
        assertEquals("POST https://www.googleapis.com/calendar/v3/calendars/me%40x.be/events?sendUpdates=none&conferenceDataVersion=1&supportsAttachments=true", p.sent.single())
        assertFalse(p.outbox.offline.value)
    }

    @Test
    fun `offline - reads still fail with no connection`() = runBlocking {
        val p = Phone()
        val e = runCatching { GoogleCalendarClient(p.google).calendars() }.exceptionOrNull() as ApiException
        assertTrue(e.offline)
        assertEquals(0, p.outbox.count())
    }

    @Test
    fun `offline - a timer page started offline is stopped offline and sent as one`() = runBlocking {
        val p = Phone()
        val client = NotionClient(p.notion)
        val page = client.createPage("db", JsonObject(mapOf("Name" to NotionClient.titleValue("Werk"))))
        val id = page["id"].let { (it as JsonPrimitive).content }
        assertTrue(Outbox.isTempId(id))
        assertEquals(id, Slots.notionId(id))
        client.updatePage(id, JsonObject(mapOf("Klaar" to JsonPrimitive(true))))
        assertEquals(1, p.outbox.count())
        val remaps = mutableListOf<String>()
        p.outbox.onRemap = { _, real, _, _ -> remaps += real }
        p.online = true
        p.outbox.flush()
        // The call got no answer, so the page may exist: it is looked for twice, then made once.
        val query = "POST https://api.notion.com/v1/databases/db/query"
        assertEquals(listOf(query, query, "POST https://api.notion.com/v1/pages"), p.sent)
        assertEquals(listOf("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"), remaps)
    }

    @Test
    fun `a Notion task made offline is parsed with its temporary id`() {
        val sc = NotionSchema("db", "Taken", "Name", null, null, listOf(PropDef("Name", "title")))
        val body = JsonObject(mapOf("properties" to JsonObject(mapOf("Name" to NotionClient.titleValue("Nieuw")))))
        val d = Outbox.describe("notion", to.wim.planner.data.model.OutboxRequest("POST", "pages", body = body))!!
        val page = Outbox.optimisticAnswer("notion", to.wim.planner.data.model.OutboxRequest("POST", "pages", body = body), d, "local-abc", null, 0)!!
        val t = NotionClient.parseTask(page, sc, NotionSource("db", "Taken"), "p1")
        assertNotNull(t)
        assertEquals("local-abc", t!!.id)
        assertEquals("Nieuw", t.title)
        assertEquals("local-abc", NotionClient.dashless("local-abc"))
    }

    @Test
    fun `an event as Google writes it reads back the same`() {
        val e = CalEvent(
            calendarId = "me@x.be",
            id = "e1",
            title = "Overleg",
            description = "Notes",
            location = "Hier",
            start = Dates.parse("2026-11-28T10:00:00+01:00", zone)!!,
            end = Dates.parse("2026-11-28T11:30:00+01:00", zone)!!,
            free = true,
            colorId = "5",
            attendees = listOf(Attendee("me@x.be", null, self = true, response = "accepted"), Attendee("boss@x.be", "Baas", organizer = true)),
            organizerSelf = false,
            htmlLink = "https://calendar.google.com/e1",
            recurring = true,
            reminders = listOf(10),
            recurringEventId = "s1",
            joinUrl = "https://meet.google.com/x",
            uid = "uid1",
        )
        assertEquals(e, GoogleCalendarClient.parseEvent("me@x.be", GoogleCalendarClient.rawEvent(e, zone), zone))
        val allDay = GoogleCalendarClient.parseEvent("me@x.be", PlannerJson.parseToJsonElement("""{"id":"e2","summary":"Vrij","start":{"date":"2026-11-28"},"end":{"date":"2026-11-30"}}""") as JsonObject, zone)!!
        assertEquals(allDay, GoogleCalendarClient.parseEvent("me@x.be", GoogleCalendarClient.rawEvent(allDay, zone), zone))
    }
}
