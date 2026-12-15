package to.wim.planner.data.model

/**
 * Folded groups (docs/planner-spec.md, "Groepen inklappen"): a project or category group of Taken,
 * Routines or Tijd folds shut with a tap on its heading. Kept on this device per list, by key.
 * Windows: src/lib/fold.js.
 */
enum class FoldList { TASKS, ROUTINES, TIME }

object Fold {
    /** A project's group: "p:" and its id ("" for no project), as Tijd's columns ([TimeColumn.key]). */
    fun projectKey(projectId: String?): String = "p:" + (projectId?.takeIf { it != "none" } ?: "")

    /** A category's group of Routines: "c:" and its name ("" for no category); the paused routines (null): "paused". */
    fun categoryKey(category: String?): String = if (category == null) "paused" else "c:$category"

    /** The folded keys with [key] shut ([shut] true) or open again. */
    fun set(keys: Set<String>, key: String, shut: Boolean): Set<String> = if (shut) keys + key else keys - key
}
