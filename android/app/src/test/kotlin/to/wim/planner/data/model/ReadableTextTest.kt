package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** The same cases as windows/src/lib/readableText.test.js. */
class ReadableTextTest {
    @Test
    fun `Google's markup in a description reads as text`() {
        assertEquals("Hallo team\n\nTot straks & groeten", ReadableText.of("<p>Hallo <b>team</b></p><p>Tot straks &amp; groeten</p>"))
        assertEquals("Agenda:\n\n• Een\n• Twee\nKlaar", ReadableText.of("Agenda:<br><ul><li>Een</li><li>Twee</li></ul>Klaar"))
        assertEquals("Zie het plan (https://x.com/a?b=1&c=2).", ReadableText.of("Zie <a href=\"https://x.com/a?b=1&amp;c=2\" target=\"_blank\">het <b>plan</b></a>."))
        assertEquals("https://x.com/a?b=1&c=2", ReadableText.of("<a href=\"https://x.com/a?b=1&amp;c=2\">https://x.com/a?b=1&amp;c=2</a>"))
        assertEquals("https://www.x.com/", ReadableText.of("<a href=\"https://www.x.com/\">www.x.com</a>"))
    }

    @Test
    fun `text without markup stays as it is`() {
        for (s in listOf("", "Gewoon\n\n\n  tekst ", "a < b en c > d", "<3 en Menu > Instellingen", "https://x.com/?a=1&b=2")) assertEquals(s, ReadableText.of(s))
        assertEquals("Q & A", ReadableText.of("Q &amp; A"))
    }

    @Test
    fun `a link over two lines or in single quotes keeps its address`() {
        assertEquals("Join meeting (https://t.co/1)", ReadableText.of("<a href=\"https://t.co/1\">Join\nmeeting</a>"))
        assertEquals("Join (https://t.co/1)\nx", ReadableText.of("<a\nclass='x' href='https://t.co/1'>Join</a><br>x"))
    }

    @Test
    fun `a changed description that had markup is written as markup and reads back the same`() {
        val before = "Join: &lt;https://t.co/1&gt;<br>John &lt;john@x.com&gt;"
        val text = ReadableText.of(before) + "\nR&D, &lt; en <b>"
        assertEquals("Join: &lt;https://t.co/1&gt;<br>John &lt;john@x.com&gt;<br>R&amp;D, &amp;lt; en &lt;b&gt;", ReadableText.stored(text, before))
        assertEquals(text, ReadableText.of(ReadableText.stored(text, before)))
        assertEquals("a & b < c\nd", ReadableText.stored("a & b < c\nd", "a & b"))
    }
}
