package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.api.CuStatus
import to.wim.planner.data.api.NotionSchema

/**
 * Ticking a task off (Wim, 2026-12-06: always after a confirmation, on every screen and widget):
 * Google Tasks marks it completed, Notion sets the first status of the "Complete" group, ClickUp
 * the list's first "done" (else "closed") status. A task whose source has no such status can't be
 * ticked off from Planner (docs/planner-spec.md, "Read-only where the service can't hold it").
 */
object TaskCompletion {
    /** Notion: the status a ticked-off task gets, or null when the database has none in the Complete group. */
    fun notionDone(schema: NotionSchema?): String? =
        schema?.statusOptions?.firstOrNull { it.group == "complete" }?.name

    /** ClickUp: the list's done status, else its closed one. */
    fun clickUpDone(statuses: List<CuStatus>): CuStatus? =
        statuses.firstOrNull { it.type == "done" } ?: statuses.firstOrNull { it.type == "closed" }

    /**
     * Whether [task] can be ticked off from Planner: open, not a task only Google's sync service
     * shows, and its source can hold a done state ([schema]: the Notion database's, when known).
     */
    fun can(task: Task, schema: NotionSchema?): Boolean = when {
        task.done || task.gOnly -> false
        task.kind == SourceKind.GTASKS -> task.listId != null
        task.kind == SourceKind.NOTION -> schema?.statusProp != null && notionDone(schema) != null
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
