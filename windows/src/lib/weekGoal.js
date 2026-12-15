// A project's weekly goal (Wim, 2026-12-15; spec section 6, "Weekdoel"): hours per week set on the
// project. Tijd then shows per project what is still to do ("te presteren": the goal minus the time
// tracked that week, a running timer included) and what is still to plan ("in te plannen": that,
// minus the project's blocks from now to the end of the week). Android: WeekGoal.kt.
// A block is any event with a project (redesign 2026-12-15, "Afspraak = Tijdslot"): a time slot,
// an event or meeting that got a project.

import { eventProjectId } from './planning.js';
import { isStatus } from './statusEvents.js';

/** The most hours a week holds. */
export const MAX_WEEK_GOAL = 168;

/** A weekly goal as stored on the project: hours (quarters), or null when there is none. */
export function normalizeWeekGoal(v) {
  const n = typeof v === 'string' ? Number(v.replace(',', '.')) : v;
  if (typeof n !== 'number' || !Number.isFinite(n) || n <= 0) return null;
  return Math.min(MAX_WEEK_GOAL, Math.round(n * 4) / 4);
}

/**
 * What leaving the goal field does with its text: an empty field clears the goal, a number is the
 * new goal, and anything else ("7,5h", "0") keeps the goal it had, as on the phone, which shows an
 * error instead of saving. Returns the goal to keep (null: none).
 */
export function weekGoalFromField(text, current) {
  if (String(text ?? '').trim() === '') return null;
  const goal = normalizeWeekGoal(String(text).trim());
  return goal == null ? (current ?? null) : goal;
}

/** The periods a weekly goal shows in: a whole week (this, last, next). */
export const GOAL_PERIODS = ['week', 'lastWeek', 'nextWeek'];
export const goalPeriod = (period) => !!period && GOAL_PERIODS.includes(period.kind);

/**
 * The project whose weekly goal an event counts as planned time for (lib/planning.js
 * eventProjectId: a time slot's project, else the project kept on the event), or null. Only timed
 * events count: not a whole day, a status event (out of office, focus time, a working location) or
 * an invitation you declined. Routine moments are no events (Ingepland log pages in Notion) and never count; a
 * block counts whatever is in it. Android: WeekGoal.blockProjectId.
 */
export function blockProjectId(ev, projects) {
  if (!ev || ev.allDay || isStatus(ev) || ev.selfDeclined) return null;
  const id = eventProjectId(ev, projects);
  // A project that no longer exists has no goal.
  return id && (projects || []).some((p) => p && p.id === id) ? id : null;
}

/**
 * Minutes of blocks per project inside [from, to): only the part of a block inside it counts,
 * so of a block that is going on now only what is still to come (what is over counts when it was
 * tracked). Returns {projectId: minutes}.
 */
export function plannedBlockMinutes(events, projects, from, to) {
  const out = {};
  const f = from.getTime();
  const t = to.getTime();
  const seen = new Set();
  for (const ev of events || []) {
    const id = blockProjectId(ev, projects);
    if (!id) continue;
    // An event loaded twice (two stretches that overlap) counts once.
    const key = ev.id ? `${ev.calId}/${ev.id}` : null;
    if (key && seen.has(key)) continue;
    if (key) seen.add(key);
    const start = Math.max(f, new Date(ev.start).getTime());
    const end = Math.min(t, new Date(ev.end).getTime());
    // Whole minutes per slot, as the phone counts (WeekGoal.kt).
    if (end > start) out[id] = (out[id] || 0) + Math.floor((end - start) / 60000);
  }
  return out;
}

/**
 * One project's goal read-out, all in minutes. `planned` null: the week's slots are not known (not
 * loaded), so only what is left to do shows.
 * state: 'done' (goal reached; `extra` over it), 'planned' (everything left is planned) or 'open'.
 * barDone / barPlanned: the shares (0–1) of the bar that are tracked and planned.
 */
