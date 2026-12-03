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

    @Test fun followingThePhoneUsesTheLiveColoursOnAndroid12() {
        assertEquals(WidgetTheme.Mode.LIVE_DYNAMIC, WidgetTheme.mode("system", 34))
        assertEquals(WidgetTheme.Mode.DAY_NIGHT, WidgetTheme.mode("system", 30))
    }

    @Test fun theAppsLightOrDarkSettingWins() {
        assertEquals(WidgetTheme.Mode.LIGHT, WidgetTheme.mode("light", 34))
        assertEquals(WidgetTheme.Mode.DARK, WidgetTheme.mode("dark", 34))
        assertEquals(WidgetTheme.Mode.DARK, WidgetTheme.mode("dark", 26))
    }
}
