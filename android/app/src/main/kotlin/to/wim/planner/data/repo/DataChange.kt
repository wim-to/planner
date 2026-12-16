package to.wim.planner.data.repo

/** Whether a load brought anything new, for what reacts to every change of the data (Background). */
object DataChange {
    /**
     * [a] and [b] hold the same events, tasks, time and the rest: the times a load stamps on the
     * data (when it loaded, when the coming days were read, when it was last online) don't count.
     */
    fun sameData(a: PlannerData, b: PlannerData): Boolean =
        a === b || a.copy(updatedAt = null, aheadAt = 0, onlineAt = null) == b.copy(updatedAt = null, aheadAt = 0, onlineAt = null)
}
