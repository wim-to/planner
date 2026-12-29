import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ASK_TIMES, accountTimes, askAgain, cleanToken, createGtaskTimesClient, deadlineAccess, errorKey, googleEntry, googleOnlyTasks, googleTimeWritable, nextTimesState, planAccess, startOnly, testCounts, timesAccounts, timesEmailOf, timesIndex, withGoogleTime, withoutTimes } from './gtasktimes.js';

test('cleanToken accepts the cookie as copied from the browser', () => {
  assert.equal(cleanToken('  oauth2_4/abc  '), 'oauth2_4/abc');
  assert.equal(cleanToken('oauth_token=oauth2_4/abc'), 'oauth2_4/abc');
  assert.equal(cleanToken('"oauth2_4/a\nbc"'), 'oauth2_4/abc');
  assert.equal(cleanToken(null), '');
});

test('the client calls the server routes and keeps the error code', async () => {
  const seen = [];
  const answers = [{ status: 200, data: { lists: 1 } }, { status: 422, data: { error: 'refused', google: 'BadAuthentication' } }, { status: 200, data: { connected: false } }, { status: 200, data: {} }, { status: 200, data: { time: '20:00' } }, { status: 200, data: { deadline: '2026-12-24' } }];
  const client = createGtaskTimesClient(async (service, req) => (seen.push([service, req]), answers.shift()));
  assert.deepEqual(await client.connect(' a@b.c ', 'oauth_token=x'), { lists: 1 });
  await assert.rejects(client.connect('a@b.c', 'y'), (e) => e.code === 'refused' && e.google === 'BadAuthentication' && e.status === 422);
  assert.deepEqual(await client.tasks(), { connected: false });
  await client.disconnect('x@gmail.com');
  assert.deepEqual(await client.setTime('id1', '2026-12-06', '20:00', 'Europe/Brussels'), { time: '20:00' });
  assert.deepEqual(await client.setDeadline('id1', '2026-12-24', 'Europe/Brussels'), { deadline: '2026-12-24' });
  answers.push({ status: 200, data: { done: true, version: 5 } }, { status: 200, data: { done: false } });
  assert.equal((await client.setDone('id1', true, 'a@b.c')).version, 5);
  await client.setDone('id1', false, 'a@b.c', 5);
  assert.deepEqual(seen.splice(6).map(([, r]) => [r.method, r.path, r.body]), [
    ['PUT', 'done', { id: 'id1', done: true, email: 'a@b.c' }],
    ['PUT', 'done', { id: 'id1', done: false, email: 'a@b.c', version: 5 }],
  ]);
  assert.deepEqual(seen.map(([s, r]) => [s, r.method, r.path]), [
    ['gtasktimes', 'POST', 'connect'],
    ['gtasktimes', 'POST', 'connect'],
    ['gtasktimes', 'GET', 'tasks'],
    ['gtasktimes', 'DELETE', 'connect'],
    ['gtasktimes', 'PUT', 'time'],
    ['gtasktimes', 'PUT', 'deadline'],
  ]);
  assert.deepEqual(seen[5][1].body, { id: 'id1', date: '2026-12-24', tz: 'Europe/Brussels' });
  assert.deepEqual(seen[4][1].body, { id: 'id1', date: '2026-12-06', time: '20:00', tz: 'Europe/Brussels' });
  assert.deepEqual(seen[0][1].body, { email: 'a@b.c', token: 'x', lists: [] });
  assert.deepEqual(seen[3][1].query, { email: 'x@gmail.com' });
});

test('errorKey names every server answer', () => {
  assert.equal(errorKey({ code: 'refused' }), 'gtt.errRefused');
  assert.equal(errorKey({ code: 'other_account' }), 'gtt.errOtherAccount');
  assert.equal(errorKey({ status: 410 }), 'gtt.errExpired');
  assert.equal(errorKey({ code: 'unreachable' }), 'gtt.errUnreachable');
  assert.equal(errorKey({ code: 'invalid_request' }), 'gtt.errInvalid');
  assert.equal(errorKey({ code: 'unknown_outcome' }), 'gtt.errUnknown');
  assert.equal(errorKey({ code: 'series_changed' }), 'gtt.errSeries');
  assert.equal(errorKey(new Error('x')), 'gtt.errOther');
});

