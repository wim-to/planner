import { test } from 'node:test';
import assert from 'node:assert/strict';
import { busyOnly, calendarAcct, calendarAddress, calendarsByAccount, groupCalendars, mergeAccountCalendars, withBusyTitles } from './calendars.js';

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

test('the address is found in an e-mail address, a calendar ID or a Google Calendar link', () => {
  assert.equal(calendarAddress('  an@x.be '), 'an@x.be');
  assert.equal(calendarAddress('mailto:an@x.be'), 'an@x.be');
  assert.equal(calendarAddress('abc123@group.calendar.google.com'), 'abc123@group.calendar.google.com');
  const cid = btoa('abc123@group.calendar.google.com').replace(/=+$/, '');
  assert.equal(calendarAddress(`https://calendar.google.com/calendar/u/0?cid=${cid}`), 'abc123@group.calendar.google.com');
  assert.equal(calendarAddress('https://calendar.google.com/calendar/embed?src=an%40x.be&ctz=Europe%2FBrussels'), 'an@x.be');
  assert.equal(calendarAddress('https://calendar.google.com/calendar/u/0?cid=an@x.be'), 'an@x.be');
  assert.equal(calendarAddress('https://example.com/'), null);
  assert.equal(calendarAddress('geen adres'), null);
  assert.equal(calendarAddress(''), null);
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
