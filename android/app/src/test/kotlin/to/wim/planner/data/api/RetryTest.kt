package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount
import to.wim.planner.data.model.ClickUpSource

class RetryTest {
    private val rate = """{"error":{"errors":[{"reason":"rateLimitExceeded"}]}}"""

    /** The same cases as windows/src/lib/retry.test.js. */
    @Test
    fun `only a service that is too busy is asked again, after its own wait`() {
        fun wait(s: Service, code: Int, body: String = "", after: String? = null, attempt: Int = 0) = Retry.waitMs(s, HttpResponse(code, body, after), attempt)
        assertEquals(3000L, wait(Service.NOTION, 429, after = "3"))
        assertEquals(2000L, wait(Service.NOTION, 529, """{"additional_data":{"retry_after":"2"}}""", attempt = 1))
        assertEquals(1000L, wait(Service.NOTION, 429))
        assertEquals(2000L, wait(Service.GOOGLE, 403, rate, attempt = 1))
        assertEquals(null, wait(Service.GOOGLE, 403, rate, attempt = 2))
        assertEquals(null, wait(Service.NOTION, 429, after = "60"))
        assertEquals(null, wait(Service.GOOGLE, 403, """{"error":{"errors":[{"reason":"forbidden"}]}}"""))
        assertEquals(null, wait(Service.NOTION, 502))
        assertEquals(null, wait(Service.TOGGL, 429))
        assertEquals(null, wait(Service.CLICKUP, 429))
        assertEquals(1000L, wait(Service.CLICKUP, 429, after = "1"))
    }

    @Test
    fun `the call is made again and its answer used`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val answers = mutableListOf(HttpResponse(429, "", "0"), HttpResponse(200, """{"items":[]}"""))
        val http = FakeHttp { _, _, _, _ -> answers.removeAt(0) }
        GoogleCalendarClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE)).calendars()
        assertEquals(2, http.requests.size)
    }

    @Test
    fun `a full ClickUp page without last_page is not the end`() = runBlocking {
        val store = MemoryTokenStore().apply { save(Service.CLICKUP, StoredAccount("c", null, null)) }
        fun page(n: Int) = HttpResponse(200, """{"tasks":[${(1..n).joinToString(",") { """{"id":"t$it"}""" }}]}""")
        val answers = mutableListOf(page(100), page(3))
        val http = FakeHttp { _, _, _, _ -> answers.removeAt(0) }
        val tasks = ClickUpClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.CLICKUP)).tasks(ClickUpSource("list", "L", "List"), "1", null)
        assertEquals(103, tasks.size)
    }
}