test('accountTimes: each Google account sees its own connection, tasks and expiry', () => {
  const state = {
    connected: true,
    accounts: [{ email: 'wim@gmail.com' }, { email: 'old@x.be', error: 'refused', google: 'Sync HTTP 500' }],
    tasks: { a: { email: 'wim@gmail.com', time: '10:00' }, b: { email: 'WIM@gmail.com' }, c: { email: 'old@x.be', recurring: true } },
    expiredEmails: ['gone@x.be'],
  };
  assert.deepEqual(accountTimes(state, 'Wim@gmail.com'), { connected: true, email: 'wim@gmail.com', expired: false, error: null, counts: { tasks: 2, timed: 1, recurring: 0 } });
  assert.deepEqual(accountTimes(state, 'old@x.be').error, { code: 'refused', google: 'Sync HTTP 500' });
  assert.equal(accountTimes(state, 'gone@x.be').expired, true);
  assert.equal(accountTimes(state, 'work@x.be').connected, false);
  // The main account's page also shows a connection that matches no Google account.
  assert.equal(accountTimes(state, 'work@x.be', ['work@x.be', 'wim@gmail.com']).email, 'old@x.be');
  // An answer from before connections were per account: one `email`, tasks without one.
  const legacy = { connected: true, email: 'wim@gmail.com', tasks: { a: { time: '09:00' } } };
  assert.deepEqual(accountTimes(legacy, 'wim@gmail.com').counts, { tasks: 1, timed: 1, recurring: 0 });
  assert.equal(accountTimes(null, 'wim@gmail.com').connected, false);
});

test('timesEmailOf: a new task gets a deadline and a time only in a list of a connected account', () => {
  const list = [{ acct: 'main', name: 'me@x.be', main: true }, { acct: 'g2', name: 'work@x.be' }];
  const one = { connected: true, accounts: [{ email: 'Work@x.be' }], tasks: {} };
  assert.equal(timesEmailOf(one, list, 'g2'), 'Work@x.be');
  assert.equal(timesEmailOf(one, list, 'main'), null);
  assert.equal(timesEmailOf(one, list, 'gone'), null);
  assert.equal(timesEmailOf({ connected: false }, list, 'g2'), null);
  assert.equal(timesEmailOf(null, list, 'g2'), null);
  // The main sign-in without an address: its primary calendar's.
  assert.equal(timesEmailOf(one, [{ acct: 'main', main: true }, { acct: 'g2', name: 'other@x.be' }], 'main', 'work@x.be'), 'Work@x.be');
});

test('nextTimesState: expired accounts are remembered until connected again', () => {
  const one = nextTimesState(null, { connected: true, accounts: [{ email: 'a@x.be', expired: true }, { email: 'b@x.be' }], tasks: {} });
  assert.deepEqual(one.expiredEmails, ['a@x.be']);
  assert.deepEqual(timesAccounts(one), [{ email: 'b@x.be' }]);
  const two = nextTimesState(one, { connected: true, accounts: [{ email: 'b@x.be' }], tasks: {} });
  assert.deepEqual(two.expiredEmails, ['a@x.be']);
  const three = nextTimesState(two, { connected: true, accounts: [{ email: 'A@x.be' }, { email: 'b@x.be' }], tasks: {} });
  assert.deepEqual(three.expiredEmails, []);
  const gone = nextTimesState(three, null, { status: 410, expired: null });
  assert.deepEqual(gone, { connected: false, expired: true, expiredEmails: ['A@x.be', 'b@x.be'] });
  const err = { status: 502 };
  assert.equal(nextTimesState(three, null, err).error, err);
  assert.equal(nextTimesState(three, null, err).connected, true);
});

