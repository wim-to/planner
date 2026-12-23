package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.jsonOf
import java.time.ZoneId

/** An events list asked again with its etag: a 304 reuses what was read, any change is read anew. */
class EventListsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val event = """{"id":"e1","summary":"Overleg","start":{"dateTime":"2026-11-28T10:00:00+01:00"},"end":{"dateTime":"2026-11-28T11:00:00+01:00"}}"""

    private fun client(http: FakeHttp): GoogleCalendarClient {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        return GoogleCalendarClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE))
    }

    @Test
    fun `an unchanged list is not read again`() = runBlocking {
        val sent = mutableListOf<String?>()
        val http = FakeHttp { _, _, h, _ ->
            sent += h["If-None-Match"]
            if (h["If-None-Match"] == "\"v1\"") HttpResponse(304, "") else HttpResponse(200, """{"etag":"\"v1\"","items":[$event]}""")
        }
        val c = client(http)
        val first = c.events("work", 0, 1, zone)
        val second = c.events("work", 0, 1, zone)
        assertEquals(listOf(null, "\"v1\""), sent)
        assertEquals("Overleg", second.single().title)
        assertEquals(first, second)
    }

    @Test
    fun `a changed list is read anew`() = runBlocking {
        var etag = "v1"
        var title = "Overleg"
        val http = FakeHttp { _, _, h, _ ->
            if (h["If-None-Match"] == etag) HttpResponse(304, "")
            else HttpResponse(200, """{"etag":"$etag","items":[${event.replace("Overleg", title)}]}""")
        }
        val c = client(http)
        c.events("work", 0, 1, zone)
        etag = "v2"
        title = "Verzet"
        assertEquals("Verzet", c.events("work", 0, 1, zone).single().title)
    }

    @Test
    fun `another range or calendar is its own list`() = runBlocking {
        val sent = mutableListOf<String?>()
        val http = FakeHttp { _, _, h, _ -> sent += h["If-None-Match"]; HttpResponse(200, """{"etag":"\"v1\"","items":[]}""") }
        val c = client(http)
        c.events("work", 0, 1, zone)
        c.events("work", 0, 2, zone)
        c.events("home", 0, 1, zone)
        assertEquals(listOf<String?>(null, null, null), sent)
    }

    @Test
    fun `a list over several pages is always read whole`() = runBlocking {
        val sent = mutableListOf<String?>()
        val http = FakeHttp { _, url, h, _ ->
            sent += h["If-None-Match"]
            if ("pageToken" in url) HttpResponse(200, """{"etag":"\"p2\"","items":[]}""")
            else HttpResponse(200, """{"etag":"\"p1\"","nextPageToken":"n","items":[$event]}""")
        }
        val c = client(http)
        c.events("work", 0, 1, zone)
        c.events("work", 0, 1, zone)
        assertEquals(4, sent.size)
        assertNull(sent.firstOrNull { it != null })
    }

    @Test
    fun `a change of an event deleted elsewhere fails, bringing it back does not`() = runBlocking {
        val http = FakeHttp { _, _, _, _ -> HttpResponse(200, event.replace("{\"id\"", "{\"status\":\"cancelled\",\"id\"")) }
        val e = runCatching { client(http).patch("c", "e1", jsonOf("summary" to "New"), zone) }.exceptionOrNull()
        assertEquals(GoogleCalendarClient.GONE, (e as ApiException).message)
        assertNull(runCatching { client(http).patch("c", "e1", jsonOf("status" to "confirmed"), zone) }.exceptionOrNull())
    }
}
