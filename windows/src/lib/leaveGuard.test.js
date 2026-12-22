import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createLeaveGuard, leaveWith, samePanel } from './leaveGuard.js';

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

test('a late answer closes only the panel that asked (audit 2026-12-22, round 18)', () => {
  const event = { type: 'event', calId: 'a', id: '1' };
  assert.equal(samePanel(event, { ...event }), true);
  assert.equal(samePanel(event, { ...event, id: '2' }), false);
  assert.equal(samePanel(event, null), false);
  const form = { type: 'new', kind: 'task', seq: 1 };
  assert.equal(samePanel(form, { ...form, shown: 'event' }), true);
  assert.equal(samePanel(form, { ...form, seq: 2 }), false);
  const routine = { type: 'routine', id: 'r', moment: { id: 'm1' } };
  assert.equal(samePanel(routine, { ...routine, moment: { id: 'm2' } }), false);
  assert.equal(samePanel({ ...routine, moment: null }, { type: 'routine', id: 'r' }), true);
});
