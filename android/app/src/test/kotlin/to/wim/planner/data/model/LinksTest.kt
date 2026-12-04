package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinksTest {
    @Test
    fun `web addresses are opened`() {
        assertEquals("https://www.notion.so/abc", Links.web("https://www.notion.so/abc"))
        assertEquals("http://example.com", Links.web(" http://example.com "))
        assertEquals("HTTPS://meet.google.com/x", Links.web("HTTPS://meet.google.com/x"))
    }

    @Test
    fun `other kinds of links, broken ones and nothing are not`() {
        for (url in listOf(null, "", "notion://page", "intent://x#Intent;end", "file:///sdcard/a", "javascript:alert(1)", "content://x", "https://", "https:// a.b", "www.example.com")) {
            assertNull(url, Links.web(url))
        }
    }
}
