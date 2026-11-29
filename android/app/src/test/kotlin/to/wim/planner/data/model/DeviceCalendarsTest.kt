package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DeviceCalendarsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val google = listOf(CalendarInfo("wim@work.be", "Werk", accessRole = "owner", primary = true))

    private fun cal(name: String, vararg ids: String) =
        DeviceCalendar(DeviceCalendars.idOf("t", "a", name), 1, name, "#123456", ids.toSet())

    private fun row(begin: Long, end: Long, allDay: Boolean = false, uid: String? = null, declined: Boolean = false) =
        DeviceEventRow(7, "Tandarts", "", "", begin, end, allDay, free = false, declined = declined, uid = uid, recurring = false)

    @Test
    fun `ids are stable per account and name, and marked as phone calendars`() {
        val a = DeviceCalendars.idOf("com.google", "wim@home.be", "Familie")
        assertEquals(a, DeviceCalendars.idOf("com.google", "wim@home.be", "Familie"))
        assertNotEquals(a, DeviceCalendars.idOf("com.google", "wim@home.be", "Sport"))
        assertTrue(DeviceCalendars.isDevice(a))
        assertTrue(CalEvent(a, "1", "x", start = 0, end = 1).onDevice)
    }

    @Test
    fun `a Google calendar Planner already reads is not shown twice, the others are extra and read only`() {
        val copy = cal("Werk", "wim@work.be")
        val local = cal("Telefoon")
        val other = cal("Familie", "family@group.calendar.google.com")
        val extra = DeviceCalendars.extra(listOf(copy, local, other), google)
        assertEquals(listOf(local, other), extra)
        assertEquals(false, DeviceCalendars.info(local).writable)
        assertEquals(copy, DeviceCalendars.mirror(listOf(copy, local), "wim@work.be"))
        assertNull(DeviceCalendars.mirror(listOf(local), "wim@work.be"))
    }

    @Test
    fun `only Google accounts give Google ids`() {
        assertEquals(setOf("a@b.be"), DeviceCalendars.googleIds("com.google", "a@b.be", "a@b.be"))
        assertEquals(emptySet<String>(), DeviceCalendars.googleIds("com.samsung.android.exchange", "a@b.be", "a@b.be"))
        assertEquals(emptySet<String>(), DeviceCalendars.googleIds("LOCAL", null, null))
    }

    @Test
    fun `a timed event keeps its times, an all-day one its dates in the phone's zone`() {
        val start = Dates.parse("2026-12-01T09:00:00", zone)!!
        val timed = DeviceCalendars.event(row(start, start + Dates.HOUR), "device:x", zone)
        assertEquals(start, timed.start)
        assertEquals(false, timed.allDay)
        assertEquals("7_$start", timed.id)

        // The provider stores all-day events at midnight UTC.
        val utc = java.time.Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()
        val day = DeviceCalendars.event(row(utc, utc + 24 * Dates.HOUR, allDay = true), "device:x", zone)
        assertTrue(day.allDay)
        assertEquals(Dates.startOfDay(LocalDate.parse("2026-12-01"), zone), day.start)
        assertEquals(Dates.startOfDay(LocalDate.parse("2026-12-02"), zone), day.end)
        assertEquals("2026-12-01", day.startDate)
    }

    @Test
    fun `a declined invitation reads as declined, so it stays hidden like in Google`() {
        val e = DeviceCalendars.event(row(0, Dates.HOUR, declined = true), "device:x", zone)
        assertTrue(e.declined)
    }

    @Test
    fun `phone events that Google already gave, or that sit in two phone calendars, show once`() {
        val g = CalEvent("wim@work.be", "g1", "Overleg", start = 100, end = 200, uid = "abc@google.com")
        val same = CalEvent("device:1", "1_100", "Overleg", start = 100, end = 200, uid = "abc@google.com")
        val otherInstance = CalEvent("device:1", "1_300", "Overleg", start = 300, end = 400, uid = "abc@google.com")
        val twice1 = CalEvent("device:1", "2_500", "Etentje", start = 500, end = 600, uid = "x")
        val twice2 = CalEvent("device:2", "3_500", "Etentje", start = 500, end = 600, uid = "x")
        val noUid = CalEvent("device:2", "4_700", "Lokaal", start = 700, end = 800)
        val out = DeviceCalendars.withoutDuplicates(listOf(same, otherInstance, twice1, twice2, noUid), listOf(g))
        assertEquals(listOf(otherInstance, twice1, noUid), out)
    }

    @Test
    fun `colours become hex`() {
        assertEquals("#039BE5", DeviceCalendars.hex(0xFF039BE5.toInt()))
        assertNull(DeviceCalendars.hex(null))
    }

    @Test
    fun `the coming days fill in outside the app's range, inside it the app's own list wins`() {
        val inApp = CalEvent("w", "a", "Verplaatst", start = 150, end = 160)
        val aheadCopy = CalEvent("w", "a", "Oud", start = 120, end = 130)
        val deleted = CalEvent("w", "b", "Gewist in de app", start = 110, end = 120)
        val later = CalEvent("w", "c", "Volgende week", start = 300, end = 310)
        val earlier = CalEvent("w", "d", "Vandaag", start = 50, end = 60)
        val out = Agenda.withAhead(listOf(inApp), 100, 200, listOf(aheadCopy, deleted, later, earlier))
        assertEquals(listOf(inApp, later, earlier), out)
        assertEquals(listOf(inApp), Agenda.withAhead(listOf(inApp), 100, 200, emptyList()))
    }
}
