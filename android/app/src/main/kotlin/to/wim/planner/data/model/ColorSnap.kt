package to.wim.planner.data.model

/**
 * Google's colours only (redesign, docs/redesign/visual.md and step3.md section 1): a colour that
 * is no Google colour is snapped to the nearest one, by the same distance as the nearest Google
 * event colour of a time slot (Windows/web: nearestEventColor).
 */
object ColorSnap {
    private fun rgb(h: String?): IntArray? {
        val m = Regex("^#?([0-9a-fA-F]{6})$").find(h ?: return null) ?: return null
        val v = m.groupValues[1]
        return intArrayOf(v.substring(0, 2).toInt(16), v.substring(2, 4).toInt(16), v.substring(4, 6).toInt(16))
    }

    private fun sq(x: Int) = (x * x).toDouble()

    /** The weighted ("redmean") distance between two colours; null when either is no "#rrggbb". */
    fun distance(a: String?, b: String?): Double? {
        val x = rgb(a) ?: return null
        val y = rgb(b) ?: return null
        val rm = (x[0] + y[0]) / 2.0
        return (2 + rm / 256) * sq(x[0] - y[0]) + 4.0 * sq(x[1] - y[1]) + (2 + (255 - rm) / 256) * sq(x[2] - y[2])
    }

    /** The colour of [candidates] nearest to [hex] (the first on a tie); null when [hex] is no colour. */
    fun nearest(hex: String?, candidates: List<String>): String? {
        rgb(hex) ?: return null
        return candidates.minByOrNull { distance(hex, it) ?: Double.MAX_VALUE }
    }

    /** The 11 Google event colours, the only colours a project has. */
    val PROJECT: List<String> get() = SettingsCodec.GOOGLE_COLORS.map { it.second }

    /** Google's 24 calendar colours, the only colours a calendar has in Planner. */
    val CALENDAR: List<String> get() = SettingsCodec.CALENDAR_COLORS.map { it.color }

    /** [hex] as a Google colour of [candidates]: itself when it is one already (any case), else the nearest. */
    fun snap(hex: String, candidates: List<String>): String =
        candidates.firstOrNull { it.equals(hex, ignoreCase = true) } ?: nearest(hex, candidates) ?: hex
}
