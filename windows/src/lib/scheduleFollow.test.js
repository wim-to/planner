import { test } from 'node:test';
import assert from 'node:assert/strict';
import { scheduleFollow } from './scheduleFollow.js';

test('who shows the day of Planning hears it when another day comes on top, and that the list is gone', () => {
  let told = 0;
  const stop = scheduleFollow.subscribe(() => { told += 1; });
  let day = '2026-12-29';
  scheduleFollow.topDay = () => day;
  scheduleFollow.moved();
  scheduleFollow.moved();
  assert.deepEqual([told, scheduleFollow.shown()], [1, '2026-12-29'], 'the same day is told once');
  day = '2027-01-04';
  assert.equal(scheduleFollow.shown(), '2026-12-29', 'steady until the list tells');
  scheduleFollow.moved();
  assert.deepEqual([told, scheduleFollow.shown()], [2, '2027-01-04']);
  scheduleFollow.topDay = () => null;
  scheduleFollow.moved();
  assert.deepEqual([told, scheduleFollow.shown()], [3, null]);
  stop();
  scheduleFollow.topDay = () => '2027-01-05';
  scheduleFollow.moved();
  assert.equal(told, 3);
  scheduleFollow.topDay = () => null;
  scheduleFollow.moved();
});
