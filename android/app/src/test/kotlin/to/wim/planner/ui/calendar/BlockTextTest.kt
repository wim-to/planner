package to.wim.planner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockTextTest {
    @Test
    fun weekColumnsOnAPhoneAreNarrow() {
        // A 411 dp phone: 44 dp hours, 7 days, a 7 dp time lane in each.
        assertTrue(BlockText.narrow((411f - 44f) / 7 - 7f))
        // Two events side by side in 3 dagen.
        assertTrue(BlockText.narrow(((411f - 44f) / 3 - 7f) / 2))
        // One event in 3 dagen or Dag keeps its icon beside the title.
        assertFalse(BlockText.narrow((411f - 44f) / 3 - 7f))
    }

    @Test
    fun theTitleTakesEveryLineThatFits() {
        assertEquals(1, BlockText.lines(18f, 16f, 1f))
        assertEquals(3, BlockText.lines(52f, 16f, 1f))
        assertEquals(6, BlockText.lines(104f, 16f, 1f))
    }

    @Test
    fun aTinyBlockStillShowsOneLine() {
        assertEquals(1, BlockText.lines(4f, 16f, 1f))
        assertEquals(1, BlockText.lines(40f, 0f, 1f))
    }

    @Test
    fun aNarrowDaysTitleStandsUprightWhenItIsHighEnough() {
        assertEquals(true, BlockText.upright(32f, 56f))
        assertEquals(false, BlockText.upright(32f, 40f))
        assertEquals(false, BlockText.upright(44f, 200f))
    }

    @Test
    fun theIconsAlternateTextIsNeverEmpty() {
        // An empty one made Compose throw and the app crash on start (1.58.0).
        assertEquals(" ", BlockText.iconAlt(""))
        assertEquals(" ", BlockText.iconAlt("  "))
        assertEquals("Afgewezen: ", BlockText.iconAlt("Afgewezen"))
    }

    @Test
    fun `a title cut inside a word is noticed, a break between words is not`() {
        assertEquals(true, BlockText.cutsWord("Run", listOf(2, 3)))
        assertEquals(true, BlockText.cutsWord("Google meet", listOf(2, 11)))
        assertEquals(false, BlockText.cutsWord("Google meet", listOf(7, 11)))
        assertEquals(false, BlockText.cutsWord("Food-bag", listOf(5, 8)))
        assertEquals(false, BlockText.cutsWord("Gym", listOf(3)))
    }
}
