import { test } from 'node:test';
import assert from 'node:assert/strict';
import { canHoldStatus, isStatus, placeName, statusFixed, statusFromGoogle, statusKind, statusProps, statusTimes } from './statusEvents.js';
import { fromGoogle, toGoogleRaw } from './google.js';
import { dayBlocks, hostsTasks, isSlot, blockMenu } from './planning.js';

test('status kinds: out of office, focus time, working location; other types none', () => {
  assert.equal(statusKind({ eventType: 'outOfOffice' }), 'away');
  assert.equal(statusKind({ eventType: 'focusTime' }), 'focus');
  assert.equal(statusKind({ eventType: 'workingLocation' }), 'location');
  assert.equal(statusKind({ eventType: 'default' }), null);
  assert.equal(isStatus({ eventType: 'birthday' }), false);
});

test('status fields read from Google', () => {
  assert.deepEqual(statusFromGoogle({ eventType: 'outOfOffice', outOfOfficeProperties: { autoDeclineMode: 'declineAllConflictingInvitations', declineMessage: 'Op reis' } }), { autoDecline: true, declineMessage: 'Op reis', declineMode: 'declineAllConflictingInvitations' });
  assert.deepEqual(statusFromGoogle({ eventType: 'focusTime', focusTimeProperties: { autoDeclineMode: 'declineNone' } }), { autoDecline: false, declineMessage: '' });
  assert.deepEqual(statusFromGoogle({ eventType: 'workingLocation', workingLocationProperties: { type: 'homeOffice', homeOffice: {} } }), { place: 'home', placeLabel: '' });
  assert.deepEqual(statusFromGoogle({ eventType: 'workingLocation', workingLocationProperties: { type: 'officeLocation', officeLocation: { label: 'Gent' } } }), { place: 'office', placeLabel: 'Gent' });
  assert.deepEqual(statusFromGoogle({ eventType: 'workingLocation', workingLocationProperties: { customLocation: { label: 'Café' } } }), { place: 'custom', placeLabel: 'Café' });
  assert.deepEqual(statusFromGoogle({ eventType: 'default' }), {});
});

test('status events only on your own primary calendar of a work account', () => {
  assert.equal(canHoldStatus({ id: 'wim@firma.be', primary: true, accessRole: 'owner' }), true);
  assert.equal(canHoldStatus({ id: 'wim@gmail.com', primary: true, accessRole: 'owner' }), false);
  assert.equal(canHoldStatus({ id: 'x@googlemail.com', primary: true, accessRole: 'owner' }), false);
  assert.equal(canHoldStatus({ id: 'team@group.calendar.google.com', primary: false, accessRole: 'owner' }), false);
  assert.equal(canHoldStatus({ id: 'baas@firma.be', primary: true, accessRole: 'writer' }), false);
  assert.equal(canHoldStatus({ id: 'wim@firma.be#birthdays', primary: true, accessRole: 'owner', birthdays: true }), false);
  assert.equal(canHoldStatus(undefined), false);
});

test('the fields Google asks of each status event', () => {
  assert.deepEqual(statusProps('outOfOffice', { autoDecline: true, declineMessage: ' Op reis ' }), { outOfOfficeProperties: { autoDeclineMode: 'declineOnlyNewConflictingInvitations', declineMessage: 'Op reis' } });
  assert.deepEqual(statusProps('focusTime', { autoDecline: false }), { focusTimeProperties: { autoDeclineMode: 'declineNone', chatStatus: 'doNotDisturb' } });
  assert.deepEqual(statusProps('workingLocation', { place: 'home', placeLabel: 'genegeerd' }), { workingLocationProperties: { type: 'homeOffice', homeOffice: {} } });
  assert.deepEqual(statusProps('workingLocation', { place: 'office', placeLabel: ' Gent ' }), { workingLocationProperties: { type: 'officeLocation', officeLocation: { label: 'Gent' } } });
  assert.deepEqual(statusProps('workingLocation', { place: 'custom', placeLabel: '' }), { workingLocationProperties: { type: 'customLocation', customLocation: {} } });
  assert.deepEqual(statusProps('default', {}), {});
  // On an event that exists a text that was emptied is written as empty (audit 2026-12-23).
  assert.deepEqual(statusProps('outOfOffice', {}, true), { outOfOfficeProperties: { autoDeclineMode: 'declineNone', declineMessage: null } });
  assert.deepEqual(statusProps('workingLocation', { place: 'office' }, true), { workingLocationProperties: { type: 'officeLocation', officeLocation: { label: null } } });
  assert.deepEqual(statusFixed('outOfOffice'), { eventType: 'outOfOffice', transparency: 'opaque' });
  assert.deepEqual(statusFixed('workingLocation'), { eventType: 'workingLocation', transparency: 'transparent', visibility: 'public' });
});

