// The summary strip on top of Routines, Taken and Tijd (Wim, 2026-12-14; spec section 6, "Overzicht
// bovenaan"): one number for the period of the tab's filter, compared with the same stretch of the
// period before, and a breakdown per category (Routines) or project (Taken, Tijd). Android: Stats.kt.

import { addDays, dayStart, parseAny, parseYMD, ymd } from './dates.js';
import { normalizeListPeriod, normalizePeriod, periodRange } from './timePeriod.js';
import { entryMinutes } from './timeGroups.js';
import { beforeCreated, pastPeriod, pastStates, unplannedOnly } from './routines.js';
import { RANGE_OF_KIND, datesOn, kindOfRange, normalizeDates, passesDates, passesScope, rangeDays, stillToPlan } from './taskRange.js';
import { withoutInvoiced } from './timeTracking.js';

/*
 * What the strip sums up and what the list shows (owner, 2026-12-15). The strip follows the period
 * and the project or category filters, never the scope row (Niet ingepland / Alle, Niet
 * gefactureerd / Alle): that row only narrows the list. Otherwise "ingepland · nog niet" and
 * "gefactureerd · nog niet" would always read 0 on one side. Each gets the tab's items with every
 * other filter already applied and returns {strip, list}.
 */

/** Taken: `scope` 'unplanned' leaves only the tasks still to plan in the list. */
export const taskScopeSplit = (tasks, scope, now = new Date()) => ({ strip: tasks, list: tasks.filter((x) => passesScope(x, scope, now)) });

/** Routines: `scope` 'unplanned' leaves only the routines with nothing planned now in the list. */
export const routineScopeSplit = (routines, logs, scope, now = new Date(), weekStart = 1) => ({ strip: routines, list: unplannedOnly(routines, logs, scope, now, weekStart) });

/** Tijd: `showInvoiced` false (Niet gefactureerd) leaves the invoiced entries out of the list only. */
export const timeScopeSplit = (entries, showInvoiced = true) => ({ strip: entries, list: withoutInvoiced(entries, showInvoiced) });

/** The days a period covers, [first, last], or null when it has no bounds (Alle, Achterstallig, Zonder datum, an unfinished Aangepast). */
export function periodDays(period, now = new Date(), weekStart = 1) {
  const p = period && typeof period === 'object' ? period : {};
  if (p.kind === 'custom') return p.from && p.to ? [parseYMD(p.from), parseYMD(p.to)] : null;
  if (!p.kind || ['all', 'overdue', 'none'].includes(p.kind)) return null;
  const { from, to } = periodRange(p, now, weekStart);
  return [from, addDays(to, -1)];
}

/**
 * The strip's period read-out: its days in the language's own short form, "14–20 dec" (nl), one
 * day as "16 dec"; '' when the period has no bounds.
 */
export function periodDaysText(days, locale) {
  if (!days) return '';
  const f = new Intl.DateTimeFormat(locale, { day: 'numeric', month: 'short' });
  if (days[0].getTime() === days[1].getTime()) return f.format(days[0]);
  return typeof f.formatRange === 'function' ? f.formatRange(days[0], days[1]) : `${f.format(days[0])} – ${f.format(days[1])}`;
}

/** At most this many parts in a breakdown; more fold the smallest into "Overig". */
export const STATS_MAX = 5;

/** Taken's date filter range -> the strip's period name (overdue and none are Taken's own). */
const TASK_RANGE_KIND = { today: 'day', lastWeek: 'lastWeek', thisWeek: 'week', nextWeek: 'nextWeek', lastMonth: 'lastMonth', thisMonth: 'month', custom: 'custom', any: 'all', overdue: 'overdue', none: 'none' };
export function taskPeriod(dates) {
  const d = dates && typeof dates === 'object' ? dates : {};
  const kind = TASK_RANGE_KIND[d.range] || 'all';
  if (kind === 'custom') return d.from && d.to ? { kind, from: d.from, to: d.to } : { kind: 'all' };
  return { kind };
}

/**
 * The summary's own period (Wim, 2026-12-16): a menu on the summary ("Deze week ⌄") that sets only
 * what the summary counts; the list shows everything, whatever it is. Kept on this device per tab
 * (device.tasksStatsPeriod, routinesPeriod, timeStatsPeriod). The shared periods without Aangepast.
 */
