import test from 'node:test';
import assert from 'node:assert/strict';
import { PERIOD_KINDS, decodeListPeriod, normalizeListPeriod, QUICK_PERIODS, decodePeriod, encodePeriod, normalizePeriod, periodChanged, periodQuery, periodRange, timeColumns, timeBucket, timeDateColumns, normalizeTimeGroup, columnKey, togglFrom, loadRange, TIME_BACK_STEP } from './timePeriod.js';
import { ymd } from './dates.js';

process.env.TZ = 'Europe/Brussels';

const at = (s) => new Date(`2026-12-${s}:00`);
const projects = [
  { id: 'a', name: 'A', time: { db: 'x' } },
  { id: 'b', name: 'B', toggl: { workspaceId: 1 } },
  { id: 'c', name: 'C', time: null, toggl: null },
];

test('a stored period falls back to this week; a custom period keeps its days in order', () => {
  assert.deepEqual(normalizePeriod(null), { kind: 'week' });
  assert.deepEqual(normalizePeriod({ kind: 'month' }), { kind: 'month' });
  assert.deepEqual(normalizePeriod({ kind: 'custom' }), { kind: 'week' });
  assert.deepEqual(normalizePeriod({ kind: 'custom', from: '2026-12-10', to: '2026-12-01' }), { kind: 'custom', from: '2026-12-01', to: '2026-12-10' });
});

test('week, month and custom ranges', () => {
  const now = new Date(2026, 11, 3, 15, 0); // Thursday
  const w = periodRange({ kind: 'week' }, now, 1);
  assert.equal(ymd(w.from), '2026-11-30');
  assert.equal(ymd(w.to), '2026-12-07');
  assert.equal(ymd(periodRange({ kind: 'week' }, now, 0).from), '2026-11-29');
  const m = periodRange({ kind: 'month' }, now);
  assert.equal(ymd(m.from), '2026-12-01');
  assert.equal(ymd(m.to), '2027-01-01');
  const c = periodRange({ kind: 'custom', from: '2026-11-02', to: '2026-11-04' }, now);
  assert.equal(ymd(c.from), '2026-11-02');
  assert.equal(ymd(c.to), '2026-11-05');
});

test('the Notion query asks a day more on each side of the period, newest first', () => {
  const q = periodQuery({ date: 'Datum' }, new Date(2026, 11, 1), new Date(2026, 11, 8));
  assert.deepEqual(q.filter.and[0], { property: 'Datum', date: { on_or_after: '2026-11-30' } });
  assert.deepEqual(q.filter.and[1], { property: 'Datum', date: { before: '2026-12-09' } });
  assert.equal(q.sorts[0].direction, 'descending');
});

test('entries of the padded days stay out of the columns and totals', () => {
  const from = new Date(2026, 11, 1);
  const to = new Date(2026, 11, 8);
  const e = (id, start, end) => ({ id, projectId: 'p', start, end });
  const entries = [e('before', new Date(2026, 10, 30, 22), new Date(2026, 10, 30, 23)), e('in', new Date(2026, 11, 1, 9), new Date(2026, 11, 1, 10)), e('after', new Date(2026, 11, 8, 0, 30), new Date(2026, 11, 8, 1))];
  const r = timeColumns({ entries, projects: [{ id: 'p', time: { db: 'd' } }], from, to, now: new Date(2026, 11, 9) });
  assert.deepEqual(r.columns[0].entries.map((x) => x.id), ['in']);
  assert.equal(r.total, 60);
});

test('columns per time project, newest first, totals and the grand total', () => {
  const from = at('01T00:00');
  const to = at('08T00:00');
  const entries = [
    { id: '1', projectId: 'a', start: at('01T09:00'), end: at('01T10:00') },
    { id: '2', projectId: 'a', start: at('02T09:00'), end: at('02T09:30') },
    { id: '3', projectId: 'b', start: at('02T13:00'), end: at('02T13:15') },
    { id: '4', projectId: 'a', start: at('09T09:00'), end: at('09T10:00') }, // after the period
    { id: '2', projectId: 'a', start: at('02T09:00'), end: at('02T09:30') }, // twice
  ];
  const { columns, total } = timeColumns({ entries, projects, from, to, now: at('03T12:00') });
  assert.deepEqual(columns.map((c) => c.projectId), ['a', 'b']);
  assert.deepEqual(columns[0].entries.map((e) => e.id), ['2', '1']);
  assert.deepEqual(columns.map((c) => c.minutes), [90, 15]);
  assert.equal(total, 105);
});

