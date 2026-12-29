// Search, keyboard shortcuts and undo (spec section 6, "Also in this release" 1, 2, 4).
import { addDays, isDateOnly, parseAny } from './dates.js';

/** Case- and accent-insensitive text for matching. */
export const fold = (s) =>
  String(s || '')
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase();

/**
 * Tasks (by title, list and project) and events (by title, place and description) matching every word of the query; titles that start with it come first. Then by
 * date, as on the phone: upcoming (and running) ones from the soonest, so today's come first, then
 * past ones from the latest (AI testers, 2026-12-11: a list that began weeks ago; audit 2026-12-14:
 * not by title, which pushed today's "Overleg" off the list); the title only breaks a tie.
 */
export function search(query, { tasks = [], events = [], projects = [] }, limit = 30, now = Date.now()) {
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
  const projectName = new Map(projects.map((p) => [p.id, p.name || '']));
  for (const task of tasks) {
    const s = score(task.title, `${task.listName || ''} ${projectName.get(task.projectId) || ''}`);
    if (s >= 0) out.push({ type: 'task', score: s, title: task.title, key: task.key, when: task.ps || task.deadline || null, item: task });
  }
  for (const ev of events) {
    const s = score(ev.title, `${ev.location || ''} ${ev.description || ''}`);
    if (s >= 0) out.push({ type: 'event', score: s, title: ev.title, key: `${ev.calId}:${ev.id}`, when: ev.start, item: ev });
  }
  return out.sort((a, b) => a.score - b.score || nearness(a, now) - nearness(b, now) || String(a.title).localeCompare(String(b.title))).slice(0, limit);
}

/** Sort key: upcoming or running first (soonest first), then past ones (latest first), undated last. */
function nearness(r, now) {
  if (r.when == null) return Number.MAX_SAFE_INTEGER;
  // A day without a time ("2026-12-22", a deadline or a planned day) lasts until the end of that day here.
  const from = parseAny(r.when instanceof Date ? r.when.toISOString() : r.when);
  if (!from || Number.isNaN(from.getTime())) return Number.MAX_SAFE_INTEGER;
  const at = from.getTime();
  const until = r.item && (r.type === 'task' ? r.when === r.item.ps && r.item.pe : r.item.end);
  const end = until ? new Date(until).getTime() : isDateOnly(r.when) ? addDays(from, 1).getTime() - 1 : at;
  return end >= now ? at - now : 1e15 + (now - at);
}

/** Google Calendar-like shortcuts. Returns an action name or null. */
export function shortcutFor(e) {
  const tag = (e.target && e.target.tagName) || '';
  const editing = /^(INPUT|TEXTAREA|SELECT)$/.test(tag) || (e.target && e.target.isContentEditable);
  if ((e.ctrlKey || e.metaKey) && !e.altKey && e.key.toLowerCase() === 'k') return 'search';
  if (e.key === 'Escape') return 'escape';
  if (editing || e.ctrlKey || e.metaKey || e.altKey) return null;
  const map = { d: 'view:day', x: 'view:3day', w: 'view:week', m: 'view:month', p: 'view:schedule', t: 'today', j: 'next', k: 'prev', ArrowRight: 'next', ArrowLeft: 'prev', n: 'new', '/': 'search', '?': 'help' };
  return map[e.key.length === 1 ? e.key.toLowerCase() : e.key] || (e.key === '?' ? 'help' : null);
}

export const SHORTCUTS = [
  ['D', 'view:day'],
  ['X', 'view:3day'],
  ['W', 'view:week'],
  ['M', 'view:month'],
  ['P', 'view:schedule'],
  ['T', 'today'],
  ['J / →', 'next'],
  ['K / ←', 'prev'],
  ['N', 'new'],
  ['/ · Ctrl+K', 'search'],
  ['Esc', 'escape'],
  ['?', 'help'],
];

/** A revert that answers false or null failed, or was called off (and said so itself). */
const worked = (answer) => answer !== false && answer !== null;

/** Puts back what a Save did in several steps, the last one first. False when one of them failed. */
export async function revertAll(steps) {
  let ok = true;
  for (const { revert } of [...steps].reverse()) if (!worked(await revert())) ok = false;
  return ok;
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
      return worked(await e.revert());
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
