// The three places of the redesign (docs/redesign/step4-6.md section 1): what Vandaag, Te plannen,
// Overzicht and a project page show, as pure functions. Android: data/model/PlaceViews.kt, with the same
// test cases (named after the section numbers). The screens only draw what these return. Not
// lib/places.js: that name was taken by the Google Maps place suggestions for an event's location.

import { addDays, dayStart, parseAny, parseYMD, sameDay, ymd } from './dates.js';
import { carriesOver, dayBlocks, eventProjectId, eventShown, isLate, taskKey, taskTimes } from './planning.js';
import { statusKind } from './statusEvents.js';
import { sortTasks } from './taskOrder.js';
import { stillToPlan } from './taskRange.js';
import { entryMinutes } from './timeGroups.js';
import { normalizePeriod } from './timePeriod.js';
import { runningTimers } from './timeTracking.js';
import { normalizeWeekGoal, weekGoals } from './weekGoal.js';
import { calendarMoments, countProgress, isDue, momentStates, periodRange, routineProject, routineRank, supplyLow } from './routines.js';
import { routineStats, statsWindow } from './stats.js';

const rid = (r) => String(r.id).replace(/-/g, '');
const projectIds = (projects) => new Set((projects || []).map((p) => p.id));

/** The events Vandaag counts: shown (not cancelled or declined), of a calendar that is on, not out of office or a working location. */
const visibleEvents = (events, hidden) => {
  const off = new Set(hidden || []);
  return (events || []).filter((ev) => eventShown(ev) && !off.has(ev.calId) && statusKind(ev) !== 'away' && statusKind(ev) !== 'location');
};

/** Whether a running time entry belongs to [projectId] or to one of [tasks]. */
function timerBelongs(entry, projectId, tasks) {
  if (!entry) return false;
  if (projectId && entry.projectId === projectId) return true;
  const keys = new Set((tasks || []).map((t) => t.key));
  if (entry.taskKey && keys.has(entry.taskKey)) return true;
  return (entry.taskIds || []).some((id) => keys.has(taskKey('notion', id)));
}

/**
 * The day a late task shows in red (1.1 `late`): its deadline's day, or the last day of a planning
 * that ended before today.
 */
function lateDay(task, now) {
  if (task.deadline && isLate(task, now)) {
    const d = parseAny(String(task.deadline));
    if (d && !Number.isNaN(d.getTime())) return ymd(d);
  }
  const tt = taskTimes(task);
  return tt ? ymd(new Date(tt.end.getTime() - 1)) : null;
}

/** Whether an open task is late (Te laat): its deadline passed, or it has none and its planning ended before today. */
export const lateTask = (task, now = new Date()) => !!task && !task.done && (isLate(task, now) || carriesOver(task, dayStart(now)));

/** Whether an open task is due today: its deadline is today (a day, or a moment that hasn't passed yet). */
function dueToday(task, now) {
  if (!task.deadline || isLate(task, now)) return false;
  const d = parseAny(String(task.deadline));
  return !!d && !Number.isNaN(d.getTime()) && sameDay(d, now);
}

/** Whether a task is planned today for the whole day (no time). */
function plannedTodayAllDay(task, now) {
  const tt = taskTimes(task);
  return !!tt && tt.allDay && tt.start <= dayStart(now) && tt.end > dayStart(now);
}

/**
 * The routine moments of [day] for Vandaag: the planned ones of the calendar (calendarMoments) and
 * today's fixed moments without a planned page that are still open (not done, skipped or missed).
 */
function todayMoments(routines, logs, day, now) {
  const planned = calendarMoments(routines, logs, day, now);
  const shown = new Set(planned.map((m) => `${rid(m.routine)}|${m.time || ''}`));
  const key = ymd(day);
  const extra = [];
  for (const r of routines) {
    if (r.paused || r.repeat === 'count' || r.always) continue;
    momentStates(r, day, logs, now).forEach((s, i) => {
      if (s.state !== 'open' || s.log || shown.has(`${rid(r)}|${s.time || ''}`)) return;
      extra.push({ id: `rt:${rid(r)}:${key}:${i}`, day: key, routine: r, time: s.time, state: 'open', log: null });
    });
  }
  return [...planned, ...extra].sort((a, b) => (a.time || '').localeCompare(b.time || '') || a.routine.name.localeCompare(b.routine.name));
}

