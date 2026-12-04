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

/** Counts for the summary line. */
export function testCounts(times) {
  const open = Object.values(times || {}).filter((t) => t && !t.done);
  return { tasks: open.length, timed: open.filter((t) => t.time).length, recurring: open.filter((t) => t.recurring).length };
}
