package to.wim.planner.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * A calendar in the phone's own calendar storage (Android's Calendar Provider): a local calendar,
 * another account's calendar, or a copy of a Google calendar that Planner also reads online.
 * Planner only reads these, never writes them.
 */
data class DeviceCalendar(
    /** Planner's id for it: [DeviceCalendars.PREFIX] plus a hash of account and name. */
    val id: String,
    /** The provider's row id, to query its events. */
    val localId: Long,
    val name: String,
    val color: String?,
    /** For a calendar synced from a Google account: its Google calendar id(s), else empty. */
    val googleIds: Set<String> = emptySet(),
)

/** One event instance as the Calendar Provider stores it. */
data class DeviceEventRow(
    val eventId: Long,
    val title: String,
    val description: String,
    val location: String,
    /** Epoch ms; for an all-day event midnight UTC of the first day and of the day after. */
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val free: Boolean,
    val declined: Boolean,
    val uid: String?,
    val recurring: Boolean,
)

/** Which phone calendars Planner shows, and how their events become [CalEvent]s. Plain, so it is unit tested. */
object DeviceCalendars {
    const val PREFIX = "device:"
    private const val GOOGLE_TYPE = "com.google"

    fun isDevice(calendarId: String) = calendarId.startsWith(PREFIX)

    /** A stable id: the same calendar keeps it after a restart (the provider's row id can change). */
    fun idOf(accountType: String, accountName: String, name: String): String {
        val h = "$accountType|$accountName|$name".fold(1125899906842597L) { acc, c -> 31 * acc + c.code }
        return PREFIX + java.lang.Long.toHexString(h)
    }

    /** The Google calendar ids a provider calendar stands for (only for Google accounts). */
    fun googleIds(accountType: String?, syncId: String?, ownerAccount: String?): Set<String> =
        if (accountType != GOOGLE_TYPE) emptySet() else setOfNotNull(syncId?.takeIf { it.isNotBlank() }, ownerAccount?.takeIf { it.isNotBlank() })

    /** Phone calendars that Planner does not already read from Google: shown as extra, read-only calendars. */
    fun extra(device: List<DeviceCalendar>, google: List<CalendarInfo>): List<DeviceCalendar> {
        val ids = google.map { it.id }.toSet()
        return device.filter { d -> d.googleIds.none { it in ids } }
    }

    /** The phone's copy of Google calendar [calendarId], for when Google cannot be reached. */
    fun mirror(device: List<DeviceCalendar>, calendarId: String): DeviceCalendar? = device.firstOrNull { calendarId in it.googleIds }

    fun info(d: DeviceCalendar) = CalendarInfo(id = d.id, name = d.name, color = d.color, accessRole = "reader")

    /** The colour the provider stores (ARGB int) as #RRGGBB. */
    fun hex(argb: Int?): String? = argb?.let { String.format("#%06X", it and 0xFFFFFF) }

    /** A provider row as an event of [calendarId] (a device id, or the Google id when it stands in for Google). */
    fun event(row: DeviceEventRow, calendarId: String, zone: ZoneId): CalEvent {
        if (!row.allDay) {
            return CalEvent(
                calendarId = calendarId,
                id = "${row.eventId}_${row.begin}",
                title = row.title,
                description = row.description,
                location = row.location,
                start = row.begin,
                end = maxOf(row.end, row.begin),
                // A timed event from 0:00 to 0:00 is shown as all-day, as from Google.
                allDay = Dates.isWholeDays(row.begin, row.end, zone),
                timedAllDay = Dates.isWholeDays(row.begin, row.end, zone),
                free = row.free,
                attendees = if (row.declined) listOf(Attendee("", self = true, response = "declined")) else emptyList(),
                recurring = row.recurring,
                uid = row.uid,
            )
        }
        // All-day events are stored at midnight UTC: read the dates, then place them in the phone's zone.
        val first = utcDate(row.begin)
        val after = utcDate(row.end).let { if (it.isAfter(first)) it else first.plusDays(1) }
        return CalEvent(
            calendarId = calendarId,
            id = "${row.eventId}_${row.begin}",
            title = row.title,
            description = row.description,
            location = row.location,
            start = Dates.startOfDay(first, zone),
            end = Dates.startOfDay(after, zone),
            allDay = true,
            startDate = first.toString(),
            endDate = after.toString(),
            free = row.free,
            attendees = if (row.declined) listOf(Attendee("", self = true, response = "declined")) else emptyList(),
            recurring = row.recurring,
            uid = row.uid,
        )
    }

    private fun utcDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()

    /**
     * Drops phone events that Planner already has from Google (the same invitation in another
     * account, for example), and the second copy of an event that is in two phone calendars.
     */
    fun withoutDuplicates(device: List<CalEvent>, google: List<CalEvent>): List<CalEvent> {
        val seen = google.mapNotNull { e -> e.uid?.let { it to e.start } }.toHashSet()
        return device.filter { e -> e.uid == null || seen.add(e.uid to e.start) }
    }
}
