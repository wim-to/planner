import test from 'node:test';
import assert from 'node:assert/strict';
import { chipToPlan, slotBar, slotParts, dragSlotMinutes, goalAfterSlot, goalPeriod, goalRow, normalizeWeekGoal,
  weekGoalFromField, plannedSlotMinutes, slotProjectId, weekGoals } from './weekGoal.js';
import { SLOT_HEADER } from './planning.js';

const projects = [
  { id: 'web', name: 'Website', slotCal: 'c1', time: { db: 't1' }, weekGoal: 20 },
  { id: 'jv', name: 'Jaarverslag', slotCal: 'c1', toggl: { workspaceId: 1 }, weekGoal: 10 },
  { id: 'adm', name: 'Administratie', slotCal: 'c2' },
];
const at = (d, h, m = 0) => new Date(2026, 11, d, h, m);
const slot = (title, calId, start, end, extra = {}) => ({ title, calId, start, end, description: SLOT_HEADER, ...extra });

test('a goal is hours in quarters, or nothing', () => {
  assert.equal(normalizeWeekGoal(20), 20);
  assert.equal(normalizeWeekGoal('7,5'), 7.5);
  assert.equal(normalizeWeekGoal(7.6), 7.5);
  assert.equal(normalizeWeekGoal(500), 168);
  for (const v of [0, -3, '', null, undefined, 'abc', NaN]) assert.equal(normalizeWeekGoal(v), null);
});

test('goals show for whole weeks only', () => {
  assert.equal(goalPeriod({ kind: 'week' }), true);
  assert.equal(goalPeriod({ kind: 'lastWeek' }), true);
  assert.equal(goalPeriod({ kind: 'nextWeek' }), true);
  for (const kind of ['month', 'all', 'day', 'custom']) assert.equal(goalPeriod({ kind }), false);
  assert.equal(goalPeriod(null), false);
});

test('a slot belongs to the project it is named after, in that project\'s calendar', () => {
  assert.equal(slotProjectId(slot('Website', 'c1', at(15, 9), at(15, 11)), projects), 'web');
  assert.equal(slotProjectId(slot('jaarverslag ', 'c1', at(15, 9), at(15, 11)), projects), 'jv');
  // The only project of its calendar: the slot is its, whatever it was renamed to.
  assert.equal(slotProjectId(slot('Papierwerk', 'c2', at(15, 9), at(15, 11)), projects), 'adm');
  assert.equal(slotProjectId(slot('Iets anders', 'c1', at(15, 9), at(15, 11)), projects), null);
  assert.equal(slotProjectId({ title: 'Tandarts', calId: 'c9', start: at(15, 9), end: at(15, 10) }, projects), null);
  assert.equal(slotProjectId(slot('Website', 'c1', at(15, 0), at(16, 0), { allDay: true }), projects), null);
});

test('only the part of a slot inside the stretch counts', () => {
  const events = [slot('Website', 'c1', at(15, 9), at(15, 11, 30)), slot('Website', 'c1', at(16, 13), at(16, 16)), slot('Website', 'c1', at(14, 9), at(14, 12)), slot('Jaarverslag', 'c1', at(20, 22), at(21, 2))];
  // Tuesday 09:24: the slot going on counts for what is still to come, Monday's is over.
  const got = plannedSlotMinutes(events, projects, at(15, 9, 24), at(21, 0));
  assert.equal(got.web, 126 + 180);
  assert.equal(got.jv, 120);
});

test('what is left to do and to plan', () => {
  const r = goalRow(1200, 390, 540);
  assert.deepEqual([r.left, r.toPlan, r.state], [810, 270, 'open']);
  assert.equal(r.barDone, 390 / 1200);
  assert.equal(r.barPlanned, 540 / 1200);
  assert.deepEqual([goalRow(600, 240, 420).toPlan, goalRow(600, 240, 420).state, goalRow(600, 240, 420).planned], [0, 'planned', 360]);
  const done = goalRow(240, 270, 60);
  assert.deepEqual([done.left, done.toPlan, done.state, done.extra, done.barDone], [0, 0, 'done', 30, 1]);
  // The week's slots are not loaded: only what is left to do.
  assert.deepEqual([goalRow(600, 240).toPlan, goalRow(600, 240).state, goalRow(600, 240).planned], [null, 'open', null]);
});

