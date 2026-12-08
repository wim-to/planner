// Planner in Claude: the address of Planner's MCP server on the Planner server (worker/src/mcp.js,
// docs/mcp.md) and the page in Claude where it is added. The Android app has the same in
// data/model/ClaudeConnector.kt.

export const MCP_URL = 'https://planner.wim.to/mcp';
export const CLAUDE_CONNECTORS_URL = 'https://claude.ai/settings/connectors';

/**
 * Copies text without the Clipboard API: the desktop app allows the page no permissions, so a
 * hidden text field is selected and copied. Returns whether it worked.
 */
export function copyText(text, doc = globalThis.document) {
  if (!doc) return false;
  const field = doc.createElement('textarea');
  field.value = text;
  field.setAttribute('readonly', '');
  field.style.position = 'fixed';
  field.style.opacity = '0';
  doc.body.appendChild(field);
  field.select();
  let ok;
  try {
    ok = doc.execCommand('copy');
  } catch {
    ok = false;
  }
  field.remove();
  return !!ok;
}
