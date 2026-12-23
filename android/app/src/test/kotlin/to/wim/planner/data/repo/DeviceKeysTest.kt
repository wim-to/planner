package to.wim.planner.data.repo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceKeysTest {
    @Test
    fun `what names the account's projects and tasks goes with the account`() {
        for (key in listOf("tasks_hidden", "time_hidden", "tasks_filter", "time_filter", "last_time_project", "opdracht_task-1", "calendar_watch", "service_hooks", "widget_42", "routines_filter", "tasks_stats_filter", "time_stats_filter", "routines_stats_filter", "tasks_collapsed", "time_collapsed", "routines_collapsed")) {
            assertTrue(key, DeviceKeys.accountBound(key))
        }
    }

    @Test
    fun `the phone's own choices stay`() {
        for (key in listOf("view", "anchor", "onboarded", "notify_asked", "time_period", "tasks_group", "tasks_dates", DeviceKeys.SIGNING_OUT)) {
            assertFalse(key, DeviceKeys.accountBound(key))
        }
    }
}
