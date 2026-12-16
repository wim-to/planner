// The date filter of Taken (Wim, 2026-12-03): tasks by deadline or planning in a period relative to
// today, without that date, or between two chosen days. Kept on this device only, like the other
// filters of Taken: device.tasksDates = {field: 'deadline'|'planning', range, from, to}.
import { addDays, dayStart, parseAny } from './dates.js';
import { taskTimes } from './planning.js';

export const DATE_FIELDS = ['deadline', 'planning'];
// The same periods as Tijd and Routines (Wim, 2026-12-14), plus Taken's own Achterstallig and Zonder datum.
export const DATE_RANGES = ['today', 'lastWeek', 'thisWeek', 'nextWeek', 'lastMonth', 'thisMonth', 'overdue', 'none', 'custom', 'any'];

/** Taken's date range for a shared period kind (lib/timePeriod.js) and back; overdue and none stay. */
export const RANGE_OF_KIND = { day: 'today', lastWeek: 'lastWeek', week: 'thisWeek', nextWeek: 'nextWeek', lastMonth: 'lastMonth', month: 'thisMonth', custom: 'custom', all: 'any' };
export const kindOfRange = (range) => Object.keys(RANGE_OF_KIND).find((k) => RANGE_OF_KIND[k] === range) || range;
/** The periods Taken's filter offers, in order: the shared list plus Achterstallig and Zonder datum. */
export const TASK_PERIODS = DATE_RANGES.map(kindOfRange);
/** The date ranges that light no filter mark (from when Taken's bar had them as buttons). */
export const QUICK_RANGES = ['thisWeek', 'thisMonth', 'any'];
const DAY_RE = /^\d{4}-\d{2}-\d{2}$/;

/** A stored date filter -> a valid one; anything unknown means "every date". */
export function normalizeDates(x) {
  const o = x && typeof x === 'object' && !Array.isArray(x) ? x : {};
  return {
    field: DATE_FIELDS.includes(o.field) ? o.field : 'deadline',
    range: DATE_RANGES.includes(o.range) ? o.range : 'any',
    from: typeof o.from === 'string' && DAY_RE.test(o.from) ? o.from : '',
    to: typeof o.to === 'string' && DAY_RE.test(o.to) ? o.to : '',
  };
}

/**
 * The date filter as the phone keeps it (TaskRange.encode): one JSON text with field, range, from
 * and to in that order, so the synced list defaults read the same on every device.
 */
export function encodeDates(x) {
  const d = normalizeDates(x);
  return JSON.stringify({ field: d.field, range: d.range, from: d.from, to: d.to });
}

/** The date filter of a text written by encodeDates (any device); anything unreadable is "every date". */
export function decodeDates(text) {
  try {
    return normalizeDates(text ? JSON.parse(text) : null);
  } catch {
    return normalizeDates(null);
  }
}

/** True when the date filter leaves tasks out. */
export const datesOn = (df) => !!df && df.range !== 'any' && !(df.range === 'custom' && !df.from && !df.to);

const dayOf = (v) => {
  if (!v) return null;
  const d = parseAny(v);
  return d && !Number.isNaN(d.getTime()) ? dayStart(d) : null;
};
const fromYmd = (s) => {
  const [y, m, d] = s.split('-').map(Number);
  return new Date(y, m - 1, d);
};

/** The [start, end) days of a range relative to `today`, or null for any/none/custom. */
export function rangeDays(range, today, weekStart = 1) {
  const t0 = dayStart(today);
  const weekFrom = addDays(t0, -((t0.getDay() - weekStart + 7) % 7));
  switch (range) {
    case 'overdue':
      return [new Date(0), t0];
    case 'today':
      return [t0, addDays(t0, 1)];
    case 'lastWeek':
      return [addDays(weekFrom, -7), weekFrom];
    case 'thisWeek':
      return [weekFrom, addDays(weekFrom, 7)];
    case 'nextWeek':
      return [addDays(weekFrom, 7), addDays(weekFrom, 14)];
    case 'lastMonth':
      return [new Date(t0.getFullYear(), t0.getMonth() - 1, 1), new Date(t0.getFullYear(), t0.getMonth(), 1)];
    case 'thisMonth':
      return [new Date(t0.getFullYear(), t0.getMonth(), 1), new Date(t0.getFullYear(), t0.getMonth() + 1, 1)];
    default:
      return null;
  }
}

/** An open task whose deadline day is before today: Te laat. */
export function lateOpen(task, today = new Date()) {
  if (task.done) return false;
  const day = dayOf(task.deadline);
  return !!day && day < dayStart(today);
}

/**
 * True when a task passes the date filter: its deadline or planning (`ps`) day in the range. A late
 * open task always passes (Wim, 2026-12-16: Te laat is never hidden).
 */
export function passesDates(task, df, today = new Date(), weekStart = 1) {
  if (!datesOn(df)) return true;
  if (lateOpen(task, today)) return true;
  const day = dayOf(df.field === 'planning' ? task.ps : task.deadline);
  if (df.range === 'none') return !day;
  if (!day) return false;
  if (df.range === 'custom') return (!df.from || day >= fromYmd(df.from)) && (!df.to || day <= fromYmd(df.to));
  const [a, b] = rangeDays(df.range, today, weekStart);
  return day >= a && day < b;
}

// Taken's "Niet ingepland / Alle" toggle (Wim, 2026-12-06): on Taken's bar and in its filter, one
// value on this device (device.tasksScope). A view choice like Tijd's period toggles: it lights no
// filter mark and Wissen keeps it. Separate from the date filter, so it combines with a deadline range.
export const TASK_SCOPES = ['unplanned', 'all'];
export const normalizeScope = (x) => (x === 'unplanned' ? 'unplanned' : 'all');

/**
 * Niet ingepland: a task with no planning, or one whose planning ended before today (it still has to
 * be planned again), the same rule as the Taken widget on Android (Planning.inTaken).
 */
export function stillToPlan(task, today = new Date()) {
  const p = taskTimes(task);
  return !p || p.end <= dayStart(today);
}

/** True when a task passes Taken's toggle. */
export const passesScope = (task, scope, today = new Date()) => scope !== 'unplanned' || stillToPlan(task, today);
