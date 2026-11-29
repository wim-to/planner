import test from 'node:test';
import assert from 'node:assert/strict';
import { entryMinutes, groupByProject } from './timeGroups.js';

const d = (s) => new Date(`2026-11-29T${s}:00`);
const projects = [{ id: 'a', name: 'A' }, { id: 'b', name: 'B' }];
const e = (id, projectId, start, end, extra = {}) => ({ id, projectId, start: d(start), end: end ? d(end) : null, ...extra });

test('entryMinutes: stopped, running and open entries', () => {
  assert.equal(entryMinutes(e('1', 'a', '09:00', '10:30')), 90);
  assert.equal(entryMinutes(e('2', 'a', '09:00', null, { running: true }), d('09:20')), 20);
  assert.equal(entryMinutes(e('3', 'a', '09:00', null)), 0);
});

test('groups follow the project order, keep the entry order and add the totals', () => {
  const list = [e('1', 'b', '08:00', '09:00'), e('2', 'a', '09:00', '09:30'), e('3', 'b', '10:00', '10:15')];
  const g = groupByProject(list, projects);
  assert.deepEqual(g.map((x) => x.projectId), ['a', 'b']);
  assert.deepEqual(g[1].entries.map((x) => x.id), ['1', '3']);
  assert.deepEqual(g.map((x) => x.minutes), [30, 75]);
  assert.equal(g[0].project, projects[0]);
});

test('entries without a project or of a removed project share a last group', () => {
  const list = [e('1', null, '08:00', '09:00'), e('2', 'a', '09:00', '09:30'), e('3', 'gone', '10:00', '10:15')];
  const g = groupByProject(list, projects);
  assert.deepEqual(g.map((x) => x.projectId), ['a', null]);
  assert.equal(g[1].project, null);
  assert.deepEqual(g[1].entries.map((x) => x.id), ['1', '3']);
  assert.equal(g[1].minutes, 75);
});

test('no entries, no groups', () => {
  assert.deepEqual(groupByProject([], projects), []);
});
