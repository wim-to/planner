import { test } from 'node:test';
import assert from 'node:assert/strict';
import { clockText, clockTyped, datePlaceholder, dayTyped, dayText, formatDate, formatShortDate, formatTime, hourLabel, parseClock, parseDay, plannedWhen, stepClock } from './format.js';

const d = new Date(2026, 10, 9, 14, 5);

test('dates in the three formats of Time Tracker; an unknown one is DD/MM/YYYY', () => {
  assert.equal(formatDate(d), '09/11/2026');
  assert.equal(formatDate(d, 'MM/DD/YYYY'), '11/09/2026');
  assert.equal(formatDate(d, 'YYYY-MM-DD'), '2026-11-09');
  assert.equal(formatDate(d, 'nonsense'), '09/11/2026');
  assert.equal(formatDate(null), '');
});

test('times as 24h or 12h (midnight and noon as 12)', () => {
  assert.equal(formatTime(d), '14:05');
  assert.equal(formatTime(d, '12h'), '02:05 PM');
  assert.equal(formatTime(new Date(2026, 0, 1, 0, 30), '12h'), '12:30 AM');
  assert.equal(formatTime(new Date(2026, 0, 1, 12, 0), '12h'), '12:00 PM');
});

test('hour lines in the calendar', () => {
  assert.equal(hourLabel(9), '09:00');
  assert.equal(hourLabel(13, '12h'), '1 PM');
  assert.equal(hourLabel(12, '12h'), '12 PM');
  assert.equal(hourLabel(24, '12h'), '12 AM');
});

test('formatShortDate: weekday, day and month in the chosen order, the year only for another year', () => {
  const now = new Date(2026, 10, 25, 10, 30);
  const d = new Date(2026, 10, 24, 14, 0);
  assert.equal(formatShortDate(d, 'DD/MM/YYYY', 'nl-BE', now), 'di 24/11');
  assert.equal(formatShortDate(d, 'MM/DD/YYYY', 'en-GB', now), 'Tue 11/24');
  assert.equal(formatShortDate(d, 'YYYY-MM-DD', 'nl-BE', now), 'di 11-24');
  assert.equal(formatShortDate(new Date(2025, 11, 31), 'DD/MM/YYYY', 'nl-BE', now), 'wo 31/12/2025');
  assert.equal(formatShortDate(new Date(2025, 11, 31), 'YYYY-MM-DD', 'en-GB', now), 'Wed 2025-12-31');
  assert.equal(formatShortDate(null), '');
});

test('dayText: a day in the chosen date format', () => {
  assert.equal(dayText('2026-12-04'), '04/12/2026');
  assert.equal(dayText('2026-12-04', 'MM/DD/YYYY'), '12/04/2026');
  assert.equal(dayText('2026-12-04', 'YYYY-MM-DD'), '2026-12-04');
  assert.equal(dayText(''), '');
  assert.equal(dayText('4 December'), '');
  assert.equal(datePlaceholder('MM/DD/YYYY'), 'MM/DD/YYYY');
  assert.equal(datePlaceholder('something else'), 'DD/MM/YYYY');
});

test('parseDay: typed dates are read in the order of the date format', () => {
  const now = new Date(2026, 11, 4);
  assert.equal(parseDay('04/12/2026', 'DD/MM/YYYY', now), '2026-12-04');
  assert.equal(parseDay('4-12-26', 'DD/MM/YYYY', now), '2026-12-04');
  assert.equal(parseDay('4.12', 'DD/MM/YYYY', now), '2026-12-04');
  assert.equal(parseDay('12/04/2026', 'MM/DD/YYYY', now), '2026-12-04');
  assert.equal(parseDay('12/4', 'MM/DD/YYYY', now), '2026-12-04');
  assert.equal(parseDay('2026-12-04', 'YYYY-MM-DD', now), '2026-12-04');
  assert.equal(parseDay('12-04', 'YYYY-MM-DD', now), '2026-12-04');
  assert.equal(parseDay('  ', 'DD/MM/YYYY', now), '');
});

test('parseDay: what is not a real day is refused', () => {
  const now = new Date(2026, 11, 4);
  assert.equal(parseDay('31/02/2026', 'DD/MM/YYYY', now), null);
  assert.equal(parseDay('13/13/2026', 'MM/DD/YYYY', now), null);
  assert.equal(parseDay('04/12/202', 'DD/MM/YYYY', now), null);
  assert.equal(parseDay('tomorrow', 'DD/MM/YYYY', now), null);
  assert.equal(parseDay('4', 'DD/MM/YYYY', now), null);
  assert.equal(parseDay('29/02/2028', 'DD/MM/YYYY', now), '2028-02-29');
});