const AT = (y, m, d, h, mi) => Math.round(new Date(y, m - 1, d, h, mi).getTime() / 1000);
const TIMES = {
  pub1: { raw: 'r1', title: 'Bellen', date: '2026-12-05', time: '14:30', at: AT(2026, 12, 5, 14, 30), recurring: false, deadline: '2026-12-09' },
  nodate: { raw: 'n1', title: 'Ooit', date: null, time: null, at: null, recurring: false, deadline: '2026-12-20' },
  occ1: { raw: 'o1', title: 'Afval', date: '2026-12-06', time: '20:00', at: AT(2026, 12, 6, 20, 0), recurring: true, series: 'S' },
  occ2: { raw: 'o2', title: 'Afval', date: '2026-12-13', time: '20:00', at: AT(2026, 12, 13, 20, 0), recurring: true, series: 'S' },
  done: { raw: 'd1', title: 'Klaar', date: '2026-12-01', time: '08:00', at: 1, done: true },
};

test('googleEntry: by id (either form, any day), else by title and day', () => {
  const index = timesIndex(TIMES);
  assert.equal(googleEntry(index, { src: 'gtasks', id: 'pub1', title: 'x' }, '2026-12-05').time, '14:30');
  assert.equal(googleEntry(index, { src: 'gtasks', id: 'r1', title: 'x' }, '2026-12-05').time, '14:30');
  assert.equal(googleEntry(index, { src: 'gtasks', id: 'api-id', title: 'Afval' }, '2026-12-13').raw, 'o2');
  assert.equal(googleEntry(index, { src: 'gtasks', id: 'api-id', title: 'Afval' }, null), null);
  assert.equal(googleEntry(index, { src: 'gtasks', id: 'n1', title: 'Ooit' }, null).deadline, '2026-12-20');
  assert.equal(googleEntry(index, { src: 'gtasks', id: 'd1', title: 'Klaar' }, '2026-12-01'), null);
  assert.equal(googleEntry(index, { src: 'clickup', id: 'pub1' }, '2026-12-05'), null);
});

test('withGoogleTime: Google\'s time goes to the planning (an hour long), Google\'s deadline to the deadline', () => {
  const index = timesIndex(TIMES);
  const task = { src: 'gtasks', id: 'api', title: 'Afval', planWhere: 'service', serviceDate: '2026-12-06', ps: '2026-12-06', pe: null, deadline: null };
  const planned = withGoogleTime(task, index);
  assert.equal(new Date(planned.ps).getTime(), new Date(2026, 11, 6, 20, 0).getTime());
  assert.equal((new Date(planned.pe) - new Date(planned.ps)) / 60000, 60);
  assert.equal(planned.gRecurring, true);
  assert.equal(planned.gTime, '20:00');
  assert.equal(planned.deadline, null);
  const once = withGoogleTime({ src: 'gtasks', id: 'pub1', title: 'Bellen', planWhere: 'service', serviceDate: '2026-12-05', ps: '2026-12-05', pe: null }, index);
  assert.equal(new Date(once.ps).getTime(), new Date(2026, 11, 5, 14, 30).getTime());
  assert.equal(once.deadline, '2026-12-09');
  assert.equal(once.gRecurring, false);
  // Applied again, the same.
  assert.deepEqual(withGoogleTime(once, index), once);
  // No date in Google: the deadline still comes through; the planning stays empty.
  const undated = withGoogleTime({ src: 'gtasks', id: 'n1', title: 'Ooit', planWhere: 'service', serviceDate: null, ps: null, pe: null }, index);
  assert.equal(undated.deadline, '2026-12-20');
  assert.equal(undated.ps, null);
  // Planner's day differs from Google's (just moved): the deadline, but not Google's old time.
  const moved = withGoogleTime({ src: 'gtasks', id: 'pub1', title: 'Bellen', planWhere: 'service', serviceDate: '2026-12-07', ps: '2026-12-07', pe: null }, index);
  assert.equal(moved.ps, '2026-12-07');
  assert.equal(moved.deadline, '2026-12-09');
  // The Tasks API's deadline stays when the sync service has none for the task.
  const fromApi = withGoogleTime({ src: 'gtasks', id: 'api', title: 'Afval', planWhere: 'service', serviceDate: '2026-12-06', ps: '2026-12-06', pe: null, deadline: '2026-12-18', gDeadline: '2026-12-18' }, index);
  assert.equal(fromApi.deadline, '2026-12-18');
  const plain = { src: 'gtasks', id: 'zz', title: 'Nothing', planWhere: 'service', serviceDate: '2026-12-05' };
  assert.equal(withGoogleTime(plain, index), plain);
});

