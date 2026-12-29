import test from 'node:test';
import assert from 'node:assert/strict';
import {
  calendarChanged, clearFilter, drawerChanged, drawerTests, onlyProject, filterDefault, filterHidden, itemShown,
  routineCategoryKey, routineShown, saveCalendarDefault, saveDrawerDefault, taskSourceKey, toggle, calendarShown,
} from './drawerFilter.js';

const settings = {
  cal: { a: { on: true }, b: { on: false, color: '#123' } },
  listDefaults: { drawer: { hidden: 'p:x\nrc:Sport' }, tasks: { group: 'project' } },
};
const ids = ['a', 'b', 'c'];

test('the defaults: calendars switched off and the side panel saved keys', () => {
  assert.deepEqual(filterDefault(settings, ids), ['b', 'p:x', 'rc:Sport']);
  assert.deepEqual(filterDefault({ cal: {} }, ids), []);
  // A device choice wins, also an empty one; none follows the defaults.
  assert.deepEqual(filterHidden(null, settings, ids), ['b', 'p:x', 'rc:Sport']);
  assert.deepEqual(filterHidden([], settings, ids), []);
});

test('each filter is changed only by its own keys', () => {
  const hidden = ['b', 'p:x', 'rc:Sport', 's:notion:db1'];
  assert.equal(calendarChanged(settings, ids, hidden), false);
  assert.equal(drawerChanged(settings, ids, hidden), true);
  assert.equal(calendarChanged(settings, ids, ['p:x', 'rc:Sport']), true);
  assert.equal(drawerChanged(settings, ids, ['p:x', 'rc:Sport']), false);
});

test('Clear puts one part back and keeps the other', () => {
  const hidden = ['a', 's:notion:db1'];
  assert.deepEqual(clearFilter(settings, ids, hidden, true), ['a', 'p:x', 'rc:Sport']);
  assert.deepEqual(clearFilter(settings, ids, hidden, false), ['b', 's:notion:db1']);
  // Both back at the default: follow it again.
  assert.equal(clearFilter(settings, ids, ['b', 'p:y'], true), null);
});

test('Save as default writes cal.on and listDefaults.drawer', () => {
  const next = saveCalendarDefault(settings, ids, ['a', 'p:z']);
  assert.deepEqual(next.cal.a, { on: false });
  assert.deepEqual(next.cal.b, { on: true, color: '#123' });
  assert.equal(next.cal.c, undefined);
  const d = saveDrawerDefault(settings, ['a', 'rc:Werk', 'p:q']);
  assert.deepEqual(d.listDefaults, { drawer: { hidden: 'p:q\nrc:Werk' }, tasks: { group: 'project' } });
  assert.deepEqual(saveDrawerDefault(settings, ['a']).listDefaults, { tasks: { group: 'project' } });
});

test('keys as the phone writes them', () => {
  assert.equal(taskSourceKey({ type: 'notion', db: 'd1' }), 'notion:d1');
  assert.equal(taskSourceKey({ type: 'clickup', level: 'list', id: 9 }), 'clickup:list:9');
  assert.equal(taskSourceKey({ type: 'gtasks', id: 'L' }), 'gtasks:L');
  assert.equal(routineCategoryKey(' Sport '), 'rc:Sport');
  assert.equal(routineCategoryKey(null), 'rc:');
  assert.deepEqual(toggle(['p:a'], 'p:b', false), ['p:a', 'p:b']);
  assert.deepEqual(toggle(['p:a', 'p:b'], 'p:a', true), ['p:b']);
});

test('what the side panel and the calendar show', () => {
  const hidden = ['p:x', 'rc:Sport', 's:notion:d1', 'cal1'];
  assert.equal(itemShown(hidden, 'x'), false);
  assert.equal(itemShown(hidden, 'y'), true);
  assert.equal(itemShown(hidden, null, 'notion:d1'), false);
  assert.equal(routineShown(hidden, 'Sport'), false);
  assert.equal(routineShown(hidden, 'Werk'), true);
  assert.equal(calendarShown(hidden, 'cal1'), false);
  assert.equal(calendarShown(hidden, 'cal2'), true);
  const projects = [{ id: 'y', sources: [{ type: 'notion', db: 'd1' }, { type: 'notion', db: 'd2' }] }];
  const tasksMap = { 'y/0': { list: [{ key: 't1', projectId: 'y' }] }, 'y/1': { list: [{ key: 't2', projectId: 'y' }] } };
  const tests = drawerTests(hidden, projects, tasksMap, (p, i) => `${p.id}/${i}`, (r) => r.projectId);
  assert.equal(tests.task({ key: 't1', projectId: 'y' }), false);
  assert.equal(tests.task({ key: 't2', projectId: 'y' }), true);
  assert.equal(tests.task({ key: 't3', projectId: 'x' }), false);
  assert.equal(tests.routine({ category: 'Sport' }), false);
  assert.equal(tests.routine({ category: 'Werk', projectId: 'x' }), false);
  assert.equal(tests.routine({ category: 'Werk', projectId: 'y' }), true);
});

test('a project card narrows the list to that project, on top of the filter', () => {
  const tests = { task: (t) => t.key !== 'hidden', routine: () => true };
  assert.equal(onlyProject(tests, null), tests);
  const one = onlyProject(tests, 'a', (r) => r.projectId);
  assert.equal(one.task({ key: '1', projectId: 'a' }), true);
  assert.equal(one.task({ key: '2', projectId: 'b' }), false);
  assert.equal(one.task({ key: 'hidden', projectId: 'a' }), false);
  assert.equal(one.routine({ projectId: 'a' }), true);
  assert.equal(one.routine({ projectId: null }), false);
});
