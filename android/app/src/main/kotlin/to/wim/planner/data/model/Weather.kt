package to.wim.planner.data.model

import kotlinx.serialization.json.JsonObject
import java.time.ZoneId

/**
 * The weather the server gives for one item: [kind] names the icon, [rain] is a chance in percent, [lat]
 * and [lon] are where it was looked up (rounded to about a kilometre; both null from an older server).
 */
data class WeatherInfo(val kind: String, val temp: Int, val rain: Int?, val day: Boolean, val place: String, val lat: Double? = null, val lon: Double? = null)

/**
 * The weather of an opened event, project time or planned routine (docs/planner-spec.md, "Weather"):
 * icon, temperature and chance of rain for its location, else for the home location of the settings
 * ([PlannerSettings.home]). The Planner server looks it up and holds the rules about places
 * (worker/src/weather.js); here only which items ask, and when. The same rules as Windows' `lib/weather.js`.
 */
object Weather {
    /** Weather shows for today and this many days after it. */
    const val DAYS_AHEAD = 7L

    /** While a time or place is being changed: wait this long before asking again. */
    const val SETTLE_MS = 1000L

    /** An opened item: start and end in epoch ms, an all-day end is the day after. */
    data class Item(val start: Long, val end: Long, val allDay: Boolean = false, val location: String = "")

    /**
     * Whether an event has weather: not birthdays, holidays, out of office, focus time or a working
     * location, and not the phone's own calendars, whose events never leave the phone (PRIVACY.md). A
     * planned routine shows it on its own screen, as its category says.
     */
    fun eventHas(ev: CalEvent): Boolean = !StatusEvents.isStatus(ev) && ev.eventType != "birthday" && !DayLabels.compactByDefault(ev.calendarId) && !DeviceCalendars.isDevice(ev.calendarId)

    /** Whether routines of [category] show the weather (`routines.cats.<name>.weather`). */
    fun categoryHas(settings: PlannerSettings, category: String?): Boolean = RoutineEvents.cat(settings.routines?.cats.orEmpty(), category).weather

    /**
     * What to ask the server about [item], or null: over, more than a week ahead, or no place at
     * all. Several whole days: the first still to come.
     */
    fun query(item: Item, home: String, now: Long, zone: ZoneId): JsonObject? {
        val place = listOf("location" to item.location.trim(), "home" to home.trim()).filter { it.second.isNotEmpty() }
        if (place.isEmpty() || item.end < item.start) return null
        val today = Dates.dayOf(now, zone)
        val first = Dates.dayOf(item.start, zone)
        if (item.end <= (if (item.allDay) Dates.startOfDay(today, zone) else now) || first > today.plusDays(DAYS_AHEAD)) return null
        val time = if (item.allDay) listOf("date" to maxOf(first, today).toString()) else listOf("start" to item.start, "end" to item.end)
        return jsonOf(*(place + time).toTypedArray())
    }

    /**
     * The day, counted from today, to open in a weather app for [items] shown with their weather: the
     * first day still to come of the one item, null when they are on several days.
     */
    fun dayAhead(items: Collection<Item>, now: Long, zone: ZoneId): Int? {
        val today = Dates.dayOf(now, zone)
        return items.map { java.time.temporal.ChronoUnit.DAYS.between(today, maxOf(Dates.dayOf(it.start, zone), today)).toInt() }.distinct().singleOrNull()
    }

    /**
     * The link that opens Expressive Weather at the place of the [shown] weather and the day [ahead] of today
     * (its README, "Open it from another app"). Without one same known position the place stays out, and that
     * app shows its own: never a guess from the name.
     */
    fun appLink(shown: Collection<WeatherInfo>, ahead: Int?): String {
        val at = shown.distinctBy { it.lat to it.lon }.singleOrNull()?.takeIf { it.lat != null && it.lon != null }
        val parts = listOfNotNull(
            at?.let { "lat=${it.lat}&lon=${it.lon}" },
            at?.place?.trim()?.takeIf { it.isNotEmpty() && it.length <= 80 }?.let { "name=" + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") },
            ahead?.let { "day=$it" },
        )
        return "expressiveweather://open" + if (parts.isEmpty()) "" else parts.joinToString("&", "?")
    }

    /** A routine's planned moment, [minutes] long when it has no end, or null without a day. */
    fun moment(plan: PlanFields, minutes: Int, zone: ZoneId): Item? {
        val day = plan.day ?: return null
        val start = plan.start ?: return Item(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(1), zone), allDay = true)
        val from = Dates.at(day, start, zone)
        val length = plan.end?.let { it - start + plan.days * 1440 }?.let { if (it <= 0) it + 1440 else it } ?: minutes
        return Item(from, from + length * 60_000L)
    }

    /** The server's answer, or null when there is nothing to show. */
    fun decode(answer: JsonObject?): WeatherInfo? {
        val o = answer.o("weather") ?: return null
        val lat = o.degrees("lat", 90.0)
        val lon = o.degrees("lon", 180.0)
        val known = lat != null && lon != null
        return WeatherInfo(o.s("kind") ?: return null, o.i("temp") ?: return null, o.i("rain"), o.b("day") != false, o.s("place").orEmpty(), lat.takeIf { known }, lon.takeIf { known })
    }

    private fun JsonObject.degrees(key: String, max: Double): Double? = s(key)?.toDoubleOrNull()?.takeIf { it in -max..max }
}

/** Asks the server ([call]: status, 0 without an answer, and body) and uses an answer again for half an hour. */
class WeatherSearch(
    private val call: suspend (path: String, body: JsonObject) -> Pair<Int, JsonObject?>,
    private val where: () -> Map<String, String> = { emptyMap() },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val kept = LinkedHashMap<JsonObject, Pair<Long, WeatherInfo?>>()

    suspend fun get(query: JsonObject): WeatherInfo? {
        val body = JsonObject(query + jsonOf(*where().toList().toTypedArray()))
        synchronized(kept) { kept[body] }?.takeIf { now() - it.first < KEEP_MS }?.let { return it.second }
        val (status, answer) = call("weather", body)
        if (status != 200 || answer == null) return null
        val info = Weather.decode(answer)
        synchronized(kept) {
            kept.remove(body)
            kept[body] = now() to info
            if (kept.size > 50) kept.remove(kept.keys.first())
        }
        return info
    }

    companion object {
        const val KEEP_MS = 30 * 60_000L
    }
}