test("withGoogleTime: Google's time goes to the deadline where Google's date is that", () => {
  const index = timesIndex(TIMES);
  const base = { src: 'gtasks', id: 'pub1', title: 'Bellen', serviceDate: '2026-12-05', planWhere: 'planner', planField: null, ps: '2026-12-04', pe: null, dueWhere: 'service', dueField: 'date', deadline: '2026-12-05' };
  const timed = withGoogleTime({ ...base, planWhere: 'service', planField: 'date', dueField: 'deadline' }, index);
  const due = withGoogleTime(base, index);
  assert.deepEqual([due.ps, due.pe, due.deadline, due.gTime], ['2026-12-04', null, timed.ps, timed.gTime]);
  const swapped = withGoogleTime({ ...base, planWhere: 'service', planField: 'deadline', gDeadline: '2026-12-08', ps: '2026-12-08' }, timesIndex({ pub1: { ...TIMES.pub1, deadline: '2026-12-09' } }));
  assert.deepEqual([swapped.ps, swapped.pe, swapped.deadline], ['2026-12-09', null, timed.ps], "Google's own deadline as the planning");
  const own = withGoogleTime({ ...base, dueWhere: 'planner', dueField: null, deadline: '2026-12-31' }, index);
  assert.deepEqual([own.ps, own.deadline], ['2026-12-04', '2026-12-31'], 'what Planner keeps stays');
});

