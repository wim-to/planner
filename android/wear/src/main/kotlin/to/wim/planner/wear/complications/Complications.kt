package to.wim.planner.wear.complications

import android.content.Context
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountUpTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.data.TimeFormatComplicationText
import androidx.wear.watchface.complications.data.TimeFormatStyle
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import to.wim.planner.wear.MainActivity
import to.wim.planner.wear.PhoneLook
import to.wim.planner.wear.R
import to.wim.planner.wear.Surfaces
import to.wim.planner.wear.WatchStore
import to.wim.planner.wear.WatchView

private fun plain(text: String): ComplicationText = PlainComplicationText.Builder(text).build()

private fun SuspendingComplicationDataSourceService.image(res: Int) =
    MonochromaticImage.Builder(Icon.createWithResource(this, res)).build()


/** The running timer, counting up; with the task's planned time also as a ring. */
class TimerComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snap = WatchStore.current(this)
        val running = snap?.running
        return data(request.complicationType, running?.start, running?.plannedMs, running?.title, PhoneLook.context(this, snap))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        data(type, System.currentTimeMillis() - 25 * 60_000, 60 * 60_000, getString(R.string.timer), this)

    private fun data(type: ComplicationType, start: Long?, plannedMs: Long?, title: String?, ctx: Context): ComplicationData {
        val tap = Surfaces.open(this, if (start != null) MainActivity.SCREEN_TIMER else MainActivity.SCREEN_START, code = 10)
        if (start == null) {
            return ShortTextComplicationData.Builder(plain("▶"), plain(ctx.getString(R.string.timer_start)))
                .setMonochromaticImage(image(R.drawable.ic_w_play)).setTapAction(tap).build()
                .takeIf { type == ComplicationType.SHORT_TEXT } ?: NoDataComplicationData()
        }
        val elapsed = TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.STOPWATCH, CountUpTimeReference(Instant.ofEpochMilli(start)))
            .setMinimumTimeUnit(TimeUnit.MINUTES).build()
        val description = plain(title ?: ctx.getString(R.string.timer))
        return when (type) {
            ComplicationType.RANGED_VALUE -> {
                val planned = (plannedMs ?: 60 * 60_000L).toFloat()
                val value = (System.currentTimeMillis() - start).toFloat().coerceIn(0f, planned)
                RangedValueComplicationData.Builder(value, 0f, planned, description)
                    .setText(elapsed).setMonochromaticImage(image(R.drawable.ic_w_timer)).setTapAction(tap).build()
            }
            else -> ShortTextComplicationData.Builder(elapsed, description)
                .setMonochromaticImage(image(R.drawable.ic_w_timer)).setTapAction(tap).build()
        }
    }
}

/** The appointment going on now or coming next. */
class NextComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val now = System.currentTimeMillis()
        val snap = WatchStore.current(this)
        val next = snap?.let { WatchView.next(it, now) } ?: return NoDataComplicationData()
        return data(request.complicationType, next.title, next.start, next.place, PhoneLook.clock(next.start, snap))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val start = System.currentTimeMillis() + 3_600_000
        return data(type, getString(R.string.tile_next), start, null, PhoneLook.clock(start, null))
    }

    /** [time]: the start in the phone's clock format. */
    private fun data(type: ComplicationType, title: String, start: Long, place: String?, time: String): ComplicationData {
        val tap = Surfaces.open(this, MainActivity.SCREEN_CALENDAR, code = 11)
        return when (type) {
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(plain("$time $title"), plain(title))
                .setTitle(place?.let { plain(it) }).setMonochromaticImage(image(R.drawable.ic_notify_event)).setTapAction(tap).build()
            else -> ShortTextComplicationData.Builder(plain(time), plain(title))
                .setTitle(plain(title)).setMonochromaticImage(image(R.drawable.ic_notify_event)).setTapAction(tap).build()
        }
    }
}

/** How many tasks are open for today (late, due and planned today). */
class TasksComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snap = WatchStore.current(this) ?: return NoDataComplicationData()
        return data(WatchView.todayTasks(snap, ZoneId.systemDefault(), System.currentTimeMillis()).size, PhoneLook.context(this, snap))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(3, this)

    private fun data(count: Int, ctx: Context): ComplicationData =
        ShortTextComplicationData.Builder(plain(count.toString()), plain(ctx.resources.getQuantityString(R.plurals.tasks_today, count, count)))
            .setMonochromaticImage(image(R.drawable.ic_notify_task))
            .setTapAction(Surfaces.open(this, MainActivity.SCREEN_TASKS, code = 12))
            .build()
}

/**
 * Today's date, built like the day and date complications Google puts on every Wear OS watch (its
 * Calendar app's Date, Day of week and Day and date; Wim, 2026-12-07): short text only, no icon, so
 * they fit the same slots as Google's. The watch face draws the text from its own clock, so they turn
 * over at midnight without an update. A tap opens Planner's calendar. [short] and [title] are
 * SimpleDateFormat patterns from [WatchView]; [upper] writes them in capitals as Google does.
 */
abstract class DayComplication(
    private val short: String,
    private val title: String?,
    private val upper: Boolean,
    private val code: Int,
) : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = data(request.complicationType)

    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(type)

    private fun clock(pattern: String, caps: Boolean = false): ComplicationText = TimeFormatComplicationText.Builder(pattern)
        .apply { if (caps) setStyle(TimeFormatStyle.UPPER_CASE) }.build()

    private fun data(type: ComplicationType): ComplicationData {
        val tap = Surfaces.open(this, MainActivity.SCREEN_CALENDAR, code = code)
        // What a screen reader says: the whole date, whatever the slot shows.
        val description = clock(WatchView.DATE_LONG)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(clock(short, upper), description)
                .apply { title?.let { setTitle(clock(it, upper)) } }.setTapAction(tap).build()
            // Only Date had a long form before (#169); it stays so faces set up with it keep working.
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(description, description)
                .setMonochromaticImage(image(R.drawable.ic_notify_event)).setTapAction(tap).build()
            else -> NoDataComplicationData()
        }
    }
}

/** Date: the day of the month under the short month ("DEC" over "7"); long, the date written out. */
class DateComplication : DayComplication(WatchView.DATE_DAY, WatchView.DATE_MONTH, upper = true, code = 13)

/** Day of week: the short weekday ("MON"). */
class DayOfWeekComplication : DayComplication(WatchView.DATE_WEEKDAY, null, upper = true, code = 14)

/** Day and date: the short weekday and the day of the month ("Mon 7"). */
class DayAndDateComplication : DayComplication(WatchView.DATE_DAY_AND_DATE, null, upper = false, code = 15)
