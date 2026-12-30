package to.wim.planner.ui.calendar

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.ui.graphics.vector.ImageVector
import to.wim.planner.R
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

    /** Also in a narrow column: the fill is the same for all, so only the icon tells. A routine's own icon is drawn by [RoutineChip]. */
    fun icon(kind: ItemKind): ImageVector? = when (kind) {
        ItemKind.SLOT -> Icons.AutoMirrored.Outlined.ListAlt
        ItemKind.TASK -> Icons.Outlined.TaskAlt
        ItemKind.EVENT, ItemKind.ROUTINE -> null
    }

    /** What the icon says to a screen reader. */
    fun label(kind: ItemKind): Int? = when (kind) {
        ItemKind.SLOT -> R.string.kind_slot
        ItemKind.TASK -> R.string.kind_task
        ItemKind.EVENT, ItemKind.ROUTINE -> null
    }
}
