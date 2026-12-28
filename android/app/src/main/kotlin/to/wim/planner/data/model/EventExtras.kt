package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** What guests of an event may do, with Google's own defaults. */
@Serializable
data class GuestRights(val modify: Boolean = false, val invite: Boolean = true, val see: Boolean = true)

/** A Google Drive file attached to an event. */
@Serializable
data class Attachment(val url: String, val title: String = "", val mimeType: String? = null)

/**
 * More of Google Calendar's own event options (Wim, 2026-12-22): a Google Meet link, who sees the
 * event, what guests may do, its own time zone and Google Drive attachments. Plain, so it is unit
 * tested. Windows: `src/lib/eventExtras.js`.
 */
object EventExtras {
    const val DEFAULT = "default"
    const val PUBLIC = "public"
    const val PRIVATE = "private"

    /** Who sees an event: as the calendar shares it, everyone who sees the calendar, or only its guests. */
    val VISIBILITIES = listOf(DEFAULT, PUBLIC, PRIVATE)

    /** Google's visibility as the form shows it; its old "confidential" is private. */
    fun visibility(google: String?): String = if (google == "confidential") PRIVATE else google?.takeIf { it in VISIBILITIES } ?: DEFAULT

    /** The conference to write for a new Google Meet link. Google makes the link; each request has its own id. */
    fun newMeet(requestId: String = java.util.UUID.randomUUID().toString()): JsonObject =
        jsonOf("createRequest" to mapOf("requestId" to requestId, "conferenceSolutionKey" to mapOf("type" to "hangoutsMeet")))

    /** The name of an event's video call: "Google Meet", or of the service it was made with. */
    fun callName(e: CalEvent?): String = e?.conference.o("conferenceSolution").s("name")?.ifEmpty { null } ?: "Google Meet"

    fun hasCall(e: CalEvent?): Boolean = e != null && (e.conference != null || e.joinUrl != null)

    fun rights(o: JsonObject): GuestRights = GuestRights(o.b("guestsCanModify") == true, o.b("guestsCanInviteOthers") != false, o.b("guestsCanSeeOtherGuests") != false)

    fun rightsBody(r: GuestRights): Map<String, JsonElement> = mapOf(
        "guestsCanModify" to JsonPrimitive(r.modify),
        "guestsCanInviteOthers" to JsonPrimitive(r.invite),
        "guestsCanSeeOtherGuests" to JsonPrimitive(r.see),
    )

    /** Guests who may change the event may also invite others and see the list, as in Google. */
    fun withModify(r: GuestRights, on: Boolean): GuestRights = if (on) GuestRights(modify = true) else r.copy(modify = false)
    fun withInvite(r: GuestRights, on: Boolean): GuestRights = r.copy(invite = on, modify = r.modify && on)
    fun withSee(r: GuestRights, on: Boolean): GuestRights = r.copy(see = on, modify = r.modify && on)

    /** Google's limit. */
    const val MAX_ATTACHMENTS = 25
    private val DRIVE_KINDS = mapOf("document" to "document", "spreadsheets" to "spreadsheet", "presentation" to "presentation", "forms" to "form", "drawings" to "drawing")
    private val DRIVE_ID = Regex("/d/(?:e/)?[\\w-]{10,}")
    private val DRIVE_QUERY = Regex("(?:^|&)id=[\\w-]{10,}(?:&|$)")

    data class DriveLink(val url: String, val kind: String)

    /**
     * A pasted link to a Google Drive file, or null. Google attaches only Drive files by their link;
     * the name isn't in it (reading it would need access to Drive).
     */
    fun driveLink(text: String): DriveLink? {
        val url = text.trim()
        val u = runCatching { URI(url) }.getOrNull() ?: return null
        val host = u.host?.lowercase()
        if (u.scheme?.lowercase() != "https" || (host != "drive.google.com" && host != "docs.google.com")) return null
        val path = u.path.orEmpty()
        if (!DRIVE_ID.containsMatchIn(path) && !DRIVE_QUERY.containsMatchIn(u.query.orEmpty())) return null
        return DriveLink(url, if (host == "docs.google.com") path.split('/').firstNotNullOfOrNull { DRIVE_KINDS[it] } ?: "file" else "file")
    }

    /** [list] with the files chosen in Google's picker ([fallback]: the name of a file Google gave none for): each once, as many as an event takes. */
    fun addPicked(list: List<Attachment>, files: List<Attachment>, fallback: String): List<Attachment> =
        (list + files.map { if (it.title.isEmpty()) it.copy(title = fallback) else it }).distinctBy { it.url }.take(MAX_ATTACHMENTS)

    /**
     * The files [wanted] (made from [known]) on the event's files as they are [now]: what was added or
     * taken out elsewhere since stays so. Windows/web: rebaseAttachments.
     */
    fun rebase(known: List<Attachment>, wanted: List<Attachment>, now: List<Attachment>): List<Attachment> {
        fun List<Attachment>.has(x: Attachment) = any { it.url == x.url }
        return (now.filter { wanted.has(it) || !known.has(it) } + wanted.filter { !known.has(it) && !now.has(it) }).take(MAX_ATTACHMENTS)
    }

