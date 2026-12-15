package to.wim.planner.wear.tiles

import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.MaterialScope
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.material3.button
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
import to.wim.planner.wear.PhoneLook
import to.wim.planner.wear.ui.tileColors
import to.wim.planner.wear.R
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

/**
 * Nu en straks (was Volgende afspraak; docs/redesign/desktop-watch-widgets.md 2.2): the block or
 * appointment going on now (or the running timer) and the next one; a routine due now shows with
 * its Gedaan button instead of the next one.
 */
class NextTile : Material3TileService(defaultColorScheme = tileColors) {
    override suspend fun MaterialScope.tileResponse(requestParams: TileRequest): Tile {
        val snap = WatchStore.current(this@NextTile)
        val ctx = PhoneLook.context(this@NextTile, snap)
        val now = System.currentTimeMillis()
        val nn = snap?.let { WatchView.nowNext(it, now) }
        val cur = nn?.now
        val next = nn?.next
        val routine = nn?.routine
        val running = snap?.running
        // The first line: what goes on now; else the next item.
        val first = when {
            cur != null && cur.item != null -> cur.title.ifBlank { ctx.getString(R.string.no_title) } to ctx.getString(R.string.now) + " · " + PhoneLook.range(cur.start, cur.end, snap)
            running != null -> running.title.ifBlank { ctx.getString(R.string.no_title) } to ctx.getString(R.string.now)
            next != null -> next.title.ifBlank { ctx.getString(R.string.no_title) } to PhoneLook.range(next.start, next.end, snap)
            else -> null
        }
        // The second: a routine due now (in the rows), else what comes next after the current item.
        val second = next?.takeIf { routine == null && first != null && (cur?.item != null || running != null) }
        val layout = primaryLayout(
            titleSlot = { text(ctx.getString(R.string.tile_now_next).layoutString) },
            mainSlot = {
                if (first == null && routine == null) {
                    text(ctx.getString(if (snap == null) R.string.open_phone else R.string.nothing_planned).layoutString, maxLines = 3)
                } else {
                    val cards = buildList {
                        if (first != null) add(
                            titleCard(
                                onClick = ctx.open("now", MainActivity.SCREEN_TODAY),
                                title = { text(first.first.layoutString, maxLines = 1) },
                                content = { text(first.second.layoutString, typography = Typography.BODY_SMALL, maxLines = 1) },
                                height = expand(),
                            ),
                        )
                        if (routine != null) add(
                            button(
                                onClick = ctx.open("routine", MainActivity.SCREEN_TODAY, MainActivity.routine(routine.key)),
                                labelContent = { text(routine.name.layoutString, maxLines = 1) },
                                secondaryLabelContent = { text(ctx.getString(if (routine.count) R.string.plus_one else R.string.done_routine).layoutString, maxLines = 1) },
                                width = expand(),
                                height = expand(),
                                colors = filledTonalButtonColors(),
                            ),
                        )
                        if (second != null) add(
                            titleCard(
                                onClick = ctx.open("next", MainActivity.SCREEN_TODAY),
                                title = { text(second.title.ifBlank { ctx.getString(R.string.no_title) }.layoutString, maxLines = 1) },
                                content = { text(PhoneLook.range(second.start, second.end, snap).layoutString, typography = Typography.BODY_SMALL, maxLines = 1) },
                                height = expand(),
                            ),
                        )
                    }
                    stack(cards.take(rows()))
                }
            },
            bottomSlot = {
                iconEdgeButton(onClick = ctx.open("today", MainActivity.SCREEN_TODAY)) {
                    icon(imageResource(androidImageResource(R.drawable.ic_notify_event)))
                }
            },
        )
        // Asked again soon after the current item ends or the next starts, so "now" stays true.
        val edge = listOfNotNull(cur?.end?.takeIf { it > now }, next?.start?.takeIf { it > now }).minOrNull()
        val refresh = edge?.let { ((it - now) / 60_000 + 1).toInt().coerceIn(1, 30) } ?: 30
        return single(layout, refresh)
    }
}
