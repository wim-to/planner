package to.wim.planner.data.model

import java.util.Locale

/**
 * The app's language (a synced setting) as a locale. "system" follows the phone (or the language
 * Android's settings chose for this app); any other value is one of the app's translations.
 * Windows and the website resolve it the same way (`windows/src/lib/language.js`).
 */
object AppLanguage {
    /** The app's translations, Dutch (the default) first. */
    val LANGUAGES = listOf("nl", "en", "fr", "de", "es", "it")

    /** Every value the setting can have, in the order Settings offers them. */
    val CHOICES = listOf("system") + LANGUAGES

    /** Each language's name in that language: the picker shows them so, whatever the app's language. */
    val NAMES = mapOf("nl" to "Nederlands", "en" to "English", "fr" to "Français", "de" to "Deutsch", "es" to "Español", "it" to "Italiano")

    /** With a region, as on Windows and the website: dates and the date picker follow European conventions. */
    private val TAGS = mapOf("nl" to "nl-BE", "en" to "en-GB", "fr" to "fr-FR", "de" to "de-DE", "es" to "es-ES", "it" to "it-IT")

    /** A translation from any locale tag ("fr-BE", "de_CH", "it"), or null. */
    fun languageOf(tag: String?): String? = tag?.lowercase()?.substringBefore('-')?.substringBefore('_')?.takeIf { it in LANGUAGES }

    /** Any stored or synced value -> a valid setting ("system" or a translation; Dutch by default). */
    fun normalize(value: String?): String = if (value == "system") "system" else languageOf(value) ?: "nl"

    /** The language the screens use: "system" takes the phone's language when the app has it, else English. */
    fun resolve(lang: String?, system: Locale): String = when {
        lang == "system" -> languageOf(system.toLanguageTag()) ?: "en"
        lang in LANGUAGES -> lang!!
        else -> "nl"
    }

    /** The locale for a setting; [system] is the phone's own locale (used by "system"). */
    fun locale(lang: String?, system: Locale): Locale = Locale.forLanguageTag(TAGS.getValue(resolve(lang, system)))
}
