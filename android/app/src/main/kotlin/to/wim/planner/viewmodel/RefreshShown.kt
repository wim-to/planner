package to.wim.planner.viewmodel

/**
 * Whether the pull-to-refresh indicator shows (Wim, 2026-12-07, issue #174): only while a refresh
 * the person asked for runs (a pull, or the first load when the app opens), never for the loads
 * in between (every minute, on resume, a change pushed from elsewhere, another week). Several can
 * run at once; the indicator stays until the last one ends.
 */
class RefreshShown {
    private var running = 0

    val shown: Boolean @Synchronized get() = running > 0

    /** A refresh that shows the indicator starts. */
    @Synchronized
    fun start() {
        running++
    }

    /** That refresh ended (also when it failed or was cancelled); returns whether it still shows. */
    @Synchronized
    fun end(): Boolean {
        if (running > 0) running--
        return running > 0
    }
}
