package to.wim.planner.data.model

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.EventDraft
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.Instant
import java.time.ZoneId

/** The same scenarios as windows/src/lib/eventExtras.test.js. */
class EventExtrasTest {
    private val brussels = ZoneId.of("Europe/Brussels")
    private val newYork = ZoneId.of("America/New_York")
    private fun ms(text: String) = Instant.parse(text).toEpochMilli()
    private fun json(text: String) = PlannerJson.parseToJsonElement(text).jsonObject

    @Test fun onlyDriveLinksCanBeAttached() {
        val id = "1AbCdEfGhIjKlMnOp"
        assertEquals("document", EventExtras.driveLink(" https://docs.google.com/document/d/$id/edit?usp=sharing ")?.kind)
        assertEquals("spreadsheet", EventExtras.driveLink("https://docs.google.com/spreadsheets/d/$id/edit#gid=0")?.kind)
        assertEquals("form", EventExtras.driveLink("https://docs.google.com/forms/d/e/$id/viewform")?.kind)
        assertEquals(EventExtras.DriveLink("https://drive.google.com/file/d/$id/view", "file"), EventExtras.driveLink("https://drive.google.com/file/d/$id/view"))
        assertEquals("file", EventExtras.driveLink("https://drive.google.com/open?id=$id")?.kind)
        for (x in listOf("", "report.pdf", "https://example.com/d/$id", "https://drive.google.com/drive/my-drive", "http://drive.google.com/file/d/$id", "https://drive.google.com.example.com/file/d/$id")) {
            assertNull(x, EventExtras.driveLink(x))
        }
    }

    @Test fun filesAddedOrTakenOutHereGoOnTheFilesTheEventHasNow() {
        fun f(vararg n: String) = n.map { Attachment(it, it) }
        assertEquals(f("a", "b", "c"), EventExtras.rebase(f("a"), f("a", "c"), f("a", "b")))
        assertEquals(f("b", "c"), EventExtras.rebase(f("a", "b"), f("b"), f("a", "b", "c")))
        assertEquals(f("b", "c"), EventExtras.rebase(f("a", "b"), f("a", "b", "c"), f("b", "c")))
    }

    @Test fun pickedFilesAreAddedOnceUpToTheLimit() {
        val own = listOf(Attachment("u1", "Own"))
        val picked = listOf(Attachment("u1", "Again", "m"), Attachment("u2", "Plan", "m"), Attachment("u3"))
        assertEquals(listOf(Attachment("u1", "Own"), Attachment("u2", "Plan", "m"), Attachment("u3", "File")), EventExtras.addPicked(own, picked, "File"))
        assertEquals(EventExtras.MAX_ATTACHMENTS, EventExtras.addPicked(own, List(40) { Attachment("p$it", "x") }, "File").size)
    }

    @Test fun guestRightsStartAsGoogleHasThem() {
        assertEquals(GuestRights(), EventExtras.rights(JsonObject(emptyMap())))
        assertEquals(GuestRights(true, false, false), EventExtras.rights(json("""{"guestsCanModify":true,"guestsCanInviteOthers":false,"guestsCanSeeOtherGuests":false}""")))
        assertEquals(GuestRights(true, true, true), EventExtras.withModify(GuestRights(false, false, false), true))
        assertEquals(GuestRights(false, false, true), EventExtras.withInvite(GuestRights(true, true, true), false))
    }

    @Test fun anOptionalGuestIsWrittenAndCounts() {
        val raw = json("""{"a":[{"email":"me@x.com","self":true},{"email":"a@x.com","responseStatus":"accepted"},{"email":"b@x.com","optional":true}]}""").a("a")
        val list = listOf(Guest("a@x.com"), Guest("b@x.com", optional = true))
        val next = Guests.setOptional(Guests.setOptional(list, "A@x.com", true), "b@x.com", false)
        assertTrue(Guests.changed(list, next))
        assertFalse(Guests.changed(list, list.reversed()))
        assertEquals(
            """[{"email":"me@x.com","self":true},{"email":"a@x.com","responseStatus":"accepted","optional":true},{"email":"b@x.com","optional":false},{"email":"c@x.com","optional":true}]""",
            Guests.merge(raw, next + Guest("c@x.com", optional = true)).toString(),
        )
    }

    @Test fun visibilityMeetAndWhatACalendarAllows() {
        assertEquals(listOf("public", "private", "default"), listOf("public", "confidential", null).map(EventExtras::visibility))
        assertEquals("hangoutsMeet", EventExtras.newMeet("r").o("createRequest").o("conferenceSolutionKey").s("type"))
        assertNotEquals(EventExtras.newMeet(), EventExtras.newMeet())
        fun meet(types: String?) = GoogleCalendarClient.parseCalendar(json("""{"id":"c"${types?.let { ""","conferenceProperties":{"allowedConferenceSolutionTypes":[$it]}""" }.orEmpty()}}"""))!!.meet
        assertEquals(listOf(true, false, true), listOf(meet("\"hangoutsMeet\""), meet("\"eventHangout\""), meet(null)))
    }

