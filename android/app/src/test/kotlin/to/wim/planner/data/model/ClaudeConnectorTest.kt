package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ClaudeConnectorTest {
    @Test
    fun `the MCP address is the Planner server`() {
        assertEquals("https://planner.wim.to/mcp", ClaudeConnector.MCP_URL)
        assertNotNull(Links.web(ClaudeConnector.MCP_URL))
    }
}
