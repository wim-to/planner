package to.wim.planner.ui.drag

import java.time.Instant
import java.time.ZoneId

/** What is felt when a dragged item moves to another time: a tick per quarter, a firmer one on the whole hour. Plain, so it is unit tested. */
object QuarterTick {
    enum class Tick { QUARTER, HOUR }

    /** From [before] to [now] (ms; null: not on the hours) in [zone]. Coming onto the hours isn't a step. */
    fun of(before: Long?, now: Long?, zone: ZoneId): Tick? = when {
        before == null || now == null || before == now -> null
        Instant.ofEpochMilli(now).atZone(zone).minute == 0 -> Tick.HOUR
        else -> Tick.QUARTER
    }
}
