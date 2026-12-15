import test from 'node:test';
import assert from 'node:assert/strict';
import { defaultSlotCal, slotCalOf } from './slotCal.js';

const calendars = [
  { id: 'team', writable: true },
  { id: 'other@x', primary: true, writable: true, acct: 'g2' },
  { id: 'me@x', primary: true, writable: true },
];

test('a project without a choice keeps its slots in the main account’s own calendar', () => {
  assert.equal(defaultSlotCal(calendars), 'me@x');
  assert.equal(slotCalOf({ id: 'p', slotCal: null }, calendars), 'me@x');
});

test('a chosen calendar wins, and without calendars there is none', () => {
  assert.equal(slotCalOf({ id: 'p', slotCal: 'team' }, calendars), 'team');
  assert.equal(slotCalOf({ id: 'p' }, []), null);
  assert.equal(slotCalOf(null, calendars), null);
  assert.equal(defaultSlotCal([{ id: 'other@x', primary: true, writable: true, acct: 'g2' }]), 'other@x');
});
