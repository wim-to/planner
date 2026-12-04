// Google Tasks times, a test that is off until the user connects it (Wim, 2026-12-04; spec section 4,
// "Google Tasks times (test)"). The Google Tasks API keeps only a task's day. The Planner server can
// read the real time from Google's internal sync service with a sign-in the user pastes once
// (worker/src/gtasktimes.js). This first step only reads and shows what it found in Settings.
// Desktop and web only for now, like the calendar sync.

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
  return 'gtt.errOther';
}

/**
 * What the test found, for Settings: the open tasks of the loaded Google Tasks lists with their
 * time or repeat, sorted by day and time. `known` is Planner's task list. A task is matched by id
 * (either form, see the worker); an occurrence of a repeating task has its own id that the Tasks
 * API doesn't show, so it is matched by title and day instead (`via: 'title'`). A repeat series
 * shows once, at its first occurrence, with the number of later ones in `more`. A row Planner
 * doesn't know keeps the title Google gave (`known: false`).
 */
export function testRows(times, known) {
  const mine = (known || []).filter((x) => x.src === 'gtasks');
  const byId = new Map(mine.map((x) => [x.id, x]));
  const byTitleDay = new Map(mine.map((x) => [`${x.title}\u0000${x.deadline || ''}`, x]));
  const all = [];
  for (const [id, t] of Object.entries(times || {})) {
    if (!t || t.done || !(t.time || t.recurring)) continue;
    let task = byId.get(id) || (t.raw ? byId.get(t.raw) : undefined);
    let via = task ? 'id' : null;
    if (!task && t.title && t.date) {
      task = byTitleDay.get(`${t.title}\u0000${t.date}`);
      if (task) via = 'title';
    }
    all.push({ id, known: !!task, via, title: task ? task.title : t.title || null, date: t.date || null, time: t.time || null, recurring: !!t.recurring, series: t.series || null, more: 0 });
  }
  all.sort((a, b) => String(a.date || '9').localeCompare(String(b.date || '9')) || String(a.time || '').localeCompare(String(b.time || '')));
  const first = new Map();
  const rows = [];
  for (const row of all) {
    const head = row.series ? first.get(row.series) : null;
    if (head) {
      head.more += 1;
      continue;
    }
    if (row.series) first.set(row.series, row);
    rows.push(row);
  }
  return rows;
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
