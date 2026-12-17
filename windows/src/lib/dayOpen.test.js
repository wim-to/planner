import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dayBackTo, dayOpenTarget } from './dayOpen.js';

test('a clicked day always opens in Dag, also from Planning', () => {
  for (const from of ['week', '3day', 'month', 'schedule', 'day']) assert.equal(dayOpenTarget(from), 'day');
});

test('Back returns to the view and day a clicked day came from', () => {
  for (const from of ['week', '3day', 'month', 'schedule']) {
    assert.deepEqual(dayBackTo(from, '2026-12-01', null), { view: from, anchor: '2026-12-01' });
  }
});

test('a day clicked in Dag keeps the earlier way back', () => {
  const earlier = { view: 'month', anchor: '2026-12-01' };
  assert.deepEqual(dayBackTo('day', '2026-12-15', earlier), earlier);
  assert.equal(dayBackTo('day', '2026-12-15', null), null);
});
