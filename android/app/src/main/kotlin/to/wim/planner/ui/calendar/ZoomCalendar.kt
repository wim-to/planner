package to.wim.planner.ui.calendar

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import to.wim.planner.R
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.CalMoment
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.EventMove
import to.wim.planner.data.model.Overlap
import to.wim.planner.data.model.Planning
import to.wim.planner.data.model.RoutineEvents
import to.wim.planner.data.model.Routines
import to.wim.planner.data.model.StatusEvents
import to.wim.planner.data.model.Task
import to.wim.planner.data.model.TimeEntry
import to.wim.planner.ui.Buzz
import to.wim.planner.ui.Format
import to.wim.planner.ui.components.hexColor
import to.wim.planner.ui.drag.DragController
import to.wim.planner.ui.drag.DragItem
import to.wim.planner.ui.drag.DropHit
import to.wim.planner.ui.drag.EdgeScroll
import to.wim.planner.ui.rememberBuzz
import to.wim.planner.viewmodel.CalView
import to.wim.planner.viewmodel.CalendarRange
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** a to b by equal factors, so a pinch of the same size always feels the same. */
private fun geo(a: Float, b: Float, t: Float) = a * exp(ln(b / a) * t)

/**
 * The levels of the zoomable calendar: 0 = weeks under each other, 1 = one week, 2 = three days,
 * 3 = one day, with everything in between while the fingers move.
 */
internal object ZoomLevels {
    const val WEEKS_HOUR = 9.5f
    val HOURS = floatArrayOf(WEEKS_HOUR, 46f, 54f, 64f)
    val COLS = floatArrayOf(7f, 7f, 3f, 1f)

    fun level(v: CalView): Float = when (v) { CalView.DAY -> 3f; CalView.THREE_DAYS -> 2f; else -> 1f }
    fun view(z: Float): CalView = if (z < 1.5f) CalView.WEEK else if (z < 2.5f) CalView.THREE_DAYS else CalView.DAY

    fun cols(z: Float): Float = if (z <= 1f) 7f else if (z <= 2f) geo(7f, 3f, z - 1f) else geo(3f, 1f, (z - 2f).coerceAtMost(1f))

    fun hour(z: Float, tall: Float): Float {
        val i = floor(z).toInt().coerceIn(0, 2)
        val a = HOURS[i] * if (i == 0) 1f else tall
        return geo(a, HOURS[i + 1] * tall, z - i)
    }

    /** How far the fingers spread (as a logarithm) from the widest level to each level. */
    private fun marks(tall: Float): FloatArray {
        val a = ln(HOURS[1] * tall / WEEKS_HOUR)
        val b = a + ln(7f / 3f)
        return floatArrayOf(0f, a, b, b + ln(3f))
    }

    fun spread(z: Float, tall: Float): Float {
        val m = marks(tall)
        val i = floor(z).toInt().coerceIn(0, 2)
        return mix(m[i], m[i + 1], z - i)
    }

    fun atSpread(p: Float, tall: Float): Float {
        val m = marks(tall)
        if (p <= 0f) return 0f
        for (i in 0..2) if (p <= m[i + 1]) return i + (p - m[i]) / (m[i + 1] - m[i])
        return 3f
    }

    /** Where a pinch let go at [z] comes to rest: a whole level, or anywhere between one week and several. */
    fun rest(z: Float, zoomingIn: Boolean): Float {
        if (z <= 1f) return if (z > 0.85f) 1f else if (z < 0.12f) 0f else z
        val i = floor(z)
        val f = z - i
        return (if (zoomingIn) (if (f > 0.25f) i + 1 else i) else (if (f < 0.75f) i else i + 1)).coerceAtMost(3f)
    }
}

/** The sizes at one zoom level, in pixels. */
private class Geo(val z: Float, tall: Float, val size: IntSize, val density: Density, val lines: Float) {
    private val d = density.density
    private val font = density.fontScale.coerceIn(1f, 1.3f)
    /** 0 in the weeks, 1 from one week on. */
    val near = z.coerceIn(0f, 1f)
    val gutter = mix(24f, 44f, near) * d
    val cols = ZoomLevels.cols(z)
    val colW = (size.width - gutter) / cols
    val hourH = ZoomLevels.hour(z, tall) * d
    /** The weeks leave out the night. */
    val h0 = 6f * (1f - near)
    val h1 = 24f - (1f - near)
    val dateH = mix(18f, 30f, near) * d * font
    val lineH = mix(12f, 21f, near) * d * font
    val hdr = dateH + lines * lineH + 2f * d
    val hoursH = (h1 - h0) * hourH
    val rowH = hdr + hoursH
    val minBlock = mix(10f, 18f, near) * d * font
    val lane = if (near < 0.7f) 0f else 6f * d
    /** The text size in sp. */
    val text = if (z <= 1f) mix(8.5f, 10.5f, near) else mix(10.5f, 12f, (z - 1f).coerceAtMost(1f))
    fun yOfHour(h: Float) = hdr + (h - h0) * hourH
    /** How far down the hours can scroll where one row fills the screen. */
    fun maxY() = max(0f, rowH + 88f * d - size.height)
}

/** One block as drawn. */
private class Drawn(
    val block: Block, val column: Int, val columns: Int, val from: Float, val to: Float,
    val title: String, val color: Color, val fill: Color, val text: Color,
)

private class Lane(val entry: TimeEntry, val from: Float, val to: Float, val color: Color)
private class DayDrawn(val blocks: List<Drawn>, val lanes: List<Lane>)

/** A bar in the row under the dates, over one or more days of one week. */
private class Bar(
    val key: String, val event: CalEvent?, val task: Task?, val moment: CalMoment?, val first: Long, val last: Long, val line: Int,
    val title: String, val color: Color, val fill: Color?, val text: Color,
)

private class Palette(val scheme: ColorScheme) {
    val surface = scheme.surface
    val dark = surface.luminance() < 0.5f
    fun past(c: Color, past: Boolean) = if (past) lerp(c, surface, 0.75f) else c
    fun fill(c: Color, amount: Float = 1f) = lerp(surface, c, (if (dark) 0.38f else 0.20f) * amount)
    fun text(past: Boolean) = if (past) lerp(scheme.onSurface, surface, 0.3f) else scheme.onSurface
}

/** What is on each day, worked out once per change of the data. */
private class ZoomDays(val model: CalendarModel, val palette: Palette, val noTitle: String, val places: Map<String, String>) {
    private val days = ConcurrentHashMap<Long, DayDrawn>()
    private val weeks = ConcurrentHashMap<Long, List<Bar>>()

