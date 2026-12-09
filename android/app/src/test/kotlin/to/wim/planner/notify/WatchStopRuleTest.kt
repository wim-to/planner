package to.wim.planner.notify

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * On the watch, stopping the timer asks "Timer stoppen?" first, wherever Stop is tapped (the timer
 * screen the Live Update opens, the tile), so a touch by accident doesn't stop it (Wim, 2026-12-09).
 * The watch module has no unit tests of its own; unit tests run in the app module's folder.
 */
class WatchStopRuleTest {
    @Test
    fun `stopping the timer on the watch asks first`() {
        val app = File("../wear/src/main/kotlin/to/wim/planner/wear/ui/App.kt").readText()
        val stop = Regex("""fun stop\(entryId: String, onPhone: Boolean = false\) \{([^}]*)\}""").find(app)?.groupValues?.get(1)
        assertTrue("Phone.stop is gone or no longer a block", stop != null)
        // Only a timer the phone can't stop anyway (a required field is empty) skips the question.
        assertTrue("Phone.stop no longer asks first", Regex("""if \(onPhone\) send\([^\n]*\n\s*else stopping = entryId""").containsMatchIn(stop!!))
        assertTrue("The \"Timer stoppen?\" dialog is gone", app.contains("visible = phone.stopping != null") && app.contains("phone.confirmStop()"))
    }
}
