package to.wim.planner.data.model

import java.text.Normalizer

/** How every search in the app reads text. */
object SearchText {
    private val MARKS = Regex("\\p{Mn}+")

    /** Lower case without accents, so "e" finds "é" and "Uber" finds "Über". */
    fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase().trim()
}
