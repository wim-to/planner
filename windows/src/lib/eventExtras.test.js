import assert from 'node:assert/strict';
import { test } from 'node:test';
import { DEFAULT_RIGHTS, MAX_ATTACHMENTS, addPicked, callName, canMeet, changeZone, driveLink, fromZone, newMeet, onZone, ownZone, rebaseAttachments, rightsBody, rightsOf, seriesInZone, setRight, showsZone, visibilityOf, zoneOf, zoneOptions } from './eventExtras.js';
import { fromGoogle, calendarFromGoogle, toGoogleRaw } from './google.js';
import { guestsChanged, guestsOf, mergeAttendees, setOptional } from './guests.js';
import { eventRevert } from './undoEdits.js';

const at = (s) => new Date(s);

test('only links to a Google Drive file can be attached', () => {
  const id = '1AbCdEfGhIjKlMnOp';
  assert.equal(driveLink(` https://docs.google.com/document/d/${id}/edit?usp=sharing `).kind, 'document');
  assert.equal(driveLink(`https://docs.google.com/spreadsheets/d/${id}/edit#gid=0`).kind, 'spreadsheet');
  assert.equal(driveLink(`https://docs.google.com/forms/d/e/${id}/viewform`).kind, 'form');
  assert.deepEqual(driveLink(`https://drive.google.com/file/d/${id}/view`), { url: `https://drive.google.com/file/d/${id}/view`, kind: 'file' });
  assert.equal(driveLink(`https://drive.google.com/open?id=${id}`).kind, 'file');
  for (const x of ['', 'report.pdf', 'https://example.com/d/1AbCdEfGhIjKlMnOp', 'https://drive.google.com/drive/my-drive', `http://drive.google.com/file/d/${id}`, `https://drive.google.com.example.com/file/d/${id}`]) assert.equal(driveLink(x), null, x);
});

test('files from the picker are added once, by name, up to what an event takes', () => {
  const own = [{ fileUrl: 'u1', title: 'Own' }];
  assert.deepEqual(addPicked(own, [{ fileUrl: 'u1', title: 'Again', mimeType: 'm' }, { fileUrl: 'u2', title: 'Plan', mimeType: 'm' }, { fileUrl: 'u3', title: '', mimeType: null }], 'File'), [
    { fileUrl: 'u1', title: 'Own' },
    { fileUrl: 'u2', title: 'Plan', mimeType: 'm' },
    { fileUrl: 'u3', title: 'File' },
  ]);
  assert.equal(addPicked(own, Array.from({ length: 40 }, (_, i) => ({ fileUrl: `p${i}`, title: 'x' })), 'File').length, MAX_ATTACHMENTS);
});

test('guest permissions start as Google has them, and changing the event brings the others along', () => {
  assert.deepEqual(rightsOf({}), DEFAULT_RIGHTS);
  assert.deepEqual(rightsOf({ guestsCanModify: true, guestsCanInviteOthers: false, guestsCanSeeOtherGuests: false }), { modify: true, invite: false, see: false });
  assert.deepEqual(rightsBody({ modify: false, invite: false, see: true }), { guestsCanModify: false, guestsCanInviteOthers: false, guestsCanSeeOtherGuests: true });
  assert.deepEqual(setRight({ modify: false, invite: false, see: false }, 'modify', true), { modify: true, invite: true, see: true });
  assert.deepEqual(setRight({ modify: true, invite: true, see: true }, 'invite', false), { modify: false, invite: false, see: true });
});

test('an optional guest is written, kept and counts as a change', () => {
  const raw = [{ email: 'me@x.com', self: true }, { email: 'a@x.com', responseStatus: 'accepted' }, { email: 'b@x.com', optional: true }];
  const list = guestsOf(raw);
  assert.deepEqual(list.map((g) => !!g.optional), [false, true]);
  assert.equal(guestsChanged(list, guestsOf(raw)), false);
  const next = setOptional(setOptional(list, 'A@x.com', true), 'b@x.com', false);
  assert.equal(guestsChanged(list, next), true);
  assert.deepEqual(mergeAttendees(raw, [...next, { email: 'c@x.com', name: '', optional: true }]), [raw[0], { ...raw[1], optional: true }, { email: 'b@x.com', optional: false }, { email: 'c@x.com', optional: true }]);
});

test('visibility, Meet and what a calendar allows', () => {
  assert.deepEqual(['public', 'confidential', undefined].map((visibility) => visibilityOf({ visibility })), ['public', 'private', 'default']);
  assert.equal(newMeet('r1').createRequest.conferenceSolutionKey.type, 'hangoutsMeet');
  assert.notEqual(newMeet().createRequest.requestId, newMeet().createRequest.requestId);
  assert.equal(callName({ conferenceData: { conferenceSolution: { name: 'Zoom Meeting' } } }), 'Zoom Meeting');
  assert.equal(callName(null), 'Google Meet');
  const cal = (types) => calendarFromGoogle({ id: 'c', ...(types ? { conferenceProperties: { allowedConferenceSolutionTypes: types } } : {}) });
  assert.deepEqual([cal(['hangoutsMeet']), cal(['eventHangout']), cal()].map(canMeet), [true, false, true]);
});

