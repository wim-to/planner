package to.wim.planner.watch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Event
import androidx.compose.ui.graphics.vector.ImageVector

/** The icon of a compact calendar (any key of the icon set, [IconSearch]), on the phone and on the watch. */
object CompactIcons {
    /** The icon of [key]; the calendar icon for an unknown one. */
    fun of(key: String?): ImageVector = IconSet.find(key) ?: Icons.Outlined.Event
}
