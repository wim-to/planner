import test from 'node:test';
import assert from 'node:assert/strict';
import { compactPreview, iconSlots, iconsThatFit, calIcon, compactByDefault, compactEntries, compactOn, entryRank, hasTypes, iconsShown, isHolidays, labelGroups, labelKind, pastDay, typeOn, withCompact, withIcon, withOrder, withType, typeCalendars } from './dayLabels.js';
import { dayBlocks, scheduleDays } from './planning.js';

const HOL = 'nl.be#holiday@group.v.calendar.google.com';
const BDAY = 'me@x.be#birthdays';
const d0 = new Date(2026, 11, 22);
const d1 = new Date(2026, 11, 23);
const at = (d, h) => new Date(2026, 11, d, h);
const base = { title: '', description: '', hasGuests: false, allDay: false };
const all = () => true;
// Compact as by default: Google's holidays and birthdays, out of office and working location on.
const byDefault = (id, type) => (type ? true : compactByDefault(id));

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

test('label kinds: out of office for the whole day and working location when on, all-day of a compact calendar', () => {
  assert.equal(labelKind({ ...base, eventType: 'workingLocation', start: at(22, 9), end: at(22, 12) }, d0, d1, all), 'location');
  assert.equal(labelKind({ ...base, eventType: 'outOfOffice', start: d0, end: d1, allDay: true }, d0, d1, all), 'away');
  // A week away: every whole day it covers.
  assert.equal(labelKind({ ...base, eventType: 'outOfOffice', start: at(21, 0), end: at(26, 0) }, d0, d1, all), 'away');
  // Some hours away stays a striped block.
  assert.equal(labelKind({ ...base, eventType: 'outOfOffice', start: at(22, 13), end: at(22, 17) }, d0, d1, all), null);
  // Switched off on their calendar's page: an ordinary block (Wim, 2026-12-10).
  const noTypes = (id, type) => !type;
  assert.equal(labelKind({ ...base, eventType: 'outOfOffice', start: d0, end: d1, allDay: true }, d0, d1, noTypes), null);
  assert.equal(labelKind({ ...base, eventType: 'workingLocation', start: d0, end: d1, allDay: true }, d0, d1, noTypes), null);
  assert.equal(labelKind({ ...base, calId: BDAY, allDay: true, start: d0, end: d1 }, d0, d1, byDefault), 'calendar');
  assert.equal(labelKind({ ...base, calId: HOL, allDay: true, start: d0, end: d1 }, d0, d1, byDefault), 'calendar');
  // A subscribed calendar the user switched on; a timed event of it stays a block.
  const abo = (id) => id === 'abo';
  assert.equal(labelKind({ ...base, calId: 'abo', allDay: true, start: d0, end: d1 }, d0, d1, abo), 'calendar');
  assert.equal(labelKind({ ...base, calId: 'abo', start: at(22, 9), end: at(22, 10) }, d0, d1, abo), null);
  assert.equal(labelKind({ ...base, calId: 'work', allDay: true, start: d0, end: d1 }, d0, d1, abo), null);
  // Without the settings: the defaults (holiday calendars and every type compact).
  assert.equal(labelKind({ ...base, calId: HOL, allDay: true, start: d0, end: d1 }, d0, d1), 'calendar');
  assert.equal(labelKind({ ...base, calId: 'work', allDay: true, start: d0, end: d1 }, d0, d1), null);
});

test('groups: one per entry of the Compact list, in its order; nothing merges across calendars', () => {
  const l = (kind, calId, title) => ({ kind, event: { calId, title } });
  const labels = [l('calendar', BDAY, 'Jan'), l('away', 'me@x.be', ''), l('calendar', HOL, 'Kerstmis'), l('calendar', BDAY, 'Lisa'), l('calendar', 'be#holiday@group.v.calendar.google.com', 'Kerstmis'), l('location', 'me@x.be', ''), l('away', 'you@y.be', '')];
  // Without an order of the user's: birthdays, holidays, out of office, other, working location.
  const groups = labelGroups(labels, entryRank({}));
  assert.deepEqual(groups.map((g) => [g.key, g.items.length]), [
    [BDAY, 2],
    [HOL, 1],
    ['be#holiday@group.v.calendar.google.com', 1],
    ['me@x.be::away', 1],
    ['you@y.be::away', 1],
    ['me@x.be::location', 1],
  ]);
  // The user's order wins; entries it doesn't name yet follow.
  const order = labelGroups(labels, entryRank({ compactOrder: ['me@x.be::location', HOL] }));
  assert.deepEqual(order.slice(0, 3).map((g) => g.key), ['me@x.be::location', HOL, BDAY]);
});

