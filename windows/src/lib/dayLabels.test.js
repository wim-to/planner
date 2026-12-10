import test from 'node:test';
import assert from 'node:assert/strict';
import { compactByDefault, compactOn, isHolidays, labelGroups, labelKind, pastDay, withCompact } from './dayLabels.js';
import { dayBlocks, scheduleDays } from './planning.js';

const HOL = 'nl.be#holiday@group.v.calendar.google.com';
const BDAY = 'me@x.be#birthdays';
const d0 = new Date(2026, 11, 22);
const d1 = new Date(2026, 11, 23);
const at = (d, h) => new Date(2026, 11, d, h);
const base = { title: '', description: '', hasGuests: false, allDay: false };
const all = () => true;

test('compact by default: Google holiday calendars and birthdays, else the user chooses', () => {
  assert.equal(isHolidays(HOL), true);
  assert.equal(isHolidays('me@x.be'), false);
  assert.equal(compactByDefault(HOL), true);
  assert.equal(compactByDefault(BDAY), true);
  assert.equal(compactByDefault('feestdagen@import.calendar.google.com'), false);
  assert.equal(compactOn({ cal: {} }, HOL), true);
  assert.equal(compactOn({ cal: { [HOL]: { compact: false } } }, HOL), false);
  assert.equal(compactOn({ cal: { abo: { compact: true } } }, 'abo'), true);
  assert.equal(compactOn(undefined, 'abo'), false);
});

test('label kinds: working location always, away only for the whole day, all-day of a compact calendar', () => {
  assert.equal(labelKind({ ...base, eventType: 'workingLocation', start: at(22, 9), end: at(22, 12) }, d0, d1, all), 'location');
  assert.equal(labelKind({ ...base, eventType: 'outOfOffice', start: d0, end: d1, allDay: true }, d0, d1, all), 'away');
  // A week away: every whole day it covers.
  assert.equal(labelKind({ ...base, eventType: 'outOfOffice', start: at(21, 0), end: at(26, 0) }, d0, d1, all), 'away');
  // Some hours away stays a striped block.
  assert.equal(labelKind({ ...base, eventType: 'outOfOffice', start: at(22, 13), end: at(22, 17) }, d0, d1, all), null);
  assert.equal(labelKind({ ...base, calId: BDAY, allDay: true, start: d0, end: d1 }, d0, d1, compactByDefault), 'birthday');
  assert.equal(labelKind({ ...base, calId: HOL, allDay: true, start: d0, end: d1 }, d0, d1, compactByDefault), 'holiday');
  // A subscribed calendar the user switched on counts as holidays; a timed event of it stays a block.
  const abo = (id) => id === 'abo';
  assert.equal(labelKind({ ...base, calId: 'abo', allDay: true, start: d0, end: d1 }, d0, d1, abo), 'holiday');
  assert.equal(labelKind({ ...base, calId: 'abo', start: at(22, 9), end: at(22, 10) }, d0, d1, abo), null);
  assert.equal(labelKind({ ...base, calId: 'work', allDay: true, start: d0, end: d1 }, d0, d1, abo), null);
  assert.equal(labelKind({ ...base, calId: HOL, allDay: true, start: d0, end: d1 }, d0, d1, undefined), null);
});

test('groups: holiday, place, away, then all birthdays under one icon; a holiday from two calendars once', () => {
  const l = (kind, title, extra = {}) => ({ kind, event: { title, ...extra } });
  const groups = labelGroups([l('birthday', 'Jan'), l('away', ''), l('holiday', 'Kerstmis'), l('birthday', 'Lisa'), l('holiday', 'Kerstmis'), l('location', '', { place: 'office' })]);
  assert.deepEqual(groups.map((g) => [g.kind, g.items.length]), [['holiday', 1], ['location', 1], ['away', 1], ['birthday', 2]]);
  // Two different holidays on one day share one flag (Wim, 2026-12-09).
  assert.deepEqual(labelGroups([l('holiday', 'Kerstvakantie'), l('holiday', 'Kerstmis')]).map((g) => g.items.length), [2]);
  // Out of office shares one plane too; the same one from two calendars stays twice (each opens its
  // own event); working locations stay apart.
  const more = [l('away', 'Verlof'), l('away', 'Verlof'), l('away', 'Reis'), l('location', 'Thuis'), l('location', 'Kantoor')];
  assert.deepEqual(labelGroups(more).map((g) => [g.kind, g.items.length]), [['location', 1], ['location', 1], ['away', 3]]);
});

test('dayBlocks puts labels on the day line, not in the all-day row; Planning shows a day with only labels', () => {
  const events = [
    { ...base, id: 'b', calId: BDAY, title: 'Jan', allDay: true, start: d0, end: d1 },
    { ...base, id: 'h', calId: HOL, title: 'Kerstmis', allDay: true, start: at(25, 0), end: at(26, 0) },
    { ...base, id: 'm', calId: 'work', title: 'Team', start: at(22, 9), end: at(22, 10) },
    { ...base, id: 'v', calId: 'work', title: 'Vakantie', allDay: true, start: d0, end: d1 },
  ];
  const data = { events, tasks: [], meetings: {}, loadedRange: { from: at(1, 0), to: at(31, 0) }, projects: [], compact: compactByDefault };
  const day = dayBlocks({ day: d0, ...data });
  assert.deepEqual(day.labels.map((b) => b.kind), ['birthday']);
  assert.deepEqual(day.allDay.map((b) => b.event.title), ['Vakantie']);
  assert.deepEqual(day.timed.map((b) => b.event.title), ['Team']);
  const list = scheduleDays({ days: [d0, at(24, 0), at(25, 0)], today: d0, ...data });
  assert.deepEqual(list.map((x) => [x.day.getDate(), x.items.length, x.labels.length]), [[22, 2, 1], [25, 0, 1]]);
});

test('withCompact keeps the choice only where it differs from the default', () => {
  assert.deepEqual(withCompact({ on: true, color: null }, 'abo', true), { on: true, color: null, compact: true });
  assert.deepEqual(withCompact({ on: true, color: null, compact: true }, 'abo', false), { on: true, color: null });
  assert.deepEqual(withCompact({ on: true, color: null }, HOL, false), { on: true, color: null, compact: false });
  assert.deepEqual(withCompact({ on: true, color: '#33B679', compact: false }, HOL, true), { on: true, color: '#33B679' });
  assert.deepEqual(withCompact(undefined, 'abo', true), { on: true, color: null, compact: true });
});

test('a day before today is over, today and later are not', () => {
  const now = new Date(2026, 11, 10, 8, 30);
  assert.equal(pastDay(new Date(2026, 11, 9, 23, 59), now), true);
  assert.equal(pastDay(new Date(2026, 11, 10), now), false);
  assert.equal(pastDay(new Date(2026, 11, 11), now), false);
  // Across a year: 31 December is over on 1 January.
  assert.equal(pastDay(new Date(2026, 11, 31), new Date(2027, 0, 1, 0, 1)), true);
});
