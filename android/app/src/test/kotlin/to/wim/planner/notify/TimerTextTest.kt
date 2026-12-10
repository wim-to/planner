package to.wim.planner.notify

import org.junit.Assert.assertEquals
import org.junit.Test

class TimerTextTest {
    @Test
    fun titleLikeTimeTracker() {
        assertEquals("Werk – Offerte", TimerText.title("Werk", "Offerte", "Tijd"))
        assertEquals("Werk", TimerText.title("Werk", " ", "Tijd"))
        assertEquals("Offerte", TimerText.title(null, "Offerte", "Tijd"))
        assertEquals("Tijd", TimerText.title("", "", "Tijd"))
    }

    @Test
    fun elapsedIsZeroPadded() {
        assertEquals("00:00:00", TimerText.elapsed(-5))
        assertEquals("00:12:34", TimerText.elapsed(12 * 60 + 34))
        assertEquals("101:00:01", TimerText.elapsed(101 * 3600 + 1))
    }

    @Test
    fun problemFollowsTheTime() {
        assertEquals("00:01:00", TimerText.text(60, null))
        assertEquals("00:01:00 · Niet gelukt", TimerText.text(60, "Niet gelukt"))
    }

    @Test
    fun projectIsTheTitleAndTheDescriptionGoesUnderIt() {
        assertEquals(TimerText.Lines("Werk", "Offerte"), TimerText.lines("Werk", " Offerte ", "Tijd"))
        assertEquals(TimerText.Lines("Werk", null), TimerText.lines("Werk", "", "Tijd"))
        assertEquals(TimerText.Lines("Werk", null), TimerText.lines("Werk", "Werk", "Tijd"))
        assertEquals(TimerText.Lines("Offerte", null), TimerText.lines(" ", "Offerte", "Tijd"))
        assertEquals(TimerText.Lines("Tijd", null), TimerText.lines(null, "", "Tijd"))
    }

    @Test
    fun bodyHasOneLinePerPart() {
        assertEquals("Offerte\nGestart om 10:00", TimerText.body("Offerte", "Gestart om 10:00", null))
        assertEquals("Gestart om 10:00\nNiet gelukt", TimerText.body(null, "Gestart om 10:00", "Niet gelukt"))
    }
}
