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
            Regex("""s\.data to set \}\s*(//[^\n]*\s*)*\.distinctUntilChanged(\(\)|\s*\{[^\n]*sameData[^\n]*\})\s*(//[^\n]*\s*)*(\.flowOn\([^)]*\)\s*)?\.collectLatest""").containsMatchIn(background),
        )
    }

    @Test
    fun `nothing in Planner runs while a timer does`() {
        // Issue #217: a foreground service redrew the notification every second while the screen was
        // on, and Android counted the idle service as hours of background use. The timer is now a
        // plain notification (a Live Update from Android 16) and Android's own clock counts in it.
        assertFalse("A timer service is back", File("src/main/kotlin/to/wim/planner/notify/TimerService.kt").exists())
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertFalse("A foreground service is back in the manifest", manifest.contains("FOREGROUND_SERVICE"))
        val notifications = source("notify/Notifications.kt")
        assertTrue("The timer notification no longer lets Android count the time", notifications.contains(".setUsesChronometer("))
    }

    @Test
    fun `the timer notification qualifies as a Live Update`() {
        // developer.android.com/develop/ui/views/notifications/live-update: the permission, the
        // request, ongoing, and never colourised (Android then shows it as a plain notification).
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("POST_PROMOTED_NOTIFICATIONS is missing", manifest.contains("android.permission.POST_PROMOTED_NOTIFICATIONS"))
        val notifications = source("notify/Notifications.kt")
        assertTrue("The timer notification no longer asks to be a Live Update", notifications.contains(".setRequestPromotedOngoing(true)"))
        assertTrue("The timer notification is no longer ongoing", notifications.contains(".setOngoing(true)"))
        assertFalse("A colourised notification is never a Live Update", notifications.contains("setColorized(true)"))
        val watch = File("../wear/src/main/kotlin/to/wim/planner/wear/Surfaces.kt").readText()
        assertTrue("The watch's timer no longer asks to be a Live Update", watch.contains(".setRequestPromotedOngoing(true)"))
        val watchManifest = File("../wear/src/main/AndroidManifest.xml").readText()
        assertTrue("The watch lacks POST_PROMOTED_NOTIFICATIONS", watchManifest.contains("android.permission.POST_PROMOTED_NOTIFICATIONS"))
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
