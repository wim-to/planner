package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.api.CuStatus
import to.wim.planner.data.api.NotionSchema

/**
 * Ticking a task off (Wim, 2026-12-06: always after a confirmation, on every screen and widget):
 * Google Tasks marks it completed, Notion sets the status chosen for the database ([notionDone]), ClickUp
 * the list's first "done" (else "closed") status. A task whose source has no such status can't be
 * ticked off from Planner (docs/planner-spec.md, "Read-only where the service can't hold it").
 * An occurrence of a repeating Google task that only Google's sync service shows is ticked off through
 * the Planner server (2026-12-27).
 */
object TaskCompletion {
    /** Notion: the statuses of the database's Complete group, in its order. */
    fun notionChoices(schema: NotionSchema?): List<String> =
        schema?.statusOptions.orEmpty().filter { it.group == "complete" }.map { it.name }

    /**
     * Notion: the status a ticked-off task gets: the one chosen for its database ([chosen], the
     * source's "Status bij voltooien") while the Complete group still has it, else the group's only
     * status. Null when the group holds more and none is chosen: Planner asks, never guesses (Wim,
     * 2026-12-11), or when the database has no Complete status.
     */
    fun notionDone(schema: NotionSchema?, chosen: String?): String? {
        val choices = notionChoices(schema)
        return chosen?.takeIf { it in choices } ?: choices.singleOrNull()
    }

    /** The statuses to ask for when [task] is ticked off: its Complete group's, when none is set for its database; else none. */
    fun askFor(task: Task, schema: NotionSchema?, source: NotionSource?): List<String> =
        if (task.kind == SourceKind.NOTION && notionDone(schema, source?.doneStatus) == null) notionChoices(schema).takeIf { it.size > 1 }.orEmpty() else emptyList()

    /** ClickUp: the list's done status, else its closed one. */
    fun clickUpDone(statuses: List<CuStatus>): CuStatus? =
        statuses.firstOrNull { it.type == "done" } ?: statuses.firstOrNull { it.type == "closed" }

    /**
     * Whether [task] can be ticked off from Planner: open, and its source can hold a done state ([schema]: the Notion database's, when known).
     */
    fun can(task: Task, schema: NotionSchema?): Boolean = when {
        task.done -> false
        task.kind == SourceKind.GTASKS -> task.listId != null
        task.kind == SourceKind.NOTION -> schema?.statusProp != null && notionChoices(schema).isNotEmpty()
        else -> task.listId != null
    }

    /** The Notion properties that tick [task] off with status [done], and the ones that undo it. */
    fun notionProps(schema: NotionSchema, task: Task, done: String): Pair<JsonObject, JsonObject> {
        val prop = schema.statusProp ?: return JsonObject(emptyMap()) to JsonObject(emptyMap())
        val type = schema.statusType ?: "status"
        val fwd = JsonObject(mapOf(prop to TaskProps.encode(type, done)))
        val back = JsonObject(mapOf(prop to TaskProps.encode(type, task.status)))
        return fwd to back
    }
}
