package to.wim.planner.data.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.model.EventReminders.Key
import to.wim.planner.data.model.EventReminders.Name

class EventRemindersTest {
    private fun json(s: String): JsonObject = Json.parseToJsonElement(s).jsonObject

    @Test
    fun sameChoice() {
        assertTrue(EventReminders.same(null, null))
        assertFalse(EventReminders.same(null, emptyList()))
        assertTrue(EventReminders.same(listOf(30, 10), listOf(10, 30)))
        assertFalse(EventReminders.same(listOf(10), listOf(10, 30)))
    }

    @Test
    fun bodyUsesDefaultsOrReplacesThemKeepingEmail() {
        assertEquals(json("""{"useDefault":true}"""), EventReminders.body(null))
        assertEquals(json("""{"useDefault":false,"overrides":[]}"""), EventReminders.body(emptyList()))
        val raw = json("""{"reminders":{"useDefault":false,"overrides":[{"method":"email","minutes":1440},{"method":"popup","minutes":5}]}}""")
        val others = EventReminders.others(raw)
        assertEquals(
            json("""{"useDefault":false,"overrides":[{"method":"email","minutes":1440},{"method":"popup","minutes":10},{"method":"popup","minutes":30}]}"""),
            EventReminders.body(listOf(30, 10), others),
        )
        assertEquals(emptyList<Any>(), EventReminders.others(json("""{"reminders":{"useDefault":true}}""")))
        assertEquals(emptyList<Any>(), EventReminders.others(null))
    }

    @Test
    fun neverMoreThanGoogleTakes() {
        val raw = json("""{"reminders":{"useDefault":false,"overrides":[{"method":"email","minutes":60},{"method":"email","minutes":120}]}}""")
        val body = EventReminders.body(listOf(0, 5, 10, 15, 30), EventReminders.others(raw))
        assertEquals(EventReminders.MAX, (body["overrides"] as kotlinx.serialization.json.JsonArray).size)
    }

    @Test
    fun addOffersWhatIsNotThereYet() {
        assertEquals(listOf(0, 5, 15, 30, 120, 1440, 2880, 10080), EventReminders.choices(listOf(10, 60), false))
        assertEquals(listOf(2340, 9540), EventReminders.choices(listOf(900), true))
        assertEquals(emptyList<Int>(), EventReminders.choices(listOf(0, 5, 10, 15, 30), false))
        assertEquals(emptyList<Int>(), EventReminders.choices(listOf(0, 5), false, max = 2))
    }

    @Test
    fun namesWithTimes() {
        assertEquals(Name(Key.AT_START, 0), EventReminders.describe(0, false))
        assertEquals(Name(Key.MINUTES, 10), EventReminders.describe(10, false))
        assertEquals(Name(Key.MINUTES, 90), EventReminders.describe(90, false))
        assertEquals(Name(Key.HOURS, 2), EventReminders.describe(120, false))
        assertEquals(Name(Key.DAYS, 1), EventReminders.describe(1440, false))
        assertEquals(Name(Key.WEEKS, 1), EventReminders.describe(10080, false))
    }

    @Test
    fun namesForAWholeDay() {
        assertEquals(Name(Key.ON_DAY, 0, 0), EventReminders.describe(0, true))
        assertEquals(Name(Key.DAYS_AT, 1, 540), EventReminders.describe(900, true))
        assertEquals(Name(Key.DAYS_AT, 2, 540), EventReminders.describe(2340, true))
        assertEquals(Name(Key.WEEKS_AT, 1, 540), EventReminders.describe(9540, true))
        assertEquals(Name(Key.DAYS_AT, 1, 0), EventReminders.describe(1440, true))
    }

    @Test
    fun setInAWritableGoogleCalendarOnly() {
        assertTrue(EventReminders.canSet(writable = true, isSlot = false, status = false))
        assertFalse(EventReminders.canSet(writable = false, isSlot = false, status = false))
        assertFalse(EventReminders.canSet(writable = true, isSlot = true, status = false))
        assertFalse(EventReminders.canSet(writable = true, isSlot = false, status = true))
        assertFalse(EventReminders.canSet(writable = true, isSlot = false, status = false, onDevice = true))
    }
}
