package to.wim.planner.data.model

import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * Calendars of other people: grouping, the busy-only role and the address to add one by.
 * The same rules are in windows/src/lib/calendars.js.
 */
object SharedCalendars {
    /** Your own calendars first (owner), then the ones shared with you or subscribed to, each in Google's order. */
    fun group(calendars: List<CalendarInfo>): Pair<List<CalendarInfo>, List<CalendarInfo>> =
        calendars.partition { it.accessRole == "owner" && !DeviceCalendars.isDevice(it.id) }

    /** Only free/busy is shared: events come without title or details. */
    fun busyOnly(c: CalendarInfo?): Boolean = c?.accessRole == "freeBusyReader"

    /** Events of a busy-only calendar get [title] (the translated "Bezet") when Google sends none. */
    fun withBusyTitles(events: List<CalEvent>, calendars: List<CalendarInfo>, title: String): List<CalEvent> {
        val busy = calendars.filter(::busyOnly).map { it.id }.toSet()
        if (busy.isEmpty() || title.isBlank()) return events
        return events.map { if (it.calendarId in busy && it.title.isBlank()) it.copy(title = title) else it }
    }

    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

    /**
     * The calendar address in what the user typed or pasted: an e-mail address, a calendar ID
     * (…@group.calendar.google.com) or a Google Calendar link with `cid=` (base64) or `src=`.
     */
    fun address(input: String?): String? {
        val text = input?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.startsWith("http://", true) || text.startsWith("https://", true)) {
            val query = runCatching { URI(text).rawQuery }.getOrNull() ?: return null
            val params = query.split('&').mapNotNull { p ->
                val i = p.indexOf('=')
                if (i <= 0) null else p.substring(0, i) to URLDecoder.decode(p.substring(i + 1), "UTF-8")
            }.toMap()
            params["src"]?.let { return address(it) }
            val cid = params["cid"] ?: return null
            return address(if ('@' in cid) cid else decode(cid))
        }
        val a = text.removePrefix("mailto:").removePrefix("MAILTO:")
        return a.takeIf { EMAIL.matches(it) }
    }

    private fun decode(v: String): String = runCatching {
        String(Base64.getDecoder().decode(v.replace('-', '+').replace('_', '/').let { it + "=".repeat((4 - it.length % 4) % 4) }))
    }.getOrDefault("")
}