    private fun title(e: CalEvent) =
        if (e.eventType == StatusEvents.WORK_LOCATION) StatusEvents.placeName(e.place, e.placeLabel, e.title, places) else e.title.ifBlank { noTitle }

    private fun routineColor(m: CalMoment) =
        RoutineEvents.place(m.routine, model.settings.routines?.cats.orEmpty(), model.settings.projects).color?.let { hexColor(it) } ?: palette.scheme.outline

    fun day(epoch: Long): DayDrawn = days.getOrPut(epoch) {
        val day = LocalDate.ofEpochDay(epoch)
        val zone = model.zone
        val from = Dates.startOfDay(day, zone)
        val to = Dates.startOfDay(day.plusDays(1), zone)
        val list = blocks(day, model)
        val place = Overlap.place(list.map { Overlap.Item(it.key, it.start, it.end) })
        fun hour(ms: Long) = Dates.minuteOn(day, ms, zone) / 60f
        val drawn = list.map { b ->
            val e = b.event
            val t = b.task
            val m = b.moment
            val past = when {
                t != null -> model.taskPast(t, day)
                e != null -> model.eventPast(e)
                else -> m != null && Routines.calendarPast(m.state)
            }
            val color = palette.past(
                when {
                    e != null -> model.eventColor(e)
                    t != null -> model.taskColor(t)
                    else -> routineColor(m!!)
                },
                past,
            )
            val inside = e?.let(model::shownTasks).orEmpty()
            Drawn(
                b, place[b.key]?.column ?: 0, place[b.key]?.columns ?: 1, hour(b.start), hour(b.end),
                (e?.let(::title) ?: t?.title ?: m!!.routine.name) + inside.joinToString("") { "\n· " + it.title },
                color,
                if (e != null) palette.fill(color, if (model.isSlot(e)) 0.6f else 1f) else palette.scheme.surfaceContainerLowest,
                palette.text(past),
            )
        }
        val lanes = (model.data.entries + model.state.toggl).mapNotNull { e ->
            val end = e.end ?: model.now
            if (e.start >= to || end <= from) null
            else Lane(e, hour(max(e.start, from)), hour(min(end, to)), hexColor(model.settings.project(e.projectId)?.color).let { if (e.running) it else lerp(it, palette.surface, 0.6f) })
        }
        DayDrawn(drawn, lanes)
    }

    fun week(start: Long): List<Bar> = weeks.getOrPut(start) {
        class Item(val key: String, val event: CalEvent?, val task: Task?, val moment: CalMoment?, val label: Boolean, val first: Long) { var last = first }
        val items = LinkedHashMap<String, Item>()
        fun add(key: String, day: Long, make: () -> Item) {
            val it = items[key]
            if (it != null && it.last == day - 1) it.last = day else if (it == null || it.last < day - 1) items[if (it == null) key else "$key@$day"] = make()
        }
        for (d in start until start + 7) {
            val day = LocalDate.ofEpochDay(d)
            lineEvents(day, model).forEach { (e, _) -> add("label:" + e.key, d) { Item(e.key, e, null, null, true, d) } }
            allDayItems(day, model).forEach { a -> add(a.key, d) { Item(a.key, a.event, a.task, null, false, d) } }
            if (model.eventsLoaded(day)) model.routineMoments(day).filter { it.time == null }.forEach { m -> add(m.id, d) { Item(m.id, null, null, m, false, d) } }
        }
        val ends = ArrayList<Long>()
        items.values.sortedWith(compareBy({ it.first }, { it.first - it.last })).map { i ->
            var line = ends.indexOfFirst { it < i.first }
            if (line < 0) { line = ends.size; ends += i.last } else ends[line] = i.last
            val lastDay = LocalDate.ofEpochDay(i.last)
            val past = when {
                i.event != null -> model.eventPast(i.event)
                i.task != null -> model.taskPast(i.task, lastDay)
                else -> i.moment != null && Routines.calendarPast(i.moment.state)
            }
            val color = palette.past(i.event?.let(model::eventColor) ?: i.task?.let(model::taskColor) ?: routineColor(i.moment!!), past)
            Bar(
                i.key, i.event, i.task, i.moment, i.first, i.last, line,
                i.event?.let(::title) ?: i.task?.title ?: i.moment!!.routine.name,
                color,
                if (i.label) null else if (i.event != null) palette.fill(color) else palette.scheme.surfaceContainerLowest,
                if (i.label) palette.scheme.onSurfaceVariant else palette.text(past),
            )
        }
    }
}

/**
 * Laid-out titles. While zooming a title keeps its last layout and is only laid out again for a new
 * width a few per frame, so no frame has to lay out a whole week of text.
 */
private class Titles(val measurer: TextMeasurer, val base: TextStyle, val density: Density) {
    private class Kept(val text: String, val width: Int, val size: Int, val lines: Int, val layout: TextLayoutResult)

    private val kept = object : LinkedHashMap<String, Kept>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>?) = size > 900
    }
    var budget = 0
    var short = false

    fun get(key: String, text: String, width: Float, height: Float, sp: Float, bold: Boolean): Pair<TextLayoutResult, Float>? {
        val size = if (sp < 10f) 9 else 12
        val scale = sp / size
        val line = with(density) { (size * 1.2f).sp.toPx() } * scale
        val lines = (height / line).toInt().coerceIn(1, 8)
        val step = 10f * density.density
        val w = if (lines == 1) 0 else (floor(width / scale / step) * step).toInt().coerceAtLeast(step.toInt())
        val old = kept[key]?.takeIf { it.text == text }
        if (old != null && old.width == w && old.size == size && old.lines == lines) return old.layout to scale
        if (budget <= 0) {
            short = true
            return old?.let { it.layout to sp / it.size }
        }
        budget--
        val layout = measurer.measure(
            text,
            base.copy(fontSize = size.sp, lineHeight = 1.2.em, letterSpacing = 0.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium),
            overflow = if (lines == 1) TextOverflow.Clip else TextOverflow.Ellipsis,
            softWrap = lines > 1, maxLines = lines,
            constraints = if (lines == 1) Constraints() else Constraints(maxWidth = w),
        )
        kept[key] = Kept(text, w, size, lines, layout)
        return layout to scale
    }
}

