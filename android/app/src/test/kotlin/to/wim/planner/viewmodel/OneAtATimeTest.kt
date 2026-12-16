package to.wim.planner.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneAtATimeTest {
    @Test
    fun `a second take while the first runs is refused`() {
        val gate = OneAtATime()
        assertTrue(gate.take("timer"))
        assertFalse(gate.take("timer"))
        assertTrue(gate.take("routine-1"))
    }

    @Test
    fun `after release it can run again`() {
        val gate = OneAtATime()
        assertTrue(gate.take("timer"))
        gate.release("timer")
        assertTrue(gate.take("timer"))
    }
}
