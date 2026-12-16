package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject

/**
 * Planner's own Notion task database (Wim, 2026-12-16): optional next to linking an existing one.
 * The columns a task needs: its name, a Status (Notion's Not started / In progress / Done, so ticking
 * off works), and the Planning and Deadline dates. Names in the app's language.
 */
object TaskTemplate {
    data class Names(val name: String, val status: String, val planning: String, val deadline: String)

    fun props(n: Names): JsonObject = JsonObject(
        linkedMapOf(
            n.name to jsonOf("title" to emptyMap<String, Any>()),
            n.status to jsonOf("status" to emptyMap<String, Any>()),
            n.planning to jsonOf("date" to emptyMap<String, Any>()),
            n.deadline to jsonOf("date" to emptyMap<String, Any>()),
        ),
    )

    /** The task source for a database made from the template: its dates already chosen. */
    fun source(db: String, title: String, n: Names, acct: String?): NotionSource =
        NotionSource(db, title, planning = n.planning, deadline = n.deadline, acct = acct, manual = true)
}