/** A dayBlocks block as a Vandaag item: {kind, id, start, end (Dates), block}. */
function itemOf(block, d0) {
  const start = new Date(d0.getTime() + block.start * 60000);
  const end = new Date(d0.getTime() + block.end * 60000);
  if (block.type === 'event') {
    const ev = block.event;
    return { kind: block.isBlock ? 'block' : ev.hasGuests ? 'meeting' : 'event', id: block.id, start: new Date(ev.start), end: new Date(ev.end), block };
  }
  return { kind: block.type, id: block.id, start, end, block };
}

/** One restart chip per task / description / project: the same timer twice is one chip. */
const recentKey = (e) => `${e.projectId || ''}|${(e.taskIds || [])[0] || e.taskKey || ''}|${String(e.description || '').trim().toLowerCase()}`;

/**
 * 1.1 Vandaag. Arguments: {now, events (the loaded ones), tasks, routines, logs (the Notion log),
 * entries (time entries: the running ones and the recent ones), settings ({projects, weekStart}),
 * meetings (planning.meetings), hiddenCalendars (device calHidden), loadedRange (lib/planning.js
 * eventsLoadedOn), compact (lib/dayLabels.js labelKind)}. Returns:
 * - `now`: {kind: 'block' | 'event' | 'meeting', item, projectId, tasks, routines, timer} for the
 *   block or appointment going on now (a block before an ordinary event; with two, the one that
 *   started last; its timer only when it belongs to it: same project or one of its tasks), else
 *   {kind: 'timer', timer} for a running timer, else null.
 * - `timer`: the running timer shown (the newest); `runningCount`: how many run.
 * - `idle` (only when `now` is null): {next: the next timed item today or null, recent: the last
 *   two time entries (restart chips)}.
 * - `later`: {allDay: today's all-day events, items: the rest of today from now in time order:
 *   routine moments, meetings, blocks with their tasks, appointments, planned timed tasks}.
 * - `todo` (Nog te doen): [{kind: 'task', task} | {kind: 'count', routine, progress} | {kind:
 *   'moment', moment}]: open tasks due today or planned today without a time (or planned earlier
 *   today and not done), count routines still behind in their period, routine moments planned
 *   today without a time.
 * - `late` (Te laat): [{task, day}], oldest day first: deadline passed, or no deadline and planned
 *   on a past day. Routines missed today are not late.
 */
