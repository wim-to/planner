// Date helpers in local time. Days are plain Date objects at local midnight; "ymd" is YYYY-MM-DD.

export const p2 = (n) => String(n).padStart(2, '0');
export const ymd = (d) => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
export const hm = (d) => `${p2(d.getHours())}:${p2(d.getMinutes())}`;
export const dayStart = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
export const addDays = (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n, d.getHours(), d.getMinutes(), d.getSeconds(), d.getMilliseconds());
export const addMinutes = (d, m) => new Date(d.getTime() + m * 60000);
export const minutesOfDay = (d) => d.getHours() * 60 + d.getMinutes();
export const sameDay = (a, b) => ymd(a) === ymd(b);
/** True when local midnight: 0:00:00.000 on the computer's clock. */
const atMidnight = (d) => d.getHours() === 0 && d.getMinutes() === 0 && d.getSeconds() === 0 && d.getMilliseconds() === 0;
/**
 * A timed event from 0:00 to 0:00 (one day or several): shown as an all-day event (spec section
 * 6, "Events from midnight to midnight"). Only how it is shown; Google keeps its times.
 */
export const isWholeDays = (start, end) => start instanceof Date && end instanceof Date && end > start && atMidnight(start) && atMidnight(end);

export function parseYMD(s) {
  const [y, m, d] = String(s).slice(0, 10).split('-').map(Number);
  return new Date(y, m - 1, d);
}

/** A Notion/ClickUp/Google date value: YYYY-MM-DD is a local day, anything longer is a moment. */
export const parseAny = (s) => (!s ? null : String(s).length > 10 ? new Date(s) : parseYMD(s));
export const isDateOnly = (s) => typeof s === 'string' && s.length === 10;

/** Local time with the UTC offset, seconds kept: 2026-11-28T09:30:00+01:00. */
export function offsetISO(d) {
  const o = -d.getTimezoneOffset();
  const sign = o >= 0 ? '+' : '-';
  return `${ymd(d)}T${hm(d)}:${p2(d.getSeconds())}${sign}${p2(Math.floor(Math.abs(o) / 60))}:${p2(Math.abs(o) % 60)}`;
}

/** How many days `d` is into its week; `weekStart` is the week's first day (0 = Sunday … 6 = Saturday). */
export const weekday = (d, weekStart = 1) => (d.getDay() - weekStart + 7) % 7;

/** The days a view shows around `anchor`: {start, days: Date[]}. */
export function viewRange(view, anchor, weekStart = 1) {
  const a = dayStart(anchor);
  let start;
  let n;
  if (view === 'day') [start, n] = [a, 1];
  else if (view === '3day') [start, n] = [a, 3];
  else if (view === 'schedule') [start, n] = [a, 28];
  else if (view === 'week') [start, n] = [addDays(a, -weekday(a, weekStart)), 7];
  else {
    const first = new Date(a.getFullYear(), a.getMonth(), 1);
    const last = new Date(a.getFullYear(), a.getMonth() + 1, 0);
    start = addDays(first, -weekday(first, weekStart));
    const end = addDays(last, 6 - weekday(last, weekStart));
    n = Math.round((end - start) / 864e5) + 1;
  }
  return { start, end: addDays(start, n), days: Array.from({ length: n }, (_, i) => addDays(start, i)) };
}

/**
 * Whether today is in view (Wim, 2026-12-15: Vandaag shows only when it is not, as on the phone):
 * Maand on today's month, the other views when their days hold today. Planning and Maand scroll, so
 * they report whether today's row is on screen themselves; this is only the answer before that.
 */
export function todayInView(view, anchor, weekStart = 1, today = new Date()) {
  const a = dayStart(anchor);
  const t = dayStart(today);
  if (view === 'month') return a.getFullYear() === t.getFullYear() && a.getMonth() === t.getMonth();
  const key = ymd(t);
  return viewRange(view, a, weekStart).days.some((d) => ymd(d) === key);
}

/**
 * What is loaded for a view range: the whole month(s) it is in, from the week before to the week
 * after, so switching views and moving around inside that stretch needs no new load (as on Android).
 */
