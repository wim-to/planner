package to.wim.planner.data.model

import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Google Tasks times: the same cases as Windows' gtasktimes.test.js. */
class GtaskTimesTest {
    private val zone = ZoneId.of("Europe/Brussels")

    private fun at(y: Int, m: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, m, d, h, mi).atZone(zone).toEpochSecond()

    private val times = mapOf(
        "pub1" to GttEntry("pub1", raw = "r1", title = "Bellen", date = "2026-12-05", time = "14:30", at = at(2026, 12, 5, 14, 30)),
        "occ1" to GttEntry("occ1", raw = "o1", title = "Afval", date = "2026-12-06", time = "20:00", at = at(2026, 12, 6, 20, 0), recurring = true, series = "S"),
        "occ2" to GttEntry("occ2", raw = "o2", title = "Afval", date = "2026-12-13", time = "20:00", at = at(2026, 12, 13, 20, 0), recurring = true, series = "S"),
        "done" to GttEntry("done", raw = "d1", title = "Klaar", date = "2026-12-01", time = "08:00", at = 1, done = true),
    )

    private fun task(id: String, title: String, kind: SourceKind = SourceKind.GTASKS, planWhere: String? = TaskDates.PLANNER, deadline: String? = null) =
        Task(id = (if (kind == SourceKind.GTASKS) "gtasks:" else "cu:") + id, kind = kind, url = "", projectId = "p", sourceKey = "k", title = title, planWhere = planWhere, deadline = deadline, deadlineFull = deadline)

    @Test
    fun `cleanToken accepts the cookie as copied from the browser`() {
        assertEquals("oauth2_4/abc", GtaskTimes.cleanToken("  oauth2_4/abc  "))
        assertEquals("oauth2_4/abc", GtaskTimes.cleanToken("oauth_token=oauth2_4/abc"))
        assertEquals("oauth2_4/abc", GtaskTimes.cleanToken("\"oauth2_4/a\nbc\""))
        assertEquals("oauth2_4/abc", GtaskTimes.cleanToken("'oauth2_4/abc'"))
        assertEquals("", GtaskTimes.cleanToken(null))
    }

    @Test
    fun `errorKey names every server answer`() {
        assertEquals(GttError.REFUSED, GtaskTimes.errorKey("refused", 422))
        assertEquals(GttError.OTHER_ACCOUNT, GtaskTimes.errorKey("other_account", 403))
        assertEquals(GttError.EXPIRED, GtaskTimes.errorKey(null, 410))
        assertEquals(GttError.EXPIRED, GtaskTimes.errorKey("expired", 400))
        assertEquals(GttError.UNREACHABLE, GtaskTimes.errorKey("unreachable", 502))
        assertEquals(GttError.INVALID, GtaskTimes.errorKey("invalid_request", 400))
        assertEquals(GttError.SERIES, GtaskTimes.errorKey("series_changed", 502))
        assertEquals(GttError.UNKNOWN, GtaskTimes.errorKey("unknown_outcome", 502))
        assertEquals(GttError.OTHER, GtaskTimes.errorKey(null, 0))
    }

    @Test
    fun `the server's answer is read`() {
        val o = PlannerJson.parseToJsonElement(
            """{"connected":true,"email":"me@gmail.com","tasks":{"a":{"raw":"r","title":"T","list":"L","date":"2026-12-05","time":"09:15","tz":"Europe/Brussels","at":1780000000,"done":false,"recurring":true,"series":"S"},"b":{"date":null,"time":null,"at":null}}}""",
        ).jsonObject
        val st = GtaskTimes.stateOf(o)
        assertTrue(st.connected)
        assertEquals("me@gmail.com", st.email)
        assertEquals(GttEntry("a", "r", "T", "L", "2026-12-05", "09:15", "Europe/Brussels", 1780000000, false, true, "S"), st.tasks["a"])
        assertEquals(GttEntry("b"), st.tasks["b"])
        assertFalse(GtaskTimes.stateOf(PlannerJson.parseToJsonElement("""{"connected":false}""").jsonObject).connected)
    }