export function today({ now = new Date(), events = [], tasks = [], routines = [], logs = [], entries = [], settings = {}, meetings = {}, hiddenCalendars = [], loadedRange, compact } = {}) {
  const projects = settings.projects || [];
  const weekStart = settings.weekStart ?? 1;
  const d0 = dayStart(now);
  const open = tasks.filter((t) => !t.done);
  const evs = visibleEvents(events, hiddenCalendars);
  const active = routines.filter((r) => !r.paused);
  const moments = todayMoments(active, logs, d0, now);
  const day = dayBlocks({ day: d0, events: evs, tasks: open, meetings, loadedRange, projects, today: null, compact, routineMoments: () => moments });

  // Now: the block or appointment going on, a block first, the latest start first.
  const going = day.timed
    .filter((b) => b.type === 'event' && !b.event.allDay && new Date(b.event.start) <= now && new Date(b.event.end) > now)
    .sort((a, b) => (b.isBlock ? 1 : 0) - (a.isBlock ? 1 : 0) || new Date(b.event.start) - new Date(a.event.start));
  const running = runningTimers(entries);
  const timer = running[0] || null;
  let current = null;
  if (going.length) {
    const b = going[0];
    const item = itemOf(b, d0);
    const projectId = eventProjectId(b.event, projects);
    const own = (b.routines || []).filter((m) => m.state !== 'done' && m.state !== 'skipped');
    current = { kind: item.kind, item, projectId, tasks: b.tasks, routines: own, timer: timer && timerBelongs(timer, projectId, b.tasks) ? timer : null };
  } else if (timer) current = { kind: 'timer', timer };

  // Later: what is still to come today, the current item left out.
  const nowMin = now.getHours() * 60 + now.getMinutes();
  const items = [];
  const endedTasks = [];
  for (const b of day.timed) {
    if (current && current.item && b.id === current.item.id) continue;
    if (b.type === 'routine' && (b.moment.state === 'done' || b.moment.state === 'skipped' || b.moment.state === 'missed')) continue;
    const item = itemOf(b, d0);
    if (b.end <= nowMin && b.type !== 'routine') {
      if (b.type === 'task') endedTasks.push(b.task);
      // An ended block's open tasks stay in sight: they move to Nog te doen, as a planned task does.
      for (const t of b.tasks || []) endedTasks.push(t);
      continue;
    }
    items.push(item);
  }
  items.sort((a, b) => a.start - b.start || a.end - b.end);
  // The day line: compact calendars' days (holidays, birthdays) and the other all-day events.
  const allDay = [...day.labels.map((l) => l.event), ...day.allDay.filter((b) => b.type === 'event').map((b) => b.event)];

  // Late: deadline passed, or planned on a past day without a deadline.
  const late = open
    .filter((t) => lateTask(t, now))
    .map((task) => ({ task, day: lateDay(task, now) }))
    .sort((a, b) => String(a.day).localeCompare(String(b.day)) || String(a.task.title).localeCompare(String(b.task.title)));
  const lateKeys = new Set(late.map((x) => x.task.key));

  // Nog te doen: tasks of today not drawn at a time, count routines still behind, whole-day moments.
  const atTime = new Set();
  for (const it of [...items, ...(current && current.item ? [current.item] : [])]) {
    if (it.block.type === 'task') atTime.add(it.block.task.key);
    for (const t of it.block.tasks || []) atTime.add(t.key);
  }
  const todoTasks = sortTasks(open.filter((t) => !lateKeys.has(t.key) && !atTime.has(t.key) && (dueToday(t, now) || plannedTodayAllDay(t, now) || endedTasks.includes(t))));
  const rank = routineRank({ projects, routineOrder: settings.routineOrder });
  const counts = active
    .filter((r) => r.repeat === 'count')
    .map((routine) => ({ kind: 'count', routine, progress: countProgress(routine, now, logs, weekStart) }))
    .filter((x) => x.progress.done < x.progress.target)
    .sort((a, b) => rank(a.routine, b.routine));
  const wholeDay = day.allDay.filter((b) => b.type === 'routine' && b.moment.state !== 'done' && b.moment.state !== 'skipped').map((b) => ({ kind: 'moment', moment: b.moment }));
  const todo = [...todoTasks.map((task) => ({ kind: 'task', task })), ...counts, ...wholeDay];

  // Idle: the next timed item and two restart chips.
  let idle = null;
  if (!current) {
    const next = items.find((it) => it.start >= now) || null;
    const seen = new Set();
    const recent = [];
    for (const e of [...entries].filter((x) => !x.running && x.start).sort((a, b) => (b.end || b.start) - (a.end || a.start))) {
      const k = recentKey(e);
      if (seen.has(k)) continue;
      seen.add(k);
      recent.push(e);
      if (recent.length === 2) break;
    }
    idle = { next, recent };
  }
  return { now: current, timer, runningCount: running.length, idle, later: { allDay, items }, todo, late };
}

/** The Te plannen filter (`planFilter`, this device only): {hiddenProjects: project ids left out, '' = Zonder project}. */
export function normalizePlanFilter(f) {
  const hiddenProjects = Array.isArray(f?.hiddenProjects) ? [...new Set(f.hiddenProjects.filter((x) => typeof x === 'string'))] : [];
  return { hiddenProjects };
}

/** Whether the Te plannen filter leaves anything out. */
export const planFilterOn = (f) => normalizePlanFilter(f).hiddenProjects.length > 0;

/**
 * What of a routine is still to plan from [from] to [to] (Dates, [to] exclusive), never before
 * today: a count routine's first period with fewer Ingepland and Gedaan pages than its count ({left,
 * from: its first day}); a fixed-moment routine without "Altijd inplannen" its due days without
 * any page ({days}). Null when nothing is.
 */
