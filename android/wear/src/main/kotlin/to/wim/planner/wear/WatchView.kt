package to.wim.planner.wear

import java.time.Instant
import java.time.ZoneId
import to.wim.planner.watch.WatchItem
import to.wim.planner.watch.WatchSnapshot
import to.wim.planner.watch.WatchTask

/*
 * What the watch's screens, tiles and complications pick out of the phone's [WatchSnapshot].
 * Plain Kotlin, unit tested on the JVM (WatchViewTest).
 */
object WatchView {
    /** "0:05", "1:23", "12:00": hours and minutes, never negative. */
    fun hm(ms: Long): String {
        val minutes = (ms.coerceAtLeast(0) / 60_000)
        return "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
    }

    /** How far the running timer is through its task's planned time, 0..1; null without a plan. */
    fun progress(start: Long, plannedMs: Long?, now: Long): Float? {
        if (plannedMs == null || plannedMs <= 0) return null
        return ((now - start).toFloat() / plannedMs).coerceIn(0f, 1f)
    }

    /** The appointment going on now or coming next today or later: not all-day, not a time slot. */
    fun next(s: WatchSnapshot, now: Long): WatchItem? =
        s.days.asSequence()
            .flatMap { it.items.asSequence() }
            .filter { !it.allDay && !it.slot && it.taskId == null && it.end > now }
            .minByOrNull { it.start }

    /** [item] has started and not ended. */
    fun ongoing(item: WatchItem, now: Long): Boolean = item.start <= now && now < item.end

    /** Today's day in the snapshot, or null when the phone had nothing for today. */
    fun today(s: WatchSnapshot, zone: ZoneId, now: Long): List<WatchItem> {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        return s.days.firstOrNull { it.date == date }?.items.orEmpty()
    }

    /**
     * The open tasks for today: late, due today and planned today, each once, in that order.
     * What the Taken tile and the task complication count.
     */
    fun todayTasks(s: WatchSnapshot, zone: ZoneId, now: Long): List<WatchTask> {
        val byId = s.tasks.associateBy { it.id }
        val ids = LinkedHashSet<String>()
        s.groups.filter { it.group == "Late" || it.group == "Today" }.forEach { ids += it.ids }
        today(s, zone, now).forEach { item ->
            item.taskId?.let { ids += it }
            ids += item.taskIds
        }
        return ids.mapNotNull { byId[it] }
    }

    /** "#rrggbb" to an ARGB int; null when it isn't a colour. */
    fun color(hex: String?): Int? {
        val h = hex?.removePrefix("#") ?: return null
        if (h.length != 6) return null
        return h.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }
    }
}