    @Test
    fun `googleEntry - by id in either form on any day, else by title and day`() {
        val index = GtaskTimes.index(times)
        assertEquals("14:30", GtaskTimes.googleEntry(index, task("pub1", "x"), "2026-12-05")?.time)
        assertEquals("14:30", GtaskTimes.googleEntry(index, task("r1", "x"), "2026-12-05")?.time)
        assertEquals("o2", GtaskTimes.googleEntry(index, task("api-id", "Afval"), "2026-12-13")?.raw)
        assertEquals("14:30", GtaskTimes.googleEntry(index, task("pub1", "Bellen"), null)?.time)
        assertNull(GtaskTimes.googleEntry(index, task("api-id", "Afval"), null))
        assertNull(GtaskTimes.googleEntry(index, task("d1", "Klaar"), "2026-12-01"))
        assertNull(GtaskTimes.googleEntry(index, task("pub1", "Bellen", SourceKind.CLICKUP), "2026-12-05"))
        assertNull(GtaskTimes.googleEntry(null, task("pub1", "Bellen"), "2026-12-05"))
    }

    @Test
    fun `withGoogleTime - Google's time goes to the planning for an hour, Google's deadline to the deadline`() {
        val withDeadline = times + ("nodate" to GttEntry("nodate", raw = "n1", title = "Ooit", deadline = "2026-12-20")) +
            ("pub1" to times.getValue("pub1").copy(deadline = "2026-12-09"))
        val index = GtaskTimes.index(withDeadline)
        val service = task("api", "Afval", planWhere = TaskDates.SERVICE).copy(serviceDate = "2026-12-06", ps = "2026-12-06")
        val planned = GtaskTimes.withGoogleTime(service, index, zone)
        assertEquals("2026-12-06T20:00:00+01:00", planned.ps)
        assertEquals("2026-12-06T21:00:00+01:00", planned.pe)
        assertTrue(planned.gRecurring)
        assertEquals("20:00", planned.gTime)
        assertNull(planned.deadline)
        val once = task("pub1", "Bellen", planWhere = TaskDates.SERVICE).copy(serviceDate = "2026-12-05", ps = "2026-12-05")
        val timed = GtaskTimes.withGoogleTime(once, index, zone)
        assertEquals("2026-12-05T14:30:00+01:00", timed.ps)
        assertEquals("2026-12-05T15:30:00+01:00", timed.pe)
        assertEquals("2026-12-09", timed.deadline)
        assertEquals("2026-12-09", timed.deadlineFull)
        assertFalse(timed.gRecurring)
        assertEquals(timed, GtaskTimes.withGoogleTime(timed, index, zone))
        // No date in Google: the deadline still comes through, the planning stays empty.
        val undated = GtaskTimes.withGoogleTime(task("n1", "Ooit", planWhere = TaskDates.SERVICE), index, zone)
        assertEquals("2026-12-20", undated.deadline)
        assertNull(undated.ps)
        // Planner's day differs from Google's (just moved): the deadline, not Google's old time.
        val moved = GtaskTimes.withGoogleTime(once.copy(serviceDate = "2026-12-07", ps = "2026-12-07"), index, zone)
        assertEquals("2026-12-07", moved.ps)
        assertEquals("2026-12-09", moved.deadline)
        val plain = task("zz", "Nothing", planWhere = TaskDates.SERVICE).copy(serviceDate = "2026-12-05")
        assertSame(plain, GtaskTimes.withGoogleTime(plain, index, zone))
    }

