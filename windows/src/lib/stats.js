// The summary strip on top of Routines, Taken and Tijd (Wim, 2026-12-14; spec section 6, "Overzicht
// bovenaan"): one number for the period of the tab's filter, compared with the same stretch of the
// period before, and a breakdown per category (Routines) or project (Taken, Tijd). Android: Stats.kt.

import { addDays, dayStart, parseAny, parseYMD, ymd } from './dates.js';
import { normalizePeriod, periodRange } from './timePeriod.js';
import { entryMinutes } from './timeGroups.js';
import { momentStates, countProgress, isDue } from './routines.js';

/** At most this many parts in a breakdown; more fold the smallest into "Overig". */
export const STATS_MAX = 5;

/** Taken's date filter range -> the strip's period (Taken has no period of its own). */
export function taskPeriod(dates) {
  const d = dates && typeof dates === 'object' ? dates : {};
  if (d.range === 'today') return { kind: 'day' };
  if (d.range === 'thisMonth') return { kind: 'month' };
  if (d.range === 'custom' && d.from && d.to) return { kind: 'custom', from: d.from, to: d.to };
  return { kind: 'week' };
}

/** A Routines period as stored on this device: week (default), month or custom with two days. */
export function normalizeRoutinesPeriod(p) {
  const x = p && typeof p === 'object' ? p : {};
  const day = (s) => (typeof s === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(s) ? s : null);
  if (x.kind === 'custom' && day(x.from) && day(x.to)) return x.from <= x.to ? { kind: 'custom', from: x.from, to: x.to } : { kind: 'custom', from: x.to, to: x.from };
  return { kind: x.kind === 'month' ? 'month' : 'week' };
}

/**
 * The strip's window: the period [from, to) and the stretch of the period before that it is compared
 * with, [prevFrom, prevTo). While the period is still going, the comparison stops at the same point
 * (Monday 10:00 against last Monday 10:00), so a week that just began is not "less" than a whole one.
 * `all` has nothing before it: prevFrom null.
 */
