package to.wim.planner.data.model

/**
 * How near two colours look, for snapping a colour to one of Google Calendar's
 * (docs/redesign/visual.md, rule 1). The same as the web app's `lib/googleColors.js`.
 */
object GoogleColors {
    private val HEX = Regex("^#?([0-9a-fA-F]{6})$")

    /** "#RRGGBB" (the # optional) as r, g, b, or null. */
    fun rgb(hex: String?): IntArray? {
        val v = HEX.find(hex ?: return null)?.groupValues?.get(1) ?: return null
        return intArrayOf(v.substring(0, 2).toInt(16), v.substring(2, 4).toInt(16), v.substring(4, 6).toInt(16))
    }

    /** Weighted RGB distance ("redmean"): closer to how far apart two colours look than plain RGB. */
    fun distance(a: IntArray, b: IntArray): Double {
        val rm = (a[0] + b[0]) / 2.0
        return (2 + rm / 256) * sq(a[0] - b[0]) + 4.0 * sq(a[1] - b[1]) + (2 + (255 - rm) / 256) * sq(a[2] - b[2])
    }

    /** The index in [hexes] of the colour nearest to [hex], or -1 when [hex] is not a colour. */
    fun nearestIndex(hex: String?, hexes: List<String>): Int {
        val want = rgb(hex) ?: return -1
        var best = -1
        var bestD = Double.MAX_VALUE
        hexes.forEachIndexed { i, c ->
            val o = rgb(c) ?: return@forEachIndexed
            val d = distance(want, o)
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    /**
     * The Google colour nearest to [hex]: one of the 24 calendar colours for a [calendar], else one
     * of the 11 event colours (a project). A Google colour stays itself, in Google's spelling;
     * anything that is not a colour gives null. For the one-time move that drops "Andere kleur"
     * (web `snapToGoogleColor`).
     */
    fun snap(hex: String?, calendar: Boolean = false): String? {
        val list = if (calendar) SettingsCodec.CALENDAR_COLORS.map { it.color } else SettingsCodec.GOOGLE_COLORS.map { it.second }
        val i = nearestIndex(hex, list)
        return if (i < 0) null else list[i]
    }

    private fun sq(x: Int) = (x * x).toDouble()
}