    @Test
    fun `planAccess and deadlineAccess - what the service can't hold is read-only`() {
        val index = GtaskTimes.index(times)
        val all = GtaskTimes.Access.ALL
        val day = GtaskTimes.Access.DAY
        val none = GtaskTimes.Access.NONE
        val service = task("pub1", "Bellen", planWhere = TaskDates.SERVICE)
        val planner = task("pub1", "Bellen", planWhere = TaskDates.PLANNER)
        assertEquals(all, GtaskTimes.planAccess(task("n", "N", SourceKind.NOTION, planWhere = TaskDates.NOTION).copy(planProp = "Gepland")))
        assertEquals(none, GtaskTimes.planAccess(task("n", "N", SourceKind.NOTION, planWhere = TaskDates.NOTION)))
        assertEquals(all, GtaskTimes.planAccess(task("n", "N", SourceKind.NOTION, planWhere = TaskDates.PLANNER)))
        assertEquals(all, GtaskTimes.planAccess(task("c", "C", SourceKind.CLICKUP, planWhere = TaskDates.SERVICE)))
        assertEquals(all, GtaskTimes.planAccess(planner))
        assertEquals(all, GtaskTimes.planAccess(planner.copy(gOnly = true)))
        // Google's date as the planning: a time only through Google Tasks times.
        assertEquals(day, GtaskTimes.planAccess(service))
        assertEquals(all, GtaskTimes.planAccess(service, true, index))
        assertEquals(day, GtaskTimes.planAccess(task("unknown", "X", planWhere = TaskDates.SERVICE), true, index))
        assertEquals(none, GtaskTimes.planAccess(service.copy(gRecurring = true), true, index))
        assertEquals(none, GtaskTimes.planAccess(service.copy(gOnly = true), true, index))
        // Google's own deadline as the planning: a day, only through Google Tasks times.
        assertEquals(none, GtaskTimes.planAccess(service.copy(planField = TaskDates.DEADLINE_FIELD)))
        assertEquals(day, GtaskTimes.planAccess(service.copy(planField = TaskDates.DEADLINE_FIELD), true, index))
        assertEquals(none, GtaskTimes.planAccess(null))
        assertEquals(all, GtaskTimes.deadlineAccess(task("c", "C", SourceKind.CLICKUP)))
        // Google's deadline is written (a day) only through Google Tasks times.
        assertEquals(none, GtaskTimes.deadlineAccess(service))
        assertEquals(day, GtaskTimes.deadlineAccess(service, true, index))
        assertEquals(day, GtaskTimes.deadlineAccess(planner, true, index))
        assertEquals(none, GtaskTimes.deadlineAccess(service, false, index))
        assertEquals(none, GtaskTimes.deadlineAccess(task("unknown", "X"), true, index))
        assertEquals(none, GtaskTimes.deadlineAccess(service.copy(gRecurring = true), true, index))
        assertEquals(none, GtaskTimes.deadlineAccess(null))
        // No planning or deadline at all, kept in Planner, or Google's date as the deadline (2026-12-28).
        assertEquals(none, GtaskTimes.planAccess(task("c", "C", SourceKind.CLICKUP, planWhere = TaskDates.NONE)))
        assertEquals(none, GtaskTimes.deadlineAccess(task("c", "C", SourceKind.CLICKUP).copy(dueWhere = TaskDates.NONE)))
        assertEquals(all, GtaskTimes.deadlineAccess(service.copy(dueWhere = TaskDates.PLANNER, gOnly = true)))
        val onDate = planner.copy(dueWhere = TaskDates.SERVICE, dueField = TaskDates.DATE)
        assertEquals(day, GtaskTimes.deadlineAccess(onDate))
        assertEquals(all, GtaskTimes.deadlineAccess(onDate, true, index))
        assertEquals(none, GtaskTimes.deadlineAccess(onDate.copy(gRecurring = true), true, index))
    }

    @Test
    fun `startOnly - a task planned in its service's one date shows no end`() {
        assertTrue(GtaskTimes.startOnly(task("a", "A", planWhere = TaskDates.SERVICE)))
        assertTrue(GtaskTimes.startOnly(task("a", "A", SourceKind.CLICKUP, planWhere = TaskDates.SERVICE)))
        assertFalse(GtaskTimes.startOnly(task("a", "A", planWhere = TaskDates.PLANNER)))
        assertFalse(GtaskTimes.startOnly(null))
    }

    @Test
    fun `Google's time goes to the deadline when its date is that, a planning kept in Planner stays`() {
        val at = java.time.ZonedDateTime.of(2026, 12, 5, 14, 30, 0, 0, zone).toEpochSecond()
        val index = GtaskTimes.index(mapOf("x1" to GttEntry("x1", title = "Bellen", date = "2026-12-05", time = "14:30", at = at, deadline = "2026-12-20")))
        val own = PlanningDoc(plans = mapOf("x1" to PlanValues("2026-12-01", null)))
        val t = TaskDates.withModel(task("x1", "Bellen", deadline = "2026-12-05"), DateModel(TaskDates.PLANNER, null, TaskDates.SERVICE, "date"), own)
        val timed = GtaskTimes.withGoogleTime(t, index, zone)
        assertEquals(listOf("2026-12-01", "2026-12-05", "2026-12-05T14:30:00+01:00", "14:30"), listOf(timed.ps, timed.deadline, timed.deadlineFull, timed.gTime))
        // The two the other way round: Google's own deadline is the planning, a day.
        val swapped = GtaskTimes.withGoogleTime(TaskDates.withModel(task("x1", "Bellen", deadline = "2026-12-05"), DateModel(TaskDates.SERVICE, "deadline", TaskDates.SERVICE, "date"), own), index, zone)
        assertEquals(listOf("2026-12-20", null, "2026-12-05"), listOf(swapped.ps, swapped.pe, swapped.deadline))
        assertNull(GtaskTimes.reapply(swapped, null, zone).ps)
        val back = GtaskTimes.reapply(timed, null, zone)
        assertEquals(listOf("2026-12-01", "2026-12-05", null), listOf(back.ps, back.deadlineFull, back.gTime))
    }

