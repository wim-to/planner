package to.wim.planner.wear.tiles

import android.content.ComponentName
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.layout.column
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.modifiers.clickable
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.tile
import kotlin.time.Duration.Companion.minutes
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.types.LayoutColor
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchView
import to.wim.planner.wear.ui.lightened

/** A tap that opens the watch app on [screen], doing [action] there first (MainActivity.EXTRA_*). */
internal fun Context.open(id: String, screen: String, action: String? = null): Clickable {
    val extras = buildMap {
        put(MainActivity.EXTRA_SCREEN, ActionBuilders.stringExtra(screen))
        action?.let { put(MainActivity.EXTRA_ACTION, ActionBuilders.stringExtra(it)) }
    }
    return clickable(ActionBuilders.launchAction(ComponentName(this, MainActivity::class.java), extras), id)
}

/** One layout, asked again every [refreshMinutes] (tiles also redraw on every phone snapshot). */
internal fun single(layout: LayoutElement, refreshMinutes: Int = 15): Tile =
    tile(Timeline.fromLayoutElement(layout), freshness = refreshMinutes.minutes)

/**
 * A tile button's icon in a colour of its own: a task's status circle or an entry's dot in its
 * project's colour, as the phone's widgets mark them ([hex] null: the phone's fallback blue).
 */
internal fun MaterialScope.mark(res: Int, hex: String?): LayoutElement =
    icon(imageResource(androidImageResource(res)), tintColor = LayoutColor(lightened(Color(WatchView.color(hex))).toArgb()))

/** A task's status circle (open, busy, done), the icon the phone's lists use for it. */
internal fun markOf(statusGroup: String?): Int = when (WatchView.mark(statusGroup)) {
    WatchView.Mark.OPEN -> R.drawable.ic_w_circle
    WatchView.Mark.BUSY -> R.drawable.ic_w_busy
    WatchView.Mark.DONE -> R.drawable.ic_notify_task
}


/** How many buttons fit between the title and the edge button: one on small round screens, two from 225dp. */
internal fun MaterialScope.rows(): Int =
    if (deviceConfiguration.screenWidthDp < 225) 1 else 2

/**
 * [buttons] stacked in the main slot, sharing its height with a small gap, so they never overlap
 * or run off the bottom however tall the screen is.
 */
internal fun stack(buttons: List<LayoutElement>): LayoutElement {
    val parts = buttons.flatMapIndexed { i, b ->
        if (i == 0) listOf(b) else listOf(Spacer.Builder().setHeight(dp(4f)).build(), b)
    }
    return column(
        *parts.toTypedArray(),
        width = expand(),
        height = expand(),
    )
}
