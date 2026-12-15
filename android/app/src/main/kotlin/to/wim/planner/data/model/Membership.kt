package to.wim.planner.data.model

import java.time.ZoneId

/**
 * Which tasks are drawn inside which event (spec section 4).
 *  - Time slot (an event in the slot calendar): the task list in its description decides, as
 *    long as the task is still planned on the same day; a task whose planning no longer matches
 *    the slot's time follows the slot ([corrections]). A completed task, or one that is no longer
 *    among the loaded (open) tasks, is not drawn in the slot: it stays in its description and its
 *    dialog, marked as completed ([done]; Wim, 2026-12-11). The slot's project: [Slots.parse].
 *    Windows/web: planning.js slotMembership (the same rule since 2026-12-15) and slotTaskOpen.
 *  - Meeting: only through an explicit link in the synced `planning` document (ordered by the
 *    link's order number, then planning start, then title). A linked task
 *    follows the meeting when it moved; a link whose meeting is not in the loaded events is
 *    reported in [missing] so the caller can check whether it moved away or is gone.
 *  - Every other planned task is a loose block of its own.
 */
data class Membership(
    /** Event key -> tasks inside it, in display order. */
    val members: Map<String, List<Task>>,
    /** Task id -> key of the event it is drawn inside. */
    val hostOf: Map<String, String>,
    /** Tasks whose planning has to move to their slot's or meeting's time. */
    val corrections: List<Pair<Task, Plan>>,
    /** Meeting links whose event was not among the loaded events (key = Task.meetingKey); see [MembershipRules.checkable]. */
    val missing: Map<String, MeetingLink>,
    /** Meeting links to drop: the meeting is declined or became all day. */
    val drop: List<String>,
    /** Slot key -> its completed tasks, in the description's order (after the open ones when written). */
    val done: Map<String, List<SlotDone>> = emptyMap(),
)

/**
 * A completed task of a time slot: [task] when it is still loaded (done), else null, with the
 * [title] and [url] its slot's description has for it.
 */
data class SlotDone(val id: String, val title: String, val url: String, val task: Task? = null)

object MembershipRules {
    /**
     * The [missing] links that may be looked up: only those of a calendar that is in the loaded
     * calendar list ([calendarIds]). A link to a calendar that is not loaded (its Google account
     * failed or is not connected on this device) is left alone: not asked for, not dropped.
     */
    fun checkable(missing: Map<String, MeetingLink>, calendarIds: Collection<String>): Map<String, MeetingLink> {
        val known = calendarIds.toSet()
        return missing.filterValues { it.cal in known }
    }

    fun compute(
        events: List<CalEvent>,
        tasks: List<Task>,
        settings: PlannerSettings,
        meetings: Map<String, MeetingLink>,
        zone: ZoneId,
        /** The routines' keys: a block's line with one of these is a routine moment, never a task ([Routines.pageKey]). */
        routineKeys: Set<String> = emptySet(),
    ): Membership {
        val byId = tasks.associateBy { it.id }
        val byMeetingKey = tasks.associateBy { it.meetingKey }
        val members = LinkedHashMap<String, MutableList<Task>>()
        val hostOf = HashMap<String, String>()
        val corrections = mutableListOf<Pair<Task, Plan>>()
        val done = LinkedHashMap<String, List<SlotDone>>()
        // Out of office and a working location take no tasks and are never a slot ([StatusEvents]).
        val timed = events.filter { !it.allDay && !StatusEvents.takesNoTasks(it) }

        for (slot in timed.filter { Slots.isSlot(it, settings) }) {
            val info = Slots.parse(slot, settings)
            val list = mutableListOf<Task>()
            val finished = mutableListOf<SlotDone>()
            for (id in info.taskIds) {
                if (Routines.pageKey(id) in routineKeys) continue
                val t = byId[id]
                if (t == null || t.done) {
                    finished += SlotDone(id, t?.title ?: info.titles[id].orEmpty(), t?.url ?: info.urls[id].orEmpty(), t)
                    continue
                }
                if (hostOf.containsKey(id)) continue
                val p = Planning.planOf(t, zone) ?: continue
                if (p.allDay || Dates.dayOf(p.start, zone) != Dates.dayOf(slot.start, zone)) continue
                hostOf[id] = slot.key
                list += t
                // A task that keeps only a start is compared by its start (Windows/web: slotMembership).
                if (p.start != slot.start || (!Planning.noEnd(t) && p.end != slot.end)) corrections += t to Plan(slot.start, slot.end, false)
            }
            members[slot.key] = list
            if (finished.isNotEmpty()) done[slot.key] = finished
        }

        val eventByKey = timed.associateBy { "${it.calendarId}|${it.id}" }
        val missing = LinkedHashMap<String, MeetingLink>()
        val drop = mutableListOf<String>()
        for ((key, link) in meetings) {
            val t = byMeetingKey[key] ?: continue
            if (hostOf.containsKey(t.id)) continue
            val ev = eventByKey["${link.cal}|${link.ev}"]
            if (ev == null) {
                val allDayCopy = events.any { it.calendarId == link.cal && it.id == link.ev }
                if (allDayCopy) drop += key else missing[key] = link
                continue
            }
            if (ev.declined) {
                drop += key
                continue
            }
            // A task whose planning was taken away is no longer in the meeting: never planned back
            // at its time (issue #244, also when the planning was cleared in its service).
            val p = Planning.planOf(t, zone) ?: continue
            hostOf[t.id] = ev.key
            members.getOrPut(ev.key) { mutableListOf() } += t
            if (p.allDay || p.start != ev.start || p.end != ev.end) corrections += t to Plan(ev.start, ev.end, false)
        }

        // Order: slots by their description, meetings by order number, then planning start, then title.
        val sorted = members.mapValues { (k, list) ->
            val ev = eventByKey[k]
            if (Slots.isSlot(ev, settings)) list.toList()
            else MeetingOrder.sort(list, meetings) { Planning.planOf(it, zone)?.start }
        }
        return Membership(sorted, hostOf, corrections, missing, drop, done)
    }
}

/** Side-by-side placement of overlapping blocks within one day column. */
data class Placement(val column: Int, val columns: Int)

object Overlap {
    data class Item(val key: String, val start: Long, val end: Long)

    fun place(items: List<Item>): Map<String, Placement> {
        val sorted = items.sortedWith(compareBy({ it.start }, { -it.end }))
        val out = HashMap<String, Placement>()
        var cluster = mutableListOf<Pair<Item, Int>>()
        var clusterEnd = Long.MIN_VALUE
        val colEnds = mutableListOf<Long>()
        fun flush() {
            val n = (cluster.maxOfOrNull { it.second } ?: -1) + 1
            for ((it, c) in cluster) out[it.key] = Placement(c, n)
            cluster = mutableListOf()
            colEnds.clear()
        }
        for (item in sorted) {
            if (cluster.isNotEmpty() && item.start >= clusterEnd) flush()
            val end = maxOf(item.end, item.start + 15 * Dates.MINUTE)
            var col = colEnds.indexOfFirst { it <= item.start }
            if (col < 0) {
                col = colEnds.size
                colEnds += end
            } else {
                colEnds[col] = end
            }
            cluster += item to col
            clusterEnd = if (cluster.size == 1) end else maxOf(clusterEnd, end)
        }
        flush()
        return out
    }
}
