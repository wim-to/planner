import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ymd } from './dates.js';
import { COUNT, createMonthFollow, middleWeek, monthOfWeek, monthSpan, placeAt, topWeek, weekDays, weekHeight, weekIndex, weekInSight } from './monthScroll.js';

const day = (y, m, d) => new Date(y, m - 1, d);
const today = day(2026, 12, 28);
const firstDay = (i, weekStart = 1) => ymd(weekDays(i, weekStart)[0]);

test('weekIndex and weekDays: every day is in its own week, whatever day the week starts on', () => {
  for (const weekStart of [0, 1, 6]) {
    for (let n = 0; n < 800; n += 1) {
      const d = new Date(2026, 0, 1 + n);
      assert.ok(weekDays(weekIndex(d, weekStart), weekStart).some((x) => ymd(x) === ymd(d)), `${ymd(d)} from ${weekStart}`);
    }
  }
  assert.equal(firstDay(weekIndex(today)), '2026-12-28');
  assert.equal(firstDay(weekIndex(today, 0), 0), '2026-12-27');
  assert.equal(weekIndex(day(1950, 1, 1)), 0);
  assert.equal(weekIndex(day(2900, 1, 1)), COUNT - 1);
});

test('monthOfWeek: the week with the 1st starts the month', () => {
  assert.equal(monthOfWeek(weekIndex(day(2026, 12, 21))), '2026-12');
  assert.equal(monthOfWeek(weekIndex(day(2026, 12, 28))), '2027-01');
});

test('weekHeight: five weeks fill the calendar, never lower than the least', () => {
  assert.equal(weekHeight(800, 96), 160);
  assert.equal(weekHeight(801, 96), 161);
  assert.equal(weekHeight(300, 96), 96);
  assert.equal(weekHeight(0, 96), 0);
});

test('placeAt: the week at the top, a scroll place rounded by the browser counts as whole', () => {
  assert.deepEqual(placeAt(1600, 160), { top: 10, part: 0 });
  assert.deepEqual(placeAt(1599.4, 160), { top: 10, part: 0 });
  assert.deepEqual(placeAt(1640, 160), { top: 10, part: 0.25 });
  assert.deepEqual(placeAt(500, 0), { top: 0, part: 0 });
});

test('middleWeek and weekInSight', () => {
  assert.equal(middleWeek({ top: 10, part: 0 }, 800, 160), 12);
  assert.equal(middleWeek({ top: 10, part: 0.6 }, 800, 160), 13);
  assert.equal(weekInSight(10, { top: 10, part: 0.4 }, 800, 160), true);
  assert.equal(weekInSight(10, { top: 10, part: 0.6 }, 800, 160), false);
  assert.equal(weekInSight(15, { top: 10, part: 0.4 }, 800, 160), false);
  assert.equal(weekInSight(15, { top: 10, part: 0.6 }, 800, 160), true);
});

test('topWeek: the current week on the second row, another month from its 1st', () => {
  assert.equal(firstDay(topWeek(today, today, 1, 5)), '2026-12-21');
  // Previous month from January comes back to December's 1st: still today's place.
  assert.equal(firstDay(topWeek(day(2026, 12, 1), today, 1, 5)), '2026-12-21');
  assert.equal(firstDay(topWeek(day(2027, 1, 1), today, 1, 5)), '2026-12-28');
  assert.equal(firstDay(topWeek(day(2027, 2, 14), today, 1, 5)), '2027-02-01');
  // Hardly any room: the week itself at the top.
  assert.equal(firstDay(topWeek(today, today, 1, 2)), '2026-12-28');
});

test('topWeek: a day that was asked for itself is on the second row', () => {
  assert.equal(firstDay(topWeek(day(2026, 12, 3), today, 1, 5, true)), '2026-11-23');
  assert.equal(firstDay(topWeek(day(2027, 8, 31), today, 1, 5, true)), '2027-08-23');
});

test('monthSpan: holds every week on screen while the month is the title', () => {
  for (let n = 0; n < 730; n += 1) {
    const now = new Date(2026, 0, 1 + n);
    const span = monthSpan(now);
    const top = topWeek(now, now, 1, 5);
    assert.ok(weekDays(top)[0] >= span.start && weekDays(top + 4)[6] < span.end, ymd(now));
    // Scrolled: any place with a week of this month in the middle.
    const mid = weekIndex(now);
    if (monthOfWeek(mid) !== ymd(now).slice(0, 7)) continue;
    assert.ok(weekDays(mid - 3)[0] >= span.start && weekDays(mid + 3)[6] < span.end, ymd(now));
  }
});

const opened = () => {
  const f = createMonthFollow();
  assert.equal(f.jumps('2026-12-28', 0), true);
  f.jumped('2026-12-28', 100);
  return f;
};

test('a jump keeps the month that was asked for until the weeks are scrolled', () => {
  const f = opened();
  assert.equal(f.scrolled({ top: 100, part: 0 }, '2027-01', today), null);
  assert.equal(ymd(f.scrolled({ top: 100, part: 0.1 }, '2027-01', today)), '2027-01-01');
});

test('scrolling into another month tells it once and stays there', () => {
  const f = opened();
  assert.equal(f.scrolled({ top: 99, part: 0 }, '2026-12', today), null);
  assert.equal(ymd(f.scrolled({ top: 103, part: 0.2 }, '2027-01', today)), '2027-01-01');
  assert.equal(f.scrolled({ top: 103, part: 0.4 }, '2027-01', today), null);
  assert.equal(f.jumps('2027-01-01', 0), false);
  assert.deepEqual(f.place(), { top: 103, part: 0.4 });
  // Back in its own month today is the day, so Week and Dag open on it.
  assert.equal(ymd(f.scrolled({ top: 99, part: 0 }, '2026-12', today)), '2026-12-28');
});

test('another month from outside, or the same one asked for again, goes there', () => {
  const f = opened();
  assert.equal(f.jumps('2027-01-01', 0), true);
  f.jumped('2027-01-01', 104);
  // Back from a day clicked in January: the weeks are where they were.
  assert.equal(f.jumps('2027-01-01', 0), false);
  assert.equal(f.jumps('2027-01-01', 1), true);
});
