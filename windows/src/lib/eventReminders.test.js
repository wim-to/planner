import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ownMinutes, sameMinutes, remindersBody, choicesFor, describe, room, MAX, defaultMinutes, canRemind } from './eventReminders.js';

test('the defaults are null, own reminders their popup minutes sorted', () => {
  assert.equal(ownMinutes({ useDefault: true }), null);
  assert.equal(ownMinutes(undefined), null);
  assert.deepEqual(ownMinutes({ useDefault: false }), []);
  assert.deepEqual(ownMinutes({ useDefault: false, overrides: [{ method: 'popup', minutes: 30 }, { method: 'email', minutes: 60 }, { method: 'popup', minutes: 10 }, { method: 'popup', minutes: 10 }] }), [10, 30]);
});

test('same choice: defaults only equal defaults, lists in any order', () => {
  assert.ok(sameMinutes(null, null));
  assert.ok(!sameMinutes(null, []));
  assert.ok(!sameMinutes([10], null));
  assert.ok(sameMinutes([30, 10], [10, 30]));
  assert.ok(!sameMinutes([10], [10, 30]));
});

test('the body uses the defaults or replaces them, keeping e-mail reminders', () => {
  assert.deepEqual(remindersBody(null, { useDefault: false, overrides: [] }), { useDefault: true });
  assert.deepEqual(remindersBody([], { useDefault: true }), { useDefault: false, overrides: [] });
  const current = { useDefault: false, overrides: [{ method: 'email', minutes: 1440 }, { method: 'popup', minutes: 5 }] };
  assert.deepEqual(remindersBody([30, 10], current), {
    useDefault: false,
    overrides: [{ method: 'email', minutes: 1440 }, { method: 'popup', minutes: 10 }, { method: 'popup', minutes: 30 }],
  });
});

test('never more than Google takes', () => {
  const current = { useDefault: false, overrides: [{ method: 'email', minutes: 60 }, { method: 'email', minutes: 120 }] };
  assert.equal(room(current), 3);
  assert.equal(room({ useDefault: true }), MAX);
  assert.equal(remindersBody([0, 5, 10, 15, 30], current).overrides.length, MAX);
});

test('add offers what is not there yet, nothing when full', () => {
  assert.deepEqual(choicesFor([10, 60], false), [0, 5, 15, 30, 120, 1440, 2880, 10080]);
  assert.deepEqual(choicesFor([900], true), [2340, 9540]);
  assert.deepEqual(choicesFor([0, 5, 10, 15, 30], false), []);
  assert.deepEqual(choicesFor([0, 5], false, 2), []);
});

test('names with times', () => {
  assert.deepEqual(describe(0, false), { key: 'atStart', n: 0 });
  assert.deepEqual(describe(10, false), { key: 'minutes', n: 10 });
  assert.deepEqual(describe(90, false), { key: 'minutes', n: 90 });
  assert.deepEqual(describe(120, false), { key: 'hours', n: 2 });
  assert.deepEqual(describe(1440, false), { key: 'days', n: 1 });
  assert.deepEqual(describe(10080, false), { key: 'weeks', n: 1 });
});

test('names for a whole day', () => {
  assert.deepEqual(describe(0, true), { key: 'onDay', n: 0, time: 0 });
  assert.deepEqual(describe(900, true), { key: 'daysAt', n: 1, time: 540 });
  assert.deepEqual(describe(2340, true), { key: 'daysAt', n: 2, time: 540 });
  assert.deepEqual(describe(9540, true), { key: 'weeksAt', n: 1, time: 540 });
  assert.deepEqual(describe(1440, true), { key: 'daysAt', n: 1, time: 0 });
});

test('a calendar default lists its popups only', () => {
  assert.deepEqual(defaultMinutes({ defaultReminders: [{ method: 'popup', minutes: 30 }, { method: 'email', minutes: 10 }, { method: 'popup', minutes: 10 }] }), [10, 30]);
  assert.deepEqual(defaultMinutes(undefined), []);
});

test('reminders are set in a writable calendar, not on a slot or status event', () => {
  assert.ok(canRemind({ writable: true, isSlot: false, status: null }));
  assert.ok(!canRemind({ writable: false, isSlot: false, status: null }));
  assert.ok(!canRemind({ writable: true, isSlot: true, status: null }));
  assert.ok(!canRemind({ writable: true, isSlot: false, status: 'away' }));
});
