package to.wim.planner.wear.complications

import android.content.Context
import android.graphics.drawable.Icon
import android.text.format.DateFormat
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
        val ctx = PhoneLook.context(this, snap)
        val zone = ZoneId.systemDefault()
        val day = WatchView.nextDay(next.start, now, zone, PhoneLook.locale(ctx), ctx.getString(R.string.tomorrow))
        val weekday = day?.let { WatchView.weekday(next.start, zone, PhoneLook.locale(ctx)) }
        return data(request.complicationType, next.title.ifBlank { ctx.getString(R.string.no_title) }, next.key, next.place, PhoneLook.clock(next.start, snap), day, weekday)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val start = System.currentTimeMillis() + 3_600_000
        return data(type, getString(R.string.tile_next), null, null, PhoneLook.clock(start, null), null, null)
    }

    /**
     * [time]: the start in the phone's clock format. On another day than today a time alone reads as
     * today's: the long text then starts with the [day], the short one has the [weekday] over the time.
     */
    private fun data(type: ComplicationType, title: String, key: String?, place: String?, time: String, day: String?, weekday: String?): ComplicationData {
        val tap = Surfaces.open(this, key?.let { MainActivity.event(it) } ?: MainActivity.SCREEN_CALENDAR, code = 11)
        val whole = plain(listOfNotNull(day, time, title).joinToString(" "))
        return when (type) {
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(whole, whole)
                .setTitle(place?.let { plain(it) }).setMonochromaticImage(image(R.drawable.ic_notify_event)).setTapAction(tap).build()
            else -> ShortTextComplicationData.Builder(plain(time), whole)
                .setTitle(plain(weekday ?: title)).setMonochromaticImage(image(R.drawable.ic_notify_event)).setTapAction(tap).build()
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
 * Routines vandaag (Wim, 2026-12-17, as the task complication): how many are still to do; as a
 * ring, how many of today's are done. A tap opens the Routines page.
 */
class RoutinesComplication : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val snap = WatchStore.current(this) ?: return NoDataComplicationData()
        val all = snap.routines?.filter { it.due } ?: return NoDataComplicationData()
        return data(request.complicationType, all.count { !it.finished }, all.size, PhoneLook.context(this, snap))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(type, 2, 5, this)

    private fun data(type: ComplicationType, open: Int, total: Int, ctx: Context): ComplicationData {
        val tap = Surfaces.open(this, MainActivity.SCREEN_ROUTINES, code = 18)
        val text = plain(open.toString())
        val description = plain(ctx.resources.getQuantityString(R.plurals.routines_today, open, open))
        return when (type) {
            ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder((total - open).toFloat(), 0f, total.coerceAtLeast(1).toFloat(), description)
                .setText(text).setMonochromaticImage(image(R.drawable.ic_notify_routine)).setTapAction(tap).build()
            else -> ShortTextComplicationData.Builder(text, description)
                .setMonochromaticImage(image(R.drawable.ic_notify_routine)).setTapAction(tap).build()
        }
    }
}

/**
 * Today's date, built like the day and date complications Wear OS puts on every watch (Date, Day and
 * date, Day and month, Day of week, Time and date; Wim, 2026-12-07): short text with Wear OS's own
 * calendar icon (a clock for Time and date) above it, in capitals as Google writes them. The watch face
 * draws the text from its own clock, so they turn over at midnight without an update. A tap opens
 * Planner's calendar. [text] and [title] are SimpleDateFormat patterns from [WatchView].
 */
abstract class DayComplication(private val code: Int, private val icon: Int = R.drawable.ic_w_calendar) :
    SuspendingComplicationDataSourceService() {
    /** The text, and the title the face draws above it (none: null). */
    abstract fun text(): String
    open fun title(): String? = null

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = data(request.complicationType)

    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(type)

    private fun clock(pattern: String, caps: Boolean = true): ComplicationText = TimeFormatComplicationText.Builder(pattern)
        .apply { if (caps) setStyle(TimeFormatStyle.UPPER_CASE) }.build()

    private fun data(type: ComplicationType): ComplicationData {
        val tap = Surfaces.open(this, MainActivity.SCREEN_CALENDAR, code = code)
        // What a screen reader says: the whole date, whatever the slot shows.
        val description = clock(WatchView.DATE_LONG, caps = false)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(clock(text()), description)
                .apply { title()?.let { setTitle(clock(it)) } }
                .setMonochromaticImage(image(icon)).setTapAction(tap).build()
            // Only Date had a long form before (#169); it stays so faces set up with it keep working.
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(description, description)
                .setMonochromaticImage(image(icon)).setTapAction(tap).build()
            else -> NoDataComplicationData()
        }
    }
}

// Wear OS's faces draw the title above the text ("DO" over "24 MEI" is title "DO", text "24 MEI"),
// as Wear OS's own date complications show on a Pixel face (Wim's screenshots, 2026-12-07).

/** Date: the short weekday over the day of the month ("DO" / "24"). */
class DateComplication : DayComplication(code = 13) {
    override fun title() = WatchView.DATE_WEEKDAY
    override fun text() = WatchView.DATE_DAY
}

/** Day of week: the short weekday ("DO"). */
class DayOfWeekComplication : DayComplication(code = 14) {
    override fun text() = WatchView.DATE_WEEKDAY
}

/** Day and date: the short weekday over the day and short month ("DO" / "24 MEI"). */
class DayAndDateComplication : DayComplication(code = 15) {
    override fun title() = WatchView.DATE_WEEKDAY
    override fun text() = WatchView.DATE_DAY_MONTH
}

/** Day and month: the short month over the day of the month ("MEI" / "24"). */
class DayAndMonthComplication : DayComplication(code = 16) {
    override fun title() = WatchView.DATE_MONTH
    override fun text() = WatchView.DATE_DAY
}

/** Time and date: the day and short month over the time in the watch's 12 or 24 hour clock ("24 MEI" / "10:09"). */
class TimeAndDateComplication : DayComplication(code = 17, icon = R.drawable.ic_w_clock) {
    override fun title() = WatchView.DATE_DAY_MONTH
    override fun text() = WatchView.timePattern(DateFormat.is24HourFormat(this))
}
