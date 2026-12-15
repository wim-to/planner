package to.wim.planner.data.model

/**
 * How an agenda item is drawn in the widgets' lists (Vandaag, Planning, Agenda en taken; Wim,
 * 2026-12-04): a task is one small line (its start time, then its title), an all-day event its
 * title only ("Hele dag" is left out), any other event its title over its times.
 */
object WidgetLine {
    enum class Kind { TASK, ALL_DAY, EVENT }

    fun of(a: AgendaItem): Kind = when {
        a.task != null || a.routine != null -> Kind.TASK
        a.allDay -> Kind.ALL_DAY
        else -> Kind.EVENT
    }

    /**
     * Which icon an event shows before its title, as in the app's calendar (Wim, 2026-12-08: a
     * time slot and an appointment must be told apart in the widgets too).
     */
    enum class Mark { SLOT, MEETING, EVENT }

    fun mark(a: AgendaItem): Mark? = when {
        a.task != null || a.event == null -> null
        a.slot -> Mark.SLOT
        a.event.guests.isNotEmpty() -> Mark.MEETING
        else -> Mark.EVENT
    }

    /** A slot's colour is as strong as an appointment's; its icon tells it apart (Wim, 2026-12-09). */
    @Suppress("UNUSED_PARAMETER")
    fun alpha(a: AgendaItem, base: Float): Float = base
}
