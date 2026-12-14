package to.wim.planner.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.ui.components.PageScroll.Spot

class PageScrollTest {
    @Test
    fun forwardOpensAtTheTopAndBackReturnsToTheSpot() {
        // The list, scrolled to 800, opens Agenda's.
        val (stack, open) = PageScroll.move(emptyList(), Spot("list", 800, -120f, 40f), "calendars")
        assertEquals(Spot("calendars", 0), open)
        // Agenda's, scrolled to 1500, opens one calendar.
        val (deeper, cal) = PageScroll.move(stack, Spot("calendars", 1500), "calendar:x")
        assertEquals(0, cal.pos)
        // Back to Agenda's: its spot; then back to the list: its spot and bar.
        val (back1, atCalendars) = PageScroll.move(deeper, Spot("calendar:x", 300), "calendars")
        assertEquals(1500, atCalendars.pos)
        val (back2, atList) = PageScroll.move(back1, Spot("calendars", 1400), "list")
        assertEquals(Spot("list", 800, -120f, 40f), atList)
        assertEquals(emptyList<Spot>(), back2)
    }

    @Test
    fun aPageOpenedAgainFromTheListStartsAtTheTop() {
        val (stack, _) = PageScroll.move(emptyList(), Spot("list", 200), "display")
        val (back, _) = PageScroll.move(stack, Spot("display", 900), "list")
        val (_, again) = PageScroll.move(back, Spot("list", 200), "display")
        assertEquals(0, again.pos)
    }

    @Test
    fun spotsSurviveTheirTextForm() {
        val s = Spot("(CALENDAR, a\tb)", 42, -3.5f, 7f)
        assertEquals(s, PageScroll.decode(PageScroll.encode(s)))
        assertEquals(null, PageScroll.decode("nonsense"))
    }
}
