import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dayPart, daySpan, scheduleWeeks, smallWeek } from './scheduleWeeks.js';
import { addDays, ymd } from './dates.js';

const at = (d) => new Date(2026, 11, d);
const whole = (id, from, until, extra = {}) => ({ id, type: 'event', event: { id, allDay: true, start: at(from), end: at(until + 1) }, ...extra });
const timed = (id, day) => ({ id, type: 'event', start: 540, end: 600, event: { id, start: new Date(2026, 11, day, 9), end: new Date(2026, 11, day, 10) } });
const list = (from, count, blocks) =>
  Array.from({ length: count }, (_, i) => {
    const day = addDays(at(from), i);
    const mine = blocks.filter((b) => b.event.start < addDays(day, 1) && b.event.end > day);
    return { day, items: mine.filter((b) => b.type === 'event'), labels: mine.filter((b) => b.type === 'label'), timed: [], loaded: true };
  });

test('an item of whole days spans them, an item of one day or with a few hours does not', () => {
  assert.deepEqual(daySpan(whole('a', 29, 31)), { first: at(29), last: at(31) });
  assert.equal(daySpan(whole('a', 29, 29)), null);
  assert.equal(daySpan(timed('a', 29)), null);
  assert.equal(daySpan(whole('a', 29, 31, { kind: 'location' })), null);
  assert.deepEqual(daySpan({ type: 'task', task: { ps: '2026-12-29', pe: '2026-12-30' } }), { first: at(29), last: at(30) });
  assert.equal(daySpan({ type: 'task', task: { ps: '2026-12-29', pe: '2026-12-30' }, overdue: true }), null);
});

test('the list has a block per week, with every day of it', () => {
  const weeks = scheduleWeeks(list(28, 14, []), 1);
  assert.deepEqual(weeks.map((w) => [w.key, ymd(w.end), w.days.length]), [['2026-12-28', '2027-01-03', 7], ['2027-01-04', '2027-01-10', 7]]);
  // Sunday first.
  assert.deepEqual(scheduleWeeks(list(27, 8, []), 0).map((w) => [w.key, w.days.length]), [['2026-12-27', 7], ['2027-01-03', 1]]);
});

test('an item of several days is on every day of it, and says which day that is', () => {
  const trip = whole('trip', 30, 36);
  const [one, two] = scheduleWeeks(list(28, 14, [trip, timed('call', 30)]), 1);
  assert.deepEqual(one.days.map((d) => d.long.length), [0, 0, 1, 1, 1, 1, 1]);
  assert.deepEqual(two.days.map((d) => d.long.length), [1, 1, 0, 0, 0, 0, 0]);
  assert.deepEqual(one.days[2].items.map((b) => b.id), ['call']);
  assert.deepEqual(dayPart(trip, two.days[0].day), { n: 6, of: 7 });
  assert.equal(dayPart(timed('call', 30), at(30)), null);
});

test('one with times says when it starts and ends; one that only passes midnight is an ordinary item', () => {
  const [start, end] = [new Date(2026, 11, 29, 18), new Date(2026, 11, 31, 16)];
  const block = { id: 'fair', type: 'event', event: { id: 'fair', start, end } };
  assert.deepEqual([29, 30, 31].map((d) => dayPart(block, at(d))), [{ n: 1, of: 3, from: start }, { n: 2, of: 3 }, { n: 3, of: 3, until: end }]);
  assert.equal(daySpan({ type: 'event', event: { start, end: new Date(2026, 11, 30, 2) } }), null);
});

test('several of them keep their order from day to day, also one of a compact calendar', () => {
  const [week] = scheduleWeeks(list(28, 7, [whole('b', 29, 30, { type: 'label', kind: 'calendar' }), whole('a', 28, 31), whole('c', 29, 31)]), 1);
  assert.deepEqual(week.days.map((d) => d.long.map((b) => b.id).join('')), ['a', 'acb', 'acb', 'ac', '', '', '']);
  assert.equal(week.days[1].labels.length, 0);
});

test('a week of the small month: two lines at most, and a block for everything else', () => {
  const blocks = [whole('a', 28, 31), whole('b', 28, 30), whole('c', 28, 29), ...Array.from({ length: 10 }, (_, i) => timed(`t${i}`, 28)), whole('home', 28, 28, { kind: 'location' })];
  const days = list(28, 7, blocks).map((d) => ({ labels: [], allDay: d.items.filter((b) => b.event.allDay), timed: d.items.filter((b) => !b.event.allDay) }));
  const { lines, blocks: small } = smallWeek(days);
  assert.deepEqual(lines.map((l) => [l.item.id, l.first, l.last, l.line]), [['a', 0, 3, 0], ['b', 0, 2, 1]]);
  assert.deepEqual(small.map((b) => b.length), [8, 1, 0, 0, 0, 0, 0]);
  assert.equal(small[0][0].id, 'c');
});
