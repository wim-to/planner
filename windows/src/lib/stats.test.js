import test from 'node:test';
import assert from 'node:assert/strict';
import { STATS_MAX, STATS_PERIODS, doneSince, normalizeStatsPeriod, statsDates, statsPeriodsOf, statsTasks, foldParts, normalizeRoutinesPeriod, periodDays, periodDaysText, routineScopeSplit, routineStats, statsWindow, taskDoneSince, taskOverview, taskPeriod, taskScopeSplit, timeScopeSplit, timeStats } from './stats.js';
import { normalizeRoutine } from './routines.js';
import { addDays, ymd } from './dates.js';

process.env.TZ = 'Europe/Brussels';

// Wednesday 16 December 2026, 10:00.
const NOW = new Date(2026, 11, 16, 10, 0);
const at = (d, h = 9, m = 0) => new Date(2026, 11, d, h, m);
const projects = [
  { id: 'a', name: 'A', color: '#039BE5' },
  { id: 'b', name: 'B', color: '#F4511E' },
];

test("Taken's strip names exactly the period of its date filter", () => {
  assert.deepEqual(taskPeriod({ range: 'today' }), { kind: 'day' });
  assert.deepEqual(taskPeriod({ range: 'thisMonth' }), { kind: 'month' });
  assert.deepEqual(taskPeriod({ range: 'nextWeek' }), { kind: 'nextWeek' });
  assert.deepEqual(taskPeriod({ range: 'custom', from: '2026-12-01', to: '2026-12-10' }), { kind: 'custom', from: '2026-12-01', to: '2026-12-10' });
  assert.deepEqual(taskPeriod({ range: 'overdue' }), { kind: 'overdue' });
  assert.deepEqual(taskPeriod({ range: 'any' }), { kind: 'all' });
  assert.deepEqual(taskPeriod(null), { kind: 'all' });
});

test('a stored summary period is one of the shared periods without Aangepast', () => {
  assert.deepEqual(normalizeRoutinesPeriod(null), { kind: 'week' });
  assert.deepEqual(normalizeRoutinesPeriod({ kind: 'all' }), { kind: 'all' });
  assert.deepEqual(normalizeRoutinesPeriod({ kind: 'nextWeek' }), { kind: 'nextWeek' });
  assert.deepEqual(normalizeRoutinesPeriod({ kind: 'custom', from: '2026-12-01', to: '2026-12-09' }), { kind: 'week' });
  assert.deepEqual(normalizeStatsPeriod('month'), { kind: 'month' });
  assert.deepEqual(STATS_PERIODS, ['lastMonth', 'lastWeek', 'day', 'week', 'month', 'nextWeek', 'all']);
});

test("Taken's summary period counts on the list's date field and keeps late tasks", () => {
  const df = statsDates({ kind: 'week' }, { field: 'planning', range: 'overdue' });
  assert.deepEqual(df, { field: 'planning', range: 'thisWeek', from: '', to: '' });
  assert.equal(statsDates({ kind: 'all' }, null).range, 'any');
  const tasks = [
    { key: 'a', ps: '2026-12-15' },
    { key: 'b', ps: '2026-12-22' },
    { key: 'c', deadline: '2026-12-01' },
  ];
  assert.deepEqual(statsTasks(tasks, df, NOW, 1).map((x) => x.key), ['a', 'c']);
});

test('a device from before keeps its period for the summary and shows everything in the list', () => {
  const old = statsPeriodsOf({ timePeriod: { kind: 'month' }, tasksDates: { field: 'deadline', range: 'thisWeek' } });
  assert.deepEqual(old.timeStatsPeriod, { kind: 'month' });
  assert.deepEqual(old.timePeriod, { kind: 'all' });
  assert.deepEqual(old.tasksStatsPeriod, { kind: 'week' });
  assert.equal(old.tasksDates.range, 'any');
  // A filter choice (Achterstallig) stays in the list; the summary starts at this week.
  const late = statsPeriodsOf({ tasksDates: { range: 'overdue' } });
  assert.equal(late.tasksDates.range, 'overdue');
  assert.deepEqual(late.tasksStatsPeriod, { kind: 'week' });
  // A fresh device: Alle in the list, this week in the summary.
  assert.deepEqual(statsPeriodsOf({}), { tasksDates: { field: 'deadline', range: 'any', from: '', to: '' }, tasksStatsPeriod: { kind: 'week' }, timeStatsPeriod: { kind: 'week' }, timePeriod: { kind: 'all' } });
  // Once split, each keeps its own.
  const now = statsPeriodsOf({ timeStatsPeriod: { kind: 'day' }, timePeriod: { kind: 'lastWeek' }, tasksStatsPeriod: { kind: 'month' }, tasksDates: { range: 'thisWeek' } });
  assert.deepEqual(now, { tasksDates: { field: 'deadline', range: 'thisWeek', from: '', to: '' }, tasksStatsPeriod: { kind: 'month' }, timeStatsPeriod: { kind: 'day' }, timePeriod: { kind: 'lastWeek' } });
});

