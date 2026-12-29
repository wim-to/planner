package to.wim.planner.ui.calendar

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.ItemKind
import to.wim.planner.data.model.Task

/**
 * The icon before an item's title, one rule in every calendar view, the widgets and the watch (Wim,
 * 2026-12-29; [ItemKind]). Windows: lib/itemKind.js.
 */
object ItemMark {
    fun of(e: CalEvent?, t: Task?, slot: Boolean): ItemKind = when {
        t != null || e == null -> ItemKind.TASK
        slot -> ItemKind.SLOT
        else -> ItemKind.EVENT
    }

    /** [narrow]: a column of Week or a chip in Maand on a phone, where the title needs the room. A routine's own icon is drawn by [RoutineChip]. */
    fun icon(kind: ItemKind, narrow: Boolean): ImageVector? = when {
        !kind.marked(narrow) -> null
        kind == ItemKind.SLOT -> Icons.AutoMirrored.Outlined.ListAlt
        kind == ItemKind.TASK -> Icons.Outlined.TaskAlt
        else -> null
    }
}
