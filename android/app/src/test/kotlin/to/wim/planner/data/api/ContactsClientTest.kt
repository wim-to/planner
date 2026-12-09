package to.wim.planner.data.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.FakeAuthApi
import to.wim.planner.data.auth.MemoryTokenStore
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.StoredAccount

class ContactsClientTest {
    private val scope = """{"error":{"code":403,"message":"Request had insufficient authentication scopes.","details":[{"reason":"ACCESS_TOKEN_SCOPE_INSUFFICIENT"}]}}"""

    private fun client(answer: (String) -> HttpResponse): Pair<GoogleContactsClient, FakeHttp> {
        val store = MemoryTokenStore().apply { save(Service.GOOGLE, StoredAccount("g", "r", null)) }
        val http = FakeHttp { _, url, _, _ -> answer(url) }
        return GoogleContactsClient(ServiceCaller(http, Accounts(store, FakeAuthApi()), Service.GOOGLE)) to http
    }

    @Test
    fun `contacts, directory and other contacts are read only and merged`() = runBlocking {
        val (c, http) = client { url ->
            when {
                "connections" in url && "pageToken=p2" in url -> HttpResponse(200, """{"connections":[{"names":[{"displayName":"Bert"}],"emailAddresses":[{"value":"bert@x.be"}]}]}""")
                "connections" in url -> HttpResponse(200, """{"connections":[{"names":[{"displayName":"An"}],"emailAddresses":[{"value":"an@x.be"}]}],"nextPageToken":"p2"}""")
                "listDirectoryPeople" in url -> HttpResponse(200, """{"people":[{"names":[{"displayName":"Collega"}],"emailAddresses":[{"value":"col@x.be"}]}]}""")
                else -> HttpResponse(200, """{"otherContacts":[{"emailAddresses":[{"value":"AN@x.be"}]},{"emailAddresses":[{"value":"mail@shop.be"}]}]}""")
            }
        }
        val r = c.load()
        assertFalse(r.reauth)
        assertEquals(listOf("an@x.be", "bert@x.be", "col@x.be", "mail@shop.be"), r.list.map { it.email })
        assertEquals("An", r.list.first().name)
        assertTrue(http.requests.all { it.startsWith("GET https://people.googleapis.com/v1/") && it.endsWith(" Bearer g") })
        assertTrue(http.requests.any { "people/me/connections?personFields=names%2CemailAddresses&pageSize=1000" in it })
        assertTrue(http.requests.any { "sources=DIRECTORY_SOURCE_TYPE_DOMAIN_PROFILE&sources=DIRECTORY_SOURCE_TYPE_DOMAIN_CONTACT" in it })
    }

    @Test
    fun `a sign-in without the contacts scopes asks to sign in again, other refusals are left out`() = runBlocking {
        val (c, _) = client { url ->
            when {
                "connections" in url -> HttpResponse(403, scope)
                "listDirectoryPeople" in url -> HttpResponse(400, """{"error":{"message":"Must be a G Suite domain user.","status":"FAILED_PRECONDITION"}}""")
                else -> HttpResponse(200, """{"otherContacts":[{"emailAddresses":[{"value":"a@b.be"}]}]}""")
            }
        }
        val r = c.load()
        assertTrue(r.reauth)
        assertEquals(listOf("a@b.be"), r.list.map { it.email })
        val (personal, _) = client { url -> if ("listDirectoryPeople" in url) HttpResponse(403, """{"error":{"message":"The caller does not have permission"}}""") else HttpResponse(200, "{}") }
        val p = personal.load()
        assertFalse(p.reauth)
        assertTrue(p.list.isEmpty())
    }

    @Test
    fun `paging stops after MAX_PAGES`() = runBlocking {
        var n = 0
        val (c, _) = client { url ->
            if ("otherContacts" !in url) HttpResponse(200, "{}") else {
                n++
                HttpResponse(200, """{"otherContacts":[{"emailAddresses":[{"value":"p$n@x.be"}]}],"nextPageToken":"t$n"}""")
            }
        }
        assertEquals(GoogleContactsClient.MAX_PAGES, c.load().list.size)
        assertEquals(GoogleContactsClient.MAX_PAGES, n)
    }

    @Test
    fun `birth years come from one people batchGet with the birthdays only`() = runBlocking {
        val (c, http) = client {
            HttpResponse(
                200,
                """{"responses":[{"requestedResourceName":"people/c1","person":{"birthdays":[{"date":{"month":12,"day":9}},{"metadata":{"primary":true},"date":{"year":1984,"month":12,"day":9}}]}},{"requestedResourceName":"people/c2","person":{"birthdays":[{"date":{"month":1,"day":2}}]}},{"requestedResourceName":"people/c3","status":{"code":404}}]}""",
            )
        }
        val years = c.birthYears(listOf("people/c1", "people/c2", "people/c3", "people/c1", "../x"))
        assertEquals(mapOf("people/c1" to 1984, "people/c2" to null), years)
        assertEquals(1, http.requests.size)
        assertTrue(http.requests[0].startsWith("GET https://people.googleapis.com/v1/people:batchGet?personFields=birthdays&resourceNames=people%2Fc1&resourceNames=people%2Fc2&resourceNames=people%2Fc3 "))
    }
}