test('an event is shown and typed on the clock of its own zone; another zone keeps the clock times', () => {
  const value = { start: at('2026-12-22T15:00:00Z'), end: at('2026-12-22T16:30:00Z'), allDay: false };
  const shown = onZone(value, 'America/New_York');
  assert.deepEqual([shown.start.getHours(), shown.end.getHours(), shown.end.getMinutes()], [10, 11, 30]);
  assert.deepEqual(fromZone(shown, 'America/New_York'), value);
  assert.equal(changeZone(value, 'America/New_York', 'Asia/Tokyo').start.toISOString(), '2026-12-22T01:00:00.000Z');
  assert.equal(onZone(value, ownZone()), value);
  const day = { ...value, allDay: true };
  assert.equal(onZone(day, 'Asia/Tokyo'), day);
  assert.equal(zoneOf({ timeZone: 'Nowhere/Land' }), ownZone());
});

test('the time zone shows when its clock differs from here, or while the event is changed', () => {
  const value = { start: at('2026-12-22T09:00:00Z'), end: at('2026-12-22T10:00:00Z'), allDay: false };
  const far = ownZone() === 'Asia/Kathmandu' ? 'Asia/Tokyo' : 'Asia/Kathmandu';
  assert.equal(showsZone(value, far, false), true);
  assert.equal(showsZone(value, ownZone(), false), false);
  assert.equal(showsZone(value, ownZone(), true), true);
  assert.equal(showsZone({ ...value, allDay: true }, far, true), false);
  assert.equal(showsZone(value, null, true), false);
});

test('a series in another zone keeps its clock times on both sides of a clock change, and its last moment', () => {
  const body = { start: { dateTime: '2026-10-05T10:00:00+02:00', timeZone: 'Europe/Brussels' }, end: { dateTime: '2026-10-05T11:00:00+02:00', timeZone: 'Europe/Brussels' } };
  const out = seriesInZone(body, 'Europe/Brussels', 'America/New_York', ['RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261214T225959Z', 'EXDATE:X']);
  assert.deepEqual([out.start, out.end.dateTime], [{ dateTime: '2026-10-05T14:00:00.000Z', timeZone: 'America/New_York' }, '2026-10-05T15:00:00.000Z']);
  assert.deepEqual(out.recurrence, ['RRULE:FREQ=WEEKLY;BYDAY=MO;UNTIL=20261215T045959Z', 'EXDATE:X']);
  assert.deepEqual(seriesInZone({ start: { date: '2026-10-05' } }, 'Europe/Brussels', 'Asia/Tokyo'), { start: { date: '2026-10-05' } });
});

test('the list of zones starts with this device and holds the event\'s own', () => {
  const list = zoneOptions(at('2026-07-01T12:00:00Z'), 'Etc/GMT+5');
  assert.equal(list[0][0], ownZone());
  assert.equal(new Set(list.map(([z]) => z)).size, list.length);
  assert.ok(list.some(([z]) => z === 'Etc/GMT+5'));
  assert.equal(list.find(([z]) => z === 'America/New_York')[1], 'New York (GMT-4)');
});

test('the extra options survive a round trip, and undo puts them back', () => {
  const item = { id: 'e', start: { dateTime: '2026-12-22T10:00:00Z', timeZone: 'Asia/Tokyo' }, end: { dateTime: '2026-12-22T11:00:00Z' }, guestsCanModify: true, attachments: [{ fileUrl: 'https://drive.google.com/file/d/1', title: 'Plan' }], conferenceData: { conferenceId: 'x' } };
  const ev = fromGoogle(item, 'c');
  const raw = toGoogleRaw(ev);
  assert.deepEqual([raw.guestsCanModify, raw.attachments, raw.conferenceData], [true, item.attachments, item.conferenceData]);
  assert.deepEqual(eventRevert(ev, { zone: 'Europe/Paris', visibility: 'private', conferenceData: null, guestRights: DEFAULT_RIGHTS, attachments: [] }), {
    zone: 'Asia/Tokyo', visibility: 'default', conferenceData: item.conferenceData, guestRights: { modify: true, invite: true, see: true }, attachments: item.attachments,
  });
});

test('files added or taken out here go on the files the event has now', () => {
  const f = (...n) => n.map((x) => ({ fileUrl: x, title: x }));
  assert.deepEqual(rebaseAttachments(f('a'), f('a', 'c'), f('a', 'b')), f('a', 'b', 'c'));
  assert.deepEqual(rebaseAttachments(f('a', 'b'), f('b'), f('a', 'b', 'c')), f('b', 'c'));
  assert.deepEqual(rebaseAttachments(f('a', 'b'), f('a', 'b', 'c'), f('b', 'c')), f('b', 'c'));
  assert.deepEqual(rebaseAttachments(undefined, f('a'), undefined), f('a'));
});
