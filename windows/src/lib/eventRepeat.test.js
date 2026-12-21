import test from 'node:test';
import assert from 'node:assert/strict';
import { NO_REPEAT, repeatDays, repeatProblem, repeatRule, toggleRepeatDay, withoutCreated } from './eventRepeat.js';

// Monday 21 December 2026, 14:00.
const monday = new Date(2026, 11, 21, 14, 0);
const utc = (d) => d.toISOString().replace(/[-:]/g, '').replace('.000', '');

test('an event does not repeat until a rule is chosen', () => {
  assert.deepEqual(repeatRule(NO_REPEAT, monday, false), []);
  assert.deepEqual(repeatRule({ ...NO_REPEAT, until: '2027-01-31' }, monday, false), []);
});

test('every day, month and year', () => {
  for (const kind of ['daily', 'monthly', 'yearly']) assert.deepEqual(repeatRule({ ...NO_REPEAT, kind }, monday, false), [`RRULE:FREQ=${kind.toUpperCase()}`]);
});

test('every week repeats on the start day, which follows a moved start until a day is chosen', () => {
  const weekly = { ...NO_REPEAT, kind: 'weekly' };
  assert.deepEqual(repeatRule(weekly, monday, false), ['RRULE:FREQ=WEEKLY;BYDAY=MO']);
  assert.deepEqual(repeatRule(weekly, new Date(2026, 11, 27, 9), false), ['RRULE:FREQ=WEEKLY;BYDAY=SU']);
});

test('chosen days stay, in the order of the week, and the start day cannot be switched off', () => {
  let r = toggleRepeatDay({ ...NO_REPEAT, kind: 'weekly' }, monday, 5);
  r = toggleRepeatDay(r, monday, 3);
  assert.deepEqual(repeatRule(r, monday, false), ['RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR']);
  assert.equal(toggleRepeatDay(r, monday, 1), r);
  assert.deepEqual(repeatDays(toggleRepeatDay(r, monday, 5), monday), [1, 3]);
  // The start moves to Wednesday: Monday was chosen and stays.
  assert.deepEqual(repeatDays(r, new Date(2026, 11, 23, 14)), [1, 3, 5]);
});

test('the last day counts in full: a day for all-day events, the end of that day in UTC for timed ones', () => {
  const r = { ...NO_REPEAT, kind: 'daily', until: '2027-01-31' };
  assert.deepEqual(repeatRule(r, monday, true), ['RRULE:FREQ=DAILY;UNTIL=20270131']);
  assert.deepEqual(repeatRule(r, monday, false), [`RRULE:FREQ=DAILY;UNTIL=${utc(new Date(2027, 0, 31, 23, 59, 59))}`]);
});

test('a whole day out of office is a timed event in Google, an all-day working location is not', () => {
  const r = { ...NO_REPEAT, kind: 'daily', until: '2027-01-31' };
  assert.match(repeatRule(r, monday, true, 'outOfOffice')[0], /UNTIL=\d{8}T\d{6}Z$/);
  assert.match(repeatRule(r, monday, true, 'workingLocation')[0], /UNTIL=20270131$/);
});

test('a last day before the first day is a problem, the first day itself is not', () => {
  const r = { ...NO_REPEAT, kind: 'daily' };
  assert.equal(repeatProblem(r, monday), false);
  assert.equal(repeatProblem({ ...r, until: '2026-12-21' }, monday), false);
  assert.equal(repeatProblem({ ...r, until: '2026-12-20' }, monday), true);
  assert.equal(repeatProblem({ ...r, kind: 'none', until: '2026-12-20' }, monday), false);
});

test('undoing a new repeating event takes every occurrence away', () => {
  const made = { calId: 'a', id: 's' };
  const events = [made, { calId: 'a', id: 's_1', recurringEventId: 's' }, { calId: 'a', id: 'x' }, { calId: 'b', id: 's' }];
  assert.deepEqual(withoutCreated(events, made).map((e) => `${e.calId}|${e.id}`), ['a|x', 'b|s']);
});
