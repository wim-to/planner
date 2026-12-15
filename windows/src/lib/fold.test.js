import test from 'node:test';
import assert from 'node:assert/strict';
import { FOLD_LISTS, projectFoldKey, routineFoldKey, sectionFoldKey, setFolded } from './fold.js';
import { columnKey } from './timePeriod.js';

test('a project group has the same key as Tijd\'s project column', () => {
  assert.equal(projectFoldKey('a'), 'p:a');
  assert.equal(projectFoldKey('a'), columnKey({ projectId: 'a' }));
  assert.equal(projectFoldKey(null), 'p:');
  assert.equal(projectFoldKey('none'), 'p:');
  assert.equal(projectFoldKey(null), columnKey({ projectId: null }));
});

test('routine groups are project groups (redesign 2026-12-15); the paused routines have their own key', () => {
  assert.equal(routineFoldKey('p1'), 'p:p1');
  assert.equal(routineFoldKey(''), 'p:');
  assert.equal(routineFoldKey(undefined), 'p:');
  assert.equal(routineFoldKey(null), 'paused');
});

test('setFolded shuts and opens a group without duplicates', () => {
  assert.deepEqual(setFolded([], 'p:a', true), ['p:a']);
  assert.deepEqual(setFolded(['p:a'], 'p:a', true), ['p:a']);
  assert.deepEqual(setFolded(['p:a', 'p:b'], 'p:a', false), ['p:b']);
  assert.deepEqual(setFolded(undefined, 'p:', true), ['p:']);
});

test('each list keeps its own device setting', () => {
  assert.deepEqual(FOLD_LISTS, { tasks: 'tasksCollapsed', routines: 'routinesCollapsed', time: 'timeCollapsed' });
});

test('deadline, period and date groups fold too, with keys of their own', () => {
  assert.equal(sectionFoldKey('today'), 's:today');
  assert.equal(sectionFoldKey('overdue'), 's:overdue');
  const keys = [sectionFoldKey('paused'), routineFoldKey(null), projectFoldKey('s'), routineFoldKey('today')];
  assert.equal(new Set(keys).size, keys.length);
});
