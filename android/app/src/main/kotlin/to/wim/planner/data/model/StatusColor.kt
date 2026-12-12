package to.wim.planner.data.model

/**
 * The colour of a task's status, for the coloured icon on its status button (docs/design.md, "Item
 * forms"). Notion names its option colours; ClickUp gives a hex colour. Notion's own text colours, so
 * a status looks as it does in Notion. The same as windows/src/lib/statusColor.js.
 */
object StatusColor {
    private val NOTION = mapOf(
        "default" to 0xFF787774,
        "gray" to 0xFF787774,
        "brown" to 0xFF9F6B53,
        "orange" to 0xFFD9730D,
        "yellow" to 0xFFCB912F,
        "green" to 0xFF448361,
        "blue" to 0xFF337EA9,
        "purple" to 0xFF9065B0,
        "pink" to 0xFFC14C8A,
        "red" to 0xFFD44C47,
    )
    private val HEX = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{3})$")

    /** An ARGB colour for a Notion colour name or a ClickUp hex colour; null when there is none. */
    fun of(color: String?): Long? {
        if (color.isNullOrBlank()) return null
        if (HEX.matches(color)) {
            val hex = color.substring(1).let { h -> if (h.length == 3) h.map { "$it$it" }.joinToString("") else h }
            return 0xFF000000 or hex.toLong(16)
        }
        return NOTION[color.removeSuffix("_background")]
    }
}
