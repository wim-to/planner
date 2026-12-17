package to.wim.planner.wear

import org.junit.Assert.assertEquals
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

    @Test
    fun theWatchWaitsLongerThanOneSlowRequestOnThePhone() {
        // The phone gives a request 20 s to connect and 30 s to read (app data/api/Http.kt).
        assertTrue(WatchStore.ANSWER_MS > 50_000)
    }
}