export const STATS_PERIODS = ['lastMonth', 'lastWeek', 'day', 'week', 'month', 'nextWeek', 'all'];


/** A stored summary period -> a valid one; anything else is this week. */
export function normalizeStatsPeriod(p) {
  const kind = p && typeof p === 'object' ? p.kind : p;
  return { kind: STATS_PERIODS.includes(kind) ? kind : 'week' };
}

/**
 * The summary's periods and the lists' periods of a stored device (`d`). A device from before the
 * summary had its own period (no timeStatsPeriod) keeps the period it had as the summary's, and its
 * lists show everything again: Tijd's always, Taken's when the period came from its bar (a shared
 * period; Achterstallig, Zonder datum and Aangepast were filter choices and stay).
 */
export function statsPeriodsOf(d = {}) {
  const before = !('timeStatsPeriod' in d);
  const dates = normalizeDates(d.tasksDates);
  const fromBar = before && dates.range !== 'any' && STATS_PERIODS.includes(kindOfRange(dates.range));
  return {
    tasksDates: fromBar ? { ...dates, range: 'any', from: '', to: '' } : dates,
    tasksStatsPeriod: normalizeStatsPeriod(before ? (fromBar ? kindOfRange(dates.range) : 'week') : d.tasksStatsPeriod),
    timeStatsPeriod: normalizeStatsPeriod(before ? d.timePeriod : d.timeStatsPeriod),
    timePeriod: before ? { kind: 'all' } : normalizeListPeriod(d.timePeriod),
  };
}

/** A Routines period as stored on this device: only the summary's (Routines' list has no period). */
export const normalizeRoutinesPeriod = normalizeStatsPeriod;

/** Taken's summary period as a date filter: on the list's date field (deadline or planning). */
export function statsDates(period, dates) {
  const kind = normalizeStatsPeriod(period).kind;
  return normalizeDates({ field: normalizeDates(dates).field, range: RANGE_OF_KIND[kind] });
}

/** The tasks Taken's summary counts: `tasks` (every filter but the date filter) in the summary's period. */
export const statsTasks = (tasks, df, now = new Date(), weekStart = 1) => tasks.filter((x) => passesDates(x, df, now, weekStart));

/**
 * The strip's window: the period [from, to) and the stretch of the period before that it is compared
 * with, [prevFrom, prevTo). While the period is still going, the comparison stops at the same point
 * (Monday 10:00 against last Monday 10:00), so a week that just began is not "less" than a whole one.
 * `all` has nothing before it: prevFrom null.
 */
export function statsWindow(period, now = new Date(), weekStart = 1) {
  const kind = normalizePeriod(period).kind;
  const { from, to } = periodRange(period, now, weekStart);
  // Alle and Volgende week have nothing before them to compare with.
  if (kind === 'all' || kind === 'nextWeek') return { from, to, prevFrom: null, prevTo: null };
  const prevFrom =
    kind === 'day' ? addDays(from, -1)
    : kind === 'month' || kind === 'lastMonth' ? new Date(from.getFullYear(), from.getMonth() - 1, 1)
    : kind === 'custom' ? addDays(from, -Math.round((to - from) / 86400000))
    : addDays(from, -7);
  const going = now >= from && now < to;
  // The same day of the period and the same time on the clock, also when the clock changed in between.
  const days = Math.round((new Date(now.getFullYear(), now.getMonth(), now.getDate()) - from) / 86400000);
  const point = new Date(prevFrom.getFullYear(), prevFrom.getMonth(), prevFrom.getDate() + days, now.getHours(), now.getMinutes(), now.getSeconds(), now.getMilliseconds());
  const prevTo = going ? new Date(Math.min(point.getTime(), from.getTime())) : from;
  return { from, to, prevFrom, prevTo };
}

/**
 * Sorts parts ({key, value, ...}) by value, biggest first, and folds everything past STATS_MAX - 1
 * into one part with key 'other' when there are more than STATS_MAX. Parts without value go.
 */
export function foldParts(parts, max = STATS_MAX) {
  const list = parts.filter((p) => p.value > 0).sort((a, b) => b.value - a.value);
  if (list.length <= max) return list;
  const keep = list.slice(0, max - 1);
  const rest = list.slice(max - 1);
  return [...keep, { key: 'other', value: rest.reduce((n, p) => n + p.value, 0), keys: rest.map((p) => p.key) }];
}

