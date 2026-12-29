import { test } from 'node:test';
import assert from 'node:assert/strict';
import { canDragEvent, daysBetween, dropAllDay, dropOnDay, firstDayAt, grabDayInBar } from './eventMove.js';

// Times in the computer's zone, so midnight is midnight wherever the test runs.
const at = (y, m, d, h = 0, min = 0) => new Date(y, m - 1, d, h, min);

test('an all-day event moves as many days as the pointer did', () => {
  const ev = { start: at(2026, 12, 14), end: at(2026, 12, 15), allDay: true };
  const moved = dropAllDay(ev, at(2026, 12, 14), at(2026, 12, 17));
  assert.deepEqual(moved, { start: at(2026, 12, 17), end: at(2026, 12, 18) });
  const back = dropAllDay(ev, at(2026, 12, 14), at(2026, 12, 11));
  assert.deepEqual(back, { start: at(2026, 12, 11), end: at(2026, 12, 12) });
});

test('a multi-day event keeps its length and the day it was picked up on', () => {
  // Monday to Wednesday, picked up on Tuesday and dropped on Friday: Thursday to Saturday.
  const ev = { start: at(2026, 12, 14), end: at(2026, 12, 17), allDay: true };
  const moved = dropAllDay(ev, at(2026, 12, 15), at(2026, 12, 18));
  assert.deepEqual(moved, { start: at(2026, 12, 17), end: at(2026, 12, 20) });
});

test('a move over a clock change stays on whole days', () => {
  // Europe moves its clocks on 29 March 2026; midnight stays midnight wherever the test runs.
  const ev = { start: at(2026, 3, 27), end: at(2026, 3, 28), allDay: true };
  assert.equal(daysBetween(at(2026, 3, 27), at(2026, 3, 31)), 4);
  assert.deepEqual(dropAllDay(ev, ev.start, at(2026, 3, 31)), { start: at(2026, 3, 31), end: at(2026, 4, 1) });
});

test('a timed event dropped on a day keeps its times', () => {
  const ev = { start: at(2026, 12, 14, 9, 30), end: at(2026, 12, 14, 11), allDay: false };
  assert.deepEqual(dropOnDay(ev, at(2026, 12, 16)), { start: at(2026, 12, 16, 9, 30), end: at(2026, 12, 16, 11) });
});

test('the day under the pointer in a bar of several days', () => {
  const first = at(2026, 12, 14);
  assert.deepEqual(grabDayInBar(first, 3, 10, 0, 300), at(2026, 12, 14));
  assert.deepEqual(grabDayInBar(first, 3, 150, 0, 300), at(2026, 12, 15));
  assert.deepEqual(grabDayInBar(first, 3, 299, 0, 300), at(2026, 12, 16));
  // Outside the bar it stays on its first or last day.
  assert.deepEqual(grabDayInBar(first, 3, 400, 0, 300), at(2026, 12, 16));
  assert.deepEqual(grabDayInBar(first, 1, 5, 0, 0), at(2026, 12, 14));
});

test('only your own events on a writable calendar drag, never a birthday', () => {
  assert.equal(canDragEvent({ organizerSelf: true, hasGuests: false }, true), true);
  assert.equal(canDragEvent({ organizerSelf: false, hasGuests: false }, true), true);
  assert.equal(canDragEvent({ organizerSelf: false, hasGuests: true }, true), false);
  assert.equal(canDragEvent({ organizerSelf: true, hasGuests: false }, false), false);
  assert.equal(canDragEvent({ organizerSelf: true, eventType: 'birthday' }, true), false);
});

test('a timed event over midnight moves by the day it was picked up on', () => {
  // Monday 22:00 to Tuesday 02:00.
  const ev = { start: at(2026, 12, 14, 22), end: at(2026, 12, 15, 2), allDay: false };
  const tue = at(2026, 12, 15);
  // Picked up on its Tuesday part and put back there: it stays.
  assert.deepEqual(dropOnDay(ev, tue, tue), { start: ev.start, end: ev.end });
  // Picked up on Tuesday, dropped on Wednesday: one day later, not two.
  assert.deepEqual(dropOnDay(ev, at(2026, 12, 16), tue), { start: at(2026, 12, 15, 22), end: at(2026, 12, 16, 2) });
  // Picked up on its first day, or without a known day: it starts on the day it is dropped on.
  assert.deepEqual(dropOnDay(ev, tue, at(2026, 12, 14)), { start: at(2026, 12, 15, 22), end: at(2026, 12, 16, 2) });
  assert.deepEqual(dropOnDay(ev, tue), { start: at(2026, 12, 15, 22), end: at(2026, 12, 16, 2) });
});

test('a task held at a later day moves as many days as the pointer did (audit 2026-12-29, round 6)', () => {
  // Monday 10:00 onwards, held on Tuesday.
  const start = at(2026, 12, 14, 10);
  assert.deepEqual(firstDayAt(start, at(2026, 12, 15), at(2026, 12, 15)), at(2026, 12, 14));
  assert.deepEqual(firstDayAt(start, at(2026, 12, 15), at(2026, 12, 17)), at(2026, 12, 16));
  // Not held at a day of its own (a card in Taken, an overdue task on today): the day it is dropped on.
  assert.deepEqual(firstDayAt(start, null, at(2026, 12, 17)), at(2026, 12, 17));
});
