package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class QuickActionsTest {
    private val zone = ZoneId.of("Europe/Brussels")
    private val day = LocalDate.parse("2026-12-09")
    private val now = Dates.at(day, 19 * 60, zone)

    @Test
    fun joinLinkIsTheMeetLinkOrTheFirstHttpsVideoEntry() {
        assertEquals("https://meet.google.com/a", QuickActions.joinUrl("https://meet.google.com/a", listOf("https://zoom.us/j/1")))
        assertEquals("https://zoom.us/j/1", QuickActions.joinUrl(null, listOf("http://plain.example", "javascript:x", "https://zoom.us/j/1")))
        assertEquals(null, QuickActions.joinUrl(null, listOf("http://plain.example", null)))
    }

    @Test
    fun eventGetsJoinRouteAndSnoozeOnlyWhenTheyApply() {
        assertEquals(listOf(QuickAction.JOIN, QuickAction.ROUTE, QuickAction.SNOOZE), QuickActions.of(ReminderKind.EVENT, hasJoin = true, hasLocation = true))
        assertEquals(listOf(QuickAction.ROUTE, QuickAction.SNOOZE), QuickActions.of(ReminderKind.EVENT, hasLocation = true))
        assertEquals(listOf(QuickAction.SNOOZE), QuickActions.of(ReminderKind.EVENT))
        assertEquals(listOf(QuickAction.SNOOZE), QuickActions.of(ReminderKind.BIRTHDAY, hasJoin = true, hasLocation = true))
    }

    @Test
    fun aSnoozedReminderComesBackAsANewShowingWithItsOwnDismissalId() {
        val r = Reminder("rt:r1:2026-12-09:19:00:0", now, ReminderKind.ROUTINE, "Pil", now, false, "routine:r1")
        val again = QuickActions.snoozed(r, now + 60_000)
        assertEquals(r.id, again.id)
        assertEquals(now + 60_000 + 30 * Dates.MINUTE, again.at)
        // Wear OS takes away a notification with a dismissal id that was dismissed: the snooze's differs.
        org.junit.Assert.assertNotEquals(
            to.wim.planner.watch.WatchCodec.dismissalId(r.id, r.at),
            to.wim.planner.watch.WatchCodec.dismissalId(again.id, again.at),
        )
        val shown = QuickActions.reshown(r, now + 5_000)
        assertEquals(now + 5_000, shown.at)
        assertEquals(r.at + 1, QuickActions.reshown(r, r.at).at)
    }

    @Test
    fun snoozeIsFifteenMinutesForEventsAndThirtyForTasksAndRoutines() {
        assertEquals(15 * Dates.MINUTE, QuickActions.snoozeMs(ReminderKind.EVENT))
        assertEquals(15 * Dates.MINUTE, QuickActions.snoozeMs(ReminderKind.BIRTHDAY))
        for (k in listOf(ReminderKind.PLANNING, ReminderKind.DEADLINE, ReminderKind.OVERDUE, ReminderKind.ROUTINE)) {
            assertEquals(k.name, 30 * Dates.MINUTE, QuickActions.snoozeMs(k))
        }
    }

    @Test
    fun eventWithATimeProjectGetsStartAfterJoin() {
        assertEquals(listOf(QuickAction.START, QuickAction.SNOOZE), QuickActions.of(ReminderKind.EVENT, canStart = true))
        assertEquals(listOf(QuickAction.JOIN, QuickAction.START, QuickAction.SNOOZE), QuickActions.of(ReminderKind.EVENT, hasJoin = true, canStart = true))
        assertEquals(listOf(QuickAction.START, QuickAction.ROUTE, QuickAction.SNOOZE), QuickActions.of(ReminderKind.EVENT, hasLocation = true, canStart = true))
        assertEquals(listOf(QuickAction.JOIN, QuickAction.START, QuickAction.ROUTE), QuickActions.of(ReminderKind.EVENT, hasJoin = true, hasLocation = true, canStart = true))
        assertEquals(listOf(QuickAction.SNOOZE), QuickActions.of(ReminderKind.BIRTHDAY, canStart = true))
    }

    @Test
    fun tasksGetAtMostThreeButtons() {
        assertEquals(
            listOf(QuickAction.START, QuickAction.COMPLETE, QuickAction.TOMORROW),
            QuickActions.of(ReminderKind.PLANNING, canComplete = true, canStart = true),
        )
        assertEquals(listOf(QuickAction.COMPLETE, QuickAction.TOMORROW, QuickAction.PLAN), QuickActions.of(ReminderKind.PLANNING, canComplete = true))
        assertEquals(listOf(QuickAction.COMPLETE, QuickAction.TOMORROW, QuickAction.PLAN), QuickActions.of(ReminderKind.OVERDUE, canComplete = true, canStart = true))
        // A task Planner can't tick off gets no Voltooid.
        assertEquals(listOf(QuickAction.TOMORROW, QuickAction.PLAN), QuickActions.of(ReminderKind.DEADLINE))
        assertEquals(listOf(QuickAction.STOP), QuickActions.of(ReminderKind.LONG_RUNNING))
    }

    @Test
    fun tomorrowKeepsTheTimeAndLength() {
        val start = Dates.at(day.minusDays(2), 14 * 60 + 30, zone)
        val plan = QuickActions.tomorrow(Plan(start, start + 90 * Dates.MINUTE, false), now, zone)
        assertEquals(Dates.at(day.plusDays(1), 14 * 60 + 30, zone), plan.start)
        assertEquals(90 * Dates.MINUTE, plan.end - plan.start)
        assertEquals(false, plan.allDay)
    }

    @Test
    fun tomorrowIsAWholeDayForADayOrNoPlanning() {
        val whole = Plan(Dates.startOfDay(day.plusDays(1), zone), Dates.startOfDay(day.plusDays(2), zone), true)
        assertEquals(whole, QuickActions.tomorrow(null, now, zone))
        assertEquals(whole, QuickActions.tomorrow(Plan(Dates.startOfDay(day, zone), Dates.startOfDay(day.plusDays(1), zone), true), now, zone))
    }

    @Test
    fun routeUrlEncodesTheLocation() {
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=Grote+Markt+1%2C+Brussel",
            QuickActions.routeUrl(" Grote Markt 1, Brussel "),
        )
    }

    @Test
    fun placeUrlSearchesGoogleMapsOrOpensALink() {
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=Grote%20Markt%201%2C%20Brugge",
            QuickActions.placeUrl("Grote Markt 1, Brugge"),
        )
        assertEquals("https://meet.google.com/abc-defg-hij", QuickActions.placeUrl(" https://meet.google.com/abc-defg-hij "))
        assertEquals(null, QuickActions.placeUrl("  "))
        assertEquals(null, QuickActions.placeUrl(null))
        assertEquals(true, QuickActions.placeUrl("http://example.com")!!.startsWith("https://www.google.com/maps/search/"))
    }

    @Test
    fun completeOpensTheTaskOrAllTasksOfACombinedReminder() {
        val one = Reminder("plan:a:1", now, ReminderKind.PLANNING, "A", now, false, "task:a")
        assertEquals("complete:a", QuickActions.completeTarget(one))
        val b = one.copy(id = "plan:b:1", title = "B", target = "task:b")
        val both = one.copy(id = "grp:t:1:p", parts = listOf(one, b, one.copy(id = "dl:a")))
        assertEquals("complete:a,b", QuickActions.completeTarget(both))
        assertEquals(listOf("a", "b"), QuickActions.completeIds("a,b,,a"))
        assertEquals(emptyList<String>(), QuickActions.completeIds(""))
    }
}
