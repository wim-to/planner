package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventFormTest {
    @Test
    fun `an existing event can be saved only once something changed`() {
        assertFalse(EventForm.canSave(isNew = false, valid = true, changed = false))
        assertTrue(EventForm.canSave(isNew = false, valid = true, changed = true))
        assertFalse(EventForm.canSave(isNew = false, valid = false, changed = true))
    }

    @Test
    fun `a new event can be made as soon as it is valid`() {
        assertTrue(EventForm.canSave(isNew = true, valid = true, changed = false))
        assertFalse(EventForm.canSave(isNew = true, valid = false, changed = true))
    }

    @Test
    fun `a sent answer saves the other changes or closes the screen`() {
        assertEquals(EventForm.AfterAnswer.SAVE, EventForm.afterAnswer(sent = true, changed = true))
        assertEquals(EventForm.AfterAnswer.CLOSE, EventForm.afterAnswer(sent = true, changed = false))
        assertNull(EventForm.afterAnswer(sent = false, changed = true))
    }
}
