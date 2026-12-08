package to.wim.planner.data.model

/**
 * Planner in Claude: the address of Planner's MCP server on the Planner server (worker/src/mcp.js,
 * docs/mcp.md) and the page in Claude where it is added. The same as Windows' lib/claude.js.
 */
object ClaudeConnector {
    const val MCP_URL = "https://planner.wim.to/mcp"
    const val CONNECTORS_URL = "https://claude.ai/settings/connectors"
}
