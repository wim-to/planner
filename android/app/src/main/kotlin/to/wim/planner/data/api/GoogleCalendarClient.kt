package to.wim.planner.data.api

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import to.wim.planner.data.auth.Service
import to.wim.planner.data.model.Attendee
import to.wim.planner.data.model.Birthdays
import to.wim.planner.data.model.CalEvent
import to.wim.planner.data.model.RoutineEvents
import to.wim.planner.data.model.CalendarInfo
import to.wim.planner.data.model.Dates
import to.wim.planner.data.model.EventExtras
import to.wim.planner.data.model.EventReminders
import to.wim.planner.data.model.EventRepeat
import to.wim.planner.data.model.EventStyle
import to.wim.planner.data.model.Attachment
import to.wim.planner.data.model.Guest
import to.wim.planner.data.model.GuestRights
import to.wim.planner.data.model.Guests
import to.wim.planner.data.model.MeetingNotes
import to.wim.planner.data.model.QuickActions
import to.wim.planner.data.model.SeriesHistory
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.model.StatusEvents
import to.wim.planner.data.model.a
import to.wim.planner.data.model.b
import to.wim.planner.data.model.i
import to.wim.planner.data.model.jsonOf
import to.wim.planner.data.model.l
import to.wim.planner.data.model.o
import to.wim.planner.data.model.s
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneId

/** What to write for an event: Planner only sends the fields it changes. */
data class EventDraft(
    val title: String,
    val start: Long,
    val end: Long,
    val allDay: Boolean,
    val description: String? = null,
    val location: String? = null,
    val free: Boolean = false,
    /** The guests to write; null leaves the event's guests as they are. */
    val guests: List<Guest>? = null,
    /** One of Google's 11 event colours ("1".."11"); null: the calendar's colour. */
    val colorId: String? = null,
    /** RRULE/EXDATE/RDATE lines of a new repeating event (from a calendar file or link). */
    val recurrence: List<String> = emptyList(),
    /** Another repeat for an event that exists ([EventRepeat]), "none" included; null leaves it as it is. */
    val repeat: EventRepeat.Rule? = null,
    /** The time zone the event is planned in; null: this device's for a new event, the one it has for another. */
    val timeZone: String? = null,
    /** The event's Planner project and own colour ([EventStyle]); null leaves them as they are. */
    val style: EventStyle.Choice? = null,
    /** Out of office, focus time or a working location ([StatusEvents]): its type; null for an event. */
    val statusType: String? = null,
    val status: StatusEvents.Settings = StatusEvents.Settings(),
    /** The event's own reminders or the calendar's defaults ([EventReminders]); null leaves them as they are. */
    val reminders: EventReminders.Choice? = null,
    /** More of Google's options ([EventExtras]); null leaves them as they are, a JsonNull [conference] takes the call away. */
    val visibility: String? = null,
    val conference: JsonElement? = null,
    val rights: GuestRights? = null,
    val attachments: List<Attachment>? = null,
)