test('this week is compared with last week up to the same moment', () => {
  const w = statsWindow({ kind: 'week' }, NOW, 1);
  assert.equal(ymd(w.from), '2026-12-14');
  assert.equal(ymd(w.to), '2026-12-21');
  assert.equal(ymd(w.prevFrom), '2026-12-07');
  assert.deepEqual(w.prevTo, new Date(2026, 11, 9, 10, 0));
  assert.equal(ymd(doneSince(w)), '2026-12-07');
});

test('the same moment before is by the clock, also when the clock changed in between', () => {
  // Summer time ended on Sunday 25 October 2026.
  const w = statsWindow({ kind: 'week' }, new Date(2026, 9, 26, 10, 0), 1);
  assert.deepEqual(w.prevTo, new Date(2026, 9, 19, 10, 0));
  const sunday = statsWindow({ kind: 'week' }, new Date(2026, 9, 25, 10, 0), 1);
  assert.deepEqual(sunday.prevTo, new Date(2026, 9, 18, 10, 0));
});

test('a month goes back a month, a day a day; Altijd has nothing to compare with', () => {
  const m = statsWindow({ kind: 'month' }, NOW, 1);
  assert.equal(ymd(m.prevFrom), '2026-11-01');
  assert.deepEqual(m.prevTo, new Date(2026, 10, 16, 10, 0));
  const d = statsWindow({ kind: 'day' }, NOW, 1);
  assert.equal(ymd(d.from), '2026-12-16');
  assert.equal(ymd(d.prevFrom), '2026-12-15');
  const all = statsWindow({ kind: 'all' }, NOW, 1);
  assert.equal(all.prevFrom, null);
  assert.equal(doneSince(all), all.from);
});

test('a past custom period is compared with as many days right before it, whole', () => {
  const c = statsWindow({ kind: 'custom', from: '2026-12-01', to: '2026-12-10' }, NOW, 1);
  assert.equal(ymd(c.prevFrom), '2026-11-21');
  assert.equal(ymd(c.prevTo), '2026-12-01');
});

test('more than five parts fold the smallest into Overig', () => {
  const parts = [1, 7, 3, 9, 2, 5].map((value, i) => ({ key: `p${i}`, value }));
  const out = foldParts(parts);
  assert.equal(out.length, STATS_MAX);
  assert.deepEqual(out.slice(0, 4).map((p) => p.value), [9, 7, 5, 3]);
  assert.deepEqual(out[4], { key: 'other', value: 3, keys: ['p4', 'p0'] });
  assert.deepEqual(foldParts([{ key: 'x', value: 0 }, { key: 'y', value: 2 }]), [{ key: 'y', value: 2 }]);
});

test('Tijd: an entry that starts just after now counts, as in the list', () => {
  // A timer started after one whose end was rounded up to 10:15 starts after now (10:00).
  const entries = [{ id: 1, projectId: 'a', start: at(16, 10, 15), end: at(16, 10, 30) }];
  assert.equal(timeStats(entries, projects, statsWindow({ kind: 'week' }, NOW, 1), NOW).value, 15);
});

test('Tijd: minutes this week, last week up to now, invoiced, per project', () => {
  const w = statsWindow({ kind: 'week' }, NOW, 1);
  const entries = [
    { id: 1, projectId: 'a', start: at(14, 9), end: at(14, 11), invoiced: true },
    { id: 2, projectId: 'b', start: at(15, 9), end: at(15, 10) },
    { id: 3, projectId: 'zz', start: at(16, 8), end: at(16, 8, 30) },
    { id: 4, projectId: 'a', start: at(8, 9), end: at(8, 12) }, // last week, before Wednesday 10:00
    { id: 5, projectId: 'a', start: at(11, 9), end: at(11, 12) }, // last Friday: after that moment
    { id: 6, projectId: 'a', start: at(16, 9, 30), running: true },
  ];
  const s = timeStats(entries, projects, w, NOW);
  assert.equal(s.value, 120 + 60 + 30 + 30);
  assert.equal(s.prev, 180);
  assert.equal(s.invoiced, 120);
  assert.deepEqual(s.parts, [{ key: 'a', value: 150 }, { key: 'b', value: 60 }, { key: '', value: 30 }]);
  assert.equal(timeStats(entries, projects, statsWindow({ kind: 'all' }, NOW, 1), NOW).prev, null);
});

