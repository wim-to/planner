package to.wim.planner.wear.tiles

import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.material3.CardDefaults.filledTonalCardColors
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
import java.time.ZoneId
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.PhoneLook
import to.wim.planner.wear.ui.tileColors
import to.wim.planner.watch.DayPart
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

/** Volgende afspraak: the appointment going on now or coming next, with its time and place. */
class NextTile : Material3TileService(defaultColorScheme = tileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val snap = WatchStore.current(this@NextTile)
        val ctx = PhoneLook.context(this@NextTile, snap)
        val now = System.currentTimeMillis()
        val next = snap?.let { WatchView.next(it, now) }
        val layout = primaryLayout(
            titleSlot = { text(ctx.getString(R.string.next).layoutString) },
            mainSlot = {
                if (next == null) {
                    text(ctx.getString(if (snap == null || !snap.signedIn) R.string.open_phone else R.string.nothing_planned).layoutString, maxLines = 3)
                } else {
                    // As the phone's widgets: the time as a range, "Nu" while it is going on.
                    // One of a day or longer: only when it starts.
                    val range = if (DayPart.long(next.start, next.end)) ctx.getString(R.string.time_from, PhoneLook.clock(next.start, snap)) else PhoneLook.range(next.start, next.end, snap)
                    // On another day that day first: "Morgen · 08:30–09:00".
                    val day = if (WatchView.ongoing(next, now)) ctx.getString(R.string.now) else WatchView.nextDay(next.start, now, ZoneId.systemDefault(), PhoneLook.locale(ctx), ctx.getString(R.string.tomorrow))
                    val time = listOfNotNull(day, range).joinToString(" · ")
                    val where = next.place ?: if (next.call) ctx.getString(R.string.video_call) else null
                    titleCard(
                        // The appointment itself, or Kalender when the watch no longer has it.
                        onClick = ctx.open("event", MainActivity.event(next.key)),
                        title = { text(next.title.ifBlank { ctx.getString(R.string.no_title) }.layoutString, maxLines = 2) },
                        content = { text(listOfNotNull(time, where).joinToString("\n").layoutString, typography = Typography.BODY_SMALL, maxLines = 2) },
                        height = expand(),
                        colors = filledTonalCardColors(),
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
