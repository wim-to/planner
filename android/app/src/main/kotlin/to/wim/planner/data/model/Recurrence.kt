package to.wim.planner.data.model

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Which part of a repeating event an edit or delete applies to (spec: "Also in this release" 3). */
enum class SeriesScope { THIS, FOLLOWING, ALL }

/**
 * "This and following" splits a series: a new series starts at the instance with the same rule
 * for the occurrences that were left, and the old series ends before it (RRULE UNTIL). Plain, so
 * it is unit tested.
 */
object Recurrence {
    private val UNTIL_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    private val UNTIL_DAY = DateTimeFormatter.ofPattern("yyyyMMdd")

    /**
     * The answers of the "this / following / all" question, in order; the first is chosen when it
     * opens. [following] false leaves out "this and following" (an invitation's own style).
     */
    fun scopeChoices(following: Boolean): List<SeriesScope> =
        listOfNotNull(SeriesScope.THIS, SeriesScope.FOLLOWING.takeIf { following }, SeriesScope.ALL)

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

    /** True when a rule of the series ends after a number of occurrences (COUNT). */
    fun hasCount(lines: List<String>): Boolean = lines.any { it.startsWith("RRULE:") && countOf(it) != null }

    /** True when the series has dates left out or added by hand: its occurrences can't be counted from its instances. */
    fun hasExtraDates(lines: List<String>): Boolean = lines.any { it.startsWith("EXDATE") || it.startsWith("RDATE") }

    private fun countOf(rule: String): Int? =
        rule.removePrefix("RRULE:").split(';').firstOrNull { it.substringBefore('=').uppercase() == "COUNT" }?.substringAfter('=')?.trim()?.toIntOrNull()

    /** How many of the series' occurrences ([starts], deleted ones included) come before [instanceStart]. */
    fun occurrencesBefore(starts: List<Long>, instanceStart: Long): Int = starts.count { it < instanceStart }

    /** An UNTIL value for an occurrence that starts at [ms]: a day for an all-day series, else the moment in UTC. */
    fun until(ms: Long, allDay: Boolean, zone: ZoneId): String =
        if (allDay) UNTIL_DAY.format(Dates.dayOf(ms, zone)) else UNTIL_FORMAT.format(Instant.ofEpochMilli(ms))

    /**
     * The rule for the new series: the same RRULE (an UNTIL stays), no exception dates before it.
     * A COUNT becomes what is left of it after the [before] occurrences of the old series, so both
     * halves together end where the series ended. When that is not known, the new series ends at
     * [lastUntil] (see [until]) instead, the last occurrence of the series. With neither the COUNT
     * stays, so the series still ends.
     */
    fun continueFrom(lines: List<String>, before: Int? = null, lastUntil: String? = null): List<String> = lines.mapNotNull { line ->
        when {
            line.startsWith("RRULE:") -> {
                val count = countOf(line)
                val left = if (count != null && before != null) (count - before).takeIf { it >= 1 } else null
                val parts = line.removePrefix("RRULE:").split(';').mapNotNull { p ->
                    when {
                        p.substringBefore('=').uppercase() != "COUNT" -> p
                        left != null -> "COUNT=$left"
                        lastUntil != null -> null
                        else -> p
                    }
                }
                "RRULE:" + (if (count != null && left == null && lastUntil != null) parts + "UNTIL=$lastUntil" else parts).joinToString(";")
            }
            line.startsWith("EXDATE") || line.startsWith("RDATE") -> null
            else -> line
        }
    }

    /** The event id an edit with [scope] goes to: the instance, or the series master. */
    fun targetId(e: CalEvent, scope: SeriesScope): String = if (scope == SeriesScope.THIS) e.id else e.recurringEventId ?: e.id
}
