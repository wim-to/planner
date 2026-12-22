package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushRegistrarTest {
    private class Fake {
        var wanted = true
        var pushToken: String? = "push-1"
        var deleted = 0
        var failRegister = false
        var offline = false
        val calls = mutableListOf<String>()
        var stored: String? = null

        val registrar = PushRegistrar(
            wanted = { wanted },
            tokens = object : PushTokens {
                override suspend fun token() = pushToken

                override suspend fun delete() {
                    if (offline) throw Exception("offline")
                    deleted += 1
                    pushToken = null
                }
            },
            api = object : DeviceApi {
                override suspend fun register(pushToken: String) {
                    if (failRegister) throw Exception("offline")
                    calls += "register $pushToken"
                }

                override suspend fun unregister(pushToken: String) {
                    if (offline) throw Exception("offline")
                    calls += "unregister $pushToken"
                }
            },
            registered = object : RegisteredPushToken {
                override suspend fun get() = stored

                override suspend fun set(token: String?) {
                    stored = token
                }
            },
        )
    }

    @Test
    fun `signed in with Google registers this phone`() = runBlocking {
        val f = Fake()
        f.registrar.update()
        assertEquals(listOf("register push-1"), f.calls)
        assertEquals("push-1", f.stored)
    }

    @Test
    fun `removing before the Google sign-out unregisters and forgets the address`() = runBlocking {
        val f = Fake()
        f.registrar.update()
        f.registrar.remove()
        assertEquals(listOf("register push-1", "unregister push-1"), f.calls)
        assertNull(f.stored)
        assertEquals(1, f.deleted)
    }

    @Test
    fun `signed out it removes a leftover registration`() = runBlocking {
        val f = Fake()
        f.registrar.update()
        f.wanted = false
        f.registrar.update()
        assertEquals("unregister push-1", f.calls.last())
        assertNull(f.stored)
    }

    @Test
    fun `nothing to remove when it was never registered`() = runBlocking {
        val f = Fake()
        f.wanted = false
        f.registrar.update()
        f.registrar.remove()
        assertEquals(emptyList<String>(), f.calls)
        assertEquals(0, f.deleted)
    }

    @Test
    fun `a new address is registered only while wanted`() = runBlocking {
        val f = Fake()
        f.registrar.onNewToken("push-2")
        assertEquals("push-2", f.stored)
        f.wanted = false
        f.registrar.onNewToken("push-3")
        assertEquals(listOf("register push-2"), f.calls)
    }

    @Test
    fun `without Play services there is no address and nothing is sent`() = runBlocking {
        val f = Fake()
        f.pushToken = null
        f.registrar.update()
        assertEquals(emptyList<String>(), f.calls)
    }

    @Test
    fun `a failed registration is not remembered`() = runBlocking {
        val f = Fake()
        f.failRegister = true
        runCatching { f.registrar.update() }
        assertNull(f.stored)
    }

    @Test
    fun `signed out without a connection, the address goes at the next start`() = runBlocking {
        val f = Fake()
        f.registrar.update()
        f.offline = true
        f.registrar.remove()
        assertEquals("push-1", f.stored)
        f.offline = false
        f.wanted = false
        f.registrar.update()
        assertNull(f.stored)
        assertEquals(1, f.deleted)
    }
}
