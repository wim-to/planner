import { test } from 'node:test';
import assert from 'node:assert/strict';
import { AWAY_MS, backToToday } from './startView.js';

test('backToToday: only after being out of sight for at least ten minutes', () => {
  assert.equal(AWAY_MS, 10 * 60 * 1000);
  assert.equal(backToToday(null, 1_000_000), false);
  assert.equal(backToToday(undefined, 1_000_000), false);
  assert.equal(backToToday(1_000_000, 1_000_000 + AWAY_MS - 1), false);
  assert.equal(backToToday(1_000_000, 1_000_000 + AWAY_MS), true);
  assert.equal(backToToday(1_000_000, 1_000_000 + 3 * AWAY_MS), true);
});
