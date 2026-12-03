// The Tijd tab (spec section 6, "Tijd"): the period it shows (this week, this month or two chosen
// days, a device-only choice), the Notion query for that period and the project columns with their
// totals. The calendar's loaded entries are not used: a month is often wider than the calendar's view.

import { addDays, dayStart, parseYMD, weekday, ymd } from './dates.js';
import { entryMinutes } from './timeGroups.js';

/** A stored period choice -> a valid one. Custom needs two days; without them it falls back to this week. */
export function normalizePeriod(p) {
  const x = p && typeof p === 'object' ? p : {};
  const day = (s) => (typeof s === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(s) ? s : null);
  if (x.kind === 'custom' && day(x.from) && day(x.to)) {
    return x.from <= x.to ? { kind: 'custom', from: x.from, to: x.to } : { kind: 'custom', from: x.to, to: x.from };
  }
  return { kind: x.kind === 'month' ? 'month' : 'week' };
}

/** { from, to } for a period: the first day and the day after the last (local midnights). */
export function periodRange(period, now = new Date(), weekStart = 1) {
  const p = normalizePeriod(period);
  if (p.kind === 'custom') return { from: parseYMD(p.from), to: addDays(parseYMD(p.to), 1) };
  const today = dayStart(now);
  if (p.kind === 'month') return { from: new Date(today.getFullYear(), today.getMonth(), 1), to: new Date(today.getFullYear(), today.getMonth() + 1, 1) };
  const from = addDays(today, -weekday(today, weekStart));
  return { from, to: addDays(from, 7) };
}

/**
 * The Notion query for a time database: entries around [from, to), newest first. Notion compares
 * days in its own time zone, so a day is asked on each side; the Tijd tab shows only [from, to).
 */
export function periodQuery(cfg, from, to) {
  return {
    filter: { and: [{ property: cfg.date, date: { on_or_after: ymd(addDays(from, -1)) } }, { property: cfg.date, date: { before: ymd(addDays(to, 1)) } }] },
    sorts: [{ property: cfg.date, direction: 'descending' }],
  };
}

const inside = (e, from, to) => e.start && e.start >= from && e.start < to;

/**
 * The columns of the Tijd tab: one per project that has a time database or Toggl Track (settings
 * order), without the projects the Tijd filter hides, each with its entries of the period (newest
 * first) and its total in minutes, plus the grand total. A running entry always shows in its
 * column (even when it started before the period); only its part inside the period counts.
 * Entries of an unknown project go in a last column with project null, when there are any.
 */
export function timeColumns({ entries, projects, hidden = [], from, to, now = new Date() }) {
  const off = new Set(hidden);
  const shown = projects.filter((p) => (p.time || p.toggl) && !off.has(p.id));
  const known = new Set(projects.map((p) => p.id));
  const seen = new Set();
  const list = entries.filter((e) => e && e.start && !seen.has(e.id) && seen.add(e.id) && (inside(e, from, to) || (e.running && e.start < to)));
  const minutes = (e) => {
    const start = e.start < from ? from : e.start;
    return Math.max(0, entryMinutes({ ...e, start }, now < to ? now : to));
  };
  const sort = (a, b) => (b.running ? 1 : 0) - (a.running ? 1 : 0) || b.start - a.start;
  const columns = shown.map((p) => {
    const mine = list.filter((e) => e.projectId === p.id).sort(sort);
    return { projectId: p.id, project: p, entries: mine, minutes: mine.reduce((m, e) => m + minutes(e), 0) };
  });
  const orphans = list.filter((e) => !known.has(e.projectId)).sort(sort);
  if (orphans.length) columns.push({ projectId: null, project: null, entries: orphans, minutes: orphans.reduce((m, e) => m + minutes(e), 0) });
  return { columns, total: columns.reduce((m, c) => m + c.minutes, 0) };
}
