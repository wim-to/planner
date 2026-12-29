package to.wim.planner.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Which of the two shows that a refresh runs, never both (Wim, 2026-12-29): the list's own indicator after
 * a pull, the button in the top bar for all others (a tap on it, the load when the app opens).
 */
class OneRefresh {
    private var pulled by mutableStateOf(false)

    fun pull() {
        pulled = true
    }

    /** The button was tapped, or the refresh is over. */
    fun reset() {
        pulled = false
    }

    fun inList(running: Boolean): Boolean = running && pulled

    fun inBar(running: Boolean): Boolean = running && !pulled
}
