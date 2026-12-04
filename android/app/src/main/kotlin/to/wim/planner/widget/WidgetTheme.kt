package to.wim.planner.widget

/**
 * Which colours a widget uses (plain, so it is unit tested): the phone's Material You colours on
 * Android 12 and later, else the app's palette. Light or dark always follows the phone, as the
 * owner's other widgets do, whatever the app's own theme setting says (Wim, 2026-12-04).
 */
object WidgetTheme {
    enum class Mode { LIVE_DYNAMIC, DAY_NIGHT }

    /** Material You: Android 12 (API 31) and later. */
    fun dynamic(sdk: Int): Boolean = sdk >= 31

    /**
     * The launcher's own live colours on Android 12+, so a new wallpaper or night mode shows at
     * once; before that the app's light and dark palettes, chosen by the phone's night mode.
     */
    fun mode(sdk: Int): Mode = if (dynamic(sdk)) Mode.LIVE_DYNAMIC else Mode.DAY_NIGHT
}
