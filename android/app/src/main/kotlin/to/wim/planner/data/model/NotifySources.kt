package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Notifications per source (Wim, 2026-12-16): each calendar, project, task source and routine
 * category has its switch on its own page; Meldingen keeps the settings for everything and lists
 * what is switched off. A task source's `notify` is kept in its raw JSON, only written when off
 * (spec section 3). Windows: notify.js sourceNotifyOn, mutedTaskKeys, notifyExceptions.
 */
object NotifySources {
    /** Off only when the source's `notify` is false. */
    fun on(src: TaskSource): Boolean = (src.raw["notify"] as? JsonPrimitive)?.booleanOrNull != false

    /** [src] with its notifications on (no key) or off (`notify: false`). */
    fun with(src: TaskSource, on: Boolean): TaskSource {
        val raw = JsonObject(if (on) src.raw - "notify" else src.raw + ("notify" to JsonPrimitive(false)))
        return when (src) {
            is NotionSource -> src.copy(raw = raw)
            is ClickUpSource -> src.copy(raw = raw)
            is GoogleTasksSource -> src.copy(raw = raw)
        }
    }

    /** A task of project [projectId] from the source [sourceKey] notifies: its project and its source are on. */
    fun taskOn(settings: PlannerSettings, projectId: String, sourceKey: String?): Boolean {
        val p = settings.projects.firstOrNull { it.id == projectId } ?: return true
        if (!p.notify) return false
        val src = sourceKey?.let { k -> p.sources.firstOrNull { it.key == k } } ?: return true
        return on(src)
    }

    enum class Kind { CALENDAR, PROJECT, SOURCE, CATEGORY }

    /** One thing switched off: [id] is the calendar's or project's id, the source's index in its project, or the category's name. */
    data class Off(val kind: Kind, val id: String, val name: String, val projectId: String? = null, val color: String? = null, val source: TaskSource? = null)

    /**
     * What is switched off, for "Uit voor" on Meldingen: the shown [calendars], the projects, their
     * task sources and the routine [categories] (name to its project), in that order.
     */
    fun offList(settings: PlannerSettings, calendars: List<CalendarInfo>, categories: List<Pair<String, String?>>): List<Off> {
        val out = ArrayList<Off>()
        calendars.forEach { c -> if (settings.cal[c.id]?.notify == false) out += Off(Kind.CALENDAR, c.id, c.name, color = settings.cal[c.id]?.color ?: c.color) }
        settings.projects.forEach { p -> if (!p.notify) out += Off(Kind.PROJECT, p.id, p.name, p.id, p.color) }
        settings.projects.forEach { p ->
            p.sources.forEachIndexed { i, s -> if (!on(s)) out += Off(Kind.SOURCE, i.toString(), s.title, p.id, source = s) }
        }
        val muted = settings.notify.routinesMuted
        categories.forEach { (name, project) -> if (name in muted) out += Off(Kind.CATEGORY, name, name, project) }
        return out
    }
}
