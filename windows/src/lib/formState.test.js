import { test } from 'node:test';
import assert from 'node:assert/strict';
import { timesEdited, daySpan, isMultiDay, lastDay, mergeClean, onDay, rangeProblem, savedFields, showsEndDate, toAllDay, toTimed } from './formState.js';

const at = (d, h = 0, m = 0) => new Date(2026, 11, d, h, m);

test('a reload fills only the fields the user has not changed', () => {
  const form = { title: 'Mijn titel', description: 'oud' };
  const fresh = { title: 'Van de server', description: 'nieuw' };
  assert.deepEqual(mergeClean(form, fresh, new Set(['title'])), { title: 'Mijn titel', description: 'nieuw' });
  assert.deepEqual(mergeClean(form, fresh, new Set()), fresh);
  assert.deepEqual(mergeClean(null, fresh, new Set(['title'])), fresh);
});

test('mergeClean keeps fields the server copy does not have', () => {
  assert.deepEqual(mergeClean({ a: 1, stopAt: '10:00' }, { a: 2 }, new Set()), { a: 2, stopAt: '10:00' });
});

test('an end at or before the start is a problem', () => {
  assert.equal(rangeProblem({ start: at(3, 10), end: at(3, 9) }), 'end');
  assert.equal(rangeProblem({ start: at(3, 10), end: at(3, 10) }), 'end');
  assert.equal(rangeProblem({ start: at(3, 10), end: at(3, 10, 15) }), null);
  assert.equal(rangeProblem({ start: at(3, 23), end: at(4, 1) }), null);
  assert.equal(rangeProblem({ start: at(3, 10), end: new Date(NaN) }), 'end');
});

test('a running entry has no end to check', () => {
  assert.equal(rangeProblem({ start: at(3, 10), end: at(3, 9), open: true }), null);
});

test('a whole-day range needs at least one day', () => {
  assert.equal(rangeProblem({ start: at(3), end: at(4), allDay: true }), null);
  assert.equal(rangeProblem({ start: at(3), end: at(3), allDay: true }), 'end');
  assert.equal(rangeProblem({ start: at(5), end: at(3), allDay: true }), 'end');
});

test('multi-day: over midnight, or more than one whole day', () => {
  assert.equal(isMultiDay({ start: at(3, 10), end: at(3, 11), allDay: false }), false);
  assert.equal(isMultiDay({ start: at(3, 23), end: at(4, 1), allDay: false }), true);
  assert.equal(isMultiDay({ start: at(3), end: at(4), allDay: true }), false);
  assert.equal(isMultiDay({ start: at(3), end: at(6), allDay: true }), true);
  assert.equal(daySpan(at(3, 23), at(5, 1)), 2);
});

test('onDay keeps the time of day, lastDay is the day before a whole-day end', () => {
  const moved = onDay(at(3, 14, 30), '2026-12-08');
  assert.equal(moved.getDate(), 8);
  assert.equal(moved.getHours(), 14);
  assert.equal(moved.getMinutes(), 30);
  assert.equal(lastDay(at(6)).getDate(), 5);
});

test('what is typed while a save is being sent stays a change', () => {
  const dirty = new Set(['title', 'notes']);
  savedFields(dirty, { title: 'A', notes: 'x' }, { title: 'A', notes: 'x and more' });
  assert.deepEqual([...dirty], ['notes']);
});

test('the end date shows where it can be needed', () => {
  assert.equal(showsEndDate({ start: at(3, 9), end: at(3, 10) }), false);
  // From 22:00 to 00:00 or 01:00: the next day has to be picked.
  assert.equal(showsEndDate({ start: at(3, 22), end: at(3, 0) }), true);
  assert.equal(showsEndDate({ start: at(3, 22), end: at(4, 1) }), true);
  // One whole day can become more.
  assert.equal(showsEndDate({ start: at(3, 0), end: at(4, 0), allDay: true }), true);
});

test('"Hele dag" ticked keeps every day, unticked gives the days and times back (audit 2026-12-23, round 1)', () => {
  assert.deepEqual(toAllDay({ start: at(3, 10), end: at(3, 11) }), { start: at(3), end: at(4), allDay: true });
  assert.deepEqual(toAllDay({ start: at(3, 22), end: at(5, 9) }), { start: at(3), end: at(6), allDay: true });
  // Until midnight is still the day before.
  assert.deepEqual(toAllDay({ start: at(3, 22), end: at(4) }), { start: at(3), end: at(4), allDay: true });
  assert.deepEqual(toTimed({ start: at(3), end: at(4) }), { start: at(3, 9), end: at(3, 10), allDay: false });
  assert.deepEqual(toTimed({ start: at(3), end: at(6) }, { start: at(3, 22), end: at(5, 9) }), { start: at(3, 22), end: at(5, 9), allDay: false });
  // One day, with times that run past midnight.
  assert.deepEqual(toTimed({ start: at(3), end: at(4) }, { start: at(1, 22), end: at(2, 1) }), { start: at(3, 22), end: at(4, 1), allDay: false });
});

test('timesEdited: only a time that differs from the entry counts, an entry without an end shows its start', () => {
  const start = new Date(2026, 11, 23, 9, 0);
  const end = new Date(2026, 11, 23, 10, 0);
  const later = new Date(2026, 11, 23, 11, 0);
  assert.equal(timesEdited({ start, end: start }, { start, end: null, running: false }), false);
  assert.equal(timesEdited({ start, end: start }, { start, end: start, running: false }), false);
  assert.equal(timesEdited({ start, end: later }, { start, end, running: false }), true);
  assert.equal(timesEdited({ start: later, end }, { start, end, running: false }), true);
  assert.equal(timesEdited({ start, end: later }, { start, end: null, running: true }), false);
});
