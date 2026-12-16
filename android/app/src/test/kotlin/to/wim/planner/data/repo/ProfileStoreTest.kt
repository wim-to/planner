package to.wim.planner.data.repo

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.model.Profile

class ProfileStoreTest {
    private class Files(var text: String? = null, var image: ByteArray? = null) : ProfileFiles {
        override suspend fun read() = text to image

        override suspend fun write(me: String?, image: ByteArray?) {
            text = me
            this.image = image
        }
    }

    private val url = "https://lh3.googleusercontent.com/a/x=s100"
    private val sized = "https://lh3.googleusercontent.com/a/x=s96-c"

    @Test
    fun `the name and photo are fetched, kept and shown at the next start`() = runBlocking {
        val files = Files()
        val fetched = mutableListOf<String>()
        val store = ProfileStore(files, { Profile.Me("Ann", url) }, { fetched += it; byteArrayOf(1, 2) })
        store.refresh()
        assertEquals("Ann", store.state.value.name)
        assertArrayEquals(byteArrayOf(1, 2), store.state.value.image)
        assertEquals(listOf(sized), fetched)
        // The same photo is not fetched again.
        store.refresh()
        assertEquals(1, fetched.size)
        val next = ProfileStore(files, { error("offline") }, { null })
        next.start()
        assertEquals(sized, next.state.value.url)
        assertArrayEquals(byteArrayOf(1, 2), next.state.value.image)
    }

    @Test
    fun `offline or refused, what the phone has stays`() = runBlocking {
        val files = Files(Profile.encode(Profile.Me("Ann", sized)), byteArrayOf(7))
        val store = ProfileStore(files, { throw java.io.IOException("offline") }, { null })
        store.start()
        store.refresh()
        assertEquals("Ann", store.state.value.name)
        assertArrayEquals(byteArrayOf(7), store.state.value.image)
    }

    @Test
    fun `without a photo only the name is kept, and a sign-out forgets both`() = runBlocking {
        val files = Files(Profile.encode(Profile.Me("Ann", sized)), byteArrayOf(7))
        val store = ProfileStore(files, { Profile.Me("Ann", null) }, { error("not fetched") })
        store.start()
        store.refresh()
        assertNull(store.state.value.image)
        assertNull(files.image)
        assertEquals("Ann", store.state.value.name)
        store.clear()
        assertNull(store.state.value.name)
        assertNull(files.text)
    }
}
