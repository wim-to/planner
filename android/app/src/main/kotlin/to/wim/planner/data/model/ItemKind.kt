package to.wim.planner.data.model

/**
 * What an item in the calendar is, and whether it shows an icon (Wim, 2026-12-29: only what must be told
 * apart from an appointment gets one). The shape says most: an appointment and a time slot are filled in
 * their colour, a task and a routine are only outlined. The icon tells the two of each pair apart:
 * an appointment never has one, a time slot always; a routine always has its own, a task its tick, which goes
 * first where the title needs the room. Windows: lib/itemKind.js.
 */
enum class ItemKind {
    EVENT, SLOT, TASK, ROUTINE;

    /** Whether it shows its icon, with ([narrow] false) or without room to spare. */
    fun marked(narrow: Boolean): Boolean = when (this) {
        EVENT -> false
        SLOT, ROUTINE -> true
        TASK -> !narrow
    }

    companion object {
        fun of(a: AgendaItem): ItemKind = when {
            a.routine != null -> ROUTINE
            a.task != null -> TASK
            a.slot -> SLOT
            else -> EVENT
        }
    }
}