export function loadWindow(r, weekStart = 1) {
  const firstShown = r.start;
  const lastShown = addDays(r.end, -1);
  const monthStart = new Date(firstShown.getFullYear(), firstShown.getMonth(), 1);
  const monthEnd = new Date(lastShown.getFullYear(), lastShown.getMonth() + 1, 0);
  const start = addDays(monthStart, -weekday(monthStart, weekStart) - 7);
  const end = addDays(monthEnd, -weekday(monthEnd, weekStart) + 14);
  return { start, end };
}

/** Whether [range] lies inside [loaded] ({from, to}, or null). */
export const rangeInside = (range, loaded) => !!loaded && range.start >= loaded.from && range.end <= loaded.to;

/** The anchor after pressing next (dir 1) or previous (dir -1). */
export function shiftAnchor(view, anchor, dir) {
  if (view === 'month') return new Date(anchor.getFullYear(), anchor.getMonth() + dir, 1);
  return addDays(dayStart(anchor), dir * (view === 'day' ? 1 : view === '3day' ? 3 : view === 'schedule' ? 28 : 7));
}

/** "HH:MM" of a moment, for a time field (24-hour, as <input type="time"> wants). */
export function hhmm(d) {
  return `${p2(d.getHours())}:${p2(d.getMinutes())}`;
}

export function clock(ms) {
  const s = Math.max(0, Math.floor(ms / 1000));
  return `${p2(Math.floor(s / 3600))}:${p2(Math.floor(s / 60) % 60)}:${p2(s % 60)}`;
}

/** The heading of the shown period: "November 2026", "23 – 29 nov. 2026", one long day. */
export function periodTitle(...args) {
  // A heading starts with a capital, also where the language writes days and months small ("December"; Android: monthTitle).
  const text = periodText(...args);
  return text.charAt(0).toLocaleUpperCase(args[3]) + text.slice(1);
}

function periodText(view, anchor, days, locale, short = false, now = new Date()) {
  // Short (a phone's top bar): no year when it is this year, and a short day name and month.
  const year = (d) => (short && d.getFullYear() === now.getFullYear() ? {} : { year: 'numeric' });
  // A month is always written out ("december"), also short: it is the whole title.
  // Planning too, by the day on top of the list (Wim, 2026-12-29; Android the same): it runs on, so it has no end to name.
  if (view === 'month' || view === 'schedule') return dayStart(anchor).toLocaleDateString(locale, { month: 'long', ...year(dayStart(anchor)) });
  const first = days[0];
  const last = days[days.length - 1];
  if (days.length === 1) return first.toLocaleDateString(locale, short ? { weekday: 'short', day: 'numeric', month: 'short' } : { weekday: 'long', day: 'numeric', month: 'long' });
  const end = last.toLocaleDateString(locale, { day: 'numeric', month: 'short', ...year(last) });
  if (first.getMonth() === last.getMonth()) return `${first.getDate()} – ${end}`;
  // Across New Year only the end has its year ("28 dec – 3 jan 2027"), so it fits beside the view buttons.
  return `${first.toLocaleDateString(locale, { day: 'numeric', month: 'short' })} – ${end}`;
}

/**
 * The end of an item whose start moves to `newStart`, the item staying as long as it was. Counted
 * in days and minutes on the clock, not in elapsed time: an all-day event moved onto the day the
 * clock changes still ends at midnight, not an hour before or after it. An end that was typed first
 * (still before the start) stays once the new start comes before it; a time that was too early on
 * the start's own day moves along to another day.
 */
export function shiftEnd(start, end, newStart) {
  if (end < start && newStart < end && (ymd(newStart) === ymd(start) || ymd(end) !== ymd(start))) return end;
  const days = Math.round((new Date(end.getFullYear(), end.getMonth(), end.getDate()) - new Date(start.getFullYear(), start.getMonth(), start.getDate())) / 86400000);
  const minutes = end.getHours() * 60 + end.getMinutes() - (start.getHours() * 60 + start.getMinutes());
  return new Date(newStart.getFullYear(), newStart.getMonth(), newStart.getDate() + days, newStart.getHours(), newStart.getMinutes() + minutes);
}
