package to.wim.planner.data.model

/**
 * What an item in the calendar is, and whether it shows an icon (Wim, 2026-12-29: only what must be told
 * apart from an appointment gets one). All are filled alike in their colour (Wim, 2026-12-30: the outline
 * of a task and a routine was too harsh), so the icon is what tells them apart, however narrow the place: an
 * appointment never has one, a time slot its list, a task its tick, a routine its own. Windows: lib/itemKind.js.
 */
enum class ItemKind {
    EVENT, SLOT, TASK, ROUTINE;

    companion object {
        fun of(a: AgendaItem): ItemKind = when {
            a.routine != null -> ROUTINE
            a.task != null -> TASK
            a.slot -> SLOT
            else -> EVENT
        }
    }
}
