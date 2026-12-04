package to.wim.planner.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetThemeTest {
    @Test fun materialYouFromAndroid12() {
        assertFalse(WidgetTheme.dynamic(30))
        assertTrue(WidgetTheme.dynamic(31))
    }

    @Test fun widgetsAlwaysFollowThePhone() {
        assertEquals(WidgetTheme.Mode.LIVE_DYNAMIC, WidgetTheme.mode(34))
        assertEquals(WidgetTheme.Mode.LIVE_DYNAMIC, WidgetTheme.mode(31))
        assertEquals(WidgetTheme.Mode.DAY_NIGHT, WidgetTheme.mode(30))
        assertEquals(WidgetTheme.Mode.DAY_NIGHT, WidgetTheme.mode(26))
    }
}