test('status times: whole days of out of office are midnight to midnight, a working location one day', () => {
  const start = new Date(2026, 11, 7);
  const end = new Date(2026, 11, 10);
  assert.deepEqual(statusTimes('outOfOffice', { start, end, allDay: true }), { start, end, allDay: false });
  assert.deepEqual(statusTimes('focusTime', { start, end, allDay: true }), { start, end, allDay: false });
  assert.deepEqual(statusTimes('workingLocation', { start, end, allDay: true }), { start, end: new Date(2026, 11, 8), allDay: true });
  const a = new Date(2026, 11, 7, 9);
  const b = new Date(2026, 11, 7, 12);
  assert.deepEqual(statusTimes('outOfOffice', { start: a, end: b, allDay: false }), { start: a, end: b, allDay: false });
});

test('a working location is named after its place', () => {
  const words = { home: 'Thuis', office: 'Kantoor', custom: 'Elders' };
  assert.equal(placeName({ place: 'home', placeLabel: '', title: '' }, words), 'Thuis');
  assert.equal(placeName({ place: 'office', placeLabel: 'Gent', title: 'Office' }, words), 'Gent');
  assert.equal(placeName({ place: 'custom', placeLabel: '', title: '' }, words), 'Elders');
  assert.equal(placeName({ place: 'home', placeLabel: '', title: 'Home' }, words), 'Home');
});

test('fromGoogle and toGoogleRaw keep the status fields', () => {
  const item = { id: 'o', eventType: 'outOfOffice', summary: 'Weg', start: { dateTime: '2026-12-07T00:00:00+01:00' }, end: { dateTime: '2026-12-08T00:00:00+01:00' }, outOfOfficeProperties: { autoDeclineMode: 'declineOnlyNewConflictingInvitations', declineMessage: 'Weg' } };
  const ev = fromGoogle(item, 'wim@firma.be');
  assert.equal(ev.autoDecline, true);
  assert.equal(ev.declineMessage, 'Weg');
  assert.deepEqual(toGoogleRaw(ev).outOfOfficeProperties, item.outOfOfficeProperties);
  const loc = fromGoogle({ id: 'w', eventType: 'workingLocation', start: { date: '2026-12-07' }, end: { date: '2026-12-08' }, workingLocationProperties: { type: 'officeLocation', officeLocation: { label: 'Gent' } } }, 'wim@firma.be');
  assert.equal(loc.place, 'office');
  assert.deepEqual(fromGoogle(toGoogleRaw(loc), 'wim@firma.be').placeLabel, 'Gent');
});

test('calendar blocks: status kinds, a working location on the day line, out of office takes no tasks', () => {
  const day = new Date(2026, 11, 7);
  const at = (h) => new Date(2026, 11, 7, h);
  const base = { calId: 'wim@firma.be', title: '', description: '', allDay: false, hasGuests: false };
  const events = [
    { ...base, id: 'a', eventType: 'outOfOffice', start: at(13), end: at(17) },
    { ...base, id: 'f', eventType: 'focusTime', start: at(9), end: at(11) },
    { ...base, id: 'w', eventType: 'workingLocation', start: at(9), end: at(12) },
  ];
  const { allDay, timed, labels } = dayBlocks({ day, events, tasks: [], meetings: {}, loadedRange: undefined, projects: [{ id: 'p', name: 'Werk', slotCal: 'wim@firma.be' }] });
  assert.deepEqual(allDay, []);
  assert.deepEqual(labels.map((b) => b.kind), ['location']);
  assert.deepEqual(timed.map((b) => b.kind).sort(), ['away', 'focus']);
  // Never a time slot, also in the slot calendar.
  assert.equal(isSlot(events[1], 'wim@firma.be'), false);
  assert.equal(hostsTasks(events[0], null), false);
  assert.equal(hostsTasks(events[1], null), true);
  assert.equal(hostsTasks(events[2], null), false);
  assert.deepEqual(blockMenu({ kind: 'away', allDay: false, writable: true }), []);
  assert.deepEqual(blockMenu({ kind: 'focus', allDay: false, writable: true }), []);
});

test('another change keeps how Google Calendar declines and the chat status', () => {
  const kept = statusFromGoogle({ eventType: 'focusTime', focusTimeProperties: { autoDeclineMode: 'declineAllConflictingInvitations', chatStatus: 'available' } });
  const p = statusProps('focusTime', { ...kept, declineMessage: 'Later' }, true).focusTimeProperties;
  assert.deepEqual(p, { autoDeclineMode: 'declineAllConflictingInvitations', declineMessage: 'Later', chatStatus: 'available' });
  assert.equal(statusProps('focusTime', { ...kept, autoDecline: false }, true).focusTimeProperties.autoDeclineMode, 'declineNone');
});