    @Test
    fun `reapply goes back to Google's day without an index`() {
        val index = GtaskTimes.index(times + ("pub1" to times.getValue("pub1").copy(deadline = "2026-12-09")))
        val service = task("pub1", "Bellen", planWhere = TaskDates.SERVICE).copy(serviceDate = "2026-12-05")
        val timed = GtaskTimes.reapply(service, index, zone)
        assertEquals("2026-12-05T14:30:00+01:00", timed.ps)
        assertEquals("2026-12-09", timed.deadline)
        val back = GtaskTimes.reapply(timed, null, zone)
        assertEquals("2026-12-05", back.ps)
        assertNull(back.pe)
        assertNull(back.gTime)
        assertNull(back.deadline)
        assertFalse(back.gRecurring)
        // Other tasks stay as they are.
        val cu = task("pub1", "Bellen", SourceKind.CLICKUP)
        assertSame(cu, GtaskTimes.reapply(cu, index, zone))
    }

    @Test
    fun `a written time replaces Google's old one for the next match`() {
        val st = GttState(connected = true, tasks = times)
        val t = task("pub1", "Bellen", planWhere = TaskDates.SERVICE).copy(serviceDate = "2026-12-05")
        val ms = at(2026, 12, 7, 9, 0) * 1000
        val next = GtaskTimes.written(st, t, "2026-12-07", "09:00", ms)
        assertEquals(GttEntry("pub1", raw = "r1", title = "Bellen", date = "2026-12-07", time = "09:00", at = ms / 1000), next.tasks["pub1"])
        val moved = GtaskTimes.reapply(t.copy(serviceDate = "2026-12-07"), GtaskTimes.index(next.tasks), zone)
        assertEquals("2026-12-07T09:00:00+01:00", moved.ps)
        // A task Google doesn't have: nothing changes.
        assertSame(st, GtaskTimes.written(st, task("zz", "Nothing"), "2026-12-07", null, null))
    }

    @Test
    fun `a written deadline replaces Google's old one for the next match`() {
        val st = GttState(connected = true, tasks = times)
        val t = task("pub1", "Bellen", planWhere = TaskDates.SERVICE).copy(gDeadline = "2026-12-01")
        val next = GtaskTimes.deadlineWritten(st, t, "2026-12-09")
        assertEquals("2026-12-09", next.tasks["pub1"]?.deadline)
        assertEquals("2026-12-09", GtaskTimes.reapply(t, GtaskTimes.index(next.tasks), zone).deadline)
        assertEquals(null, GtaskTimes.deadlineWritten(next, t, null).tasks["pub1"]?.deadline)
        assertSame(st, GtaskTimes.deadlineWritten(st, task("zz", "Nothing"), "2026-12-09"))
    }

    @Test
    fun `dayAndTime of a planning or deadline value`() {
        assertEquals("2026-12-05" to null, GtaskTimes.dayAndTime("2026-12-05", zone))
        assertEquals("2026-12-05" to "14:30", GtaskTimes.dayAndTime("2026-12-05T14:30:00+01:00", zone))
        assertEquals("2026-12-06" to "00:30", GtaskTimes.dayAndTime("2026-12-05T23:30:00Z", zone))
        assertNull(GtaskTimes.dayAndTime("nonsense!!!", zone))
    }

    @Test
    fun `counts - open tasks, with a time, repeating`() {
        assertEquals(GttCounts(3, 3, 2), GtaskTimes.counts(times))
        assertEquals(GttCounts(0, 0, 0), GtaskTimes.counts(emptyMap()))
    }