test('clockText: a time in the chosen time format', () => {
  assert.equal(clockText('14:05'), '14:05');
  assert.equal(clockText('14:05', '12h'), '02:05 PM');
  assert.equal(clockText('00:30', '12h'), '12:30 AM');
  assert.equal(clockText('9:00'), '09:00');
  assert.equal(clockText(''), '');
});

test('parseClock: typed times in either format', () => {
  assert.equal(parseClock('9'), '09:00');
  assert.equal(parseClock('930'), '09:30');
  assert.equal(parseClock('1430'), '14:30');
  assert.equal(parseClock('9:30'), '09:30');
  assert.equal(parseClock('9.30'), '09:30');
  assert.equal(parseClock('9u30'), '09:30');
  assert.equal(parseClock('14h'), '14:00');
  assert.equal(parseClock('02:05 PM'), '14:05');
  assert.equal(parseClock('12 am'), '00:00');
  assert.equal(parseClock('12pm'), '12:00');
  assert.equal(parseClock('9p'), '21:00');
  assert.equal(parseClock(''), '');
});

test('parseClock: what is not a time is refused', () => {
  assert.equal(parseClock('24:00'), null);
  assert.equal(parseClock('9:75'), null);
  assert.equal(parseClock('13 pm'), null);
  assert.equal(parseClock('noon'), null);
  assert.equal(parseClock('9:3'), null);
});

test('stepClock: the arrow keys move to the next step and stay within the day', () => {
  assert.equal(stepClock('09:00', 15), '09:15');
  assert.equal(stepClock('09:07', 15), '09:15');
  assert.equal(stepClock('09:07', -15), '09:00');
  assert.equal(stepClock('09:00', -15), '08:45');
  assert.equal(stepClock('23:50', 15), '23:59');
  assert.equal(stepClock('00:05', -15), '00:00');
  assert.equal(stepClock('', 15), '');
});

test('a date or time being typed is only used once it is finished', () => {
  assert.equal(dayTyped('', 'DD/MM/YYYY'), true);
  assert.equal(dayTyped('4/12/2026', 'DD/MM/YYYY'), true);
  assert.equal(dayTyped('4/12/20', 'DD/MM/YYYY'), false);
  assert.equal(dayTyped('2026-12-1', 'YYYY-MM-DD'), false);
  assert.equal(dayTyped('2026-12-15', 'YYYY-MM-DD'), true);
  assert.equal(clockTyped('02:30', '12h'), false);
  assert.equal(clockTyped('02:30 PM', '12h'), true);
  assert.equal(clockTyped('14:30', '24h'), true);
  assert.equal(clockTyped('14:3', '24h'), false);
});

test('a planned task\'s toast names its day, start and end; a whole day only its day', () => {
  const a = new Date(2026, 11, 18, 10, 30);
  const b = new Date(2026, 11, 18, 11, 30);
  assert.equal(plannedWhen(a, b, false, 'nl-BE'), 'vr 18 dec 10:30–11:30');
  assert.equal(plannedWhen(a, null, false, 'nl-BE'), 'vr 18 dec 10:30');
  assert.equal(plannedWhen(a, b, true, 'nl-BE'), 'vr 18 dec');
});

test('parseDay: without a year, this one unless that is far off', () => {
  assert.equal(parseDay('2/1', 'DD/MM/YYYY', new Date(2026, 11, 23)), '2027-01-02');
  assert.equal(parseDay('30/12', 'DD/MM/YYYY', new Date(2027, 0, 3)), '2026-12-30');
  assert.equal(parseDay('20/12', 'DD/MM/YYYY', new Date(2026, 11, 23)), '2026-12-20');
  assert.equal(parseDay('1/12', 'DD/MM/YYYY', new Date(2026, 4, 15)), '2026-12-01');
  assert.equal(parseDay('24/12', 'DD/MM/YYYY', new Date(2026, 1, 1)), '2026-12-24');
  assert.equal(parseDay('5/6', 'DD/MM/YYYY', new Date(2026, 11, 23)), '2026-06-05');
  assert.equal(parseDay('29/2', 'DD/MM/YYYY', new Date(2027, 11, 23)), '2028-02-29');
  assert.equal(parseDay('31/2', 'DD/MM/YYYY', new Date(2026, 11, 23)), null);
});
