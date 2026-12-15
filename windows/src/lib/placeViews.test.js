import test from 'node:test';
import assert from 'node:assert/strict';
import { lateTask, normalizePlanFilter, overview, projectPage, routineToPlan, today, toPlan } from './placeViews.js';
import { normalizeRoutine } from './routines.js';

// The same cases as Android's PlaceViewsTest (docs/redesign/step4-6.md section 1). 2026-12-14 is a Monday.
const at = (s) => new Date(`2026-12-${s}:00`); // "14T10:00"
const NOW = at('14T10:00');
const projects = [
  { id: 'p1', name: 'Werk', sources: [{ kind: 'notion' }], time: { db: 't' }, weekGoal: 10 },
  { id: 'p2', name: 'Gezondheid', sources: [] },
  { id: 'p3', name: 'Thuis', sources: [], notes: { db: 'n' } },
];
const settings = { projects, weekStart: 1 };
const ev = (id, from, to, extra = {}) => ({ calId: 'cal', id, title: id, start: at(from), end: at(to), allDay: false, ...extra });
const task = (key, extra = {}) => ({ key, title: key, done: false, deadline: null, ps: null, pe: null, projectId: 'p1', ...extra });
const pill = normalizeRoutine({ id: 'r1', name: 'Pil', times: ['08:00', '20:00'], project: 'Gezondheid' });
const sport = normalizeRoutine({ id: 'r3', name: 'Sporten', repeat: 'count', count: 3, period: 'week', project: 'Gezondheid' });
const log = (routine, day, time, state, extra = {}) => ({ id: `${routine}-${day}-${time}-${state}`, routine, day: `2026-12-${day}`, time, state, count: 1, minutes: null, ...extra });
const loadedRange = { from: at('01T00:00'), to: at('31T00:00') };

test('1.1 now: the block going on, before an ordinary event, with its tasks and its own timer', () => {
  const block = ev('blk', '14T09:00', '14T12:00', { projectId: 'p1' });
  const plain = ev('plain', '14T09:30', '14T10:30');
  const t1 = task('notion:a', { ps: '2026-12-14T09:00:00+01:00', pe: '2026-12-14T10:00:00+01:00' });
  const meetings = { 'notion:a': { cal: 'cal', ev: 'blk' } };
  const timer = { id: 'e1', running: true, start: at('14T09:05'), projectId: 'p1', taskIds: [] };
  const v = today({ now: NOW, events: [plain, block], tasks: [t1], meetings, entries: [timer], settings, loadedRange });
  assert.equal(v.now.kind, 'block');
  assert.equal(v.now.item.block.event.id, 'blk');
  assert.deepEqual(v.now.tasks.map((t) => t.key), ['notion:a']);
  assert.equal(v.now.timer, timer);
  assert.equal(v.runningCount, 1);
  assert.equal(v.idle, null);
  // The other appointment going on is in Straks, the task in the block is not in Nog te doen.
  assert.deepEqual(v.later.items.map((i) => i.id), ['ev:cal:plain']);
  assert.deepEqual(v.todo, []);
});

test('1.1 todo: an ended block\'s open tasks move to Nog te doen', () => {
  const block = ev('blk', '14T09:00', '14T12:00', { projectId: 'p1' });
  const t1 = task('notion:a', { ps: '2026-12-14T09:00:00+01:00', pe: '2026-12-14T10:00:00+01:00' });
  const meetings = { 'notion:a': { cal: 'cal', ev: 'blk' } };
  const v = today({ now: at('14T13:00'), events: [block], tasks: [t1], meetings, entries: [], settings, loadedRange });
  assert.deepEqual(v.todo.filter((x) => x.kind === 'task').map((x) => x.task.key), ['notion:a']);
});

test('1.1 now: two ordinary events: the one that started last; a timer of another project is not inside it', () => {
  const a = ev('a', '14T09:00', '14T11:00');
  const b = ev('b', '14T09:45', '14T10:15', { hasGuests: true });
  const timer = { id: 'e1', running: true, start: at('14T09:00'), projectId: 'p2' };
  const other = { id: 'e2', running: true, start: at('14T09:30'), projectId: 'p1' };
  const v = today({ now: NOW, events: [a, b], entries: [timer, other], settings, loadedRange });
  assert.equal(v.now.kind, 'meeting');
  assert.equal(v.now.item.block.event.id, 'b');
  assert.equal(v.now.timer, null);
  assert.equal(v.timer, other, 'the newest running timer');
  assert.equal(v.runningCount, 2);
});

