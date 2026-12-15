package to.wim.planner.wear.tiles

import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconEdgeButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import java.time.ZoneId
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.PhoneLook
import to.wim.planner.wear.ui.tileColors
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

/**
 * Te doen vandaag (was Taken vandaag; docs/redesign/desktop-watch-widgets.md 2.2): how many tasks
 * and routine moments are still open today, and the first ones; a tap opens the task (ticking off
 * asks first) or Vandaag for a routine.
 */
class TasksTile : Material3TileService(defaultColorScheme = tileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val snap = WatchStore.current(this@TasksTile)
        val ctx = PhoneLook.context(this@TasksTile, snap)
        val todo = snap?.let { WatchView.todoToday(it, ZoneId.systemDefault(), System.currentTimeMillis()) }.orEmpty()
        val layout = primaryLayout(
            titleSlot = { text(ctx.resources.getQuantityString(R.plurals.todo_today, todo.size, todo.size).layoutString) },
            mainSlot = {
                if (todo.isEmpty()) {
                    text(ctx.getString(if (snap == null) R.string.open_phone else R.string.routines_none_today).layoutString, maxLines = 3)
                } else {
                    val shown = todo.take(rows())
                    stack(
                        shown.mapIndexed { i, d ->
                            val t = d.task
                            val r = d.routine
                            button(
                                onClick = if (t != null) ctx.open("task$i", MainActivity.task(t.id)) else ctx.open("routine$i", MainActivity.SCREEN_TODAY),
                                labelContent = { text((t?.title ?: r?.name).orEmpty().ifBlank { ctx.getString(R.string.no_title) }.layoutString, maxLines = if (shown.size == 1) 2 else 1) },
                                secondaryLabelContent = (t?.project ?: listOfNotNull(d.at?.let { PhoneLook.clock(it, snap) }, r?.detail?.takeIf { it.isNotEmpty() }).joinToString(" · ").ifEmpty { null })
                                    ?.let { p -> { text(p.layoutString, maxLines = 1) } },
                                // A task's status circle in its project's colour, as every task row on the phone; a routine's dot in its project's.
                                iconContent = { if (t != null) mark(markOf(t.statusGroup), t.color) else mark(R.drawable.ic_w_circle, r?.color) },
                                width = expand(),
                                height = expand(),
                                colors = filledTonalButtonColors(),
                            )
                        },
                    )
                }
            },
            bottomSlot = {
                iconEdgeButton(onClick = ctx.open("today", MainActivity.SCREEN_TODAY)) {
                    icon(imageResource(androidImageResource(R.drawable.ic_notify_task)))
                }
            },
        )
        return single(layout, 30)
    }
}