test('Taken: open tasks of the list, done ones in the same period, late and planned, per project', () => {
  const dates = { field: 'deadline', range: 'thisWeek' };
  const open = [
    { key: 'o1', projectId: 'a', deadline: '2026-12-15' }, // Tuesday, before today: late
    { key: 'o2', projectId: 'a', deadline: '2026-12-18', ps: '2026-12-18T09:00:00', pe: '2026-12-18T10:00:00' },
    { key: 'o3', projectId: 'b', deadline: '2026-12-16' },
  ];
  const done = [
    { key: 'd1', done: true, projectId: 'a', deadline: '2026-12-14' },
    { key: 'd2', done: true, projectId: 'b', deadline: '2026-12-08' }, // last week: not this period
    { key: 'd1', done: true, projectId: 'a', deadline: '2026-12-14' }, // twice: once
    { key: 'o3', done: true, projectId: 'b', deadline: '2026-12-16' }, // open here wins
  ];
  const s = taskOverview(open, done, projects, dates, NOW, 1);
  assert.equal(s.value, 3);
  assert.equal(s.done, 1);
  assert.equal(s.total, 4);
  assert.equal(s.late, 1);
  assert.equal(s.planned, 1);
  assert.equal(s.unplanned, 2);
  assert.deepEqual(s.parts, [{ key: 'a', value: 2 }, { key: 'b', value: 1 }]);
  // Alle, Achterstallig and Zonder datum have no period to count done tasks in.
  assert.equal(taskOverview(open, done, projects, { range: 'any' }, NOW, 1).done, null);
  assert.equal(taskOverview(open, done, projects, { range: 'overdue' }, NOW, 1).total, null);
});

test("Taken's done tasks are asked from the period's first day, at most two weeks back by default", () => {
  assert.equal(ymd(taskDoneSince({ range: 'lastWeek' }, NOW, 1)), '2026-12-02');
  assert.equal(ymd(taskDoneSince({ range: 'nextWeek' }, NOW, 1)), '2026-12-02');
  assert.equal(ymd(taskDoneSince({ range: 'thisMonth' }, NOW, 1)), '2026-12-01');
  assert.equal(ymd(taskDoneSince({ range: 'custom', from: '2026-10-01', to: '2026-10-05' }, NOW, 1)), '2026-10-01');
  assert.equal(ymd(taskDoneSince({ range: 'any' }, NOW, 1)), '2026-12-02');
});

test('Routines: share of past moments done this week, last week up to today, per category', () => {
  const pills = normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00', '20:00'], category: 'Medicatie' });
  const plants = normalizeRoutine({ id: 'r2', name: 'Planten', times: ['18:00'] });
  const off = normalizeRoutine({ id: 'r3', name: 'Oud', times: ['07:00'], paused: true });
  const log = (r, day, time, state = 'done') => ({ routine: r, day, time, state, count: 1 });
  const logs = [
    log('r1', '2026-12-14', '08:00'), log('r1', '2026-12-14', '20:00'),
    log('r1', '2026-12-15', '08:00'),
    log('r1', '2026-12-16', '08:00'),
    log('r2', '2026-12-14', '18:00'), log('r2', '2026-12-15', '18:00', 'skipped'),
    log('r1', '2026-12-07', '08:00'), log('r1', '2026-12-08', '08:00'), log('r1', '2026-12-09', '08:00'), log('r1', '2026-12-09', '20:00'),
  ];
  const w = statsWindow({ kind: 'week' }, NOW, 1);
  const s = routineStats([pills, plants, off], logs, w, NOW, 1);
  // This week: pills 4 of 5 past moments (Wednesday 20:00 is still ahead), plants 1 of 1 (skipped left out).
  assert.equal(s.value, 83);
  // Last week Monday-Wednesday: pills 4 of 6, plants 0 of 3.
  assert.equal(s.prev, 44);
  assert.equal(s.done, 5);
  assert.equal(s.total, 6);
  assert.deepEqual(s.parts, [{ key: 'Medicatie', value: 4, done: 4, total: 5 }, { key: '', value: 1, done: 1, total: 1 }]);
});

