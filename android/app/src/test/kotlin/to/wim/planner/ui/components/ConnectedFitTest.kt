package to.wim.planner.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectedFitTest {
    private fun fit(label: Float, slot: Float) = ConnectedFit.fit(label, slot, iconWidth = 26f, fullPadding = 48f, smallPadding = 16f)

    @Test
    fun `the check shows only when the widest label fits beside it`() {
        assertEquals(ConnectedFit.Fit(true, ConnectedFit.Padding.FULL), fit(label = 80f, slot = 160f))
    }

    @Test
    fun `a label that would wrap next to the check loses the check, not its line`() {
        // "Deze maand" on a phone: fits with padding, not with the check as well.
        assertEquals(ConnectedFit.Fit(false, ConnectedFit.Padding.FULL), fit(label = 100f, slot = 160f))
    }

    @Test
    fun `a label too wide for the full padding gets the small padding`() {
        assertEquals(ConnectedFit.Fit(false, ConnectedFit.Padding.SMALL), fit(label = 130f, slot = 160f))
    }
}
