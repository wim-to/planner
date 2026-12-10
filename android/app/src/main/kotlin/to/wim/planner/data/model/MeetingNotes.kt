package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.api.NotionSchema
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlin.math.abs

/** A project's meeting notes database (spec section 3, `notes`): an event of the project links a note from it. */
data class NotesConfig(
    val db: String,
    val dbTitle: String = "",
    val title: String = "Name",
    val date: String? = null,
    val people: String? = null,
    val acct: String? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
)

/** A note to link: its page id, title and date (epoch ms, null without one). */
data class NoteChoice(val id: String, val title: String, val date: Long?)

/**
 * Meeting notes (Wim, 2026-12-10; Windows/web: lib/meetingNotes.js). The link lives on your own
 * copy of the Google event, as its project does ([EventStyle]):
 * - `extendedProperties.private.plannerNote`: the Notion page id ("" = none);
 * - `extendedProperties.private.plannerNoteTitle`: its title when it was linked.
 * Guests never see it, every device reads the same link, and nothing is written into the note.
 */
object MeetingNotes {
    const val NOTE = "plannerNote"
    const val NOTE_TITLE = "plannerNoteTitle"

    /** At most this many guests go into a new note's body (Notion takes 100 blocks per request). */
    const val MAX_GUESTS = 90

    private fun priv(item: JsonObject): JsonObject? = item.o("extendedProperties").o("private")

    fun noteIdOf(item: JsonObject): String? = priv(item).s(NOTE)?.takeIf { it.isNotEmpty() }

    fun noteTitleOf(item: JsonObject): String? = if (noteIdOf(item) == null) null else priv(item).s(NOTE_TITLE).orEmpty()

    /** The Google fields that link [note] (id to title) to an event, or unlink it (null). */
    fun fields(note: Pair<String, String>?): JsonObject =
        jsonOf("extendedProperties" to mapOf("private" to mapOf(NOTE to (note?.first ?: ""), NOTE_TITLE to (note?.second ?: ""))))

    private val DATE_NAME = Regex("^(date|datum|when|wanneer|meeting date|vergaderdatum|created|aangemaakt)$", RegexOption.IGNORE_CASE)
    private val PEOPLE_NAME = Regex("^(attendees|participants|deelnemers|aanwezigen|aanwezig|people|personen|teilnehmer|participants?|asistentes|partecipanti)$", RegexOption.IGNORE_CASE)

    /** The fields of a meeting notes database, guessed from its schema (Windows: detectNotesConfig). */
    fun detect(db: String, dbTitle: String, schema: NotionSchema, acct: String?): NotesConfig {
        val dates = schema.props.filter { it.type == "date" }
        val people = schema.props.filter { it.type == "people" }
        val date = dates.firstOrNull { DATE_NAME.matches(it.name.trim()) } ?: dates.firstOrNull()
        val who = people.firstOrNull { PEOPLE_NAME.matches(it.name.trim()) }
        return NotesConfig(db = db, dbTitle = dbTitle, title = schema.titleProp, date = date?.name, people = who?.name, acct = acct)
    }

    /** The meeting notes database of project [projectId], or null. */
    fun ofProject(projects: List<Project>, projectId: String?): NotesConfig? =
        projectId?.let { id -> projects.firstOrNull { it.id == id } }?.notes

    /** Whether an event can link a note (Windows: canLinkNote): writable, no slot or status event, a project with a database. */
    fun canLink(writable: Boolean, isSlot: Boolean, isStatus: Boolean, notes: NotesConfig?): Boolean =
        writable && !isSlot && !isStatus && notes != null

    data class Guest(val name: String, val email: String)

    /** The guests of [e] for a note: everyone but rooms, you included, each once, in Google's order. */
    fun guests(e: CalEvent): List<Guest> {
        val seen = HashSet<String>()
        return e.attendees.filter { !it.resource }.mapNotNull { a ->
            val key = (a.email.ifEmpty { a.name.orEmpty() }).lowercase()
            if (key.isEmpty() || !seen.add(key)) return@mapNotNull null
            Guest((a.name?.takeIf { it.isNotBlank() } ?: a.email).trim(), a.email.lowercase())
        }
    }

    /** The Notion people among [guests], by address, each once. */
    fun peopleFor(guests: List<Guest>, users: List<Person>): List<String> {
        val byEmail = users.mapNotNull { u -> u.email?.takeIf { it.isNotEmpty() }?.let { it.lowercase() to u.id } }.toMap()
        return guests.mapNotNull { byEmail[it.email] }.distinct()
    }

