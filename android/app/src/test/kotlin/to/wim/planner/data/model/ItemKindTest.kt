package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.ui.calendar.ItemMark

class ItemKindTest {
    private val event = CalEvent("work", "e", "Overleg", start = 0, end = 1)
    private val task = Task(id = "t", kind = SourceKind.NOTION, url = "", projectId = "p", sourceKey = "s", title = "Bellen")

    @Test
    fun `an appointment never has an icon, a slot and a routine always, a task when there is room`() {
        assertEquals(listOf(false, true, false, true), ItemKind.entries.map { it.marked(narrow = true) })
        assertEquals(listOf(false, true, true, true), ItemKind.entries.map { it.marked(narrow = false) })
    }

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
    fun `the calendar draws the same rule`() {
        assertNull(ItemMark.icon(ItemMark.of(event, null, false), narrow = false))
        assertEquals("AutoMirrored.Outlined.ListAlt", ItemMark.icon(ItemMark.of(event, null, true), narrow = true)?.name)
        assertEquals("Outlined.TaskAlt", ItemMark.icon(ItemMark.of(null, task, false), narrow = false)?.name)
        assertNull(ItemMark.icon(ItemMark.of(null, task, false), narrow = true))
    }
}
