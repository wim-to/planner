package to.wim.planner.ui.calendar

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/** Where Maand is scrolled to ([list]) and which month that is for the rest of the app ([follow]). */
class MonthScroll(val list: LazyListState, val follow: MonthFollow) {
    /** How high a week is and where the weeks begin on screen (px), for the week that opens out of its row ([Stages]). */
    var weekPx = 0
    var headPx = 0

    /** The top of week [index] in the month (px); it may lie above or under it. */
    fun rowTop(index: Int): Float = (headPx + (index - list.firstVisibleItemIndex) * weekPx - list.firstVisibleItemScrollOffset).toFloat()
}

/** This run of the app: a place saved by an earlier run is not gone back to. */
private val RUN = UUID.randomUUID().toString()

/** Kept outside [MonthView], so another view in between and turning the phone keep its place. */
@Composable
fun rememberMonthScroll(todayRequest: Int): MonthScroll {
    val list = rememberLazyListState()
    val follow = rememberSaveable(saver = MonthFollow.saver(RUN)) { MonthFollow(todayRequest) }
    return remember(list, follow) { MonthScroll(list, follow) }
}

/**
 * Keeps the month the view model shows and the scrolled weeks together, either way: another month from
 * outside scrolls there, and scrolling into another month tells the view model. Its answer comes a
 * moment later, when a fling may be a month further already; that must not pull the weeks back
 * ([SwipeEchoes]). Plain, so it is unit tested.
 */
class MonthFollow(
    private var todaySeen: Int,
    private var month: YearMonth? = null,
    /** The week a jump put at the top: until the finger moves it, that is the month that was asked for. */
    private var jumpedTo: Int = -1,
) {
    private val echoes = SwipeEchoes()

    /** Whether the weeks must go to [anchor]: Vandaag was tapped ([toToday] counts the taps), or it is in another month than the one shown. */
    fun jumps(anchor: LocalDate, toToday: Int): Boolean {
        val own = echoes.own(anchor)
        val asked = toToday != todaySeen
        todaySeen = toToday
        return asked || (!own && YearMonth.from(anchor) != month)
    }

    /** The weeks went to [anchor], with week [top] at the top. */
    fun jumped(anchor: LocalDate, top: Int) {
        month = YearMonth.from(anchor)
        jumpedTo = top
    }

    /**
     * Week [index] is at the top, [offset] pixels scrolled away, and [middle] is the month in the middle:
     * the day to tell the view model (today in its own month, else the 1st), or null when the month stays.
     */
    fun scrolled(index: Int, offset: Int, middle: YearMonth, today: LocalDate): LocalDate? {
        if (index == jumpedTo && offset == 0) return null
        jumpedTo = -1
        if (middle == month) return null
        month = middle
        return (if (middle == YearMonth.from(today)) today else middle.atDay(1)).also(echoes::told)
    }

    companion object {
        /**
         * Turning the phone keeps the place. When Android ended the app in the background, the next [run]
         * starts without a month, so Maand opens on today's week again, as on any fresh start.
         */
        fun saver(run: String) = listSaver<MonthFollow, String>(
            save = { listOf(run, it.todaySeen.toString(), it.month?.toString().orEmpty(), it.jumpedTo.toString()) },
            restore = { (savedBy, seen, month, top) ->
                if (savedBy != run) MonthFollow(0) else MonthFollow(seen.toInt(), month.takeIf(String::isNotEmpty)?.let(YearMonth::parse), top.toInt())
            },
        )
    }
}
