package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.R
import to.wim.planner.ui.calendar.ItemMark

class ItemKindTest {
    private val event = CalEvent("work", "e", "Overleg", start = 0, end = 1)
    private val task = Task(id = "t", kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "s", title = "Bellen")

    @Test
    fun `guests, out of office and a working location make no other kind`() {
        val item = AgendaItem("e", "Overleg", 0, 1, false, "#336699", event = event)
        assertEquals(ItemKind.EVENT, ItemKind.of(item))
        assertEquals(ItemKind.EVENT, ItemKind.of(item.copy(event = event.copy(attendees = listOf(Attendee("a@example.com"))))))
        assertEquals(ItemKind.EVENT, ItemKind.of(item.copy(event = event.copy(eventType = StatusEvents.AWAY))))
        assertEquals(ItemKind.SLOT, ItemKind.of(item.copy(slot = true)))
        assertEquals(ItemKind.TASK, ItemKind.of(item.copy(event = null, task = task)))
    }

    @Test
    fun `an appointment has no icon, a slot its list and a task its tick`() {
        assertNull(ItemMark.icon(ItemMark.of(event, null, false)))
        assertNull(ItemMark.label(ItemKind.EVENT))
        assertEquals("AutoMirrored.Outlined.ListAlt", ItemMark.icon(ItemMark.of(event, null, true))?.name)
        assertEquals("Outlined.TaskAlt", ItemMark.icon(ItemMark.of(null, task, false))?.name)
        // Every kind but an appointment says what it is: the fill is the same for all (Wim, 2026-12-30). A routine draws its own.
        assertEquals(listOf(R.string.kind_slot, R.string.kind_task), listOf(ItemKind.SLOT, ItemKind.TASK).map(ItemMark::label))
    }
}
