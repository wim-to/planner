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

/** Taken voor vandaag: how many, and the first two; a tap opens the task (ticking off asks first). */
class TasksTile : Material3TileService(defaultColorScheme = tileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val snap = WatchStore.current(this@TasksTile)
        val ctx = PhoneLook.context(this@TasksTile, snap)
        val tasks = snap?.let { WatchView.todayTasks(it, ZoneId.systemDefault(), System.currentTimeMillis()) }.orEmpty()
        val layout = primaryLayout(
            // A count only when there is something to count.
            titleSlot = { text((if (tasks.isEmpty()) ctx.getString(R.string.tile_tasks) else ctx.resources.getQuantityString(R.plurals.tasks_today, tasks.size, tasks.size)).layoutString) },
            mainSlot = {
                if (tasks.isEmpty()) {
                    text(ctx.getString(if (snap == null || !snap.signedIn) R.string.open_phone else R.string.no_tasks).layoutString, maxLines = 3)
                } else {
                    val shown = tasks.take(rows())
                    stack(
                        shown.mapIndexed { i, t ->
                            button(
                                onClick = ctx.open("task$i", MainActivity.task(t.id)),
                                labelContent = { text(t.title.ifBlank { ctx.getString(R.string.no_title) }.layoutString, maxLines = if (shown.size == 1) 2 else 1) },
                                secondaryLabelContent = t.project?.let { p -> { text(p.layoutString, maxLines = 1) } },
                                // The status circle in the project's colour, as every task row on the phone and its widgets.
                                iconContent = { mark(markOf(t.statusGroup), t.color) },
                                width = expand(),
                                height = expand(),
                                colors = filledTonalButtonColors(),
                            )
                        },
                    )
                }
            },
            bottomSlot = {
                iconEdgeButton(onClick = ctx.open("tasks", MainActivity.SCREEN_TASKS)) {
                    icon(imageResource(androidImageResource(R.drawable.ic_notify_task)))
                }
            },
        )
        return single(layout, 30)
    }
}