test('1.1 now: a timer belongs to a block through one of its tasks', () => {
  const block = ev('blk', '14T09:00', '14T12:00', { projectId: 'p2' });
  const t1 = task('notion:abc', { ps: '2026-12-14T09:00:00+01:00', pe: '2026-12-14T10:00:00+01:00' });
  const timer = { id: 'e1', running: true, start: at('14T09:05'), projectId: 'p1', taskIds: ['a-b-c'] };
  const v = today({ now: NOW, events: [block], tasks: [t1], meetings: { 'notion:abc': { cal: 'cal', ev: 'blk' } }, entries: [timer], settings, loadedRange });
  assert.equal(v.now.timer, timer);
});

test('1.1 now: no block, a running timer alone; nothing at all: null with Hierna and two Recent chips', () => {
  const timer = { id: 'e1', running: true, start: at('14T09:00'), projectId: 'p1' };
  assert.deepEqual(today({ now: NOW, entries: [timer], settings, loadedRange }).now, { kind: 'timer', timer });
  const done = [
    { id: 'd1', running: false, start: at('13T08:00'), end: at('13T09:00'), projectId: 'p1', description: 'Mail' },
    { id: 'd2', running: false, start: at('13T10:00'), end: at('13T11:00'), projectId: 'p1', description: 'mail ' },
    { id: 'd3', running: false, start: at('12T10:00'), end: at('12T11:00'), projectId: 'p2', description: '' },
    { id: 'd4', running: false, start: at('11T10:00'), end: at('11T11:00'), projectId: 'p1', description: 'Oud' },
  ];
  const v = today({ now: NOW, events: [ev('next', '14T13:00', '14T14:00')], entries: done, settings, loadedRange });
  assert.equal(v.now, null);
  assert.equal(v.idle.next.id, 'ev:cal:next');
  assert.deepEqual(v.idle.recent.map((e) => e.id), ['d2', 'd3'], 'the same timer twice is one chip');
});

test('1.1 later: routine moments, meetings, blocks, appointments and timed tasks from now in time order; all-day events apart', () => {
  const tTimed = task('t1', { ps: '2026-12-14T15:00:00+01:00', pe: '2026-12-14T16:00:00+01:00' });
  const tPast = task('t2', { ps: '2026-12-14T08:00:00+01:00', pe: '2026-12-14T09:00:00+01:00' });
  const events = [
    ev('meet', '14T11:00', '14T12:00', { hasGuests: true }),
    ev('blk', '14T13:00', '14T14:00', { projectId: 'p1' }),
    ev('over', '14T08:00', '14T09:00'),
    { calId: 'cal', id: 'day', title: 'Verlof', start: at('14T00:00'), end: at('15T00:00'), allDay: true },
    ev('declined', '14T16:00', '14T17:00', { selfDeclined: true }),
    ev('hidden', '14T16:00', '14T17:00', { calId: 'off' }),
  ];
  const v = today({ now: NOW, events, tasks: [tTimed, tPast], routines: [pill], settings, loadedRange, hiddenCalendars: ['off'] });
  assert.deepEqual(v.later.items.map((i) => `${i.kind}:${i.id}`), ['meeting:ev:cal:meet', 'block:ev:cal:blk', 'task:task:t1', 'routine:rt:r1:2026-12-14:1']);
  assert.deepEqual(v.later.allDay.map((e) => e.id), ['day']);
  // The 08:00 pill is missed (not late, not later); the task planned at 08:00 and not done is still to do.
  assert.deepEqual(v.todo.map((x) => x.task && x.task.key), ['t2']);
  assert.deepEqual(v.late, []);
});

test('1.1 later: a planned routine page and an Altijd moment show once, done and skipped ones not', () => {
  const always = normalizeRoutine({ id: 'r5', name: 'Rekken', times: ['17:00'], always: true });
  const logs = [log('r1', 14, '20:00', 'planned', { minutes: 15 }), log('r1', 14, '08:00', 'done')];
  const v = today({ now: NOW, routines: [pill, always], logs, settings, loadedRange });
  assert.deepEqual(v.later.items.map((i) => `${i.block.moment.routine.id} ${i.block.moment.time} ${i.block.moment.state}`), ['r5 17:00 open', 'r1 20:00 planned']);
});

