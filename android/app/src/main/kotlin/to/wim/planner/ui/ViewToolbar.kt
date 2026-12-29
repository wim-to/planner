package to.wim.planner.ui

import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import to.wim.planner.ui.components.IconTooltip

/**
 * Where the calendar's floating toolbar and "+" stand on a phone (Wim, 2026-12-28): next to each other,
 * together in the middle of the screen, as Material's floating toolbar with a FAB. In dp, plain, so it
 * is unit tested.
 */
object ToolbarPlacement {
    /** The toolbar's height, a button in it, and the space between it and "+". */
    const val HEIGHT = 64
    const val BUTTON = 48
    const val GAP = 8

    /** The least room beside the group on a narrow screen. */
    private const val EDGE = 4

    /** Room under a list or the hours that lets their end scroll clear of the toolbar: its height and a margin on either side. */
    const val ROOM = HEIGHT + 2 * FabPlacement.MARGIN

    /** The space between and around [count] buttons on a screen [width] wide: 4 and 8, less where that doesn't fit. */
    fun spacing(width: Float, count: Int): Pair<Int, Int> =
        if (group(count, 4, 8) + 2 * EDGE <= width) 4 to 8 else 0 to 4

    private fun group(count: Int, between: Int, around: Int) = toolbar(count, between, around) + GAP + FabPlacement.FAB

    private fun toolbar(count: Int, between: Int, around: Int) = count * BUTTON + (count - 1) * between + 2 * around

    /** How far the toolbar starts from the left edge, and "+" ends from the right one: the same. */
    fun edge(width: Float, count: Int): Float {
        val (between, around) = spacing(width, count)
        return ((width - group(count, between, around)) / 2).coerceAtLeast(0f)
    }

    /** Google's least space between two things to touch, and the smallest thing to aim at. */
    private const val APART = 8
    private const val TARGET = 48

    /**
     * Whether a finger at [x], [y] on a calendar [width] by [height] is meant for the toolbar or "+" and not
     * for the hour behind them (Wim, 2026-12-29): the space between the two, [APART] around them and all
     * below them down to the sheet. A strip beside them too narrow to aim at counts with them.
     */
    fun shields(x: Float, y: Float, width: Float, height: Float, count: Int): Boolean {
        val side = edge(width, count)
        val free = if (side - APART >= TARGET) side - APART else 0f
        return y >= height - FabPlacement.MARGIN - HEIGHT - APART && x >= free && x <= width - free
    }

    /** How far the bottom of "+" stands above the toolbar's, so they share one middle line. */
    const val FAB_LIFT = (HEIGHT - FabPlacement.FAB) / 2

    /** A snackbar keeps this far above the bottom while the toolbar shows. */
    const val SNACKBAR = FabPlacement.MARGIN + HEIGHT + FabPlacement.BAR_MARGIN
}

/**
 * Whether the toolbar and "+" are out of the way: they leave while the calendar scrolls down and come
 * back on scrolling up a little (Wim, 2026-12-28). [hideAfter] and [showAfter] are the way a finger goes
 * before they do, in pixels. Plain, so it is unit tested.
 */
@Stable
class ScrollAway(private val hideAfter: Float, private val showAfter: Float) {
    var away by mutableStateOf(false)
        private set
    private var travel = 0f

    /** The content moved by [moved] (negative: down the page), and the finger went [spare] further with nothing left to scroll. */
    fun scrolled(moved: Float, spare: Float = 0f) {
        // Only a scroll that really moved something hides them; pulling down at the top always brings them back.
        val y = moved + spare.coerceAtLeast(0f)
        if (y == 0f) return
        travel = if (travel != 0f && (travel < 0f) != (y < 0f)) y else travel + y
        if (travel <= -hideAfter) away = true else if (travel >= showAfter) away = false
    }

    fun show() {
        away = false
        travel = 0f
    }

    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            scrolled(consumed.y, available.y)
            return Offset.Zero
        }
    }
}

/** Whether a screen reader explores by touch: then nothing may leave the screen on scrolling. */
@Composable
internal fun rememberTouchExploration(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var on by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** One choice of a [ViewToolbar]. */
internal class ToolbarChoice(val label: String, val icon: ImageVector, val selected: Boolean, val onChoose: () -> Unit)

/** The calendar's views as a Material 3 floating toolbar: icons only, the chosen one filled. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ViewToolbar(choices: List<ToolbarChoice>, groupLabel: String, width: Float, modifier: Modifier = Modifier) {
    val (between, around) = ToolbarPlacement.spacing(width, choices.size)
    val scheme = MaterialTheme.colorScheme
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        // In the dark the hours under it are nearly as light as the standard toolbar: one step lighter gives it an edge.
        colors = if (scheme.surface.luminance() < 0.5f) FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = scheme.surfaceContainerHighest)
        else FloatingToolbarDefaults.standardFloatingToolbarColors(),
        contentPadding = PaddingValues(horizontal = around.dp, vertical = 8.dp),
        expandedShadowElevation = 6.dp,
    ) {
        Row(Modifier.selectableGroup().semantics { contentDescription = groupLabel }, horizontalArrangement = Arrangement.spacedBy(between.dp), verticalAlignment = Alignment.CenterVertically) {
            choices.forEach { c ->
                IconTooltip(c.label) {
                    // The chosen one round, not Material's rounded square (Wim, 2026-12-29); for a screen reader one of a group.
                    IconToggleButton(
                        checked = c.selected, onCheckedChange = { c.onChoose() }, shapes = IconButtonDefaults.toggleableShapes(checkedShape = CircleShape),
                        modifier = Modifier.size(ToolbarPlacement.BUTTON.dp).semantics { role = Role.RadioButton; selected = c.selected },
                        colors = IconButtonDefaults.iconToggleButtonColors(contentColor = scheme.onSurfaceVariant, checkedContainerColor = scheme.primary, checkedContentColor = scheme.onPrimary),
                    ) { Icon(c.icon, c.label) }
                }
            }
        }
    }
}
