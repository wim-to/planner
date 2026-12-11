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
        // Every Stop asks, also when the watch was told a field is empty: the phone checks that with Notion (2026-12-11).
        assertTrue("Phone.stop no longer asks first", stop!!.contains("stopping = entryId") && !stop.contains("send("))
        assertTrue("The \"Timer stoppen?\" dialog is gone", app.contains("visible = phone.stopping != null") && app.contains("phone.confirmStop()"))
    }

    @Test
    fun `the Live Update's and the tile's Stop always ask the phone`() {
        val surfaces = File("../wear/src/main/kotlin/to/wim/planner/wear/Surfaces.kt").readText()
        val tile = File("../wear/src/main/kotlin/to/wim/planner/wear/tiles/TimerTile.kt").readText()
        assertTrue(surfaces.contains("open(app, MainActivity.SCREEN_TIMER, MainActivity.ACTION_STOP, code = 1)"))
        assertTrue(tile.contains("MainActivity.SCREEN_TIMER, MainActivity.ACTION_STOP)"))
    }

    @Test
    fun `the watch listens for the phone's answer before it sends`() {
        val store = File("../wear/src/main/kotlin/to/wim/planner/wear/WatchStore.kt").readText()
        val listen = store.indexOf("async(start = CoroutineStart.UNDISPATCHED)")
        val send = store.indexOf(".sendMessage(node.id, WatchCodec.ACTION_PATH")
        assertTrue("A quick answer would be lost", listen in 0 until send)
    }
}
