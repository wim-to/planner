package to.wim.planner.data.model

/**
 * How an agenda item is drawn in the widgets' lists (Vandaag, Planning, Agenda en taken; Wim,
 * 2026-12-04): a task is one small line (its start time, then its title), an all-day event its
 * title only ("Hele dag" is left out), any other event its title over its times.
 */
object WidgetLine {
    enum class Kind { TASK, ALL_DAY, EVENT }

    fun of(a: AgendaItem): Kind = when {
        a.task != null -> Kind.TASK
        a.allDay -> Kind.ALL_DAY
        else -> Kind.EVENT
    }
}
