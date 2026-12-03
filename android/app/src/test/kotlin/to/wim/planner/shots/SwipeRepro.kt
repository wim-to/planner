package to.wim.planner.shots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import to.wim.planner.MainActivity

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SwipeRepro {
    @get:Rule val rule = createEmptyComposeRule()
    private val out = System.getProperty("shots.out") ?: "/tmp/claude-0/swipe"

    private fun click(text: String) {
        rule.onAllNodes((hasText(text) or hasContentDescription(text)) and hasClickAction()).onFirst()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
    }

    private fun headers(): String = rule.onAllNodes(hasClickAction() and hasContentDescription(" ", substring = true))
        .fetchSemanticsNodes().mapNotNull { n ->
            n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { null }?.firstOrNull()
                ?.takeIf { d -> Regex("\\d").containsMatchIn(d) }?.let { d -> d + "@" + n.boundsInRoot.left.toInt() }
        }.joinToString(" | ")

    private fun run(view: String, waitMs: Long, swipes: Int, forward: Boolean, tag: String, dur: Long = 180, a0: Float = 0.85f, b0: Float = 0.15f) {
        RuntimeEnvironment.setQualifiers("w411dp-h891dp-xxhdpi")
        ActivityScenario.launch(MainActivity::class.java)
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(2000)
        click("Menu"); click(view); click("Vandaag")
        rule.mainClock.advanceTimeBy(2000); rule.waitForIdle()
        java.io.File(out).mkdirs()
        System.err.println("REPRO $tag start: " + headers())
        repeat(swipes) { i ->
            rule.onRoot().performTouchInput {
                val y = height * 0.45f
                val (a, b) = if (forward) width * a0 to width * b0 else width * b0 to width * a0
                swipe(Offset(a, y), Offset(b, y), durationMillis = dur)
            }
            val t0 = System.nanoTime()
            rule.mainClock.advanceTimeBy(waitMs); rule.waitForIdle()
            System.err.println("REPRO $tag wall ms " + (System.nanoTime() - t0) / 1_000_000)
            System.err.println("REPRO $tag swipe ${i + 1}: " + headers())
            if (i % 4 == 3 || i == swipes - 1) rule.onRoot().captureRoboImage("$out/$tag-${i + 1}.png")
        }
    }

    @Test fun weekDrag() = run("Week", 1500, 8, true, "week-drag", dur = 1500, a0 = 0.7f, b0 = 0.2f)
    @Test fun weekSlow() = run("Week", 1500, 14, true, "week-slow")
    @Test fun weekFast() = run("Week", 250, 14, true, "week-fast")
    @Test fun threeFast() = run("3 dagen", 250, 20, true, "three-fast")
    @Test fun weekBack() = run("Week", 400, 10, false, "week-back")
}
