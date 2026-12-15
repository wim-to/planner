// Search, keyboard shortcuts and undo (spec section 6, "Also in this release" 1, 2, 4).

/** Case- and accent-insensitive text for matching. */
export const fold = (s) =>
  String(s || '')
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase();

/**
 * Tasks and events matching every word of the query; titles that start with it come first. Then by
 * date, as on the phone: upcoming (and running) ones from the soonest, so today's come first, then
 * past ones from the latest (AI testers, 2026-12-11: a list that began weeks ago; audit 2026-12-14:
 * not by title, which pushed today's "Overleg" off the list); the title only breaks a tie.
 */
export function search(query, { tasks = [], events = [], projects = [], routines = [] }, limit = 30, now = Date.now()) {
  const q = fold(query).trim();
  if (!q) return [];
  const words = q.split(/\s+/);
  const score = (title, extra) => {
    const t = fold(title);
    const hay = `${t} ${fold(extra)}`;
    if (!words.every((w) => hay.includes(w))) return -1;
    return t.startsWith(q) ? 0 : t.includes(q) ? 1 : 2;
  };
  const out = [];
  for (const task of tasks) {
    const s = score(task.title, task.listName || '');
    if (s >= 0) out.push({ type: 'task', score: s, title: task.title, key: task.key, when: task.ps || task.deadline || null, item: task });
  }
  for (const ev of events) {
    const s = score(ev.title, `${ev.location || ''} ${ev.description || ''}`);
    if (s >= 0) out.push({ type: 'event', score: s, title: ev.title, key: `${ev.calId}:${ev.id}`, when: ev.start, item: ev });
  }
  // Projects (open their page) and routines (open the routine), step4-6.md section 2: no date, so after dated matches of the same score.
  for (const p of projects) {
    const s = score(p.name, '');
    if (s >= 0) out.push({ type: 'project', score: s, title: p.name, key: p.id, when: null, item: p });
  }
  for (const r of routines) {
    const s = score(r.name, r.project || '');
    if (s >= 0) out.push({ type: 'routine', score: s, title: r.name, key: r.id, when: null, item: r });
  }
  return out.sort((a, b) => a.score - b.score || nearness(a, now) - nearness(b, now) || String(a.title).localeCompare(String(b.title))).slice(0, limit);
}

/** Sort key: upcoming or running first (soonest first), then past ones (latest first), undated last. */
function nearness(r, now) {
  if (r.when == null) return Number.MAX_SAFE_INTEGER;
  const at = new Date(r.when).getTime();
  if (Number.isNaN(at)) return Number.MAX_SAFE_INTEGER;
  const end = r.item && r.item.end ? new Date(r.item.end).getTime() : at;
  return end >= now ? at - now : 1e15 + (now - at);
}

/** Google Calendar-like shortcuts. Returns an action name or null. */
export function shortcutFor(e) {
  const tag = (e.target && e.target.tagName) || '';
  const editing = /^(INPUT|TEXTAREA|SELECT)$/.test(tag) || (e.target && e.target.isContentEditable);
  if ((e.ctrlKey || e.metaKey) && !e.altKey && e.key.toLowerCase() === 'k') return 'search';
  if (e.key === 'Escape') return 'escape';
  if (editing || e.ctrlKey || e.metaKey || e.altKey) return null;
  const map = { 1: 'place:today', 2: 'place:plan', 3: 'place:overview', d: 'view:day', x: 'view:3day', w: 'view:week', m: 'view:month', t: 'today', j: 'next', k: 'prev', ArrowRight: 'next', ArrowLeft: 'prev', n: 'new', '/': 'search', '?': 'help' };
  return map[e.key.length === 1 ? e.key.toLowerCase() : e.key] || (e.key === '?' ? 'help' : null);
}

// The ? list, per place (step4-6.md section 2): the places first, then Plannen's keys (they open Plannen when needed), then the rest.
export const SHORTCUTS = [
  ['1', 'place:today'],
  ['2', 'place:plan'],
  ['3', 'place:overview'],
  ['D', 'view:day'],
  ['X', 'view:3day'],
  ['W', 'view:week'],
  ['M', 'view:month'],
  ['T', 'today'],
  ['J / →', 'next'],
  ['K / ←', 'prev'],
  ['N', 'new'],
  ['/ · Ctrl+K', 'search'],
  ['Esc', 'escape'],
  ['?', 'help'],
];

/**
 * The ? list per place (step4-6.md section 2): what works everywhere, then Plannen's keys (they open
 * Plannen when needed, and the calendar's own keys), then Overzicht's (Back out of its pages). Each
 * {place: 'all' | 'plan' | 'overview', rows: [[keys, translation key]]}; every SHORTCUTS action is in one group.
 */
export function shortcutGroups(local = []) {
  const row = (action) => {
    const hit = SHORTCUTS.find(([, a]) => a === action);
    return [hit[0], `shortcuts.${action}`];
  };
  return [
    { place: 'all', rows: ['place:today', 'place:plan', 'place:overview', 'new', 'search', 'escape', 'help'].map(row) },
    { place: 'plan', rows: [...['view:day', 'view:3day', 'view:week', 'view:month', 'today', 'next', 'prev'].map(row), ...local] },
    { place: 'overview', rows: [['Alt+←', 'shortcuts.back']] },
  ];
}

/** The undo of the last action: one entry, kept for `ms` (the snackbar's life). */
export function createUndo({ ms = 6000, now = () => Date.now() } = {}) {
  let entry = null;
  return {
    push(label, revert) {
      entry = { label, revert, until: now() + ms, id: Math.random().toString(36).slice(2) };
      return entry;
    },
    current: () => (entry && entry.until > now() ? entry : null),
    async undo(id) {
      const e = entry;
      if (!e || e.until <= now() || (id && e.id !== id)) return false;
      entry = null;
      // A revert that answers false failed (and said so itself).
      return (await e.revert()) !== false;
    },
    clear() {
      entry = null;
    },
  };
}

/** Your own attendee entry with a new response (RSVP writes only that). */
export function rsvpAttendees(attendees, response) {
  return (attendees || []).map((a) => (a.self ? { ...a, responseStatus: response } : a));
}

/** The meeting link of an event: hangoutLink or the first video entry point. */
export function joinLink(item) {
  if (item.hangoutLink) return item.hangoutLink;
  const ep = ((item.conferenceData && item.conferenceData.entryPoints) || []).find((p) => p.entryPointType === 'video' && /^https:\/\//.test(p.uri || ''));
  return ep ? ep.uri : null;
}
