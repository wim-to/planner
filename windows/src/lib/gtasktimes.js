// Google Tasks times, an advanced option that is off until the user connects it (Wim, 2026-12-04;
// spec section 4, "Google Tasks times"). The Google Tasks API keeps only a task's day. The Planner
// server reads and writes the real time in Google's internal sync service with a sign-in the user
// pastes once (worker/src/gtasktimes.js). Here: matching Google's times to Planner's tasks.

import { addMinutes, offsetISO } from './dates.js';

/** Where the user gets the temporary sign-in token. */
export const EMBEDDED_SETUP = 'https://accounts.google.com/EmbeddedSetup';

/** The server calls, through the platform door (`request('gtasktimes', …)`). */
export function createGtaskTimesClient(request) {
  const call = async (method, path, body, query) => {
    const r = await request('gtasktimes', { method, path, ...(body ? { body } : {}), ...(query ? { query } : {}) });
    if (r.status >= 200 && r.status < 300) return r.data || {};
    const e = new Error((r.data && r.data.error) || `HTTP ${r.status}`);
    e.status = r.status;
    e.code = (r.data && r.data.error) || null;
    e.google = (r.data && r.data.google) || null;
    e.expired = (r.data && Array.isArray(r.data.expired) && r.data.expired) || null;
    throw e;
  };
  return {
    // `lists`: the Tasks API ids of Planner's Google Tasks sources, so the server can check the
    // pasted sign-in belongs to one of them (any of the user's Google accounts).
    connect: (email, token, lists = []) => call('POST', 'connect', { email: String(email).trim(), token: cleanToken(token), lists }),
    /** Forgets one Google account's connection (by its e-mail). */
    disconnect: (email) => call('DELETE', 'connect', null, { email }),
    tasks: () => call('GET', 'tasks'),
    /** Sets a task's day and time in Google (`time` null: a whole day). */
    setTime: (id, date, time, tz, email) => call('PUT', 'time', { id, date, time: time || null, tz, ...(email ? { email } : {}) }),
    /** Sets (or, `date` null, clears) a task's deadline in Google: a day, Google keeps no time. */
    setDeadline: (id, date, tz, email) => call('PUT', 'deadline', { id, date: date || null, tz, ...(email ? { email } : {}) }),
    /**
     * Ticks one occurrence of a repeating task off in Google, or opens it again (`version`: what the
     * tick answered). The rest of the series stays; the server checks that.
     */
    setDone: (id, done, email, version) => call('PUT', 'done', { id, done, ...(email ? { email } : {}), ...(version != null ? { version } : {}) }),
  };
}

