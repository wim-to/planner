// The Tijd tab (spec section 6, "Tijd"): the period it shows (always unless Tijd's filter picks
// another, a device-only choice), the Notion query for that period and the project columns with their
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
  return { kind: ['day', 'lastWeek', 'nextWeek', 'lastMonth', 'month', 'all'].includes(x.kind) ? x.kind : 'week' };
}

/**
 * Tijd's list period (Wim, 2026-12-16): only in Tijd's filter, everything (Alle) unless chosen; the
 * summary has its own period (lib/stats.js STATS_PERIODS).
 */
export function normalizeListPeriod(p) {
  const x = p && typeof p === 'object' ? p : {};
  return x.kind ? normalizePeriod(x) : { kind: 'all' };
}

/**
 * The periods every tab's filter offers, in order (Wim, 2026-12-14: the same list on Taken, Routines
 * and Tijd; Taken adds Achterstallig and Zonder datum). Deze week, Deze maand and Alle are also the
 * quick buttons on the tab.
 */
export const PERIOD_KINDS = ['day', 'lastWeek', 'week', 'nextWeek', 'lastMonth', 'month', 'custom', 'all'];

/**
 * A period as the phone keeps it (TimePeriods.encode), so the synced list defaults read the same on
 * every device: "week", "lastMonth", … or "custom:2026-12-01:2026-12-10".
 */
export function encodePeriod(p) {
  const n = normalizePeriod(p);
  return n.kind === 'custom' ? `custom:${n.from}:${n.to}` : n.kind;
}

/** The period of a text written by encodePeriod (any device); anything unknown is this week. */
export function decodePeriod(text) {
  const [kind, from, to] = String(text || '').split(':');
  return normalizePeriod({ kind, from, to });
}

/** Tijd's list period of a text written by encodePeriod; none is Alle. */
export const decodeListPeriod = (text) => (text ? decodePeriod(text) : { kind: 'all' });

/** "Altijd": every entry, from long before Planner up to far ahead. */
const ALL_FROM = new Date(2000, 0, 1);
const ALL_TO = new Date(2100, 0, 1);

/** { from, to } for a period: the first day and the day after the last (local midnights). */
export function periodRange(period, now = new Date(), weekStart = 1) {
  const p = normalizePeriod(period);
  if (p.kind === 'custom') return { from: parseYMD(p.from), to: addDays(parseYMD(p.to), 1) };
  if (p.kind === 'all') return { from: ALL_FROM, to: ALL_TO };
  const today = dayStart(now);
  if (p.kind === 'day') return { from: today, to: addDays(today, 1) };
  if (p.kind === 'month') return { from: new Date(today.getFullYear(), today.getMonth(), 1), to: new Date(today.getFullYear(), today.getMonth() + 1, 1) };
  if (p.kind === 'lastMonth') return { from: new Date(today.getFullYear(), today.getMonth() - 1, 1), to: new Date(today.getFullYear(), today.getMonth(), 1) };
  const from = addDays(today, -weekday(today, weekStart) + (p.kind === 'lastWeek' ? -7 : p.kind === 'nextWeek' ? 7 : 0));
  return { from, to: addDays(from, 7) };
}

/** Months before this one that Tijd loads for Alle at first; "Oudere laden" adds as many again. */
export const TIME_BACK_STEP = 3;

/**
 * The stretch Tijd fetches for the list's period: the period itself, but for Alle only this month
 * and the `back` months before it (Wim, 2026-12-16: load only the data that is needed).
 */
