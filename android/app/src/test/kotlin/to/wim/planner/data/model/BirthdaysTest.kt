package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.LocalDate
import java.time.ZoneId

class BirthdaysTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun `only a birthday with a contact has one`() {
        assertEquals("people/c1", Birthdays.contactOf(json("""{"birthdayProperties":{"type":"birthday","contact":"people/c1"}}""")))
        assertEquals("people/c1", Birthdays.contactOf(json("""{"birthdayProperties":{"contact":"people/c1"}}""")))
        assertNull(Birthdays.contactOf(json("""{"birthdayProperties":{"type":"anniversary","contact":"people/c1"}}""")))
        assertNull(Birthdays.contactOf(json("""{"birthdayProperties":{"type":"birthday"}}""")))
        assertNull(Birthdays.contactOf(json("""{"birthdayProperties":{"contact":"../x"}}""")))
        assertNull(Birthdays.contactOf(json("""{}""")))
    }

    @Test
    fun `the year of birth, primary first`() {
        assertEquals(1980, Birthdays.birthYearOf(json("""{"birthdays":[{"date":{"month":3,"day":4}},{"date":{"year":1980}}]}""")))
        assertEquals(1981, Birthdays.birthYearOf(json("""{"birthdays":[{"date":{"year":1970}},{"metadata":{"primary":true},"date":{"year":1981}}]}""")))
        assertNull(Birthdays.birthYearOf(json("""{"birthdays":[{"date":{"month":3,"day":4}}]}""")))
        assertNull(Birthdays.birthYearOf(json("""{}""")))
    }

    @Test
    fun `the age is added to the title when the year is known`() {
        assertEquals(42, Birthdays.ageOn(1984, day(2026, 12, 9), zone))
        assertNull(Birthdays.ageOn(2026, day(2026, 12, 9), zone))
        assertNull(Birthdays.ageOn(null, day(2026, 12, 9), zone))
        val event = GoogleCalendarClient.parseEvent(
            "me@x.com#birthdays",
            json("""{"id":"b1","eventType":"birthday","summary":"Jan","start":{"date":"2026-12-09"},"end":{"date":"2026-12-10"},"birthdayProperties":{"type":"birthday","contact":"people/c1"}}"""),
            zone,
        )!!
        assertEquals("people/c1", event.birthdayContact)
        val other = event.copy(id = "b2", title = "Els", birthdayContact = "people/c2")
        val plain = event.copy(id = "b3", title = "Piet", birthdayContact = null)
        val out = Birthdays.withAges(listOf(event, other, plain), mapOf("people/c1" to 1984, "people/c2" to null), zone)
        assertEquals(listOf("Jan (42)", "Els", "Piet"), out.map { it.title })
    }
}
