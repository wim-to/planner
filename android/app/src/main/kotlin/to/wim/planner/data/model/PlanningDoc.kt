package to.wim.planner.data.model

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Which meeting a task belongs to: Google calendar id and event id. */
data class MeetingLink(val cal: String, val ev: String)

/**
 * The second synced document, `planning` (spec section 4): ClickUp planning (kept by Planner
 * only, never written to ClickUp) and the explicit task-to-meeting links.
 */
data class PlanningDoc(
    val plans: Map<String, PlanValues> = emptyMap(),
    val meetings: Map<String, MeetingLink> = emptyMap(),
    val raw: JsonObject = JsonObject(emptyMap()),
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
                k to MeetingLink(cal, ev)
            }?.toMap().orEmpty()
            return PlanningDoc(plans, meetings, d)
        }

        fun encode(p: PlanningDoc): JsonObject = overlay(
            p.raw,
            mapOf(
                "plans" to JsonObject(p.plans.mapValues { (_, v) -> jsonOf("ps" to v.ps, "pe" to (v.pe ?: JsonNull)) }),
                "meetings" to JsonObject(p.meetings.mapValues { (_, m) -> JsonObject(mapOf("cal" to JsonPrimitive(m.cal), "ev" to JsonPrimitive(m.ev))) }),
            ),
        )
    }
}
