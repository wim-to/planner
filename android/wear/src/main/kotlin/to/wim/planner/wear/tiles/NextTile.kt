package to.wim.planner.wear.tiles

import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconEdgeButton
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.titleCard
import androidx.wear.protolayout.layout.androidImageResource
import androidx.wear.protolayout.layout.imageResource
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.Material3TileService
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

/** Volgende afspraak: the appointment going on now or coming next, with its time and place. */
class NextTile : Material3TileService() {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val ctx = this@NextTile
        val snap = WatchStore.current(ctx)
        val now = System.currentTimeMillis()
        val next = snap?.let { WatchView.next(it, now) }
        val layout = primaryLayout(
            titleSlot = { text(getString(R.string.tile_next).layoutString) },
            mainSlot = {
                if (next == null) {
                    text(getString(if (snap == null) R.string.open_phone else R.string.nothing_planned).layoutString, maxLines = 3)
                } else {
                    val time = if (WatchView.ongoing(next, now)) getString(R.string.now_until, ctx.clock(next.end))
                    else "${ctx.clock(next.start)} – ${ctx.clock(next.end)}"
                    titleCard(
                        onClick = ctx.open("event", MainActivity.SCREEN_CALENDAR),
                        title = { text(next.title.layoutString, maxLines = 2) },
                        content = next.place?.let { place -> { text(place.layoutString, typography = Typography.BODY_SMALL) } },
                        time = { text(time.layoutString) },
                        height = expand(),
                    )
                }
            },
            bottomSlot = {
                iconEdgeButton(onClick = ctx.open("calendar", MainActivity.SCREEN_CALENDAR)) {
                    icon(imageResource(androidImageResource(R.drawable.ic_notify_event)))
                }
            },
        )
        // Asked again soon after the appointment starts or ends, so "now" stays true.
        val refresh = next?.let { (((if (WatchView.ongoing(it, now)) it.end else it.start) - now) / 60_000 + 1).toInt().coerceIn(1, 30) } ?: 30
        return single(layout, refresh)
    }
}
