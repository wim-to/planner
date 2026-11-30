package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.Base64

class SharedCalendarsTest {
    private val cals = listOf(
        CalendarInfo("ik@x.be", "Ik", accessRole = "owner"),
        CalendarInfo("an@x.be", "An", accessRole = "writer"),
        CalendarInfo("feest@x.be", "Feest", accessRole = "reader"),
        CalendarInfo("jo@x.be", "Jo", accessRole = "freeBusyReader"),
        CalendarInfo("team@group.calendar.google.com", "Team", accessRole = "owner"),
    )

    @Test
    fun `own calendars first, shared and subscribed ones after, order kept`() {
        val (mine, other) = SharedCalendars.group(cals)
        assertEquals(listOf("ik@x.be", "team@group.calendar.google.com"), mine.map { it.id })
        assertEquals(listOf("an@x.be", "feest@x.be", "jo@x.be"), other.map { it.id })
        assertEquals(listOf(true, true, false, false, true), cals.map { it.writable })
    }

    @Test
    fun `only a free-busy calendar is busy-only, and its untitled events read busy`() {
        assertEquals(listOf(false, false, false, true, false), cals.map(SharedCalendars::busyOnly))
        val events = listOf(
            CalEvent("jo@x.be", "1", "", start = 0, end = 1),
            CalEvent("an@x.be", "2", "", start = 0, end = 1),
            CalEvent("jo@x.be", "3", "Lunch", start = 0, end = 1),
        )
        val out = SharedCalendars.withBusyTitles(events, cals, "Bezet")
        assertEquals(listOf("Bezet", "", "Lunch"), out.map { it.title })
        assertSame(events, SharedCalendars.withBusyTitles(events, cals.take(2), "Bezet"))
    }

    @Test
    fun `the address is found in an e-mail address, a calendar ID or a Google Calendar link`() {
        assertEquals("an@x.be", SharedCalendars.address("  an@x.be "))
        assertEquals("an@x.be", SharedCalendars.address("mailto:an@x.be"))
        assertEquals("abc123@group.calendar.google.com", SharedCalendars.address("abc123@group.calendar.google.com"))
        val cid = Base64.getEncoder().encodeToString("abc123@group.calendar.google.com".toByteArray()).trimEnd('=')
        assertEquals("abc123@group.calendar.google.com", SharedCalendars.address("https://calendar.google.com/calendar/u/0?cid=$cid"))
        assertEquals("an@x.be", SharedCalendars.address("https://calendar.google.com/calendar/embed?src=an%40x.be&ctz=Europe%2FBrussels"))
        assertEquals("an@x.be", SharedCalendars.address("https://calendar.google.com/calendar/u/0?cid=an@x.be"))
        assertNull(SharedCalendars.address("https://example.com/"))
        assertNull(SharedCalendars.address("geen adres"))
        assertNull(SharedCalendars.address(""))
    }
}
