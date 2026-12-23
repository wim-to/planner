package to.wim.planner.data.model

import java.net.URI
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Base64

/**
 * An event from a calendar file or link. [start] and [end] in ms; an all-day [end] is the start of
 * the day after the last (as Google has it). [recurrence] holds the file's RRULE/EXDATE/RDATE lines;
 * [timeZone] is the zone a repeating event repeats in, when it has one of its own.
 */
data class ImportedEvent(
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String = "",
    val description: String = "",
    val recurrence: List<String> = emptyList(),
    val timeZone: String? = null,
)

/** What a calendar link means. */
sealed interface CalendarLink {
    /** New events, filled in ("add to calendar" links). */
    data class Events(val events: List<ImportedEvent>) : CalendarLink

    /** A Google Calendar event, opened in Planner. */
    data class Existing(val eventId: String, val calendarId: String?) : CalendarLink

    /** A webcal feed: Google Calendar's own page to subscribe to it. */
    data class Subscribe(val url: String) : CalendarLink
}

/**
 * Calendar files (.ics) and links opened with or shared to Planner. Plain logic, the same rules as
 * the Windows app's src/lib/calendarImport.js. Nothing here touches the network.
 */
object CalendarImport {
    /** At most this many events are read from one file. */
    const val MAX_EVENTS = 200

    /** Files above this size are not read. */
    const val MAX_BYTES = 1_000_000

    private const val HOUR = 3_600_000L

    // Outlook writes Windows time zone names; these are the common ones (the rest is this device's time).
    private val WINDOWS_ZONES = mapOf(
        "Romance Standard Time" to "Europe/Paris",
        "W. Europe Standard Time" to "Europe/Berlin",
        "Central Europe Standard Time" to "Europe/Budapest",
        "Central European Standard Time" to "Europe/Warsaw",
        "GMT Standard Time" to "Europe/London",
        "Greenwich Standard Time" to "Atlantic/Reykjavik",
        "E. Europe Standard Time" to "Europe/Chisinau",
        "FLE Standard Time" to "Europe/Kiev",
        "GTB Standard Time" to "Europe/Bucharest",
        "UTC" to "UTC",
        "Eastern Standard Time" to "America/New_York",
        "Central Standard Time" to "America/Chicago",
        "Mountain Standard Time" to "America/Denver",
        "Pacific Standard Time" to "America/Los_Angeles",
        "India Standard Time" to "Asia/Kolkata",
        "China Standard Time" to "Asia/Shanghai",
        "Tokyo Standard Time" to "Asia/Tokyo",
        "AUS Eastern Standard Time" to "Australia/Sydney",
    )

