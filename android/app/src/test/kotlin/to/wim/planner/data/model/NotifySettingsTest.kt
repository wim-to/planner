package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NotifySettingsTest {
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    @Test
    fun `defaults when the notify key is missing`() {
        val n = SettingsCodec.decode(json("{}")).notify
        assertEquals(NotifySettings(raw = n.raw), n)
        assertEquals(9 * 60, n.allDayMinute)
    }

    @Test
    fun `reads the web app's field names and rejects odd values`() {
        val n = SettingsCodec.decode(
            json("""{"notify":{"events":false,"taskPlanning":true,"taskDeadline":false,"lead":1440,"allDayTime":"07:45","longRunningHours":4}}"""),
        ).notify
        assertEquals(false, n.events)
        assertEquals(false, n.taskDeadline)
        assertEquals(1440, n.lead)
        assertEquals(7 * 60 + 45, n.allDayMinute)
        assertEquals(4, n.longRunningHours)
        val odd = SettingsCodec.decode(json("""{"notify":{"lead":7,"allDayTime":"25:00","longRunningHours":3}}""")).notify
        assertEquals(15, odd.lead)
        assertEquals("09:00", odd.allDayTime)
        assertEquals(8, odd.longRunningHours)
    }

    @Test
    fun `routine notification settings are read and written with the web app's names`() {
        val n = SettingsCodec.decode(json("""{"notify":{"routines":false,"routineSupply":false,"routinesMuted":["Medicatie","",3]}}""")).notify
        assertEquals(false, n.routines)
        assertEquals(false, n.routineSupply)
        assertEquals(listOf("Medicatie", ""), n.routinesMuted)
        val d = SettingsCodec.decode(json("{}")).notify
        assertEquals(true, d.routines)
        assertEquals(true, d.routineSupply)
        assertEquals(emptyList<String>(), d.routinesMuted)
        val out = SettingsCodec.encode(SettingsCodec.decode(json("{}")).let { it.copy(notify = it.notify.copy(routinesMuted = listOf("Planten"))) })["notify"] as JsonObject
        assertEquals(SettingsCodec.decode(json("""{"notify":$out}""")).notify.routinesMuted, listOf("Planten"))
    }

    @Test
    fun `encoding keeps notify keys this app does not know`() {
        val s = SettingsCodec.decode(json("""{"notify":{"lead":30,"sound":"bell"}}"""))
        val out = SettingsCodec.encode(s.copy(notify = s.notify.copy(events = false)))
        val n = out["notify"] as JsonObject
        assertEquals(JsonPrimitive("bell"), n["sound"])
        assertEquals(JsonPrimitive(false), n["events"])
        assertEquals(JsonPrimitive(30), n["lead"])
        assertEquals(JsonPrimitive("09:00"), n["allDayTime"])
    }
}
