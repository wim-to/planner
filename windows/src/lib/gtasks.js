// Google Tasks v1 client (spec section 4, "Google Tasks task"). Uses the Google sign-in through the
// platform door's `gtasks` service (https://www.googleapis.com/tasks/v1/). Like ClickUp, the
// planning lives in Planner's synced `planning` document; title, notes, due date and completion
// are written to Google Tasks.

import { call } from './google.js';
import { taskKey } from './planning.js';
import { isDateOnly, parseAny, ymd } from './dates.js';

const enc = encodeURIComponent;
const MAX_PAGES = 20;

/** Google keeps `due` as a date only: the YYYY-MM-DD part, or null. */
export function dueFromGoogle(due) {
  return typeof due === 'string' && /^\d{4}-\d{2}-\d{2}/.test(due) ? due.slice(0, 10) : null;
}

/**
 * Google's own deadline (a day, no time): the Tasks API answers it as `deadline: {date: {year,
 * month, day}}` (not in Google's reference yet, seen 2026-12-06). The API ignores it on a write, so
 * it is read-only in Planner.
 */
export function deadlineFromGoogle(deadline) {
  const d = deadline && deadline.date;
  if (!d || !Number.isInteger(d.year) || !Number.isInteger(d.month) || !Number.isInteger(d.day)) return null;
  if (d.month < 1 || d.month > 12 || d.day < 1 || d.day > 31) return null;
  return `${d.year}-${String(d.month).padStart(2, '0')}-${String(d.day).padStart(2, '0')}`;
}

/** A deadline (YYYY-MM-DD or a moment) as Google's `due`; a moment becomes its local date. */
export function dueToGoogle(value) {
  if (!value) return null;
  const day = isDateOnly(value) ? value : ymd(parseAny(value));
  return `${day}T00:00:00.000Z`;
}

/** Google Tasks itself: where a task without a link of its own opens. */
export const GOOGLE_TASKS_HOME = 'https://tasks.google.com/';
/**
 * A task's link. A repeating task only Google's sync service shows (`gOnly`) has no link that
 * opens it, so it opens Google Tasks itself (Wim, 2026-12-04).
 */
export const taskUrl = (t) => (t.gOnly ? GOOGLE_TASKS_HOME : t.webViewLink || `https://tasks.google.com/task/${t.id}`);

export function taskFromGoogleTasks(t, { projectId, listId, listName = '', plans }) {
  const plan = (plans || {})[t.id] || {};
  return {
    key: taskKey('gtasks', t.id),
    src: 'gtasks',
    id: t.id,
    title: t.title || '',
    notes: t.notes || '',
    url: taskUrl(t),
    projectId,
    listId,
    listName,
    ps: plan.ps || null,
    pe: plan.pe || null,
    deadline: dueFromGoogle(t.due),
    // Google's own deadline; withDateModel makes it the deadline once the date is the planning.
    gDeadline: deadlineFromGoogle(t.deadline),
    status: null,
    done: t.status === 'completed' || !!t.deleted,
    // When it was completed (RFC 3339), for the summary strip (lib/stats.js).
    doneAt: t.completed || null,
    parent: t.parent || null,
    // As Google said it, for a change that has to wait (lib/outboxFields.js).
    seen: { title: t.title || '', notes: t.notes || '', due: t.due || null, status: t.status || 'needsAction' },
    // Only Google's sync service shows it (gtasktimes.js googleOnlyTasks): the Tasks API can't change it.
    ...(t.gOnly ? { gOnly: true } : {}),
  };
}

export function createGoogleTasks(request) {
  const c = (req) => call(request, 'gtasks', req);
  async function paged(path, query) {
    const out = [];
    let pageToken;
    for (let page = 0; page < MAX_PAGES; page += 1) {
      const data = await c({ path, query: { ...query, maxResults: 100, pageToken } });
      out.push(...(data.items || []));
      pageToken = data.nextPageToken;
      if (!pageToken) break;
    }
    return out;
  }
  return {
    lists: async () => (await paged('users/@me/lists', {})).map((l) => ({ id: l.id, name: l.title || '' })),
    /** The tasks of a list: open ones only, or (`openOnly` false) completed ones too. */
    /** The tasks of a list completed since [since] (Date), for the summary strip. */
    doneTasks: (listId, since) => paged(`lists/${enc(listId)}/tasks`, { showCompleted: true, showHidden: true, completedMin: since.toISOString() }),
    tasks: (listId, openOnly = true) => paged(`lists/${enc(listId)}/tasks`, openOnly ? { showCompleted: false, showHidden: false } : { showCompleted: true, showHidden: true }),
    create: (listId, body) => c({ method: 'POST', path: `lists/${enc(listId)}/tasks`, body }),
    patch: (listId, id, body) => c({ method: 'PATCH', path: `lists/${enc(listId)}/tasks/${enc(id)}`, body }),
    remove: (listId, id) => c({ method: 'DELETE', path: `lists/${enc(listId)}/tasks/${enc(id)}` }),
  };
}
