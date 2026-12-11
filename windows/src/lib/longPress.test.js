import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createLongPress, LONG_PRESS_MS, weekColumn } from './longPress.js';

function fakeTimers() {
  const pending = new Map();
  let next = 1;
  return {
    set: (fn, ms) => { const id = next++; pending.set(id, { fn, ms }); return id; },
    clear: (id) => pending.delete(id),
    run() { for (const [id, { fn }] of [...pending]) { pending.delete(id); fn(); } },
    pending,
  };
}

test('holding still runs onLong once and the release is not a click', () => {
  const timers = fakeTimers();
  const calls = [];
  const press = createLongPress((p) => calls.push(p), timers);
  press.down(10, 20);
  assert.equal([...timers.pending.values()][0].ms, LONG_PRESS_MS);
  timers.run();
  assert.deepEqual(calls, [{ x: 10, y: 20 }]);
  assert.equal(press.up(), true);
  // The next press starts afresh: a quick tap is a click.
  press.down(10, 20);
  assert.equal(press.up(), false);
  timers.run();
  assert.equal(calls.length, 1);
});

test('a release before the time is a click, not a hold', () => {
  const timers = fakeTimers();
  let held = false;
  const press = createLongPress(() => { held = true; }, timers);
  press.down(0, 0);
  assert.equal(press.up(), false);
  timers.run();
  assert.equal(held, false);
});

test('moving the pointer away (a drag or a scroll) stops the hold', () => {
  const timers = fakeTimers();
  let held = false;
  const press = createLongPress(() => { held = true; }, timers);
  press.down(0, 0);
  press.move(3, 4); // 5 px: still a hold
  assert.equal(timers.pending.size, 1);
  press.move(12, 0);
  assert.equal(timers.pending.size, 0);
  timers.run();
  assert.equal(held, false);
  press.down(0, 0);
  press.cancel();
  assert.equal(timers.pending.size, 0);
});

test('the day column under the pointer in a week row', () => {
  assert.equal(weekColumn(100, 100, 700), 0);
  assert.equal(weekColumn(199, 100, 700), 0);
  assert.equal(weekColumn(200, 100, 700), 1);
  assert.equal(weekColumn(799, 100, 700), 6);
  // Outside the row: the nearest day.
  assert.equal(weekColumn(900, 100, 700), 6);
  assert.equal(weekColumn(50, 100, 700), 0);
  assert.equal(weekColumn(10, 0, 0), 0);
});
