package to.wim.planner.data.model

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Which part of a repeating event an edit or delete applies to (spec: "Also in this release" 3). */
enum class SeriesScope { THIS, FOLLOWING, ALL }

/**
 * "This and following" splits a series: the old series ends before the instance (RRULE UNTIL)
 * and a new series starts at it with the same rule. Plain, so it is unit tested.
 */
object Recurrence {
    private val UNTIL_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

    /** The master's recurrence lines, ended just before [instanceStart] (UNTIL replaces COUNT and an older UNTIL). */
    fun endBefore(lines: List<String>, instanceStart: Long): List<String> {
        val until = UNTIL_FORMAT.format(Instant.ofEpochMilli(instanceStart - 1000))
        return lines.map { line ->
            if (!line.startsWith("RRULE:")) return@map line
            val parts = line.removePrefix("RRULE:").split(';').filter { p ->
                val k = p.substringBefore('=').uppercase()
                k != "UNTIL" && k != "COUNT"
            }
            "RRULE:" + (parts + "UNTIL=$until").joinToString(";")
        }
    }

    /** The rule for the new series: same RRULE without COUNT (an UNTIL stays), no exception dates before it. */
    fun continueFrom(lines: List<String>): List<String> = lines.mapNotNull { line ->
        when {
            line.startsWith("RRULE:") -> "RRULE:" + line.removePrefix("RRULE:").split(';').filter { it.substringBefore('=').uppercase() != "COUNT" }.joinToString(";")
            line.startsWith("EXDATE") || line.startsWith("RDATE") -> null
            else -> line
        }
    }

    /** The event id an edit with [scope] goes to: the instance, or the series master. */
    fun targetId(e: CalEvent, scope: SeriesScope): String = if (scope == SeriesScope.THIS) e.id else e.recurringEventId ?: e.id
}