    fun attachments(o: JsonObject): List<Attachment> = o.a("attachments").mapNotNull { a ->
        val x = a as? JsonObject ?: return@mapNotNull null
        Attachment(x.s("fileUrl") ?: return@mapNotNull null, x.s("title").orEmpty(), x.s("mimeType"))
    }

    fun attachmentsBody(list: List<Attachment>): JsonArray = JsonArray(
        list.map { a ->
            JsonObject(
                buildMap {
                    put("fileUrl", JsonPrimitive(a.url))
                    if (a.title.isNotEmpty()) put("title", JsonPrimitive(a.title))
                    a.mimeType?.let { put("mimeType", JsonPrimitive(it)) }
                },
            )
        },
    )

    /** A time zone by its name, or null for one this phone doesn't know. */
    fun zone(id: String?): ZoneId? = id?.let { runCatching { ZoneId.of(it) }.getOrNull() }

    /** The time zone [e] is planned in, else this phone's. */
    fun zoneOf(e: CalEvent?, device: ZoneId): ZoneId = zone(e?.timeZone) ?: device

    /** The moment at which a clock in [to] shows what a clock in [from] shows at [ms]: 10:00 stays 10:00. */
    fun rezone(ms: Long, from: ZoneId, to: ZoneId): Long =
        if (from == to) ms else Instant.ofEpochMilli(ms).atZone(from).toLocalDateTime().atZone(to).toInstant().toEpochMilli()

    /** Whether clocks in two zones show the same at [ms]. */
    fun sameClock(ms: Long, a: ZoneId, b: ZoneId): Boolean = Instant.ofEpochMilli(ms).let { a.rules.getOffset(it) == b.rules.getOffset(it) }

    /** Whether times planned in [zone] read differently on this phone's clock ([device]). */
    fun zoneDiffers(zone: ZoneId, device: ZoneId, start: Long, end: Long): Boolean = !sameClock(start, zone, device) || !sameClock(end, zone, device)

    /** Whether the form of a timed event shows its time zone: while it is changed always, else only when its clock differs from this phone's. */
    fun showsZone(zone: ZoneId, device: ZoneId, start: Long, end: Long, editing: Boolean): Boolean = editing || zoneDiffers(zone, device, start, end)

    private val UNTIL = Regex("UNTIL=(\\d{8}T\\d{6})Z")
    private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

    /**
     * A series' Google fields worked out in time zone [from] as a series in [to]: the same clock times
     * there, and an UNTIL and the days left out at the same clock time. Whole days have no zone and stay.
     */
    fun inZone(body: JsonObject, from: ZoneId, to: ZoneId): JsonObject {
        if (body.o("start").s("dateTime") == null) return body
        val out = LinkedHashMap<String, JsonElement>(body)
        for (k in listOf("start", "end")) {
            val ms = Dates.parse(body.o(k).s("dateTime"), from) ?: continue
            out[k] = jsonOf("dateTime" to Dates.offsetIso(rezone(ms, from, to), to), "timeZone" to to.id)
        }
        if (body["recurrence"] is JsonArray) {
            out["recurrence"] = JsonArray(
                body.a("recurrence").mapNotNull { line ->
                    val text = (line as? JsonPrimitive)?.content.orEmpty()
                    if (!text.startsWith("RRULE:")) return@mapNotNull Recurrence.mapDates(text, from, false) { rezone(it, from, to) }?.let(::JsonPrimitive)
                    JsonPrimitive(
                        UNTIL.replace(text) { m ->
                            val ms = LocalDateTime.parse(m.groupValues[1], STAMP).toInstant(ZoneOffset.UTC).toEpochMilli()
                            "UNTIL=" + Recurrence.until(rezone(ms, from, to), false, to)
                        },
                    )
                },
            )
        }
        return JsonObject(out)
    }

    private val AREAS = Regex("^(Africa|America|Antarctica|Asia|Atlantic|Australia|Europe|Indian|Pacific)/.+")

    /** "New York (GMT-5)": a time zone's city with its offset at [at]. */
    fun zoneName(id: String, at: Long): String {
        if (id == "UTC") return id
        val seconds = (zone(id) ?: return id).rules.getOffset(Instant.ofEpochMilli(at)).totalSeconds
        val abs = Math.abs(seconds) / 60
        val offset = if (abs == 0) "" else (if (seconds < 0) "-" else "+") + abs / 60 + if (abs % 60 == 0) "" else ":%02d".format(java.util.Locale.ROOT, abs % 60)
        return "${id.substringAfterLast('/').replace('_', ' ')} (GMT$offset)"
    }

    /** The time zones to choose from: this phone's first, then by city. [also]: the event's own. */
    fun zones(device: String, also: String? = null): List<String> =
        listOf(device) + (ZoneId.getAvailableZoneIds().filter(AREAS::matches) + "UTC" + listOfNotNull(also)).distinct().filter { it != device }.sortedBy { it.substringAfterLast('/') }
}
