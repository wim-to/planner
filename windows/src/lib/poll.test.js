import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AWAY_POLL_MS, POLL_MS, pollTick } from './poll.js';

test('in sight every tick loads everything, tasks included', () => {
  assert.deepEqual(pollTick({ away: false, lastAt: 0, now: POLL_MS }), { run: true, tasks: true });
});

test('out of sight it loads the calendars every few minutes and leaves the tasks', () => {
  const lastAt = 1_000_000;
  assert.deepEqual(pollTick({ away: true, lastAt, now: lastAt + POLL_MS }), { run: false, tasks: false });
  assert.deepEqual(pollTick({ away: true, lastAt, now: lastAt + AWAY_POLL_MS }), { run: true, tasks: false });
  assert.deepEqual(pollTick({ away: true, lastAt: null, now: lastAt }), { run: true, tasks: false });
});
