package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.planner.data.api.GoogleCalendarClient
import java.time.Instant

class RecurrenceTest {
    private val zone = java.time.ZoneId.of("Europe/Brussels")
    private val start = Instant.parse("2026-12-03T09:00:00Z").toEpochMilli()

    @Test
    fun `the old series ends one second before the instance, replacing COUNT and an older UNTIL`() {
        assertEquals(
            listOf("RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20261203T085959Z"),
            Recurrence.endBefore(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH"), start, false, zone),
        )
        assertEquals(
            listOf("EXDATE;TZID=Europe/Brussels:20261126T100000", "RRULE:FREQ=DAILY;UNTIL=20261203T085959Z"),
            Recurrence.endBefore(listOf("EXDATE;TZID=Europe/Brussels:20261126T100000", "RRULE:FREQ=DAILY;UNTIL=20271231T000000Z"), start, false, zone),
        )
    }

    @Test
    fun `the new series gets what is left of COUNT and drops exception dates`() {
        // 10 times, 3 of them before the split: 7 are left for the new series.
        assertEquals(
            listOf("RRULE:FREQ=WEEKLY;COUNT=7;BYDAY=TH"),
            Recurrence.continueFrom(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH"), before = 3),
        )
        assertEquals(listOf("RRULE:FREQ=DAILY;UNTIL=20271231T000000Z"), Recurrence.continueFrom(listOf("RRULE:FREQ=DAILY;UNTIL=20271231T000000Z"), before = 3))
        assertEquals(listOf("RRULE:FREQ=DAILY"), Recurrence.continueFrom(listOf("RRULE:FREQ=DAILY", "EXDATE:20261126T090000Z", "RDATE:20261201T090000Z")))
    }

    @Test
    fun `when the occurrences can't be counted the new series ends at the last one, and it never repeats forever`() {
        val rules = listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH", "EXDATE:20261126T090000Z")
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20270204T090000Z"), Recurrence.continueFrom(rules, before = null, lastUntil = "20270204T090000Z"))
        // A count that leaves nothing is no count: the last occurrence decides.
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=TH;UNTIL=20270204T090000Z"), Recurrence.continueFrom(rules.take(1), before = 10, lastUntil = "20270204T090000Z"))
        // Nothing known: the COUNT stays, so the series still ends.
        assertEquals(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=TH"), Recurrence.continueFrom(rules))
    }

    @Test
    fun `a count that is used up leaves the occurrence itself, as on Windows`() {
        // The inputs of windows/src/lib/recurring.test.js ("never less than the instance itself").
        val rule = listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=MO", "EXDATE:20261130T090000Z")
        assertEquals(listOf("RRULE:FREQ=WEEKLY;COUNT=6;BYDAY=MO"), Recurrence.continueFrom(rule, before = 4))
        assertEquals(listOf("RRULE:FREQ=WEEKLY;COUNT=10;BYDAY=MO"), Recurrence.continueFrom(rule, before = 0))
        assertEquals(listOf("RRULE:FREQ=WEEKLY;COUNT=1;BYDAY=MO"), Recurrence.continueFrom(rule, before = 12))
    }

    @Test
    fun `occurrences before the split are counted, deleted ones included`() {
        val week = 7 * Dates.DAY
        val starts = (0 until 10).map { start - 3 * week + it * week }
        assertEquals(3, Recurrence.occurrencesBefore(starts, start))
        assertEquals(0, Recurrence.occurrencesBefore(starts, starts.first()))
        assertEquals(true, Recurrence.hasCount(listOf("EXDATE:20261126T090000Z", "RRULE:FREQ=WEEKLY;count=10")))
        assertEquals(false, Recurrence.hasCount(listOf("RRULE:FREQ=WEEKLY;UNTIL=20270204T090000Z")))
        assertEquals(true, Recurrence.hasExtraDates(listOf("RRULE:FREQ=WEEKLY;COUNT=10", "EXDATE;TZID=Europe/Brussels:20261126T100000")))
        assertEquals(false, Recurrence.hasExtraDates(listOf("RRULE:FREQ=WEEKLY;COUNT=10")))
    }

    @Test
    fun `an UNTIL is a moment in UTC, or a day for an all-day series`() {
        val zone = java.time.ZoneId.of("Europe/Brussels")
        assertEquals("20261203T090000Z", Recurrence.until(start, false, zone))
        assertEquals("20261203", Recurrence.until(Dates.startOfDay(java.time.LocalDate.of(2026, 12, 3), zone), true, zone))
    }

    @Test
    fun `this goes to the instance, following and all to the series`() {
        val e = CalEvent("work", "abc_20261203T090000Z", "Overleg", start = start, end = start + Dates.HOUR, recurring = true, recurringEventId = "abc")
        assertEquals("abc_20261203T090000Z", Recurrence.targetId(e, SeriesScope.THIS))
        assertEquals("abc", Recurrence.targetId(e, SeriesScope.FOLLOWING))
        assertEquals("abc", Recurrence.targetId(e, SeriesScope.ALL))
        assertEquals("single", Recurrence.targetId(e.copy(id = "single", recurringEventId = null), SeriesScope.ALL))
    }

    @Test
    fun `the scope question offers this, following and all, without following when it can't split`() {
        assertEquals(listOf(SeriesScope.THIS, SeriesScope.FOLLOWING, SeriesScope.ALL), Recurrence.scopeChoices(true))
        assertEquals(listOf(SeriesScope.THIS, SeriesScope.ALL), Recurrence.scopeChoices(false))
        assertEquals(listOf(SeriesScope.FOLLOWING, SeriesScope.ALL), Recurrence.scopeChoices(true, self = false))
    }

    private fun at(date: String, hour: Int = 10) = java.time.LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `an all-day series ends on a day, not at a moment`() {
        assertEquals(listOf("RRULE:FREQ=WEEKLY;UNTIL=20261202"), Recurrence.endBefore(listOf("RRULE:FREQ=WEEKLY"), at("2026-12-03", 0), true, zone))
    }

    @Test
    fun `a series moved to another day takes the days of its rule along`() {
        fun move(rule: String, from: String, to: String, hour: Int = 10) = Recurrence.move(listOf("RRULE:$rule"), at(from), at(to, hour), false, zone).single().removePrefix("RRULE:")
        assertEquals("FREQ=WEEKLY;BYDAY=WE", move("FREQ=WEEKLY;BYDAY=MO", "2026-11-02", "2026-11-04"))
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=WE,SU", move("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR", "2026-11-02", "2026-11-04"))
        assertEquals("FREQ=WEEKLY;BYDAY=FR", move("FREQ=WEEKLY;BYDAY=WE", "2026-11-04", "2026-10-30"))
        assertEquals("FREQ=MONTHLY;BYMONTHDAY=4", move("FREQ=MONTHLY;BYMONTHDAY=2", "2026-11-02", "2026-11-04"))
        assertEquals("FREQ=MONTHLY;BYDAY=2TU", move("FREQ=MONTHLY;BYDAY=1MO", "2026-11-02", "2026-11-10"))
        assertEquals("FREQ=MONTHLY;BYDAY=-1FR", move("FREQ=MONTHLY;BYDAY=-1MO", "2026-11-30", "2026-11-27"))
        // A fifth week is the last one: not every month has five.
        assertEquals("FREQ=MONTHLY;BYDAY=-1MO", move("FREQ=MONTHLY;BYDAY=1MO", "2026-11-02", "2026-11-30"))
        assertEquals("FREQ=YEARLY;BYMONTH=12;BYMONTHDAY=5", move("FREQ=YEARLY;BYMONTH=11;BYMONTHDAY=2", "2026-11-02", "2026-12-05"))
        assertEquals("FREQ=WEEKLY;BYDAY=MO", move("FREQ=WEEKLY;BYDAY=MO", "2026-11-02", "2026-11-02", 15))
        // Over the border of the week the two days stay in one week: it begins as many days later or earlier.
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=SU,WE;WKST=SU", move("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH", "2027-01-07", "2027-01-06"))
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=FR,MO;WKST=TH", move("FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,FR", "2027-01-08", "2027-01-11"))
        assertEquals("FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=MO,TH", move("FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=SU,WE", "2027-01-06", "2027-01-07"))
        assertEquals("FREQ=WEEKLY;INTERVAL=2;WKST=SA;BYDAY=SA,TU", move("FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=SU,WE", "2027-01-06", "2027-01-05"))
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH", move("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,TH", "2027-01-04", "2027-01-11"))
        assertEquals("FREQ=WEEKLY;BYDAY=SU,WE", move("FREQ=WEEKLY;BYDAY=MO,TH", "2027-01-07", "2027-01-06"))
    }

    @Test
    fun `the days of a rule are those of the series' own time zone`() {
        // 21:00 on Monday in New York is Tuesday 3:00 here; three hours later there is Tuesday too.
        val from = java.time.Instant.parse("2026-11-03T02:00:00Z").toEpochMilli()
        val ny = java.time.ZoneId.of("America/New_York")
        assertEquals(listOf("RRULE:FREQ=WEEKLY;BYDAY=TU"), Recurrence.move(listOf("RRULE:FREQ=WEEKLY;BYDAY=MO"), from, from + 3 * Dates.HOUR, false, ny, zone))
    }

    @Test
    fun `a series in another time zone becomes days, also past the clock change here`() {
        // Thursday 23:30 in Tokyo, which has no summer time; the one of 29 October falls after the change here.
        fun ms(s: String) = java.time.Instant.parse(s).toEpochMilli()
        val tokyo = java.time.ZoneId.of("Asia/Tokyo")
        val rule = listOf("RRULE:FREQ=WEEKLY;BYDAY=WE,TH;UNTIL=20261029T143000Z", "EXDATE:20261028T143000Z")
        assertEquals(
            listOf("RRULE:FREQ=WEEKLY;BYDAY=WE,TH;UNTIL=20261029", "EXDATE;VALUE=DATE:20261028"),
            Recurrence.move(rule, ms("2026-10-08T14:30:00Z"), at("2026-10-08", 0), true, tokyo, zone),
        )
        assertEquals(at("2026-10-08", 0), Recurrence.movedStart(rule, ms("2026-10-08T14:30:00Z"), ms("2026-10-29T14:30:00Z"), at("2026-10-29", 0), true, tokyo, zone))
    }

    @Test
    fun `the end of a moved series moves along, so it keeps as many occurrences`() {
        fun move(rule: String, from: Long, to: Long, allDay: Boolean = false) = Recurrence.move(listOf("RRULE:$rule"), from, to, allDay, zone).single().removePrefix("RRULE:")
        val from = at("2026-11-02")
        assertEquals("FREQ=WEEKLY;UNTIL=20261130T065959Z", move("FREQ=WEEKLY;UNTIL=20261130T085959Z", from, at("2026-11-02", 8)))
        assertEquals("FREQ=WEEKLY;UNTIL=20261129", move("FREQ=WEEKLY;UNTIL=20261130T085959Z", from, at("2026-11-02", 0), allDay = true))
        assertEquals("FREQ=DAILY;UNTIL=20261130T090000Z", move("FREQ=DAILY;UNTIL=20261130", at("2026-11-02", 0), from))
        assertEquals("FREQ=DAILY;UNTIL=20261130T225959Z", move("FREQ=DAILY;UNTIL=20261130", from, from))
    }

    @Test
    fun `the new series of a split keeps every edit and what the old one carried`() {
        fun json(text: String) = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val master = json("""{"id":"s","summary":"A","location":"Zaal 2","colorId":"5","conferenceData":{"conferenceId":"abc"},"attendees":[{"email":"an@x.be"}],
            "extendedProperties":{"private":{"plannerProject":"p1","plannerAutoColor":"5","plannerRoutine":"r1"}}}""")
        val times = GoogleCalendarClient.times(at("2026-12-03"), at("2026-12-03", 11), false, zone)
        val edit = json("""{"location":"Zaal 3","colorId":null,"extendedProperties":{"private":{"plannerProject":"p2","plannerAutoColor":""}}}""")
        val body = GoogleCalendarClient.followingBody(master, times, edit, listOf("RRULE:FREQ=WEEKLY"))
        assertEquals("Zaal 3", body.s("location"))
        assertEquals(false, body.containsKey("colorId"))
        assertEquals(false, body.containsKey("id"))
        assertEquals("abc", body.o("conferenceData").s("conferenceId"))
        assertEquals(json("""{"plannerProject":"p2","plannerRoutine":"r1"}"""), body.o("extendedProperties").o("private"))
        val focus = GoogleCalendarClient.followingBody(json("""{"eventType":"focusTime","focusTimeProperties":{"chatStatus":"doNotDisturb"},"attendees":[]}"""), times, json("{}"), emptyList())
        assertEquals("focusTime", focus.s("eventType"))
        assertEquals("doNotDisturb", focus.o("focusTimeProperties").s("chatStatus"))
        assertEquals(false, focus.containsKey("attendees"))
    }

    @Test
    fun `an occurrence knows its place in the series, and the first one is the whole series`() {
        fun json(text: String) = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val e = GoogleCalendarClient.parseEvent(
            "c",
            json("""{"id":"i","recurringEventId":"s","originalStartTime":{"dateTime":"2026-12-21T10:00:00+01:00"},"start":{"dateTime":"2026-12-23T10:00:00+01:00"},"end":{"dateTime":"2026-12-23T11:00:00+01:00"}}"""),
            zone,
        )!!
        assertEquals(at("2026-12-21"), e.originalStart)
        assertEquals(true, Recurrence.isFirst(e, json("""{"start":{"dateTime":"2026-12-21T10:00:00+01:00"}}"""), zone))
        assertEquals(false, Recurrence.isFirst(e, json("""{"start":{"dateTime":"2026-12-14T10:00:00+01:00"}}"""), zone))
    }

    private fun on(y: Int, m: Int, d: Int) = java.time.LocalDateTime.of(y, m, d, 10, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `a series on a weekday of the month goes to the weekday the occurrence was dragged to`() {
        // 14 April 2026 is the second Tuesday, the 15th the third Wednesday; the first occurrence was 10 March.
        val lines = listOf("RRULE:FREQ=MONTHLY;BYDAY=2TU")
        assertEquals("RRULE:FREQ=MONTHLY;BYDAY=3WE", Recurrence.move(lines, on(2026, 4, 14), on(2026, 4, 15), false, zone).first())
        assertEquals(on(2026, 3, 18), Recurrence.movedStart(lines, on(2026, 3, 10), on(2026, 4, 14), on(2026, 4, 15), false, zone))
    }

    @Test
    fun `a left out day of a monthly series stays left out after a move`() {
        val lines = Recurrence.withSkipped(listOf("RRULE:FREQ=MONTHLY;BYDAY=2TU"), listOf(on(2027, 9, 14)), false, zone)
        // The second Wednesday of September 2027 is the 8th.
        assertEquals("EXDATE:20270908T080000Z", Recurrence.move(lines, on(2026, 11, 10), on(2026, 11, 11), false, zone)[1])
    }

    @Test
    fun `a day added by hand goes along with the part of the series it is in`() {
        val lines = listOf("RRULE:FREQ=WEEKLY;BYDAY=MO", "RDATE:20261211T090000Z,20261113T090000Z")
        assertEquals(listOf("RDATE:20261113T090000Z"), Recurrence.endBefore(lines, on(2026, 11, 30), false, zone).drop(1))
    }
}