/** The camera over the calendar. [left] is the day (since 1970) at the left edge of the top row; each row below is a week later. */
private class Camera {
    var z by mutableFloatStateOf(1f)
    var tall by mutableFloatStateOf(1f)
    var left by mutableDoubleStateOf(0.0)
    var y by mutableFloatStateOf(0f)
    var lines by mutableFloatStateOf(0f)
    var size by mutableStateOf(IntSize.Zero)
    var ready by mutableStateOf(false)
    /** Where the last swipe comes to rest, so quick swipes in a row all count. */
    var rest = 0.0

    fun geo(density: Density, z: Float = this.z) = Geo(z, tall, size, density, lines)

    fun shift(rows: Int, g: Geo) {
        if (rows == 0) return
        left += 7.0 * rows
        rest += 7.0 * rows
        y -= rows * g.rowH
    }
}

private class Spot(val day: Long, val row: Int, val hour: Float, val inDates: Boolean, val bar: Bar?, val drawn: Drawn?, val entry: TimeEntry?, val inHeader: Boolean)

/**
 * The phone's calendar as one surface to zoom through with two fingers, after Riff: weeks under each
 * other, one week, three days, one day. It is drawn on one canvas, so a pinch only moves the camera.
 */
@Composable
fun ZoomCalendar(
    view: CalView,
    anchor: LocalDate,
    viewRequest: Int,
    todayRequest: Int,
    model: CalendarModel,
    drag: DragController,
    onOpenEvent: (CalEvent) -> Unit,
    onOpenTask: (Task) -> Unit,
    onOpenEntry: (TimeEntry) -> Unit,
    onCreate: (Long, Long?) -> Unit,
    onCreateAllDay: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    /** Came to rest on a view and its first day; answers the anchor that is kept. */
    onMoved: (CalView, LocalDate) -> LocalDate,
    hourZoom: Float,
    onHourZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val zone = model.zone
    val weekStart = model.settings.weekStart
    val noTitle = stringResource(R.string.no_title)
    val places = placeWords()
    val days = remember(model.content, scheme) { ZoomDays(model, Palette(scheme), noTitle, places) }
    val measurer = rememberTextMeasurer(0)
    val base = MaterialTheme.typography.labelSmall
    val titles = remember(measurer, base, density) { Titles(measurer, base, density) }
    val cam = remember { Camera().also { it.tall = hourZoom } }
    val scope = rememberCoroutineScope()
    val job = remember { arrayOfNulls<Job>(1) }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val buzz = rememberBuzz()
    val openMoment = LocalRoutineMoment.current
    val decay = remember(density) { splineBasedDecay<Float>(density) }
    val fling = with(density) { 400.dp.toPx() }
    var pinching by remember { mutableStateOf(false) }
    var marked by remember { mutableStateOf<Pair<Long, IntRange>?>(null) }
    // Titles still waiting for their layout get another frame.
    var tick by remember { mutableIntStateOf(0) }
    val again = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(again) { for (x in again) { withFrameNanos { }; tick++ } }

    fun weekOf(day: Long) = Dates.weekStartOf(LocalDate.ofEpochDay(day), weekStart).toEpochDay()
    val reported = remember { arrayOfNulls<Pair<CalView, LocalDate>>(1) }
    val moved by rememberUpdatedState(onMoved)

    fun report() {
        val g = cam.geo(density)
        val v = ZoomLevels.view(cam.z)
        val day = if (v == CalView.WEEK) weekOf(cam.left.roundToLong() + 7L * floor((cam.y + g.size.height * 0.35f) / g.rowH).toInt()) else cam.left.roundToLong()
        reported[0] = v to moved(v, LocalDate.ofEpochDay(day))
    }

    /** In the weeks the rows run on; the camera's row is always the one at the top. */
    fun fold() {
        if (cam.z >= 1.5f) return
        val g = cam.geo(density)
        cam.shift(floor(cam.y / g.rowH).toInt(), g)
    }

    /** Glides to another level and day, with the hour at [fy] pixels from the top staying there, or [hourTop] at the top. */
    suspend fun glide(z1: Float, left1: Double, fy: Float, hourTop: Float? = null, keep: Float? = null) {
        val z0 = cam.z
        val left0 = cam.left
        val g0 = cam.geo(density)
        val g1 = cam.geo(density, z1)
        val at = g0.h0 + (cam.y + fy - g0.hdr) / g0.hourH
        fun anchored(g: Geo) = g.yOfHour(at) - fy
        var y1 = if (hourTop != null) (hourTop - g1.h0) * g1.hourH else g1.yOfHour(keep ?: at) - fy
        if (z1 >= 1.5f || hourTop != null || keep != null) y1 = y1.coerceIn(0f, g1.maxY())
        val off = y1 - anchored(g1)
        cam.rest = left1
        val c0 = g0.cols
        val c1 = g1.cols
        animate(0f, 1f, animationSpec = tween(if (abs(z1 - z0) > 1.2f) 420 else 300, easing = FastOutSlowInEasing)) { t, _ ->
            val z = mix(z0, z1, t)
            cam.z = z
            val g = cam.geo(density)
            val part = if (abs(c1 - c0) > 0.01f) (g.cols - c0) / (c1 - c0) else t
            cam.left = left0 + (left1 - left0) * part
            cam.y = anchored(g) + off * t
        }
        cam.z = z1
        cam.left = left1
        fold()
    }

    fun run(block: suspend () -> Unit) {
        job[0]?.cancel()
        job[0] = scope.launch { block() }
    }

    // A view, a day or Vandaag chosen outside the calendar.
    val seen = remember { intArrayOf(viewRequest, todayRequest) }
    LaunchedEffect(view, anchor, viewRequest, todayRequest) {
        snapshotFlow { cam.size }.first { it.width > 0 && it.height > 0 }
        val chosen = seen[0] != viewRequest
        val toToday = seen[1] != todayRequest
        seen[0] = viewRequest
        seen[1] = todayRequest
        val today = Dates.dayOf(model.now, zone)
        val z1 = ZoomLevels.level(view)
        val target = if (view == CalView.WEEK) weekOf(anchor.toEpochDay()) else anchor.toEpochDay()
        val span = if (view == CalView.WEEK) 7 else if (view == CalView.THREE_DAYS) 3 else 1
        val open = GridScroll.openHour(today.toEpochDay() in target until target + span, Dates.minuteOfDay(model.now, zone), model.settings.hoursFrom, model.settings.hoursTo).toFloat()
        if (!cam.ready) {
            cam.z = z1
            cam.left = target.toDouble()
            cam.rest = cam.left
            val g = cam.geo(density)
            cam.y = ((open - g.h0) * g.hourH).coerceIn(0f, g.maxY())
            cam.ready = true
            reported[0] = view to anchor
            return@LaunchedEffect
        }
        if (reported[0] == (view to anchor) && !chosen && !toToday) return@LaunchedEffect
        reported[0] = view to anchor
        run {
            val g = cam.geo(density)
            val fy = g.size.height * 0.4f
            var keep: Float? = null
            val far = z1 >= 1.5f && cam.z < 0.7f
            if (cam.z < 1.5f) {
                val row = floor((cam.y + fy) / g.rowH).toInt()
                keep = (g.h0 + (cam.y + fy - row * g.rowH - g.hdr) / g.hourH).coerceIn(4f, 22f)
                val rows = ((weekOf(target) - weekOf(cam.left.roundToLong())) / 7).toInt()
                if (abs(rows) <= 6) cam.shift(rows, g) else { cam.left += 7.0 * rows; cam.y = g.yOfHour(keep) - fy }
            } else if (abs(target - cam.left) > 14) {
                cam.left = target - 3.0 * if (target > cam.left) 1 else -1
            }
            glide(z1, target.toDouble(), fy, if (toToday || far) open else null, keep)
        }
    }

    // The row under the dates is as high as the busiest day on screen needs.
    val daysNow by rememberUpdatedState(days)
    LaunchedEffect(cam) {
        snapshotFlow {
            if (!cam.ready) return@snapshotFlow 0
            val g = Geo(cam.z, cam.tall, cam.size, density, 0f)
            val cap = if (cam.z < 0.5f) 2 else if (cam.z < 1.5f) 3 else if (cam.z < 2.5f) 4 else 8
            var most = 0
            val rows = if (cam.z < 1.5f) floor(cam.y / g.rowH).toInt()..floor((cam.y + cam.size.height) / g.rowH).toInt() else 0..0
            for (r in rows) {
                val a = floor(cam.left + 0.05).toLong() + 7L * r
                val b = floor(cam.left + g.cols - 0.05).toLong() + 7L * r
                var w = weekOf(a)
                while (w <= b) {
                    daysNow.week(w).forEach { if (it.first <= b && it.last >= a) most = max(most, it.line + 1) }
                    w += 7
                }
            }
            min(most, cap)
        }.collectLatest { n -> animate(cam.lines, n.toFloat(), animationSpec = tween(180)) { v, _ -> cam.lines = v } }
    }
    // The days around the screen are worked out beside it, before they slide in.
    LaunchedEffect(days) {
        snapshotFlow { floor(cam.left / 7).toLong() * 7 }.collectLatest { d ->
            if (!cam.ready) return@collectLatest
            withContext(Dispatchers.Default) {
                for (i in -21L..42L) days.day(d + i)
                for (i in -3L..6L) days.week(weekOf(d) + i * 7)
            }
        }
    }

    fun box(b: Drawn, x: Float, hoursTop: Float, g: Geo): Rect {
        val w = (g.colW - g.lane) / b.columns
        val top = hoursTop + (b.from.coerceIn(g.h0, g.h1) - g.h0) * g.hourH
        val bottom = hoursTop + (b.to.coerceIn(g.h0, g.h1) - g.h0) * g.hourH
        val h = max(if (b.block.noEnd) g.minBlock else bottom - top, g.minBlock)
        val t = min(top, hoursTop + g.hoursH - h)
        return Rect(x + w * b.column, t, x + w * (b.column + 1), t + h)
    }

    /** Where row [r]'s dates are drawn: they stay at the top while its hours scroll under them. */
    fun headerTop(r: Int, g: Geo, y: Float): Float {
        val top = r * g.rowH - y
        return if (top < 0f) min(0f, top + g.hoursH) else top
    }

    fun spot(p: Offset): Spot? {
        val g = cam.geo(density)
        if (!cam.ready || p.x < 0 || p.x > g.size.width) return null
        val r = if (cam.z >= 1.5f) 0 else floor((p.y + cam.y) / g.rowH).toInt()
        val dayPos = cam.left + (max(p.x, g.gutter + 1f) - g.gutter) / g.colW
        val day = floor(dayPos).toLong() + 7L * r
        val x = g.gutter + ((day - 7L * r) - cam.left).toFloat() * g.colW
        val top = headerTop(r, g, cam.y)
        val hour = g.h0 + (p.y + cam.y - r * g.rowH - g.hdr) / g.hourH
        if (p.y < top + g.hdr) {
            val line = floor((p.y - top - g.dateH) / g.lineH).toInt()
            val bar = if (p.y < top + g.dateH || p.x < g.gutter) null else days.week(weekOf(day)).firstOrNull { it.line == line && day in it.first..it.last }
            return Spot(day, r, hour, p.y < top + g.dateH, bar, null, null, true)
        }
        val drawn = days.day(day)
        val hoursTop = r * g.rowH - cam.y + g.hdr
        val hit = if (p.x < g.gutter) null else drawn.blocks.lastOrNull { box(it, x, hoursTop, g).contains(p) }
        val entry = if (hit != null || p.x < x + g.colW - max(g.lane, 1f) * 2.5f || g.lane == 0f) null else drawn.lanes.firstOrNull { hour in it.from - 0.1f..it.to + 0.1f }?.entry
        return Spot(day, r, hour.coerceIn(0f, 24f), false, null, hit, entry, false)
    }

    // Dropping something from Taken, or a block that is moved.
    val grabDays = remember { intArrayOf(0) }
    DisposableEffect(drag, days) {
        val target: (Offset) -> DropHit? = target@{ p ->
            val c = coords[0]?.takeIf { it.isAttached } ?: return@target null
            if (!c.boundsInWindow().contains(p)) return@target null
            val at = c.windowToLocal(p)
            if (at.x < cam.geo(density).gutter) return@target null
            val s = spot(at) ?: return@target null
            val day = LocalDate.ofEpochDay(s.day)
            val item = drag.item
            val allDay = (item as? DragItem.EventItem)?.event?.allDay == true
            if (s.inHeader || allDay) return@target DropHit.AllDay(day.minusDays(grabDays[0].toLong()))
            val length = when (item) {
                is DragItem.TaskItem -> dragLength(item.task, model)
                is DragItem.EventItem -> item.event.end - item.event.start
                is DragItem.RoutineItem -> model.routineDragLength(item)
                is DragItem.ProjectItem -> item.minutes * Dates.MINUTE
                null -> Dates.HOUR
            }
            val over = when (item) {
                is DragItem.EventItem -> Dates.overMidnight(item.event.start, item.event.end, zone)
                is DragItem.TaskItem -> Planning.planOf(item.task, zone)?.let { !it.allDay && Dates.overMidnight(it.start, it.end, zone) } == true
                else -> false
            }
            val minute = Planning.dropMinute(s.hour * 60.0, drag.grabMinutes, duration = (length / Dates.MINUTE).toInt().coerceAtLeast(Planning.SNAP_MINUTES), overMidnight = over)
            val host = s.drawn?.block?.takeIf { item is DragItem.TaskItem && it.event != null && model.takesTasks(it.event) }
            DropHit.Time(Dates.at(day, minute, zone), host?.key, null, null)
        }
        drag.register("grid", target)
        onDispose { drag.unregister("grid", target) }
    }
    val token = remember { Any() }
    DisposableEffect(drag) { onDispose { drag.cancel(token) } }
    // Held near the top or bottom while dragging, the hours scroll on.
    LaunchedEffect(drag.dragging) {
        if (!drag.dragging) return@LaunchedEffect
        job[0]?.cancel()
        val edge = with(density) { 48.dp.toPx() }
        val step = with(density) { 6.dp.toPx() }
        var since = -1L
        while (drag.dragging) {
            val now = withFrameNanos { it }
            val c = coords[0]?.takeIf { it.isAttached } ?: continue
            val b = c.boundsInWindow()
            val p = drag.position
            val g = cam.geo(density)
            val bottom = EdgeScroll.coveredBottom(p.y, b.bottom, 12f, edge) { y -> drag.covered(Offset(p.x, y)) }
            val by = if (bottom == null || p.x < b.left + g.gutter) 0f else EdgeScroll.step(p.y, b.top + g.hdr, bottom, edge, step)
            if (by == 0f) since = -1L else if (since < 0L) since = now
            if (by != 0f && EdgeScroll.dwelt(since, now)) {
                cam.y = if (cam.z >= 1.5f) (cam.y + by).coerceIn(0f, g.maxY()) else cam.y + by
                fold()
                drag.refresh()
            }
        }
    }

    val dispatcher = remember { NestedScrollDispatcher() }
    val connection = remember { object : NestedScrollConnection {} }
    val spotNow by rememberUpdatedState(::spot)
    val modelNow by rememberUpdatedState(model)
    val weekOfNow by rememberUpdatedState(::weekOf)
    val openEvent by rememberUpdatedState(onOpenEvent)
    val openTask by rememberUpdatedState(onOpenTask)
    val openEntry by rememberUpdatedState(onOpenEntry)
    val openRoutine by rememberUpdatedState(openMoment)
    val create by rememberUpdatedState(onCreate)
    val createAllDay by rememberUpdatedState(onCreateAllDay)
    val openDay by rememberUpdatedState(onOpenDay)
    val saveTall by rememberUpdatedState(onHourZoom)

    fun open(event: CalEvent?, task: Task?, moment: CalMoment?) {
        if (event != null) openEvent(event) else if (task != null) openTask(task) else if (moment != null) openRoutine(moment)
    }

    fun tap(p: Offset) {
        val s = spotNow(p) ?: return
        val day = LocalDate.ofEpochDay(s.day)
        when {
            s.bar != null -> open(s.bar.event, s.bar.task, s.bar.moment)
            s.drawn != null -> open(s.drawn.block.event, s.drawn.block.task, s.drawn.block.moment)
            s.entry != null -> openEntry(s.entry)
            s.inHeader -> if (cam.z >= 2.5f || (!s.inDates && cam.z >= 0.9f)) createAllDay(day) else openDay(day)
            // In the weeks an empty spot is too small to aim at an hour: it zooms in on that spot.
            cam.z < 0.7f -> run {
                cam.shift(s.row, cam.geo(density))
                glide(2f, s.day - 1.0, p.y)
                report()
            }
            else -> create(Dates.at(day, Planning.snapMinute((s.hour * 60).toInt() - 15).coerceIn(0, 24 * 60 - 60), zone), null)
        }
    }

    val gestures = Modifier.pointerInput(cam) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown()
            if (!cam.ready || drag.dragging) return@awaitEachGesture
            val wasMoving = job[0]?.isActive == true
            job[0]?.cancel()
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val startRest = if (wasMoving) cam.rest else cam.left.roundToLong().toDouble().also { cam.rest = it }
            var foldedRows = 0.0
            var last = down.position
            // 0: nothing yet, 1: sideways, 2: up and down
            var axis = 0
            val holdAt = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
            var now = down.uptimeMillis
            while (true) {
                val ev = if (axis == 0) withTimeoutOrNull((holdAt - now).coerceAtLeast(1L)) { awaitPointerEvent() } else awaitPointerEvent()
                if (ev == null) {
                    // Held still: a block is lifted, a free spot marks a stretch of time.
                    val p = last
                    val s = spotNow(p) ?: return@awaitEachGesture
                    val m = modelNow
                    val event = s.bar?.event ?: s.drawn?.block?.event
                    val task = s.bar?.task ?: s.drawn?.block?.task
                    val moment = s.bar?.moment ?: s.drawn?.block?.moment
                    buzz(Buzz.LIFT)
                    val item = when {
                        task != null -> DragItem.TaskItem(task, null)
                        moment != null -> DragItem.RoutineItem(moment.routine, moment)
                        event != null && EventMove.canDrag(event, m.data.calendars.firstOrNull { it.id == event.calendarId }?.writable == true) -> DragItem.EventItem(event)
                        else -> null
                    }
                    if (item != null || event != null) {
                        val c = coords[0]
                        grabDays[0] = if (event?.allDay == true) (s.day - Dates.dayOf(event.start, zone).toEpochDay()).toInt() else 0
                        val grab = s.drawn?.let { s.hour * 60.0 - NightHours.minuteFrom(LocalDate.ofEpochDay(s.day), it.block.realStart, zone) } ?: 0.0
                        if (item != null && c != null) drag.start(item, c.localToWindow(p), token, grab)
                        var far = false
                        while (true) {
                            val e = awaitPointerEvent()
                            val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                            if ((ch.position - p).getDistance() > slop) far = true
                            ch.consume()
                            if (!ch.pressed) break
                            if (c != null && c.isAttached) drag.moveTo(c.localToWindow(ch.position), token)
                        }
                        if (far) drag.end(token) else {
                            drag.cancel(token)
                            open(event, task, moment)
                        }
                        grabDays[0] = 0
                        return@awaitEachGesture
                    }
                    val day = LocalDate.ofEpochDay(s.day)
                    if (s.inHeader) {
                        createAllDay(day)
                    } else {
                        val from = Planning.snapMinute((s.hour * 60).toInt() - 15).coerceIn(0, 24 * 60 - 15)
                        marked = s.day to TimeMark.range(from, from)
                        try {
                            while (true) {
                                val e = awaitPointerEvent()
                                val ch = e.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                if (!ch.pressed) {
                                    marked?.let { (_, r) -> create(Dates.at(day, r.first, zone), Dates.at(day, r.last, zone)) }
                                    break
                                }
                                if (abs(ch.position.y - p.y) > slop) spotNow(ch.position)?.let { marked = s.day to TimeMark.range(from, (it.hour * 60).toInt().coerceIn(0, 24 * 60)) }
                            }
                        } finally {
                            marked = null
                        }
                    }
                    while (true) {
                        val e = awaitPointerEvent()
                        e.changes.forEach { it.consume() }
                        if (e.changes.none { it.pressed }) break
                    }
                    return@awaitEachGesture
                }
                now = ev.changes.first().uptimeMillis
                val fingers = ev.changes.filter { it.pressed }
                if (fingers.size >= 2) {
                    // Two fingers: the calendar zooms with what is under them staying under them.
                    pinching = true
                    val a = fingers[0].id
                    val b = fingers[1].id
                    val pa = fingers[0].position
                    val pb = fingers[1].position
                    val dist0 = max((pa - pb).getDistance(), slop)
                    val mid = (pa + pb) / 2f
                    val upright = cam.z >= 0.9f && abs(pa.y - pb.y) > 3f * abs(pa.x - pb.x)
                    val g0 = cam.geo(density)
                    if (cam.z < 1.5f) cam.shift(floor((mid.y + cam.y) / g0.rowH).toInt(), g0)
                    val z0 = cam.z
                    val tall0 = cam.tall
                    val spread0 = ZoomLevels.spread(z0, tall0)
                    val dayAt = cam.left + (mid.x - g0.gutter) / g0.colW
                    val hourAt = g0.h0 + (mid.y + cam.y - g0.hdr) / g0.hourH
                    val week = weekOfNow(floor(dayAt).toLong()).toDouble()
                    var center = mid
                    var spread = spread0
                    var before = spread0
                    var inward = true
                    while (true) {
                        val fa = ev.changes.firstOrNull { it.id == a }
                        fa?.consume()
                        val e = awaitPointerEvent()
                        val x = e.changes.firstOrNull { it.id == a && it.pressed }
                        val y = e.changes.firstOrNull { it.id == b && it.pressed }
                        e.changes.forEach { it.consume() }
                        if (x == null || y == null) break
                        center = (x.position + y.position) / 2f
                        val f = max(hypot(x.position.x - y.position.x, x.position.y - y.position.y), slop) / dist0
                        if (upright) {
                            cam.tall = GridZoom.clamp(tall0 * f)
                        } else {
                            before = spread
                            spread = spread0 + ln(f)
                            if (abs(spread - before) > 0.002f) inward = spread > before
                            cam.z = ZoomLevels.atSpread(spread, tall0)
                        }
                        val g = cam.geo(density)
                        val free = dayAt - (center.x - g.gutter) / g.colW
                        // Toward one week the days line up with their week, so nothing slides afterwards.
                        val whole = free.coerceIn(week, max(week, week + 7 - g.cols))
                        val w = (2f - cam.z).coerceIn(0f, 1f)
                        cam.left = free + (whole - free) * w
                        cam.y = g.yOfHour(hourAt) - center.y
                    }
                    pinching = false
                    if (upright) saveTall(cam.tall)
                    val z1 = if (upright) z0 else ZoomLevels.rest(cam.z, inward)
                    val g1 = cam.geo(density, z1)
                    val free1 = dayAt - (center.x - g1.gutter) / g1.colW
                    val left1 = if (z1 <= 1f) week else free1.roundToLong().toDouble()
                    run {
                        glide(z1, left1, center.y)
                        report()
                    }
                    // The other finger may still be down: it does nothing more.
                    while (true) {
                        val e = awaitPointerEvent()
                        e.changes.forEach { it.consume() }
                        if (e.changes.none { it.pressed }) break
                    }
                    return@awaitEachGesture
                }
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                tracker.addPosition(ch.uptimeMillis, ch.position)
                if (!ch.pressed) {
                    ch.consume()
                    if (axis == 0) {
                        if (wasMoving) run { glide(cam.z.let { if (it > 1f) it.roundToInt().toFloat() else it }, if (cam.z < 1.5f) weekOfNow(cam.rest.roundToLong()).toDouble() else cam.rest, size.height * 0.4f); report() }
                        else tap(ch.position)
                    } else if (axis == 1) {
                        val g = cam.geo(density)
                        val v = tracker.calculateVelocity().x
                        val step = if (cam.z < 1.5f) 7 else 1
                        val limit = if (cam.z < 1.5f) 7 else if (cam.z < 2.5f) 6 else 1
                        val from = startRest + foldedRows
                        val n = CalendarRange.swipeColumns(((from - cam.left) * g.colW).toFloat(), v, g.colW, step, limit, fling)
                        val z1 = cam.z.let { if (it > 1f) it.roundToInt().toFloat() else it }
                        run {
                            glide(z1, from + n, size.height * 0.4f)
                            report()
                        }
                    } else {
                        val v = tracker.calculateVelocity().y
                        val z1 = cam.z.let { if (it > 1f) it.roundToInt().toFloat() else it }
                        run {
                            val used = dispatcher.dispatchPreFling(Velocity(0f, v))
                            if (z1 != cam.z || cam.left != cam.rest) glide(z1, cam.rest, size.height * 0.4f)
                            var past = 0f
                            AnimationState(0f, -(v - used.y)).animateDecay(decay) {
                                val by = value - past
                                past = value
                                val g = cam.geo(density)
                                val next = cam.y + by
                                if (cam.z >= 1.5f) {
                                    cam.y = next.coerceIn(0f, g.maxY())
                                    if (cam.y != next) cancelAnimation()
                                } else {
                                    cam.y = next
                                    fold()
                                }
                            }
                            dispatcher.dispatchPostFling(Velocity(0f, v), Velocity.Zero)
                            report()
                        }
                    }
                    break
                }
                val d = ch.position - last
                if (axis == 0) {
                    val whole = ch.position - down.position
                    if (whole.getDistance() < slop) continue
                    axis = if (abs(whole.x) > abs(whole.y)) 1 else 2
                    last = ch.position
                    ch.consume()
                    continue
                }
                last = ch.position
                ch.consume()
                val g = cam.geo(density)
                if (axis == 1) {
                    cam.left -= d.x / g.colW
                } else {
                    val pre = dispatcher.dispatchPreScroll(Offset(0f, d.y), NestedScrollSource.UserInput).y
                    val by = d.y - pre
                    if (cam.z >= 1.5f) {
                        val old = cam.y
                        cam.y = (old - by).coerceIn(0f, g.maxY())
                        val done = old - cam.y
                        dispatcher.dispatchPostScroll(Offset(0f, done), Offset(0f, by - done), NestedScrollSource.UserInput)
                    } else {
                        cam.y -= by
                        val before = cam.rest
                        fold()
                        foldedRows += cam.rest - before
                    }
                }
            }
        }
    }

    val today = Dates.dayOf(model.now, zone).toEpochDay()
    val nowHour = Dates.minuteOfDay(model.now, zone) / 60f
    Canvas(
        modifier.clipToBounds().onSizeChanged { cam.size = it }.onGloballyPositioned { coords[0] = it }
            .nestedScroll(connection, dispatcher).then(gestures),
    ) {
        if (!cam.ready) return@Canvas
        @Suppress("UNUSED_EXPRESSION") tick
        titles.budget = if (pinching) 10 else 40
        titles.short = false
        val g = cam.geo(this)
        val d = density.density
        val palette = days.palette
        val line = scheme.outlineVariant
        val yCam = cam.y
        val left = cam.left

        fun DrawScope.label(key: String, text: String, box: Rect, color: Color, sp: Float, bold: Boolean = false, center: Boolean = false) {
            if (box.width < 3f * d || box.height < 4f * d) return
            val (layout, scale) = titles.get(key, text, box.width, box.height, sp, bold) ?: return
            val dx = if (center) (box.width - layout.size.width * scale) / 2f else 0f
            withTransform({
                clipRect(box.left, box.top, box.right, box.bottom)
                translate(box.left + dx, box.top)
                scale(scale, scale, Offset.Zero)
            }) { drawText(layout, color) }
        }

        val rows = floor(yCam / g.rowH).toInt()..floor((yCam + size.height) / g.rowH).toInt()
        for (r in rows) {
            val seenRow = if (r == 0) 1f else (2f - g.z).coerceIn(0f, 1f)
            if (seenRow <= 0f) continue
            val rowTop = r * g.rowH - yCam
            val hoursTop = rowTop + g.hdr
            val hTop = headerTop(r, g, yCam)
            val firstCol = floor(left).toLong()
            val lastCol = floor(left + g.cols - 0.001).toLong()
            val clipTop = max(0f, hTop + g.hdr)
            val clipBottom = min(size.height, hoursTop + g.hoursH)
            if (clipBottom > clipTop) {
                clipRect(g.gutter, clipTop, size.width, clipBottom) {
                    for (c in firstCol..lastCol) {
                        val dow = LocalDate.ofEpochDay(c + 7L * r).dayOfWeek
                        val x = g.gutter + (c - left).toFloat() * g.colW
                        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) drawRect(scheme.surfaceContainerLow, Offset(x, clipTop), Size(g.colW, clipBottom - clipTop))
                    }
                }
                val every = if (g.hourH < 13f * d) 4 else if (g.hourH < 28f * d) 2 else 1
                clipRect(0f, clipTop, size.width, clipBottom) {
                    for (h in 0..24) {
                        if (h < g.h0 || h > g.h1 || h % every != 0) continue
                        val y = hoursTop + (h - g.h0) * g.hourH
                        drawLine(line, Offset(g.gutter, y), Offset(size.width, y), 1f)
                        if (h in 1..23) {
                            val sp = mix(8.5f, 11f, g.near)
                            val text = if (g.near < 0.5f) h.toString() else Format.hourLabel(h)
                            label("h$text", text, Rect(0f, y - 8f * d, g.gutter - 4f * d, y + 8f * d), scheme.onSurfaceVariant, sp, center = true)
                        }
                    }
                }
                clipRect(g.gutter, clipTop, size.width, clipBottom) {
                    for (c in firstCol..lastCol) {
                        val day = c + 7L * r
                        val x = g.gutter + (c - left).toFloat() * g.colW
                        drawLine(line, Offset(x, clipTop), Offset(x, clipBottom), 1f)
                        val drawn = days.day(day)
                        val pad = mix(0.5f, 1f, g.near) * d
                        val radius = CornerRadius(mix(3f, 6f, g.near) * d)
                        for (b in drawn.blocks) {
                            val o = box(b, x, hoursTop, g)
                            if (o.bottom < clipTop || o.top > clipBottom || o.right < g.gutter || o.left > size.width) continue
                            val w = max(o.width - 2 * pad, 1f)
                            val h = max(o.height - 2 * pad, 1f)
                            val at = Offset(o.left + pad, o.top + pad)
                            drawRoundRect(b.fill, at, Size(w, h), radius)
                            val stroke = (if (b.block.event != null) 1f else 1.5f) * mix(0.7f, 1f, g.near) * d
                            drawRoundRect(b.color, at + Offset(stroke / 2, stroke / 2), Size(max(w - stroke, 1f), max(h - stroke, 1f)), radius, style = Stroke(stroke))
                            val inset = mix(1.5f, 3f, g.near) * d
                            val topIn = if (h < 24f * d) max(0f, (h - g.text * 1.2f * density.fontScale * d) / 2f) else 2f * d
                            label("$day/${b.block.key}", b.title, Rect(at.x + inset, at.y + topIn, at.x + w - inset / 2, at.y + h), b.text, g.text)
                        }
                        if (g.lane > 0f) for (e in drawn.lanes) {
                            val a = hoursTop + (e.from - g.h0) * g.hourH
                            val b = hoursTop + (e.to - g.h0) * g.hourH
                            drawRoundRect(e.color, Offset(x + g.colW - g.lane + d, a), Size(g.lane - 2 * d, max(b - a, 3f * d)), CornerRadius(2f * d))
                        }
                        if (day == today && nowHour in g.h0..g.h1) {
                            val y = hoursTop + (nowHour - g.h0) * g.hourH
                            drawRect(scheme.error, Offset(x, y - d), Size(g.colW, 2f * d))
                            drawCircle(scheme.error, mix(2.5f, 5f, g.near) * d, Offset(x + 2f * d, y))
                        }
                        // Where a dragged item lands, or the stretch being marked.
                        val hit = (drag.hit as? DropHit.Time)?.takeIf { drag.dragging && it.hostKey == null }
                        val span = when {
                            hit != null && Dates.dayOf(hit.start, zone).toEpochDay() == day -> {
                                val from = Dates.minuteOfDay(hit.start, zone)
                                val length = when (val i = drag.item) {
                                    is DragItem.TaskItem -> dragLength(i.task, model)
                                    is DragItem.EventItem -> i.event.end - i.event.start
                                    is DragItem.RoutineItem -> model.routineDragLength(i)
                                    is DragItem.ProjectItem -> i.minutes * Dates.MINUTE
                                    null -> Dates.HOUR
                                }
                                from..min(from + (length / Dates.MINUTE).toInt(), 24 * 60)
                            }
                            marked?.first == day -> marked?.second
                            else -> null
                        }
                        if (span != null) {
                            val a = hoursTop + (span.first / 60f - g.h0) * g.hourH
                            val b = max(hoursTop + (span.last / 60f - g.h0) * g.hourH, a + g.minBlock)
                            drawRoundRect(scheme.primaryContainer, Offset(x + d, a), Size(g.colW - 2 * d, b - a), radius, alpha = 0.85f)
                            drawRoundRect(scheme.primary, Offset(x + d, a), Size(g.colW - 2 * d, b - a), radius, style = Stroke(2f * d))
                            label("mark", Format.minuteLabel(span.first) + "–" + Format.minuteLabel(span.last), Rect(x + 4f * d, a + 2f * d, x + g.colW, b), scheme.onPrimaryContainer, g.text, bold = true)
                        }
                        val into = (drag.hit as? DropHit.Time)?.hostKey
                        if (into != null && drag.dragging) drawn.blocks.firstOrNull { it.block.key == into }?.let { b ->
                            val o = box(b, x, hoursTop, g)
                            drawRoundRect(scheme.primary, Offset(o.left + d, o.top + d), Size(o.width - 2 * d, o.height - 2 * d), radius, style = Stroke(3f * d))
                        }
                    }
                }
            }
            // The dates and the whole-day bars.
            if (hTop < size.height && hTop + g.hdr > 0f) {
                drawRect(scheme.surface, Offset(0f, hTop), Size(size.width, g.hdr))
                clipRect(g.gutter, max(0f, hTop), size.width, hTop + g.hdr) {
                    val linesTop = hTop + g.dateH
                    val shownLines = g.lines.roundToInt()
                    val a = firstCol + 7L * r
                    val b = lastCol + 7L * r
                    for (c in firstCol..lastCol) {
                        val day = c + 7L * r
                        val date = LocalDate.ofEpochDay(day)
                        val x = g.gutter + (c - left).toFloat() * g.colW
                        val isToday = day == today
                        if ((drag.hit as? DropHit.AllDay)?.day == date && drag.dragging) drawRect(scheme.primaryContainer, Offset(x, hTop), Size(g.colW, g.hdr))
                        val sp = mix(9.5f, 12.5f, g.near)
                        val h = g.dateH - 4f * d
                        val num = date.dayOfMonth.toString()
                        val mid = x + g.colW / 2
                        val first = if (date.dayOfMonth == 1 && g.near < 0.5f) date.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()) else Format.dayShort(date)
                        val textTop = hTop + 2f * d + (h - sp * 1.2f * density.fontScale * d) / 2f
                        val numW = mix(18f, 26f, g.near) * d
                        val nameW = mix(17f, 24f, g.near) * d
                        val start = mid - (numW + nameW) / 2
                        label("n$first", first, Rect(start - 4f * d, textTop, start + nameW, hTop + g.dateH), if (isToday) scheme.primary else scheme.onSurfaceVariant, sp * 0.9f, center = true)
                        if (isToday) drawCircle(scheme.primary, min(numW, h) / 2f, Offset(start + nameW + numW / 2, hTop + 2f * d + h / 2))
                        label("d$num", num, Rect(start + nameW, textTop, start + nameW + numW, hTop + g.dateH), if (isToday) scheme.onPrimary else scheme.onSurface, sp, bold = true, center = true)
                    }
                    var w = weekOf(a)
                    while (w <= b) {
                        for (bar in days.week(w)) {
                            if (bar.first > b || bar.last < a || bar.line >= shownLines) continue
                            val x0 = max(g.gutter, g.gutter + (bar.first - 7L * r - left).toFloat() * g.colW) + d
                            val x1 = min(size.width, g.gutter + (bar.last + 1 - 7L * r - left).toFloat() * g.colW) - d
                            val y0 = linesTop + bar.line * g.lineH
                            if (x1 - x0 < 2f * d) continue
                            val h = g.lineH - mix(1f, 2f, g.near) * d
                            if (bar.fill != null) {
                                drawRoundRect(bar.fill, Offset(x0, y0), Size(x1 - x0, h), CornerRadius(4f * d))
                                drawRoundRect(bar.color, Offset(x0, y0), Size(x1 - x0, h), CornerRadius(4f * d), style = Stroke(mix(0.7f, 1f, g.near) * d))
                            } else {
                                drawCircle(bar.color, mix(1.5f, 3f, g.near) * d, Offset(x0 + 4f * d, y0 + h / 2))
                            }
                            val inset = if (bar.fill != null) 3f * d else 9f * d
                            val sp = min(g.text, 11f)
                            label("$w/${bar.key}/${bar.first}", bar.title, Rect(x0 + inset, y0 + max(0f, (h - sp * 1.2f * density.fontScale * d) / 2), x1, y0 + h), bar.text, sp)
                        }
                        w += 7
                    }
                    // More whole-day items than there is room for: how many, beside the date.
                    for (c in firstCol..lastCol) {
                        val day = c + 7L * r
                        val more = days.week(weekOf(day)).count { day in it.first..it.last && it.line >= shownLines }
                        if (more > 0 && g.near > 0.5f) {
                            val x = g.gutter + (c + 1 - left).toFloat() * g.colW
                            label("m$more", "+$more", Rect(x - 14f * d, hTop + d, x, hTop + g.dateH), scheme.onSurfaceVariant, 8.5f)
                        }
                    }
                }
                drawLine(if (g.near < 0.9f) scheme.outline else line, Offset(0f, hTop), Offset(size.width, hTop), if (r == 0 && hTop <= 0f) 0f else 1f)
                drawLine(line, Offset(0f, hTop + g.hdr), Offset(size.width, hTop + g.hdr), 1f)
            }
            if (seenRow < 1f) {
                val a = max(0f, rowTop)
                val b = min(size.height, rowTop + g.rowH)
                if (b > a) drawRect(scheme.surface, Offset(0f, a), Size(size.width, b - a), alpha = 1f - seenRow)
            }
        }
        if (titles.short) again.trySend(Unit)
    }
}
