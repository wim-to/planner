import { test } from 'node:test';
import assert from 'node:assert/strict';
import { formatDate, formatShortDate, formatTime, hourLabel } from './format.js';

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
