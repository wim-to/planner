package to.wim.planner.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import to.wim.planner.R
import to.wim.planner.data.auth.Service
import to.wim.planner.data.repo.LoadError
import to.wim.planner.data.repo.RoutinesState

class RoutinesNoteTest {
    @Test
    fun `routines that could not be read are never shown as none`() {
        fun failed(offline: Boolean) = RoutinesState(loaded = true, error = LoadError(Service.NOTION, "Notion", offline, null))
        assertEquals(R.string.sync_offline_title, routinesNote(failed(true)))
        assertEquals(R.string.sync_failed_title, routinesNote(failed(false)))
        assertNull(routinesNote(RoutinesState()))
        assertNull(routinesNote(RoutinesState(loading = true)))
        assertEquals(R.string.routine_empty_title, routinesNote(RoutinesState(loaded = true)))
    }
}
