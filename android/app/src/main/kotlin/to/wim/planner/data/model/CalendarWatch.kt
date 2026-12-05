package to.wim.planner.data.model

import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** A Google calendar this phone wants to hear about, with the Google account it belongs to (null = the main one). */
data class WatchTarget(val calendarId: String, val acct: String?)

/**
 * A Google Calendar push channel (events.watch) this phone made. Google sends a short note to the
 * Planner server whenever the calendar changes, until [expiration]; the server passes it on to the
 * phones. A channel without [resourceId] is a failed attempt, kept so the phone waits before it tries again.
 */
@Serializable
data class WatchChannel(
    val calendarId: String,
    val acct: String? = null,
    val id: String,
    val resourceId: String? = null,
    val expiration: Long,
) {
    val target: WatchTarget get() = WatchTarget(calendarId, acct)
}

/** What [CalendarWatch.plan] wants done: new channels to make, channels to end, the rest as it is. */
data class WatchPlan(val create: List<WatchTarget>, val stop: List<WatchChannel>, val keep: List<WatchChannel>)

/**
 * When to make, renew and end the push channels. A channel lives a week; it is renewed on the
 * last day, so there is always one. The channel id is the same on every phone of the account that
 * makes it on the same day, so two phones don't both watch a calendar (Google refuses the second).
 */
object CalendarWatch {
    const val TTL_MS = 7 * Dates.DAY
    const val RENEW_BEFORE_MS = Dates.DAY
    /** After a refused or failed attempt: wait this long before the next. */
    const val RETRY_MS = 6 * 60 * Dates.MINUTE
    /** More calendars than this are not watched (each costs Google a call a week). */
    const val MAX_TARGETS = 25

    fun plan(targets: List<WatchTarget>, have: List<WatchChannel>, now: Long): WatchPlan {
        val wanted = targets.distinct().take(MAX_TARGETS)
        val live = have.filter { it.expiration > now }
        val create = mutableListOf<WatchTarget>()
        val keep = mutableListOf<WatchChannel>()
        val stop = mutableListOf<WatchChannel>()
        for (t in wanted) {
            val mine = live.filter { it.target == t }.sortedByDescending { it.expiration }
            val waiting = mine.firstOrNull { it.resourceId == null }
            val real = mine.filter { it.resourceId != null }
            val newest = real.firstOrNull()
            if (waiting == null && (newest == null || newest.expiration - now <= RENEW_BEFORE_MS)) create += t
            // The newest stays until a new one exists (the caller ends it then); older ones go now.
            keep += listOfNotNull(newest, waiting)
            stop += real.drop(1)
        }
        // Calendars that are off now, or of an account that left.
        stop += live.filter { it.target !in wanted && it.resourceId != null }
        return WatchPlan(create, stop, keep)
    }

    /** The channel id for [target] made on the day of [now] (at most 64 characters, letters and digits only). */
    fun channelId(token: String, target: WatchTarget, now: Long): String {
        val day = Math.floorDiv(now, Dates.DAY)
        val digest = MessageDigest.getInstance("SHA-256").digest("$token\n${target.acct.orEmpty()}\n${target.calendarId}\n$day".toByteArray())
        return "pl" + digest.joinToString("") { "%02x".format(it) }.take(40)
    }
}
