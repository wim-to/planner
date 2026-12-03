// Google Contacts as guest suggestions: the People API mapping, merging and the client against a fake door.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createContacts, guestsOfPerson, KINDS, MAX_PAGES, mergeGuestLists } from './contacts.js';
import { suggestGuests } from './guests.js';

const SCOPE = { error: { code: 403, message: 'Request had insufficient authentication scopes.', details: [{ reason: 'ACCESS_TOKEN_SCOPE_INSUFFICIENT' }] } };

test('a person gives one guest per address, with the primary name', () => {
  const p = {
    names: [{ displayName: 'Old' }, { displayName: 'An Peeters', metadata: { primary: true } }],
    emailAddresses: [{ value: ' an@werk.be ' }, { value: 'an@thuis.be' }, { value: 'no-at' }, {}],
  };
  assert.deepEqual(guestsOfPerson(p), [
    { email: 'an@werk.be', name: 'An Peeters' },
    { email: 'an@thuis.be', name: 'An Peeters' },
  ]);
  assert.deepEqual(guestsOfPerson({ emailAddresses: [{ value: 'x@y.be' }] }), [{ email: 'x@y.be', name: '' }]);
  assert.deepEqual(guestsOfPerson({}), []);
  assert.deepEqual(guestsOfPerson(null), []);
});

test('merging keeps every address once, case ignored, and fills a missing name', () => {
  const merged = mergeGuestLists([{ email: 'A@b.be', name: '' }], [{ email: 'a@B.be', name: 'An' }, { email: 'c@d.be', name: 'Cis' }], null, [{ email: 'c@d.be', name: 'Other' }]);
  assert.deepEqual(merged, [
    { email: 'A@b.be', name: 'An' },
    { email: 'c@d.be', name: 'Cis' },
  ]);
});

function door(answers) {
  const calls = [];
  const request = async (service, req) => {
    calls.push({ service, ...req });
    const key = req.path + (req.query.pageToken ? `#${req.query.pageToken}` : '');
    const a = answers[key];
    if (typeof a === 'function') return a();
    return a || { status: 404, data: { error: { message: 'Not found' } } };
  };
  return { request, calls };
}

test('contacts, directory and other contacts are read through the contacts door and merged', async () => {
  const { request, calls } = door({
    'people/me/connections': { status: 200, data: { connections: [{ names: [{ displayName: 'An' }], emailAddresses: [{ value: 'an@x.be' }] }], nextPageToken: 'p2' } },
    'people/me/connections#p2': { status: 200, data: { connections: [{ names: [{ displayName: 'Bert' }], emailAddresses: [{ value: 'bert@x.be' }] }] } },
    'people:listDirectoryPeople': { status: 200, data: { people: [{ names: [{ displayName: 'Collega' }], emailAddresses: [{ value: 'col@x.be' }] }] } },
    otherContacts: { status: 200, data: { otherContacts: [{ emailAddresses: [{ value: 'AN@x.be' }] }, { emailAddresses: [{ value: 'mail@shop.be' }] }] } },
  });
  const r = await createContacts(request).load();
  assert.equal(r.reauth, false);
  assert.deepEqual(r.list.map((g) => g.email), ['an@x.be', 'bert@x.be', 'col@x.be', 'mail@shop.be']);
  assert.ok(calls.every((c) => c.service === 'contacts' && !c.method && !c.body));
  const first = calls.find((c) => c.path === 'people/me/connections' && !c.query.pageToken);
  assert.equal(first.query.personFields, 'names,emailAddresses');
  assert.equal(first.query.pageSize, 1000);
  const dir = calls.find((c) => c.path === 'people:listDirectoryPeople');
  assert.deepEqual(dir.query.sources, KINDS[1].query.sources);
  assert.equal(calls.find((c) => c.path === 'otherContacts').query.readMask, 'names,emailAddresses');
});

test('a sign-in without the contacts scopes asks to sign in again; other refusals are left out', async () => {
  const { request } = door({
    'people/me/connections': { status: 403, data: SCOPE },
    'people:listDirectoryPeople': { status: 400, data: { error: { message: 'Must be a G Suite domain user.', status: 'FAILED_PRECONDITION' } } },
    otherContacts: { status: 200, data: { otherContacts: [{ emailAddresses: [{ value: 'a@b.be' }] }] } },
  });
  const r = await createContacts(request).load();
  assert.equal(r.reauth, true);
  assert.deepEqual(r.list, [{ email: 'a@b.be', name: '' }]);

  const personal = door({
    'people/me/connections': { status: 200, data: {} },
    'people:listDirectoryPeople': { status: 403, data: { error: { message: 'The caller does not have permission', status: 'PERMISSION_DENIED' } } },
    otherContacts: { status: 200, data: {} },
  });
  assert.deepEqual(await createContacts(personal.request).load(), { list: [], reauth: false });
});

test('paging stops after MAX_PAGES', async () => {
  let n = 0;
  const request = async (service, req) => {
    if (req.path !== 'otherContacts') return { status: 200, data: {} };
    n++;
    return { status: 200, data: { otherContacts: [{ emailAddresses: [{ value: `p${n}@x.be` }] }], nextPageToken: `t${n}` } };
  };
  const r = await createContacts(request).load();
  assert.equal(n, MAX_PAGES);
  assert.equal(r.list.length, MAX_PAGES);
});

test('contacts show up as suggestions by name or address', () => {
  const known = mergeGuestLists([{ email: 'an@x.be', name: '' }], [{ email: 'an@x.be', name: 'Ann Peeters' }, { email: 'jos@x.be', name: 'Jos Vermeulen' }]);
  assert.deepEqual(suggestGuests(known, 'peet').map((g) => g.email), ['an@x.be']);
  assert.deepEqual(suggestGuests(known, 'jos').map((g) => g.name), ['Jos Vermeulen']);
});