test('hidden projects leave out; a running timer shows first and counts from the period start up to now', () => {
  const from = at('01T00:00');
  const to = at('08T00:00');
  const entries = [
    { id: 'r', projectId: 'a', start: new Date(2026, 10, 30, 23, 0), end: null, running: true },
    { id: '1', projectId: 'a', start: at('02T09:00'), end: at('02T10:00') },
    { id: '3', projectId: 'b', start: at('02T13:00'), end: at('02T13:15') },
  ];
  const { columns, total } = timeColumns({ entries, projects, hidden: ['b'], from, to, now: at('01T01:00') });
  assert.deepEqual(columns.map((c) => c.projectId), ['a']);
  assert.deepEqual(columns[0].entries.map((e) => e.id), ['r', '1']);
  assert.equal(columns[0].minutes, 60 + 60);
  assert.equal(total, 120);
});

test('entries of a removed project share a last column', () => {
  const from = at('01T00:00');
  const to = at('08T00:00');
  const { columns } = timeColumns({ entries: [{ id: '9', projectId: 'gone', start: at('02T09:00'), end: at('02T09:10') }], projects, from, to });
  assert.deepEqual(columns.map((c) => c.projectId), ['a', 'b', null]);
  assert.equal(columns[2].minutes, 10);
});

test('Alle covers every entry; only periods the bar has no button for count as a filter', () => {
  assert.deepEqual(PERIOD_KINDS, ['day', 'lastWeek', 'week', 'nextWeek', 'lastMonth', 'month', 'custom', 'all']);
  assert.deepEqual(normalizePeriod({ kind: 'all' }), { kind: 'all' });
  const r = periodRange({ kind: 'all' }, new Date(2026, 11, 5));
  assert.ok(r.from <= new Date(2001, 0, 1) && r.to >= new Date(2099, 0, 1));
  assert.equal(periodChanged({ kind: 'week' }), false);
  assert.equal(periodChanged({ kind: 'all' }), false);
  assert.equal(periodChanged({ kind: 'month' }), false);
  assert.equal(periodChanged({ kind: 'custom', from: '2026-12-01', to: '2026-12-03' }), true);
  assert.deepEqual(QUICK_PERIODS, ['week', 'month', 'all']);
  assert.equal(periodChanged(null), false);
  assert.equal(periodChanged({ kind: 'day' }), true);
  assert.equal(periodChanged({ kind: 'nextWeek' }), true);
});

test('the shared periods: Vandaag, Vorige week and Volgende week', () => {
  const now = new Date(2026, 11, 16, 10); // Wednesday
  const r = (kind) => { const x = periodRange({ kind }, now, 1); return [ymd(x.from), ymd(x.to)]; };
  assert.deepEqual(r('day'), ['2026-12-16', '2026-12-17']);
  assert.deepEqual(r('lastWeek'), ['2026-12-07', '2026-12-14']);
  assert.deepEqual(r('week'), ['2026-12-14', '2026-12-21']);
  assert.deepEqual(r('nextWeek'), ['2026-12-21', '2026-12-28']);
  assert.deepEqual(normalizePeriod({ kind: 'lastWeek' }), { kind: 'lastWeek' });
  assert.deepEqual(normalizePeriod({ kind: 'bogus' }), { kind: 'week' });
});

test('Toggl Track is asked for at most three months back', () => {
  const now = new Date(2026, 11, 5, 15);
  assert.equal(ymd(togglFrom(new Date(2000, 0, 1), now)), '2026-09-07');
  assert.equal(ymd(togglFrom(new Date(2026, 11, 1), now)), '2026-12-01');
});

test('days fall in their stretch seen from today (as Android)', () => {
  // Wednesday 16 December 2026, the week starting on Monday the 14th.
  const today = new Date(2026, 11, 16, 12);
  const b = (m, d) => timeBucket(new Date(2026, m, d, 9), today, 1);
  assert.equal(b(11, 16), 'today');
  assert.equal(b(11, 17), 'today');
  assert.equal(b(11, 15), 'yesterday');
  assert.equal(b(11, 14), 'earlierThisWeek');
  assert.equal(b(11, 7), 'lastWeek');
  assert.equal(b(11, 13), 'lastWeek');
  assert.equal(b(11, 1), 'earlierThisMonth');
  assert.equal(b(10, 1), 'lastMonth');
  assert.equal(b(9, 31), 'earlier');
  // On a Monday yesterday is last week's Sunday: yesterday wins.
  assert.equal(timeBucket(new Date(2026, 11, 13, 9), new Date(2026, 11, 14, 9), 1), 'yesterday');
});