export function routineToPlan(r, logs, from, to, now = new Date(), weekStart = 1) {
  if (r.paused || (r.repeat !== 'count' && r.always)) return null;
  const id = rid(r);
  const own = (logs || []).filter((l) => String(l.routine).replace(/-/g, '') === id && (l.state === 'planned' || l.state === 'done'));
  const start = new Date(Math.max(dayStart(from).getTime(), dayStart(now).getTime()));
  if (r.repeat === 'count') {
    for (let d = start; d < to; ) {
      const [pf, pt] = periodRange(r.period, d, weekStart);
      const pages = own.filter((l) => l.day >= pf && l.day < pt).reduce((n, l) => n + (l.state === 'done' ? l.count || 1 : 1), 0);
      if (pages < r.count) return { left: r.count - pages, from: pf };
      d = parseYMD(pt);
    }
    return null;
  }
  const days = [];
  for (let d = start; d < to; d = addDays(d, 1)) {
    if (!isDue(r, d)) continue;
    const key = ymd(d);
    // Any page of the day (Overgeslagen too) means the day is dealt with.
    if (!(logs || []).some((l) => String(l.routine).replace(/-/g, '') === id && l.day === key)) days.push(key);
  }
  return days.length ? { days } : null;
}

/**
 * 1.2 Te plannen. Arguments: {tasks, routines, logs, events, settings ({projects, weekStart,
 * routineOrder}), range ({from, to}: the shown period, [to] exclusive), showPlanned (also planned
 * tasks), filter (planFilter), minutes (tracked minutes this week per project, for the goals),
 * loaded (the loaded stretch of the calendar), now}. One group per project in project order, then
 * "Zonder project" (project null); each {project, goal (a weekGoals row or null), tasks (open, in
 * the Taken order), routines ([{routine, plan}] still to plan)}; groups with nothing are left out.
 */
export function toPlan({ tasks = [], routines = [], logs = [], events = [], settings = {}, range, showPlanned = false, filter = null, minutes = {}, loaded = null, now = new Date() } = {}) {
  const projects = settings.projects || [];
  const weekStart = settings.weekStart ?? 1;
  const known = projectIds(projects);
  const hidden = new Set(normalizePlanFilter(filter).hiddenProjects);
  const from = range?.from || dayStart(now);
  const to = range?.to || addDays(dayStart(now), 7);
  const week = periodRange('week', now, weekStart).map(parseYMD);
  const goals = weekGoals({ projects, minutes, events, period: { kind: 'week' }, from: week[0], to: week[1], now, loaded }).rows;
  const open = tasks.filter((t) => !t.done && (showPlanned || stillToPlan(t, now)));
  const rank = routineRank({ projects, routineOrder: settings.routineOrder });
  const plannable = routines
    .filter((r) => !r.paused)
    .sort(rank)
    .map((routine) => ({ routine, plan: routineToPlan(routine, logs, from, to, now, weekStart) }))
    .filter((x) => x.plan);
  const groups = projects.map((p) => ({
    project: p,
    goal: goals[p.id] || null,
    tasks: sortTasks(open.filter((t) => t.projectId === p.id)),
    routines: plannable.filter((x) => routineProject(x.routine, projects)?.id === p.id),
  }));
  groups.push({
    project: null,
    goal: null,
    tasks: sortTasks(open.filter((t) => !known.has(t.projectId))),
    routines: plannable.filter((x) => !routineProject(x.routine, projects)),
  });
  return groups.filter((g) => !hidden.has(g.project ? g.project.id : '') && (g.goal || g.tasks.length || g.routines.length));
}

/** Overzicht's periods: Week (default), Maand, Aangepast (two days). */
export function normalizeOverviewPeriod(p) {
  const x = normalizePeriod(p);
  return x.kind === 'month' || x.kind === 'custom' ? x : { kind: 'week' };
}

/** Routines' done and due moments in the window, and the missed ones (due, not done or skipped). */
function routinePart(list, logs, win, now, weekStart, projects) {
  if (!list.length) return null;
  const s = routineStats(list, logs, win, now, weekStart, projects);
  return { done: s.done, total: s.total, pct: s.value, missed: s.total - s.done };
}

