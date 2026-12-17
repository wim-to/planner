import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dayOpenTarget } from './dayOpen.js';

test('a clicked day always opens in Dag, also from Planning', () => {
  for (const from of ['week', '3day', 'month', 'schedule', 'day']) assert.equal(dayOpenTarget(from), 'day');
});
