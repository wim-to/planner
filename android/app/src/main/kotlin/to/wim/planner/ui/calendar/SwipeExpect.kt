package to.wim.planner.ui.calendar

import java.time.LocalDate

/**
 * The bookkeeping of a grid swipe that settled on other days (plain, so it runs on the JVM): until
 * those days arrive the columns keep the offset the animation left; once any other first day is
 * shown the offset goes back to 0, so a swipe can never leave it stuck.
 */
object SwipeExpect {
    /** A swipe that settled [px] to the side and waits for [first] to be shown. */
    data class Pending(val first: LocalDate, val px: Float)

    /** What to add to the offset while [first] is shown: the settled swipe's px once its days are there. */
    fun extra(pending: Pending?, first: LocalDate): Float = if (pending != null && pending.first == first) pending.px else 0f

    /**
     * Whether the offset goes back to 0 now that [first] is shown (was [shown]): always when the
     * days changed, whatever was expected; on the same days only when no swipe waits or moves.
     */
    fun resets(shown: LocalDate, first: LocalDate, pending: Pending?, running: Boolean): Boolean =
        first != shown || (pending == null && !running)
}
