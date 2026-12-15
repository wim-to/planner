import test from 'node:test';
import assert from 'node:assert/strict';
import { FOLD_LISTS, categoryFoldKey, projectFoldKey, sectionFoldKey, setFolded } from './fold.js';
import { columnKey } from './timePeriod.js';

test('a project group has the same key as Tijd\'s project column', () => {
  assert.equal(projectFoldKey('a'), 'p:a');
  assert.equal(projectFoldKey('a'), columnKey({ projectId: 'a' }));
  assert.equal(projectFoldKey(null), 'p:');
  assert.equal(projectFoldKey('none'), 'p:');
  assert.equal(projectFoldKey(null), columnKey({ projectId: null }));
});

test('category keys: a name, no category and the paused routines differ', () => {
  assert.equal(categoryFoldKey('Medicatie'), 'c:Medicatie');
  assert.equal(categoryFoldKey(''), 'c:');
  assert.equal(categoryFoldKey(undefined), 'c:');
  assert.equal(categoryFoldKey(null), 'paused');
});

test('setFolded shuts and opens a group without duplicates', () => {
  assert.deepEqual(setFolded([], 'p:a', true), ['p:a']);
  assert.deepEqual(setFolded(['p:a'], 'p:a', true), ['p:a']);
  assert.deepEqual(setFolded(['p:a', 'p:b'], 'p:a', false), ['p:b']);
  assert.deepEqual(setFolded(undefined, 'c:', true), ['c:']);
});

test('each list keeps its own device setting', () => {
  assert.deepEqual(FOLD_LISTS, { tasks: 'tasksCollapsed', routines: 'routinesCollapsed', time: 'timeCollapsed' });
});

test('deadline, period and date groups fold too, with keys of their own', () => {
  assert.equal(sectionFoldKey('today'), 's:today');
  assert.equal(sectionFoldKey('overdue'), 's:overdue');
  const keys = [sectionFoldKey('paused'), categoryFoldKey(null), projectFoldKey('s'), categoryFoldKey('today')];
  assert.equal(new Set(keys).size, keys.length);
});
