package to.wim.planner.data.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * The summary's own filter on Taken, Routines and Tijd (Wim, 2026-12-17: the list's filter only
 * filters the list, the summary has a filter of its own behind the button on its card). The
 * summary's period is kept beside it ([TimePeriods.STATS]); this holds the rest of the same filter:
 * the projects (Routines: categories) left out ([hidden]), the property filters ([facets], Taken and
 * Tijd) and the date a task counts by ([field], Taken). Kept on this device only. Windows: lib/statsFilter.js.
 */
data class StatsFilter(
    val hidden: Set<String> = emptySet(),
    val facets: Map<String, List<String>> = emptyMap(),
    val field: TaskDateField = TaskDateField.DEADLINE,
) {
    /** Whether it leaves anything out or counts tasks by their planning (Wissen is enabled, the button has its dot). */
    val on: Boolean get() = hidden.isNotEmpty() || facets.values.any { it.isNotEmpty() } || this.field != TaskDateField.DEADLINE

    /** How this device keeps it: null for the factory choice. */
    fun encode(): String? {
        if (!on) return null
        val m = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
        if (hidden.isNotEmpty()) m["hidden"] = JsonArray(hidden.sorted().map(::JsonPrimitive))
        Facets.encode(facets)?.let { m["facets"] = PlannerJson.parseToJsonElement(it) }
        if (field != TaskDateField.DEADLINE) m["field"] = JsonPrimitive(field.id)
        return JsonObject(m).toString()
    }

    companion object {
        fun decode(s: String?): StatsFilter {
            val o = s?.let { runCatching { PlannerJson.parseToJsonElement(it).jsonObject }.getOrNull() } ?: return StatsFilter()
            val hidden = (o["hidden"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.orEmpty().toSet()
            val field = (o["field"] as? JsonPrimitive)?.content.let { id -> TaskDateField.entries.firstOrNull { it.id == id } } ?: TaskDateField.DEADLINE
            return StatsFilter(hidden, Facets.normalize(o["facets"]), field)
        }
    }
}
