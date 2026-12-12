package to.wim.planner.data.model

import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * How much time a deadline leaves, for its coloured label (docs/design.md, "Deadline labels"; Wim,
 * 2026-12-12). Three steps only: late (error colours), today or tomorrow (a fixed orange) and
 * later (neutral). The same as `deadlineLabel` in windows/src/lib/deadlineLabel.js.
 */
object DeadlineLabel {
    enum class Kind { Late, Today, Tomorrow, Left }
    enum class Urgency { Late, Soon, Later }

    /**
     * [days]: whole days from today to the deadline's day (how many days late for [Kind.Late], 0
     * when it passed earlier today). [hasTime]: the deadline has a time of day; [at] its moment.
     */
    data class Label(val kind: Kind, val days: Int, val hasTime: Boolean, val at: Long) {
        val urgency: Urgency get() = when (kind) {
            Kind.Late -> Urgency.Late
            Kind.Today, Kind.Tomorrow -> Urgency.Soon
            Kind.Left -> Urgency.Later
        }
    }

    fun of(value: String?, now: Long, zone: ZoneId): Label? {
        if (value.isNullOrBlank()) return null
        val at = Dates.parse(value, zone) ?: return null
        val hasTime = !Dates.isDateOnly(value)
        val days = ChronoUnit.DAYS.between(Dates.dayOf(now, zone), Dates.dayOf(at, zone)).toInt()
        val passed = if (hasTime) at < now else days < 0
        return when {
            passed -> Label(Kind.Late, maxOf(0, -days), hasTime, at)
            days == 0 -> Label(Kind.Today, 0, hasTime, at)
            days == 1 -> Label(Kind.Tomorrow, 1, hasTime, at)
            else -> Label(Kind.Left, days, hasTime, at)
        }
    }
}
