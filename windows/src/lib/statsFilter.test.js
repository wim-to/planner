import { test } from 'node:test';
import assert from 'node:assert/strict';
import { normalizeStatsFilter, statsEntryList, statsFilterOn, statsRoutineList, statsTaskList } from './statsFilter.js';

test('a stored summary filter is read back or falls back to everything (StatsTest)', () => {
  assert.deepEqual(normalizeStatsFilter(null), { hidden: [], facets: {}, field: 'deadline' });
  assert.deepEqual(normalizeStatsFilter({ hidden: ['a', 'a', 3], facets: { status: ['Bezig'] }, field: 'planning' }), { hidden: ['a'], facets: { status: ['Bezig'] }, field: 'planning' });
});

test('the summary filter is on when it leaves something out or counts another period', () => {
  assert.equal(statsFilterOn(null, { kind: 'week' }), false);
  assert.equal(statsFilterOn(null, { kind: 'month' }), true);
  assert.equal(statsFilterOn({ hidden: ['a'] }, { kind: 'week' }), true);
  assert.equal(statsFilterOn({ field: 'planning' }, null), true);
});

test('the summary counts with its own filter, not the list one', () => {
  const tasks = [
    { key: '1', projectId: 'a', done: false },
    { key: '2', projectId: 'b', done: false },
    { key: '3', projectId: 'a', done: true },
  ];
  assert.deepEqual(statsTaskList(tasks, null).map((x) => x.key), ['1', '2']);
  assert.deepEqual(statsTaskList(tasks, { hidden: ['a'] }).map((x) => x.key), ['2']);
  const routines = [{ id: 'r1', category: 'Medicatie' }, { id: 'r2', category: '' }];
  assert.deepEqual(statsRoutineList(routines, { hidden: ['Medicatie'] }).map((r) => r.id), ['r2']);
  assert.deepEqual(statsRoutineList(routines, { hidden: [''] }).map((r) => r.id), ['r1']);
  const entries = [{ id: '1', projectId: 'a' }, { id: '2', projectId: 'b' }];
  assert.deepEqual(statsEntryList(entries, { hidden: ['b'] }, () => []).map((e) => e.id), ['1']);
});
