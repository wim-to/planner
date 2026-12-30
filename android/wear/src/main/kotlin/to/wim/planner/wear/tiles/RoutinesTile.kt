package to.wim.planner.wear.tiles

import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconEdgeButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.PhoneLook
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView
import to.wim.planner.wear.ui.tileColors

/**
 * Routines vandaag (Wim, 2026-12-17, as the Taken tile): how many are still to do and the first
 * ones, each with its tick circle in the routine's colour and what is left; a tap opens the routine
 * (Gedaan or +1 is there), the edge button the Routines page.
 */
class RoutinesTile : Material3TileService(defaultColorScheme = tileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val snap = WatchStore.current(this@RoutinesTile)
        val ctx = PhoneLook.context(this@RoutinesTile, snap)
        val open = snap?.let { WatchView.openRoutines(it) }.orEmpty()
        val layout = primaryLayout(
            // A count only when there is something to count.
            titleSlot = { text((if (open.isEmpty()) ctx.getString(R.string.tile_routines) else ctx.resources.getQuantityString(R.plurals.routines_today, open.size, open.size)).layoutString) },
            mainSlot = {
                if (open.isEmpty()) {
                    val note = when {
                        snap == null || !snap.signedIn -> R.string.open_phone
                        snap.routines == null -> R.string.routines_off
                        else -> R.string.routines_none_today
                    }
                    text(ctx.getString(note).layoutString, maxLines = 3)
                } else {
                    val shown = open.take(rows())
                    stack(
                        shown.mapIndexed { i, r ->
                            button(
                                onClick = ctx.open("routine$i", MainActivity.routine(r.key)),
                                labelContent = { text(r.name.ifBlank { ctx.getString(R.string.no_title) }.layoutString, maxLines = if (shown.size == 1) 2 else 1) },
                                secondaryLabelContent = (r.line ?: r.detail).takeIf { it.isNotEmpty() }?.let { line -> { text(line.layoutString, maxLines = 1) } },
                                // The tick circle in the routine's colour, half once some of today is done, as the Taken tile's status circle.
                                iconContent = { mark(routineMark(WatchView.routineTick(r)), r.color) },
                                width = expand(),
                                height = expand(),
                                colors = filledTonalButtonColors(),
                            )
                        },
                    )
                }
            },
            bottomSlot = {
                iconEdgeButton(onClick = ctx.open("routines", MainActivity.SCREEN_ROUTINES)) {
                    icon(imageResource(androidImageResource(R.drawable.ic_notify_routine)))
                }
            },
        )
        return single(layout, 30)
    }
}

/** A routine's tick circle as a tile icon: empty, partly done or done. */
internal fun routineMark(tick: WatchView.Tick): Int = when {
    tick.done -> R.drawable.ic_notify_task
    tick.progress > 0f -> R.drawable.ic_w_busy
    else -> R.drawable.ic_w_circle
}
