package to.wim.planner.data.model

import java.time.LocalDate

/**
 * Opslaan on a routine's screen, as the PC's (Routines.jsx, onSave): the name, then the state, then
 * each moment out of the calendar, moved or planned, one after the other, stopping at the first that
 * fails (audit B4). Plain, so it is unit tested; the ViewModel runs the steps.
 */
object RoutineSave {
    sealed interface Step {
        /** [base]: the routine as the screen had it, so only its name is written. */
        data class Rename(val routine: Routine, val base: Routine? = null) : Step
        data class State(val routine: Routine, val moment: CalMoment?, val state: String) : Step
        data class Unplan(val moment: CalMoment) : Step
        data class Move(val routine: Routine, val moment: CalMoment, val day: LocalDate, val time: String?, val minutes: Int?, val free: Boolean) : Step
        data class Plan(val routine: Routine, val day: LocalDate, val time: String?, val minutes: Int?, val free: Boolean) : Step
    }

    /**
     * The steps for [stored] with the screen's [title], its state [state] (it opened with [startState]
     * for moment [moment]) and the Planning card's [changes], in the order they run.
     */
    fun steps(stored: Routine, title: String, moment: CalMoment?, startState: String, state: String, changes: List<RoutinePlanChange>): List<Step> {
        val out = mutableListOf<Step>()
        // The steps after a new name write that name too (the moments' titles in the calendar and the log).
        val r = if (title.isNotBlank()) stored.copy(name = title.trim()) else stored
        if (r.name != stored.name) out += Step.Rename(r, stored)
        fun named(m: CalMoment) = if (r.name == stored.name) m else m.copy(routine = m.routine.copy(name = r.name))
        // What an undo puts back keeps the name it had: a tick taken back, a moment out of the calendar.
        if (state != startState) out += if (state == "open") Step.State(stored, moment, state) else Step.State(r, moment?.let(::named), state)
        changes.forEach { c ->
            val p = c.plan
            val d = p?.day
            val minutes = if (p?.start != null && p.end != null) (p.end - p.start).takeIf { it > 0 } else null
            val time = p?.start?.let { "%02d:%02d".format(java.util.Locale.ROOT, it / 60, it % 60) }
            when {
                c.op == "unplan" || d == null -> c.m?.let { out += Step.Unplan(it) }
                c.m != null -> out += Step.Move(r, named(c.m), d, time, minutes, c.free)
                else -> out += Step.Plan(r, d, time, minutes, c.free)
            }
        }
        return out
    }

    /** Whether every row of the Planning card can be saved: no end at or before its start (as the PC's 'invalid'). */
    fun plansValid(rows: List<RoutinePlanRow>): Boolean = rows.all { PlanForm.valid(it.plan) }

    /** Runs [steps] in order with [run] and stops at the first that fails; how many succeeded. */
    suspend fun <T> inOrder(steps: List<T>, run: suspend (T) -> Boolean): Int {
        var done = 0
        for (s in steps) {
            if (!run(s)) break
            done++
        }
        return done
    }
}
