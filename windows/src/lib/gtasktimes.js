// Google Tasks times, an advanced option that is off until the user connects it (Wim, 2026-12-04;
// spec section 4, "Google Tasks times"). The Google Tasks API keeps only a task's day. The Planner
// server reads and writes the real time in Google's internal sync service with a sign-in the user
// pastes once (worker/src/gtasktimes.js). Here: matching Google's times to Planner's tasks.

import { addMinutes, isDateOnly, offsetISO, parseAny } from './dates.js';

/** Where the user gets the temporary sign-in token. */
export const EMBEDDED_SETUP = 'https://accounts.google.com/EmbeddedSetup';

/** The server calls, through the platform door (`request('gtasktimes', …)`). */
export function createGtaskTimesClient(request) {
  const call = async (method, path, body) => {
    const r = await request('gtasktimes', { method, path, ...(body ? { body } : {}) });
    if (r.status >= 200 && r.status < 300) return r.data || {};
    const e = new Error((r.data && r.data.error) || `HTTP ${r.status}`);
    e.status = r.status;
    e.code = (r.data && r.data.error) || null;
    e.google = (r.data && r.data.google) || null;
    throw e;
  };
  return {
    // `lists`: the Tasks API ids of Planner's Google Tasks sources, so the server can check the
    // pasted sign-in belongs to one of them (any of the user's Google accounts).
    connect: (email, token, lists = []) => call('POST', 'connect', { email: String(email).trim(), token: cleanToken(token), lists }),
    disconnect: () => call('DELETE', 'connect'),
    tasks: () => call('GET', 'tasks'),
    /** Sets a task's day and time in Google (`time` null: a whole day). */
    setTime: (id, date, time, tz) => call('PUT', 'time', { id, date, time: time || null, tz }),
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

/** Google's entry for a Planner task on its day, or null. `day` is the task's Google day. */
export function googleEntry(index, task, day) {
  if (!index || !task || task.src !== 'gtasks' || !day) return null;
  const hit = index.byId.get(task.id) || index.byTitleDay.get(`${task.title}\u0000${day}`) || null;
  return hit && hit.date === day ? hit : null;
}

/**
 * A Google Tasks task with Google's real time applied. The day Google's API gives is kept as
 * `gDay` (for a deadline, which gets the time), so this can be applied again. With the planning model ('service') the time becomes the
 * planning, as long as the plan's length (1 hour without one); otherwise it becomes the deadline's
 * time. `gRecurring` says the task repeats: Planner can't write its time to Google.
 */
export function withGoogleTime(task, index, plans = {}) {
  if (!task || task.src !== 'gtasks') return task;
  const day = task.planWhere === 'service' ? task.serviceDate : task.gDay || (task.deadline && isDateOnly(task.deadline) ? task.deadline : null);
  const entry = googleEntry(index, task, day);
  if (!entry) return task;
  const out = { ...task, gDay: day, gRecurring: !!entry.recurring };
  // A repeating task keeps the planning Planner gave it: Google's time can't be changed from
  // Planner, so Planner's own day and time win over it (Wim, 2026-12-04).
  const own = task.planWhere === 'service' && entry.recurring ? plans[task.id] : null;
  if (own && own.ps) return { ...out, ps: own.ps, pe: own.pe || null };
  if (!entry.time || entry.at == null) return out;
  const at = new Date(entry.at * 1000);
  if (task.planWhere === 'service') {
    const plan = plans[task.id];
    const start = plan && plan.ps && !isDateOnly(plan.ps) ? parseAny(plan.ps) : null;
    const end = plan && plan.pe ? parseAny(plan.pe) : null;
    const minutes = start && end && end > start ? Math.round((end - start) / 60000) : 60;
    return { ...out, ps: offsetISO(at), pe: offsetISO(addMinutes(at, minutes)), gTime: entry.time };
  }
  return { ...out, deadline: offsetISO(at), gTime: entry.time };
}

/**
 * A Google task planned in Google Tasks itself: Google keeps no end, so Planner shows only the
 * start (Wim, 2026-12-04); its block keeps its length in the calendar. Planned in Planner (a
 * conscious choice), it keeps its end.
 */
export const startOnly = (task) => !!(task && task.src === 'gtasks' && task.planWhere === 'service');

/**
 * The tasks of one Google Tasks list that only Google's sync service shows: the Tasks API leaves
 * most repeating tasks out. `list` is what the Tasks API gave for the list (Planner's tasks, ids
 * in the API's form). Google's list for it is the one holding those tasks; with none of them to go
 * by, the only list Google's answer has. Per repeating series the first open occurrence comes back
 * (as the Google Tasks app shows it), unless the API already gave one of the series; a task without
 * a series only when the API didn't give it. Shaped as the Tasks API's answer, with `gOnly`: the
 * Tasks API can't change these, so Planner only plans them.
 */
export function googleOnlyTasks(list, times) {
  const open = Object.entries(times || {}).filter(([, t]) => t && !t.done && t.date);
  if (!open.length) return [];
  const byId = new Map();
  for (const [id, t] of open) {
    byId.set(id, t);
    if (t.raw) byId.set(t.raw, t);
  }
  const seen = new Set((list || []).map((x) => `${x.title}\u0000${x.serviceDate || x.gDay || (x.deadline ? String(x.deadline).slice(0, 10) : '')}`));
  const matched = (list || []).map((x) => byId.get(x.id) || null).filter(Boolean);
  const lists = new Set(matched.map((t) => t.list).filter(Boolean));
  if (!lists.size) {
    const all = new Set(open.map(([, t]) => t.list));
    if (all.size !== 1) return [];
    lists.add([...all][0]);
  }
  const shown = new Set(matched.map((t) => t.series).filter(Boolean));
  const first = new Map();
  for (const [id, t] of open) {
    if (!lists.has(t.list)) continue;
    if (matched.includes(t) || seen.has(`${t.title}\u0000${t.date}`)) {
      if (t.series) shown.add(t.series);
      continue;
    }
    const group = t.series || `id:${id}`;
    const cur = first.get(group);
    if (!cur || t.date < cur.t.date) first.set(group, { id, t });
  }
  return [...first.entries()]
    .filter(([group]) => !shown.has(group))
    .sort((a, b) => (a[1].t.date < b[1].t.date ? -1 : 1))
    .map(([, { id, t }]) => ({ id, title: t.title || '', due: `${t.date}T00:00:00.000Z`, status: 'needsAction', gOnly: true }));
}

/**
 * For the connect panel: the list ids of Planner's Google Tasks sources and the Google account to
 * suggest, the one those sources use most (an extra account's name is its e-mail address).
 */
export function connectHints(sources, googleAccounts) {
  const gt = (sources || []).filter((s) => s && s.type === 'gtasks' && s.id);
  const count = new Map();
  for (const s of gt) {
    const acct = s.acct || 'main';
    count.set(acct, (count.get(acct) || 0) + 1);
  }
  const top = [...count.entries()].sort((a, b) => b[1] - a[1])[0];
  const accounts = googleAccounts || [];
  const account = top ? accounts.find((a) => (top[0] === 'main' ? a.main : a.acct === top[0])) : accounts.find((a) => a.main);
  return { lists: [...new Set(gt.map((s) => s.id))], email: (account && account.name) || '' };
}

/**
 * Under which Google account Settings shows Google Tasks times: the connected one (by its e-mail),
 * else the account Planner's Google Tasks lists use most, else the main one. `'main'` or an
 * extra account's `acct`.
 */
export function gttHost(googleAccounts, sources, state) {
  const accounts = googleAccounts || [];
  const same = (a, email) => !!email && !!a.name && a.name.toLowerCase() === String(email).toLowerCase();
  const email = state && state.connected ? state.email : connectHints(sources, accounts).email;
  const host = accounts.find((a) => same(a, email));
  return host && !host.main ? host.acct : 'main';
}

/** Counts for the summary line. */
export function testCounts(times) {
  const open = Object.values(times || {}).filter((t) => t && !t.done);
  return { tasks: open.length, timed: open.filter((t) => t.time).length, recurring: open.filter((t) => t.recurring).length };
}
