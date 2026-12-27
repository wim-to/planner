package to.wim.planner.ui.calendar

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthFollowTest {
    private val today = LocalDate.of(2026, 12, 24)
    private val dec = YearMonth.of(2026, 12)
    private val jan = YearMonth.of(2027, 1)
    private val feb = YearMonth.of(2027, 2)

    /** Maand opened on December, with week 100 at the top. */
    private fun opened() = MonthFollow(0).also {
        assertEquals(true, it.jumps(today, 0))
        it.jumped(today, 100)
    }

    @Test
    fun `scrolling into another month tells it once and stays there`() {
        val f = opened()
        assertNull(f.scrolled(101, 0, dec, today))
        assertEquals(jan.atDay(1), f.scrolled(103, 10, jan, today))
        assertNull(f.scrolled(103, 40, jan, today))
        assertEquals(false, f.jumps(jan.atDay(1), 0))
        // Back in its own month today is the day, so Week and Dag open on it.
        assertEquals(today, f.scrolled(101, 0, dec, today))
    }

    @Test
    fun `a late answer during a fling doesn't pull the weeks back`() {
        val f = opened()
        f.scrolled(103, 10, jan, today)
        f.scrolled(107, 10, feb, today)
        assertEquals(false, f.jumps(jan.atDay(1), 0))
        assertEquals(false, f.jumps(feb.atDay(1), 0))
    }

    @Test
    fun `another month from outside goes there, the same month stays`() {
        val f = opened()
        assertEquals(true, f.jumps(jan.atDay(1), 0))
        f.jumped(jan.atDay(1), 104)
        // Back from a day opened in January: the weeks are where they were.
        assertEquals(false, f.jumps(LocalDate.of(2027, 1, 20), 0))
    }

    @Test
    fun `Vandaag always goes back, also inside the same month`() {
        val f = opened()
        assertEquals(true, f.jumps(today, 1))
        assertEquals(false, f.jumps(today, 1))
    }

    /** What [f] is after Android saved it in one run of the app and gave it back in another (or the same). */
    private fun restored(f: MonthFollow, savedBy: String, by: String): MonthFollow {
        val saved = with(MonthFollow.saver(savedBy)) { SaverScope { true }.save(f) }
        return MonthFollow.saver(by).restore(saved!!)!!
    }

    @Test
    fun `turning the phone keeps the place and the month that was asked for`() {
        val f = restored(opened(), "a", "a")
        assertEquals(false, f.jumps(today, 0))
        // Late in the month the next one is in the middle already: the title stays.
        assertNull(f.scrolled(100, 0, jan, today))
    }

    @Test
    fun `a new start of the app opens on today's week again`() {
        assertEquals(true, restored(opened(), "a", "b").jumps(today, 0))
    }

    @Test
    fun `a jump keeps the month that was asked for until the finger moves`() {
        val f = opened()
        // A phone on its side: another month is in the middle at once.
        assertNull(f.scrolled(100, 0, jan, today))
        assertEquals(jan.atDay(1), f.scrolled(100, 5, jan, today))
    }
}
