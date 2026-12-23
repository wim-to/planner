package to.wim.planner.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException
import java.security.KeyStoreException
import java.security.ProviderException

class TokenFileTest {
    @Test
    fun `a keystore that fails for a moment never deletes the sign-ins`() {
        // What Android gives on a busy start in the background.
        val errors = listOf(
            KeyStoreException("the master key android-keystore://_androidx_security_master_key_ exists but is unusable"),
            ProviderException("Keystore operation failed"),
            GeneralSecurityException("cannot use Android Keystore", IllegalStateException("binder died")),
            java.security.InvalidKeyException("Keystore operation failed"),
            RuntimeException("anything else"),
        )
        for (e in errors) {
            assertFalse(e.toString(), TokenFile.lostForGood(e))
            assertEquals(TokenFile.Step.RETRY, TokenFile.afterFailure(e, tries = 1, deleted = false))
            assertEquals(TokenFile.Step.MEMORY, TokenFile.afterFailure(e, tries = 2, deleted = false))
        }
    }

    @Test
    fun `a file its key can't decrypt, or that is damaged, is started over once`() {
        val wrongKey = GeneralSecurityException("decrypt failed", javax.crypto.AEADBadTagException("mac check failed"))
        val damaged = java.io.CharConversionException("can't read keyset; the pref value x is not a valid hex string")
        for (e in listOf(wrongKey, javax.crypto.AEADBadTagException(), damaged, java.io.IOException("Protocol message contained an invalid tag (zero)."))) {
            assertTrue(e.toString(), TokenFile.lostForGood(e))
            assertEquals(TokenFile.Step.DELETE, TokenFile.afterFailure(e, tries = 1, deleted = false))
            // Deleted and still failing: no second delete, and it ends.
            assertEquals(TokenFile.Step.RETRY, TokenFile.afterFailure(e, tries = 1, deleted = true))
            assertEquals(TokenFile.Step.MEMORY, TokenFile.afterFailure(e, tries = 2, deleted = true))
        }
        // Found unreadable on the second try, after a passing error on the first.
        assertEquals(TokenFile.Step.DELETE, TokenFile.afterFailure(wrongKey, tries = 2, deleted = false))
        assertEquals(TokenFile.Step.MEMORY, TokenFile.afterFailure(wrongKey, tries = 3, deleted = true))
    }

    @Test
    fun `a start that could not read the sign-ins forgets nothing and finishes no sign-out`() {
        assertEquals(TokenFile.Start.NOTHING, TokenFile.atStart(storeOpen = false, signingOut = false, mainConnected = false, nothingLoaded = false))
        assertEquals(TokenFile.Start.NOTHING, TokenFile.atStart(storeOpen = false, signingOut = true, mainConnected = false, nothingLoaded = false))
        // As before when they were read: signed out means nothing loaded stays.
        assertEquals(TokenFile.Start.FORGET_LOADED, TokenFile.atStart(storeOpen = true, signingOut = false, mainConnected = false, nothingLoaded = false))
        assertEquals(TokenFile.Start.NOTHING, TokenFile.atStart(storeOpen = true, signingOut = false, mainConnected = false, nothingLoaded = true))
        assertEquals(TokenFile.Start.NOTHING, TokenFile.atStart(storeOpen = true, signingOut = false, mainConnected = true, nothingLoaded = false))
        assertEquals(TokenFile.Start.FINISH_SIGN_OUT, TokenFile.atStart(storeOpen = true, signingOut = true, mainConnected = true, nothingLoaded = false))
    }

    @Test
    fun `sign-ins that could not be read are not a sign-out`() {
        val closed = object : TokenStore by MemoryTokenStore() {
            override val open get() = false
        }
        val accounts = Accounts(closed, FakeAuthApi())
        assertTrue(accounts.signInUnknown)
        // A phone that really has no account, and one that has: both are known.
        assertFalse(Accounts(MemoryTokenStore(), FakeAuthApi()).signInUnknown)
        closed.save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null))
        assertFalse(Accounts(closed, FakeAuthApi()).signInUnknown)
    }

    /** A store the keystore keeps shut until [works]. */
    private class ShutStore(val inner: MemoryTokenStore = MemoryTokenStore()) : TokenStore by inner {
        var works = false
        var startedOver = false
        override var open = false
        override var lost = false
        override fun load(service: Service, acct: String) = if (open || startedOver) inner.load(service, acct) else null
        override fun accts(service: Service) = if (open || startedOver) inner.accts(service) else emptyList()
        override fun reopen(): Boolean {
            if (works) open = true
            return open
        }
        override fun startOver() {
            startedOver = true
        }
    }

    @Test
    fun `sign-ins the keystore could not read at the start come back when it works again`() {
        val store = ShutStore()
        store.inner.save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null))
        val accounts = Accounts(store, FakeAuthApi())
        assertFalse(accounts.reopen())
        assertTrue(accounts.signInUnknown)
        assertTrue(accounts.signInsLost)
        store.works = true
        assertTrue(accounts.reopen())
        assertFalse(accounts.signInUnknown)
        assertTrue(accounts.isConnected(Service.GOOGLE))
        assertFalse(accounts.signInsLost)
    }

    @Test
    fun `signing in while the sign-ins stay unreadable makes a new file`() = kotlinx.coroutines.runBlocking {
        val store = ShutStore()
        val accounts = Accounts(store, FakeAuthApi())
        assertTrue(accounts.completeNativeSignIn("code"))
        assertTrue(store.startedOver)
        assertTrue(accounts.isConnected(Service.GOOGLE))
    }

    @Test
    fun `a sign-in that was only kept in memory is not a sign-out at the next start`() {
        val store = ShutStore().apply {
            open = true
            lost = true
        }
        assertTrue(Accounts(store, FakeAuthApi()).signInsLost)
        assertEquals(TokenFile.Start.NOTHING, TokenFile.atStart(storeOpen = true, signingOut = false, mainConnected = false, nothingLoaded = false, lost = true))
        assertEquals(TokenFile.Start.FINISH_SIGN_OUT, TokenFile.atStart(storeOpen = true, signingOut = true, mainConnected = false, nothingLoaded = false, lost = true))
    }

    @Test
    fun `the missing sign-ins are settled once the server listed them, not before`() = kotlinx.coroutines.runBlocking {
        var settled = 0
        val store = object : TokenStore by MemoryTokenStore().apply({ save(Service.GOOGLE, Accounts.MAIN, StoredAccount("g", "r", null)) }) {
            override fun settled() {
                settled++
            }
        }
        val server = FakeTokenServer().apply { offline = true }
        val accounts = Accounts(store, FakeAuthApi(), server = server)
        accounts.syncServer()
        assertEquals(0, settled)
        server.offline = false
        assertTrue(accounts.syncServer())
        assertEquals(1, settled)
    }
}