test('the week\'s goals: tracked, slots from now on, totals', () => {
  const events = [slot('Website', 'c1', at(15, 9), at(15, 11, 30)), slot('Website', 'c1', at(16, 13), at(16, 16)), slot('Jaarverslag', 'c1', at(16, 9), at(16, 12))];
  const args = { projects, minutes: { web: 390, jv: 240, adm: 90 }, events, period: { kind: 'week' }, from: at(14, 0), to: at(21, 0), now: at(15, 9, 24), loaded: { from: at(1, 0), to: at(31, 0) } };
  const g = weekGoals(args);
  assert.deepEqual(Object.keys(g.rows), ['web', 'jv']);
  assert.equal(g.rows.web.toPlan, 1200 - 390 - 306);
  assert.equal(g.rows.jv.toPlan, 600 - 240 - 180);
  assert.deepEqual(g.total, { left: 810 + 360, toPlan: 504 + 180, past: false });
  // Not a week: no goals. No project with a goal: none either.
  assert.deepEqual(weekGoals({ ...args, period: { kind: 'month' } }), { rows: {}, total: null });
  assert.deepEqual(weekGoals({ ...args, projects: [projects[2]] }), { rows: {}, total: null });
  // The calendar has not loaded the whole week: nothing is said about planning.
  const part = weekGoals({ ...args, loaded: { from: at(1, 0), to: at(18, 0) } });
  assert.equal(part.rows.web.toPlan, null);
  assert.equal(part.total.toPlan, null);
  assert.equal(part.total.left, 1170);
  // A week that is over has no slots left: what was not done stays to do.
  const last = weekGoals({ ...args, period: { kind: 'lastWeek' }, now: at(23, 10), loaded: null });
  assert.deepEqual([last.rows.web.left, last.rows.web.toPlan, last.rows.web.past], [810, 810, true]);
  // Next week counts whole.
  const next = weekGoals({ ...args, period: { kind: 'nextWeek' }, minutes: {}, now: at(8, 10) });
  assert.equal(next.rows.web.toPlan, 1200 - 150 - 180);
});

test('a dragged slot is as long as usual, or as what is left to plan', () => {
  assert.equal(dragSlotMinutes(null), 120);
  assert.equal(dragSlotMinutes(goalRow(1200, 390, 540)), 120);
  assert.equal(dragSlotMinutes(goalRow(600, 500, 50)), 60);
  assert.equal(dragSlotMinutes(goalRow(600, 590, 0)), 15);
  assert.equal(dragSlotMinutes(goalRow(600, 240, 420)), 120);
  assert.equal(dragSlotMinutes(goalRow(600, 240)), 120);
});

test('a goal only counts for a project that tracks time', () => {
  const now = new Date(2026, 11, 15, 10, 0);
  const r = weekGoals({ projects: [{ id: 'x', name: 'X', slotCal: 'c1', weekGoal: 5 }], period: { kind: 'week' }, from: new Date(2026, 11, 14), to: new Date(2026, 11, 21), now });
  assert.deepEqual(r, { rows: {}, total: null });
});

test('a slot counts in whole minutes and an event loaded twice counts once', () => {
  const ev = slot('Website', 'c1', at(16, 9, 0), new Date(2026, 11, 16, 10, 0, 30), { id: 'e1' });
  const from = new Date(2026, 11, 16, 9, 0, 10);
  assert.deepEqual(plannedSlotMinutes([ev], projects, from, at(21, 0)), { web: 60 });
  assert.deepEqual(plannedSlotMinutes([ev, { ...ev }], projects, from, at(21, 0)), { web: 60 });
});