test('more than five routine categories fold the smallest into Overig', () => {
  const r = (id, category) => normalizeRoutine({ id, name: id, times: ['08:00'], category });
  const routines = [r('a', 'A'), r('a2', 'A'), r('b', 'B'), r('c', 'C'), r('d', 'D'), r('e', 'E'), r('f', 'F')];
  const logs = [{ routine: 'a', day: '2026-12-14', time: '08:00', state: 'done', count: 1 }, { routine: 'f', day: '2026-12-14', time: '08:00', state: 'done', count: 1 }];
  const s = routineStats(routines, logs, statsWindow({ kind: 'week' }, NOW, 1), NOW, 1);
  assert.equal(s.parts.length, 5);
  assert.deepEqual(s.parts.slice(0, 2).map((p) => p.key), ['A', 'F']);
  // The two smallest (no moment done, three due each) together.
  assert.deepEqual(s.parts[4], { key: 'other', value: 0, done: 0, total: 6, keys: ['D', 'E'] });
});

// Owner, 2026-12-15: the strip follows the period and the project or category filters, never the
// scope row (Niet ingepland / Niet gefactureerd); only the list is narrowed by it.
test('Taken: Niet ingepland narrows the list, the strip still counts the planned tasks', () => {
  const tasks = [
    { key: 'p', projectId: 'a', deadline: '2026-12-18', ps: '2026-12-18T09:00:00', pe: '2026-12-18T10:00:00' },
    { key: 'u', projectId: 'a', deadline: '2026-12-17' },
  ];
  const { strip, list } = taskScopeSplit(tasks, 'unplanned', NOW);
  assert.deepEqual(list.map((x) => x.key), ['u']);
  assert.deepEqual(strip.map((x) => x.key), ['p', 'u']);
  const s = taskOverview(strip, [], projects, { range: 'thisWeek' }, NOW, 1);
  assert.equal(s.planned, 1);
  assert.equal(s.unplanned, 1);
  // Alle: the list and the strip are the same.
  assert.deepEqual(taskScopeSplit(tasks, 'all', NOW).list, tasks);
});