test('planAccess and deadlineAccess: what the service can\'t hold is read-only', () => {
  const index = timesIndex(TIMES);
  const on = { timesConnected: true, index };
  const g = (x) => ({ src: 'gtasks', id: 'pub1', title: 'Bellen', ...x });
  // Notion with a planning property, or planning in Planner: everything.
  assert.equal(planAccess({ src: 'notion', planWhere: 'notion', planningProp: 'Gepland' }), 'all');
  assert.equal(planAccess({ src: 'notion', planWhere: 'notion', planningProp: null }), 'none');
  assert.equal(planAccess({ src: 'notion', planWhere: 'planner' }), 'all');
  assert.equal(planAccess({ src: 'clickup', planWhere: 'service' }), 'all');
  assert.equal(planAccess(g({ planWhere: 'planner' })), 'all');
  assert.equal(planAccess(g({ planWhere: 'planner', gOnly: true })), 'all');
  // Google's date as the planning: a time only through Google Tasks times.
  assert.equal(planAccess(g({ planWhere: 'service' })), 'day');
  assert.equal(planAccess(g({ planWhere: 'service' }), on), 'all');
  assert.equal(planAccess(g({ planWhere: 'service', id: 'unknown' }), on), 'day');
  assert.equal(planAccess(g({ planWhere: 'service', gRecurring: true }), on), 'none');
  assert.equal(planAccess(g({ planWhere: 'service', gOnly: true }), on), 'none');
  // Google's own deadline as the planning: a day, only through Google Tasks times.
  assert.equal(planAccess(g({ planWhere: 'service', planField: 'deadline' })), 'none');
  assert.equal(planAccess(g({ planWhere: 'service', planField: 'deadline' }), on), 'day');
  assert.equal(planAccess(null), 'none');
  assert.equal(deadlineAccess({ src: 'clickup' }), 'all');
  assert.equal(deadlineAccess({ src: 'notion' }), 'all');
  // Google's deadline: a day, written only through Google Tasks times; never on a repeating task.
  assert.equal(deadlineAccess(g({ planWhere: 'service' })), 'none');
  assert.equal(deadlineAccess(g({ planWhere: 'service' }), on), 'day');
  assert.equal(deadlineAccess(g({ planWhere: 'service', id: 'unknown' }), on), 'none');
  assert.equal(deadlineAccess(g({ planWhere: 'service', gRecurring: true }), on), 'none');
  assert.equal(deadlineAccess(g({ planWhere: 'service', gOnly: true }), on), 'none');
  // The source's choice (Wim, 2026-12-28): none, in Planner, or Google's date as the deadline.
  assert.equal(planAccess(g({ planWhere: 'none' }), on), 'none');
  assert.equal(planAccess({ src: 'notion', planWhere: 'none' }), 'none');
  assert.equal(deadlineAccess({ src: 'clickup', dueWhere: 'none' }), 'none');
  assert.equal(deadlineAccess(g({ dueWhere: 'planner', gOnly: true })), 'all');
  assert.equal(deadlineAccess(g({ dueWhere: 'service', dueField: 'date' })), 'day');
  assert.equal(deadlineAccess(g({ dueWhere: 'service', dueField: 'date' }), on), 'all');
  assert.equal(deadlineAccess(g({ dueWhere: 'service', dueField: 'date', gRecurring: true }), on), 'none');
  assert.equal(deadlineAccess(null), 'none');
  assert.equal(googleTimeWritable(g({}), false, index), false);
  assert.equal(googleTimeWritable(g({}), true, index), true);
});

test('testCounts: open tasks, with a time, repeating', () => {
  assert.deepEqual(testCounts(TIMES), { tasks: 4, timed: 3, recurring: 2 });
  assert.deepEqual(testCounts(null), { tasks: 0, timed: 0, recurring: 0 });
});

test('googleOnlyTasks: per repeating series its first open occurrence the Tasks API left out', () => {
  const times = {
    pubTest: { raw: 'r0', title: 'Test', list: 'L', date: '2026-12-04', time: '14:00', recurring: false },
    a1: { title: 'Afval', list: 'L', date: '2026-12-13', time: '20:00', recurring: true, series: 'S1' },
    a2: { title: 'Afval', list: 'L', date: '2026-12-06', time: '20:00', recurring: true, series: 'S1' },
    t1: { title: 'Tandarts', list: 'L', date: '2027-09-01', recurring: true, series: 'S2' },
    t2: { title: 'Tandarts', list: 'L', date: '2028-09-01', recurring: true, series: 'S2' },
    done: { title: 'Klaar', list: 'L', date: '2026-12-01', done: true, recurring: true, series: 'S3' },
    solo: { title: 'Los', list: 'L', date: '2026-12-08' },
    other: { title: 'Elders', list: 'M', date: '2026-12-08', recurring: true, series: 'S4' },
  };
  // The Tasks API gave Test (by id) and Tandarts (no id of Google's sync service, found by title and day).
  const list = [
    { src: 'gtasks', id: 'pubTest', title: 'Test', serviceDate: '2026-12-04' },
    { src: 'gtasks', id: 'apiT', title: 'Tandarts', serviceDate: '2027-09-01' },
  ];
  const out = googleOnlyTasks(list, times, 'L');
  assert.deepEqual(out.map((x) => [x.id, x.title, x.due]), [
    ['a2', 'Afval', '2026-12-06T00:00:00.000Z'],
  ]);
  assert.ok(out.every((x) => x.gOnly && x.status === 'needsAction'));
  // Without the list id (Google's ids in another form): the list holding the source's own tasks.
  assert.deepEqual(googleOnlyTasks(list, times, 'other-form').map((x) => x.id), ['a2']);
  // An empty list of this account: its repeating tasks.
  assert.equal(googleOnlyTasks([], { a: { title: 'A', list: 'L', date: '2026-12-06', recurring: true, series: 'S' } }, 'L').length, 1);
  // A single task the Tasks API no longer gives was deleted: it never comes back.
  assert.equal(googleOnlyTasks([], { a: { title: 'A', list: 'L', date: '2026-12-06' } }, 'L').length, 0);
  assert.deepEqual(googleOnlyTasks(list, null, 'L'), []);
});

