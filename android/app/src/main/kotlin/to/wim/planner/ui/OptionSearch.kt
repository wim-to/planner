package to.wim.planner.ui

import java.text.Normalizer

/**
 * Long dropdowns get a search field above their options (Wim, 2026-12-06: "dropdowns met veel
 * opties doorzoekbaar"). The same rule and the same matching as the Windows app and the website
 * (windows/src/lib/optionSearch.js).
 */
object OptionSearch {
    /** More options than this, and the menu gets a search field. */
    const val SEARCH_ABOVE = 8

    fun searchable(count: Int): Boolean = count > SEARCH_ABOVE

    /** Lower case without accents, so "e" finds "é" and "Uber" finds "Über". */
    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()

    /** True when [label] holds every word of [query], in any order. An empty query matches all. */
    fun matches(label: String, query: String): Boolean {
        val words = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val text = fold(label)
        return words.all { it in text }
    }

    /**
     * What a menu shows for [query]: [options] (filtered when [search]), and once something is typed
     * also the matches of [more], options found only by typing (another project's; Wim, 2026-12-20).
     * Windows/web: Select's `more`.
     */
    fun <T> shown(options: List<T>, labels: List<String>, more: List<T>, moreLabels: List<String>, query: String, search: Boolean): List<T> = when {
        !search -> options
        query.isBlank() -> options
        else -> filter(options, labels, query) + filter(more, moreLabels, query)
    }

    /** The [options] whose label (same position in [labels]) matches [query], in their order. */
    fun <T> filter(options: List<T>, labels: List<String>, query: String): List<T> =
        options.filterIndexed { i, _ -> matches(labels.getOrElse(i) { "" }, query) }
}