/** The pasted cookie value: without spaces, quotes or a leading "oauth_token=". */
export function cleanToken(value) {
  return String(value || '')
    .trim()
    .replace(/^oauth_token=/, '')
    .replace(/^["']|["']$/g, '')
    .replace(/\s+/g, '');
}

/** The translation key for a failed server call. */
export function errorKey(e) {
  const code = e && e.code;
  if (code === 'refused') return 'gtt.errRefused';
  if (code === 'other_account') return 'gtt.errOtherAccount';
  if (code === 'expired' || (e && e.status === 410)) return 'gtt.errExpired';
  if (code === 'unreachable') return 'gtt.errUnreachable';
  if (code === 'invalid_request') return 'gtt.errInvalid';
  if (code === 'unknown_outcome') return 'gtt.errUnknown';
  if (code === 'series_changed') return 'gtt.errSeries';
  return 'gtt.errOther';
}

/**
 * Google's tasks (the server's answer) indexed for matching: by id in both forms, and by title and
 * day for an occurrence of a repeating task, whose own id the Tasks API never shows.
 */
export function timesIndex(times) {
  const byId = new Map();
  const byTitleDay = new Map();
  for (const [id, t] of Object.entries(times || {})) {
    if (!t || t.done) continue;
    byId.set(id, t);
    if (t.raw) byId.set(t.raw, t);
    if (t.title && t.date) {
      const key = `${t.title}\u0000${t.date}`;
      if (!byTitleDay.has(key)) byTitleDay.set(key, t);
    }
  }
  return { byId, byTitleDay };
}

/**
 * Google's entry for a Planner task, or null: by id (either form), else, for an occurrence of a
 * repeating task, by title and `day` (the task's Google date), only in the task's own list: Google
 * Tasks times hold one Google account, and another account's list can have a task with the same
 * title and day (2026-12-06: a work list showed the personal list's "Afval").
 */
export function googleEntry(index, task, day) {
  if (!index || !task || task.src !== 'gtasks') return null;
  const byId = index.byId.get(task.id);
  if (byId) return byId;
  if (!day) return null;
  const t = index.byTitleDay.get(`${task.title}\u0000${day}`);
  return t && sameList(t, task.listId) ? t : null;
}

/** Whether Google's entry is in the Tasks API list `listId` (an entry or task without one: unknown, so yes). */
const sameList = (t, listId) => !t.list || !listId || t.list === listId;

/**
 * The open tasks of the Tasks API that Google's times (`index`) don't know: made in Google after those
 * were read. Shown as they are, one would stand there without its time first (2026-12-27).
 */
export const withoutTimes = (list, index) => (index ? (list || []).filter((x) => !x.done && x.serviceDate && !googleEntry(index, x, x.serviceDate)).map((x) => x.id) : []);

/** How often Google's times are read again for the same task they don't know (another account's never will be). */
export const ASK_TIMES = 3;

/** Whether to read the times again for the tasks `ids`; `asked` (id to count) remembers for which it was done. */
export function askAgain(ids, asked) {
  const now = ids.filter((id) => (asked.get(id) || 0) < ASK_TIMES);
  for (const id of now) asked.set(id, (asked.get(id) || 0) + 1);
  return now.length > 0;
}

/**
 * A Google Tasks task with what only Google's sync service knows: the time of its date, while the
 * days agree, on the planning (shown without an end, the block an hour long) or the deadline,
 * whichever uses Google's date (taskDates.js), and Google's own deadline (a day; Google keeps no
 * time for it) where that is the deadline or the planning. `gRecurring` says the task
 * repeats: Planner can't write its date or time to Google, so they are read-only.
 */
export function withGoogleTime(task, index) {
  if (!task || task.src !== 'gtasks') return task;
  const day = task.serviceDate || null;
  const entry = googleEntry(index, task, day);
  if (!entry) return task;
  // A task from an older cache has no fields yet: Google's date as the planning, its deadline as the deadline.
  const { planField = 'date', dueField = 'deadline' } = task;
  const own = entry.deadline || task.gDeadline || null;
  const out = { ...task, gRecurring: !!entry.recurring, ...(dueField === 'deadline' && { deadline: own }), ...(planField === 'deadline' && { ps: own, pe: null }) };
  if (!day || entry.date !== day || !entry.time || entry.at == null) return out;
  const at = new Date(entry.at * 1000);
  return { ...out, ...(planField === 'date' && { ps: offsetISO(at), pe: offsetISO(addMinutes(at, 60)) }), ...(dueField === 'date' && { deadline: offsetISO(at) }), gTime: entry.time };
}

/**
 * A task planned in a date field of its service (ClickUp's or Google's): the service keeps no
 * end, so Planner shows only the start (Wim, 2026-12-04); in the calendar its block is one row high (`noEnd`).
 */
export const startOnly = (task) => !!(task && task.planWhere === 'service');

/**
 * Whether Google's sync service (Google Tasks times) can write this task's time: connected, and
 * the task is in its last answer. A repeating task never (the server refuses it).
 */
export const googleTimeWritable = (task, connected, index) => !!(connected && index && task && task.src === 'gtasks' && !task.gOnly && !task.gRecurring && index.byId.has(task.id));

/**
 * What Planner can change of a task's planning (Wim, 2026-12-04: "what can't be written to the
 * service is read-only, for every service"; only a planning the service has no field for lives in
 * Planner): 'all' (day and time), 'day' (a day without a time) or 'none' (read-only).
 * - Notion with a planning property, or planning in Planner (no planning field in the service): all.
 * - ClickUp's start or due date as the planning: all (a day or a moment).
 * - No planning (the source's choice): none.
 * - Google Tasks' date as the planning: a repeating task none (the Tasks API can't change it); a
 *   time only where Google Tasks times can write it, else the day.
 * - Google's own deadline as the planning: as deadlineAccess, a day through Google Tasks times.
 */
export function planAccess(task, { timesConnected = false, index = null } = {}) {
  if (!task || task.planWhere === 'none') return 'none';
  if (task.src === 'notion' && task.planWhere !== 'planner' && !task.planningProp) return 'none';
  if (task.src !== 'gtasks' || task.planWhere !== 'service') return 'all';
  if (task.gOnly || task.gRecurring) return 'none';
  if (task.planField === 'deadline') return googleTimeWritable(task, timesConnected, index) ? 'day' : 'none';
  return googleTimeWritable(task, timesConnected, index) ? 'all' : 'day';
}

/**
 * What Planner can change of a task's deadline, by the same rule: a deadline kept in Planner, and
 * Notion's and ClickUp's, the day and time; Google's date as the deadline as for a planning; Google's
 * own deadline a day (Google keeps no time for it), written through Google's sync service
 * (the Tasks API ignores it), so only with Google Tasks times connected; a repeating task never
 * (Google refuses a deadline on it).
 */
export function deadlineAccess(task, { timesConnected = false, index = null } = {}) {
  if (!task || task.dueWhere === 'none') return 'none';
  if (task.src !== 'gtasks' || task.dueWhere === 'planner') return 'all';
  if (task.dueField === 'date') return task.gOnly || task.gRecurring ? 'none' : googleTimeWritable(task, timesConnected, index) ? 'all' : 'day';
  return googleTimeWritable(task, timesConnected, index) ? 'day' : 'none';
}

/**
 * The tasks of one Google Tasks list that only Google's sync service shows: the Tasks API leaves
 * most repeating tasks out. `list` is what the Tasks API gave for the list (Planner's tasks, ids
 * in the API's form), `listId` the Tasks API id of the list. Only Google's entries of that list
 * count: Google Tasks times hold one Google account, and a source of another account (or another
 * list) must never get its tasks (2026-12-06: the work project showed the personal account's
 * repeating tasks). Google's list ids are in the Tasks API's form, so they match `listId`; should
 * they not, the list holding the source's own tasks (matched by id, so the same account). Per repeating series the first open occurrence comes back
 * (as the Google Tasks app shows it), unless the API already gave one of the series. Never a task
 * without a series: the Tasks API gives every single task, so one it leaves out was deleted. Shaped as the Tasks API's answer, with `gOnly`: the
 * Tasks API can't change these, so in Planner they can only be ticked off (`setDone`).
 */
export function googleOnlyTasks(list, times, listId) {
  const open = Object.entries(times || {}).filter(([, t]) => t && !t.done && t.date);
  if (!open.length) return [];
  const byId = new Map();
  for (const [id, t] of open) {
    byId.set(id, t);
    if (t.raw) byId.set(t.raw, t);
  }
  const seen = new Set((list || []).map((x) => `${x.title}\u0000${x.serviceDate || ''}`));
  const matched = (list || []).map((x) => byId.get(x.id) || null).filter(Boolean);
  const lists = new Set();
  if (listId && open.some(([, t]) => t.list === listId)) lists.add(listId);
  else for (const t of matched) if (t.list) lists.add(t.list);
  if (!lists.size) return [];
  const shown = new Set(matched.map((t) => t.series).filter(Boolean));
  const first = new Map();
  for (const [id, t] of open) {
    if (!lists.has(t.list)) continue;
    if (matched.includes(t) || seen.has(`${t.title}\u0000${t.date}`)) {
      if (t.series) shown.add(t.series);
      continue;
    }
    // Only an occurrence of a repeating task: a single task the Tasks API doesn't give is gone (deleted,
    // Wim 2026-12-05: it came back after a delete). The Tasks API decides what exists.
    if (!t.series) continue;
    const group = t.series;
    const cur = first.get(group);
    if (!cur || t.date < cur.t.date) first.set(group, { id, t });
  }
  return [...first.entries()]
    .filter(([group]) => !shown.has(group))
    .sort((a, b) => (a[1].t.date < b[1].t.date ? -1 : 1))
    .map(([, { id, t }]) => ({ id, title: t.title || '', due: `${t.date}T00:00:00.000Z`, status: 'needsAction', gOnly: true }));
}

const sameEmail = (a, b) => !!a && !!b && String(a).toLowerCase() === String(b).toLowerCase();

/**
 * The Google accounts the server holds a Google Tasks times connection for, from its last answer
 * (`accounts`; an answer from before 2026-12-06 named one `email`).
 */
export function timesAccounts(state) {
  if (!state || !state.connected) return [];
  if (Array.isArray(state.accounts)) return state.accounts.filter((a) => a && a.email && !a.expired);
  return state.email ? [{ email: state.email }] : [];
}

/**
 * The state after an answer of the server (`answer`, or the error `failed`) on top of `prev`:
 * Google accounts whose sign-in Google stopped accepting stay in `expiredEmails` until they are
 * connected again, so their Settings page can say so.
 */
export function nextTimesState(prev, answer, failed) {
  const before = (prev && prev.expiredEmails) || [];
  if (failed) {
    if (failed.status !== 410) return { ...(prev || { connected: false }), error: failed };
    const gone = failed.expired || timesAccounts(prev).map((a) => a.email);
    return { connected: false, expired: true, expiredEmails: [...new Set([...before, ...gone])] };
  }
  const live = timesAccounts(answer).map((a) => a.email);
  const gone = ((answer && answer.accounts) || []).filter((a) => a && a.expired).map((a) => a.email);
  const expiredEmails = [...new Set([...before, ...gone])].filter((e) => !live.some((x) => sameEmail(x, e)));
  return { ...answer, expiredEmails };
}

/**
 * What one Google account's Settings page shows of Google Tasks times: connected, its sign-in no
 * longer accepted, the last error, and the counts of its tasks. `email`: the account's address;
 * `others`: the addresses of every Google account, given for the main account, whose page also
 * shows a connection that matches none of them (one made before connections were per account).
 */
export function accountTimes(state, email, others = null) {
  const accounts = timesAccounts(state);
  const mine = (a) => sameEmail(a.email, email) || (!!others && !others.some((o) => sameEmail(o, a.email)));
  const hit = accounts.find(mine);
  const tasks = hit ? Object.fromEntries(Object.entries((state && state.tasks) || {}).filter(([, x]) => !x.email || sameEmail(x.email, hit.email))) : {};
  const expired = !hit && ((state && state.expiredEmails) || []).some((e) => sameEmail(e, email));
  const failed = hit && hit.error ? { code: hit.error, google: hit.google || null } : !hit && state && state.error ? state.error : null;
  return { connected: !!hit, email: hit ? hit.email : email, expired, error: failed, counts: testCounts(tasks) };
}

/**
 * The address under which Google Tasks times can write to the lists of the Google account `acct`, or
 * null: decides whether a new task there can get a deadline and a time (Wim, 2026-12-28). `list`:
 * every Google account ({acct, name, main}); `primary`: the main account's address when its sign-in
 * gave none.
 */
export function timesEmailOf(state, list, acct, primary = '') {
  const account = (list || []).find((a) => a.acct === acct);
  if (!account) return null;
  const email = account.name || (account.main ? primary : '') || '';
  const mine = accountTimes(state, email, account.main ? list.map((a) => a.name).filter(Boolean) : null);
  return mine.connected ? mine.email : null;
}

/** Counts for the summary line. */
export function testCounts(times) {
  const open = Object.values(times || {}).filter((t) => t && !t.done);
  return { tasks: open.length, timed: open.filter((t) => t.time).length, recurring: open.filter((t) => t.recurring).length };
}
