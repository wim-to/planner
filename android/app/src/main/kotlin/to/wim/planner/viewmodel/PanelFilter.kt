package to.wim.planner.viewmodel

/**
 * Taken's and Tijd's own project filters (Wim, 2026-12-02: the menu filters the calendar, each
 * panel has its own). Kept on this device only. Plain, so it is unit tested.
 */
object PanelFilter {
    fun encode(ids: Set<String>): String? = ids.sorted().joinToString("\n").ifEmpty { null }

    fun decode(text: String?): Set<String> = text?.split("\n")?.filter { it.isNotBlank() }?.toSet().orEmpty()

    /** [ids] with [id] shown ([on]) or left out. */
    fun toggle(hidden: Set<String>, id: String, on: Boolean): Set<String> = if (on) hidden - id else hidden + id
}
