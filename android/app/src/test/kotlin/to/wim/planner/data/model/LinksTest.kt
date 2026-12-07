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

    private fun parts(vararg p: Pair<String, String?>) = p.map { Links.Part(it.first, it.second) }

    @Test
    fun `web addresses in a text are split out, the rest stays as it is`() {
        assertEquals(
            parts("Agenda: " to null, "https://docs.example.com/a?b=1#c" to "https://docs.example.com/a?b=1#c", "\nZaal 2" to null),
            Links.split("Agenda: https://docs.example.com/a?b=1#c\nZaal 2"),
        )
        assertEquals(parts("https://a.be" to "https://a.be"), Links.split("https://a.be"))
    }

    @Test
    fun `a www address opens over https`() {
        assertEquals(parts("zie " to null, "www.wim.to" to "https://www.wim.to", "." to null), Links.split("zie www.wim.to."))
    }

    @Test
    fun `punctuation after an address is not part of it, a bracket the address opened is`() {
        assertEquals(parts("(" to null, "https://a.be/x" to "https://a.be/x", "), en" to null), Links.split("(https://a.be/x), en"))
        assertEquals("https://en.wikipedia.org/wiki/A_(b)", Links.split("https://en.wikipedia.org/wiki/A_(b)")[0].url)
        assertEquals("https://a.be/x", Links.split("<a href=\"https://a.be/x\">x</a>")[1].url)
    }

    @Test
    fun `other kinds of links and bare schemes are plain text`() {
        for (s in listOf("http://a.be", "mailto:a@b.be", "javascript:alert(1)", "https://.", "www.", "")) {
            assertEquals(s, false, Links.hasAny(s))
        }
        assertEquals(parts("http://a.be" to null), Links.split("http://a.be"))
        assertEquals(true, Links.hasAny("Meet: HTTPS://meet.google.com/abc"))
    }
}
