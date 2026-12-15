package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlotCalendarTest {
    private val calendars = listOf(
        CalendarInfo(id = "team", name = "Team", accessRole = "owner"),
        CalendarInfo(id = "other@x", name = "Other", accessRole = "owner", primary = true, acct = "g2"),
        CalendarInfo(id = "me@x", name = "Me", accessRole = "owner", primary = true),
    )
    private val project = Project(id = "p", name = "Website", color = "#111111")

    @Test
    fun `a project without a choice keeps its slots in the main account's own calendar`() {
        assertEquals("me@x", SlotCalendar.default(calendars))
        assertEquals("me@x", SlotCalendar.of(project, calendars))
    }

    @Test
    fun `a chosen calendar wins and without calendars there is none`() {
        assertEquals("team", SlotCalendar.of(project.copy(slotCal = "team"), calendars))
        assertNull(SlotCalendar.of(project, emptyList()))
        assertNull(SlotCalendar.of(null, calendars))
        assertEquals("other@x", SlotCalendar.default(calendars.take(2)))
    }
}
