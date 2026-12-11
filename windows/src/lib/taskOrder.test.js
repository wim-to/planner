import test from 'node:test';
import assert from 'node:assert/strict';
import { byDeadline, sortTasks } from './taskOrder.js';

const t = (title, deadline, ps) => ({ title, deadline, ps });

test('tasks go by deadline, then planning, then title; without a date last', () => {
  const late = t('Late', '2026-12-20');
  const soonPlannedLater = t('B soon', '2026-12-12', '2026-12-11T15:00:00+01:00');
  const soonPlannedEarlier = t('C soon', '2026-12-12', '2026-12-11T09:00:00+01:00');
  const soonUnplanned = t('A soon', '2026-12-12');
  const plannedOnly = t('Planned', null, '2026-12-10');
  const nothing = t('Nothing');
  const sorted = sortTasks([nothing, plannedOnly, late, soonUnplanned, soonPlannedLater, soonPlannedEarlier]);
  assert.deepEqual(sorted.map((x) => x.title), ['C soon', 'B soon', 'A soon', 'Late', 'Planned', 'Nothing']);
});

test('a deadline with a time sorts within its day, a whole day at its start', () => {
  const sorted = sortTasks([t('Noon', '2026-12-12T12:00:00+01:00'), t('Day', '2026-12-12')]);
  assert.deepEqual(sorted.map((x) => x.title), ['Day', 'Noon']);
});

test('the tie-breaker goes before the title', () => {
  const a = { ...t('A', '2026-12-12'), place: 2 };
  const b = { ...t('B', '2026-12-12'), place: 1 };
  assert.deepEqual([a, b].sort(byDeadline((x, y) => x.place - y.place)).map((x) => x.title), ['B', 'A']);
  assert.deepEqual(sortTasks([b, a]).map((x) => x.title), ['A', 'B']);
});
