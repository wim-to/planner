package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import to.wim.planner.data.api.CuStatus
import to.wim.planner.data.api.NotionSchema
import to.wim.planner.data.api.SelectOption

/**
 * Ticking a task off (Wim, 2026-12-06: always after a confirmation, on every screen and widget):
 * Google Tasks marks it completed, Notion sets the "Complete" group's done status ([pickDone]), ClickUp
 * the list's first "done" (else "closed") status. A task whose source has no such status can't be
 * ticked off from Planner (docs/planner-spec.md, "Read-only where the service can't hold it").
 */
object TaskCompletion {
    /** Notion: the status a ticked-off task gets, or null when the database has none in the Complete group. */
    fun notionDone(schema: NotionSchema?): String? =
        pickDone(schema?.statusOptions.orEmpty().filter { it.group == "complete" })

    // Names that say "finished" and names of the other kinds of status a Complete group can hold
    // (on hold, cancelled, archived, …), in the app's languages and English. As Windows' taskCompletion.js.
    private val DONE_WORD = Regex(
        "(^|[^\\p{L}])(done|complete|completed|finished|gereed|klaar|voltooid|afgerond|afgewerkt|gedaan|erledigt|fertig|abgeschlossen|termin[ée]e?|fait|hecho|completado|terminado|fatto|completato|finito)($|[^\\p{L}])",
        RegexOption.IGNORE_CASE,
    )
    private val NOT_DONE_WORD = Regex(
        "hold|wacht|pauze|pause|cancel|annul|geannuleerd|abgebrochen|storniert|archiv|abandon|skip|wont|won't|reject|afgewezen|dropped|duplic|blocked|geblokkeerd",
        RegexOption.IGNORE_CASE,
    )

    /**
     * The option of a Complete group a ticked-off task gets: one whose name says it is done, else a
     * green one, else the first that isn't "on hold", "cancelled" or the like, else the first. Notion
     * lets a Complete group hold such statuses too, in any order (Wim, 2026-12-11: "On hold" came first).
     */
    fun pickDone(options: List<SelectOption>): String? {
        val list = options.filter { it.name.isNotEmpty() }
        val ok = list.filterNot { NOT_DONE_WORD.containsMatchIn(it.name) }
        return (ok.firstOrNull { DONE_WORD.containsMatchIn(it.name) } ?: ok.firstOrNull { it.color == "green" } ?: ok.firstOrNull() ?: list.firstOrNull())?.name
    }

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