/**
 * 1.3 Overzicht. Arguments: {period (Week, Maand, Aangepast), tasks, routines, logs, entries (time
 * entries of the period and the one before), events, settings ({projects, weekStart}), loaded,
 * now}. Returns {period, window (stats.js statsWindow), totals, cards, rows}:
 * - totals: {tasks: {open, late}, routines: {pct, done, total, missed} | null, time: {minutes,
 *   prev, diff} | null} (time only when a project tracks time).
 * - cards: one per project in project order with only the parts it has: tasks {late, open} (it has
 *   task sources or tasks), routines {done, total, missed, low} (it has active routines), time
 *   {tracked, goal (a weekGoals row in a Week, else null)} (it tracks time); without parts, no card.
 * - rows: {tasks: {open, late}, routines: {count, paused}, time: {minutes} | null}.
 */
export function overview({ period, tasks = [], routines = [], logs = [], entries = [], events = [], settings = {}, loaded = null, now = new Date() } = {}) {
  const projects = settings.projects || [];
  const weekStart = settings.weekStart ?? 1;
  const p = normalizeOverviewPeriod(period);
  const win = statsWindow(p, now, weekStart);
  const open = tasks.filter((t) => !t.done);
  const late = open.filter((t) => lateTask(t, now));
  const active = routines.filter((r) => !r.paused);
  const tracks = (x) => !!(x.time || x.toggl);
  const timing = projects.some(tracks);
  const end = new Date(Math.min(win.to.getTime(), now.getTime() + 1));
  const inWin = (e, a, b) => !!e.start && e.start >= a && e.start < b;
  const tracked = {};
  let total = 0;
  let prev = 0;
  for (const e of entries) {
    const m = Math.max(0, entryMinutes(e, now));
    if (inWin(e, win.from, end)) {
      total += m;
      if (e.projectId) tracked[e.projectId] = (tracked[e.projectId] || 0) + m;
    } else if (win.prevFrom && inWin(e, win.prevFrom, win.prevTo)) prev += m;
  }
  const goals = p.kind === 'week' ? weekGoals({ projects, minutes: tracked, events, period: { kind: 'week' }, from: win.from, to: win.to, now, loaded }).rows : {};
  const cards = [];
  for (const proj of projects) {
    const own = open.filter((t) => t.projectId === proj.id);
    const hasTasks = (proj.sources || []).length > 0 || own.length > 0;
    const rs = active.filter((r) => routineProject(r, projects)?.id === proj.id);
    const card = {
      project: proj,
      tasks: hasTasks ? { open: own.length, late: own.filter((t) => lateTask(t, now)).length } : null,
      routines: rs.length ? { ...routinePart(rs, logs, win, now, weekStart, projects), low: rs.filter(supplyLow).length } : null,
      time: tracks(proj) ? { tracked: tracked[proj.id] || 0, goal: normalizeWeekGoal(proj.weekGoal) ? goals[proj.id] || null : null } : null,
    };
    if (card.tasks || card.routines || card.time) cards.push(card);
  }
  const minutes = timing ? { minutes: total, prev: win.prevFrom ? prev : null, diff: win.prevFrom ? total - prev : null } : null;
  return {
    period: p,
    window: win,
    totals: { tasks: { open: open.length, late: late.length }, routines: routinePart(active, logs, win, now, weekStart, projects), time: minutes },
    cards,
    rows: { tasks: { open: open.length, late: late.length }, routines: { count: active.length, paused: routines.length - active.length }, time: timing ? { minutes: total } : null },
  };
}

/** A project page's tabs, in this order (1.4). */
export const PROJECT_TABS = ['tasks', 'routines', 'time', 'notes'];

/**
 * 1.4 The project page: its tabs (Taken when it has task sources, Routines when it has routines,
 * Tijd when it tracks time in Notion or Toggl, Verslagen when it has a meeting-notes database) and
 * the first one, which opens first (null: none).
 */
export function projectPage(project, routines = [], projects = [project]) {
  if (!project) return { tabs: [], first: null };
  const has = {
    tasks: (project.sources || []).length > 0,
    routines: routines.some((r) => routineProject(r, projects)?.id === project.id),
    time: !!(project.time || project.toggl),
    notes: !!(project.notes && project.notes.db),
  };
  const tabs = PROJECT_TABS.filter((t) => has[t]);
  return { tabs, first: tabs[0] || null };
}
