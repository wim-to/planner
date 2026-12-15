import { test } from 'node:test';
import assert from 'node:assert/strict';
import { busyOnly, calendarAcct, calendarsByAccount, eventCopyBody, sameGoogleAccount, transferMode, groupCalendars, mergeAccountCalendars, moveItem, orderCalendars, withBusyTitles, withCalOrder } from './calendars.js';

const cals = [
  { id: 'ik@x.be', accessRole: 'owner' },
  { id: 'an@x.be', accessRole: 'writer' },
  { id: 'feest@x.be', accessRole: 'reader' },
  { id: 'jo@x.be', accessRole: 'freeBusyReader' },
  { id: 'team@group.calendar.google.com', accessRole: 'owner' },
];

test('own calendars first, shared and subscribed ones after, order kept', () => {
  const { mine, other } = groupCalendars(cals);
  assert.deepEqual(mine.map((c) => c.id), ['ik@x.be', 'team@group.calendar.google.com']);
  assert.deepEqual(other.map((c) => c.id), ['an@x.be', 'feest@x.be', 'jo@x.be']);
});

test('only a free/busy calendar is busy-only', () => {
  assert.deepEqual(cals.map(busyOnly), [false, false, false, true, false]);
  assert.equal(busyOnly(undefined), false);
});

test('events of a busy-only calendar get the busy title, others keep theirs', () => {
  const events = [
    { id: '1', calId: 'jo@x.be', title: '' },
    { id: '2', calId: 'an@x.be', title: '' },
    { id: '3', calId: 'jo@x.be', title: 'Lunch' },
  ];
  const out = withBusyTitles(events, cals, 'Bezet');
  assert.equal(out[0].title, 'Bezet');
  assert.equal(out[0].busyOnly, true);
  assert.equal(out[1].title, '');
  assert.equal(out[2].title, 'Lunch');
  assert.equal(withBusyTitles(events, cals.slice(0, 2), 'Bezet'), events);
});

test('a calendar in several accounts takes its colour from the account that owns it', () => {
  const merged = mergeAccountCalendars([
    { acct: 'main', calendars: [{ id: 'ik@x.be', color: '#111111', primary: true, accessRole: 'owner' }, { id: 'thuis@x.be', color: '#222222', accessRole: 'writer' }] },
    { acct: 'a0123456789', calendars: [{ id: 'thuis@x.be', color: '#333333', primary: true, accessRole: 'owner' }, { id: 'ik@x.be', color: '#444444' }] },
  ]);
  assert.deepEqual(
    merged.map((c) => [c.id, c.acct, c.color]),
    [
      ['ik@x.be', 'main', '#111111'],
      ['thuis@x.be', 'a0123456789', '#333333'],
    ],
  );
});

test('a calendar shared with several accounts goes with its owner, in its first place', () => {
  const merged = mergeAccountCalendars([
    { acct: 'main', calendars: [{ id: 'ik@x.be', primary: true, accessRole: 'owner' }, { id: 'team@x.be', accessRole: 'reader', color: '#555555' }] },
    { acct: 'a0123456789', calendars: [{ id: 'werk@y.be', primary: true, accessRole: 'owner' }, { id: 'team@x.be', accessRole: 'owner' }] },
  ]);
  assert.deepEqual(merged.map((c) => c.id), ['ik@x.be', 'team@x.be', 'werk@y.be']);
  const team = merged.find((c) => c.id === 'team@x.be');
  assert.equal(team.acct, 'a0123456789');
  assert.equal(team.accessRole, 'owner');
  assert.equal(team.color, '#555555');
  assert.deepEqual(calendarsByAccount(merged, [{ acct: 'main', main: true }, { acct: 'a0123456789' }]).map((g) => [g.acct, g.calendars.map((c) => c.id)]), [
    ['main', ['ik@x.be']],
    ['a0123456789', ['team@x.be', 'werk@y.be']],
  ]);
});

test('several Google accounts: a calendar goes with the first account that lists it, main first', () => {
  const merged = mergeAccountCalendars([
    { acct: 'main', calendars: [{ id: 'ik@x.be' }, { id: 'team@x.be' }] },
    { acct: 'a0123456789', calendars: [{ id: 'team@x.be' }, { id: 'werk@y.be' }] },
  ]);
  assert.deepEqual(
    merged.map((c) => [c.id, c.acct]),
    [
      ['ik@x.be', 'main'],
      ['team@x.be', 'main'],
      ['werk@y.be', 'a0123456789'],
    ],
  );
  assert.equal(calendarAcct(merged, 'werk@y.be'), 'a0123456789');
  assert.equal(calendarAcct(merged, 'unknown@x.be'), 'main');
  const groups = calendarsByAccount([...merged, { id: 'oud@z.be', acct: 'a9999999999' }], [
    { acct: 'main', name: 'ik@x.be', main: true },
    { acct: 'a0123456789', name: 'werk@y.be' },
    { acct: 'a1111111111', name: 'leeg@y.be' },
  ]);
  assert.deepEqual(
    groups.map((g) => [g.acct, g.calendars.map((c) => c.id)]),
    [
      ['main', ['ik@x.be', 'team@x.be', 'oud@z.be']],
      ['a0123456789', ['werk@y.be']],
    ],
  );
  assert.equal(calendarsByAccount([{ id: 'a' }]).length, 1, 'without accounts: one group');
});

