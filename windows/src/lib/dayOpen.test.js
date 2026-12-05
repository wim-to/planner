import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dayOpenTarget, isDetail } from './dayOpen.js';

test('a clicked day opens where days were last shown', () => {
  assert.equal(dayOpenTarget('month', 'day'), 'day');
  assert.equal(dayOpenTarget('month', 'schedule'), 'schedule');
  assert.equal(dayOpenTarget('week', undefined), 'day');
});

test('a date clicked in Planning opens the day', () => {
  assert.equal(dayOpenTarget('schedule', 'schedule'), 'day');
});

test('only Dag and Planning are where a day opens', () => {
  assert.ok(isDetail('day') && isDetail('schedule'));
  assert.ok(!isDetail('week') && !isDetail('month') && !isDetail('3day'));
});
