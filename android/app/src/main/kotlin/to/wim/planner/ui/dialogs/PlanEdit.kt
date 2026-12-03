package to.wim.planner.ui.dialogs

import to.wim.planner.data.model.Plan

/** What the task screen's planning fields ask for when the form is saved. */
object PlanEdit {
    /**
     * The planning to write, or null to leave the task's planning alone: only when the person
     * changed a planning field ([touched]) and it differs from what the task has now.
     */
    fun pending(current: Plan?, picked: Plan, touched: Boolean): Plan? {
        if (!touched || picked.end <= picked.start) return null
        val same = current != null && current.start == picked.start && current.end == picked.end && current.allDay == picked.allDay
        return picked.takeUnless { same }
    }
}
