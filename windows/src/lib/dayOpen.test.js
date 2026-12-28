import { test } from 'node:test';
import assert from 'node:assert/strict';
import { backAllowed, dayBackTo } from './dayOpen.js';

test('Back returns to the stage and day a clicked day came from', () => {
  assert.deepEqual(dayBackTo('month', { anchor: '2026-12-01', monthShown: null }, null), { view: 'month', anchor: '2026-12-01', monthShown: null });
});

test('a day that is only chosen keeps the earlier way back', () => {
  const earlier = { view: 'month', anchor: '2026-12-01', monthShown: null };
  assert.deepEqual(dayBackTo('week', { anchor: '2026-12-15' }, earlier), earlier);
  assert.equal(dayBackTo('week', { anchor: '2026-12-15' }, null), null);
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
