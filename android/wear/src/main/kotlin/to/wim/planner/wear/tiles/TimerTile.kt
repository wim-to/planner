package to.wim.planner.wear.tiles

import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.button
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textEdgeButton
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.types.layoutString
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.layout.column
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.PhoneLook
import to.wim.planner.wear.ui.tileColors
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.watch.WatchStart

/** Timer tile: the running timer with Stoppen, or the first things to start a timer on. */
class TimerTile : Material3TileService(defaultColorScheme = tileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val snap = WatchStore.current(this@TimerTile)
        val ctx = PhoneLook.context(this@TimerTile, snap)
        val running = snap?.running
        val layout = if (running != null) {
            primaryLayout(
                titleSlot = { text((running.project ?: ctx.getString(R.string.timer)).layoutString) },
                mainSlot = {
                    column(
                        text(running.title.layoutString, typography = Typography.TITLE_MEDIUM, maxLines = 2),
                        // As a running entry on the phone's Tijd: "10:00–nu".
                        text((PhoneLook.clock(running.start, snap) + "–" + ctx.getString(R.string.time_now)).layoutString, typography = Typography.BODY_MEDIUM, color = colorScheme.onSurfaceVariant),
                    )
                },
                bottomSlot = {
                    textEdgeButton(
                        onClick = ctx.open("stop", MainActivity.SCREEN_TIMER, if (running.stopOnPhone) null else MainActivity.ACTION_STOP),
                    ) { text(ctx.getString(R.string.timer_stop).layoutString) }
                },
            )
        } else {
            val starts = snap?.starts.orEmpty().take(rows())
            primaryLayout(
                titleSlot = { text(ctx.getString(R.string.timer_start).layoutString) },
                mainSlot = {
                    if (starts.isEmpty()) {
                        text(ctx.getString(if (snap == null) R.string.open_phone else R.string.nothing_to_start).layoutString, maxLines = 3)
                    } else {
                        val one = starts.size == 1
                        val tasks = snap?.tasks.orEmpty().associateBy { it.id }
                        stack(
                            starts.mapIndexed { i, s ->
                                button(
                                    onClick = ctx.open("start$i", MainActivity.SCREEN_TIMER, MainActivity.start(s.kind, s.id)),
                                    labelContent = { text(s.title.layoutString, maxLines = if (one) 2 else 1) },
                                    secondaryLabelContent = s.project?.let { p -> { text(p.layoutString, maxLines = 1) } },
                                    // A task's status circle, an entry's project dot, as the phone marks them.
                                    iconContent = {
                                        if (s.kind == WatchStart.TASK) mark(markOf(tasks[s.id]?.statusGroup), s.color) else mark(R.drawable.ic_w_dot, s.color)
                                    },
                                    width = expand(),
                                    height = expand(),
                                    colors = filledTonalButtonColors(),
                                )
                            },
                        )
                    }
                },
                bottomSlot = {
                    textEdgeButton(onClick = ctx.open("all", MainActivity.SCREEN_START)) { text(ctx.getString(R.string.more).layoutString) }
                },
            )
        }
        return single(layout, if (running != null) 5 else 30)
    }
}
