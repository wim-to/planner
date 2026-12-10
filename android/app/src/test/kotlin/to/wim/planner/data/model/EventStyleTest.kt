package to.wim.planner.data.model

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.ZoneId

/** The same scenarios as windows/src/lib/eventStyle.test.js: both apps follow one set of rules. */
class EventStyleTest {
    private val colors = mapOf("p1" to "#039BE5", "p2" to "#D50000")
    private val colorOf = { id: String -> colors[id] }
    private fun ev(colorId: String? = null, projectId: String? = null, autoColor: String? = null) =
        CalEvent("c", "e", "T", start = 0, end = 1, colorId = colorId, projectId = projectId, autoColor = autoColor)
    private fun priv(vararg p: Pair<String, String>) = JsonObject(mapOf("private" to JsonObject(p.associate { it.first to JsonPrimitive(it.second) })))

    @Test fun readsProjectAndAutoColorFromGoogle() {
        val raw = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"id":"e","summary":"T","start":{"dateTime":"2026-12-06T10:00:00+01:00"},"end":{"dateTime":"2026-12-06T11:00:00+01:00"},"colorId":"7","extendedProperties":{"private":{"plannerProject":"p1","plannerAutoColor":"7"}}}""",
        ).jsonObject
        val e = GoogleCalendarClient.parseEvent("c", raw, ZoneId.of("Europe/Brussels"))!!
        assertEquals("p1", e.projectId)
        assertEquals("7", e.autoColor)
        // And back: rawEvent keeps them.
        val again = GoogleCalendarClient.parseEvent("c", GoogleCalendarClient.rawEvent(e, ZoneId.of("Europe/Brussels")), ZoneId.of("Europe/Brussels"))!!
        assertEquals("p1", again.projectId)
        assertEquals("7", again.autoColor)
    }

    @Test fun ownColorBeatsProjectBeatsCalendar() {
        assertEquals("#D50000", EventStyle.color(ev("11"), "#039BE5", "#000000"))
        assertEquals("#0288D1", EventStyle.color(ev("7", autoColor = "7"), "#0288D1", "#000000"))
        assertEquals("#0288D1", EventStyle.color(ev(), "#0288D1", "#000000"))
        assertEquals("#123456", EventStyle.color(ev(), null, "#123456"))
        assertEquals("#F6BF26", EventStyle.color(ev("5"), null, "#123456"))
    }

    @Test fun colorPickedInGoogleCountsAsOwn() {
        assertEquals("3", EventStyle.ownColor(ev("3", autoColor = "7")))
        assertNull(EventStyle.ownColor(ev("7", autoColor = "7")))
        assertNull(EventStyle.ownColor(ev()))
    }

    @Test fun linkingAProjectWritesItAndTheNearestColor() {
        val near = GoogleCalendarClient.nearestColor("#039BE5")!!
        val f = EventStyle.fields(ev(), EventStyle.Choice("p1", null), colorOf)
        assertEquals(JsonPrimitive(near), f["colorId"])
        assertEquals(priv("plannerProject" to "p1", "plannerAutoColor" to near), f["extendedProperties"])
    }

    @Test fun ownColorOnProjectEventClearsTheAutomaticOne() {
        val near = GoogleCalendarClient.nearestColor("#039BE5")!!
        val f = EventStyle.fields(ev(near, "p1", near), EventStyle.Choice("p1", "4"), colorOf)
        assertEquals(JsonPrimitive("4"), f["colorId"])
        assertEquals(priv("plannerAutoColor" to ""), f["extendedProperties"])
    }

    @Test fun unlinkingClearsProjectAndItsColorButKeepsOwnColor() {
        val near = GoogleCalendarClient.nearestColor("#039BE5")!!
        val f = EventStyle.fields(ev(near, "p1", near), EventStyle.Choice(null, null), colorOf)
        assertEquals(JsonNull, f["colorId"])
        assertEquals(priv("plannerProject" to "", "plannerAutoColor" to ""), f["extendedProperties"])
        val g = EventStyle.fields(ev("4", "p1"), EventStyle.Choice(null, "4"), colorOf)
        assertEquals(setOf("extendedProperties"), g.keys)
        assertEquals(priv("plannerProject" to ""), g["extendedProperties"])
    }

    @Test fun nothingChangedWritesNothing() {
        val near = GoogleCalendarClient.nearestColor("#039BE5")!!
        assertTrue(EventStyle.fields(ev(near, "p1", near), EventStyle.Choice("p1", null), colorOf).isEmpty())
        assertTrue(EventStyle.fields(ev("9"), EventStyle.Choice(null, "9"), colorOf).isEmpty())
    }

    @Test fun projectWhoseColorChangedGetsTheNewNearestColor() {
        val f = EventStyle.fields(ev("7", "p2", "7"), EventStyle.Choice("p2", null), colorOf)
        assertEquals(JsonPrimitive("11"), f["colorId"])
        assertEquals(priv("plannerAutoColor" to "11"), f["extendedProperties"])
    }

    @Test fun newEventOnlyGetsTheFieldsItHas() {
        assertTrue(EventStyle.newFields(EventStyle.Choice(null, null), colorOf).isEmpty())
        assertEquals(mapOf("colorId" to JsonPrimitive("2")), EventStyle.newFields(EventStyle.Choice(null, "2"), colorOf))
        val near = GoogleCalendarClient.nearestColor("#D50000")!!
        assertEquals(
            mapOf("colorId" to JsonPrimitive(near), "extendedProperties" to priv("plannerProject" to "p2", "plannerAutoColor" to near)),
            EventStyle.newFields(EventStyle.Choice("p2", null), colorOf),
        )
    }

    @Test fun queuedPatchesKeepTheOtherExtendedProperties() {
        val a = JsonObject(mapOf("extendedProperties" to priv("plannerProject" to "p1", "plannerAutoColor" to "7")))
        val b = JsonObject(mapOf("colorId" to JsonPrimitive("4"), "extendedProperties" to priv("plannerAutoColor" to "")))
        assertEquals(
            JsonObject(mapOf("extendedProperties" to priv("plannerProject" to "p1", "plannerAutoColor" to ""), "colorId" to JsonPrimitive("4"))),
            Outbox.mergeBodies(a, b),
        )
    }

    @Test fun setOnAnyWritableEventInvitationsTooNeverOnASlotOrPhoneCalendar() {
        assertTrue(EventStyle.canSet(writable = true, isSlot = false))
        assertEquals(false, EventStyle.canSet(writable = false, isSlot = false))
        assertEquals(false, EventStyle.canSet(writable = true, isSlot = true))
        assertEquals(false, EventStyle.canSet(writable = true, isSlot = false, onDevice = true))
    }

    @Test fun onlyStyleWhenNothingElseChanges() {
        val z = ZoneId.of("Europe/Brussels")
        val e = CalEvent("c", "e", "T", start = 0, end = 3_600_000, description = "d", location = "l")
        val same = EventDraft(title = "T", start = 0, end = 3_600_000, allDay = false, description = "d", location = "l", style = EventStyle.Choice("p1", null))
        assertTrue(EventStyle.onlyStyle(e, "c", same, z))
        assertEquals(false, EventStyle.onlyStyle(e, "other", same, z))
        assertEquals(false, EventStyle.onlyStyle(e, "c", same.copy(title = "New"), z))
        assertEquals(false, EventStyle.onlyStyle(e, "c", same.copy(end = 7_200_000), z))
        assertEquals(false, EventStyle.onlyStyle(e, "c", same.copy(guests = emptyList()), z))
        assertEquals(false, EventStyle.onlyStyle(e, "c", same.copy(style = null), z))
    }

    @Test fun remindersAreYourOwnTooSoTheGuestsAreNotTold() {
        val z = ZoneId.of("Europe/Brussels")
        val e = CalEvent("c", "e", "T", start = 0, end = 3_600_000, description = "d", location = "l")
        val reminders = EventDraft(title = "T", start = 0, end = 3_600_000, allDay = false, reminders = EventReminders.Choice(listOf(10)))
        assertTrue(EventStyle.onlyStyle(e, "c", reminders, z))
        assertTrue(EventStyle.onlyStyle(e, "c", reminders.copy(style = EventStyle.Choice("p1", null)), z))
        assertEquals(false, EventStyle.onlyStyle(e, "c", reminders.copy(title = "New"), z))
        // The same reminders as the event has: nothing changes.
        assertEquals(false, EventStyle.onlyStyle(e.copy(reminders = listOf(10)), "c", reminders, z))
    }
}