    private val STAMP = Regex("^(\\d{4})(\\d{2})(\\d{2})(?:T(\\d{2})(\\d{2})(\\d{2})?(Z)?)?$")
    private val DURATION = Regex("^([+-])?P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?$")
    private val ICS_NAME = Regex("\\.(ics|ical|ifb|icalendar|vcs)$", RegexOption.IGNORE_CASE)
    private val LINK = Regex("(?:webcals?|https?)://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
    private val GOOGLE_HOSTS = setOf("calendar.google.com", "www.google.com", "google.com")
    private val OUTLOOK_HOSTS = setOf("outlook.live.com", "outlook.office.com", "outlook.office365.com")

    private fun knownZone(name: String?): ZoneId? {
        val clean = name?.trim('"')?.removePrefix("/") ?: return null
        return runCatching { ZoneId.of(WINDOWS_ZONES[clean] ?: clean) }.getOrNull()
    }

    private fun zoneOf(name: String?, fallback: ZoneId): ZoneId = knownZone(name) ?: fallback

    /**
     * An EXDATE or RDATE line with a time zone name Google knows (it refuses Outlook's Windows names);
     * a name nobody knows is this device's zone, as for the start.
     */
    private fun zonedLine(p: Prop, zone: ZoneId): String {
        val tz = p.params["TZID"] ?: return p.raw
        val params = p.params.filterKeys { it != "TZID" }.map { (k, v) -> ";$k=$v" }.joinToString("")
        return "${p.name}$params;TZID=${zoneOf(tz, zone).id}:${p.value}"
    }

    /**
     * The zone a repeating event repeats in: 9:00 in New York stays 9:00 there, also in the weeks when
     * the clock changed on one side only. None for a whole day or a time without a zone. [own]: [tz]
     * is the event's own zone also when its times are in UTC, as a link's ctz.
     */
    private fun repeatZone(recurrence: List<String>, value: String?, tz: String?, allDay: Boolean, own: Boolean = false): String? = when {
        recurrence.isEmpty() || allDay -> null
        own && knownZone(tz) != null -> knownZone(tz)?.id
        value?.trim()?.endsWith("Z", ignoreCase = true) == true -> "UTC"
        else -> knownZone(tz)?.id
    }

    private data class Stamp(val ms: Long, val allDay: Boolean)

    /** An iCalendar date or date-time; Z is UTC, [tz] the TZID, neither this device's time. */
    private fun stamp(value: String?, tz: String?, zone: ZoneId, forceDate: Boolean = false): Stamp? {
        val m = STAMP.matchEntire(value?.trim().orEmpty()) ?: return null
        val g = m.groupValues
        val day = runCatching { LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt()) }.getOrNull() ?: return null
        if (forceDate || g[4].isEmpty()) return Stamp(day.atStartOfDay(zone).toInstant().toEpochMilli(), true)
        val time = runCatching { day.atTime(g[4].toInt(), g[5].toInt(), g[6].ifEmpty { "0" }.toInt()) }.getOrNull() ?: return null
        val z = if (g[7] == "Z") ZoneOffset.UTC else zoneOf(tz, zone)
        return Stamp(time.atZone(z).toInstant().toEpochMilli(), false)
    }

    private fun duration(value: String?): Long? {
        val g = DURATION.matchEntire(value?.trim().orEmpty())?.groupValues ?: return null
        // Longer than six digits is no length at all: the event then has none.
        if (g.drop(2).any { it.length > 6 }) return null
        fun n(i: Int) = g[i].ifEmpty { "0" }.toLong()
        val ms = ((n(2) * 7 + n(3)) * 24 + n(4)) * HOUR + n(5) * 60_000 + n(6) * 1000
        return if (g[1] == "-") -ms else ms
    }

    private fun unescape(v: String): String = Regex("\\\\([nN,;\\\\])").replace(v) { if (it.groupValues[1].lowercase() == "n") "\n" else it.groupValues[1] }

    private data class Prop(val name: String, val params: Map<String, String>, val value: String, val raw: String)

