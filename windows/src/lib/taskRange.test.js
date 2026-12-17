import { test } from 'node:test';
import assert from 'node:assert/strict';
import { QUICK_RANGES, RANGE_OF_KIND, TASK_PERIODS, datesOn, decodeDates, encodeDates, kindOfRange, normalizeDates, normalizeScope, isLate, passesDates, passesScope, rangeDays, stillToPlan } from './taskRange.js';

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

test('a late open task is never hidden by the date filter (Wim, 2026-12-16)', () => {
  const late = t('2026-12-01');
  for (const range of ['today', 'nextWeek', 'thisMonth', 'none']) assert.equal(passesDates(late, normalizeDates({ range }), today), true, range);
  assert.equal(passesDates(late, normalizeDates({ field: 'planning', range: 'nextWeek' }), today), true);
  assert.equal(passesDates({ ...late, done: true }, normalizeDates({ range: 'nextWeek' }), today), false);
  assert.equal(isLate(late, today), true);
  assert.equal(isLate(t('2026-12-03'), today), false);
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

test('Niet ingepland: no planning, or a planning that ended before today', () => {
  assert.equal(normalizeScope('unplanned'), 'unplanned');
  assert.equal(normalizeScope('x'), 'all');
  assert.equal(normalizeScope(undefined), 'all');
  assert.equal(stillToPlan(t(null), today), true);
  assert.equal(stillToPlan(t(null, '2026-12-02'), today), true);
  assert.equal(stillToPlan(t(null, '2026-12-02T10:00:00+01:00'), today), true);
  assert.equal(stillToPlan(t(null, '2026-12-03'), today), false);
  assert.equal(stillToPlan(t(null, '2026-12-03T08:00:00+01:00'), today), false);
  assert.equal(stillToPlan(t(null, '2026-12-09'), today), false);
  // A whole-day plan over several days counts until its last day.
  assert.equal(stillToPlan({ ps: '2026-12-01', pe: '2026-12-03' }, today), false);
  assert.equal(passesScope(t(null, '2026-12-09'), 'all', today), true);
  assert.equal(passesScope(t(null, '2026-12-09'), 'unplanned', today), false);
  assert.equal(passesScope(t('2026-12-09'), 'unplanned', today), true);
});

test('Taken ranges map onto the shared periods and back', () => {
  assert.equal(kindOfRange('thisWeek'), 'week');
  assert.equal(kindOfRange('any'), 'all');
  assert.equal(kindOfRange('overdue'), 'overdue');
  assert.deepEqual(TASK_PERIODS, ['overdue', 'lastMonth', 'lastWeek', 'day', 'week', 'month', 'nextWeek', 'none', 'custom', 'all']);
  for (const k of Object.keys(RANGE_OF_KIND)) assert.equal(kindOfRange(RANGE_OF_KIND[k]), k);
  assert.deepEqual(QUICK_RANGES.map(kindOfRange), ['week', 'month', 'all']);
});

test('last week runs from the week start before this one', () => {
  const [a, b] = rangeDays('lastWeek', new Date(2026, 11, 16), 1);
  assert.equal(a.getDate(), 7);
  assert.equal(b.getDate(), 14);
});

test('last month runs from the first of the month before to the first of this one', () => {
  const [a, b] = rangeDays('lastMonth', new Date(2026, 0, 16), 1);
  assert.deepEqual([a.getFullYear(), a.getMonth(), a.getDate()], [2025, 11, 1]);
  assert.deepEqual([b.getFullYear(), b.getMonth(), b.getDate()], [2026, 0, 1]);
});

test('the date filter is written as the phone writes it (TaskRangeTest)', () => {
  const df = { field: 'planning', range: 'custom', from: '2026-12-10', to: '' };
  assert.equal(encodeDates(df), '{"field":"planning","range":"custom","from":"2026-12-10","to":""}');
  assert.deepEqual(decodeDates(encodeDates(df)), df);
  assert.equal(encodeDates(null), '{"field":"deadline","range":"any","from":"","to":""}');
  assert.deepEqual(decodeDates('{"field":"planning","range":"custom","from":"2026-12-01","to":"x"}'), { field: 'planning', range: 'custom', from: '2026-12-01', to: '' });
  assert.equal(decodeDates('{"range":"nope"}').range, 'any');
  assert.deepEqual(decodeDates('not json'), decodeDates(null));
});

test('Te laat is never hidden by the period (Wim, 2026-12-16)', () => {
  const f = (range) => normalizeDates({ range });
  assert.equal(passesDates(t('2026-11-20'), f('thisWeek'), today), true);
  assert.equal(passesDates(t('2026-12-02'), f('nextWeek'), today), true);
  assert.equal(passesDates(t('2026-12-02'), f('none'), today), true);
  assert.equal(passesDates({ ...t('2026-11-20'), done: true }, f('thisWeek'), today), false);
  assert.equal(passesDates(t('2026-12-03'), f('nextWeek'), today), false);
});
