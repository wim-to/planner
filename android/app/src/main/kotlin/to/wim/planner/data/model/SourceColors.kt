package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Colour per task source (spec "Colour per source"): a source's own `color` (hex) wins over its
 * project's colour for the tasks it brings in. Kept in the source's raw JSON, so only written once set.
 */
object SourceColors {
    private val HEX = Regex("^#[0-9a-fA-F]{6}$")

    /** The source's own colour, or null when it follows the project. */
    fun color(src: TaskSource): String? =
        (src.raw["color"] as? JsonPrimitive)?.contentOrNull?.takeIf { HEX.matches(it) }

    /** [src] with its own colour [color], or without one (null: same as the project). */
    fun withColor(src: TaskSource, color: String?): TaskSource {
        val raw = JsonObject(if (color != null && HEX.matches(color)) src.raw + ("color" to JsonPrimitive(color)) else src.raw - "color")
        return when (src) {
            is NotionSource -> src.copy(raw = raw)
            is ClickUpSource -> src.copy(raw = raw)
            is GoogleTasksSource -> src.copy(raw = raw)
        }
    }

    /** The colour a task shows in: its source's own colour, else its project's. */
    fun taskColor(project: Project?, sourceKey: String?): String? {
        if (project == null) return null
        val src = sourceKey?.let { k -> project.sources.firstOrNull { it.key == k } }
        return src?.let(::color) ?: project.color
    }
}
