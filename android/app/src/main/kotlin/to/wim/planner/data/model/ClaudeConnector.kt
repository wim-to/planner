package to.wim.planner.data.model

/**
 * Planner in Claude: the address of Planner's MCP server on the Planner server (worker/src/mcp.js,
 * docs/mcp.md). The same as Windows' lib/claude.js.
 */
object ClaudeConnector {
    const val MCP_URL = "https://planner.wim.to/mcp"
}