test('the slot form: what is left to plan once this slot is saved', () => {
  const week = { from: at(14, 0), to: at(21, 0) };
  const loaded = { from: at(7, 0), to: at(28, 0) };
  const web = projects[0];
  const other = slot('Website', 'c1', at(17, 9), at(17, 11), { id: 'o' });
  const base = { project: web, projects, tracked: 390, events: [other], ...week, now: at(15, 9), loaded };
  // 20 h goal, 6 h 30 tracked, 2 h planned elsewhere, this slot 3 h: 8 h 30 left to plan.
  assert.equal(goalAfterSlot({ ...base, start: at(16, 9), end: at(16, 12) }).toPlan, 510);
  // Editing the other slot itself: it is not counted twice.
  assert.equal(goalAfterSlot({ ...base, start: at(17, 9), end: at(17, 11), skip: other }).toPlan, 690);
  // Of a slot that is going on only what is still to come counts.
  assert.equal(goalAfterSlot({ ...base, events: [], start: at(15, 8), end: at(15, 10) }).toPlan, 750);
  // No goal, a slot that is over, another week, a week that is not loaded: no line.
  assert.equal(goalAfterSlot({ ...base, project: projects[2], start: at(16, 9), end: at(16, 12) }), null);
  assert.equal(goalAfterSlot({ ...base, start: at(14, 9), end: at(14, 12) }), null);
  assert.equal(goalAfterSlot({ ...base, start: at(22, 9), end: at(22, 12) }), null);
  assert.equal(goalAfterSlot({ ...base, loaded: { from: at(15, 0), to: at(28, 0) }, start: at(16, 9), end: at(16, 12) }), null);
});

test('weekGoalFromField: blank clears, a number saves, anything else keeps the old goal', () => {
  assert.equal(weekGoalFromField('', 8), null);
  assert.equal(weekGoalFromField('  ', 8), null);
  assert.equal(weekGoalFromField('7,5', 8), 7.5);
  assert.equal(weekGoalFromField('7.5h', 8), 8);
  assert.equal(weekGoalFromField('0', 8), 8);
  assert.equal(weekGoalFromField('abc', null), null);
});

test('a project chip shows what is still to plan this week, else nothing', () => {
  assert.equal(chipToPlan(goalRow(600, 120, 180)), 300);
  assert.equal(chipToPlan(goalRow(600, 120, 600)), null);
  assert.equal(chipToPlan(goalRow(600, 700, 0)), null);
  assert.equal(chipToPlan({ ...goalRow(600, 0, 0), past: true }), null);
  assert.equal(chipToPlan(goalRow(600, 0)), null);
  assert.equal(chipToPlan(null), null);
  assert.equal(chipToPlan(undefined), null);
});

test('the slot bar splits the goal in tracked, planned, this slot and the rest', () => {
  assert.deepEqual(slotParts(600, 120, 180, 60), { goal: 600, tracked: 120, planned: 180, now: 60, rest: 240, over: 0 });
  // Each part capped at what the goal still holds; what goes beyond it is over.
  assert.deepEqual(slotParts(600, 500, 180, 60), { goal: 600, tracked: 500, planned: 100, now: 0, rest: 0, over: 140 });
  assert.deepEqual(slotParts(600, 700, 0, 60), { goal: 600, tracked: 600, planned: 0, now: 0, rest: 0, over: 160 });
  assert.deepEqual(slotParts(600, -5, -1, -2), { goal: 600, tracked: 0, planned: 0, now: 0, rest: 600, over: 0 });
});

test('the slot bar of the project time form', () => {
  const week = { from: at(14, 0), to: at(21, 0) };
  const loaded = { from: at(7, 0), to: at(28, 0) };
  const other = slot('Website', 'c1', at(17, 9), at(17, 11), { id: 'o' });
  const base = { project: projects[0], projects, tracked: 390, events: [other], ...week, now: at(15, 9), loaded };
  // 20 h goal, 6 h 30 tracked, 2 h planned elsewhere, this slot 3 h: 8 h 30 still to do.
  assert.deepEqual(slotBar({ ...base, start: at(16, 9), end: at(16, 12) }), { goal: 1200, tracked: 390, planned: 120, now: 180, rest: 510, over: 0 });
  assert.equal(slotBar({ ...base, start: at(17, 9), end: at(17, 11), skip: other }).planned, 0);
  assert.equal(slotBar({ ...base, project: projects[2], start: at(16, 9), end: at(16, 12) }), null);
  assert.equal(slotBar({ ...base, start: at(14, 9), end: at(14, 12) }), null);
  assert.equal(slotBar({ ...base, loaded: null, start: at(16, 9), end: at(16, 12) }), null);
});