    /** One content line; the value starts after the first colon outside quotes. */
    private fun split(line: String): Prop? {
        var quoted = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') {
                quoted = !quoted
            } else if (c == ':' && !quoted) {
                val head = line.substring(0, i).split(';')
                val params = head.drop(1).mapNotNull { p ->
                    val eq = p.indexOf('=')
                    if (eq > 0) p.substring(0, eq).uppercase() to p.substring(eq + 1).trim('"') else null
                }.toMap()
                return Prop(head[0].uppercase(), params, line.substring(i + 1), line)
            }
        }
        return null
    }

    private fun nextDay(ms: Long, zone: ZoneId): Long =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun defaultEnd(start: Long, allDay: Boolean, zone: ZoneId) = if (allDay) nextDay(start, zone) else start + HOUR

    private class Raw(val props: MutableMap<String, Prop> = mutableMapOf(), val recurrence: MutableList<String> = mutableListOf())

    /**
     * The events in an iCalendar text. A cancellation (METHOD:CANCEL, STATUS:CANCELLED) and a changed
     * occurrence of a series in the same file are left out.
     */
    fun parseIcs(text: String?, zone: ZoneId): List<ImportedEvent> {
        if (text == null || text.length > MAX_BYTES) return emptyList()
        val lines = text.replace(Regex("\\r?\\n[ \\t]"), "").split(Regex("\\r?\\n"))
        val found = mutableListOf<Raw>()
        val stack = ArrayDeque<String>()
        var method = ""
        var ev: Raw? = null
        for (line in lines) {
            val p = split(line) ?: continue
            when (p.name) {
                "BEGIN" -> {
                    stack.addLast(p.value.uppercase())
                    if (p.value.uppercase() == "VEVENT") ev = Raw()
                    continue
                }
                "END" -> {
                    if (stack.removeLastOrNull() == "VEVENT") {
                        ev?.let { found += it }
                        ev = null
                    }
                    continue
                }
            }
            val inside = stack.lastOrNull()
            if (inside == "VCALENDAR" && p.name == "METHOD") method = p.value.trim().uppercase()
            val current = ev
            if (inside != "VEVENT" || current == null) continue
            if (p.name == "RRULE" || p.name == "EXDATE" || p.name == "RDATE") current.recurrence += zonedLine(p, zone) else current.props.putIfAbsent(p.name, p)
        }
        if (method == "CANCEL") return emptyList()
        val masters = found.filter { "RECURRENCE-ID" !in it.props }.mapNotNull { it.props["UID"]?.value }.toSet()
        val out = mutableListOf<ImportedEvent>()
        for (e in found) {
            val props = e.props
            if (props["STATUS"]?.value?.trim()?.uppercase() == "CANCELLED") continue
            if ("RECURRENCE-ID" in props && props["UID"]?.value in masters) continue
            val ds = props["DTSTART"] ?: continue
            val start = stamp(ds.value, ds.params["TZID"], zone, ds.params["VALUE"]?.uppercase() == "DATE") ?: continue
            var end: Long? = props["DTEND"]?.let { stamp(it.value, it.params["TZID"], zone, start.allDay)?.ms }
            if (end == null) {
                duration(props["DURATION"]?.value)?.let { ms ->
                    end = if (start.allDay) {
                        val days = maxOf(1L, Math.round(ms / 86_400_000.0))
                        Instant.ofEpochMilli(start.ms).atZone(zone).toLocalDate().plusDays(days).atStartOfDay(zone).toInstant().toEpochMilli()
                    } else {
                        start.ms + ms
                    }
                }
            }
            val finalEnd = end?.takeIf { it > start.ms } ?: defaultEnd(start.ms, start.allDay, zone)
            out += ImportedEvent(
                title = props["SUMMARY"]?.let { unescape(it.value).trim() }.orEmpty(),
                start = start.ms,
                end = finalEnd,
                allDay = start.allDay,
                location = props["LOCATION"]?.let { unescape(it.value).trim() }.orEmpty(),
                description = props["DESCRIPTION"]?.let { unescape(it.value).trim() }.orEmpty(),
                recurrence = e.recurrence.toList(),
                timeZone = repeatZone(e.recurrence, ds.value, ds.params["TZID"], start.allDay),
            )
            if (out.size >= MAX_EVENTS) break
        }
        return out
    }

    /** A Google Calendar event id ("eid"): its event id and calendar, or null. */
    fun decodeEid(eid: String?): CalendarLink.Existing? {
        if (eid == null || !Regex("^[A-Za-z0-9_-]+=*$").matches(eid)) return null
        val text = runCatching { String(Base64.getUrlDecoder().decode(eid.trimEnd('=')), Charsets.ISO_8859_1) }.getOrNull() ?: return null
        val parts = text.split(' ')
        val eventId = parts[0]
        if (eventId.isEmpty() || !Regex("^[A-Za-z0-9_]+$").matches(eventId)) return null
        val cal = parts.getOrNull(1)?.let {
            when {
                it.endsWith("@m") -> it.dropLast(2) + "@gmail.com"
                it.endsWith("@g") -> it.dropLast(2) + "@group.calendar.google.com"
                else -> it
            }
        }
        return CalendarLink.Existing(eventId, cal)
    }

    private fun query(uri: URI): List<Pair<String, String>> = uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.map {
        val eq = it.indexOf('=')
        val k = if (eq < 0) it else it.substring(0, eq)
        val v = if (eq < 0) "" else it.substring(eq + 1)
        fun dec(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)
        dec(k) to dec(v)
    }

    private data class Times(val start: Long, val end: Long, val allDay: Boolean)

    /** The next full hour, for one hour. */
    private fun nextHour(now: Long, zone: ZoneId): Times {
        val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone).withMinute(0).withSecond(0).withNano(0).plusHours(1)
        val s = t.atZone(zone).toInstant().toEpochMilli()
        return Times(s, s + HOUR, false)
    }

    /** Google's "dates" (A/B, either 20261205T100000Z, 20261205T100000 or 20261205) in [tz]. */
    private fun templateTimes(dates: String?, tz: String?, zone: ZoneId, now: Long): Times {
        val parts = dates.orEmpty().split('/')
        val start = stamp(parts[0], tz, zone) ?: return nextHour(now, zone)
        val end = stamp(parts.getOrNull(1), tz, zone, start.allDay)?.ms?.takeIf { it > start.ms } ?: defaultEnd(start.ms, start.allDay, zone)
        return Times(start.ms, end, start.allDay)
    }

    private fun outlookTime(value: String?, zone: ZoneId): Long? {
        val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        runCatching { return LocalDate.parse(v).atStartOfDay(zone).toInstant().toEpochMilli() }
        runCatching { return OffsetDateTime.parse(v).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(v).toEpochMilli() }
        return runCatching { LocalDateTime.parse(v).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
    }

    /** What [raw] means, or null when it is no calendar link. */
    fun parseLink(raw: String?, zone: ZoneId, now: Long = System.currentTimeMillis()): CalendarLink? {
        val text = raw?.trim().orEmpty()
        if (Regex("^webcals?://", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
            val url = text.replaceFirst(Regex("^webcals?://", RegexOption.IGNORE_CASE), "https://")
            return CalendarLink.Subscribe("https://calendar.google.com/calendar/r?cid=" + java.net.URLEncoder.encode(url, "UTF-8"))
        }
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.rawPath.orEmpty()
        val q = query(uri)
        fun get(name: String) = q.firstOrNull { it.first == name }?.second
        if (host in GOOGLE_HOSTS && path.startsWith("/calendar")) {
            if (get("action")?.uppercase() == "TEMPLATE" || Regex("/eventedit/?$").containsMatchIn(path)) {
                get("eid")?.let { return decodeEid(it) }
                val t = templateTimes(get("dates"), get("ctz"), zone, now)
                val recur = q.filter { it.first == "recur" }.map { it.second }.filter { Regex("^(RRULE|EXDATE|RDATE)[:;]", RegexOption.IGNORE_CASE).containsMatchIn(it) }
                return CalendarLink.Events(
                    listOf(ImportedEvent(get("text").orEmpty().trim(), t.start, t.end, t.allDay, get("location").orEmpty().trim(), get("details").orEmpty().trim(), recur, repeatZone(recur, get("dates")?.substringBefore('/'), get("ctz"), t.allDay, own = true))),
                )
            }
            val eid = get("eid") ?: Regex("/(?:event|eventedit)/([A-Za-z0-9_-]+=*)/?$").find(path)?.groupValues?.get(1)
            return eid?.let(::decodeEid)
        }
        if (host in OUTLOOK_HOSTS && Regex("/calendar/.*(deeplink|action)/compose", RegexOption.IGNORE_CASE).containsMatchIn(path)) {
            val allDay = get("allday")?.lowercase() == "true"
            val title = get("subject").orEmpty().trim()
            val location = get("location").orEmpty().trim()
            val body = get("body").orEmpty().trim()
            val start = outlookTime(get("startdt"), zone)
            if (start == null) {
                val t = nextHour(now, zone)
                return CalendarLink.Events(listOf(ImportedEvent(title, t.start, t.end, false, location, body)))
            }
            var s = start
            var e = outlookTime(get("enddt"), zone)
            if (allDay) {
                s = Instant.ofEpochMilli(s).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                e = e?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli() }
            }
            val end = e?.takeIf { it > s } ?: defaultEnd(s, allDay, zone)
            return CalendarLink.Events(listOf(ImportedEvent(title, s, end, allDay, location, body)))
        }
        return null
    }

    /** The first calendar link in a text (shared or pasted), or null. */
    fun findLink(text: String?, zone: ZoneId): String? =
        LINK.findAll(text.orEmpty()).map { it.value }.firstOrNull { parseLink(it, zone) != null }

    /** Whether a file name is an iCalendar file. */
    fun isIcsName(name: String?): Boolean = name != null && ICS_NAME.containsMatchIn(name)
}
