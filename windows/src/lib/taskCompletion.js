import { statusInfo } from './notion.js';

/**
 * Ticking a task off (Wim, 2026-12-06: always after a confirmation, on every screen and widget):
 * Google Tasks marks it completed, Notion sets the "Complete" group's done status (`pickDone`), ClickUp the
 * list's first "done" (else "closed") status. A task whose source has no such status can't be
 * ticked off from Planner (spec, "Read-only where the service can't hold it"). As Android's
 * `TaskCompletion`.
 */

// Names that say "finished" and names of the other kinds of status a Complete group can hold
// (on hold, cancelled, archived, …), in the app's languages and English.
const DONE_WORD = /(^|[^\p{L}])(done|complete|completed|finished|gereed|klaar|voltooid|afgerond|afgewerkt|gedaan|erledigt|fertig|abgeschlossen|termin[ée]e?|fait|hecho|completado|terminado|fatto|completato|finito)($|[^\p{L}])/iu;
const NOT_DONE_WORD = /hold|wacht|pauze|pause|cancel|annul|geannuleerd|abgebrochen|storniert|archiv|abandon|skip|wont|won't|reject|afgewezen|dropped|duplic|blocked|geblokkeerd/i;

/**
 * The option of a Complete group a ticked-off task gets: one whose name says it is done, else a green
 * one, else the first that isn't "on hold", "cancelled" or the like, else the first. Notion lets a
 * Complete group hold such statuses too, and in any order (Wim, 2026-12-11: "On hold" came first).
 * `options`: [{name, color}] in the database's order.
 */
export function pickDone(options) {
  const list = (options || []).filter((o) => o && o.name);
  const ok = list.filter((o) => !NOT_DONE_WORD.test(o.name));
  return (
    ok.find((o) => DONE_WORD.test(o.name)) ||
    ok.find((o) => o.color === 'green') ||
    ok[0] ||
    list[0] ||
    null
  )?.name ?? null;
}

/** Notion: the status a ticked-off task gets, or null when the database has none in the Complete group. */
export function notionDone(schema) {
  const info = schema && statusInfo(schema);
  if (!info) return null;
  const done = new Set(info.done);
  return pickDone(info.options.filter((o) => done.has(o.name)));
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