const inWin = (d, a, b) => !!d && !!a && d >= a && d < b;

/**
 * Tijd: minutes in the period, minutes in the stretch before, the invoiced minutes and the parts per
 * project. An entry counts in the period its start falls in, as Tijd's columns do, also when it starts
 * a little after now: a timer started after one whose end was rounded up (AI testers, 2026-12-19).
 */
export function timeStats(entries, projects, win, now = new Date()) {
  const end = win.to;
  let minutes = 0;
  let prev = 0;
  let invoiced = 0;
  const per = new Map();
  for (const e of entries) {
    const m = Math.max(0, entryMinutes(e, now));
    if (inWin(e.start, win.from, end)) {
      minutes += m;
      if (e.invoiced) invoiced += m;
      const known = projects.some((p) => p.id === e.projectId);
      const key = known ? e.projectId : '';
      per.set(key, (per.get(key) || 0) + m);
    } else if (win.prevFrom && inWin(e.start, win.prevFrom, win.prevTo)) prev += m;
  }
  const parts = foldParts([...per].map(([key, value]) => ({ key, value })));
  return { value: minutes, prev: win.prevFrom ? prev : null, invoiced, parts };
}

/**
 * The date a done task counts on: when it was completed (ClickUp in ms, Google Tasks as a text), a
 * Notion task the filter's own date, without one its last edit. Android: Stats.doneOn.
 */
function doneOn(x, field) {
  if (x.src !== 'notion' && x.doneAt) return /^\d+$/.test(x.doneAt) ? new Date(Number(x.doneAt)).toISOString() : x.doneAt;
  return (field === 'planning' ? x.ps : x.deadline) || x.edited || null;
}

/**
 * Taken (Wim, 2026-12-14): a summary of the tasks Taken shows, in the period of its date filter.
 * `open` = the open tasks with every filter applied but the scope row (taskScopeSplit). Done tasks count only for
 * a period with bounds (not Alle, Achterstallig or Zonder datum): those counted on a day in it
 * (doneOn). Late = open with a deadline before today; planned = open with a planning today or later.
 */
export function taskOverview(open, done, projects, dates, now = new Date(), weekStart = 1) {
  const today = dayStart(now);
  const late = open.filter((x) => {
    const d = x.deadline && parseAny(String(x.deadline));
    return d && !Number.isNaN(d.getTime()) && dayStart(d) < today;
  }).length;
  const planned = open.filter((x) => !stillToPlan(x, now)).length;
  const df = normalizeDates(dates);
  const bounded = datesOn(df) && df.range !== 'overdue' && df.range !== 'none';
  let finished = null;
  if (bounded) {
    const seen = new Set(open.map((x) => x.key));
    finished = 0;
    for (const x of done) {
      if (!x.done || seen.has(x.key)) continue;
      seen.add(x.key);
      if (passesDates({ done: true, deadline: doneOn(x, df.field) }, { ...df, field: 'deadline' }, now, weekStart)) finished += 1;
    }
  }
  const per = new Map();
  for (const x of open) {
    const key = projects.some((p) => p.id === x.projectId) ? x.projectId : '';
    per.set(key, (per.get(key) || 0) + 1);
  }
  return {
    value: open.length,
    done: finished,
    total: finished == null ? null : open.length + finished,
    late,
    planned,
    unplanned: open.length - planned,
    parts: foldParts([...per].map(([key, value]) => ({ key, value }))),
  };
}

/** The first day Taken's done tasks are asked from: the date filter's first day, or two weeks back when earlier. */
export function taskDoneSince(dates, now = new Date(), weekStart = 1) {
  const df = normalizeDates(dates);
  const back = addDays(dayStart(now), -14);
  if (df.range === 'custom' && df.from) return new Date(Math.min(parseYMD(df.from).getTime(), back.getTime()));
  const r = rangeDays(df.range, now, weekStart);
  return r && r[0].getTime() > 0 ? new Date(Math.min(r[0].getTime(), back.getTime())) : back;
}

/**
 * Done and due moments of one routine between two days (inclusive `fromDay`, exclusive `toDay`),
 * up to now: a count routine counts its times per period ("1 of 2"), the one going on too, of which
 * nothing is `missed` yet.
 */
