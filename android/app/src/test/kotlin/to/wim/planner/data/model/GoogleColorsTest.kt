package to.wim.planner.data.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.data.api.GoogleCalendarClient

class GoogleColorsTest {
    @Test
    fun `rgb reads #RRGGBB with or without #, else null`() {
        assertArrayEquals(intArrayOf(45, 127, 249), GoogleColors.rgb("#2D7FF9"))
        assertArrayEquals(intArrayOf(255, 0, 0), GoogleColors.rgb("ff0000"))
        assertNull(GoogleColors.rgb("#fff"))
        assertNull(GoogleColors.rgb(null))
    }

    @Test
    fun `nearestIndex is -1 for no colour`() {
        assertEquals(-1, GoogleColors.nearestIndex("nope", listOf("#000000")))
        assertEquals(1, GoogleColors.nearestIndex("#123456", listOf("#000000", "#123457")))
    }

    @Test
    fun `a project colour snaps to one of Google's 11 event colours`() {
        assertEquals("#039BE5", GoogleColors.snap("#2D7FF9"))
        assertEquals("#D50000", GoogleColors.snap("#d50001"))
        assertEquals("#039BE5", GoogleColors.snap("#4285F4"))
        SettingsCodec.GOOGLE_COLORS.forEach { (name, c) -> assertEquals(name, c, GoogleColors.snap(c.lowercase())) }
    }

    @Test
    fun `a calendar colour snaps to one of Google's 24 calendar colours`() {
        assertEquals("#4285F4", GoogleColors.snap("#2D7FF9", calendar = true))
        assertEquals("#EF6C00", GoogleColors.snap("#EF6C01", calendar = true))
        SettingsCodec.CALENDAR_COLORS.forEach { assertEquals(it.key, it.color, GoogleColors.snap(it.color, calendar = true)) }
    }

    @Test
    fun `anything that is not a colour snaps to null`() {
        assertNull(GoogleColors.snap(""))
        assertNull(GoogleColors.snap(null, calendar = true))
    }

    @Test
    fun `the event colorId still comes from the same distance`() {
        assertEquals("11", GoogleCalendarClient.nearestColor("#D50000"))
        assertEquals("7", GoogleCalendarClient.nearestColor("#2D7FF9"))
        assertEquals("2", GoogleCalendarClient.nearestColor("#33B67A"))
        assertNull(GoogleCalendarClient.nearestColor("nope"))
    }
}