export function loadRange(period, now = new Date(), weekStart = 1, back = TIME_BACK_STEP) {
  const p = normalizePeriod(period);
  if (p.kind !== 'all') return periodRange(p, now, weekStart);
  const today = dayStart(now);
  return { from: new Date(today.getFullYear(), today.getMonth() - back, 1), to: ALL_TO };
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

/** Toggl Track gives time entries of at most three months back: the start it can be asked for. */
export function togglFrom(from, now = new Date()) {
  const earliest = addDays(dayStart(now), -89);
  return from < earliest ? earliest : from;
}

/** The periods every tab's bar offers as buttons (Wim, 2026-12-06 for Tijd, 2026-12-14 for all); the rest is in the filter. */
export const QUICK_PERIODS = ['week', 'month', 'all'];

/** The period shown as changed in a filter: one the bar's buttons don't show. */
export const periodChanged = (p) => !QUICK_PERIODS.includes(normalizePeriod(p).kind);

const inside = (e, from, to) => e.start && e.start >= from && e.start < to;

/**
 * The columns of the Tijd tab: one per project that has a time database or Toggl Track (settings
 * order), without the projects the Tijd filter hides, each with its entries of the period (newest
 * first) and its total in minutes, plus the grand total. A running entry always shows in its
 * column (even when it started before the period); only its part inside the period counts.
 * Entries of an unknown project go in a last column with project null, when there are any.
 */
export function timeColumns({ entries, projects, hidden = [], from, to, now = new Date() }) {
  const { columns, total } = projectColumns({ entries, projects, hidden, from, to, now });
  return { columns, total };
}

/** Tijd's blocks by date, in time order from today back (Wim, 2026-12-07, #170). */
export const TIME_BUCKETS = ['today', 'yesterday', 'earlierThisWeek', 'lastWeek', 'earlierThisMonth', 'lastMonth', 'earlier'];

/** Tijd's grouping as stored on this device: 'date' (the default: all time, grouped by time; Wim, 2026-12-17) or 'project'. */
export const normalizeTimeGroup = (g) => (g === 'project' ? 'project' : 'date');

/**
 * Which stretch of days `day` falls in, seen from `today` (`weekStart` 0 = Sunday … 6): today (a
 * day ahead counts as today), yesterday, earlier this week, last week, earlier this month, last
 * month, earlier. The first that fits wins.
 */
export function timeBucket(day, today, weekStart = 1) {
  const d = dayStart(day);
  const t = dayStart(today);
  const week = addDays(t, -weekday(t, weekStart));
  const month = new Date(t.getFullYear(), t.getMonth(), 1);
  if (d >= t) return 'today';
  if (d >= addDays(t, -1)) return 'yesterday';
  if (d >= week) return 'earlierThisWeek';
  if (d >= addDays(week, -7)) return 'lastWeek';
  if (d >= month) return 'earlierThisMonth';
  if (d >= new Date(t.getFullYear(), t.getMonth() - 1, 1)) return 'lastMonth';
  return 'earlier';
}

/**
 * Tijd grouped by date (Wim, 2026-12-07, #170): the same entries and total as `timeColumns`, in a
 * block per stretch of days that has any (running first, then newest first). An entry counts on the
 * day it starts. Each block: { bucket, key, entries, minutes }.
 */
export function timeDateColumns({ entries, projects, hidden = [], from, to, now = new Date(), weekStart = 1 }) {
  const { columns, total, minutes } = projectColumns({ entries, projects, hidden, from, to, now });
  const all = columns.flatMap((c) => c.entries);
  const sort = (a, b) => (b.running ? 1 : 0) - (a.running ? 1 : 0) || b.start - a.start;
  const blocks = TIME_BUCKETS.map((bucket) => {
    const mine = all.filter((e) => timeBucket(e.start, now, weekStart) === bucket).sort(sort);
    return { bucket, key: `d:${bucket}`, projectId: null, project: null, entries: mine, minutes: mine.reduce((m, e) => m + minutes(e), 0) };
  }).filter((b) => b.entries.length);
  return { columns: blocks, total };
}

/** The key this device keeps to remember a block of Tijd folded shut (#170). */
export const columnKey = (c) => c.key || `p:${c.projectId || ''}`;

function projectColumns({ entries, projects, hidden = [], from, to, now = new Date() }) {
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
  return { columns, total: columns.reduce((m, c) => m + c.minutes, 0), minutes };
}
