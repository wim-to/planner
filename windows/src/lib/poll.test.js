import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AWAY_POLL_MS, AWAY_TASKS_MS, POLL_MS, pollTick } from './poll.js';

test('in sight every tick loads everything, tasks included', () => {
  assert.deepEqual(pollTick({ away: false, lastAt: 0, now: POLL_MS }), { run: true, tasks: true });
});

test('out of sight it loads the calendars every few minutes and the tasks every quarter of an hour', () => {
  const lastAt = 1_000_000;
  assert.deepEqual(pollTick({ away: true, lastAt, now: lastAt + POLL_MS }), { run: false, tasks: false });
  assert.deepEqual(pollTick({ away: true, lastAt, tasksAt: lastAt, now: lastAt + AWAY_POLL_MS }), { run: true, tasks: false });
  assert.deepEqual(pollTick({ away: true, lastAt, tasksAt: lastAt + AWAY_POLL_MS - AWAY_TASKS_MS, now: lastAt + AWAY_POLL_MS }), { run: true, tasks: true });
  assert.deepEqual(pollTick({ away: true, lastAt: null, tasksAt: null, now: lastAt }), { run: true, tasks: true });
});

test('focus reloads only when the last full load is a minute old', async () => {
  const { focusRefresh, POLL_MS } = await import('./poll.js');
  assert.equal(focusRefresh({ lastAt: null, now: 1000 }), true);
  assert.equal(focusRefresh({ lastAt: 1000, now: 1000 + 5000 }), false);
  assert.equal(focusRefresh({ lastAt: 1000, now: 1000 + POLL_MS }), true);
});