    @Test
    fun `a Google Tasks task with the planning model keeps Google's day`() {
        val t = task("a", "A", planWhere = null).copy(deadline = "2026-12-05", deadlineFull = "2026-12-05")
        val out = TaskDates.withModel(t, DateModel(TaskDates.SERVICE, "date", TaskDates.NONE, null), PlanningDoc())
        assertEquals("2026-12-05", out.serviceDate)
        assertEquals("2026-12-05", out.ps)
    }

    @Test
    fun `googleOnlyTasks - per repeating series its first open occurrence the Tasks API left out`() {
        val times = listOf(
            GttEntry("pubTest", raw = "r0", title = "Test", list = "L", date = "2026-12-04", time = "14:00"),
            GttEntry("a1", title = "Afval", list = "L", date = "2026-12-13", time = "20:00", recurring = true, series = "S1"),
            GttEntry("a2", title = "Afval", list = "L", date = "2026-12-06", time = "20:00", recurring = true, series = "S1"),
            GttEntry("t1", title = "Tandarts", list = "L", date = "2027-09-01", recurring = true, series = "S2"),
            GttEntry("t2", title = "Tandarts", list = "L", date = "2028-09-01", recurring = true, series = "S2"),
            GttEntry("done", title = "Klaar", list = "L", date = "2026-12-01", done = true, recurring = true, series = "S3"),
            GttEntry("solo", title = "Los", list = "L", date = "2026-12-08"),
            GttEntry("other", title = "Elders", list = "M", date = "2026-12-08", recurring = true, series = "S4"),
        ).associateBy { it.id }
        // The Tasks API gave Test (by id) and Tandarts (no id of Google's sync service, found by title and day).
        val list = listOf(
            task("pubTest", "Test", planWhere = TaskDates.SERVICE).copy(serviceDate = "2026-12-04"),
            task("apiT", "Tandarts", planWhere = TaskDates.SERVICE).copy(serviceDate = "2027-09-01"),
        )
        val out = GtaskTimes.googleOnlyTasks(list, times, "L")
        assertEquals(
            listOf(
                listOf("a2", "Afval", "2026-12-06T00:00:00.000Z"),
            ),
            out.map { listOf(it.s("id"), it.s("title"), it.s("due")) },
        )
        assertTrue(out.all { it.b("gOnly") == true && it.s("status") == "needsAction" })
        // Without the list id (Google's ids in another form): the list holding the source's own tasks.
        assertEquals(listOf("a2"), GtaskTimes.googleOnlyTasks(list, times, "other-form").map { it.s("id") })
        // An empty list of this account: its repeating tasks.
        assertEquals(1, GtaskTimes.googleOnlyTasks(emptyList(), mapOf("a" to GttEntry("a", title = "A", list = "L", date = "2026-12-06", recurring = true, series = "S")), "L").size)
        // A single task the Tasks API no longer gives was deleted: it never comes back.
        assertEquals(0, GtaskTimes.googleOnlyTasks(emptyList(), mapOf("a" to GttEntry("a", title = "A", list = "L", date = "2026-12-06")), "L").size)
        assertEquals(emptyList<Any>(), GtaskTimes.googleOnlyTasks(list, null, "L"))
    }

    @Test
    fun `withDone - a repeating occurrence deleted or ticked off here doesn't come back from Google's times read before`() {
        val times = listOf(
            GttEntry("a1", raw = "r1", title = "Afval", list = "L", date = "2026-12-06", recurring = true, series = "S1"),
            GttEntry("a2", title = "Afval", list = "L", date = "2026-12-13", recurring = true, series = "S1"),
            GttEntry("x", title = "Ander", list = "L", date = "2026-12-07", recurring = true, series = "S2"),
        ).associateBy { it.id }
        // The Tasks API no longer gives occurrence r1 (deleted): the next one of the series shows.
        val done = GtaskTimes.withDone(times, "r1")
        assertEquals(listOf("x", "a2"), GtaskTimes.googleOnlyTasks(emptyList(), done, "L").map { it.s("id") })
        // By the sync service's own id too; an unknown id changes nothing.
        assertEquals(true, GtaskTimes.withDone(times, "a2")["a2"]?.done)
        assertEquals(times, GtaskTimes.withDone(times, "nope"))
        // Opened again: the first one shows, not the next.
        assertEquals(listOf("a1", "x"), GtaskTimes.googleOnlyTasks(emptyList(), GtaskTimes.withDone(done, "r1", done = false), "L").map { it.s("id") })
    }

