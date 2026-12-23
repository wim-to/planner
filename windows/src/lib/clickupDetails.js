// A ClickUp task's extra details, read-only in the task form (docs/planner-spec.md, "ClickUp
// details"; Wim, 2026-12-12, image 8 in project files task-dates/): its description, checklists,
// subtasks, attachments, start date and time estimate. Read from `GET task/{id}` with
// `include_markdown_description` and `include_subtasks`. Android: ClickUpDetails.kt.

import { BODY_LINES } from './notionBlocks.js';
import { dueFromClickUp } from './clickup.js';

const strip = (s) =>
  s
    .replace(/!\[[^[\]]*\]\([^)]{0,2000}\)/g, '')
    .replace(/\[([^[\]]*)\]\([^)]{0,2000}\)/g, '$1')
    .replace(/(\*\*|__|~~|`)/g, '')
    .replace(/(^|\W)[*_]([^*_]+)[*_](?=\W|$)/g, '$1$2')
    .trim();

/**
 * A markdown description as `{ lines, more }` in the shape of lib/notionBlocks.js, so the form shows
 * it the same way: headings, list items, numbered items, to-dos, quotes, code and dividers.
 */
export function markdownBody(md, max = BODY_LINES) {
  const lines = [];
  let more = false;
  let inCode = false;
  const rows = String(md || '').replace(/\r\n?/g, '\n').split('\n');
  for (let i = 0; i < rows.length; i += 1) {
    const raw = rows[i];
    if (/^\s*```/.test(raw)) {
      inCode = !inCode;
      continue;
    }
    if (lines.length >= max) {
      if (raw.trim()) {
        more = true;
        break;
      }
      continue;
    }
    if (inCode) {
      if (raw.trim()) lines.push({ kind: 'code', text: raw.trimEnd() });
      continue;
    }
    const s = raw.trim();
    if (!s) continue;
    let m;
    if (/^(-{3,}|\*{3,}|_{3,})$/.test(s)) {
      if (lines.length) lines.push({ kind: 'divider', text: '' });
    } else if ((m = s.match(/^#{1,6}\s+(.*)$/))) lines.push({ kind: 'heading', text: strip(m[1]) });
    else if ((m = s.match(/^[-*+]\s+\[( |x|X)\]\s+(.*)$/))) lines.push({ kind: 'todo', text: strip(m[2]), checked: m[1] !== ' ' });
    else if ((m = s.match(/^[-*+]\s+(.*)$/))) lines.push({ kind: 'item', text: strip(m[1]) });
    else if ((m = s.match(/^(\d+)[.)]\s+(.*)$/))) lines.push({ kind: 'number', text: strip(m[2]), n: Number(m[1]) });
    else if ((m = s.match(/^>\s?(.*)$/))) lines.push({ kind: 'quote', text: strip(m[1]) });
    else {
      const text = strip(s);
      if (text) lines.push({ kind: 'text', text });
    }
  }
  while (lines.length && lines[lines.length - 1].kind === 'divider') lines.pop();
  return { lines, more };
}

const DONE_TYPES = ['done', 'closed'];

/**
 * The details of a ClickUp task (the `GET task/{id}` answer): `{ body, checklists, subtasks,
 * attachments, start, estimateMin }`. `body` is null without a description; `start` is a date
 * (YYYY-MM-DD) or an ISO moment like the deadline; `estimateMin` whole minutes or null.
 */
export function clickUpDetails(t, tz) {
  const md = t?.markdown_description || t?.text_content || t?.description || '';
  const body = md.trim() ? markdownBody(md) : null;
  const checklists = (t?.checklists || [])
    .map((c) => {
      const items = (c.items || []).filter((x) => x && x.name).map((x) => ({ name: x.name, done: !!x.resolved }));
      return { name: c.name || '', done: items.filter((x) => x.done).length, total: items.length, items };
    })
    .filter((c) => c.total > 0);
  const subtasks = (t?.subtasks || [])
    .filter((s) => s && s.id)
    .map((s) => ({ id: s.id, name: s.name || '', done: DONE_TYPES.includes(s.status?.type), url: s.url || `https://app.clickup.com/t/${s.id}` }));
  const attachments = (t?.attachments || [])
    .filter((a) => a && a.url && !a.deleted)
    .map((a) => ({ title: a.title || a.url.split('/').pop() || a.url, url: a.url }));
  const start = dueFromClickUp(t?.start_date, tz);
  const est = Number(t?.time_estimate);
  const estimateMin = Number.isFinite(est) && est > 0 ? Math.round(est / 60000) : null;
  return { body, checklists, subtasks, attachments, start, estimateMin };
}