test('1.1 todo: tasks due today or planned today without a time, count routines still behind with their count', () => {
  const due = task('due', { deadline: '2026-12-14' });
  const wholeDay = task('whole', { ps: '2026-12-14', pe: null, projectId: 'p2' });
  const tomorrow = task('tom', { deadline: '2026-12-15' });
  const finished = task('fin', { deadline: '2026-12-14', done: true });
  const water = normalizeRoutine({ id: 'r2', name: 'Water', repeat: 'count', count: 2, period: 'day' });
  const logs = [log('r3', 14, null, 'done'), log('r2', 14, null, 'done', { count: 2 })];
  const v = today({ now: NOW, tasks: [wholeDay, due, tomorrow, finished], routines: [sport, water, { ...pill, paused: true }], logs, settings, loadedRange });
  assert.deepEqual(v.todo.map((x) => (x.kind === 'task' ? x.task.key : `${x.routine.id} ${x.progress.done}/${x.progress.target}`)), ['due', 'whole', 'r3 1/3']);
  assert.deepEqual(v.later.items, [], 'a paused routine shows nowhere');
});

test('1.1 late: deadline passed, or planned on a past day without a deadline; each with its red day, oldest first', () => {
  const overdue = task('over', { deadline: '2026-12-10' });
  const carried = task('carry', { ps: '2026-12-12', pe: null });
  const timedDeadline = task('soon', { deadline: '2026-12-14T09:00:00+01:00' });
  const plannedPastWithDeadline = task('stay', { ps: '2026-12-11', deadline: '2026-12-20' });
  const v = today({ now: NOW, tasks: [carried, overdue, timedDeadline, plannedPastWithDeadline], settings, loadedRange });
  assert.deepEqual(v.late.map((x) => `${x.task.key} ${x.day}`), ['over 2026-12-10', 'carry 2026-12-12', 'soon 2026-12-14']);
  assert.equal(lateTask(plannedPastWithDeadline, NOW), false);
  assert.deepEqual(v.todo, []);
});

test('1.2 Te plannen: one group per project in project order, then Zonder project; empty ones left out', () => {
  const tasks = [
    task('b', { deadline: '2026-12-20' }),
    task('a', { deadline: '2026-12-16' }),
    task('planned', { ps: '2026-12-15T09:00:00+01:00', pe: '2026-12-15T10:00:00+01:00' }),
    task('loose', { projectId: 'gone' }),
    task('done', { done: true }),
  ];
  const range = { from: at('14T00:00'), to: at('21T00:00') };
  const groups = toPlan({ tasks, routines: [pill, sport], logs: [], settings, range, now: NOW, minutes: { p1: 120 } });
  assert.deepEqual(groups.map((g) => (g.project ? g.project.id : null)), ['p1', 'p2', null]);
  assert.deepEqual(groups[0].tasks.map((t) => t.key), ['a', 'b'], 'deadline first, planned ones left out');
  assert.equal(groups[0].goal.goal, 600);
  assert.equal(groups[0].goal.tracked, 120);
  assert.deepEqual(groups[1].routines.map((x) => x.routine.id), ['r1', 'r3']);
  assert.deepEqual(groups[2].tasks.map((t) => t.key), ['loose']);
  // Also planned ones; the filter leaves a project out.
  const all = toPlan({ tasks, settings, range, now: NOW, showPlanned: true, filter: { hiddenProjects: [''] } });
  assert.deepEqual(all.map((g) => g.project && g.project.id), ['p1']);
  assert.deepEqual(all[0].tasks.map((t) => t.key), ['a', 'b', 'planned'], 'deadline first, then planning');
});

test('1.2 routines to plan: count routines short of Ingepland and Gedaan pages; fixed ones with due days without a page', () => {
  const range = [at('14T00:00'), at('21T00:00')];
  const logs = [log('r3', 15, '09:00', 'planned'), log('r3', 14, null, 'done')];
  assert.deepEqual(routineToPlan(sport, logs, ...range, NOW), { left: 1, from: '2026-12-14' });
  assert.equal(routineToPlan(sport, [...logs, log('r3', 18, '07:00', 'planned')], ...range, NOW), null);
  // Fixed: every due day from today on without any page (a skipped day counts as dealt with).
  const fixed = [14, 15, 16, 17, 18, 19].map((d) => log('r1', d, '08:00', d === 16 ? 'skipped' : 'planned'));
  assert.deepEqual(routineToPlan(pill, fixed, ...range, NOW), { days: ['2026-12-20'] });
  // Altijd inplannen and paused ones: never.
  assert.equal(routineToPlan({ ...pill, always: true }, [], ...range, NOW), null);
  assert.equal(routineToPlan({ ...sport, paused: true }, [], ...range, NOW), null);
  // Days before today don't count.
  assert.deepEqual(routineToPlan(pill, [], at('10T00:00'), at('15T00:00'), NOW), { days: ['2026-12-14'] });
  assert.deepEqual(normalizePlanFilter({ hiddenProjects: ['p1', 'p1', 3] }), { hiddenProjects: ['p1'] });
});

