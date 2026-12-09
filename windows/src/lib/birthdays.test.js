import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ageOn, birthYearOf, birthdayContact, createBirthYears, titleWithAge, withAges, YEARS_TTL_MS } from './birthdays.js';
import { createGoogle } from './google.js';

test('birthdayContact: only a birthday with a contact', () => {
  assert.equal(birthdayContact({ birthdayProperties: { type: 'birthday', contact: 'people/c123' } }), 'people/c123');
  assert.equal(birthdayContact({ birthdayProperties: { contact: 'people/c123' } }), 'people/c123');
  assert.equal(birthdayContact({ birthdayProperties: { type: 'anniversary', contact: 'people/c123' } }), null);
  assert.equal(birthdayContact({ birthdayProperties: { type: 'birthday' } }), null);
  assert.equal(birthdayContact({ birthdayProperties: { type: 'birthday', contact: '../x' } }), null);
  assert.equal(birthdayContact({}), null);
});

test('birthYearOf: the primary birthday with a year, else any with a year', () => {
  assert.equal(birthYearOf({ birthdays: [{ date: { month: 3, day: 4 } }, { date: { year: 1980, month: 3, day: 4 } }] }), 1980);
  assert.equal(birthYearOf({ birthdays: [{ date: { year: 1970 } }, { metadata: { primary: true }, date: { year: 1981 } }] }), 1981);
  assert.equal(birthYearOf({ birthdays: [{ date: { month: 3, day: 4 } }] }), null);
  assert.equal(birthYearOf({}), null);
});

test('ageOn and titleWithAge', () => {
  assert.equal(ageOn(1984, new Date(2026, 11, 9)), 42);
  assert.equal(ageOn(2026, new Date(2026, 11, 9)), null);
  assert.equal(ageOn(null, new Date(2026, 11, 9)), null);
  assert.equal(titleWithAge('Jan', 42), 'Jan (42)');
  assert.equal(titleWithAge('Jan', null), 'Jan');
});

test('withAges: only events whose contact has a year', () => {
  const start = new Date(2026, 11, 9);
  const out = withAges([
    { title: 'Jan', start, birthdayContact: 'people/c1' },
    { title: 'Els', start, birthdayContact: 'people/c2' },
    { title: 'Piet', start, birthdayContact: null },
  ], new Map([['people/c1', 1984], ['people/c2', null]]));
  assert.deepEqual(out.map((e) => e.title), ['Jan (42)', 'Els', 'Piet']);
});

test('createBirthYears: one batch per account, cached, a failure gives no age', async () => {
  const calls = [];
  let fail = false;
  let now = 0;
  const request = async (service, req) => {
    calls.push({ service, ...req });
    if (fail) return { status: 403, data: {} };
    return { status: 200, data: { responses: req.query.resourceNames.map((n) => ({ requestedResourceName: n, person: { birthdays: n === 'people/c1' ? [{ date: { year: 1984 } }] : [] } })) } };
  };
  const years = createBirthYears(request, () => now);
  const first = await years.years('a1', ['people/c1', 'people/c2', 'people/c1']);
  assert.deepEqual([...first], [['people/c1', 1984], ['people/c2', null]]);
  assert.equal(calls.length, 1);
  assert.equal(calls[0].service, 'contacts');
  assert.equal(calls[0].path, 'people:batchGet');
  assert.equal(calls[0].acct, 'a1');
  assert.deepEqual(calls[0].query, { resourceNames: ['people/c1', 'people/c2'], personFields: 'birthdays' });
  await years.years('a1', ['people/c1']);
  assert.equal(calls.length, 1, 'cached');
  fail = true;
  assert.deepEqual([...(await years.years(undefined, ['people/c1']))], [], 'another account, refused: no age');
  now = YEARS_TTL_MS + 1;
  assert.deepEqual([...(await years.years('a1', ['people/c1']))], [['people/c1', 1984]], 'a failed refresh keeps the year');
});

test('createGoogle: a birthdays calendar shows the age, other calendars ask nothing', async () => {
  const calls = [];
  const birthday = { id: 'b1', eventType: 'birthday', summary: 'Jan', start: { date: '2026-12-09' }, end: { date: '2026-12-10' }, birthdayProperties: { type: 'birthday', contact: 'people/c1' } };
  const request = async (service, req) => {
    calls.push(service);
    if (req.path.endsWith('/b1')) return { status: 200, data: birthday };
    if (service === 'contacts') return { status: 200, data: { responses: [{ requestedResourceName: 'people/c1', person: { birthdays: [{ date: { year: 1984, month: 12, day: 9 } }] } }] } };
    return { status: 200, data: { items: [birthday] } };
  };
  const google = createGoogle(request);
  const [ev] = await google.events('me@x.com#birthdays', new Date(2026, 11, 1), new Date(2026, 11, 31));
  assert.equal(ev.title, 'Jan (42)');
  assert.equal(ev.birthdayContact, 'people/c1');
  assert.equal((await google.event('me@x.com#birthdays', 'b1')).title, 'Jan (42)');
  calls.length = 0;
  await google.events('me@x.com', new Date(2026, 11, 1), new Date(2026, 11, 31));
  assert.deepEqual(calls, ['google']);
});
