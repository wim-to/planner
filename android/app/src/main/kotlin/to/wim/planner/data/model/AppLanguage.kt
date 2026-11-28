package to.wim.planner.data.model

import java.util.Locale

/** The app's language (a synced setting, "nl" or "en") as a locale, not the phone's. */
object AppLanguage {
    /**
     * With a region, as on Windows and the website (nl-BE, en-GB): dates and the date picker then
     * follow European conventions instead of a bare language's defaults.
     */
    fun locale(lang: String?): Locale = Locale.forLanguageTag(if (lang == "en") "en-GB" else "nl-BE")
}
