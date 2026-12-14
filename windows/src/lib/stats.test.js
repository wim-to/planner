import test from 'node:test';
import assert from 'node:assert/strict';
import { STATS_MAX, doneAt, doneSince, foldParts, normalizeRoutinesPeriod, onTime, routineStats, statsWindow, taskPeriod, taskStats, timeStats } from './stats.js';
import { normalizeRoutine } from './routines.js';
import { ymd } from './dates.js';

process.env.TZ = 'Europe/Brussels';

// Wednesday 16 December 2026, 10:00.
const NOW = new Date(2026, 11, 16, 10, 0);
const at = (d, h = 9, m = 0) => new Date(2026, 11, d, h, m);
const projects = [
  { id: 'a', name: 'A', color: '#039BE5' },
  { id: 'b', name: 'B', color: '#F4511E' },
];

test("Taken's date filter picks the strip's period; anything else is this week", () => {
  assert.deepEqual(taskPeriod({ range: 'today' }), { kind: 'day' });
  assert.deepEqual(taskPeriod({ range: 'thisMonth' }), { kind: 'month' });
  assert.deepEqual(taskPeriod({ range: 'custom', from: '2026-12-01', to: '2026-12-10' }), { kind: 'custom', from: '2026-12-01', to: '2026-12-10' });
  assert.deepEqual(taskPeriod({ range: 'overdue' }), { kind: 'week' });
  assert.deepEqual(taskPeriod(null), { kind: 'week' });
});

test('a stored Routines period is week, month or two days in order', () => {
  assert.deepEqual(normalizeRoutinesPeriod(null), { kind: 'week' });
  assert.deepEqual(normalizeRoutinesPeriod({ kind: 'all' }), { kind: 'week' });
  assert.deepEqual(normalizeRoutinesPeriod({ kind: 'month' }), { kind: 'month' });
  assert.deepEqual(normalizeRoutinesPeriod({ kind: 'custom', from: '2026-12-09', to: '2026-12-01' }), { kind: 'custom', from: '2026-12-01', to: '2026-12-09' });
});

test('this week is compared with last week up to the same moment', () => {
  const w = statsWindow({ kind: 'week' }, NOW, 1);
  assert.equal(ymd(w.from), '2026-12-14');
  assert.equal(ymd(w.to), '2026-12-21');
  assert.equal(ymd(w.prevFrom), '2026-12-07');
  assert.deepEqual(w.prevTo, new Date(2026, 11, 9, 10, 0));
  assert.equal(ymd(doneSince(w)), '2026-12-07');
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

test("a done task counts at ClickUp's or Google's done time, else at its deadline, else its last change", () => {
  assert.equal(ymd(doneAt({ doneAt: String(at(15).getTime()), deadline: '2026-12-20' })), '2026-12-15');
  assert.equal(ymd(doneAt({ deadline: '2026-12-14' })), '2026-12-14');
  assert.equal(ymd(doneAt({ edited: '2026-12-13T08:00:00.000Z' })), '2026-12-13');
  assert.equal(doneAt({}), null);
});

test('on time only when there is a deadline and a done time (for Notion: its last edit)', () => {
  assert.equal(onTime({ deadline: '2026-12-15', doneAt: String(at(15, 22).getTime()) }), true);
  assert.equal(onTime({ deadline: '2026-12-14', doneAt: String(at(15).getTime()) }), false);
  assert.equal(onTime({ deadline: '2026-12-14' }), null);
  assert.equal(onTime({ doneAt: String(at(15).getTime()) }), null);
  assert.equal(onTime({ deadline: '2026-12-14', edited: '2026-12-14T15:00:00.000Z' }), true);
  assert.equal(onTime({ deadline: '2026-12-14', edited: '2026-12-16T09:00:00.000Z' }), false);
});

test('Taken: done this week per project, on time and late, against last week up to now', () => {
  const w = statsWindow({ kind: 'week' }, NOW, 1);
  const done = [
    { key: 'c1', src: 'clickup', done: true, projectId: 'a', doneAt: String(at(14).getTime()), deadline: '2026-12-15' },
    { key: 'c2', src: 'clickup', done: true, projectId: 'a', doneAt: String(at(15).getTime()), deadline: '2026-12-14' },
    { key: 'n1', src: 'notion', done: true, projectId: 'b', deadline: '2026-12-16', edited: '2026-12-16T08:00:00.000Z' },
    { key: 'n2', src: 'notion', done: true, projectId: 'b', deadline: '2026-12-18' }, // later this week: not yet
    { key: 'n3', src: 'notion', done: true, projectId: 'b', deadline: '2026-12-08' }, // last week, before Wednesday 10:00
    { key: 'n4', src: 'notion', done: true, projectId: 'b', deadline: '2026-12-10' }, // last Thursday: after
    { key: 'g1', src: 'gtasks', done: true, projectId: 'a', doneAt: String(at(9, 9).getTime()) },
    { key: 'o1', src: 'notion', done: false, projectId: 'a', deadline: '2026-12-15' },
    { key: 'c1', src: 'clickup', done: true, projectId: 'a', doneAt: String(at(14).getTime()) }, // twice: once
  ];
  const s = taskStats(done, projects, w, NOW);
  assert.equal(s.value, 3);
  assert.equal(s.prev, 2);
  assert.equal(s.onTime, 2);
  assert.equal(s.late, 1);
  assert.deepEqual(s.parts, [{ key: 'a', value: 2 }, { key: 'b', value: 1 }]);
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
  assert.deepEqual(s.parts, [{ key: 'Medicatie', value: 80, total: 5 }, { key: '', value: 100, total: 1 }]);
});

test('more than four routine categories: three rings and Overig with the rest together', () => {
  const r = (id, category) => normalizeRoutine({ id, name: id, times: ['08:00'], category });
  const routines = [r('a', 'A'), r('a2', 'A'), r('b', 'B'), r('c', 'C'), r('d', 'D'), r('e', 'E')];
  const logs = [{ routine: 'd', day: '2026-12-14', time: '08:00', state: 'done', count: 1 }];
  const s = routineStats(routines, logs, statsWindow({ kind: 'week' }, NOW, 1), NOW, 1);
  assert.deepEqual(s.parts.map((p) => p.key), ['A', 'B', 'C', 'other']);
  // D and E: 3 days each, one done of six.
  assert.deepEqual(s.parts[3], { key: 'other', value: 17, total: 6, keys: ['D', 'E'] });
});