    @Test
    fun `withoutTimes and askAgain - a task made since the times were read asks for them again, a few times at most`() {
        val index = GtaskTimes.index(mapOf("k" to GttEntry("k", title = "Known", list = "L", date = "2026-12-28")))
        fun t(id: String, title: String, day: String? = "2026-12-28") = task(id, title, planWhere = TaskDates.SERVICE).copy(listId = "L", serviceDate = day)
        val list = listOf(t("k", "Known"), t("other", "Known"), t("n", "New"), t("d", "Done").copy(statusGroup = "done"), t("u", "No date", null))
        assertEquals(listOf("n"), GtaskTimes.withoutTimes(list, index))
        // Not connected: nothing to ask.
        assertEquals(emptyList<String>(), GtaskTimes.withoutTimes(list, null))
        val asked = HashMap<String, Int>()
        assertEquals(false, GtaskTimes.askAgain(emptyList(), asked))
        repeat(GtaskTimes.ASK_TIMES) { assertEquals(true, GtaskTimes.askAgain(listOf("n"), asked)) }
        assertEquals(false, GtaskTimes.askAgain(listOf("n"), asked))
        assertEquals(true, GtaskTimes.askAgain(listOf("n", "m"), asked))
    }

    @Test
    fun `two Google accounts - Google Tasks times of one account never show in the other account's list`() {
        // Google Tasks times are connected for the personal account (list P); the work project's list
        // W is on another Google account (2026-12-06: the work project showed the personal "Afval").
        val times = listOf(
            GttEntry("a1", raw = "ra1", title = "Afval (rest, pmd)", list = "P", date = "2026-12-06", time = "20:00", at = at(2026, 12, 6, 20, 0), recurring = true, series = "S1"),
            GttEntry("b1", raw = "rb1", title = "Boodschappen", list = "P", date = "2026-12-07", time = "10:00", at = at(2026, 12, 7, 10, 0)),
        ).associateBy { it.id }
        // The work list is empty, or has only its own tasks: none of the personal tasks come in.
        assertEquals(emptyList<Any>(), GtaskTimes.googleOnlyTasks(emptyList(), times, "W"))
        val own = task("w1", "Rapport", planWhere = TaskDates.SERVICE).copy(listId = "W", serviceDate = "2026-12-08")
        assertEquals(emptyList<Any>(), GtaskTimes.googleOnlyTasks(listOf(own), times, "W"))
        // A work task with the same title and day gets no time, deadline or repeat of the personal one.
        val index = GtaskTimes.index(times)
        val work = task("w2", "Boodschappen", planWhere = TaskDates.SERVICE).copy(listId = "W", serviceDate = "2026-12-07")
        assertNull(GtaskTimes.googleEntry(index, work, "2026-12-07"))
        assertSame(work, GtaskTimes.withGoogleTime(work, index, zone))
        // The personal list still gets its own.
        assertEquals(listOf("a1"), GtaskTimes.googleOnlyTasks(emptyList(), times, "P").map { it.s("id") })
        assertEquals("10:00", GtaskTimes.googleEntry(index, work.copy(listId = "P"), "2026-12-07")?.time)
    }

    @Test
    fun `a google-only task is read as a Google Tasks task that Planner only plans`() {
        val o = GtaskTimes.googleOnlyTasks(emptyList(), mapOf("a" to GttEntry("a", title = "A", list = "L", date = "2026-12-06", recurring = true, series = "S")), "L").single()
        val t = GoogleTasks.parseTask(o, "L", GoogleTasksSource("L", "Lijst"), "p", null)!!
        assertTrue(t.gOnly)
        assertEquals("gtasks:a", t.id)
        assertEquals("2026-12-06", t.deadline)
        assertFalse(GoogleTasks.parseTask(jsonOf("id" to "b", "title" to "B"), "L", GoogleTasksSource("L", "Lijst"), "p", null)!!.gOnly)
    }

