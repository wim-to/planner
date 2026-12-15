package to.wim.planner.data.model

import java.time.ZoneId

/**
 * Tijd blokkeren (docs/redesign/step3.md, section 4): a planned task or routine moment with a time
 * makes a block of its project at exactly its start and end, with the item inside. Offered only
 * when the item has a project and is not in a block already. Windows/web: lib/timeBlock.js.
 */
object TimeBlock {
    /** Whether a task's panel and menu offer Tijd blokkeren: open, planned at a time, with a project, not in a block or meeting ([hostKey]). */
    fun offerTask(task: Task, hostKey: String?, projects: List<Project>, zone: ZoneId): Boolean =
        !task.done && hostKey == null && projects.any { it.id == task.projectId } && Planning.planOf(task, zone)?.allDay == false

    /**
     * Whether routine [r] is in a block on the day of [start]: a block that day whose description
     * lists the routine (its Notion page link), as a block lists its tasks.
     */
    fun routineInBlock(r: Routine, start: Long, events: List<CalEvent>, settings: PlannerSettings, zone: ZoneId): Boolean {
        val key = Routines.pageKey(r.id)
        if (key.isEmpty()) return false
        val day = Dates.dayOf(start, zone)
        return events.any { e ->
            Slots.isSlot(e, settings) && Dates.dayOf(e.start, zone) == day && Slots.parse(e, settings).taskIds.any { Routines.pageKey(it) == key }
        }
    }

    /**
     * The routine moments drawn inside a block (step3.md, "Routines in a block"), moment id → block
     * key, as the PC's lib/planning.js slotRoutines: per block (by start) and per routine its
     * description lists, the open (not done or skipped) timed moment of that routine on the block's
     * day nearest to the block's start, in at most one block. The list order is the description's.
     */
    fun routineHosts(moments: List<CalMoment>, events: List<CalEvent>, settings: PlannerSettings, zone: ZoneId): Map<String, String> {
        if (moments.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (e in events.filter { !it.allDay && Slots.isSlot(it, settings) }.sortedBy { it.start }) {
            val day = Dates.dayOf(e.start, zone).toString()
            val at = java.time.Instant.ofEpochMilli(e.start).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
            for (key in Slots.parse(e, settings).taskIds.map(Routines::pageKey).distinct()) {
                val m = moments.filter { x ->
                    x.id !in out && x.time != null && x.state != "done" && x.state != "skipped" && x.day == day && Routines.pageKey(x.routine.id) == key
                }.minByOrNull { kotlin.math.abs(Routines.minutes(it.time!!) - at) } ?: continue
                out[m.id] = e.key
            }
        }
        return out
    }

    /** Whether a routine moment offers Tijd blokkeren: at a time ([time]), its routine has a project, not in a block already ([inBlock]). */
    fun offerRoutine(r: Routine, time: String?, projects: List<Project>, inBlock: Boolean): Boolean =
        time != null && !inBlock && Routines.projectOf(r, projects) != null
}