test('by date: the same entries and total as per project, running first, then newest', () => {
  const at = (d, h, m = 0) => new Date(2026, 11, d, h, m);
  const projects = [{ id: 'a', time: { db: 'd' } }, { id: 'b', toggl: { workspaceId: 1 } }];
  const entries = [
    { id: '1', projectId: 'a', start: at(16, 9), end: at(16, 10) },
    { id: '2', projectId: 'b', start: at(15, 9), end: at(15, 9, 30) },
    { id: '3', projectId: 'zz', start: at(16, 11), running: true },
    { id: '4', projectId: 'a', start: at(2, 9), end: at(2, 11) },
  ];
  const args = { entries, projects, from: new Date(2026, 11, 1), to: new Date(2027, 0, 1), now: at(16, 12) };
  const byProject = timeColumns(args);
  const byDate = timeDateColumns({ ...args, weekStart: 1 });
  assert.equal(byDate.total, byProject.total);
  assert.deepEqual(byDate.columns.map((c) => c.bucket), ['today', 'yesterday', 'earlierThisMonth']);
  assert.deepEqual(byDate.columns[0].entries.map((e) => e.id), ['3', '1']);
  assert.equal(byDate.columns[0].minutes, 120);
  assert.deepEqual(byDate.columns.map(columnKey), ['d:today', 'd:yesterday', 'd:earlierThisMonth']);
  assert.equal(columnKey(byProject.columns[0]), 'p:a');
  // Tijd's filter leaves a project out here too.
  assert.deepEqual(timeDateColumns({ ...args, hidden: ['a'] }).columns.flatMap((c) => c.entries.map((e) => e.id)), ['3', '2']);
});

test('the grouping falls back to per project', () => {
  assert.equal(normalizeTimeGroup(undefined), 'project');
  assert.equal(normalizeTimeGroup('x'), 'project');
  assert.equal(normalizeTimeGroup('date'), 'date');
});

test('a period is written as the phone writes it (TimePeriodTest)', () => {
  assert.deepEqual(decodePeriod(null), { kind: 'week' });
  assert.deepEqual(decodePeriod('month'), { kind: 'month' });
  assert.deepEqual(decodePeriod('lastMonth'), { kind: 'lastMonth' });
  assert.deepEqual(decodePeriod('custom'), { kind: 'week' });
  assert.deepEqual(decodePeriod('custom:2026-12-xx:2026-12-01'), { kind: 'week' });
  const c = decodePeriod('custom:2026-12-10:2026-12-01');
  assert.equal(encodePeriod(c), 'custom:2026-12-01:2026-12-10');
  assert.deepEqual(decodePeriod(encodePeriod(c)), c);
  assert.equal(encodePeriod({ kind: 'all' }), 'all');
  assert.equal(encodePeriod({ kind: 'nextWeek' }), 'nextWeek');
});

test('last month is the whole month before this one', () => {
  const r = periodRange({ kind: 'lastMonth' }, new Date(2026, 11, 16));
  assert.equal(r.from.getTime(), new Date(2026, 10, 1).getTime());
  assert.equal(r.to.getTime(), new Date(2026, 11, 1).getTime());
});

test("Tijd's list shows everything unless its filter picks a period (Wim, 2026-12-16)", () => {
  assert.deepEqual(normalizeListPeriod(null), { kind: 'all' });
  assert.deepEqual(normalizeListPeriod({ kind: 'month' }), { kind: 'month' });
  assert.deepEqual(decodeListPeriod(''), { kind: 'all' });
  assert.deepEqual(decodeListPeriod('lastWeek'), { kind: 'lastWeek' });
});

test('Tijd loads only recent months for Alle, older ones step by step', () => {
  const now = new Date(2026, 11, 16, 10);
  const r = loadRange({ kind: 'all' }, now, 1);
  assert.equal(TIME_BACK_STEP, 3);
  assert.deepEqual(r.from, new Date(2026, 8, 1));
  assert.ok(r.to > new Date(2099, 0, 1));
  assert.deepEqual(loadRange({ kind: 'all' }, now, 1, 6).from, new Date(2026, 5, 1));
  // Any other period loads exactly itself.
  assert.deepEqual(loadRange({ kind: 'week' }, now, 1), periodRange({ kind: 'week' }, now, 1));
  assert.deepEqual(loadRange({ kind: 'custom', from: '2020-01-01', to: '2020-02-01' }, now, 1), periodRange({ kind: 'custom', from: '2020-01-01', to: '2020-02-01' }, now, 1));
});
