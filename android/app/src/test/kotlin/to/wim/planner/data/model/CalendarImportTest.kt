package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64

class CalendarImportTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun ics(vararg lines: String) = (listOf("BEGIN:VCALENDAR", "VERSION:2.0") + lines + "END:VCALENDAR").joinToString("\r\n")

    private fun utc(iso: String) = Instant.parse(iso).toEpochMilli()

    private fun local(iso: String) = LocalDateTime.parse(iso).atZone(zone).toInstant().toEpochMilli()

    private fun day(iso: String) = LocalDate.parse(iso).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun eid(text: String) = Base64.getEncoder().encodeToString(text.toByteArray()).trimEnd('=')

    private fun events(link: String, now: Long = 0) = (CalendarImport.parseLink(link, zone, now) as CalendarLink.Events).events

    @Test
    fun `one event with a time zone, location and an escaped description`() {
        val list = CalendarImport.parseIcs(
            ics(
                "BEGIN:VEVENT", "UID:1@x", "SUMMARY:Overleg\\, team",
                "DTSTART;TZID=Europe/Brussels:20261208T100000", "DTEND;TZID=Europe/Brussels:20261208T113000",
                "LOCATION:Zaal 2", "DESCRIPTION:Eerste regel\\nTweede", " regel",
                "BEGIN:VALARM", "DESCRIPTION:Alarm", "END:VALARM", "END:VEVENT",
            ),
            zone,
        )
        assertEquals(1, list.size)
        val ev = list[0]
        assertEquals("Overleg, team", ev.title)
        assertEquals(utc("2026-12-08T09:00:00Z"), ev.start)
        assertEquals(utc("2026-12-08T10:30:00Z"), ev.end)
        assertFalse(ev.allDay)
        assertEquals("Zaal 2", ev.location)
        assertEquals("Eerste regel\nTweederegel", ev.description)
    }

    @Test
    fun `UTC times, summer time and Outlook time zone names`() {
        val (a, b, c) = CalendarImport.parseIcs(
            ics(
                "BEGIN:VEVENT", "DTSTART:20261208T100000Z", "DURATION:PT45M", "END:VEVENT",
                "BEGIN:VEVENT", "DTSTART;TZID=\"Europe/Brussels\":20260701T100000", "END:VEVENT",
                "BEGIN:VEVENT", "DTSTART;TZID=Romance Standard Time:20261208T100000", "DTEND;TZID=Romance Standard Time:20261208T110000", "END:VEVENT",
            ),
            ZoneId.of("UTC"),
        )
        assertEquals(utc("2026-12-08T10:00:00Z"), a.start)
        assertEquals(utc("2026-12-08T10:45:00Z"), a.end)
        assertEquals(utc("2026-07-01T08:00:00Z"), b.start)
        assertEquals(3_600_000L, b.end - b.start)
        assertEquals(utc("2026-12-08T09:00:00Z"), c.start)
    }

    @Test
    fun `all-day events end on the day after, as in Google`() {
        val (one, two, noEnd) = CalendarImport.parseIcs(
            ics(
                "BEGIN:VEVENT", "SUMMARY:Vrij", "DTSTART;VALUE=DATE:20261224", "DTEND;VALUE=DATE:20261225", "END:VEVENT",
                "BEGIN:VEVENT", "DTSTART;VALUE=DATE:20261224", "DTEND;VALUE=DATE:20261227", "END:VEVENT",
                "BEGIN:VEVENT", "DTSTART;VALUE=DATE:20261231", "END:VEVENT",
            ),
            zone,
        )
        assertTrue(one.allDay)
        assertEquals(day("2026-12-24"), one.start)
        assertEquals(day("2026-12-25"), one.end)
        assertEquals(day("2026-12-27"), two.end)
        assertEquals(day("2027-01-01"), noEnd.end)
    }

    @Test
    fun `floating times are this device's time`() {
        val ev = CalendarImport.parseIcs(ics("BEGIN:VEVENT", "DTSTART:20261208T100000", "DTEND:20261208T120000", "END:VEVENT"), zone).single()
        assertEquals(local("2026-12-08T10:00"), ev.start)
        assertEquals(local("2026-12-08T12:00"), ev.end)
    }

    @Test
    fun `a repeating event keeps its rules, its changed occurrences are left out`() {
        val list = CalendarImport.parseIcs(
            ics(
                "BEGIN:VEVENT", "UID:s@x", "SUMMARY:Wekelijks", "DTSTART:20261208T100000Z",
                "RRULE:FREQ=WEEKLY;COUNT=5", "EXDATE:20261215T100000Z", "END:VEVENT",
                "BEGIN:VEVENT", "UID:s@x", "RECURRENCE-ID:20261222T100000Z", "DTSTART:20261222T110000Z", "END:VEVENT",
            ),
            zone,
        )
        assertEquals(1, list.size)
        assertEquals(listOf("RRULE:FREQ=WEEKLY;COUNT=5", "EXDATE:20261215T100000Z"), list[0].recurrence)
    }

    @Test
    fun `a repeating event keeps the time zone it repeats in, with a name Google knows`() {
        fun event(tz: String) = CalendarImport.parseIcs(
            ics("BEGIN:VEVENT", "DTSTART;TZID=$tz:20261208T090000", "RRULE:FREQ=WEEKLY", "EXDATE;TZID=$tz:20261215T090000", "END:VEVENT"),
            zone,
        ).single()
        val ny = event("Eastern Standard Time")
        assertEquals("America/New_York", ny.timeZone)
        assertEquals(listOf("RRULE:FREQ=WEEKLY", "EXDATE;TZID=America/New_York:20261215T090000"), ny.recurrence)
        // A name nobody knows is this device's zone, for the start as for the skipped day.
        val own = event("Mijn zone")
        assertEquals(null, own.timeZone)
        assertEquals("EXDATE;TZID=${zone.id}:20261215T090000", own.recurrence[1])
        val once = CalendarImport.parseIcs(ics("BEGIN:VEVENT", "DTSTART;TZID=America/New_York:20261208T090000", "END:VEVENT"), zone).single()
        assertEquals(null, once.timeZone)
    }

    @Test
    fun `cancellations and broken events give nothing`() {
        assertTrue(CalendarImport.parseIcs(ics("METHOD:CANCEL", "BEGIN:VEVENT", "DTSTART:20261208T100000Z", "END:VEVENT"), zone).isEmpty())
        assertTrue(CalendarImport.parseIcs(ics("BEGIN:VEVENT", "STATUS:CANCELLED", "DTSTART:20261208T100000Z", "END:VEVENT"), zone).isEmpty())
        assertTrue(CalendarImport.parseIcs(ics("BEGIN:VEVENT", "DTSTART:morgen", "END:VEVENT"), zone).isEmpty())
        assertTrue(CalendarImport.parseIcs(ics("BEGIN:VTODO", "DTSTART:20261208T100000Z", "END:VTODO"), zone).isEmpty())
        assertTrue(CalendarImport.parseIcs("geen agenda", zone).isEmpty())
        assertTrue(CalendarImport.parseIcs(null, zone).isEmpty())
    }

    @Test
    fun `a Google Calendar add-to-calendar link`() {
        val ev = events("https://calendar.google.com/calendar/render?action=TEMPLATE&text=Lunch&dates=20261208T120000Z/20261208T130000Z&details=Bij+Jan&location=Gent").single()
        assertEquals("Lunch", ev.title)
        assertEquals(utc("2026-12-08T12:00:00Z"), ev.start)
        assertEquals(utc("2026-12-08T13:00:00Z"), ev.end)
        assertEquals("Bij Jan", ev.description)
        assertEquals("Gent", ev.location)
    }

    @Test
    fun `template links - all day, a time zone, a repeat rule, no dates`() {
        val allDay = events("https://www.google.com/calendar/render?action=TEMPLATE&text=Feest&dates=20261231/20270101").single()
        assertTrue(allDay.allDay)
        assertEquals(day("2026-12-31"), allDay.start)
        val zoned = events("https://calendar.google.com/calendar/u/0/r/eventedit?text=X&dates=20261208T100000/20261208T110000&ctz=America/New_York").single()
        assertEquals(utc("2026-12-08T15:00:00Z"), zoned.start)
        val rec = events("https://calendar.google.com/calendar/render?action=TEMPLATE&text=Y&dates=20261208T100000Z/20261208T110000Z&recur=RRULE:FREQ%3DDAILY").single()
        assertEquals(listOf("RRULE:FREQ=DAILY"), rec.recurrence)
        assertEquals("UTC", rec.timeZone)
        // The link's own zone wins over the UTC its times are written in.
        val own = events("https://calendar.google.com/calendar/render?action=TEMPLATE&text=Y&dates=20261208T100000Z/20261208T110000Z&ctz=America/New_York&recur=RRULE:FREQ%3DDAILY").single()
        assertEquals("America/New_York", own.timeZone)
        assertEquals(utc("2026-12-08T10:00:00Z"), own.start)
        val none = events("https://calendar.google.com/calendar/render?action=TEMPLATE&text=Z", local("2026-12-08T09:20")).single()
        assertEquals(local("2026-12-08T10:00"), none.start)
        assertEquals(local("2026-12-08T11:00"), none.end)
    }

    @Test
    fun `a Google Calendar event link opens that event`() {
        assertEquals(CalendarLink.Existing("abc123def", "jan@gmail.com"), CalendarImport.parseLink("https://calendar.google.com/calendar/event?eid=${eid("abc123def jan@m")}", zone))
        assertEquals(
            CalendarLink.Existing("abc_20261208T100000Z", "team@group.calendar.google.com"),
            CalendarImport.parseLink("https://calendar.google.com/calendar/u/0/r/eventedit/${eid("abc_20261208T100000Z team@g")}", zone),
        )
        assertEquals(CalendarLink.Existing("xyz", "wim@example.be"), CalendarImport.decodeEid(eid("xyz wim@example.be")))
        assertNull(CalendarImport.decodeEid("%%%"))
    }

    @Test
    fun `an Outlook compose link`() {
        val ev = events("https://outlook.live.com/calendar/0/deeplink/compose?subject=Demo&startdt=2026-12-08T10:00:00Z&enddt=2026-12-08T11:00:00Z&body=Hallo&location=Online").single()
        assertEquals("Demo", ev.title)
        assertEquals(utc("2026-12-08T10:00:00Z"), ev.start)
        assertEquals("Hallo", ev.description)
        val allDay = events("https://outlook.office.com/calendar/action/compose?subject=Dag&startdt=2026-12-08&enddt=2026-12-09&allday=true").single()
        assertTrue(allDay.allDay)
        assertEquals(day("2026-12-09"), allDay.end)
    }

    @Test
    fun `a webcal link goes to Google Calendar's own subscribe page`() {
        assertEquals(
            CalendarLink.Subscribe("https://calendar.google.com/calendar/r?cid=https%3A%2F%2Fexample.com%2Ffeed.ics"),
            CalendarImport.parseLink("webcal://example.com/feed.ics", zone),
        )
    }

    @Test
    fun `other links are no calendar links`() {
        assertNull(CalendarImport.parseLink("https://example.com/calendar?action=TEMPLATE", zone))
        assertNull(CalendarImport.parseLink("https://calendar.google.com/calendar/r/week", zone))
        assertNull(CalendarImport.parseLink("javascript:alert(1)", zone))
        assertNull(CalendarImport.parseLink("gewoon tekst", zone))
    }

    @Test
    fun `the first calendar link in a text`() {
        assertEquals(
            "https://calendar.google.com/calendar/render?action=TEMPLATE&text=A",
            CalendarImport.findLink("Kijk: https://example.com en https://calendar.google.com/calendar/render?action=TEMPLATE&text=A tot dan", zone),
        )
        assertNull(CalendarImport.findLink("https://example.com", zone))
        assertNull(CalendarImport.findLink(null, zone))
        assertTrue(CalendarImport.isIcsName("Uitnodiging.ICS"))
        assertFalse(CalendarImport.isIcsName("foto.png"))
    }

    @Test
    fun `a length of dozens of digits doesn't stop the import`() {
        val text = listOf("BEGIN:VCALENDAR", "BEGIN:VEVENT", "SUMMARY:x", "DTSTART:20261208T100000Z", "DURATION:PT99999999999999999999H", "END:VEVENT", "END:VCALENDAR").joinToString("\r\n")
        assertEquals(1, CalendarImport.parseIcs(text, ZoneId.of("Europe/Brussels")).size)
    }

    @Test
    fun `a zone the file only describes, or names with a path in front, keeps its own clock`() {
        val described = arrayOf(
            "BEGIN:VTIMEZONE", "TZID:Customized Time Zone",
            "BEGIN:STANDARD", "DTSTART:16010101T020000", "TZOFFSETFROM:-0400", "TZOFFSETTO:-0500", "RRULE:FREQ=YEARLY;BYDAY=1SU;BYMONTH=11", "END:STANDARD",
            "BEGIN:DAYLIGHT", "DTSTART:16010101T020000", "TZOFFSETFROM:-0500", "TZOFFSETTO:-0400", "RRULE:FREQ=YEARLY;BYDAY=2SU;BYMONTH=3", "END:DAYLIGHT",
            "END:VTIMEZONE",
        )
        fun at(tz: String, stamp: String, vararg before: String) =
            CalendarImport.parseIcs(ics(*before, "BEGIN:VEVENT", "DTSTART;TZID=$tz:$stamp", "END:VEVENT"), zone).single().start
        assertEquals(utc("2026-12-08T15:00:00Z"), at("Customized Time Zone", "20261208T100000", *described))
        assertEquals(utc("2026-07-08T14:00:00Z"), at("Customized Time Zone", "20260708T100000", *described))
        assertEquals(utc("2026-12-08T15:00:00Z"), at("/freeassociation.sourceforge.net/America/New_York", "20261208T100000"))
        assertEquals(utc("2026-12-08T13:00:00Z"), at("/mozilla.org/20050126_1/America/Argentina/Buenos_Aires", "20261208T100000"))
        assertEquals(utc("2026-12-08T06:00:00Z"), at("Arabian Standard Time", "20261208T100000"))
        assertEquals(utc("2026-12-08T02:00:00Z"), at("Singapore Standard Time", "20261208T100000"))
        // Every zone of the list is one this app knows.
        for (name in WINDOWS_ZONES.values) ZoneId.of(name)
    }

    @Test
    fun `a length in days counts days on the clock, also over a clock change`() {
        fun end(vararg l: String) = CalendarImport.parseIcs(ics("BEGIN:VEVENT", *l, "END:VEVENT"), zone).single().end
        assertEquals(utc("2026-10-25T19:00:00Z"), end("DTSTART;TZID=Europe/Brussels:20261024T200000", "DURATION:P1D"))
        assertEquals(utc("2026-10-25T20:00:00Z"), end("DTSTART;TZID=Europe/Brussels:20261024T200000", "DURATION:P1DT1H"))
        assertEquals(utc("2026-10-25T18:00:00Z"), end("DTSTART:20261024T180000Z", "DURATION:P1D"))
        assertEquals(utc("2026-10-25T18:00:00Z"), end("DTSTART;TZID=Europe/Brussels:20261024T200000", "DURATION:PT24H"))
    }

    @Test fun `a file with more events than the list holds stops at the limit asked for`() {
        val many = ics(*Array(CalendarImport.MAX_EVENTS + 5) { listOf("BEGIN:VEVENT", "DTSTART:20261208T100000", "END:VEVENT") }.flatMap { it }.toTypedArray())
        assertEquals(CalendarImport.MAX_EVENTS, CalendarImport.parseIcs(many, zone).size)
        assertEquals(CalendarImport.MAX_EVENTS + 1, CalendarImport.parseIcs(many, zone, CalendarImport.MAX_EVENTS + 1).size)
    }
}