/** Google Calendar v3 (spec section 2). */
class GoogleCalendarClient(
    private val caller: ServiceCaller,
    private val base: String = BASE,
    /** The last answer per events list, shared by every account's client ([events]). */
    private val lists: EventLists = EventLists(),
) {
    /** The same client for another account of the service (null = the default account). */
    fun account(acct: String?): GoogleCalendarClient = GoogleCalendarClient(caller.forAccount(acct), base, lists)

    suspend fun calendars(): List<CalendarInfo> {
        val out = mutableListOf<CalendarInfo>()
        var page: String? = null
        var n = 0
        do {
            val url = "$base/users/me/calendarList?maxResults=250" + (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val r = caller.obj("GET", url)
            r.a("items").forEach { (it as? JsonObject)?.let(::parseCalendar)?.let(out::add) }
            page = r.s("nextPageToken")
        } while (page != null && ++n < 5)
        return withBirthdays(out)
    }

    /** Writes a calendar's colour to the account's calendar list (what Google Calendar shows). */
    suspend fun setCalendarColor(calendarId: String, color: String): CalendarInfo? =
        parseCalendar(caller.obj("PATCH", "$base/users/me/calendarList/${enc(calendarId)}?colorRgbFormat=true", colorBody(color)))

    suspend fun events(calendarId: String, from: Long, to: Long, zone: ZoneId): List<CalEvent> {
        val out = mutableListOf<CalEvent>()
        var page: String? = null
        var n = 0
        // The same list asked again: Google answers 304 when nothing in it changed (its etag), and
        // the events read last time are used as they are. Nothing is downloaded or read again, and
        // nothing can be out of date: any change gives the list a new etag.
        val key = "${caller.account}|$calendarId|${zone.id}|$from|$to"
        val kept = lists.get(key)
        do {
            val url = "${eventsUrl(calendarId)}?singleEvents=true&orderBy=startTime&maxResults=2500" +
                "&timeMin=${enc(Dates.offsetIso(from, zone))}&timeMax=${enc(Dates.offsetIso(to, zone))}" +
                (if (isBirthdays(calendarId)) listOf(BIRTHDAY) else EVENT_TYPES).joinToString("") { "&eventTypes=$it" } +
                (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val r = if (page == null && kept != null) {
                try {
                    caller.withHeaders(mapOf("If-None-Match" to kept.etag)).obj("GET", url)
                } catch (e: ApiException) {
                    if (e.code == 304) return kept.events
                    throw e
                }
            } else {
                caller.obj("GET", url)
            }
            // A list on one page is kept with its etag (a longer one is read whole every time).
            if (page == null) {
                val etag = r.s("etag")
                if (etag != null && r.s("nextPageToken") == null) {
                    val events = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        r.a("items").mapNotNull { item -> (item as? JsonObject)?.let { parseEvent(calendarId, it, zone) } }
                    }
                    lists.put(key, EventLists.Entry(etag, events))
                    return events
                }
                lists.remove(key)
            }
            // Up to 2500 events per page: read off the thread that draws the screen.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                r.a("items").forEach { item -> (item as? JsonObject)?.let { parseEvent(calendarId, it, zone) }?.let(out::add) }
            }
            page = r.s("nextPageToken")
        } while (page != null && ++n < 8)
        return out
    }

    private fun eventsUrl(calendarId: String) = "$base/calendars/${enc(sourceCalendar(calendarId))}/events"

    /** One event, or null when it was deleted (404/410 or status cancelled). */
    suspend fun event(calendarId: String, eventId: String, zone: ZoneId): CalEvent? = try {
        val o = caller.obj("GET", "${eventsUrl(calendarId)}/${enc(eventId)}")
        // A birthday asked as an ordinary event of the primary calendar (or the other way round) is not one.
        if (isBirthdays(calendarId) != (o.s("eventType") == BIRTHDAY)) null else parseEvent(calendarId, o, zone)
    } catch (e: ApiException) {
        if (e.notFound) null else throw e
    }

    /** Inserts an event; [sendUpdates] is "all" only when the user chose to email the guests. */
    /** [extra]: more fields for the body (the event's project and colour, [EventStyle.newFields]). */
    suspend fun insert(calendarId: String, draft: EventDraft, zone: ZoneId, sendUpdates: String = "none", extra: Map<String, JsonElement> = emptyMap()): CalEvent? =
        parseEvent(calendarId, caller.obj("POST", "$base/calendars/${enc(calendarId)}/events?sendUpdates=${enc(sendUpdates)}$KNOWS", JsonObject(body(draft, zone) + extra)), zone)

    /** Patches the given fields. [sendUpdates] is "none" unless the user chose to notify guests. */
    suspend fun patch(calendarId: String, eventId: String, fields: JsonObject, zone: ZoneId, sendUpdates: String = "none"): CalEvent? =
        parseEvent(
            calendarId,
            caller.obj("PATCH", "$base/calendars/${enc(calendarId)}/events/${enc(eventId)}?sendUpdates=${enc(sendUpdates)}$KNOWS", patchTimes(fields)).also {
                // Google answers a write of a deleted event as if it went well.
                if (it.s("status") == "cancelled" && "status" !in fields) throw ApiException(Service.GOOGLE, 410, GONE)
            },
            zone,
        )

    /** The event as Google holds it (for a series master or an RSVP). */
    suspend fun raw(calendarId: String, eventId: String): JsonObject =
        caller.obj("GET", "$base/calendars/${enc(calendarId)}/events/${enc(eventId)}")

    /** Inserts a raw event body (the second half of a split series, a copy in another account). */
    suspend fun insertRaw(calendarId: String, body: JsonObject, zone: ZoneId, sendUpdates: String = "none"): CalEvent? =
        parseEvent(
            calendarId,
            caller.obj("POST", "$base/calendars/${enc(calendarId)}/events?sendUpdates=${enc(sendUpdates)}$KNOWS", body),
            zone,
        )

    /**
     * When every occurrence of the series [eventId] starts as the series has it (deleted ones
     * included, a moved one at its own place), or null when there are more than could be read.
     */
    suspend fun instanceStarts(calendarId: String, eventId: String, zone: ZoneId): List<Long>? {
        val out = mutableListOf<Long>()
        var page: String? = null
        var n = 0
        do {
            val url = "$base/calendars/${enc(calendarId)}/events/${enc(eventId)}/instances?showDeleted=true&maxResults=250" +
                (page?.let { "&pageToken=${enc(it)}" } ?: "")
            val r = caller.obj("GET", url)
            r.a("items").forEach { item -> (item as? JsonObject)?.let { originalStart(it, zone) }?.let(out::add) }
            page = r.s("nextPageToken")
        } while (page != null && ++n < 8)
        return if (page == null) out else null
    }

    /**
     * The series [eventId] and its occurrences up to [until] (deleted ones included, and five weeks
     * more for one that was moved ahead), as Google sends them; null when it is gone or starts
     * later. Fails when Google doesn't give them all.
     */
    suspend fun history(calendarId: String, eventId: String, until: Long, zone: ZoneId): SeriesHistory? {
        val series = try {
            raw(calendarId, eventId)
        } catch (e: ApiException) {
            if (e.notFound) return null
            throw e
        }
        val start = series.o("start").s("dateTime")?.let { Dates.parse(it, zone) }
        if (series.s("status") == "cancelled" || series.a("recurrence").isEmpty() || start == null || start >= until) return null
        val url = "$base/calendars/${enc(calendarId)}/events/${enc(eventId)}/instances?showDeleted=true&maxResults=2500&timeMax=${enc(Dates.offsetIso(until + 35 * Dates.DAY, zone))}"
        val items = mutableListOf<JsonElement>()
        var page: String? = null
        var n = 0
        do {
            if (n++ == 20) throw IllegalStateException("too many occurrences")
            val r = caller.obj("GET", url + page?.let { "&pageToken=${enc(it)}" }.orEmpty())
            items += r.a("items")
            page = r.s("nextPageToken")
        } while (page != null)
        return SeriesHistory(series, items.mapNotNull { it as? JsonObject })
    }

    /**
     * Where a series' occurrences that were deleted one by one stood, up to five years ahead. Fails
     * when Google doesn't say: a change of the series without them would bring those days back.
     */
    suspend fun skipped(calendarId: String, eventId: String, zone: ZoneId, now: Long = System.currentTimeMillis()): List<Long> {
        val until = enc(Dates.offsetIso(now + 5 * 365 * 24 * Dates.HOUR, zone))
        val url = "$base/calendars/${enc(calendarId)}/events/${enc(eventId)}/instances?showDeleted=true&maxResults=2500&timeMax=$until&fields=${enc("nextPageToken,items(status,originalStartTime)")}"
        val items = mutableListOf<JsonElement>()
        var page: String? = null
        var n = 0
        do {
            val r = caller.obj("GET", url + page?.let { "&pageToken=${enc(it)}" }.orEmpty())
            items += r.a("items")
            page = r.s("nextPageToken")
        } while (page != null && ++n < 20)
        return items.mapNotNull { it as? JsonObject }.filter { it.s("status") == "cancelled" && it.o("originalStartTime") != null }.mapNotNull { originalStart(it, zone) }
    }

    /**
     * Answers an invitation: only your own responseStatus changes; Google tells the organizer (sendUpdates=all).
     * Offline, or while a change of the event waits ([waits]), it starts from the guests [shown] and waits in the queue.
     */
    suspend fun respond(calendarId: String, eventId: String, response: String, zone: ZoneId, shown: List<JsonElement>, waits: Boolean): CalEvent? {
        val attendees = if (waits) shown else try {
            raw(calendarId, eventId).a("attendees")
        } catch (e: ApiException) {
            if (!e.offline) throw e
            shown
        }
        val body = JsonObject(mapOf("attendees" to withResponse(attendees, response)))
        return patch(calendarId, eventId, body, zone, "all")
    }

    /** Moves an event to another calendar of the same Google account (its id stays). */
    suspend fun move(calendarId: String, eventId: String, destination: String, zone: ZoneId): CalEvent? =
        parseEvent(destination, caller.obj("POST", "$base/calendars/${enc(calendarId)}/events/${enc(eventId)}/move?destination=${enc(destination)}&sendUpdates=none"), zone)

    suspend fun delete(calendarId: String, eventId: String, sendUpdates: String = "none") {
        try {
            caller.call("DELETE", "$base/calendars/${enc(calendarId)}/events/${enc(eventId)}?sendUpdates=${enc(sendUpdates)}")
        } catch (e: ApiException) {
            if (!e.notFound) throw e
        }
    }

    /**
     * Asks Google to tell [address] (the Planner server) whenever the events of [calendarId]
     * change, until [expiration] (Google may end it sooner). Answers the channel's resource id and expiration.
     */
    suspend fun watch(calendarId: String, channelId: String, address: String, token: String, expiration: Long): Pair<String?, Long?> {
        val body = jsonOf("id" to channelId, "type" to "web_hook", "address" to address, "token" to token, "expiration" to expiration.toString())
        val r = caller.obj("POST", "$base/calendars/${enc(calendarId)}/events/watch", body)
        return r.s("resourceId") to r.l("expiration")
    }

    /** Ends a channel made with [watch]; one that is gone already is fine. */
    suspend fun stopChannel(channelId: String, resourceId: String) {
        try {
            caller.call("POST", "$base/channels/stop", jsonOf("id" to channelId, "resourceId" to resourceId))
        } catch (e: ApiException) {
            if (!e.notFound) throw e
        }
    }

    companion object {
        /** The message of [patch] when the event was deleted elsewhere. */
        const val GONE = "event gone"

        /**
         * Google takes a video call and attachments only from an app that says it knows them, also on a
         * change (one without them leaves them as they are).
         */
        private const val KNOWS = "&conferenceDataVersion=1&supportsAttachments=true"
        const val BASE = "https://www.googleapis.com/calendar/v3"
        val EVENT_TYPES = listOf("default", "outOfOffice", "focusTime", "workingLocation", "fromGmail")

        /**
         * Google's birthdays (eventType "birthday") live in each account's primary calendar. Planner
         * shows them as a calendar of their own, read only, whose id is the primary calendar's id
         * with this ending. Windows: lib/google.js BIRTHDAYS.
         */
        const val BIRTHDAYS = "#birthdays"
        const val BIRTHDAY = "birthday"
        const val BIRTHDAY_COLOR = "#33B679"

        fun isBirthdays(calendarId: String) = calendarId.endsWith(BIRTHDAYS)

        /** The Google calendar a (birthdays) calendar id is read from. */
        fun sourceCalendar(calendarId: String) = if (isBirthdays(calendarId)) calendarId.removeSuffix(BIRTHDAYS) else calendarId

        /** [list] with the birthdays calendar after its own primary calendar; none without one. */
        fun withBirthdays(list: List<CalendarInfo>): List<CalendarInfo> = list.flatMap { c ->
            if (c.primary && c.accessRole == "owner") {
                listOf(c, CalendarInfo(id = c.id + BIRTHDAYS, name = c.name, color = BIRTHDAY_COLOR, accessRole = "reader", acct = c.acct, birthdays = true))
            } else {
                listOf(c)
            }
        }

        private fun enc(v: String) = URLEncoder.encode(v, "UTF-8")

        /**
         * What the event dialog changed, as Google fields: only those, so a change made elsewhere
         * (in Google Calendar, on another device) since the event was loaded is not written back.
         */
        fun changedFields(e: CalEvent, d: EventDraft, zone: ZoneId): LinkedHashMap<String, JsonElement> {
            val out = LinkedHashMap<String, JsonElement>()
            if (d.title != e.title) out["summary"] = JsonPrimitive(d.title)
            val status = StatusEvents.isStatus(e)
            // Another time zone is always written with the times. Else it keeps its own.
            val rezoned = !d.allDay && d.timeZone != null && d.timeZone != EventExtras.zoneOf(e, zone).id
            if (d.start != e.start || d.end != e.end || d.allDay != e.allDay || rezoned) {
                // A status event keeps the times Google takes for it ([StatusEvents.times]).
                val t = if (status) StatusEvents.times(e.eventType, d.start, d.end, d.allDay, zone) else StatusEvents.Times(d.start, d.end, d.allDay)
                val dates = asDates(e, t.allDay)
                out.putAll(times(t.start, t.end, dates, if (dates || status) zone else EventExtras.zone(d.timeZone) ?: EventExtras.zoneOf(e, zone)))
            }
            if (!status) d.location?.takeIf { it != e.location }?.let { out["location"] = JsonPrimitive(it) }
            d.description?.takeIf { it != e.description }?.let { out["description"] = JsonPrimitive(it) }
            // The popups only; the repository adds the e-mail reminders Google has ([EventReminders.others]).
            d.reminders?.takeIf { !EventReminders.same(it.minutes, e.reminders) }?.let { out["reminders"] = EventReminders.body(it.minutes) }
            if (!status) out.putAll(extras(d))
            if (!status && d.free != e.free) out["transparency"] = JsonPrimitive(if (d.free) "transparent" else "opaque")
            if (status && d.statusType != null && d.status != StatusEvents.of(e)) {
                out.putAll(StatusEvents.props(e.eventType, d.status, edit = true))
            }
            return out
        }

        /** The fields of [EventExtras] in [d]. */
        private fun extras(d: EventDraft): Map<String, JsonElement> = buildMap {
            d.visibility?.let { put("visibility", JsonPrimitive(it)) }
            d.conference?.let { put("conferenceData", it) }
            d.rights?.let { putAll(EventExtras.rightsBody(it)) }
            d.attachments?.let { put("attachments", EventExtras.attachmentsBody(it)) }
        }

        /**
         * Whether times for [e] are written as dates: [allDay] shown, unless Google keeps [e] with
         * times from 0:00 to 0:00 ([CalEvent.timedAllDay]); that stays so, also when it is moved.
         */
        fun asDates(e: CalEvent, allDay: Boolean = e.allDay): Boolean = allDay && !e.timedAllDay

        /**
         * [fields] for a PATCH: Google merges `start` and `end` into what the event has, so a timed
         * event made whole-day (or the other way round) would keep its old `dateTime` (or `date`) and
         * Google refuses it ("Invalid start time"). The key not used is sent as null, which clears it.
         */
        fun patchTimes(fields: JsonObject): JsonObject {
            if (fields["start"] !is JsonObject && fields["end"] !is JsonObject) return fields
            fun cleared(t: JsonElement?): JsonElement? {
                val o = t as? JsonObject ?: return t
                return when {
                    o.containsKey("date") && !o.containsKey("dateTime") -> JsonObject(o + ("dateTime" to JsonNull))
                    o.containsKey("dateTime") && !o.containsKey("date") -> JsonObject(o + ("date" to JsonNull))
                    else -> o
                }
            }
            val out = LinkedHashMap<String, JsonElement>(fields)
            for (k in listOf("start", "end")) cleared(fields[k])?.let { out[k] = it }
            return JsonObject(out)
        }

        fun times(start: Long, end: Long, allDay: Boolean, zone: ZoneId): Map<String, JsonElement> =
            if (allDay) {
                val s = Dates.dayOf(start, zone)
                val e = Dates.dayOf(end - 1, zone).plusDays(1).let { if (it <= s) s.plusDays(1) else it }
                mapOf("start" to jsonOf("date" to s.toString()), "end" to jsonOf("date" to e.toString()))
            } else {
                mapOf(
                    "start" to jsonOf("dateTime" to Dates.offsetIso(start, zone), "timeZone" to zone.id),
                    "end" to jsonOf("dateTime" to Dates.offsetIso(end, zone), "timeZone" to zone.id),
                )
            }

        /** The start of an occurrence as its series has it (`originalStartTime`, else its own start). */
        fun originalStart(o: JsonObject, zone: ZoneId): Long? {
            val t = o.o("originalStartTime") ?: o.o("start")
            return Dates.parse(t.s("dateTime") ?: t.s("date"), zone)
        }

        /** The fields a new series takes from the old one: what an edit didn't name stays as it was. */
        private val SERIES_FIELDS = listOf(
            "summary", "description", "location", "transparency", "colorId", "reminders", "visibility", "attendees",
            "conferenceData", "guestsCanModify", "guestsCanInviteOthers", "guestsCanSeeOtherGuests", "attachments", "outOfOfficeProperties", "focusTimeProperties", "workingLocationProperties",
        )

        /**
         * The new series of "this and following": what [master] has (place, guests, colour,
         * reminders, project, linked note, routine, video call, out of office settings) at [times],
         * with the edited [fields] on top. Windows: followingSeriesBody.
         */
        fun followingBody(master: JsonObject, times: Map<String, JsonElement>, fields: JsonObject, recurrence: List<String>): JsonObject {
            val out = LinkedHashMap<String, JsonElement>()
            SERIES_FIELDS.forEach { k -> master[k]?.let { out[k] = it } }
            out.putAll(times)
            out.putAll(fields.filterKeys { it != "extendedProperties" })
            out.values.removeAll { it is JsonNull }
            // An empty value clears a property on an event that exists; a new series simply hasn't got it.
            for (scope in listOf("private", "shared")) {
                val props = LinkedHashMap(master.o("extendedProperties").o(scope).orEmpty() + fields.o("extendedProperties").o(scope).orEmpty())
                props.values.removeAll { (it as? JsonPrimitive)?.content.isNullOrEmpty() }
                if (props.isNotEmpty()) out["extendedProperties"] = JsonObject((out["extendedProperties"] as? JsonObject).orEmpty() + (scope to JsonObject(props)))
            }
            // Google takes out of office, focus time and a working location only with their fixed fields, without guests or place.
            val fixed = StatusEvents.fixed(master.s("eventType").orEmpty())
            if (fixed.isNotEmpty()) {
                listOf("attendees", "location", "reminders", "guestsCanModify", "guestsCanInviteOthers", "guestsCanSeeOtherGuests", "attachments").forEach(out::remove)
                out.putAll(fixed)
            }
            out["recurrence"] = JsonArray(recurrence.map(::JsonPrimitive))
            return JsonObject(out)
        }

        /**
         * The text, guests and settings of [own], one occurrence of the series [master] as Google has it,
         * for the event that is left when the series stops repeating: what was changed on this one alone
         * stays. What it hasn't got is emptied, as the series may have it. Windows: occurrenceBody.
         */
        fun occurrenceBody(master: JsonObject, own: JsonObject, fields: JsonObject): JsonObject {
            val out = LinkedHashMap<String, JsonElement>(followingBody(own, emptyMap(), fields, emptyList()))
            for (k in listOf("summary", "description", "location")) if (k !in out && master.s(k) != null) out[k] = JsonPrimitive("")
            if ("attendees" !in out && master["attendees"] != null) out["attendees"] = JsonArray(emptyList())
            val gone = master.o("extendedProperties").o("private").orEmpty().mapValues { JsonPrimitive("") }
            if (gone.isNotEmpty()) {
                val props = out["extendedProperties"] as? JsonObject
                out["extendedProperties"] = JsonObject(props.orEmpty() + ("private" to JsonObject(gone + props.o("private").orEmpty())))
            }
            // The video call is the series' own, and what kind of event it is can't change.
            if ("conferenceData" !in fields) out.remove("conferenceData")
            for (k in listOf("eventType", "start", "end", "recurrence")) out.remove(k)
            return JsonObject(out)
        }

        fun body(d: EventDraft, zone: ZoneId): JsonObject {
            val m = LinkedHashMap<String, JsonElement>()
            m["summary"] = JsonPrimitive(d.title)
            val type = d.statusType
            // A status event takes the times and fields Google asks of it, and no guests or place.
            val t = if (type != null) StatusEvents.times(type, d.start, d.end, d.allDay, zone) else StatusEvents.Times(d.start, d.end, d.allDay)
            m.putAll(times(t.start, t.end, t.allDay, d.timeZone?.let { ZoneId.of(it) } ?: zone))
            d.description?.let { m["description"] = JsonPrimitive(it) }
            if (type == null) d.location?.let { m["location"] = JsonPrimitive(it) }
            if (type == null) d.reminders?.minutes?.let { m["reminders"] = EventReminders.body(it) }
            m["transparency"] = JsonPrimitive(if (d.free) "transparent" else "opaque")
            if (type == null) d.guests?.takeIf { it.isNotEmpty() }?.let { m["attendees"] = Guests.merge(emptyList(), it) }
            if (type == null) m.putAll(extras(d))
            d.colorId?.let { m["colorId"] = JsonPrimitive(it) }
            if (d.recurrence.isNotEmpty()) m["recurrence"] = JsonArray(d.recurrence.map(::JsonPrimitive))
            if (type != null) {
                m.putAll(StatusEvents.fixed(type))
                m.putAll(StatusEvents.props(type, d.status))
            }
            return JsonObject(m)
        }

        /**
         * Body for a calendar-list colour change. One of Google's 24 calendar colours is written as
         * that colour (its colorId and the old colour the API knows it by), so Google Calendar shows
         * it under its own name; any other colour as it is, with black or white text, whichever
         * reads better (calendarColorBody on Windows).
         */
        fun colorBody(color: String): JsonObject {
            SettingsCodec.CALENDAR_COLORS.firstOrNull { it.color.equals(color, true) }?.let { own ->
                return JsonObject(mapOf(
                    "colorId" to JsonPrimitive(own.id),
                    "backgroundColor" to JsonPrimitive(own.old.lowercase()),
                    // Only black or white: Google answers "Invalid foreground color" to the #1d1d1d of its colour list.
                    "foregroundColor" to JsonPrimitive("#000000"),
                ))
            }
            val hex = color.removePrefix("#").take(6).padEnd(6, '0')
            fun ch(i: Int): Double {
                val c = (hex.substring(i, i + 2).toIntOrNull(16) ?: 0) / 255.0
                return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
            }
            val lum = 0.2126 * ch(0) + 0.7152 * ch(2) + 0.0722 * ch(4)
            return JsonObject(mapOf(
                "backgroundColor" to JsonPrimitive("#" + hex.lowercase()),
                "foregroundColor" to JsonPrimitive(if (lum > 0.179) "#000000" else "#ffffff"),
            ))
        }

        /**
         * The colour Google Calendar shows for a calendar-list colour: for its 24 own colours the
         * API still reports the old, paler ones, so those become the colour Google shows; a colour
         * of your own stays as it is (calendarColorFromGoogle on Windows).
         */
        fun calendarColor(color: String?): String? =
            color?.let { c -> SettingsCodec.CALENDAR_COLORS.firstOrNull { it.old.equals(c, true) }?.color ?: c }

        fun parseCalendar(o: JsonObject): CalendarInfo? {
            val id = o.s("id") ?: return null
            return CalendarInfo(
                id = id,
                name = o.s("summaryOverride") ?: o.s("summary") ?: id,
                color = calendarColor(o.s("backgroundColor")),
                accessRole = o.s("accessRole") ?: "reader",
                primary = o.b("primary") ?: false,
                defaultReminders = popupMinutes(o.a("defaultReminders")),
                dataOwner = o.s("dataOwner"),
                meet = o.o("conferenceProperties")?.takeIf { it.containsKey("allowedConferenceSolutionTypes") }?.a("allowedConferenceSolutionTypes")?.any { (it as? JsonPrimitive)?.content == "hangoutsMeet" } ?: true,
            )
        }

        fun parseEvent(calendarId: String, o: JsonObject, zone: ZoneId): CalEvent? {
            val id = o.s("id") ?: return null
            if (o.s("status") == "cancelled") return null
            val sd = o.o("start").s("date")
            val ed = o.o("end").s("date")
            val dateOnly = sd != null
            val start = if (dateOnly) Dates.parse(sd, zone) else Dates.parse(o.o("start").s("dateTime"), zone)
            start ?: return null
            val end = if (dateOnly) {
                (ed?.let { Dates.parse(it, zone) } ?: Dates.startOfDay(LocalDate.parse(sd).plusDays(1), zone))
            } else {
                Dates.parse(o.o("end").s("dateTime"), zone) ?: (start + Dates.HOUR)
            }
            // 0:00 to 0:00 is shown as all-day too; its times in Google change only when you move it.
            val allDay = dateOnly || Dates.isWholeDays(start, end, zone)
            val attendees = o.a("attendees").mapNotNull { a ->
                val x = a as? JsonObject ?: return@mapNotNull null
                Attendee(
                    email = x.s("email").orEmpty(),
                    name = x.s("displayName"),
                    self = x.b("self") ?: false,
                    resource = x.b("resource") ?: false,
                    organizer = x.b("organizer") ?: false,
                    response = x.s("responseStatus"),
                    optional = x.b("optional") ?: false,
                    comment = x.s("comment"),
                    extra = x.i("additionalGuests") ?: 0,
                )
            }
            val organizer = o.o("organizer")
            val status = StatusEvents.fromGoogle(o)
            return CalEvent(
                calendarId = calendarId,
                id = id,
                title = o.s("summary").orEmpty(),
                description = o.s("description").orEmpty(),
                location = o.s("location").orEmpty(),
                start = start,
                end = maxOf(end, start),
                allDay = allDay,
                timedAllDay = allDay && !dateOnly,
                startDate = sd,
                endDate = ed,
                free = o.s("transparency") == "transparent",
                colorId = o.s("colorId"),
                eventType = o.s("eventType") ?: "default",
                attendees = attendees,
                organizerSelf = organizer == null || organizer.b("self") == true || organizer.s("email") == calendarId,
                htmlLink = o.s("htmlLink"),
                recurring = o.s("recurringEventId") != null,
                reminders = o.o("reminders")?.let { r -> if (r.b("useDefault") != false) null else popupMinutes(r.a("overrides")) },
                recurringEventId = o.s("recurringEventId"),
                originalStart = o.o("originalStartTime")?.let { originalStart(o, zone) },
                joinUrl = QuickActions.joinUrl(
                    o.s("hangoutLink"),
                    o.o("conferenceData").a("entryPoints").mapNotNull { ep ->
                        (ep as? JsonObject)?.takeIf { it.s("entryPointType") == "video" }?.s("uri")
                    },
                ),
                uid = o.s("iCalUID"),
                projectId = o.o("extendedProperties").o("private").s(EventStyle.PROJECT)?.takeIf { it.isNotEmpty() },
                autoColor = o.o("extendedProperties").o("private").s(EventStyle.AUTO_COLOR)?.takeIf { it.isNotEmpty() },
                noteId = MeetingNotes.noteIdOf(o),
                noteTitle = MeetingNotes.noteTitleOf(o),
                autoDecline = status?.autoDecline ?: false,
                declineMessage = status?.declineMessage.orEmpty(),
                declineMode = status?.declineMode,
                chatStatus = status?.chatStatus,
                place = status?.place?.takeIf { o.s("eventType") == StatusEvents.WORK_LOCATION },
                placeLabel = status?.placeLabel.orEmpty(),
                birthdayContact = Birthdays.contactOf(o),
                routineId = o.o("extendedProperties").o("private").s(RoutineEvents.ROUTINE_PROP)?.takeIf { it.isNotEmpty() },
                routineAt = o.o("extendedProperties").o("private").s(RoutineEvents.SERIES_PROP)?.takeIf { it.isNotEmpty() },
                creator = o.o("creator").s("email"),
                timeZone = if (dateOnly) null else o.o("start").s("timeZone"),
                visibility = EventExtras.visibility(o.s("visibility")),
                conference = o.o("conferenceData"),
                rights = EventExtras.rights(o),
                attachments = EventExtras.attachments(o),
                recurrence = EventRepeat.linesOf(o),
            )
        }

        /**
         * [e] as Google writes it (the fields [parseEvent] reads), for the answer to a change made
         * offline: parseEvent(rawEvent(e)) gives [e] back.
         */
        fun rawEvent(e: CalEvent, zone: ZoneId): JsonObject {
            val m = LinkedHashMap<String, JsonElement>()
            m["id"] = JsonPrimitive(e.id)
            m["status"] = JsonPrimitive("confirmed")
            m["summary"] = JsonPrimitive(e.title)
            if (e.description.isNotEmpty()) m["description"] = JsonPrimitive(e.description)
            if (e.location.isNotEmpty()) m["location"] = JsonPrimitive(e.location)
            if (asDates(e)) {
                val sd = e.startDate ?: Dates.dayOf(e.start, zone).toString()
                m["start"] = jsonOf("date" to sd)
                m["end"] = jsonOf("date" to (e.endDate ?: Dates.dayOf(e.end, zone).toString()))
            } else {
                val own = EventExtras.zoneOf(e, zone)
                fun at(ms: Long) = JsonObject(listOfNotNull("dateTime" to JsonPrimitive(Dates.offsetIso(ms, own)), e.timeZone?.let { "timeZone" to JsonPrimitive(it) }).toMap())
                m["start"] = at(e.start)
                m["end"] = at(e.end)
            }
            m["transparency"] = JsonPrimitive(if (e.free) "transparent" else "opaque")
            e.colorId?.let { m["colorId"] = JsonPrimitive(it) }
            if (e.projectId != null || e.autoColor != null || e.noteId != null || e.routineId != null) {
                val priv = LinkedHashMap<String, JsonElement>()
                e.routineId?.let { priv[RoutineEvents.ROUTINE_PROP] = JsonPrimitive(it) }
                e.routineAt?.let { priv[RoutineEvents.SERIES_PROP] = JsonPrimitive(it) }
                e.projectId?.let { priv[EventStyle.PROJECT] = JsonPrimitive(it) }
                e.autoColor?.let { priv[EventStyle.AUTO_COLOR] = JsonPrimitive(it) }
                e.noteId?.let {
                    priv[MeetingNotes.NOTE] = JsonPrimitive(it)
                    priv[MeetingNotes.NOTE_TITLE] = JsonPrimitive(e.noteTitle.orEmpty())
                }
                m["extendedProperties"] = JsonObject(mapOf("private" to JsonObject(priv)))
            }
            e.creator?.let { m["creator"] = jsonOf("email" to it) }
            m["eventType"] = JsonPrimitive(e.eventType)
            m.putAll(StatusEvents.props(e.eventType, StatusEvents.of(e)))
            if (e.attendees.isNotEmpty()) {
                m["attendees"] = JsonArray(
                    e.attendees.map { a ->
                        val x = LinkedHashMap<String, JsonElement>()
                        x["email"] = JsonPrimitive(a.email)
                        a.name?.let { x["displayName"] = JsonPrimitive(it) }
                        if (a.self) x["self"] = JsonPrimitive(true)
                        if (a.resource) x["resource"] = JsonPrimitive(true)
                        if (a.organizer) x["organizer"] = JsonPrimitive(true)
                        if (a.optional) x["optional"] = JsonPrimitive(true)
                        a.response?.let { x["responseStatus"] = JsonPrimitive(it) }
                        a.comment?.let { x["comment"] = JsonPrimitive(it) }
                        if (a.extra > 0) x["additionalGuests"] = JsonPrimitive(a.extra)
                        JsonObject(x)
                    },
                )
            }
            m["organizer"] = jsonOf("self" to e.organizerSelf)
            e.htmlLink?.let { m["htmlLink"] = JsonPrimitive(it) }
            if (e.recurrence.isNotEmpty()) m["recurrence"] = JsonArray(e.recurrence.map(::JsonPrimitive))
            e.recurringEventId?.let { m["recurringEventId"] = JsonPrimitive(it) }
            e.originalStart?.let { m["originalStartTime"] = jsonOf("dateTime" to Dates.offsetIso(it, zone)) }
            m["reminders"] = e.reminders?.let { r ->
                jsonOf("useDefault" to false, "overrides" to r.map { mapOf("method" to "popup", "minutes" to it) })
            } ?: jsonOf("useDefault" to true)
            if (e.visibility != EventExtras.DEFAULT) m["visibility"] = JsonPrimitive(e.visibility)
            e.conference?.let { m["conferenceData"] = it }
            if (e.rights != GuestRights()) m.putAll(EventExtras.rightsBody(e.rights))
            if (e.attachments.isNotEmpty()) m["attachments"] = EventExtras.attachmentsBody(e.attachments)
            e.joinUrl?.let { m["hangoutLink"] = JsonPrimitive(it) }
            e.uid?.let { m["iCalUID"] = JsonPrimitive(it) }
            return JsonObject(m)
        }

        private fun popupMinutes(list: List<JsonElement>): List<Int> = list.mapNotNull { r ->
            val x = r as? JsonObject ?: return@mapNotNull null
            if (x.s("method") != "popup") null else x.i("minutes")
        }.distinct()

        /** The attendees list with only your own response changed (an RSVP). */
        fun withResponse(attendees: List<JsonElement>, response: String): JsonArray = JsonArray(
            attendees.map { a ->
                val x = a as? JsonObject ?: return@map a
                if (x.b("self") == true) JsonObject(x + ("responseStatus" to JsonPrimitive(response))) else x
            },
        )

        /** Google's fixed event colours (colorId 1-11). */
        val EVENT_COLORS = mapOf(
            "1" to "#7986CB", "2" to "#33B679", "3" to "#8E24AA", "4" to "#E67C73", "5" to "#F6BF26", "6" to "#F4511E",
            "7" to "#039BE5", "8" to "#616161", "9" to "#3F51B5", "10" to "#0B8043", "11" to "#D50000",
        )

        /**
         * The event colour (colorId) nearest to a project colour "#RRGGBB", or null: a slot in
         * Google Calendar gets its project's colour as near as Google allows (nearestEventColor on Windows).
         */
        fun nearestColor(hex: String?): String? {
            fun rgb(h: String?): IntArray? {
                val m = Regex("^#?([0-9a-fA-F]{6})$").find(h ?: return null) ?: return null
                val v = m.groupValues[1]
                return intArrayOf(v.substring(0, 2).toInt(16), v.substring(2, 4).toInt(16), v.substring(4, 6).toInt(16))
            }
            val want = rgb(hex) ?: return null
            return EVENT_COLORS.minByOrNull { (_, c) ->
                val o = rgb(c)!!
                val rm = (want[0] + o[0]) / 2.0
                (2 + rm / 256) * sq(want[0] - o[0]) + 4.0 * sq(want[1] - o[1]) + (2 + (255 - rm) / 256) * sq(want[2] - o[2])
            }?.key
        }

        private fun sq(x: Int) = (x * x).toDouble()
    }
}

/**
 * The last answer of each events list ([GoogleCalendarClient.events]): its etag and the events read
 * from it, for the last [MAX] lists asked. Kept in memory only.
 */
class EventLists {
    class Entry(val etag: String, val events: List<CalEvent>)

    private val map = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean = size > MAX
    }

    @Synchronized fun get(key: String): Entry? = map[key]

    @Synchronized fun put(key: String, entry: Entry) {
        map[key] = entry
    }

    @Synchronized fun remove(key: String) {
        map.remove(key)
    }

    /** Everything forgotten (a sign-out). */
    @Synchronized fun clear() = map.clear()

    private companion object {
        const val MAX = 128
    }
}
