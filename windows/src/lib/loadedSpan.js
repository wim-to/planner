/**
 * The weeks the app keeps loaded (as Android's LoadedSpan). Each load asks for the month(s) around
 * what is shown; what was loaded before stays when it touches the new stretch, up to MAX_DAYS in
 * all, so going back to a week seen a moment ago shows it at once instead of loading it again.
 * Within PREFETCH_DAYS of the edge the weeks beyond are loaded already.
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
export function mergeLoaded(old, loaded, from, to, span, { key = (x) => x.id, keep = () => true, always = () => false } = {}) {
  const f = ms(from);
  const t = ms(to);
  const keys = new Set(loaded.map(key));
  const kept = old.filter((o) => {
    const s = ms(o.start);
    if (s == null || Number.isNaN(s)) return false;
    const e = Math.max(o.end ? ms(o.end) : s, s + 1);
    // Not asked for by this load, however far away it started: a running timer.
    if (always(o)) return !keys.has(key(o)) && (s < f || s >= t);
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

/**
 * What to do with the answer of a load that got `ticket` ({n, epoch}) when it started, now that
 * `latest` ({started, epoch}) holds the newest started load and the count of local writes:
 * 'use' it, drop it as 'superseded' (a newer load is on its way and will answer), or drop it as
 * 'outdated' (something was written here after it started, so it may miss that; load again).
 */
export function loadVerdict(ticket, latest) {
  if (!ticket || ticket.n !== latest.started) return 'superseded';
  return ticket.epoch === latest.epoch ? 'use' : 'outdated';
}

/** Keeps an older answer from overwriting newer state: `begin()` gives a load its ticket, `wrote()` counts a local write. */
export function createLoadGuard() {
  const latest = { started: 0, epoch: 0 };
  return {
    begin() {
      latest.started += 1;
      return { n: latest.started, epoch: latest.epoch };
    },
    wrote() {
      latest.epoch += 1;
    },
    verdict: (ticket) => loadVerdict(ticket, latest),
  };
}
