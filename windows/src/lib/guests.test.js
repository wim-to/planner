import { test } from 'node:test';
import assert from 'node:assert/strict';
import { addGuests, canEditGuests, guestsChanged, guestsOf, isEmail, knownGuests, mergeAttendees, removeGuest, suggestGuests } from './guests.js';

test('guests: plausible e-mail addresses only', () => {
  assert.equal(isEmail('an@voorbeeld.be'), true);
  assert.equal(isEmail(' an.peeters+x@mail.co.uk '), true);
  assert.equal(isEmail('an@voorbeeld'), false);
  assert.equal(isEmail('an voorbeeld.be'), false);
  assert.equal(isEmail('@voorbeeld.be'), false);
  assert.equal(isEmail(''), false);
});

test('guests: add splits on commas and spaces, skips duplicates and your own address, keeps invalid text', () => {
  const known = [{ email: 'piet@x.be', name: 'Piet Janssens' }];
  const { list, rest } = addGuests([{ email: 'An@x.be', name: '' }], 'an@x.be, piet@x.be; ik@x.be nope, Jan Peeters <jan@x.be>', { own: ['IK@x.be'], known });
  assert.deepEqual(list, [{ email: 'An@x.be', name: '' }, { email: 'jan@x.be', name: 'Jan Peeters' }, { email: 'piet@x.be', name: 'Piet Janssens' }]);
  assert.equal(rest, 'nope');
  assert.deepEqual(removeGuest(list, 'PIET@x.be').map((g) => g.email), ['An@x.be', 'jan@x.be']);
});

test('guests: changed only when the set of addresses differs', () => {
  assert.equal(guestsChanged([{ email: 'a@x.be' }], [{ email: 'A@x.be' }]), false);
  assert.equal(guestsChanged([], [{ email: 'a@x.be' }]), true);
  assert.equal(guestsChanged([{ email: 'a@x.be' }, { email: 'b@x.be' }], [{ email: 'a@x.be' }]), true);
  assert.equal(guestsChanged([], []), false);
});

test('guests: editable for a new event, as organizer, or without guests; not for an invitation', () => {
  assert.equal(canEditGuests({ isNew: true }), true);
  assert.equal(canEditGuests({ organizerSelf: true, hasGuests: true }), true);
  assert.equal(canEditGuests({ organizerSelf: false, hasGuests: false }), true);
  assert.equal(canEditGuests({ organizerSelf: false, hasGuests: true }), false);
});

test('guests: the form list leaves out you and rooms', () => {
  const attendees = [{ email: 'ik@x.be', self: true }, { email: 'zaal@resource.calendar.google.com', resource: true }, { email: 'a@x.be', displayName: 'An' }];
  assert.deepEqual(guestsOf(attendees), [{ email: 'a@x.be', name: 'An' }]);
});

test('guests: suggestions from loaded events, once each, name or address, starts first', () => {
  const events = [
    { attendees: [{ email: 'ik@x.be', self: true }, { email: 'bart@x.be' }, { email: 'an.peeters@x.be', displayName: 'An Peeters' }] },
    { attendees: [{ email: 'BART@x.be', displayName: 'Bart Maes' }, { email: 'room@r.be', resource: true }, { email: 'jan@anvers.be', displayName: 'Jan' }] },
  ];
  const known = knownGuests(events);
  assert.deepEqual(known, [{ email: 'bart@x.be', name: 'Bart Maes' }, { email: 'an.peeters@x.be', name: 'An Peeters' }, { email: 'jan@anvers.be', name: 'Jan' }]);
  assert.deepEqual(suggestGuests(known, 'an').map((g) => g.email), ['an.peeters@x.be', 'jan@anvers.be']);
  assert.deepEqual(suggestGuests(known, 'peet').map((g) => g.email), ['an.peeters@x.be']);
  assert.deepEqual(suggestGuests(known, 'maes', { exclude: [{ email: 'Bart@x.be' }] }), []);
  assert.deepEqual(suggestGuests(known, ' '), []);
  assert.equal(suggestGuests(known, 'x', { limit: 1 }).length, 1);
});

test('guests: attendees keep existing entries untouched, add new ones as email and name', () => {
  const raw = [
    { email: 'ik@x.be', self: true, organizer: true, responseStatus: 'accepted' },
    { email: 'a@x.be', responseStatus: 'accepted', displayName: 'An', comment: 'ok' },
    { email: 'b@x.be', responseStatus: 'declined' },
    { email: 'room@r.be', resource: true, responseStatus: 'accepted' },
  ];
  assert.deepEqual(mergeAttendees(raw, [{ email: 'A@x.be', name: 'Other' }, { email: 'c@x.be', name: 'Cas' }, { email: 'd@x.be', name: '' }]), [
    raw[0],
    raw[1],
    raw[3],
    { email: 'c@x.be', displayName: 'Cas' },
    { email: 'd@x.be' },
  ]);
  assert.deepEqual(mergeAttendees(undefined, [{ email: 'c@x.be' }]), [{ email: 'c@x.be' }]);
  assert.deepEqual(mergeAttendees(raw, []), [raw[0], raw[3]]);
});

test('guests: only what the form changed is written, on the list as Google has it now', () => {
  const g = (email, more) => ({ email, responseStatus: 'accepted', ...more });
  const emails = (list) => list.map((x) => x.email);
  const before = [g('a@x.be'), g('b@x.be')];
  // c added elsewhere, b taken out elsewhere; here a goes and d comes.
  assert.deepEqual(emails(mergeAttendees([g('a@x.be'), g('c@x.be')], [{ email: 'b@x.be' }, { email: 'd@x.be' }], before)), ['c@x.be', 'd@x.be']);
  // Made optional elsewhere stays optional; made optional here is written.
  assert.deepEqual(mergeAttendees([g('a@x.be', { optional: true }), g('b@x.be')], [{ email: 'a@x.be' }, { email: 'b@x.be', optional: true }], before).map((x) => !!x.optional), [true, true]);
});
