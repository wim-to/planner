import test from 'node:test';
import assert from 'node:assert/strict';
import { routineBucket, withRoutinesByProject, withRoutinesByWhen } from './todoList.js';

// Android: TodoListTest.kt.
const r = (id, category = '', more = {}) => ({ id, name: id, category, repeat: 'days', days: [], times: [], ...more });
const p1 = { id: 'p1', name: 'Werk', routineCats: ['Werk'] };
const p2 = { id: 'p2', name: 'Huis', routineCats: ['Huis'] };

test('a routine goes in the bucket of its period', () => {
  assert.equal(routineBucket('day'), 'today');
  const out = withRoutinesByWhen(
    [{ id: 'overdue', kind: 'overdue', tasks: [{ key: 'a' }] }, { id: 'today', kind: 'today', tasks: [{ key: 'b' }] }],
    [{ kind: 'today', routines: [r('x')] }, { kind: 'week', routines: [r('y')] }, { kind: 'other', routines: [r('x'), r('z')] }],
  );
  assert.deepEqual(out.map((b) => b.kind), ['overdue', 'today', 'restOfWeek', 'later']);
  assert.deepEqual(out[1].routines.map((x) => x.id), ['x']);
  assert.deepEqual(out[3].routines.map((x) => x.id), ['z']);
  assert.deepEqual(out[2].tasks, []);
});

test('a routine not due today goes under its next date, as a task with that deadline', () => {
  const now = new Date('2026-12-23T09:00'); // a Wednesday
  const other = [
    r('noDays'),
    r('monthly', '', { repeat: 'every', every: 30, from: '2026-12-22' }),
    r('sat', '', { days: [6] }),
    r('monThu', '', { days: [1, 4] }),
    r('mon', '', { days: [1] }),
  ];
  const show = (weekStart) => withRoutinesByWhen([], [{ kind: 'week', routines: [r('sport')] }, { kind: 'other', routines: other }], now, weekStart).map((b) => `${b.kind}: ${b.routines.map((x) => x.id).join(', ')}`);
  assert.deepEqual(show(1), ['tomorrow: monThu', 'restOfWeek: sport, sat', 'nextWeek: mon', 'nextMonth: monthly', 'later: noDays']);
  // The week starts on Saturday: that day is next week.
  assert.deepEqual(show(6), ['tomorrow: monThu', 'restOfWeek: sport', 'nextWeek: sat, mon', 'nextMonth: monthly', 'later: noDays']);
});

test('per project a routine goes under the project of its category', () => {
  const out = withRoutinesByProject(
    [{ id: 'p1', kind: 'project', project: p1, tasks: [{ key: 'a' }] }, { id: 'none', kind: 'project', project: null, tasks: [{ key: 'c' }] }],
    [r('x', 'Huis'), r('y', 'Werk'), r('z', 'Sport')],
    [p1, p2],
  );
  assert.deepEqual(out.map((b) => b.id), ['p1', 'p2', 'none']);
  assert.deepEqual(out[0].routines.map((x) => x.id), ['y']);
  assert.deepEqual(out[1].routines.map((x) => x.id), ['x']);
  assert.deepEqual(out[2].routines.map((x) => x.id), ['z']);
});
