package to.wim.planner.data.model

/**
 * Keeps one background refresh at a time. Scheduling the job again while it runs would stop it
 * halfway, so a change that comes in meanwhile is noted instead and loaded right after.
 */
class RefreshGate {
    private var running = false
    private var again = false
    private var againToggl = false

    /** A change came in: true when a refresh should be scheduled, false when the running one takes it. */
    @Synchronized
    fun request(toggl: Boolean): Boolean {
        if (!running) return true
        again = true
        againToggl = againToggl || toggl
        return false
    }

    @Synchronized
    fun start() {
        running = true
    }

    /**
     * After a run: the Toggl flag for one more run when a change came in meanwhile; else null, and
     * from then on a change schedules a new refresh (in the same step, so none is lost).
     */
    @Synchronized
    fun next(): Boolean? {
        if (!again) {
            running = false
            return null
        }
        val toggl = againToggl
        again = false
        againToggl = false
        return toggl
    }

    @Synchronized
    fun done() {
        running = false
        again = false
        againToggl = false
    }
}