test('Routines: Niet ingepland narrows the list, the strip keeps every routine of the filter', () => {
  const planned = { ...normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00'] }), always: true };
  const open = normalizeRoutine({ id: 'r2', name: 'Planten', times: ['18:00'] });
  const { strip, list } = routineScopeSplit([planned, open], [], 'unplanned', NOW, 1);
  assert.deepEqual(list.map((r) => r.id), ['r2']);
  assert.deepEqual(strip.map((r) => r.id), ['r1', 'r2']);
  assert.equal(routineScopeSplit([planned, open], [], 'all', NOW, 1).list.length, 2);
});

test('Tijd: Niet gefactureerd narrows the list, the strip still splits invoiced and not yet', () => {
  const entries = [
    { id: 1, projectId: 'a', start: at(14, 9), end: at(14, 11), invoiced: true },
    { id: 2, projectId: 'a', start: at(15, 9), end: at(15, 10) },
  ];
  const { strip, list } = timeScopeSplit(entries, false);
  assert.deepEqual(list.map((e) => e.id), [2]);
  const s = timeStats(strip, projects, statsWindow({ kind: 'week' }, NOW, 1), NOW);
  assert.equal(s.value, 180);
  assert.equal(s.invoiced, 120);
  assert.equal(timeScopeSplit(entries, true).list.length, 2);
});

test("the strip's period read-out: the period's days in the language's short form, none for Alle", () => {
  assert.equal(periodDaysText(periodDays({ kind: 'week' }, NOW, 1), 'nl'), '14–20 dec');
  assert.equal(periodDaysText(periodDays({ kind: 'day' }, NOW, 1), 'nl'), '16 dec');
  assert.equal(periodDaysText(periodDays({ kind: 'month' }, NOW, 1), 'nl'), '1–31 dec');
  assert.equal(periodDaysText(periodDays({ kind: 'custom', from: '2026-12-03', to: '2026-12-09' }, NOW, 1), 'nl'), '3–9 dec');
  assert.equal(periodDays({ kind: 'custom', from: '2026-12-03' }, NOW, 1), null);
  for (const kind of ['all', 'overdue', 'none']) assert.equal(periodDaysText(periodDays({ kind }, NOW, 1), 'nl'), '');
});

test('Routines: a count routine counts in times, the week still running too; a category at 0 still shows', () => {
  const sport = normalizeRoutine({ id: 's1', name: 'Sporten', repeat: 'count', count: 2, period: 'week', category: 'Sport' });
  const read = normalizeRoutine({ id: 'r1', name: 'Lezen', times: ['08:00'], category: 'Boek' });
  const logs = [{ routine: 'r1', day: '2026-12-14', time: '08:00', state: 'done', count: 1 }];
  const s = routineStats([sport, read], logs, statsWindow({ kind: 'week' }, NOW, 1), NOW, 1);
  // "0 of 2" as the routine's own row says, not "0 of 0" while the week runs (Wim, 2026-12-16).
  assert.deepEqual(s.parts.find((p) => p.key === 'Sport'), { key: 'Sport', value: 0, done: 0, total: 2 });
  const one = routineStats([sport], [{ routine: 's1', day: '2026-12-14', time: null, state: 'done', count: 3 }], statsWindow({ kind: 'week' }, NOW, 1), NOW, 1);
  // Of the week still running nothing is missed yet; of last week two (audit 2026-12-23, round 2).
  assert.equal(routineStats([sport], logs, statsWindow({ kind: 'week' }, NOW, 1), NOW, 1).missed, 0);
  const ended = (r) => routineStats([r], [], { from: addDays(NOW, -7), to: addDays(NOW, -6), prevFrom: addDays(NOW, -8), prevTo: addDays(NOW, -7) }, NOW, 1).missed;
  assert.equal(ended(sport), 2);
  assert.equal(ended({ ...sport, created: '2026-12-13' }), 0);
  // Three times done of two: the share stops at the target.
  assert.equal(one.done, 2);
  assert.equal(one.total, 2);
});

test('Routines: a pause and an added time in the period miss nothing (Wim, 2026-12-29)', () => {
  const week = statsWindow({ kind: 'week' }, NOW, 1);
  const pills = { ...normalizeRoutine({ id: 'r1', name: 'Pillen', times: ['08:00', '20:00'] }), history: [{ until: '2026-12-15', repeat: 'daily', times: ['08:00'], paused: false }, { until: '2026-12-16', repeat: 'daily', times: ['08:00'], paused: true }] };
  const s = routineStats([pills], [{ routine: 'r1', day: '2026-12-14', time: '08:00', state: 'done', count: 1 }], week, NOW, 1);
  assert.deepEqual([s.done, s.total, s.missed], [1, 1, 0]);
  const sport = { ...normalizeRoutine({ id: 's1', name: 'Sport', repeat: 'count', count: 2, period: 'week' }), history: [{ until: '2026-12-09', repeat: 'count', count: 2, period: 'week', paused: true }] };
  const last = routineStats([sport], [{ routine: 's1', day: '2026-12-10', time: null, state: 'done', count: 1 }], { from: addDays(NOW, -7), to: addDays(NOW, -6), prevFrom: addDays(NOW, -8), prevTo: addDays(NOW, -7) }, NOW, 1);
  assert.deepEqual([last.done, last.total, last.missed], [1, 1, 0]);
});

test('Taken: a completed task counts on the day it was done, a Notion one on its date, else its last edit (audit 2026-12-23, round 9)', () => {
  const done = [
    { key: 'cu', src: 'clickup', done: true, doneAt: String(Date.parse('2026-12-16T08:00:00+01:00')) }, // no dates at all
    { key: 'cuOld', src: 'clickup', done: true, deadline: '2026-12-18', doneAt: String(Date.parse('2026-12-10T08:00:00+01:00')) },
    { key: 'gt', src: 'gtasks', done: true, doneAt: '2026-12-13T23:30:00.000Z' }, // Monday 0:30 here
    { key: 'gtOld', src: 'gtasks', done: true, doneAt: '2026-12-13T22:30:00.000Z' },
    { key: 'n', src: 'notion', done: true, deadline: null, edited: '2026-12-15T10:00:00.000Z' },
    { key: 'nOld', src: 'notion', done: true, deadline: '2026-12-08', edited: '2026-12-15T10:00:00.000Z' },
  ];
  assert.equal(taskOverview([], done, projects, { field: 'deadline', range: 'thisWeek' }, NOW, 1).done, 3);
  assert.equal(taskOverview([], done, projects, { field: 'planning', range: 'thisWeek' }, NOW, 1).done, 4);
});
