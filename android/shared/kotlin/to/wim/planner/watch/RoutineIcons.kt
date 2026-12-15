package to.wim.planner.watch

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.ui.graphics.vector.ImageVector

/** The icon of a routine (any key of the icon set, [IconSearch]), on the phone and on the watch. */
object RoutineIcons {
    /** The icon of [key]; the repeat arrows for none or an unknown one. */
    fun of(key: String?): ImageVector = IconSet.find(key) ?: Icons.Outlined.Repeat
}
