package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.GttError
import to.wim.planner.data.model.b

class GtaskTimesClientTest {
    private fun client(answers: MutableList<HttpResponse>, bodies: MutableList<String?>): Pair<GtaskTimesClient, FakeHttp> {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val http = FakeHttp { _, _, _, body ->
            bodies += body
            answers.removeAt(0)
        }
        return GtaskTimesClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE)) to http
    }

    @Test
    fun `calls the four server routes with the Google token`() = runBlocking {
        val bodies = mutableListOf<String?>()
        val (c, http) = client(
            mutableListOf(
                HttpResponse(200, """{"lists":1,"tasks":12,"timed":3}"""),
                HttpResponse(200, """{"connected":false}"""),
                HttpResponse(200, """{"id":"id1","date":"2026-12-06","time":"20:00","tz":"Europe/Brussels"}"""),
                HttpResponse(200, "{}"),
            ),
            bodies,
        )
        assertEquals(GttConnected(12, 3), c.connect(" a@b.c ", "oauth_token=x", listOf("L1")))
        assertEquals(false, c.tasks().b("connected"))
        c.setTime("id1", "2026-12-06", "20:00", "Europe/Brussels")
        c.disconnect("x+1@gmail.com")
        assertEquals(
            listOf(
                "POST https://planner.wim.to/gtasktimes/connect Bearer g",
                "GET https://planner.wim.to/gtasktimes/tasks Bearer g",
                "PUT https://planner.wim.to/gtasktimes/time Bearer g",
                "DELETE https://planner.wim.to/gtasktimes/connect?email=x%2B1%40gmail.com Bearer g",
            ),
            http.requests,
        )
        assertEquals("""{"email":"a@b.c","token":"x","lists":["L1"]}""", bodies[0])
        assertEquals("""{"id":"id1","date":"2026-12-06","time":"20:00","tz":"Europe/Brussels"}""", bodies[2])
    }

    @Test
    fun `a whole day sends no time`() = runBlocking {
        val bodies = mutableListOf<String?>()
        val (c, _) = client(mutableListOf(HttpResponse(200, "{}")), bodies)
        c.setTime("id1", "2026-12-06", null, "Europe/Brussels")
        assertEquals("""{"id":"id1","date":"2026-12-06","time":null,"tz":"Europe/Brussels"}""", bodies[0])
    }

    @Test
    fun `an occurrence is ticked off, and opened again with the version of its tick`() = runBlocking {
        val bodies = mutableListOf<String?>()
        val (c, http) = client(mutableListOf(HttpResponse(200, """{"id":"id1","done":true,"version":5}"""), HttpResponse(200, "{}")), bodies)
        assertEquals(5L, c.setDone("id1", true, "a@b.c"))
        c.setDone("id1", false, "a@b.c", 5)
        assertEquals("PUT https://planner.wim.to/gtasktimes/done Bearer g", http.requests[0])
        assertEquals("""{"id":"id1","done":true,"email":"a@b.c"}""", bodies[0])
        assertEquals("""{"id":"id1","done":false,"email":"a@b.c","version":5}""", bodies[1])
    }

    @Test
    fun `a refused call keeps the server's error code`() = runBlocking {
        val (c, _) = client(
            mutableListOf(HttpResponse(422, """{"error":"refused","google":"BadAuthentication"}"""), HttpResponse(410, """{"error":"expired"}""")),
            mutableListOf(),
        )
        try {
            c.connect("a@b.c", "y", emptyList())
            fail()
        } catch (e: GtaskTimesException) {
            assertEquals(422, e.status)
            assertEquals("refused", e.code)
            assertEquals("BadAuthentication", e.google)
            assertEquals(GttError.REFUSED, e.kind)
        }
        try {
            c.tasks()
            fail()
        } catch (e: GtaskTimesException) {
            assertTrue(e.status == 410 && e.kind == GttError.EXPIRED)
        }
    }
}
