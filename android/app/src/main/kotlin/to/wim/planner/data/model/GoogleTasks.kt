package to.wim.planner.data.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.ZoneId

/** A list from `users/@me/lists`. */
data class GTaskList(val id: String, val title: String)

/** Google Tasks mapping (spec section 4, "Google Tasks task"): plain functions, tested on the JVM. */
object GoogleTasks {
    const val PREFIX = "gtasks:"

    fun key(id: String) = PREFIX + id

    fun fallbackUrl(id: String) = "https://tasks.google.com/task/$id"

    /**
     * The API id of a task from the id in its link. Google's `webViewLink` holds a shorter web id
     * (`tasks.google.com/task/Xk7_qR2mVb9cT4Lw`) whose base64 is the API id (`WGs3X3FSMm1WYjljVDRMdw`);
     * a link Planner made itself ([fallbackUrl]) already holds the API id: that one decodes to such a web id
     * and is kept. Without this a Google task in a time slot counted as completed (2026-12-20).
     * Windows/web: planning.js gtasksApiId; worker: mcptools.js.
     */
    fun apiId(linkId: String): String {
        // Made offline: the temporary id, until the task has its real one (Outbox).
        if (Outbox.isTempId(linkId)) return linkId
        val decoded = runCatching {
            val b64 = linkId.replace('-', '+').replace('_', '/')
            String(java.util.Base64.getDecoder().decode(b64 + "=".repeat((4 - b64.length % 4) % 4)), Charsets.ISO_8859_1)
        }.getOrNull()
        if (decoded != null && WEB_ID.matches(decoded)) return linkId
        return java.util.Base64.getEncoder().withoutPadding().encodeToString(linkId.toByteArray(Charsets.UTF_8))
    }

    private val WEB_ID = Regex("[A-Za-z0-9_-]{8,}")

    /** Google Tasks itself: where a task without a link of its own opens. */
    const val HOME = "https://tasks.google.com/"

    /** The day of a Google `due` value (`2026-12-01T00:00:00.000Z`): its first 10 characters. */
    fun dueDay(due: String?): String? = due?.take(10)?.takeIf { it.length == 10 }

    /**
     * Google's own deadline (a day, no time): the Tasks API answers it as `deadline: {date: {year,
     * month, day}}` (not in Google's reference yet, seen 2026-12-06). The API ignores it on a
     * write, so it is read-only in Planner.
     */
    fun deadlineDay(deadline: JsonObject?): String? {
        val d = deadline.o("date") ?: return null
        val y = d.i("year") ?: return null
        val m = d.i("month")?.takeIf { it in 1..12 } ?: return null
        val day = d.i("day")?.takeIf { it in 1..31 } ?: return null
        return "%04d-%02d-%02d".format(java.util.Locale.ROOT, y, m, day)
    }

    /** `<YYYY-MM-DD>T00:00:00.000Z` for a day, as Google wants it. */
    fun dueValue(day: LocalDate): String = "${day}T00:00:00.000Z"

    /** Google's `due` for a deadline of the app: a date-time deadline counts as its local day; null clears. */
    fun dueFor(deadline: String?, zone: ZoneId): JsonElement {
        if (deadline.isNullOrBlank()) return JsonNull
        val day = if (Dates.isDateOnly(deadline)) Dates.parseDay(deadline) else Dates.parse(deadline, zone)?.let { Dates.dayOf(it, zone) }
        return dueFor(day)
    }

    fun dueFor(day: LocalDate?): JsonElement = day?.let { JsonPrimitive(dueValue(it)) } ?: JsonNull

    /** The notes of a new task: what was typed, then a shared [link] on its own line; null for neither. */
    fun newNotes(notes: String, link: String?): String? =
        listOfNotNull(notes.trimEnd(), link).filter { it.isNotBlank() }.joinToString("\n").ifEmpty { null }

    /** Null for a completed task, unless its source loads them too ("Alleen onvoltooide taken" off). */
    fun parseTask(o: JsonObject, listId: String, source: GoogleTasksSource, projectId: String, plan: PlanValues?): Task? {
        val id = o.s("id") ?: return null
        val completed = o.s("status") == "completed"
        if (completed && source.openOnly) return null
        val deadline = dueDay(o.s("due"))
        return Task(
            id = key(id),
            kind = SourceKind.GTASKS,
            // A repeating task only Google's sync service shows has no link that opens it (Wim, 2026-12-04).
            url = if (o.b("gOnly") == true) HOME else o.s("webViewLink")?.takeIf { it.isNotBlank() } ?: fallbackUrl(id),
            projectId = projectId,
            sourceKey = source.key,
            title = o.s("title").orEmpty(),
            statusGroup = if (completed) "complete" else "to_do",
            planProp = "planner",
            deadlineProp = "due",
            ps = plan?.ps,
            pe = plan?.pe,
            deadline = deadline,
            deadlineFull = deadline,
            listId = listId,
            notes = o.s("notes").orEmpty(),
            gOnly = o.b("gOnly") == true,
            gDeadline = deadlineDay(o.o("deadline")),
            doneAt = o.s("completed")?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() },
            seen = jsonOf("title" to o.s("title").orEmpty(), "notes" to o.s("notes").orEmpty(), "due" to o.s("due"), "status" to (o.s("status") ?: "needsAction")),
        )
    }
}
