package to.wim.planner.data.model

import java.time.LocalDate
import java.time.ZoneId

/**
 * How an agenda item is drawn in the widgets' lists (Vandaag, Planning, Agenda en taken; Wim,
 * 2026-12-04): a task is one small line (its start time, then its title), an all-day event its
 * title only ("Hele dag" is left out), any other event its title over its times.
 */
object WidgetLine {
    enum class Kind { TASK, ALL_DAY, EVENT }

    /** [day]: the day it is listed under; an event over several days is one line there too ([AgendaItem.part]). */
    fun of(a: AgendaItem, day: LocalDate, zone: ZoneId): Kind = when {
        a.task != null || a.routine != null -> Kind.TASK
        a.allDay || a.part(day, zone) != null -> Kind.ALL_DAY
        else -> Kind.EVENT
    }

    /** A slot's colour is as strong as an appointment's; its icon tells it apart (Wim, 2026-12-09). */
    @Suppress("UNUSED_PARAMETER")
    fun alpha(a: AgendaItem, base: Float): Float = base
}
