package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * A task source's notifications: its `notify`, kept in its raw JSON and only written when off
 * (spec section 3). Which ones come is this phone's own choice ([DeviceNotify.applyTo] sets them
 * before the reminders are built); older apps still read the synced key.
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
}