test('two Google accounts: Google Tasks times of one account never show in the other account\'s list', () => {
  // Google Tasks times are connected for the personal account (list P); the work project's list W
  // is on another Google account (2026-12-06: the work project showed the personal "Afval").
  const times = {
    a1: { raw: 'ra1', title: 'Afval (rest, pmd)', list: 'P', date: '2026-12-06', time: '20:00', at: AT(2026, 12, 6, 20, 0), recurring: true, series: 'S1' },
    b1: { raw: 'rb1', title: 'Boodschappen', list: 'P', date: '2026-12-07', time: '10:00', at: AT(2026, 12, 7, 10, 0) },
  };
  // The work list is empty, or has only its own tasks: none of the personal tasks come in.
  assert.deepEqual(googleOnlyTasks([], times, 'W'), []);
  assert.deepEqual(googleOnlyTasks([{ src: 'gtasks', id: 'w1', listId: 'W', title: 'Rapport', serviceDate: '2026-12-08' }], times, 'W'), []);
  // A work task with the same title and day gets no time, deadline or repeat of the personal one.
  const index = timesIndex(times);
  const work = { src: 'gtasks', id: 'w2', listId: 'W', title: 'Boodschappen', serviceDate: '2026-12-07' };
  assert.equal(googleEntry(index, work, '2026-12-07'), null);
  assert.equal(withGoogleTime(work, index), work);
  assert.equal(googleTimeWritable(work, true, index), false);
  // The personal list still gets its own.
  assert.deepEqual(googleOnlyTasks([], times, 'P').map((x) => x.id), ['a1']);
  assert.equal(googleEntry(index, { ...work, listId: 'P' }, '2026-12-07').time, '10:00');
});

test('startOnly: a task planned in its service\'s one date shows no end time', () => {
  assert.equal(startOnly({ src: 'gtasks', planWhere: 'service' }), true);
  assert.equal(startOnly({ src: 'gtasks', planWhere: 'planner' }), false);
  assert.equal(startOnly({ src: 'clickup', planWhere: 'service' }), true);
  assert.equal(startOnly({ src: 'notion', planWhere: 'notion' }), false);
  assert.equal(startOnly(null), false);
});

test('withoutTimes and askAgain: a task made since the times were read asks for them again, a few times at most', () => {
  const index = timesIndex({ k: { title: 'Known', list: 'L', date: '2026-12-28' } });
  const task = (id, title, extra = {}) => ({ src: 'gtasks', id, title, listId: 'L', serviceDate: '2026-12-28', ...extra });
  const list = [task('k', 'Known'), task('other', 'Known'), task('n', 'New'), task('d', 'Done', { done: true }), task('u', 'No date', { serviceDate: null })];
  assert.deepEqual(withoutTimes(list, index), ['n']);
  // Not connected: nothing to ask.
  assert.deepEqual(withoutTimes(list, null), []);
  const asked = new Map();
  assert.equal(askAgain([], asked), false);
  for (let i = 0; i < ASK_TIMES; i++) assert.equal(askAgain(['n'], asked), true);
  assert.equal(askAgain(['n'], asked), false);
  assert.equal(askAgain(['n', 'm'], asked), true);
});