    @Test
    fun `accountView - each Google account sees its own connection, tasks and expiry`() {
        val state = GttState(
            connected = true,
            accounts = listOf(GttAccount("wim@gmail.com"), GttAccount("old@x.be", GttError.REFUSED, "Sync HTTP 500")),
            tasks = mapOf(
                "a" to GttEntry("a", time = "10:00", email = "wim@gmail.com"),
                "b" to GttEntry("b", email = "WIM@gmail.com"),
                "c" to GttEntry("c", recurring = true, email = "old@x.be"),
            ),
            expiredEmails = listOf("gone@x.be"),
        )
        val mine = GtaskTimes.accountView(state, "Wim@gmail.com")
        assertTrue(mine.connected)
        assertEquals("wim@gmail.com", mine.email)
        assertEquals(GttCounts(2, 1, 0), mine.counts)
        assertNull(mine.error)
        val old = GtaskTimes.accountView(state, "old@x.be")
        assertEquals(GttError.REFUSED, old.error)
        assertEquals("Sync HTTP 500", old.errorDetail)
        assertTrue(GtaskTimes.accountView(state, "gone@x.be").expired)
        assertFalse(GtaskTimes.accountView(state, "work@x.be").connected)
        // The main account's page also shows a connection that matches no Google account.
        assertEquals("old@x.be", GtaskTimes.accountView(state, "work@x.be", listOf("work@x.be", "wim@gmail.com")).email)
        assertFalse(GtaskTimes.accountView(null, "wim@gmail.com").connected)
    }

    @Test
    fun `emailOf - a new task gets a deadline and a time only in a list of a connected account`() {
        val labels = mapOf("main" to "me@x.be", "g2" to "work@x.be")
        val one = GttState(connected = true, accounts = listOf(GttAccount("Work@x.be")))
        assertEquals("Work@x.be", GtaskTimes.emailOf(one, labels, "g2"))
        assertNull(GtaskTimes.emailOf(one, labels, "main"))
        assertNull(GtaskTimes.emailOf(one, labels, "gone"))
        assertNull(GtaskTimes.emailOf(GttState(), labels, "g2"))
        assertNull(GtaskTimes.emailOf(null, labels, "g2"))
    }

    @Test
    fun `stateOf reads every account, and an answer from before as one account`() {
        val o = PlannerJson.parseToJsonElement(
            """{"connected":true,"email":"b@x.be","accounts":[{"email":"a@x.be","expired":true},{"email":"b@x.be","error":"refused","google":"Sync HTTP 500"}],"tasks":{"t":{"time":"09:00","email":"b@x.be"}}}""",
        ).jsonObject
        val st = GtaskTimes.stateOf(o)
        assertEquals(listOf(GttAccount("b@x.be", GttError.REFUSED, "Sync HTTP 500")), st.accounts)
        assertEquals(listOf("a@x.be"), st.expiredEmails)
        assertEquals("b@x.be", st.tasks["t"]?.email)
        val legacy = GtaskTimes.stateOf(PlannerJson.parseToJsonElement("""{"connected":true,"email":"a@x.be","tasks":{}}""").jsonObject)
        assertEquals(listOf(GttAccount("a@x.be")), legacy.accounts)
        assertFalse(GtaskTimes.stateOf(PlannerJson.parseToJsonElement("""{"connected":false}""").jsonObject).connected)
    }

    @Test
    fun `expired accounts are remembered until connected again`() {
        val one = GtaskTimes.next(null, GttState(connected = true, accounts = listOf(GttAccount("b@x.be")), expiredEmails = listOf("a@x.be")))
        assertEquals(listOf("a@x.be"), one.expiredEmails)
        val two = GtaskTimes.next(one, GttState(connected = true, accounts = listOf(GttAccount("b@x.be"))))
        assertEquals(listOf("a@x.be"), two.expiredEmails)
        val three = GtaskTimes.next(two, GttState(connected = true, accounts = listOf(GttAccount("A@x.be"), GttAccount("b@x.be"))))
        assertEquals(emptyList<String>(), three.expiredEmails)
        val gone = GtaskTimes.allExpired(three, null)
        assertFalse(gone.connected)
        assertTrue(gone.expired)
        assertEquals(listOf("A@x.be", "b@x.be"), gone.expiredEmails)
        assertEquals(listOf("c@x.be"), GtaskTimes.allExpired(null, listOf("c@x.be")).expiredEmails)
    }

    @Test
    fun `only a task that can take a time goes into a slot or meeting, a read-only one doesn't drag`() {
        assertEquals(listOf(true, true, false), GtaskTimes.Access.entries.map { it.canMove })
        assertEquals(listOf(true, false, false), GtaskTimes.Access.entries.map { it.takesTime })
    }
}
