package to.wim.planner.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Work that ran more often than anything needed it (Wim, 2026-12-07, battery drain): the clock
 * in the app ticked every second in the background, the timer notification was redrawn every
 * second with the screen off, and every refresh redrew the widgets and rescheduled the reminders
 * two or three times. These rules keep that from coming back.
 */
class BatteryRuleTest {
    // Unit tests run in the app module's folder.
    private fun source(path: String) = File("src/main/kotlin/to/wim/planner/$path").readText()

    @Test
    fun `background work follows only data and settings changes`() {
        val background = source("notify/Background.kt")
        assertTrue(
            "Background.watch reacts to every state change (loading, errors); add distinctUntilChanged() before collectLatest",
            Regex("""s\.data to set \}\s*(//[^\n]*\s*)*\.distinctUntilChanged\(\)\s*\.collectLatest""").containsMatchIn(background),
        )
    }

    @Test
    fun `nothing in Planner runs while a timer does`() {
        // Issue #217: the service redrew the notification every second while the screen was on.
        // Android's own clock counts in the notification instead.
        val service = source("notify/TimerService.kt")
        assertFalse("TimerService ticks again", Regex("""postDelayed|Handler|scheduleAtFixedRate""").containsMatchIn(service))
        val notifications = source("notify/Notifications.kt")
        assertTrue("The timer notification no longer lets Android count the time", notifications.contains(".setUsesChronometer("))
    }

    @Test
    fun `the app clock only ticks in front`() {
        val vm = source("viewmodel/PlannerViewModel.kt")
        assertTrue(
            "The clock loop in PlannerViewModel ticks while the app is in the background",
            Regex("""while \(isActive\) \{\s*(//[^\n]*\s*)*inFront\.first \{ it \}""").containsMatchIn(vm),
        )
        assertTrue("setForeground no longer sets inFront", vm.contains("inFront.value = foreground"))
    }
}
