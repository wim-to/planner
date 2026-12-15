package to.wim.planner.demo

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.data.api.PutResult
import to.wim.planner.data.auth.Accounts
import to.wim.planner.data.auth.AccountStatus
import to.wim.planner.data.auth.Service
import to.wim.planner.data.auth.AuthApi
import to.wim.planner.data.auth.AuthResult
import to.wim.planner.data.model.PlannerJson
import to.wim.planner.data.model.SettingsCodec
import to.wim.planner.data.repo.PlannerData
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class DemoSeedTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val today = LocalDate.of(2026, 12, 3)
    private val now = today.atTime(11, 0).atZone(zone).toInstant().toEpochMilli()
    private val seed = DemoSeed(today, zone, now)
    private val data = seed.data()

    private fun day(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test
    fun yearEndIs28DecemberOfThisOrLastYear() {
        assertEquals(LocalDate.of(2026, 12, 28), DemoSeed.defaultYearEnd(LocalDate.of(2026, 12, 3)))
        assertEquals(LocalDate.of(2026, 12, 28), DemoSeed.defaultYearEnd(LocalDate.of(2027, 3, 1)))
        assertEquals(LocalDate.of(2027, 12, 28), DemoSeed.defaultYearEnd(LocalDate.of(2027, 7, 1)))
    }

    @Test
    fun everyDayOfTheWeekOf28DecemberHasSeveralAllDayItems() {
        val monday = LocalDate.of(2026, 12, 28)
        assertEquals(DayOfWeek.MONDAY, monday.dayOfWeek)
        for (i in 0L until 7L) {
            val d = monday.plusDays(i)
            val n = data.events.count { it.allDay && it.start < day(d.plusDays(1)) && it.end > day(d) }
            assertTrue("$d has $n all-day items", n >= 3)
        }
    }

    @Test
    fun twoWeeksFromTodayIsABusyAllDayWeekToo() {
        val monday = today.plusWeeks(2).with(DayOfWeek.MONDAY)
        for (i in 0L until 5L) {
            val d = monday.plusDays(i)
            assertTrue(data.events.count { it.allDay && it.start < day(d.plusDays(1)) && it.end > day(d) } >= 2)
        }
    }

    @Test
    fun workingDaysHaveMeetingsAndWeekendsDoNot() {
        val tuesday = LocalDate.of(2027, 1, 12)
        val saturday = LocalDate.of(2027, 1, 16)
        assertTrue(data.events.count { !it.allDay && it.start >= day(tuesday) && it.start < day(tuesday.plusDays(1)) } >= 2)
        assertEquals(0, data.events.count { !it.allDay && it.start >= day(saturday) && it.start < day(saturday.plusDays(1)) })
    }

    @Test
    fun eventsHaveUniqueKeysAndLieInsideTheRange() {
        assertEquals(data.events.size, data.events.map { it.key }.toSet().size)
        assertTrue(data.events.all { it.start >= data.rangeFrom && it.end <= data.rangeTo + 2 * 86_400_000L })
        assertTrue(data.rangeFrom <= day(today.minusDays(60)))
        assertTrue(data.rangeTo >= day(LocalDate.of(2027, 1, 20)))
    }

    @Test
    fun aTimerRunsAndEveryProjectHasTasks() {
        val running = data.entries.filter { it.running }
        assertEquals(1, running.size)
        assertTrue(running[0].start < now)
        // Every project with task sources (the routines' projects have none).
        val projects = seed.settings().projects.filter { it.sources.isNotEmpty() }.map { it.id }
        assertEquals(3, projects.size)
        assertTrue(projects.all { p -> data.tasks.any { it.projectId == p } })
        assertTrue(data.recent.isNotEmpty())
    }

    @Test
    fun theRoutinesFollowProjectsSoTheOneTimeMoveNeverAsks() {
        // As testers/desktop/demo-api.js: settings v 2, projects Gezondheid and Huis, every routine in one.
        val settings = seed.settings()
        assertFalse(to.wim.planner.data.model.RoutineMove.pending(settings))
        assertFalse(to.wim.planner.data.model.RoutineMove.pending(SettingsCodec.decode(SettingsCodec.encode(settings))))
        assertEquals(
            listOf("r-gezondheid" to "#33B679", "r-huis" to "#F6BF26"),
            settings.projects.filter { it.id.startsWith("r-") }.map { it.id to it.color },
        )
        val store = seed.routines()
        val list = runBlocking { store.query("0", DemoSeed.ROUTINES_DB, null, null) }.map { it.toString() }
        assertEquals(6, list.size)
        assertTrue(list.all { "Gezondheid" in it || "Huis" in it })
    }

    @Test
    fun emptyHasNothingButTheCalendars() {
        val empty = DemoSeed(today, zone, now, empty = true).data()
        assertTrue(empty.events.isEmpty() && empty.tasks.isEmpty() && empty.entries.isEmpty())
        assertEquals(data.calendars, empty.calendars)
    }

    @Test
    fun theDataSurvivesTheOfflineCacheAndTheSettingsTheSyncedDocument() {
        val text = PlannerJson.encodeToString(PlannerData.serializer(), data)
        assertEquals(data, PlannerJson.decodeFromString(PlannerData.serializer(), text))
        val settings = seed.settings(theme = "dark", lang = "en", view = "day")
        val back = SettingsCodec.decode(SettingsCodec.encode(settings))
        assertEquals(listOf("dark", "en", "day"), listOf(back.theme, back.lang, back.view))
        assertEquals(settings.projects.map { it.name }, back.projects.map { it.name })
    }

    @Test
    fun optionsAreReadAndBadValuesIgnored() {
        val o = DemoOptions.parse("theme=dark\nlang=en\nview=day\nanchor=2026-12-14\ndata=empty\nload_ms=50\nnonsense\nother=1")
        assertEquals(DemoOptions("dark", "en", "day", LocalDate.of(2026, 12, 14), true, 50), o)
        val bad = DemoOptions.parse("theme=purple\nanchor=gisteren\nload_ms=-5")
        assertEquals("light", bad.theme)
        assertNull(bad.anchor)
        assertEquals(0L, bad.loadMs)
        assertEquals(DemoOptions(), DemoOptions.parse(""))
        assertEquals(true, DemoOptions.parse("network=off").offline)
        assertEquals(false, DemoOptions.parse("network=on").offline)
    }

    @Test
    fun theNetworkIsNeverReached() {
        val failed = runCatching { runBlocking { OfflineTransport().send("GET", "https://www.googleapis.com/", emptyMap(), null) } }
        assertTrue(failed.exceptionOrNull() is IOException)
    }

    @Test
    fun everyServiceLooksSignedInWithoutRealTokens() = runBlocking {
        val store = DemoTokenStore(DemoSeed.ME)
        val api = object : AuthApi {
            override suspend fun exchange(service: Service, code: String, state: String, verifier: String): AuthResult = error("demo mode never signs in")

            override suspend fun refresh(service: Service, refreshToken: String): AuthResult = error("demo mode never renews")
        }
        val accounts = Accounts(store, api)
        for (s in Service.entries) {
            assertEquals(AccountStatus.CONNECTED, accounts.state(s).status)
            assertTrue(accounts.token(s).startsWith("demo-"))
        }
        store.save(Service.TOGGL, Accounts.FIRST, null)
        assertFalse(store.accts(Service.TOGGL).contains(Accounts.FIRST))
    }

    @Test
    fun theSyncedDocumentsStayOnThePhone() = runBlocking {
        var clock = 1000L
        val api = LocalDocApi { clock }
        assertNull(api.get())
        val doc = JsonObject(mapOf("theme" to JsonPrimitive("dark")))
        val saved = api.put(doc, 0) as PutResult.Saved
        assertEquals(1000L, saved.updatedAt)
        assertEquals(doc, api.get()?.data)
        clock = 500L
        assertEquals(1001L, (api.put(doc, 1000) as PutResult.Saved).updatedAt)
    }
}