test('1.3 Overzicht: totals in the app\'s order, one card per project with only its parts, the three rows', () => {
  const tasks = [task('late', { deadline: '2026-12-10' }), task('open'), task('home', { projectId: 'p3' }), task('done', { done: true })];
  const entries = [
    { id: 'e1', projectId: 'p1', start: at('14T08:00'), end: at('14T09:00') },
    { id: 'e0', projectId: 'p1', start: at('07T08:00'), end: at('07T08:30') },
  ];
  const logs = [log('r1', 14, '08:00', 'done')];
  const paused = normalizeRoutine({ id: 'r9', name: 'Oud', paused: true, project: 'Gezondheid' });
  const o = overview({ tasks, routines: [pill, paused], logs, entries, settings, now: NOW });
  assert.equal(o.period.kind, 'week');
  assert.deepEqual(o.totals.tasks, { open: 3, late: 1 });
  assert.deepEqual(o.totals.time, { minutes: 60, prev: 30, diff: 30 });
  assert.equal(o.totals.routines.done, 1);
  assert.deepEqual(o.cards.map((c) => c.project.id), ['p1', 'p2', 'p3']);
  assert.deepEqual(o.cards[0].tasks, { open: 2, late: 1 });
  assert.equal(o.cards[0].routines, null);
  assert.equal(o.cards[0].time.tracked, 60);
  assert.equal(o.cards[0].time.goal.goal, 600);
  assert.equal(o.cards[1].tasks, null);
  assert.deepEqual([o.cards[1].routines.done, o.cards[1].routines.low], [1, 0]);
  assert.equal(o.cards[1].time, null);
  assert.deepEqual(o.cards[2].tasks, { open: 1, late: 0 });
  assert.deepEqual(o.rows, { tasks: { open: 3, late: 1 }, routines: { count: 1, paused: 1 }, time: { minutes: 60 } });
});

test('1.3 Overzicht: Maand and Aangepast; a month has no goal; without time tracking no time', () => {
  const entries = [{ id: 'e1', projectId: 'p1', start: at('02T08:00'), end: at('02T10:00') }];
  const m = overview({ period: { kind: 'month' }, entries, settings, now: NOW });
  assert.equal(m.period.kind, 'month');
  assert.equal(m.cards[0].time.tracked, 120);
  assert.equal(m.cards[0].time.goal, null);
  assert.equal(overview({ period: { kind: 'custom', from: '2026-12-01', to: '2026-12-05' }, settings, now: NOW }).period.kind, 'custom');
  assert.equal(overview({ period: { kind: 'all' }, settings, now: NOW }).period.kind, 'week', 'only Week, Maand and Aangepast');
  const none = overview({ settings: { projects: [{ id: 'x', name: 'X', sources: [] }] }, now: NOW });
  assert.equal(none.totals.time, null);
  assert.equal(none.rows.time, null);
  assert.deepEqual(none.cards, [], 'a project with nothing has no card');
});

test('1.4 project page: Taken, Routines, Tijd, Verslagen as it has them; the first opens first', () => {
  assert.deepEqual(projectPage(projects[0], [pill], projects), { tabs: ['tasks', 'time'], first: 'tasks' });
  assert.deepEqual(projectPage(projects[1], [pill], projects), { tabs: ['routines'], first: 'routines' });
  assert.deepEqual(projectPage(projects[2], [pill], projects), { tabs: ['notes'], first: 'notes' });
  assert.deepEqual(projectPage({ id: 'x', name: 'Leeg', sources: [], toggl: { ws: 1 } }, []), { tabs: ['time'], first: 'time' });
  assert.deepEqual(projectPage({ id: 'y', name: 'Niets', sources: [] }, []), { tabs: [], first: null });
});
