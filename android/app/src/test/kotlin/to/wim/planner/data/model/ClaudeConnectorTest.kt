package to.wim.planner.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ClaudeConnectorTest {
    @Test
    fun `the MCP address is the Planner server and the connector page opens on claude ai`() {
        assertEquals("https://planner.wim.to/mcp", ClaudeConnector.MCP_URL)
        assertEquals("https://claude.ai/settings/connectors", Links.web(ClaudeConnector.CONNECTORS_URL))
        assertNotNull(Links.web(ClaudeConnector.MCP_URL))
    }
}