test('icons: all when they fit, else the first and +n in the last place; none of +n where it does not fit', () => {
  assert.deepEqual(iconsShown(3, 5), { shown: 3, rest: 0 });
  assert.deepEqual(iconsShown(5, 5), { shown: 5, rest: 0 });
  // More than the places: all places hold icons, the rest hides behind the dot (Wim, 2026-12-12).
  assert.deepEqual(iconsShown(6, 5), { shown: 5, rest: 1 });
  assert.deepEqual(iconsShown(4, 2), { shown: 2, rest: 2 });
  assert.deepEqual(iconsShown(3, Infinity), { shown: 3, rest: 0 });
});

test('the Compact list: compact calendars and the types of shown person calendars, in order', () => {
  const cals = [
    { id: 'me@x.be', name: 'Werk', primary: true },
    { id: 'team@group.calendar.google.com', name: 'Team' },
    { id: BDAY, name: 'Verjaardagen', birthdays: true },
    { id: HOL, name: 'Feestdagen' },
    { id: 'col@x.be', name: 'Collega' },
  ];
  assert.equal(hasTypes(cals[0]), true);
  assert.equal(hasTypes(cals[1]), false);
  assert.equal(hasTypes(cals[2]), false);
  // A colleague's calendar only once its out of office or working location was seen.
  assert.equal(hasTypes(cals[4]), false);
  assert.equal(hasTypes(cals[4], true), true);
  const shown = (id) => id !== 'col@x.be';
  const keys = (s) => compactEntries(s, cals, shown).map((e) => e.key);
  assert.deepEqual(keys({ cal: {} }), [BDAY, HOL, 'me@x.be::away', 'me@x.be::location']);
  // Working location off on Werk's page, Team compact, and the user's own order.
  const s = { cal: { 'me@x.be': { location: false }, 'team@group.calendar.google.com': { compact: true } }, compactOrder: ['team@group.calendar.google.com', 'me@x.be::away'] };
  assert.deepEqual(keys(s), ['team@group.calendar.google.com', 'me@x.be::away', BDAY, HOL]);
  assert.deepEqual(withOrder(s, ['a', 'b']).compactOrder, ['a', 'b']);
  assert.equal(typeOn(s, 'me@x.be', 'location'), false);
  assert.equal(typeOn(s, 'me@x.be', 'away'), true);
});

test('icons per calendar: the user’s choice, else a cake, a flag or a calendar', () => {
  assert.equal(calIcon({}, BDAY), 'cake');
  assert.equal(calIcon({}, HOL), 'flag');
  assert.equal(calIcon({}, 'abo'), 'event');
  assert.equal(calIcon({ cal: { abo: { icon: 'recycle' } } }, 'abo'), 'recycle');
  // An unknown key from a newer app falls back to the default.
  assert.equal(calIcon({ cal: { abo: { icon: 'nope' } } }, 'abo'), 'event');
  assert.deepEqual(withIcon({ on: true, color: null }, 'abo', 'school'), { on: true, color: null, icon: 'school' });
  assert.deepEqual(withIcon({ on: true, color: null, icon: 'school' }, 'abo', 'event'), { on: true, color: null });
  assert.deepEqual(withType({ on: true, color: null }, 'away', false), { on: true, color: null, away: false });
  assert.deepEqual(withType({ on: true, color: null, away: false }, 'away', true), { on: true, color: null });
});

