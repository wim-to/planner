package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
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

    @Test
    fun `the keys of the old Compact setting stay in the synced document`() {
        val doc = Json.parseToJsonElement("""{"compactOrder":["a"],"cal":{"a":{"on":true,"compact":true,"icon":"cake","away":false,"location":false}}}""").jsonObject
        val out = SettingsCodec.encode(SettingsCodec.decode(doc))
        assertEquals(doc["compactOrder"], out["compactOrder"])
        val cal = out.getValue("cal").jsonObject.getValue("a").jsonObject
        for (k in listOf("compact", "icon", "away", "location")) assertEquals(doc.getValue("cal").jsonObject.getValue("a").jsonObject[k], cal[k])
    }
}
