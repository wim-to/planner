package to.wim.planner.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import com.google.android.gms.wearable.Node
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.planner.wear.ui.Phone
import to.wim.planner.watch.WatchResult

class PhoneProblemTest {
    @Test
    fun noPhoneAndNoAnswerAreToldApart() {
        assertEquals(R.string.problem_unreachable, Phone.problem(WatchStore.UNREACHABLE))
        assertEquals(R.string.problem_no_answer, Phone.problem(WatchStore.NO_ANSWER))
        assertEquals(R.string.problem_on_phone, Phone.problem(WatchResult.ON_PHONE))
        assertEquals(R.string.problem_failed, Phone.problem(WatchResult.FAILED))
    }

    private fun node(id: String, nearby: Boolean) = object : Node {
        override fun getId() = id
        override fun getDisplayName() = id
        override fun isNearby() = nearby
    }

    @Test
    fun aPhoneWithPlannerFirstElseTheConnectedPhone() {
        val far = node("far", false)
        val near = node("near", true)
        val other = node("other", true)
        assertEquals("near", WatchStore.phoneNode(listOf(far, near), listOf(other))?.id)
        assertEquals("far", WatchStore.phoneNode(listOf(far), listOf(other))?.id)
        assertEquals("other", WatchStore.phoneNode(emptyList(), listOf(far, other))?.id)
        assertNull(WatchStore.phoneNode(emptyList(), emptyList()))
    }

    @Test
    fun theWatchWaitsLongerThanOneSlowRequestOnThePhone() {
        // The phone gives a request 20 s to connect and 30 s to read (app data/api/Http.kt).
        assertTrue(WatchStore.ANSWER_MS > 50_000)
    }

    @Test
    fun aReminderButtonIsNotDoneAgainWhenTheAppIsRecreatedOrReopenedFromRecents() {
        assertTrue(MainActivity.handlesLaunch(recreated = false, fromRecents = false))
        org.junit.Assert.assertFalse(MainActivity.handlesLaunch(recreated = true, fromRecents = false))
        org.junit.Assert.assertFalse(MainActivity.handlesLaunch(recreated = false, fromRecents = true))
    }
}