function routineShare(r, logs, fromDay, toDay, now, weekStart) {
  let done = 0;
  let total = 0;
  let missed = 0;
  const last = new Date(Math.min(toDay.getTime(), addDays(dayStart(now), 1).getTime()));
  if (r.repeat === 'count') {
    const seen = new Set();
    const period = pastPeriod(r, logs, now, weekStart);
    for (let d = new Date(fromDay); d < last; d = addDays(d, 1)) {
      // Counted in times, as the list shows it ("1 of 2"), the period still running too (as the
      // phone, Wim 2026-12-16: Sport read "0 of 0" while its routines said "0 of 2").
      const p = period(d);
      if (seen.has(p.from)) continue;
      seen.add(p.from);
      const over = p.to <= ymd(now);
      if (over && beforeCreated(r, p)) continue;
      const did = Math.min(p.done, p.target);
      done += did;
      // Paused in it: what was done counts, the rest wasn't missed.
      if (over && p.state === 'none') {
        total += did;
        continue;
      }
      total += p.target;
      if (over) missed += p.target - did;
    }
    return { done, total, missed };
  }
  const states = pastStates(r, logs, now);
  for (let d = new Date(fromDay); d < last; d = addDays(d, 1)) {
    for (const s of states(d)) {
      // Skipped moments and the ones still ahead today don't count.
      if (s.state === 'skipped' || s.state === 'open' || s.state === 'planned') continue;
      total += 1;
      if (s.state === 'done') done += 1;
    }
  }
  return { done, total, missed: total - done };
}

const pct = (d, t) => (t ? Math.round((d * 100) / t) : null);

/**
 * Routines: the share done in the period (percent, null when nothing was due yet), the same for the
 * stretch before, and per category ("" = without one) its share, biggest group first. Paused
 * routines don't count. Parts carry `value` (percent) and `total` (moments).
 */
export function routineStats(routines, logs, win, now = new Date(), weekStart = 1) {
  const active = routines.filter((r) => !r.paused);
  // Alle: from the first logged day on (at most a year back), not from the year 2000.
  const first = logs.reduce((m, l) => (l.day && l.day < m ? l.day : m), ymd(now));
  const floor = new Date(Math.max(parseYMD(first).getTime(), addDays(dayStart(now), -366).getTime()));
  const sum = (a, b, list = active) => list.reduce((acc, r) => {
    const s = routineShare(r, logs, dayStart(a < floor && !win.prevFrom ? floor : a), dayStart(b), now, weekStart);
    return { done: acc.done + s.done, total: acc.total + s.total, missed: acc.missed + s.missed };
  }, { done: 0, total: 0, missed: 0 });
  const cur = sum(win.from, win.to);
  // The stretch before: whole days up to the same weekday/day of month as today.
  const prevEnd = win.prevFrom ? addDays(dayStart(win.prevTo), win.prevTo > dayStart(win.prevTo) ? 1 : 0) : null;
  const before = win.prevFrom ? sum(win.prevFrom, prevEnd, active) : null;
  const cats = new Map();
  for (const r of active) cats.set(r.category || '', [...(cats.get(r.category || '') || []), r]);
  // A bar per category like Taken's and Tijd's (Wim, 2026-12-14): its size = moments done; the
  // legend shows "done of total". More than five fold the smallest into Overig.
  const parts = [...cats]
    .map(([key, list]) => ({ key, ...sum(win.from, win.to, list) }))
    // A category with nothing due in the period still shows, at 0, so it can be picked (as the phone).
    .sort((a, b) => b.done - a.done || b.total - a.total || String(a.key).localeCompare(String(b.key)));
  const rest = parts.length > STATS_MAX ? parts.slice(STATS_MAX - 1) : [];
  const shown = (rest.length ? parts.slice(0, STATS_MAX - 1) : parts).map((p) => ({ key: p.key, value: p.done, done: p.done, total: p.total }));
  if (rest.length) {
    const done = rest.reduce((n, p) => n + p.done, 0);
    const total = rest.reduce((n, p) => n + p.total, 0);
    shown.push({ key: 'other', value: done, done, total, keys: rest.map((p) => p.key) });
  }
  return { value: pct(cur.done, cur.total), prev: before ? pct(before.done, before.total) : null, done: cur.done, total: cur.total, missed: cur.missed, parts: shown };
}

/** The window as days for the time queries: from the stretch before (or the period) on. */
export const doneSince = (win) => win.prevFrom || win.from;

