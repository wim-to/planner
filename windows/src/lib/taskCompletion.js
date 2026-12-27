import { statusInfo } from './notion.js';

/**
 * Ticking a task off (Wim, 2026-12-06: always after a confirmation, on every screen and widget):
 * Google Tasks marks it completed, Notion sets the status chosen for the database (`notionDone`), ClickUp the
 * list's first "done" (else "closed") status. A task whose source has no such status can't be
 * ticked off from Planner (spec, "Read-only where the service can't hold it"). As Android's
 * `TaskCompletion`. An occurrence of a repeating Google task that only Google's sync service shows is
 * ticked off through the Planner server (2026-12-27).
 */

/** Notion: the names of the database's Complete group statuses, in its order. */
export function notionChoices(schema) {
  const info = schema && statusInfo(schema);
  return info ? info.done : [];
}

/**
 * Notion: the status a ticked-off task gets: the one chosen for its database (`chosen`, the source's
 * "Status bij voltooien") while the Complete group still has it, else the group's only status. Null
 * when the group holds more and none is chosen: Planner asks, never guesses (Wim, 2026-12-11), or
 * when the database has no Complete status.
 */
export function notionDone(schema, chosen) {
  const choices = notionChoices(schema);
  if (chosen && choices.includes(chosen)) return chosen;
  return choices.length === 1 ? choices[0] : null;
}

/** The statuses to ask for when `task` is ticked off: its Complete group's, when none is set for its database (`source`); else none. */
export function askFor(task, schema, source) {
  if (!task || task.src !== 'notion' || notionDone(schema, source && source.doneStatus)) return [];
  const choices = notionChoices(schema);
  return choices.length > 1 ? choices : [];
}

/** ClickUp: the list's done status, else its closed one. */
export function clickUpDone(statuses) {
  const list = statuses || [];
  return list.find((s) => s.type === 'done') || list.find((s) => s.type === 'closed') || null;
}

/** Whether `task` can be ticked off from Planner; `schema` is its Notion database's, when known. */
export function canComplete(task, schema) {
  if (!task || task.done) return false;
  if (task.src === 'notion') return notionChoices(schema).length > 0;
  return !!task.listId;
}