    @Test fun anotherZoneKeepsTheClockTimes() {
        // 10:00 in Brussels, in winter.
        assertEquals(ms("2026-12-22T15:00:00Z"), EventExtras.rezone(ms("2026-12-22T09:00:00Z"), brussels, newYork))
        assertFalse(EventExtras.sameClock(ms("2026-12-22T09:00:00Z"), brussels, newYork))
        assertTrue(EventExtras.sameClock(ms("2026-12-22T09:00:00Z"), brussels, ZoneId.of("Europe/Paris")))
        val body = json("""{"start":{"dateTime":"2026-10-05T10:00:00+02:00","timeZone":"Europe/Brussels"},"end":{"dateTime":"2026-10-05T11:00:00+02:00"},"recurrence":["RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261214T225959Z","EXDATE:X"]}""")
        val out = EventExtras.inZone(body, brussels, newYork)
        assertEquals("""{"dateTime":"2026-10-05T10:00:00-04:00","timeZone":"America/New_York"}""", out["start"].toString())
        assertEquals("""["RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261215T045959Z","EXDATE:X"]""", out["recurrence"].toString())
        val day = json("""{"start":{"date":"2026-10-05"}}""")
        assertEquals(day, EventExtras.inZone(day, brussels, newYork))
    }

    @Test fun theZoneShowsWhenItsClockDiffersOrWhileChanging() {
        val start = ms("2026-12-22T09:00:00Z")
        val end = ms("2026-12-22T10:00:00Z")
        val paris = ZoneId.of("Europe/Paris")
        assertTrue(EventExtras.showsZone(newYork, brussels, start, end, editing = false))
        assertFalse(EventExtras.showsZone(brussels, brussels, start, end, editing = false))
        assertFalse("another name, the same clock", EventExtras.showsZone(paris, brussels, start, end, editing = false))
        assertTrue(EventExtras.showsZone(brussels, brussels, start, end, editing = true))
        // Denver goes to summer time at 09:00 UTC, Phoenix never does.
        val phoenix = ZoneId.of("America/Phoenix")
        val denver = ZoneId.of("America/Denver")
        assertTrue("the clock changes in between", EventExtras.showsZone(phoenix, denver, ms("2026-03-08T08:00:00Z"), ms("2026-03-08T10:00:00Z"), editing = false))
    }

    @Test fun theZonesToChooseFrom() {
        val list = EventExtras.zones("Europe/Brussels", "Etc/GMT+5")
        assertEquals("Europe/Brussels", list.first())
        assertEquals(list.size, list.toSet().size)
        assertTrue("Etc/GMT+5" in list && "UTC" in list)
        val summer = ms("2026-07-01T12:00:00Z")
        assertEquals("New York (GMT-4)", EventExtras.zoneName("America/New_York", summer))
        assertEquals("Kolkata (GMT+5:30)", EventExtras.zoneName("Asia/Kolkata", summer))
        assertEquals("Abidjan (GMT)", EventExtras.zoneName("Africa/Abidjan", summer))
    }

    @Test fun theOptionsSurviveARoundTripAndUndoPutsThemBack() {
        val raw = json("""{"id":"e","start":{"dateTime":"2026-12-22T10:00:00Z","timeZone":"Asia/Tokyo"},"end":{"dateTime":"2026-12-22T11:00:00Z"},"guestsCanModify":true,
            "attachments":[{"fileUrl":"https://drive.google.com/file/d/1","title":"Plan"}],"conferenceData":{"conferenceId":"x"},"visibility":"public"}""")
        val e = GoogleCalendarClient.parseEvent("c", raw, brussels)!!
        assertEquals(e, GoogleCalendarClient.parseEvent("c", GoogleCalendarClient.rawEvent(e, brussels), brussels))
        assertEquals(e, PlannerJson.decodeFromString(CalEvent.serializer(), PlannerJson.encodeToString(CalEvent.serializer(), e)))

        val draft = EventDraft(e.title, e.start, e.end, false, timeZone = "Europe/Paris", visibility = "private", conference = JsonNull, rights = GuestRights(), attachments = emptyList())
        val fields = GoogleCalendarClient.changedFields(e, draft, brussels)
        assertEquals(setOf("start", "end", "visibility", "conferenceData", "guestsCanModify", "guestsCanInviteOthers", "guestsCanSeeOtherGuests", "attachments"), fields.keys)
        assertEquals(JsonNull, fields["conferenceData"])
        assertEquals("Europe/Paris", (fields["start"] as JsonObject).s("timeZone"))
        assertFalse(EventStyle.onlyStyle(e, "c", draft, brussels))

        val back = UndoEdits.eventDraft(e, draft)!!
        assertEquals(listOf("Asia/Tokyo", "public", e.conference, e.rights, e.attachments), listOf(back.timeZone, back.visibility, back.conference, back.rights, back.attachments))
        // Only another time: it keeps its own zone, and nothing else is written.
        val moved = GoogleCalendarClient.changedFields(e, EventDraft(e.title, e.start + 1, e.end + 1, false), brussels)
        assertEquals(setOf("start", "end"), moved.keys)
        assertEquals(JsonPrimitive("Asia/Tokyo"), (moved["start"] as JsonObject)["timeZone"])
    }
}