export function goalRow(goalMinutes, tracked, planned = null) {
  const goal = Math.max(0, goalMinutes);
  const done = Math.max(0, tracked);
  const left = Math.max(0, goal - done);
  const known = planned != null;
  const plan = known ? Math.min(left, Math.max(0, planned)) : 0;
  const toPlan = known ? left - plan : null;
  const state = left <= 0 ? 'done' : known && toPlan <= 0 ? 'planned' : 'open';
  return { goal, tracked: done, left, planned: known ? plan : null, toPlan, state, extra: Math.max(0, done - goal), barDone: goal ? Math.min(1, done / goal) : 0, barPlanned: goal ? plan / goal : 0 };
}

/**
 * The goals of a week. `minutes`: tracked minutes per project in the period ({projectId: minutes});
 * `from`/`to`: the period's week; `loaded`: the stretch of the calendar that is loaded ({from, to}
 * or null). Slots count from `now` (a week that is over has none left; next week counts whole).
 * Returns {rows: {projectId: goalRow}, total: {left, toPlan} | null}; toPlan null when the slots
 * of the week are not all loaded.
 */
export function weekGoals({ projects, minutes = {}, events = [], period, from, to, now = new Date(), loaded = null }) {
  if (!goalPeriod(period)) return { rows: {}, total: null };
  // A goal counts tracked time, so only for a project that tracks time (Notion or Toggl).
  const withGoal = projects.filter((p) => (p.time || p.toggl) && normalizeWeekGoal(p.weekGoal));
  if (!withGoal.length) return { rows: {}, total: null };
  const start = new Date(Math.max(from.getTime(), now.getTime()));
  const past = start >= to;
  const known = past || (!!loaded && new Date(loaded.from) <= start && new Date(loaded.to) >= to);
  const slots = known && !past ? plannedBlockMinutes(events, projects, start, to) : {};
  const rows = {};
  let left = 0;
  let toPlan = 0;
  for (const p of withGoal) {
    const row = goalRow(normalizeWeekGoal(p.weekGoal) * 60, minutes[p.id] || 0, known ? slots[p.id] || 0 : null);
    rows[p.id] = { ...row, past };
    left += row.left;
    toPlan += row.toPlan || 0;
  }
  return { rows, total: { left, toPlan: known ? toPlan : null, past } };
}

/**
 * How long a new time slot dragged from a project's card is: the usual length, shorter when less is
 * still to plan (at least a quarter, in quarters).
 */
export function dragSlotMinutes(row, usual = 120) {
  if (!row || row.toPlan == null || row.toPlan <= 0) return usual;
  return Math.max(15, Math.min(usual, Math.ceil(row.toPlan / 15) * 15));
}

/**
 * For the Afspraak form with a project: what is still to plan of `project`'s weekly goal once the
 * block [start, end) is saved, as a goalRow (its `toPlan` and `state`). `tracked`: the project's minutes
 * tracked in the block's week [from, to); `skip`: the block being edited, which is not counted twice.
 * Null without a goal, for a slot that is over or outside [from, to), and while the week is not
 * all loaded.
 */
export function goalAfterSlot({ project, projects, tracked = 0, events = [], start, end, from, to, now = new Date(), loaded = null, skip = null }) {
  const goal = project && (project.time || project.toggl) ? normalizeWeekGoal(project.weekGoal) : null;
  if (!goal || !(end > start) || end <= now || start < from || start >= to) return null;
  if (!loaded || new Date(loaded.from) > from || new Date(loaded.to) < to) return null;
  const since = new Date(Math.max(from.getTime(), now.getTime()));
  const others = (events || []).filter((ev) => !(skip && ev.id === skip.id && ev.calId === skip.calId));
  const planned = plannedBlockMinutes(others, projects, since, to)[project.id] || 0;
  const own = Math.max(0, Math.floor((Math.min(end.getTime(), to.getTime()) - Math.max(start.getTime(), since.getTime())) / 60000));
  return goalRow(goal * 60, tracked, planned + own);
}
