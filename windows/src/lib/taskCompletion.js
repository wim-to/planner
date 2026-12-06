import { statusInfo } from './notion.js';

/**
 * Ticking a task off (Wim, 2026-12-06: always after a confirmation, on every screen and widget):
 * Google Tasks marks it completed, Notion sets the first status of the "Complete" group, ClickUp the
 * list's first "done" (else "closed") status. A task whose source has no such status can't be
 * ticked off from Planner (spec, "Read-only where the service can't hold it"). As Android's
 * `TaskCompletion`.
 */

/** Notion: the status a ticked-off task gets, or null when the database has none in the Complete group. */
export function notionDone(schema) {
  const info = schema && statusInfo(schema);
  return (info && info.done[0]) || null;
}

/** ClickUp: the list's done status, else its closed one. */
export function clickUpDone(statuses) {
  const list = statuses || [];
  return list.find((s) => s.type === 'done') || list.find((s) => s.type === 'closed') || null;
}

/** Whether `task` can be ticked off from Planner; `schema` is its Notion database's, when known. */
export function canComplete(task, schema) {
  if (!task || task.done || task.gOnly) return false;
  if (task.src === 'notion') return !!notionDone(schema);
  return !!task.listId;
}
