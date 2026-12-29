package to.wim.planner.ui

import to.wim.planner.data.repo.LoadError

/** What the refresh button in the top bar shows (Wim, 2026-12-29). Plain, so it is unit tested. */
enum class SyncLook {
    REFRESH,

    /** A refresh is running. */
    BUSY,

    /** Changes made offline are still being sent. */
    WAITING,
    OFFLINE,

    /** A source failed for another reason than being offline. */
    FAILED,
    ;

    companion object {
        fun of(refreshing: Boolean, offline: Boolean, waiting: Int, errors: List<LoadError>): SyncLook = when {
            refreshing -> BUSY
            errors.any { !it.offline } -> FAILED
            offline || errors.isNotEmpty() -> OFFLINE
            waiting > 0 -> WAITING
            else -> REFRESH
        }
    }
}
