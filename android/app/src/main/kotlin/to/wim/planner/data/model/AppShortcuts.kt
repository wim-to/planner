package to.wim.planner.data.model

/**
 * The launcher's shortcuts (long press on the app icon), the same four as the Windows jump list
 * and tray (Wim, 2026-12-05). Each opens what "+" or the bottom bar opens: one way per action.
 */
object AppShortcuts {
    /** [id] is the launcher's: start and stop share it, so one replaces the other. "timer:stop" asks first what the project requires, as Stop in the app. */
    enum class Kind(val id: String, val target: String) {
        NEW_EVENT("event", "new:event"),
        NEW_TASK("task", "new:task"),
        TIMER_START("timer", "new:timer"),
        TIMER_STOP("timer", "timer:stop"),
        /** Vandaag (redesign step 4: was Taken). The launcher id stays, so a pinned shortcut is replaced. */
        TODAY("tasks", "place:today"),
    }

    /** Launchers show at most four shortcuts; the list never holds more. */
    const val MAX = 4

    /**
     * The shortcuts in launcher order (rank 0 first), the same order as the Windows
     * jump list and tray menu: Vandaag, the timer, Nieuwe afspraak, Nieuwe taak. The timer only when
     * time can be tracked, and then Stop while one runs (a running timer can always be stopped,
     * even when the project is gone).
     */
    fun list(running: Boolean, canTime: Boolean): List<Kind> = buildList {
        add(Kind.TODAY)
        if (running) add(Kind.TIMER_STOP) else if (canTime) add(Kind.TIMER_START)
        add(Kind.NEW_EVENT)
        add(Kind.NEW_TASK)
    }
}
