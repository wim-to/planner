/**
 * The weeks the app keeps loaded (as Android's LoadedSpan). Each load asks for the month(s) around
 * what is shown; what was loaded before stays when it touches the new stretch, up to EVENT_DAYS of
 * events and MAX_DAYS of tracked time, so going back to a week seen a moment ago shows it at once
 * instead of loading it again. The events of the EVENT_AHEAD_WEEKS around what is shown are loaded in
 * the background, so scrolling lands on days that are there already (2026-12-30).
 */
const DAY = 86400000;
export const MAX_DAYS = 120;
export const PREFETCH_DAYS = 7;
export const EVENT_DAYS = 400;
/** Weeks of events loaded ahead on both sides, and how many days of them are left when they are filled up again. */
export const EVENT_AHEAD_WEEKS = 13;
export const REFILL_DAYS = 46;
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
  return ms(old.from) < f ? { from: new Date(Math.min(f, Math.max(start, t - max))), to: new Date(t) } : { from: new Date(f), to: new Date(Math.max(t, Math.min(end, f + max))) };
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

/** Days from today on whose events are always loaded, whatever is shown: reminders are planned from them (as Android's aheadWindow). */
export const SOON_DAYS = 15;

/**
 * What to ask the calendars for when [from, to) goes with what is shown: `{from, to, soon}`. The
 * coming days ([SOON_DAYS], from yesterday on) come along as part of the stretch when they touch
 * it, else as a stretch of their own (`soon`, {from, to} or null): someone who looks at another month
 * still gets today's reminders (audit 2026-12-23, round 6).
 */
export function withSoon(from, to, today) {
  const day = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  const a = new Date(day.getFullYear(), day.getMonth(), day.getDate() - 1);
  const b = new Date(day.getFullYear(), day.getMonth(), day.getDate() + SOON_DAYS);
  if (ms(a) > ms(to) || ms(b) < ms(from)) return { from, to, soon: { from: a, to: b } };
  return { from: new Date(Math.min(ms(a), ms(from))), to: new Date(Math.max(ms(b), ms(to))), soon: null };
}

/** The days in both stretches ({from, to} or null): what counts events and tracked time together needs both. Null when there are none. */
export function inBoth(a, b) {
  if (!a || !b) return null;
  const from = Math.max(ms(a.from), ms(b.from));
  const to = Math.min(ms(a.to), ms(b.to));
  return from < to ? { from: new Date(from), to: new Date(to) } : null;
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
