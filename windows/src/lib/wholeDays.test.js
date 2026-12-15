import { test } from 'node:test';
import assert from 'node:assert/strict';
import { asDates, fromGoogle, toGoogleRaw } from './google.js';
import { isWholeDays } from './dates.js';
import { eventCopyBody } from './calendars.js';

// Times in the computer's zone, so midnight is midnight wherever the test runs.
const at = (y, m, d, h = 0, min = 0) => new Date(y, m - 1, d, h, min);
const iso = (d) => d.toISOString();
const timed = (start, end) => ({ id: 't', summary: 'Trip', start: { dateTime: iso(start) }, end: { dateTime: iso(end) } });

test('0:00 to 0:00 counts as whole days, any other times do not', () => {
  assert.equal(isWholeDays(at(2026, 12, 8), at(2026, 12, 9)), true);
  assert.equal(isWholeDays(at(2026, 12, 8), at(2026, 12, 11)), true);
  assert.equal(isWholeDays(at(2026, 12, 8), at(2026, 12, 8)), false);
  assert.equal(isWholeDays(at(2026, 12, 8, 0, 0), at(2026, 12, 8, 23, 59)), false);
  assert.equal(isWholeDays(at(2026, 12, 8, 9), at(2026, 12, 9)), false);
  assert.equal(isWholeDays(at(2026, 12, 8), at(2026, 12, 9, 0, 30)), false);
});

test('a timed event from midnight to midnight is shown as all-day over its days', () => {
  const ev = fromGoogle(timed(at(2026, 12, 8), at(2026, 12, 11)), 'cal');
  assert.equal(ev.allDay, true);
  assert.equal(ev.timedAllDay, true);
  assert.deepEqual([ev.start, ev.end], [at(2026, 12, 8), at(2026, 12, 11)]);
  const meeting = fromGoogle(timed(at(2026, 12, 8, 10), at(2026, 12, 8, 11)), 'cal');
  assert.equal(meeting.allDay, false);
  assert.equal(meeting.timedAllDay, false);
  const holiday = fromGoogle({ id: 'h', start: { date: '2026-12-08' }, end: { date: '2026-12-09' } }, 'cal');
  assert.equal(holiday.allDay, true);
  assert.equal(holiday.timedAllDay, false);
});

test('Google keeps its times: what Planner writes for it stays timed', () => {
  const ev = fromGoogle(timed(at(2026, 12, 8), at(2026, 12, 9)), 'cal');
  assert.equal(asDates(ev), false);
  assert.equal(asDates(ev, true), false);
  assert.ok(toGoogleRaw(ev).start.dateTime);
  assert.equal(toGoogleRaw(ev).start.date, undefined);
  assert.ok(eventCopyBody(ev).start.dateTime);
  // The answer to an offline change reads back the same.
  assert.deepEqual(fromGoogle(toGoogleRaw(ev), 'cal'), ev);
  // A real all-day event and a timed one switched to all-day are written as dates.
  const holiday = fromGoogle({ id: 'h', start: { date: '2026-12-08' }, end: { date: '2026-12-09' } }, 'cal');
  assert.equal(asDates(holiday), true);
  const meeting = fromGoogle(timed(at(2026, 12, 8, 10), at(2026, 12, 8, 11)), 'cal');
  assert.equal(asDates(meeting, true), true);
});
