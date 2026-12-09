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
        val stop = Regex("""fun stop\(entryId: String\) \{([^}]*)\}""").find(app)?.groupValues?.get(1)
        assertTrue("Phone.stop is gone or no longer a block", stop != null)
        assertTrue("Phone.stop sends at once instead of asking", stop!!.contains("stopping = entryId") && !stop.contains("send("))
        assertTrue("The \"Timer stoppen?\" dialog is gone", app.contains("visible = phone.stopping != null") && app.contains("phone.confirmStop()"))
    }
}
