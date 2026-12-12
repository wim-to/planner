package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CalendarOrderTest {
    private val cals = listOf(
        CalendarInfo("sub", "Sub", accessRole = "reader"),
        CalendarInfo("me", "Me", accessRole = "owner"),
        CalendarInfo("team", "Team", accessRole = "owner"),
        CalendarInfo("new", "New", accessRole = "owner"),
    )

    @Test
    fun `without an order your own calendars come first`() {
        assertEquals(listOf("me", "team", "new", "sub"), CalendarOrder.sort(cals, emptyList()).map { it.id })
    }

    @Test
    fun `the listed calendars come first in their order, the rest after`() {
        assertEquals(listOf("sub", "team", "me", "new"), CalendarOrder.sort(cals, listOf("sub", "team", "gone")).map { it.id })
    }

    @Test
    fun `the order is kept in the synced settings and only written once set`() {
        val doc = JsonObject(mapOf("calOrder" to JsonArray(listOf(JsonPrimitive("b"), JsonPrimitive(3), JsonPrimitive("a")))))
        val s = SettingsCodec.decode(doc)
        assertEquals(listOf("b", "a"), s.calOrder)
        assertEquals(listOf("b", "a"), SettingsCodec.decode(SettingsCodec.encode(s)).calOrder)
        assertFalse("calOrder" in SettingsCodec.encode(PlannerSettings()))
    }
}
