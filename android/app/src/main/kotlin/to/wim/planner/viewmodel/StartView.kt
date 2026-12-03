package to.wim.planner.viewmodel

import java.time.LocalDate

/**
 * Where the app opens (Wim, 2026-12-03): always on Kalender, on today, also after it was away for
 * a while; a quick look at another app keeps the place.
 */
object StartView {
    /** Away this long (in the background) and the app comes back on Kalender, today. */
    const val AWAY_MS = 10 * 60_000L

    /** The day to open on: today, or the day a test run names ([openOn], debug builds only). */
    fun anchor(openOn: String?, today: LocalDate): LocalDate =
        openOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: today

    /** True when the app was in the background since [pausedAt] long enough to start over at [now]. */
    fun backToToday(pausedAt: Long?, now: Long): Boolean = pausedAt != null && now - pausedAt >= AWAY_MS
}