    /** A note's date value: the event's day (all-day) or its start and end with their offset. */
    fun date(e: CalEvent, zone: ZoneId): Map<String, String> {
        if (e.allDay) {
            val first = Dates.dayOf(e.start, zone)
            val last = Dates.dayOf(e.end - 1, zone)
            return if (!last.isAfter(first)) mapOf("start" to first.toString()) else mapOf("start" to first.toString(), "end" to last.toString())
        }
        return mapOf("start" to Dates.offsetIso(e.start, zone), "end" to Dates.offsetIso(e.end, zone))
    }

    /** The properties of a new note for [e]: title, date (when the database has one) and the attendees that are Notion people. */
    fun properties(cfg: NotesConfig, e: CalEvent, peopleIds: List<String>, untitled: String, zone: ZoneId): JsonObject {
        val m = LinkedHashMap<String, Any?>()
        m[cfg.title] = mapOf("title" to listOf(mapOf("text" to mapOf("content" to e.title.ifEmpty { untitled }.take(2000)))))
        cfg.date?.let { m[it] = mapOf("date" to date(e, zone)) }
        if (cfg.people != null && peopleIds.isNotEmpty()) m[cfg.people] = mapOf("people" to peopleIds.map { mapOf("id" to it) })
        return m.toJson() as JsonObject
    }

    private fun text(content: String, url: String? = null): Map<String, Any?> =
        mapOf("type" to "text", "text" to buildMap { put("content", content.take(2000)); if (url != null) put("link", mapOf("url" to url)) })

    /** The body of a new note: a link to the event in Google Calendar, then the guests under a small heading. */
    fun body(e: CalEvent, eventLabel: String, guestsLabel: String): JsonArray {
        val blocks = mutableListOf<Any?>()
        e.htmlLink?.takeIf { it.startsWith("https://") }?.let {
            blocks += mapOf("object" to "block", "type" to "paragraph", "paragraph" to mapOf("rich_text" to listOf(text(eventLabel, it))))
        }
        val list = guests(e).take(MAX_GUESTS)
        if (list.isNotEmpty()) {
            blocks += mapOf("object" to "block", "type" to "heading_3", "heading_3" to mapOf("rich_text" to listOf(text(guestsLabel))))
            list.forEach { g -> blocks += mapOf("object" to "block", "type" to "bulleted_list_item", "bulleted_list_item" to mapOf("rich_text" to listOf(text(g.name)))) }
        }
        return blocks.toJson() as JsonArray
    }

    /** The sorts of the notes query: newest date first, or newest made without a date field. */
    fun sorts(cfg: NotesConfig): JsonElement =
        listOf(if (cfg.date != null) mapOf("property" to cfg.date, "direction" to "descending") else mapOf("timestamp" to "created_time", "direction" to "descending")).toJson()

    private fun parseDate(s: String?, zone: ZoneId): Long? {
        if (s.isNullOrEmpty()) return null
        return runCatching {
            if (s.length == 10) LocalDate.parse(s).atStartOfDay(zone).toInstant().toEpochMilli()
            else runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrElse { Instant.parse(s).toEpochMilli() }
        }.getOrNull()
    }

    /** A note page as a choice. */
    fun choiceOf(page: JsonObject, cfg: NotesConfig, zone: ZoneId): NoteChoice? {
        val id = page.s("id") ?: return null
        val props = page.o("properties")
        val t = props.o(cfg.title)?.takeIf { it.s("type") == "title" }
            ?: props?.values?.firstOrNull { (it as? JsonObject).s("type") == "title" } as? JsonObject
        val d = cfg.date?.let { props.o(it).o("date").s("start") }
        return NoteChoice(id, NotionProps.plainText(t), parseDate(d, zone) ?: parseDate(page.s("created_time"), zone))
    }

    /** The notes to offer for an event on [day]: not archived, that day first, then by days away, then by title; undated last. */
    fun rank(pages: List<JsonObject>, cfg: NotesConfig, day: LocalDate, zone: ZoneId): List<NoteChoice> {
        fun away(n: NoteChoice): Long = n.date?.let { abs(Dates.dayOf(it, zone).toEpochDay() - day.toEpochDay()) } ?: Long.MAX_VALUE
        return pages
            .filter { it["archived"] != JsonPrimitive(true) && it["in_trash"] != JsonPrimitive(true) }
            .mapNotNull { choiceOf(it, cfg, zone) }
            .sortedWith(compareBy<NoteChoice> { away(it) }.thenBy { it.title })
    }

    /** The address of a Notion page. */
    fun url(id: String): String = "https://www.notion.so/" + id.replace("-", "")
}
