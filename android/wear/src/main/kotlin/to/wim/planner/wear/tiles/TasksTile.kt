package to.wim.planner.wear.tiles

import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.layout.column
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
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

/** Taken vandaag: how many, and the first two; a tap opens the task (ticking off asks first). */
class TasksTile : Material3TileService() {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val ctx = this@TasksTile
        val snap = WatchStore.current(ctx)
        val tasks = snap?.let { WatchView.todayTasks(it, ZoneId.systemDefault(), System.currentTimeMillis()) }.orEmpty()
        val layout = primaryLayout(
            titleSlot = { text(resources.getQuantityString(R.plurals.tasks_today, tasks.size, tasks.size).layoutString) },
            mainSlot = {
                if (tasks.isEmpty()) {
                    text(getString(if (snap == null) R.string.open_phone else R.string.no_tasks).layoutString, maxLines = 3)
                } else {
                    column(
                        *tasks.take(2).mapIndexed { i, t ->
                            button(
                                onClick = ctx.open("task$i", MainActivity.task(t.id)),
                                labelContent = { text(t.title.layoutString) },
                                secondaryLabelContent = t.project?.let { p -> { text(p.layoutString) } },
                                width = expand(),
                                colors = filledTonalButtonColors(),
                            )
                        }.toTypedArray(),
                        width = expand(),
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
