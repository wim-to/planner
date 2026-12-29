import { test } from 'node:test';
import assert from 'node:assert/strict';
import { backAllowed, dayBackTo, dayOpenTarget } from './dayOpen.js';

test('a clicked day always opens in Dag, also from Planning', () => {
  for (const from of ['week', '3day', 'month', 'schedule', 'day']) assert.equal(dayOpenTarget(from), 'day');
});

test('Back returns to the view and day a clicked day came from', () => {
  for (const from of ['week', '3day', 'month']) {
    assert.deepEqual(dayBackTo(from, '2026-12-01', null, '2026-12-20'), { view: from, anchor: '2026-12-01' });
  }
});

test('Back to Planning goes to the clicked day, however far its list was scrolled', () => {
  assert.deepEqual(dayBackTo('schedule', '2026-12-01', null, '2027-02-20'), { view: 'schedule', anchor: '2027-02-20' });
});

test('a day clicked in Dag keeps the earlier way back', () => {
  const earlier = { view: 'month', anchor: '2026-12-01' };
  assert.deepEqual(dayBackTo('day', '2026-12-15', earlier), earlier);
  assert.equal(dayBackTo('day', '2026-12-15', null), null);
});

test('back to the earlier view only with nothing on top of the calendar and not while typing', () => {
  const base = { main: 'calendar', panel: null, confirm: null, blocked: false, typing: false, backTo: { view: 'month', anchor: '2026-12-19' } };
  assert.equal(backAllowed(base), true);
  assert.equal(backAllowed({ ...base, backTo: null }), false);
  assert.equal(backAllowed({ ...base, main: 'tasks' }), false);
  assert.equal(backAllowed({ ...base, panel: { type: 'task' } }), false);
  assert.equal(backAllowed({ ...base, confirm: { title: 'x' } }), false);
  assert.equal(backAllowed({ ...base, blocked: true }), false);
  assert.equal(backAllowed({ ...base, typing: true }), false);
});
