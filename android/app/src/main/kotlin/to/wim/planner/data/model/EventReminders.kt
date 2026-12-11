package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * An event's own reminders, as in Google Calendar (Wim, 2026-12-10): the calendar's defaults, or
 * a list of its own that replaces them (Google's `reminders.useDefault` and `overrides`), so they
 * sync with Google Calendar and every device. Planner edits the popup reminders and keeps the
 * others (e-mail) as Google has them. Plain, so it is unit tested; Windows/web: lib/eventReminders.js.
 */
object EventReminders {
    /** Google takes at most 5 reminders on an event. */
    const val MAX = 5

    /** What "Herinnering toevoegen" offers for an event with times: minutes before its start. */
    val TIMED_CHOICES = listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080)

    /** For a whole day, minutes before 0:00 of that day: the day before, two days and a week before, each at 9:00. */
    val ALL_DAY_CHOICES = listOf(900, 2340, 9540)

    /** What to write: [minutes] of its own, or null for the calendar's defaults. */
    data class Choice(val minutes: List<Int>?)

    /** How to name a reminder; [key] picks the words, [time] is minutes after midnight for a whole day. */
    data class Name(val key: Key, val n: Int, val time: Int? = null)

    enum class Key { AT_START, MINUTES, HOURS, DAYS, WEEKS, ON_DAY, DAYS_AT, WEEKS_AT }

    fun sorted(list: List<Int>): List<Int> = list.distinct().sorted()

    /** Whether two choices (null = the defaults, else minutes) are the same. */
    fun same(a: List<Int>?, b: List<Int>?): Boolean = if (a == null || b == null) a == b else sorted(a) == sorted(b)

    /**
     * Google's `reminders` for [minutes] (null: the calendar's defaults), keeping [others], the
     * event's reminders that aren't popups (e-mail), as Google has them now.
     */
    fun body(minutes: List<Int>?, others: List<JsonElement> = emptyList()): JsonObject {
        if (minutes == null) return JsonObject(mapOf("useDefault" to JsonPrimitive(true)))
        val keep = others.take(MAX)
        val popups = sorted(minutes).take(MAX - keep.size).map { JsonObject(mapOf("method" to JsonPrimitive("popup"), "minutes" to JsonPrimitive(it))) }
        return JsonObject(mapOf("useDefault" to JsonPrimitive(false), "overrides" to JsonArray(keep + popups)))
    }

    /** The overrides of a raw Google event that aren't popups (e-mail): kept when the popups change. */
    fun others(raw: JsonObject?): List<JsonElement> {
        val r = raw?.get("reminders") as? JsonObject ?: return emptyList()
        if ((r["useDefault"] as? JsonPrimitive)?.content != "false") return emptyList()
        return (r["overrides"] as? JsonArray).orEmpty().filter { o -> ((o as? JsonObject)?.get("method") as? JsonPrimitive)?.content != "popup" }
    }

    /** The choices "Herinnering toevoegen" offers next to [list]: the ones not in it, none when full. */
    fun choices(list: List<Int>, allDay: Boolean, max: Int = MAX): List<Int> =
        if (list.size >= max) emptyList() else (if (allDay) ALL_DAY_CHOICES else TIMED_CHOICES).filter { it !in list }

    /**
     * How to name a reminder. With times: at the start, or minutes, hours, days or weeks before.
     * For a whole day: on the day, the day(s) or week(s) before, at [Name.time].
     */
    fun describe(minutes: Int, allDay: Boolean): Name {
        if (allDay) {
            val days = (minutes + 1439) / 1440
            val time = days * 1440 - minutes
            return when {
                days == 0 -> Name(Key.ON_DAY, 0, time)
                days % 7 == 0 -> Name(Key.WEEKS_AT, days / 7, time)
                else -> Name(Key.DAYS_AT, days, time)
            }
        }
        return when {
            minutes == 0 -> Name(Key.AT_START, 0)
            minutes % 10080 == 0 -> Name(Key.WEEKS, minutes / 10080)
            minutes % 1440 == 0 -> Name(Key.DAYS, minutes / 1440)
            minutes % 60 == 0 -> Name(Key.HOURS, minutes / 60)
            else -> Name(Key.MINUTES, minutes)
        }
    }

    /**
     * Whether an event's reminders can be set: in a Google calendar you can write, also on an
     * invitation (reminders are your own in Google), not on a time slot nor out of office, focus
     * time or a working location. Windows/web: canRemind.
     */
    fun canSet(writable: Boolean, isSlot: Boolean, status: Boolean, onDevice: Boolean = false): Boolean = writable && !isSlot && !status && !onDevice
}
