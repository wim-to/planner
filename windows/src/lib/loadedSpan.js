/**
 * The weeks the app keeps loaded (as Android's LoadedSpan). Each load asks for the month(s) around
 * what is shown; what was loaded before stays when it touches the new stretch, up to MAX_DAYS in
 * all, so going back to a week seen a moment ago shows it at once instead of loading it again
 * (2026-12-03). Within PREFETCH_DAYS of the edge the weeks beyond are loaded already.
 */
const DAY = 86400000;
export const MAX_DAYS = 120;
export const PREFETCH_DAYS = 7;
/** Weeks loaded beyond what is shown when the shown days come close to the edge of what is loaded. */
export const AHEAD_WEEKS = 2;

const ms = (d) => (d instanceof Date ? d.getTime() : d);

/**
 * The stretch ({from, to} Dates) loaded after loading [from, to) on top of `old` ({from, to} or
 * null): both together when they overlap or touch, else only the new one; never more than
 * `maxDays`, cut on the side away from the new stretch.
 */
export function loadedSpan(old, from, to, maxDays = MAX_DAYS) {
  const f = ms(from);
  const t = ms(to);
  const max = maxDays * DAY;
  if (!old || ms(old.to) <= ms(old.from) || ms(old.to) < f || ms(old.from) > t) return { from: new Date(f), to: new Date(t) };
  const start = Math.min(ms(old.from), f);
  const end = Math.max(ms(old.to), t);
  if (end - start <= max) return { from: new Date(start), to: new Date(end) };
  // The new stretch always stays whole; the old one gives way.
  return ms(old.from) < f ? { from: new Date(Math.max(start, t - max)), to: new Date(t) } : { from: new Date(f), to: new Date(Math.min(end, f + max)) };
}

/**
 * `loaded` (what [from, to) gave now) plus what `old` had outside it and still inside `span`: an
 * old item that overlaps [from, to) or that was loaded again (`key`) gives way to the new load;
 * `keep` leaves out old items that must come from the new load only (a running timer). Items
 * without an end count by their start.
 */
export function mergeLoaded(old, loaded, from, to, span, { key = (x) => x.id, keep = () => true } = {}) {
  const f = ms(from);
  const t = ms(to);
  const keys = new Set(loaded.map(key));
  const kept = old.filter((o) => {
    const s = ms(o.start);
    if (s == null || Number.isNaN(s)) return false;
    const e = Math.max(o.end ? ms(o.end) : s, s + 1);
    return keep(o) && !keys.has(key(o)) && (e <= f || s >= t) && e > ms(span.from) && s < ms(span.to);
  });
  return [...kept, ...loaded];
}

/** Whether the shown range ({start, end}) is loaded but comes within `days` of an edge of what is loaded. */
export function nearEdge(range, loaded, days = PREFETCH_DAYS) {
  if (!loaded) return false;
  const a = ms(range.start);
  const b = ms(range.end);
  const f = ms(loaded.from);
  const t = ms(loaded.to);
  return t > f && a >= f && b <= t && (a - f < days * DAY || t - b < days * DAY);
}
