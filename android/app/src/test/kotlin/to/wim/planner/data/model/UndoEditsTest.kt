package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.api.EventDraft
import java.time.ZoneId

/** The same scenarios as windows/src/lib/undoEdits.test.js: both apps undo a save the same way. */
class UndoEditsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val e = CalEvent(
        "c", "e", "Overleg", start = 1_000, end = 2_000, description = "oud", location = "Gent",
        free = false, projectId = "p1", colorId = "5",
    )

    @Test fun putsTheOldValuesBack() {
        val draft = EventDraft("Nieuw", 3_000, 4_000, false, description = "nieuw", location = "Brussel", free = true)
        val back = UndoEdits.eventDraft(e, draft)!!
        assertEquals("Overleg", back.title)
        assertEquals(1_000L, back.start)
        assertEquals(2_000L, back.end)
        assertEquals("oud", back.description)
        assertEquals("Gent", back.location)
        assertEquals(false, back.free)
        assertNull(back.style)
        // Writing it back changes exactly what the save changed.
        val fields = to.wim.planner.data.api.GoogleCalendarClient.changedFields(
            e.copy(title = "Nieuw", start = 3_000, end = 4_000, description = "nieuw", location = "Brussel", free = true), back, zone,
        )
        assertEquals(setOf("summary", "start", "end", "description", "location", "transparency"), fields.keys)
    }

    @Test fun leavesUntouchedFieldsAlone() {
        val back = UndoEdits.eventDraft(e, EventDraft("Overleg", 3_000, 4_000, false))!!
        assertNull(back.description)
        assertNull(back.location)
    }

    @Test fun restoresProjectAndOwnColorWhenTheyChanged() {
        val back = UndoEdits.eventDraft(e, EventDraft("Overleg", 1_000, 2_000, false, style = EventStyle.Choice("p2", null)))!!
        assertEquals(EventStyle.Choice("p1", "5"), back.style)
    }

    @Test fun noUndoWhenTheGuestsChanged() {
        assertNull(UndoEdits.eventDraft(e, EventDraft("Overleg", 1_000, 2_000, false, guests = listOf(Guest("a@b.c")))))
    }

    @Test fun togglEditIsTheOldEntry() {
        val entry = TimeEntry("t:1", "p", "Werk", start = 10, end = 20, togglProjectId = 7, togglTaskId = 8, billable = true)
        assertEquals(TogglEdit("Werk", 7, 10, 20, 8, true), UndoEdits.togglEdit(entry))
    }

    @Test fun putsTheRemindersBackOwnOrDefault() {
        val draft = EventDraft("Overleg", 1_000, 2_000, false, reminders = EventReminders.Choice(null))
        val own = e.copy(reminders = listOf(30))
        assertEquals(EventReminders.Choice(listOf(30)), UndoEdits.eventDraft(own, draft)!!.reminders)
        assertEquals(EventReminders.Choice(null), UndoEdits.eventDraft(e, draft.copy(reminders = EventReminders.Choice(listOf(10))))!!.reminders)
        assertNull(UndoEdits.eventDraft(e, EventDraft("Overleg", 1_000, 2_000, false))!!.reminders)
        // Writing the defaults back is useDefault.
        val fields = to.wim.planner.data.api.GoogleCalendarClient.changedFields(e.copy(reminders = listOf(10)), UndoEdits.eventDraft(e, draft.copy(reminders = EventReminders.Choice(listOf(10))))!!, zone)
        assertEquals(kotlinx.serialization.json.JsonObject(mapOf("useDefault" to kotlinx.serialization.json.JsonPrimitive(true))), fields["reminders"])
    }
}
