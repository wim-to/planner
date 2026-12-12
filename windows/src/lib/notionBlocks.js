// A Notion task's page text (its blocks), shown read-only in the task form (docs/planner-spec.md,
// "Task description"; Wim, 2026-12-12). Only the first blocks as plain lines: headings, paragraphs,
// lists, to-dos, quotes, callouts, code and dividers; everything else (images, tables, child pages,
// embeds) only counts towards "Verder lezen in Notion". Android: NotionBlocks.kt.

/** How many lines the form shows before "Verder lezen in Notion". */
export const BODY_LINES = 12;

const TEXT_TYPES = new Set([
  'paragraph',
  'heading_1',
  'heading_2',
  'heading_3',
  'bulleted_list_item',
  'numbered_list_item',
  'to_do',
  'quote',
  'callout',
  'code',
  'toggle',
]);

const plain = (rich) => (rich || []).map((r) => r.plain_text || '').join('');

/**
 * `{ lines, more }`: the lines to show (`{ kind, text, checked, n }`, `kind` heading, item,
 * number, todo, quote, code, text or divider) and whether the page holds more than is shown
 * (more blocks, a block of another kind, or a next page of blocks).
 */
export function pageBody(blocks, hasMore = false, max = BODY_LINES) {
  const lines = [];
  let more = !!hasMore;
  let n = 0;
  for (const b of blocks || []) {
    if (!b || b.archived || b.in_trash) continue;
    const type = b.type;
    if (type !== 'numbered_list_item') n = 0;
    if (type === 'divider') {
      if (lines.length) lines.push({ kind: 'divider', text: '' });
    } else if (TEXT_TYPES.has(type)) {
      const text = plain(b[type]?.rich_text);
      if (!text.trim() && type === 'paragraph') continue;
      const kind = type.startsWith('heading')
        ? 'heading'
        : type === 'bulleted_list_item' || type === 'toggle'
          ? 'item'
          : type === 'numbered_list_item'
            ? 'number'
            : type === 'to_do'
              ? 'todo'
              : type === 'quote' || type === 'callout'
                ? 'quote'
                : type === 'code'
                  ? 'code'
                  : 'text';
      const line = { kind, text };
      if (kind === 'number') line.n = ++n;
      if (kind === 'todo') line.checked = !!b.to_do?.checked;
      lines.push(line);
      if (b.has_children) more = true;
    } else {
      more = true;
    }
    if (lines.length >= max) {
      more = more || (blocks || []).indexOf(b) < blocks.length - 1;
      break;
    }
  }
  while (lines.length && lines[lines.length - 1].kind === 'divider') lines.pop();
  return { lines, more };
}
