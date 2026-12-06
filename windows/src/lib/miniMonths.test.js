import { test } from 'node:test';
import assert from 'node:assert/strict';
import { bandPart, monthsThatFit, shownMonths, shownRange } from './miniMonths.js';
import { viewRange, ymd } from './dates.js';

process.env.TZ = 'Europe/Brussels';

test('monthsThatFit: one on a narrow window, three on a normal one, at most six', () => {
  assert.equal(monthsThatFit(0), 1);
  assert.equal(monthsThatFit(300), 1);
  assert.equal(monthsThatFit(280), 1);
  assert.equal(monthsThatFit(591), 1);
  assert.equal(monthsThatFit(592), 2);
  assert.equal(monthsThatFit(904), 3);
  assert.equal(monthsThatFit(1500), 4);
  assert.equal(monthsThatFit(5000), 6);
  // Touch screens have 44px days: 308px a month.
  assert.equal(monthsThatFit(904, 308), 2);
  assert.equal(monthsThatFit(988, 308), 3);
});

test('shownMonths: consecutive months from the given one, across the year end', () => {
  const out = shownMonths(new Date(2026, 10, 17), 3).map(ymd);
  assert.deepEqual(out, ['2026-11-01', '2026-12-01', '2027-01-01']);
});

test('shownRange: the week in Week, three days in 3 dagen, nothing in Dag and Planning', () => {
  const sun = new Date(2026, 11, 13);
  assert.deepEqual([...shownRange('week', sun, 1)], ['2026-12-07', '2026-12-08', '2026-12-09', '2026-12-10', '2026-12-11', '2026-12-12', '2026-12-13']);
  assert.deepEqual([...shownRange('3day', sun, 1)], ['2026-12-13', '2026-12-14', '2026-12-15']);
  assert.equal(shownRange('day', sun, 1).size, 0);
  assert.equal(shownRange('schedule', sun, 1).size, 0);
});

test('bandPart: rounded ends at the range ends and at the edge of a week row', () => {
  const days = viewRange('month', new Date(2026, 11, 1), 1).days;
  // 3 dagen from Saturday 12 Dec runs over the end of the week row to Monday 14.
  const range = shownRange('3day', new Date(2026, 11, 12), 1);
  const at = (d) => bandPart(days, days.findIndex((x) => ymd(x) === d), range);
  assert.equal(at('2026-12-11'), null);
  assert.deepEqual(at('2026-12-12'), { start: true, end: false });
  assert.deepEqual(at('2026-12-13'), { start: false, end: true });
  assert.deepEqual(at('2026-12-14'), { start: true, end: true });
  assert.equal(at('2026-12-15'), null);
});