test('dayBlocks puts labels on the day line, not in the all-day row; Planning shows a day with only labels', () => {
  const events = [
    { ...base, id: 'b', calId: BDAY, title: 'Jan', allDay: true, start: d0, end: d1 },
    { ...base, id: 'h', calId: HOL, title: 'Kerstmis', allDay: true, start: at(25, 0), end: at(26, 0) },
    { ...base, id: 'm', calId: 'work', title: 'Team', start: at(22, 9), end: at(22, 10) },
    { ...base, id: 'v', calId: 'work', title: 'Vakantie', allDay: true, start: d0, end: d1 },
  ];
  const data = { events, tasks: [], meetings: {}, loadedRange: { from: at(1, 0), to: at(31, 0) }, projects: [], compact: byDefault };
  const day = dayBlocks({ day: d0, ...data });
  assert.deepEqual(day.labels.map((b) => b.kind), ['calendar']);
  assert.deepEqual(day.allDay.map((b) => b.event.title), ['Vakantie']);
  assert.deepEqual(day.timed.map((b) => b.event.title), ['Team']);
  const list = scheduleDays({ days: [d0, at(24, 0), at(25, 0)], today: d0, ...data });
  assert.deepEqual(list.map((x) => [x.day.getDate(), x.items.length, x.labels.length]), [[22, 2, 1], [24, 0, 0], [25, 0, 1]]);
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

test('event types: only for a Workspace-looking calendar, or once such an event was seen', () => {
  assert.equal(hasTypes({ id: 'wim@gmail.com', primary: true }), false);
  assert.equal(hasTypes({ id: 'jan@googlemail.com', primary: true }), false);
  assert.equal(hasTypes({ id: 'wim@gmail.com', primary: true }, true), true);
  assert.equal(hasTypes({ id: 'wim@firma.be', primary: true }), true);
  const seen = typeCalendars([{ calId: 'x@gmail.com', eventType: 'outOfOffice' }, { calId: 'y', eventType: 'default' }]);
  assert.deepEqual([...seen], ['x@gmail.com']);
  const cals = [{ id: 'me@gmail.com', primary: true }, { id: 'x@gmail.com' }];
  assert.deepEqual(compactEntries({}, cals, () => true, seen).map((e) => e.key), ['x@gmail.com::away', 'x@gmail.com::location']);
});

test('iconSlots: the icons-only line never wraps, as on Android, and shows a dot when icons are hidden', () => {
  // Room for all: all of them, up to max, the rest behind the dot.
  assert.deepEqual(iconSlots(200, 3, 5), { shown: 3, rest: 0 });
  assert.deepEqual(iconSlots(200, 7, 5), { shown: 5, rest: 2 });
  // 14 px icons, 4 px gaps, 4 px dot. A phone's month cell (33 px): 2 icons fit (32), 2 icons and the
  // dot don't (40), so 1 icon and the dot.
  assert.deepEqual(iconSlots(33, 2, 2), { shown: 2, rest: 0 });
  assert.deepEqual(iconSlots(33, 5, 2), { shown: 1, rest: 4 });
  // With the month's small icons (12 px, 2 px apart; Wim, 2026-12-12): two icons and the dot.
  assert.deepEqual(iconSlots(33, 5, 2, { icon: 12, gap: 2 }), { shown: 2, rest: 3 });
  assert.deepEqual(iconSlots(31, 5, 2, { icon: 12, gap: 2 }), { shown: 1, rest: 4 });
  // A phone's narrow week column (45 px, 3 places): 2 icons and the dot.
  assert.deepEqual(iconSlots(45, 5, 3), { shown: 2, rest: 3 });
  assert.deepEqual(iconSlots(40, 5, 3), { shown: 2, rest: 3 });
  assert.deepEqual(iconSlots(39, 5, 3), { shown: 1, rest: 4 });
  // Exactly room for all three without a dot.
  assert.deepEqual(iconSlots(50, 3, 5), { shown: 3, rest: 0 });
  // Not even one icon and the dot: still the first icon and the dot (the dot is never left out).
  assert.deepEqual(iconSlots(16, 3, 5), { shown: 1, rest: 2 });
  assert.deepEqual(iconsThatFit(10, 0), { fit: 0, dot: false });
});

test('compactPreview: the sample day follows the switches', () => {
  assert.deepEqual(compactPreview({ compact: false }), { icons: [], allDay: ['calendar'], timed: [{ kind: 'meeting', hour: 10 }] });
  assert.deepEqual(compactPreview({ compact: true, away: true, location: true }), {
    icons: ['calendar', 'away', 'location'],
    allDay: [],
    timed: [{ kind: 'meeting', hour: 10 }],
  });
  assert.deepEqual(compactPreview({ compact: false, away: false, location: false }), {
    icons: [],
    allDay: ['calendar', 'location'],
    timed: [{ kind: 'meeting', hour: 10 }, { kind: 'away', hour: 11 }],
  });
  assert.deepEqual(compactPreview({ compact: true, away: false, location: true }).timed, [{ kind: 'meeting', hour: 10 }, { kind: 'away', hour: 11 }]);
});

test('a task with only a start late in the evening is not on the next day too (audit 2026-12-23, round 3)', () => {
  const task = (hm) => ({ key: `t${hm}`, src: 'notion', id: hm, title: hm, projectId: 'p', ps: new Date(`2026-12-23T${hm}:00`).toISOString(), pe: null });
  const on = (day, hm) => dayBlocks({ day: new Date(2026, 11, day), tasks: [task(hm)], events: [], entries: [], settings: { projects: [{ id: 'p' }], cal: {} }, planning: { meetings: {} } }).timed.length;
  assert.deepEqual([on(23, '23:15'), on(24, '23:15')], [1, 0]);
  assert.deepEqual([on(23, '23:45'), on(24, '23:45')], [1, 1]);
});
