import test from 'node:test';
import assert from 'node:assert/strict';
import { NO_REPEAT, firstOn, followingRepeat, instanceId, monthBy, monthChoices, readRepeat, repeatDays, repeatProblem, repeatRule, sameRepeat, seriesRepeat, toggleRepeatDay, typedNumber, withEnd, withRepeat, withoutCreated } from './eventRepeat.js';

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
  const r = { ...NO_REPEAT, kind: 'daily', end: 'until', until: '2027-01-31' };
  assert.deepEqual(repeatRule(r, monday, true), ['RRULE:FREQ=DAILY;UNTIL=20270131']);
  assert.deepEqual(repeatRule(r, monday, false), [`RRULE:FREQ=DAILY;UNTIL=${utc(new Date(2027, 0, 31, 23, 59, 59))}`]);
});

test('a whole day out of office is a timed event in Google, an all-day working location is not', () => {
  const r = { ...NO_REPEAT, kind: 'daily', end: 'until', until: '2027-01-31' };
  assert.match(repeatRule(r, monday, true, 'outOfOffice')[0], /UNTIL=\d{8}T\d{6}Z$/);
  assert.match(repeatRule(r, monday, true, 'workingLocation')[0], /UNTIL=20270131$/);
});

test('a last day before the first day, or an empty number, is a problem', () => {
  const r = { ...NO_REPEAT, kind: 'daily', end: 'until' };
  assert.equal(repeatProblem(r, monday), null);
  assert.equal(repeatProblem({ ...r, until: '2026-12-21' }, monday), null);
  assert.equal(repeatProblem({ ...r, until: '2026-12-20' }, monday), 'until');
  assert.equal(repeatProblem({ ...r, kind: 'none', until: '2026-12-20' }, monday), null);
  assert.equal(repeatProblem({ ...r, every: '' }, monday), 'every');
  assert.equal(repeatProblem({ ...r, end: 'count', count: '' }, monday), 'count');
  assert.deepEqual([typedNumber('2', 99), typedNumber('', 99), typedNumber('0', 99), typedNumber('-3', 99), typedNumber('1200', 730)], [2, '', '', 3, 730]);
});

// Tuesday 22 December 2026 is the month's fourth Tuesday, not its last; 29 December is the fifth and last.
const tuesday = new Date(2026, 11, 22, 14);
const rule = (patch, start = tuesday) => repeatRule({ ...NO_REPEAT, ...patch }, start, false)[0];

test('every two weeks, a number of times, and a month by its weekday', () => {
  assert.equal(rule({ kind: 'weekly', every: 2 }), 'RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=TU');
  assert.equal(rule({ kind: 'daily', every: 3, end: 'count', count: 5 }), 'RRULE:FREQ=DAILY;INTERVAL=3;COUNT=5');
  assert.equal(rule({ kind: 'monthly', by: 'nth' }), 'RRULE:FREQ=MONTHLY;BYDAY=4TU');
  assert.equal(rule({ kind: 'monthly', by: 'last' }, new Date(2026, 11, 29)), 'RRULE:FREQ=MONTHLY;BYDAY=-1TU');
});

test('a month offers only the ways its start allows; a moved start keeps the nearest one', () => {
  assert.deepEqual(monthChoices(tuesday), ['day', 'nth']);
  assert.deepEqual(monthChoices(new Date(2026, 11, 29)), ['day', 'last']);
  // 23 February 2027 is both the fourth and the last Tuesday.
  assert.deepEqual(monthChoices(new Date(2027, 1, 23)), ['day', 'nth', 'last']);
  assert.equal(monthBy({ by: 'nth' }, new Date(2026, 11, 29)), 'last');
  assert.equal(monthBy({ by: 'last' }, new Date(2026, 11, 8)), 'nth');
});

test('choosing a last day starts a while after the event', () => {
  const until = (kind, start = tuesday) => withEnd({ ...NO_REPEAT, kind }, start, 'until').until;
  assert.deepEqual([until('daily'), until('weekly'), until('monthly'), until('yearly')], ['2027-01-22', '2027-03-22', '2027-12-22', '2031-12-22']);
  assert.equal(until('daily', new Date(2027, 0, 31)), '2027-02-28');
});

test('a rule reads back as it was written', () => {
  for (const patch of [
    { kind: 'daily' },
    { kind: 'weekly', every: 2, days: [2, 5] },
    { kind: 'monthly', by: 'nth', end: 'count', count: 6 },
    { kind: 'monthly', every: 3 },
    { kind: 'yearly', end: 'until', until: '2030-12-22' },
  ]) {
    const repeat = { ...NO_REPEAT, ...patch };
    assert.deepEqual(readRepeat(repeatRule(repeat, tuesday, false), tuesday), repeat);
  }
  assert.equal(readRepeat(null, tuesday), NO_REPEAT);
  // Google's own way to write the 22nd; the week's first day stays.
  assert.equal(readRepeat(['RRULE:FREQ=MONTHLY;BYMONTHDAY=22'], tuesday).by, 'day');
  assert.equal(rule(readRepeat(['RRULE:FREQ=WEEKLY;WKST=SU;INTERVAL=2;BYDAY=TU'], tuesday)), 'RRULE:FREQ=WEEKLY;INTERVAL=2;WKST=SU;BYDAY=TU');
});

