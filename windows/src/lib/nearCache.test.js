import test from 'node:test';
import assert from 'node:assert/strict';
import { nearCache } from './nearCache.js';

const day = (n) => new Date(2026, 11, 29 + n);
const ev = (id, from, to) => ({ id, start: day(from), end: day(to) });

test('a copy too big for the storage keeps the weeks around today, and says so', () => {
  const events = [ev('old', -60, -59), ev('over', -20, -10), ev('today', 0, 1), ev('soon', 40, 41), ev('far', 90, 91)];
  const near = nearCache(events, { from: day(-100), to: day(100) }, day(0));
  assert.deepEqual(near.events.map((e) => e.id), ['over', 'today', 'soon']);
  assert.deepEqual(near.loadedRange, { from: day(-14), to: day(42) });
});

test('it never claims more than was loaded, and leaves a range far from today as it is', () => {
  assert.deepEqual(nearCache([], { from: day(-3), to: day(5) }, day(0)).loadedRange, { from: day(-3), to: day(5) });
  const far = { from: day(200), to: day(230) };
  assert.deepEqual(nearCache([ev('x', 210, 211)], far, day(0)), { events: [ev('x', 210, 211)], loadedRange: far });
  assert.deepEqual(nearCache([], null), { events: [], loadedRange: null });
});
