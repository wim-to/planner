import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createLeaveGuard, leaveWith } from './leaveGuard.js';

test('without a guard or changes, leaving never asks', async () => {
  const guard = createLeaveGuard();
  let asked = 0;
  let left = 0;
  assert.equal(await leaveWith(guard, async () => ++asked, () => left++), true);
  guard.set(() => false);
  assert.equal(await leaveWith(guard, async () => ++asked, () => left++), true);
  assert.equal(asked, 0);
  assert.equal(left, 2);
});

test('with changes, leaving asks; Verder bewerken stays, Weggooien leaves and forgets the guard', async () => {
  const guard = createLeaveGuard();
  guard.set(() => true);
  let left = 0;
  assert.equal(await leaveWith(guard, async () => null, () => left++), false);
  assert.equal(left, 0);
  assert.equal(guard.dirty(), true);
  assert.equal(await leaveWith(guard, async () => true, () => left++), true);
  assert.equal(left, 1);
  assert.equal(guard.dirty(), false);
});

test('the guard reads the changes when leaving, not when it was set', async () => {
  const guard = createLeaveGuard();
  let changed = false;
  guard.set(() => changed);
  assert.equal(guard.dirty(), false);
  changed = true;
  assert.equal(guard.dirty(), true);
});

test('an old panel taking its guard off leaves the new panel’s guard in place', () => {
  const guard = createLeaveGuard();
  const offOld = guard.set(() => true);
  guard.set(() => true);
  offOld();
  assert.equal(guard.dirty(), true);
});

test('a guard that throws counts as no changes', () => {
  const guard = createLeaveGuard();
  guard.set(() => {
    throw new Error('gone');
  });
  assert.equal(guard.dirty(), false);
});
