package to.wim.planner.widget

/**
 * Which colours a widget uses (plain, so it is unit tested): the phone's Material You colours on
 * Android 12 and later, else the app's palette; light, dark or following the phone as the app's
 * theme setting says (Wim, 2026-12-03).
 */
object WidgetTheme {
    enum class Mode { LIVE_DYNAMIC, LIGHT, DARK, DAY_NIGHT }

    /** Material You: Android 12 (API 31) and later. */
    fun dynamic(sdk: Int): Boolean = sdk >= 31

    /**
     * [theme] is the app's setting ("light", "dark", "system"). Following the phone with Material
     * You uses the launcher's own live colours, so a new wallpaper or night mode shows at once.
     */
    fun mode(theme: String, sdk: Int): Mode = when (theme) {
        "light" -> Mode.LIGHT
        "dark" -> Mode.DARK
        else -> if (dynamic(sdk)) Mode.LIVE_DYNAMIC else Mode.DAY_NIGHT
    }
}
