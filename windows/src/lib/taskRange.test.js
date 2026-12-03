import { test } from 'node:test';
import assert from 'node:assert/strict';
import { datesOn, normalizeDates, passesDates } from './taskRange.js';

const today = new Date(2026, 11, 3, 15, 0); // Thursday 3 December 2026
const t = (deadline, ps = null) => ({ deadline, ps });

test('a stored date filter is made valid', () => {
  assert.deepEqual(normalizeDates(null), { field: 'deadline', range: 'any', from: '', to: '' });
  assert.deepEqual(normalizeDates({ field: 'planning', range: 'custom', from: '2026-12-01', to: 'x' }), { field: 'planning', range: 'custom', from: '2026-12-01', to: '' });
  assert.equal(normalizeDates({ range: 'nope' }).range, 'any');
});

test('the date filter is on only when it leaves tasks out', () => {
  assert.equal(datesOn(normalizeDates({})), false);
  assert.equal(datesOn(normalizeDates({ range: 'custom' })), false);
  assert.equal(datesOn(normalizeDates({ range: 'custom', to: '2026-12-31' })), true);
  assert.equal(datesOn(normalizeDates({ range: 'today' })), true);
});

test('ranges relative to today, by deadline', () => {
  const f = (range) => normalizeDates({ range });
  assert.equal(passesDates(t('2026-12-02'), f('overdue'), today), true);
  assert.equal(passesDates(t('2026-12-03'), f('overdue'), today), false);
  assert.equal(passesDates(t('2026-12-03'), f('today'), today), true);
  // The week starts on Monday 30 November.
  assert.equal(passesDates(t('2026-11-30'), f('thisWeek'), today), true);
  assert.equal(passesDates(t('2026-12-06'), f('thisWeek'), today), true);
  assert.equal(passesDates(t('2026-12-07'), f('thisWeek'), today), false);
  assert.equal(passesDates(t('2026-12-07'), f('nextWeek'), today), true);
  assert.equal(passesDates(t('2026-12-31'), f('thisMonth'), today), true);
  assert.equal(passesDates(t('2027-01-01'), f('thisMonth'), today), false);
  assert.equal(passesDates(t(null), f('none'), today), true);
  assert.equal(passesDates(t('2026-12-03'), f('none'), today), false);
  assert.equal(passesDates(t(null), f('today'), today), false);
});

test('by planning, and between two chosen days', () => {
  const plan = normalizeDates({ field: 'planning', range: 'today' });
  assert.equal(passesDates(t(null, '2026-12-03T10:00:00+01:00'), plan, today), true);
  assert.equal(passesDates(t('2026-12-03', null), plan, today), false);
  const custom = normalizeDates({ range: 'custom', from: '2026-12-10', to: '2026-12-12' });
  assert.equal(passesDates(t('2026-12-10'), custom, today), true);
  assert.equal(passesDates(t('2026-12-12'), custom, today), true);
  assert.equal(passesDates(t('2026-12-13'), custom, today), false);
  assert.equal(passesDates(t('2026-12-01'), normalizeDates({ range: 'custom', to: '2026-12-02' }), today), true);
});
