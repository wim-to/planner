package to.wim.planner.watch

import java.text.Normalizer
import java.util.Locale

/**
 * The icon set of routines and compact calendars: names, groups and search (Windows: lib/icons.js).
 * The icons themselves: [IconSet]; the keys, groups and terms: [IconCatalog] (both generated).
 */
object IconSearch {
    private val BY_KEY: Map<String, IconCatalog.Row> by lazy { IconCatalog.ROWS.associateBy { it.key } }

    /** Every icon key, in the catalog's order. */
    val KEYS: List<String> by lazy { IconCatalog.ROWS.map { it.key } }

    /** Whether [key] is an icon of the set. */
    fun isIcon(key: String?): Boolean = key != null && key in BY_KEY

    /** The two-letter language of the terms for an app language such as "nl-BE"; English when unknown. */
    fun termLang(lang: String?): String {
        val l = lang.orEmpty().take(2).lowercase(Locale.ROOT)
        return if (l in IconCatalog.LANGS) l else "en"
    }

    private fun terms(row: IconCatalog.Row, lang: String): List<String> =
        row.terms[IconCatalog.LANGS.indexOf(termLang(lang))].split(',')

    /** The name of icon [key] in [lang] ("Pil"), for screen readers. */
    fun name(key: String?, lang: String?): String {
        val row = BY_KEY[key] ?: return ""
        return terms(row, lang.orEmpty()).first().replaceFirstChar { it.titlecase(Locale.ROOT) }
    }

    /** The keys of [group], in order. */
    fun groupIcons(group: String): List<String> = IconCatalog.ROWS.filter { it.group == group }.map { it.key }

    /** The group of [key]; the first group for an unknown key. */
    fun groupOf(key: String?): String = BY_KEY[key]?.group ?: IconCatalog.GROUPS.first()

    /** Lower case without accents: "Café" → "cafe". */
    fun fold(s: String?): String =
        Normalizer.normalize(s.orEmpty(), Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT).trim()

    /**
     * The icons matching [query] in [lang] and in English: every word of the query starts a word of
     * the icon's terms. Icons whose name starts with the query come first, then the catalog's order.
     * An empty query gives null (the picker then shows the groups).
     */
    fun search(query: String?, lang: String?): List<String>? {
        val words = fold(query).split(SPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val langs = linkedSetOf(termLang(lang), "en")
        val q = words.joinToString(" ")
        return IconCatalog.ROWS.mapNotNull { row ->
            val all = langs.flatMap { terms(row, it) }.map(::fold)
            val parts = all.flatMap { it.split(PART) }
            val hit = words.all { w -> parts.any { it.startsWith(w) } || all.any { it.startsWith(w) } }
            if (!hit) null else row.key to when {
                all.first().startsWith(q) -> 0
                all.any { it.startsWith(q) } -> 1
                else -> 2
            }
        }.sortedBy { it.second }.map { it.first }
    }

    /** The icons already in use (routines and compact calendars), once each, unknown keys left out. */
    fun used(vararg lists: List<String?>): List<String> = lists.flatMap { it }.filterNotNull().filter(::isIcon).distinct()

    private val MARKS = Regex("\\p{Mn}+")
    private val SPACE = Regex("\\s+")
    private val PART = Regex("[\\s'-]+")
}
