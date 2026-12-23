package to.wim.planner.health

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import to.wim.planner.PlannerApp
import to.wim.planner.R
import to.wim.planner.data.model.HcLedger
import to.wim.planner.data.model.HcUnit
import to.wim.planner.data.model.HealthLinks
import to.wim.planner.data.repo.AutoTick
import to.wim.planner.data.repo.DeviceKeys
import to.wim.planner.data.repo.RoutineWriteException
import to.wim.planner.ui.routines.HealthNames
import java.text.NumberFormat
import java.time.ZoneId

/**
 * Ticks routines off for what Health Connect logged (docs/planner-spec.md, "Routines",
 * "Automatisch afvinken"): when Planner opens, when routines load and with the background refresh
 * about every 15 minutes (only with Health Connect's permission to read in the background). Each
 * logged thing counts once per routine ([HcLedger]).
 */
object HealthSync {
    private val lock = Mutex()
    private val _ticks = MutableSharedFlow<AutoTick>(extraBufferCapacity = 16)

    /** Every tick it made, for the "Sporten +1: Hardlopen, 32 min" message with Ongedaan maken. */
    val ticks: SharedFlow<AutoTick> = _ticks.asSharedFlow()

    suspend fun run(app: PlannerApp) = lock.withLock {
        val store = app.routines
        val state = store.state.value
        // The offline copy may lack what another device ticked off since: only after a load.
        if (!store.ready() || !state.loaded || state.cached || state.error != null) return@withLock
        if (HealthConnect.status(app) != HealthConnect.Status.AVAILABLE) return@withLock
        val today = store.now().toLocalDate()
        val linked = state.list.filter { it.hc != null && !it.paused && it.id != null }
        var ledger = HcLedger.decode(app.device.get(DeviceKeys.HC_LEDGER)).prune(today, linked.map { it.key }.toSet())
        suspend fun save() = app.device.set(DeviceKeys.HC_LEDGER, ledger.encode())
        if (linked.isEmpty()) return@withLock save()
        val granted = HealthConnect.granted(app)
        // Health Connect refuses reading in the background without its own permission for it.
        if (!app.foreground && HealthConnect.BACKGROUND !in granted) return@withLock save()
        linked.forEach { ledger = ledger.seen(it.key, today) }
        val kinds = linked.mapNotNull { it.hc?.kind }.toSet()
        val data = try {
            HealthConnect.read(app, kinds, granted, today.minusDays(1), ZoneId.systemDefault())
        } catch (e: Exception) {
            return@withLock save()
        }
        for (r in linked) {
            val link = r.hc ?: continue
            val counted = HealthLinks.counted(r, store.state.value.logs)
            val (known, units) = HealthLinks.units(link, data, HealthLinks.window(today, ledger.since(r.key)))
                .partition { u -> u.keys.any { ledger.has(r.key, it) || it in counted } }
            // Another app's record of a counted session that came later: it stays counted when the first one is deleted.
            ledger = ledger.add(r.key, known.flatMap { it.keys }, today)
            if (units.isEmpty()) continue
            try {
                val done = store.autoTick(r, units) { label(app, it) }
                ledger = ledger.add(r.key, units.flatMap { it.keys }, today)
                done.forEach { _ticks.tryEmit(it) }
            } catch (e: RoutineWriteException) {
                // Offline or Notion refused: the next run tries again (what was written is in the log).
                break
            }
        }
        save()
    }

    /**
     * Geschiedenis ophalen: ticks routines off for what Health Connect logged before the regular run's
     * window (yesterday and today), as far back as the log Planner reads ([HealthLinks.backfillFrom]):
     * once per linked routine when it is first seen, and again for all with [force] (the button on
     * the Health Connect page). Every unit counts once (the log's ids); past days never use the supply.
     * Returns how many ticks it made; null when it could not read.
     */
    suspend fun backfill(app: PlannerApp, force: Boolean = false): Int? = lock.withLock {
        val store = app.routines
        val state = store.state.value
        if (!store.ready() || !state.loaded || state.cached || state.error != null || !app.foreground) return@withLock null
        if (HealthConnect.status(app) != HealthConnect.Status.AVAILABLE) return@withLock null
        val today = store.now().toLocalDate()
        val done = (app.device.get(DeviceKeys.HC_BACKFILLED) ?: "").split(',').filter { it.isNotEmpty() }.toSet()
        val linked = state.list.filter { it.hc != null && !it.paused && it.id != null && (force || it.key !in done) }
        val granted = HealthConnect.granted(app)
        // Not allowed to read any of these (yet): tried again once it is, without loading the whole log for it.
        if (linked.none { r -> r.hc?.let { HealthConnect.permission(it.kind) } in granted }) return@withLock 0
        // Going back up to 120 days: the whole log must be there, else what was counted before is ticked again.
        store.needHistory()
        if (store.state.value.error != null || !store.historyLoaded()) return@withLock null
        val from = HealthLinks.backfillFrom(today, HealthConnect.HISTORY in granted)
        val data = try {
            HealthConnect.read(app, linked.mapNotNull { it.hc?.kind }.toSet(), granted, from, ZoneId.systemDefault())
        } catch (e: Exception) {
            return@withLock null
        }
        var ticks = 0
        val finished = done.toMutableSet()
        for (r in linked) {
            val link = r.hc ?: continue
            // Not allowed to read this kind (yet): tried again once it is, not marked as done.
            if (HealthConnect.permission(link.kind) !in granted) continue
            val units = HealthLinks.uncounted(r, HealthLinks.units(link, data, HealthLinks.backfillDays(from, today)), store.state.value.logs)
            try {
                ticks += store.autoTick(r, units) { label(app, it) }.size
                finished += r.key
            } catch (e: RoutineWriteException) {
                break
            }
        }
        app.device.set(DeviceKeys.HC_BACKFILLED, finished.joinToString(","))
        ticks
    }

    /** What a tick is named after, in the app's language ("Hardlopen, 32 min", "10.412 stappen"). */
    fun label(ctx: Context, u: HcUnit): String {
        val n = NumberFormat.getIntegerInstance()
        return when (u.kind) {
            "exercise" -> ctx.getString(R.string.hc_label_minutes, ctx.getString(HealthNames.type(u.type)), u.minutes)
            "mindfulness" -> ctx.getString(R.string.hc_label_minutes, ctx.getString(R.string.hc_kind_mindfulness), u.minutes)
            "sleep" -> ctx.getString(R.string.hc_label_sleep, u.minutes / 60, u.minutes % 60)
            "steps" -> ctx.getString(R.string.hc_label_steps, n.format(u.amount))
            else -> ctx.getString(R.string.hc_label_water, u.amount)
        }
    }
}