export function statsWindow(period, now = new Date(), weekStart = 1) {
  const kind = period && period.kind === 'day' ? 'day' : normalizePeriod(period).kind;
  let from;
  let to;
  if (kind === 'day') {
    from = dayStart(now);
    to = addDays(from, 1);
  } else ({ from, to } = periodRange(period, now, weekStart));
  if (kind === 'all') return { from, to, prevFrom: null, prevTo: null };
  const prevFrom =
    kind === 'day' ? addDays(from, -1)
    : kind === 'month' ? new Date(from.getFullYear(), from.getMonth() - 1, 1)
    : kind === 'custom' ? addDays(from, -Math.round((to - from) / 86400000))
    : addDays(from, -7);
  const going = now >= from && now < to;
  const prevTo = going ? new Date(Math.min(prevFrom.getTime() + (now - from), from.getTime())) : from;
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
 * Tijd: minutes in the period (up to now), minutes in the stretch before, the invoiced minutes and
 * the parts per project. An entry counts in the period its start falls in, as Tijd's columns do.
 */
export function timeStats(entries, projects, win, now = new Date()) {
  const end = new Date(Math.min(win.to.getTime(), now.getTime() + 1));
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

/** The moment a done task counts in: ClickUp's and Google's own done time, else (Notion) its deadline, else its last change. */
export function doneAt(task) {
  const raw = task.doneAt || task.deadline || task.edited;
  if (!raw) return null;
  const d = typeof raw === 'number' || /^\d+$/.test(String(raw)) ? new Date(Number(raw)) : parseAny(String(raw));
  return d && !Number.isNaN(d.getTime()) ? d : null;
}

/**
 * Whether a done task was finished on time: null when that is unknown (no deadline, or no time at
 * all), else done on or before the deadline's day. Notion keeps no done time: its last edit stands
 * in for it here (a done page edited after its deadline's day counts as late).
 */
export function onTime(task) {
  const real = task.doneAt || task.edited;
  if (!task.deadline || !real) return null;
  const done = doneAt({ doneAt: real });
  const dl = parseAny(String(task.deadline));
  if (!done || !dl) return null;
  return ymd(done) <= ymd(dl);
}

/** Taken: tasks done in the period, in the stretch before, on time and late, and the parts per project. */
export function taskStats(done, projects, win, now = new Date()) {
  const end = new Date(Math.min(win.to.getTime(), now.getTime() + 1));
  let value = 0;
  let prev = 0;
  let early = 0;
  let late = 0;
  const per = new Map();
  const seen = new Set();
  for (const task of done) {
    if (!task.done || seen.has(task.key)) continue;
    seen.add(task.key);
    const at = doneAt(task);
    // A Notion deadline is a day: it counts once that day has begun, even later in the period.
    const day = at && task.src === 'notion' && !task.doneAt ? dayStart(at) : at;
    const inside = task.src === 'notion' && !task.doneAt ? inWin(day, win.from, win.to) && day <= now : inWin(at, win.from, end);
    if (inside) {
      value += 1;
      const ok = onTime(task);
      if (ok === true) early += 1;
      if (ok === false) late += 1;
      const key = projects.some((p) => p.id === task.projectId) ? task.projectId : '';
      per.set(key, (per.get(key) || 0) + 1);
    } else if (win.prevFrom && inWin(day, win.prevFrom, win.prevTo)) prev += 1;
  }
  return { value, prev: win.prevFrom ? prev : null, onTime: early, late, parts: foldParts([...per].map(([key, value]) => ({ key, value }))) };
}

/**
 * Done and due moments of one routine between two days (inclusive `fromDay`, exclusive `toDay`),
 * up to now: count routines count each whole period that ended inside, plus the one going on when
 * its target is already met.
 */
function routineShare(r, logs, fromDay, toDay, now, weekStart) {
  let done = 0;
  let total = 0;
  const last = new Date(Math.min(toDay.getTime(), addDays(dayStart(now), 1).getTime()));
  if (r.repeat === 'count') {
    const seen = new Set();
    for (let d = new Date(fromDay); d < last; d = addDays(d, 1)) {
      const p = countProgress(r, d, logs, weekStart);
      if (seen.has(p.from)) continue;
      seen.add(p.from);
      const over = parseYMD(p.to) <= dayStart(now);
      if (!over && p.done < p.target) continue;
      total += 1;
      if (p.done >= p.target) done += 1;
    }
    return { done, total };
  }
  for (let d = new Date(fromDay); d < last; d = addDays(d, 1)) {
    if (!isDue(r, d)) continue;
    for (const s of momentStates(r, d, logs, now)) {
      // Skipped moments and the ones still ahead today don't count.
      if (s.state === 'skipped' || s.state === 'open' || s.state === 'planned') continue;
      total += 1;
      if (s.state === 'done') done += 1;
    }
  }
  return { done, total };
}

const pct = (d, t) => (t ? Math.round((d / t) * 100) : null);

/**
 * Routines: the share done in the period (percent, null when nothing was due yet), the same for the
 * stretch before, and per category ("" = without one) its share, biggest group first. Paused
 * routines don't count. Parts carry `value` (percent) and `total` (moments).
 */
export function routineStats(routines, logs, win, now = new Date(), weekStart = 1) {
  const active = routines.filter((r) => !r.paused);
  const sum = (a, b, list = active) => list.reduce((acc, r) => {
    const s = routineShare(r, logs, dayStart(a), dayStart(b), now, weekStart);
    return { done: acc.done + s.done, total: acc.total + s.total };
  }, { done: 0, total: 0 });
  const cur = sum(win.from, win.to);
  // The stretch before: whole days up to the same weekday/day of month as today.
  const prevEnd = win.prevFrom ? addDays(dayStart(win.prevTo), win.prevTo > dayStart(win.prevTo) ? 1 : 0) : null;
  const before = win.prevFrom ? sum(win.prevFrom, prevEnd, active) : null;
  const cats = new Map();
  for (const r of active) cats.set(r.category || '', [...(cats.get(r.category || '') || []), r]);
  const parts = [...cats]
    .map(([key, list]) => {
      const s = sum(win.from, win.to, list);
      return { key, value: pct(s.done, s.total), total: s.total, done: s.done };
    })
    .filter((p) => p.total > 0)
    .sort((a, b) => b.total - a.total || String(a.key).localeCompare(String(b.key)));
  // At most four rings: more categories fold the smallest into Overig (mockup 7).
  const rest = parts.length > 4 ? parts.slice(3) : [];
  const shown = (rest.length ? parts.slice(0, 3) : parts).map(({ done: _done, ...p }) => p);
  if (rest.length) {
    const done = rest.reduce((n, p) => n + p.done, 0);
    const total = rest.reduce((n, p) => n + p.total, 0);
    shown.push({ key: 'other', value: pct(done, total), total, keys: rest.map((p) => p.key) });
  }
  return { value: pct(cur.done, cur.total), prev: before ? pct(before.done, before.total) : null, parts: shown };
}

/** The window as days for the Notion/ClickUp/Google queries of done tasks: from the stretch before (or the period) on. */
export const doneSince = (win) => win.prevFrom || win.from;

