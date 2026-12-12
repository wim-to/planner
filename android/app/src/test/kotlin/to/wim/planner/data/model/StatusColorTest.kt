package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatusColorTest {
    @Test fun `Notion colour names become Notion text colours`() {
        assertEquals(0xFF448361, StatusColor.of("green"))
        assertEquals(0xFFD44C47, StatusColor.of("red_background"))
        assertEquals(0xFF787774, StatusColor.of("default"))
    }

    @Test fun `a ClickUp hex colour stays as it is, nothing or an unknown name gives null`() {
        assertEquals(0xFF87909E, StatusColor.of("#87909e"))
        assertEquals(0xFFAABBCC, StatusColor.of("#abc"))
        assertNull(StatusColor.of(""))
        assertNull(StatusColor.of("sparkly"))
    }
}