test('a rule the form has no choice for is another one, and stays the same', () => {
  for (const lines of [['RRULE:FREQ=HOURLY'], ['RRULE:FREQ=MONTHLY;BYDAY=TU;BYSETPOS=1'], ['RRULE:FREQ=MONTHLY;BYMONTHDAY=1,15'], ['RRULE:FREQ=DAILY', 'RRULE:FREQ=WEEKLY'], ['RRULE:FREQ=DAILY', 'RDATE:20270101'], ['RRULE:FREQ=MONTHLY;BYDAY=1MO']]) {
    const repeat = readRepeat(lines, tuesday);
    assert.equal(repeat.kind, 'other', lines[0]);
    assert.equal(sameRepeat(repeat, repeat, tuesday), true);
    assert.equal(sameRepeat(repeat, { ...repeat, kind: 'daily' }, tuesday), false);
  }
});

test('a last moment before that day\'s occurrence means the day before', () => {
  // How "this and following" ends a series: one second before the occurrence of 12 January.
  const end = new Date(2027, 0, 12, 13, 59, 59);
  assert.equal(readRepeat([`RRULE:FREQ=WEEKLY;UNTIL=${utc(end)}`], tuesday).until, '2027-01-11');
  assert.equal(readRepeat([`RRULE:FREQ=WEEKLY;UNTIL=${utc(new Date(2027, 0, 12, 14))}`], tuesday).until, '2027-01-12');
});

test('the first day a rule falls on', () => {
  const on = (patch, from = monday) => firstOn({ ...NO_REPEAT, ...patch }, from, tuesday).toDateString();
  assert.equal(on({ kind: 'daily' }), monday.toDateString());
  assert.equal(on({ kind: 'weekly', days: [5] }), tuesday.toDateString());
  assert.equal(on({ kind: 'monthly' }, new Date(2026, 9, 27)), new Date(2026, 10, 22).toDateString());
  assert.equal(on({ kind: 'monthly', by: 'nth' }, new Date(2026, 9, 28)), new Date(2026, 10, 24).toDateString());
  assert.equal(on({ kind: 'yearly' }, new Date(2026, 11, 23)), new Date(2027, 11, 22).toDateString());
});

const series = { id: 's', start: new Date(2026, 10, 3, 14), end: new Date(2026, 10, 3, 15), allDay: false, timeZone: null, recurrence: ['RRULE:FREQ=WEEKLY;BYDAY=TU;COUNT=10', 'EXDATE:20261110T130000Z'] };
const occurrence = { id: 's_1', recurringEventId: 's', start: tuesday, end: new Date(2026, 11, 22, 15), originalStart: tuesday };

test('another rule for a series starts on its first own day and keeps the days left out', () => {
  const at = withRepeat(series, series, { ...NO_REPEAT, kind: 'monthly', by: 'nth' }, tuesday, false);
  assert.equal(at.start.toDateString(), new Date(2026, 10, 24).toDateString());
  assert.equal(at.end - at.start, 3600000);
  assert.deepEqual(at.recurrence, ['RRULE:FREQ=MONTHLY;BYDAY=4TU', 'EXDATE:20261110T130000Z']);
  assert.equal(withRepeat(series, series, NO_REPEAT, tuesday, false).recurrence, null);
});

test('the form shows the series\' rule, moved along with a changed start', () => {
  assert.deepEqual(seriesRepeat(series, occurrence, tuesday, false).value, { ...NO_REPEAT, kind: 'weekly', days: [2], end: 'count', count: 10 });
  const moved = seriesRepeat(series, occurrence, new Date(2026, 11, 24, 9), false);
  assert.deepEqual([moved.value.days, moved.start], [[4], new Date(2026, 11, 24, 9)]);
});

test('this and following gets what is left of an unchanged number of times', () => {
  const repeat = { ...NO_REPEAT, kind: 'weekly', every: 2, days: [2], end: 'count', count: 10 };
  assert.equal(followingRepeat(series, occurrence, repeat, ['RRULE:FREQ=WEEKLY;BYDAY=TU;COUNT=3']).count, 3);
  assert.equal(followingRepeat(series, occurrence, { ...repeat, count: 4 }, ['RRULE:FREQ=WEEKLY;BYDAY=TU;COUNT=3']).count, 4);
});

test('the id Google gives an occurrence', () => {
  assert.equal(instanceId('s', new Date(Date.UTC(2026, 11, 22, 13)), false), 's_20261222T130000Z');
  assert.equal(instanceId('s', tuesday, true), 's_20261222');
});

test('undoing a new repeating event takes every occurrence away', () => {
  const made = { calId: 'a', id: 's' };
  const events = [made, { calId: 'a', id: 's_1', recurringEventId: 's' }, { calId: 'a', id: 'x' }, { calId: 'b', id: 's' }];
  assert.deepEqual(withoutCreated(events, made).map((e) => `${e.calId}|${e.id}`), ['a|x', 'b|s']);
});