test('an event moves inside one Google account and is copied only to another account', () => {
  const cals = [{ id: 'ik@x.be', acct: 'main' }, { id: 'planner@x.be', acct: 'main' }, { id: 'werk@y.be', acct: 'a0123456789' }, { id: 'oud@x.be' }];
  assert.equal(sameGoogleAccount(cals, 'ik@x.be', 'planner@x.be'), true);
  assert.equal(transferMode(cals, 'ik@x.be', 'planner@x.be'), 'move');
  assert.equal(transferMode(cals, 'werk@y.be', 'planner@x.be'), 'copy');
  assert.equal(transferMode(cals, 'planner@x.be', 'werk@y.be'), 'copy');
  assert.equal(transferMode(cals, 'oud@x.be', 'planner@x.be'), 'move', 'a calendar without an account is the main account\'s');
});

test('a copied event keeps every field Planner can write', () => {
  const ev = {
    id: 'e1',
    calId: 'werk@y.be',
    title: 'Overleg',
    description: 'Agenda',
    location: 'Zaal 2',
    start: new Date(2026, 11, 3, 10, 0),
    end: new Date(2026, 11, 3, 11, 0),
    allDay: false,
    rawAttendees: [{ email: 'an@x.be', responseStatus: 'accepted' }],
    reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 10 }] },
    colorId: '7',
    visibility: 'private',
    transparency: 'transparent',
    conferenceData: { conferenceId: 'abc-defg-hij', entryPoints: [{ entryPointType: 'video', uri: 'https://meet.google.com/abc-defg-hij' }] },
  };
  const body = eventCopyBody(ev);
  assert.deepEqual(Object.keys(body).sort(), ['attendees', 'colorId', 'conferenceData', 'description', 'end', 'location', 'reminders', 'start', 'summary', 'transparency', 'visibility']);
  assert.equal(body.summary, 'Overleg');
  assert.equal(new Date(body.start.dateTime).getTime(), ev.start.getTime());
  assert.deepEqual(body.attendees, ev.rawAttendees);
  assert.deepEqual(body.reminders, ev.reminders);
  assert.deepEqual(body.conferenceData, ev.conferenceData);
  assert.equal('id' in body, false, 'the copy gets an id of its own');
  // A bare event: only what it has.
  const bare = eventCopyBody({ title: '', start: new Date(2026, 11, 3), end: new Date(2026, 11, 4), allDay: true, rawAttendees: [], colorId: null, visibility: 'default', conferenceData: null });
  assert.deepEqual(bare, { summary: '', start: { date: '2026-12-03' }, end: { date: '2026-12-04' } });
});

test('a calendar both accounts may manage goes with the account Google names as its owner (#172)', () => {
  // Shared with "make changes and manage sharing": both listings have owner access; the calendar
  // list gives the real owner as dataOwner.
  const lists = [
    { acct: 'main', calendars: [{ id: 'ik@werk.be', primary: true, accessRole: 'owner' }, { id: 'savoie@group', accessRole: 'owner', dataOwner: 'Ik@Gmail.com', color: '#111111' }, { id: 'team@group', accessRole: 'owner', dataOwner: 'ik@werk.be' }] },
    { acct: 'a1', calendars: [{ id: 'ik@gmail.com', primary: true, accessRole: 'owner' }, { id: 'savoie@group', accessRole: 'owner', dataOwner: 'ik@gmail.com', color: '#222222' }, { id: 'team@group', accessRole: 'owner', dataOwner: 'ik@werk.be' }] },
  ];
  const merged = mergeAccountCalendars(lists);
  const savoie = merged.find((c) => c.id === 'savoie@group');
  assert.equal(savoie.acct, 'a1');
  assert.equal(savoie.color, '#222222');
  // It keeps its place in the list; a calendar the main account owns stays there.
  assert.deepEqual(merged.map((c) => c.id).slice(0, 3), ['ik@werk.be', 'savoie@group', 'team@group']);
  assert.equal(merged.find((c) => c.id === 'team@group').acct, 'main');
});

test('the user order puts the listed calendars first, the rest after with your own first', () => {
  const cals = [{ id: 'sub', accessRole: 'reader' }, { id: 'me', accessRole: 'owner' }, { id: 'team', accessRole: 'owner' }, { id: 'new', accessRole: 'owner' }];
  assert.deepEqual(orderCalendars(cals).map((c) => c.id), ['me', 'team', 'new', 'sub'], 'no order: own first');
  assert.deepEqual(orderCalendars(cals, ['sub', 'team', 'gone']).map((c) => c.id), ['sub', 'team', 'me', 'new']);
  assert.deepEqual(withCalOrder({ x: 1 }, ['a', 'b']), { x: 1, calOrder: ['a', 'b'] });
});

test('calendars per account follow the user order inside each account', () => {
  const cals = [{ id: 'a', acct: 'main', accessRole: 'owner' }, { id: 'b', acct: 'x', accessRole: 'owner' }, { id: 'c', acct: 'main', accessRole: 'owner' }];
  const groups = calendarsByAccount(cals, [{ acct: 'main', main: true }, { acct: 'x' }], ['b', 'c', 'a']);
  assert.deepEqual(groups.map((g) => [g.acct, g.calendars.map((c) => c.id)]), [['main', ['c', 'a']], ['x', ['b']]]);
  assert.deepEqual(calendarsByAccount(cals, [{ acct: 'main', main: true }])[0].calendars.map((c) => c.id), ['a', 'b', 'c'], 'without an order: as given');
});

test('moving an item in a list', () => {
  assert.deepEqual(moveItem(['a', 'b', 'c'], 0, 2), ['b', 'c', 'a']);
  assert.deepEqual(moveItem(['a', 'b', 'c'], 2, 1), ['a', 'c', 'b']);
  assert.deepEqual(moveItem(['a', 'b'], 1, 5), ['a', 'b']);
});
