package to.wim.planner.data.model

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Which meeting a task belongs to: Google calendar id and event id, and [o], its place among the
 * meeting's tasks once they were reordered (null: links from before 2026-11-29 or older apps; those
 * come after the numbered ones, by planning start, then title).
 */
data class MeetingLink(val cal: String, val ev: String, val o: Int? = null)

/** The order inside a meeting (same rules as `meetingTasks` / `placeInMeeting` on Windows and the web). */
object MeetingOrder {
    /** The meeting's tasks in display order: order number first, then planning start, then title. */
    fun sort(tasks: List<Task>, links: Map<String, MeetingLink>, start: (Task) -> Long?): List<Task> =
        tasks.sortedWith(compareBy({ links[it.meetingKey]?.o ?: Int.MAX_VALUE }, { start(it) ?: Long.MAX_VALUE }, { it.title.lowercase() }))

    /** [links] with order numbers 0, 1, 2, … for these meeting keys of [cal]/[ev], in this order. */
    fun number(links: Map<String, MeetingLink>, cal: String, ev: String, keys: List<String>): Map<String, MeetingLink> =
        links + keys.mapIndexed { i, k -> k to MeetingLink(cal, ev, i) }

    /**
     * [links] after the task with meeting key [moved] is dropped at insertion [index] among
     * [current] (the meeting's keys as drawn, [moved] included when it already is in it).
     */
    fun place(links: Map<String, MeetingLink>, cal: String, ev: String, current: List<String>, moved: String, index: Int?): Map<String, MeetingLink> =
        number(links, cal, ev, Slots.dropInto(current, moved, index) { it })
}

/**
 * The second synced document, `planning` (spec section 4): the plannings and deadlines Planner
 * itself keeps ([TaskDates.PLANNER], by [TaskDates.planKey]) and the explicit task-to-meeting links.
 */
data class PlanningDoc(
    val plans: Map<String, PlanValues> = emptyMap(),
    val meetings: Map<String, MeetingLink> = emptyMap(),
    val raw: JsonObject = JsonObject(emptyMap()),
    val deadlines: Map<String, String> = emptyMap(),
) {
    companion object {
        fun decode(doc: JsonObject?): PlanningDoc {
            val d = doc ?: JsonObject(emptyMap())
            val plans = d.o("plans")?.mapNotNull { (id, v) ->
                val o = v as? JsonObject ?: return@mapNotNull null
                val ps = o.s("ps") ?: return@mapNotNull null
                id to PlanValues(ps, o.s("pe"))
            }?.toMap().orEmpty()
            val meetings = d.o("meetings")?.mapNotNull { (k, v) ->
                val o = v as? JsonObject ?: return@mapNotNull null
                val cal = o.s("cal") ?: return@mapNotNull null
                val ev = o.s("ev") ?: return@mapNotNull null
                k to MeetingLink(cal, ev, (o["o"] as? JsonPrimitive)?.intOrNull)
            }?.toMap().orEmpty()
            val deadlines = d.o("deadlines")?.let { o -> o.keys.mapNotNull { id -> o.s(id)?.takeIf { it.isNotEmpty() }?.let { id to it } } }?.toMap().orEmpty()
            return PlanningDoc(plans, meetings, d, deadlines)
        }

        fun encode(p: PlanningDoc): JsonObject = overlay(
            p.raw,
            mapOf(
                "plans" to JsonObject(p.plans.mapValues { (_, v) -> jsonOf("ps" to v.ps, "pe" to (v.pe ?: JsonNull)) }),
                "meetings" to JsonObject(
                    p.meetings.mapValues { (_, m) ->
                        JsonObject(mapOf("cal" to JsonPrimitive(m.cal), "ev" to JsonPrimitive(m.ev)) + (m.o?.let { mapOf("o" to JsonPrimitive(it)) } ?: emptyMap()))
                    },
                ),
                // Only once there is one: a document without them stays as it is.
                "deadlines" to JsonObject(p.deadlines.mapValues { (_, v) -> JsonPrimitive(v) }).takeIf { it.isNotEmpty() || p.raw.containsKey("deadlines") },
            ),
        )
    }
}
