import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { accessForm, deadlineMutation, doneMutation, decodeSchedule, decodeSync, dechunk, emailKey, epochOf, exchangeForm, findDeadline, findTask, handleGtaskTimes, listIdForms, sameAccount, storedAccounts, parseAuthText, parseHttp, publicId, scheduleMutation, seriesIntact, storeKey, SYNC_READ_BODY } from './gtasktimes.js';
import { seal, unseal } from './tokens.js';

const SECRET = 's'.repeat(40);

function memoryKv() {
  const map = new Map();
  return {
    map,
    async get(key) {
      return map.has(key) ? map.get(key) : null;
    },
    async put(key, value) {
      map.set(key, value);
    },
    async delete(key) {
      map.delete(key);
    },
  };
}

const env = () => ({ SYNC: memoryKv(), STATE_SECRET: SECRET, GOOGLE_CLIENT_ID: 'gid' });

// A Sync answer like the Google Tasks app gets: one list, a task at 12:00 and a whole-day task that repeats.
const SYNC_ANSWER = JSON.stringify([
  [
    [
      ['private-list', ['Mijn taken']],
      ['private-noon', [null, 'Noon', null, [2026, 11, 15]], ['1794680001', 0], 'private-list', null, null, null, [null, 7], [[null, [2026, 11, 15], [12], 'Europe/Brussels', null, [1794740400]]], null],
      ['private-weekly', [null, 'Weekly', null, [2026, 11, 16], null, null, null, null, null, 'series-1', 1], ['1794680001', 0], 'private-list', null, null, null, [null, 3], [[null, [2026, 11, 16], null, 'Europe/Brussels', null, [1794787200]]], null],
      ['private-done', [1, 'Done', null, null], ['1794680001', 0], 'private-list', null, null, null, [null, 2], null, null],
    ],
  ],
  null,
  [['1794689999', 0]],
]);

/** Google: tokeninfo ("good-<sub>"), the Tasks API lists, Sync; `auth` answers the Android sign-in. */
function google({ lists = [publicId('private-list')], sync = [200, `)]}'\n${SYNC_ANSWER}`], auth } = {}) {
  const calls = [];
  const fetchImpl = async (url, init = {}) => {
    const u = String(url);
    calls.push({ url: u, init });
    if (u.startsWith('https://oauth2.googleapis.com/tokeninfo')) {
      const token = new URL(u).searchParams.get('access_token');
      if (token.startsWith('good-')) return new Response(JSON.stringify({ azp: 'gid', sub: token.slice(5) }));
      return new Response('{}', { status: 400 });
    }
    if (u.startsWith('https://www.googleapis.com/tasks/v1/users/@me/lists')) return new Response(JSON.stringify({ items: lists.map((id) => ({ id })) }));
    if (u.startsWith('https://tasks-pa.clients6.google.com/')) return new Response(sync[1], { status: sync[0] });
    throw new Error(`unexpected ${u}`);
  };
  const forms = [];
  const socketImpl = async (form) => {
    forms.push(form);
    return auth ? auth(form) : form.Token ? { status: 200, text: 'Token=aas_et/master\nEmail=a@b.c\n' } : { status: 200, text: 'Auth=ya29.access\nExpiry=9999999999\n' };
  };
  return { calls, fetchImpl, socketImpl, forms };
}

const req = (method, path, body, token = 'good-u1') =>
  new Request(`https://planner.example.dev/gtasktimes/${path}`, {
    method,
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
    body: body ? JSON.stringify(body) : undefined,
  });

test('parseAuthText reads key=value lines', () => {
  assert.deepEqual(parseAuthText('Token=aas_et/x=y\nError=\nAuth=abc\n'), { Token: 'aas_et/x=y', Error: '', Auth: 'abc' });
});

test('parseHttp reads status and a chunked body', () => {
  assert.equal(dechunk('5\r\nToken\r\n4\r\n=abc\r\n0\r\n\r\n'), 'Token=abc');
  const r = parseHttp('HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nToken\r\n4\r\n=abc\r\n0\r\n\r\n');
  assert.deepEqual(r, { status: 200, text: 'Token=abc' });
  assert.deepEqual(parseHttp('HTTP/1.1 403 Forbidden\r\nContent-Length: 24\r\n\r\nError=BadAuthentication\n'), { status: 403, text: 'Error=BadAuthentication\n' });
});

test('the forms are the ones the Android app sends', () => {
  const e = exchangeForm('a@b.c', 'oauth2_4/tmp', 'abcd');
  assert.equal(e.Token, 'oauth2_4/tmp');
  assert.equal(e.ACCESS_TOKEN, 1);
  assert.equal(e.service, 'ac2dm');
  const a = accessForm('a@b.c', 'aas_et/m', 'abcd');
  assert.equal(a.EncryptedPasswd, 'aas_et/m');
  assert.equal(a.app, 'com.google.android.apps.tasks');
  assert.equal(a.service, 'oauth2:https://www.googleapis.com/auth/tasks');
});

test('publicId is the Tasks API id: base64url without padding', () => {
  assert.equal(publicId('a'), 'YQ');
  assert.equal(publicId('??>'), 'Pz8-');
});

test('decodeSchedule: a time, midnight and a whole day', () => {
  assert.deepEqual(decodeSchedule([[null, [2026, 11, 15], [12], 'Europe/Brussels', null, [1794740400]]]), { date: '2026-11-15', time: '12:00', tz: 'Europe/Brussels', at: 1794740400 });
  assert.equal(decodeSchedule([[null, [2026, 1, 2], [], 'UTC', null, [1]]]).time, '00:00');
  assert.equal(decodeSchedule([[null, [2026, 1, 2], [9, 5], 'UTC', null, [1]]]).time, '09:05');
  assert.equal(decodeSchedule([[null, [2026, 1, 2], null, 'UTC', null, [1]]]).time, null);
  assert.equal(decodeSchedule(null), null);
  assert.equal(decodeSchedule([]), null);
});

test('decodeSync: tasks by public id and private id, with time, repeat and done', () => {
  const { tasks, lists, listCount } = decodeSync(`)]}'\n${SYNC_ANSWER}`);
  assert.deepEqual([...lists].sort(), [publicId('private-list'), 'private-list'].sort());
  assert.equal(listCount, 1);
  assert.deepEqual(tasks[publicId('private-noon')], { raw: 'private-noon', title: 'Noon', list: publicId('private-list'), date: '2026-11-15', time: '12:00', tz: 'Europe/Brussels', at: 1794740400, done: false, deadline: null, recurring: false, series: null });
  const weekly = tasks[publicId('private-weekly')];
  assert.equal(weekly.time, null);
  assert.equal(weekly.date, '2026-11-16');
  assert.equal(weekly.recurring, true);
  assert.equal(weekly.series, 'series-1');
  assert.equal(tasks[publicId('private-done')].done, true);
  assert.equal(tasks[publicId('private-done')].date, null);
  assert.throws(() => decodeSync('<html>'));
});

test('findDeadline: Google\'s deadline slot (details[18]), nothing else', () => {
  // A record as Google's own Tasks web app received it (2026-12-06): date 6 Dec 09:30, deadline 18 Dec.
  const real = ['z6OeTFHSVvBTJ95C', [null, 'Planner deadlinetest', null, [2026, 12, 6], null, null, null, null, null, null, null, null, null, null, null, null, null, null, [null, [2026, 12, 18], null, 'Europe/Brussels', null, [1797548400]]], [1796545783, 74639000], '~default', null, null, null, [null, 4], [[null, [2026, 12, 6], [9, 30], 'Europe/Brussels', null, [1796545800]]], null, [1796545756, 795968000], null, ['111974544159446711962']];
  assert.equal(findDeadline(real), '2026-12-18');
  assert.equal(decodeSync([[[real]]]).tasks[publicId('z6OeTFHSVvBTJ95C')].deadline, '2026-12-18');
  // Without the slot: none, even with other days elsewhere in the record (never a guess).
  const none = structuredClone(real);
  none[1][18] = null;
  none[10] = [[2027, 1, 2]];
  assert.equal(findDeadline(none), null);
  // A slot that isn't a day.
  const odd = structuredClone(real);
  odd[1][18] = [null, [1, 2, 3]];
  assert.equal(findDeadline(odd), null);
  assert.equal(findDeadline(null), null);
});

test('connect exchanges the cookie, checks the account and stores the sign-in sealed', async () => {
  const e = env();
  const g = google();
  const res = await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 'oauth2_4/tmp' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { email: 'a@b.c', lists: 1, tasks: 3, timed: 1 });
  assert.equal(g.forms[0].Token, 'oauth2_4/tmp');
  assert.equal(g.forms[1].EncryptedPasswd, 'aas_et/master');
  assert.equal(g.forms[0].androidId, g.forms[1].androidId);
  const sealed = e.SYNC.map.get(storeKey('u1'));
  assert.ok(!sealed.includes('aas_et'));
  const saved = JSON.parse(await unseal(sealed, SECRET)).accounts;
  assert.equal(saved.length, 1);
  assert.deepEqual(Object.keys(saved[0]), ['email', 'master', 'device']);
  assert.equal(saved[0].master, 'aas_et/master');
  const sync = g.calls.find((c) => c.url.startsWith('https://tasks-pa'));
  assert.equal(sync.init.headers.Authorization, 'Bearer ya29.access');
});

test('connect refuses another Google account than the signed-in one', async () => {
  const e = env();
  const other = (form) => (form.Token ? { status: 200, text: 'Token=aas_et/master\nEmail=someone@else.com\n' } : { status: 200, text: 'Auth=ya29.access\nExpiry=9999999999\n' });
  const g = google({ lists: ['someone-else'], auth: other });
  const res = await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 403);
  assert.equal((await res.json()).error, 'other_account');
  assert.equal(e.SYNC.map.size, 0);
});

test('connect checks the lists the app sends, also by private id (an extra Google account)', async () => {
  const e = env();
  const g = google({ lists: ['main-account-list'] });
  const res = await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't', lists: ['private-list'] }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 200);
  assert.ok(!g.calls.some((c) => c.url.startsWith('https://www.googleapis.com/tasks')));
  const other = await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't', lists: ['not-mine'] }), env(), g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(other.status, 403);
});

test('connect takes the account Google names, even when the lists show other ids (2026-12-06)', async () => {
  // Wim: "Deze oauth_token hoort bij een ander Google-account" for the right account, because the
  // Tasks API and Google's sync service named the lists differently.
  const e = env();
  const named = (email) => (form) => (form.Token ? { status: 200, text: `Token=aas_et/master\nEmail=${email}\n` } : { status: 200, text: 'Auth=ya29.access\nExpiry=9999999999\n' });
  const g = google({ auth: named('Wim.Example@googlemail.com') });
  const res = await handleGtaskTimes(req('POST', 'connect', { email: 'wimexample@gmail.com', token: 't', lists: ['an-id-sync-does-not-use'] }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 200);
  assert.equal(JSON.parse(await unseal(e.SYNC.map.get(storeKey('u1')), SECRET)).accounts[0].email, 'wimexample@gmail.com');
  // Google names another account and no list matches: refused, nothing stored.
  const e2 = env();
  const g2 = google({ auth: named('someone@else.com') });
  const no = await handleGtaskTimes(req('POST', 'connect', { email: 'wimexample@gmail.com', token: 't', lists: ['an-id-sync-does-not-use'] }), e2, g2.fetchImpl, { socketImpl: g2.socketImpl });
  assert.equal(no.status, 403);
  assert.equal(e2.SYNC.map.size, 0);
});

test('emailKey: case, and for Gmail dots, +tags and googlemail.com, do not count', () => {
  assert.equal(emailKey(' Wim.V.D@GoogleMail.com '), 'wimvd@gmail.com');
  assert.equal(emailKey('w.i.m+planner@gmail.com'), 'wim@gmail.com');
  assert.equal(emailKey('First.Last@Company.be'), 'first.last@company.be');
});

test('sameAccount: a list matches in any form, as sent, base64url or the private id it encodes', () => {
  const read = decodeSync(SYNC_ANSWER);
  // The Tasks API's form of the private id, with padding or in plain base64.
  const legacy = btoa('private-list');
  assert.ok(listIdForms(legacy).has('private-list'));
  assert.ok(sameAccount({ email: 'a@b.c', expected: [legacy], read }));
  assert.ok(sameAccount({ email: 'a@b.c', expected: ['private-list'], read }));
  assert.ok(sameAccount({ email: 'a@b.c', googleEmail: 'A@B.C', expected: ['nothing'], read }));
  assert.ok(!sameAccount({ email: 'a@b.c', googleEmail: 'x@b.c', expected: ['nothing'], read }));
  assert.ok(!sameAccount({ email: 'a@b.c', expected: [btoa('other-list')], read }));
  // Nothing to compare with: accepted, as before.
  assert.ok(sameAccount({ email: 'a@b.c', expected: [], read }));
});

test('connect reports what Google refused and stores nothing', async () => {
  const e = env();
  const g = google({ auth: () => ({ status: 403, text: 'Error=BadAuthentication\n' }) });
  const res = await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 422);
  assert.deepEqual(await res.json(), { error: 'refused', google: 'BadAuthentication', via: 'socket' });
  assert.equal(e.SYNC.map.size, 0);
});

test('connect falls back to fetch when no socket can be opened', async () => {
  const e = env();
  const g = google();
  const fetchImpl = async (url, init) => (String(url).startsWith('https://android.clients.google.com/') ? new Response('Error=BadAuthentication', { status: 403 }) : g.fetchImpl(url, init));
  const res = await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't' }), e, fetchImpl, {
    socketImpl: async () => {
      throw new Error('no sockets');
    },
  });
  assert.equal(res.status, 422);
  assert.equal((await res.json()).via, 'fetch');
});

test('connect needs an email address and a token', async () => {
  const g = google();
  for (const body of [{}, { email: 'x', token: 't' }, { email: 'a@b.c' }]) {
    const res = await handleGtaskTimes(req('POST', 'connect', body), env(), g.fetchImpl, { socketImpl: g.socketImpl });
    assert.equal(res.status, 400);
  }
});

test('tasks: not connected, then the times, then forgotten', async () => {
  const e = env();
  const g = google();
  const opts = { socketImpl: g.socketImpl };
  assert.deepEqual(await (await handleGtaskTimes(req('GET', 'tasks', null, 'good-u2'), e, g.fetchImpl, opts)).json(), { connected: false });
  await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't' }, 'good-u2'), e, g.fetchImpl, opts);
  const body = await (await handleGtaskTimes(req('GET', 'tasks', null, 'good-u2'), e, g.fetchImpl, opts)).json();
  assert.equal(body.connected, true);
  assert.equal(body.email, 'a@b.c');
  assert.equal(body.tasks[publicId('private-noon')].time, '12:00');
  assert.equal((await handleGtaskTimes(req('DELETE', 'connect', null, 'good-u2'), e, g.fetchImpl, opts)).status, 200);
  assert.deepEqual(await (await handleGtaskTimes(req('GET', 'tasks', null, 'good-u2'), e, g.fetchImpl, opts)).json(), { connected: false });
});

test('tasks: a master token Google no longer accepts is forgotten (410)', async () => {
  const e = env();
  let refuse = false;
  const g = google({ auth: (form) => (form.Token ? { status: 200, text: 'Token=aas_et/m\n' } : refuse ? { status: 403, text: 'Error=BadAuthentication\n' } : { status: 200, text: 'Auth=ya29.a\nExpiry=1\n' }) });
  const opts = { socketImpl: g.socketImpl };
  await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't' }, 'good-u3'), e, g.fetchImpl, opts);
  refuse = true;
  const res = await handleGtaskTimes(req('GET', 'tasks', null, 'good-u3'), e, g.fetchImpl, opts);
  assert.equal(res.status, 410);
  assert.equal(e.SYNC.map.has(storeKey('u3')), false);
});

test('needs a Planner Google token, and only knows its own routes', async () => {
  const g = google();
  assert.equal((await handleGtaskTimes(req('GET', 'tasks', null, 'bad'), env(), g.fetchImpl)).status, 401);
  assert.equal((await handleGtaskTimes(req('PUT', 'connect'), env(), g.fetchImpl)).status, 404);
  assert.equal((await handleRequest(req('GET', 'nope'), env(), g.fetchImpl)).status, 404);
  assert.equal((await handleRequest(req('GET', 'tasks', null, 'good-u4'), env(), g.fetchImpl)).status, 200);
});

test('epochOf: wall clock in a time zone, also across summer time; a skipped hour is refused', () => {
  assert.equal(epochOf('2026-11-15', '12:00', 'Europe/Brussels'), 1794740400);
  assert.equal(epochOf('2026-07-01', '12:00', 'Europe/Brussels'), Date.UTC(2026, 6, 1, 10) / 1000);
  assert.equal(epochOf('2026-11-16', null, 'Europe/Brussels'), Date.UTC(2026, 10, 15, 23) / 1000);
  assert.equal(epochOf('2026-03-29', '02:30', 'Europe/Brussels'), null);
  assert.equal(epochOf('nope', null, 'UTC'), null);
  // A day or a time that doesn't exist is no other day or time.
  assert.equal(epochOf('2026-02-30', null, 'Europe/Brussels'), null);
  assert.equal(epochOf('2026-13-01', '10:00', 'UTC'), null);
  assert.equal(epochOf('2026-12-24', '25:99', 'UTC'), null);
  assert.equal(epochOf('2026-12-24', '24:00', 'UTC'), null);
  assert.equal(epochOf('2028-02-29', '23:59', 'UTC'), Date.UTC(2028, 1, 29, 23, 59) / 1000);
});

test('decodeSync keeps versions and the cursor for writing; findTask takes either id', () => {
  const data = decodeSync(`)]}'\n${SYNC_ANSWER}`);
  assert.equal(data.versions['private-noon'], 7);
  assert.deepEqual(data.cursor, ['1794689999', 0]);
  assert.equal(findTask(data, 'private-noon')[0], publicId('private-noon'));
  assert.equal(findTask(data, publicId('private-noon'))[1].title, 'Noon');
  assert.equal(findTask(data, 'unknown'), null);
});

test('scheduleMutation: the two records of the Google Tasks app, noon as [12]', () => {
  let n = 0;
  const m = scheduleMutation({ cursor: ['1', 0], rawId: 'private-noon', version: 7, schedule: { date: '2026-12-06', time: '12:00', tz: 'Europe/Brussels', at: 5 }, nowMs: 1794740400123, makeId: () => `id${(n += 1)}` });
  const [first, second] = m[0][1][2][0][0];
  assert.deepEqual(m[0][1][0], ['1', 0]);
  assert.equal(first.length, 28);
  assert.deepEqual([first[0], first[1], first[2], first[3], first[27]], ['id1', 3, 'private-noon', [1], [null, 7]]);
  assert.deepEqual(first[9], [1794740400, 123000000]);
  assert.deepEqual(first[6], [[null, [4]], [null, null, null, [2026, 12, 6]]]);
  assert.deepEqual(second[11], [[null, [1]], [[null, [2026, 12, 6], [12], 'Europe/Brussels', null, [5]]]]);
  assert.deepEqual(second[27], [1]);
  const cleared = scheduleMutation({ cursor: null, rawId: 'x', version: 1, schedule: null, nowMs: 1000, makeId: () => 'i' });
  assert.deepEqual(cleared[0][1][2][0][0][1][11], [[null, [1]], []]);
  assert.deepEqual(cleared[0][1][0], [1, 0]);
});

/** A Sync service that applies a write to the noon task, as Google would. */
function writableGoogle(change) {
  const g = google();
  let answer = SYNC_ANSWER;
  const writes = [];
  const fetchImpl = async (url, init = {}) => {
    if (String(url).startsWith('https://tasks-pa') && init.body && init.body !== JSON.stringify(SYNC_READ_BODY)) {
      writes.push(JSON.parse(init.body));
      if (change) answer = answer.replace(JSON.stringify([[null, [2026, 11, 15], [12], 'Europe/Brussels', null, [1794740400]]]), JSON.stringify(change));
      return new Response('[]');
    }
    if (String(url).startsWith('https://tasks-pa')) return new Response(`)]}'\n${answer}`);
    return g.fetchImpl(url, init);
  };
  return { ...g, fetchImpl, writes };
}

async function connected(g) {
  const e = env();
  await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  return e;
}

test('PUT time writes the day and time and reads it back', async () => {
  const at = epochOf('2026-12-06', '20:00', 'Europe/Brussels');
  const g = writableGoogle([[null, [2026, 12, 6], [20], 'Europe/Brussels', null, [at]]]);
  const e = await connected(g);
  const res = await handleGtaskTimes(req('PUT', 'time', { id: publicId('private-noon'), date: '2026-12-06', time: '20:00', tz: 'Europe/Brussels' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { id: publicId('private-noon'), date: '2026-12-06', time: '20:00', tz: 'Europe/Brussels' });
  assert.equal(g.writes.length, 1);
  assert.deepEqual(g.writes[0][0][1][2][0][0][1][11][1][0][2], [20]);
});

test('PUT time: unknown outcome when Google shows no change; repeating tasks are left alone', async () => {
  const g = writableGoogle(null);
  const e = await connected(g);
  const res = await handleGtaskTimes(req('PUT', 'time', { id: 'private-noon', date: '2026-12-06', time: '20:00', tz: 'Europe/Brussels' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 502);
  assert.equal((await res.json()).error, 'unknown_outcome');
  const rec = await handleGtaskTimes(req('PUT', 'time', { id: publicId('private-weekly'), date: '2026-12-06', time: '20:00' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(rec.status, 409);
  assert.equal((await rec.json()).error, 'recurring');
  const none = await handleGtaskTimes(req('PUT', 'time', { id: 'nope', date: '2026-12-06' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(none.status, 404);
  const off = await handleGtaskTimes(req('PUT', 'time', { id: 'private-noon' }), env(), g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(off.status, 409);
  assert.equal(g.writes.length, 1);
});

test('deadlineMutation: one record changing details[18] (field 19), as Google\'s web app', () => {
  const m = deadlineMutation({ cursor: ['1', 0], rawId: 'private-noon', version: 7, date: '2026-12-24', tz: 'Europe/Brussels', at: 1798066800, nowMs: 1794740400123, makeId: () => 'id1' });
  const records = m[0][1][2][0][0];
  assert.equal(records.length, 1);
  const [r] = records;
  assert.deepEqual([r[0], r[1], r[2], r[3], r[25], r[27]], ['id1', 3, 'private-noon', [1], 1, [null, 7]]);
  assert.deepEqual(r[6][0], [null, [19]]);
  assert.equal(r[6][1].length, 19);
  assert.deepEqual(r[6][1][18], [null, [2026, 12, 24], null, 'Europe/Brussels', null, [1798066800]]);
  const cleared = deadlineMutation({ cursor: null, rawId: 'x', version: 1, date: null, nowMs: 1000, makeId: () => 'i' });
  assert.deepEqual(cleared[0][1][2][0][0][0][6], [[null, [19]], []]);
});

/** A Sync service that applies a deadline write to the noon task, as Google would. */
function deadlineGoogle(apply = true) {
  const g = google();
  let answer = SYNC_ANSWER;
  const writes = [];
  const noon = JSON.stringify([null, 'Noon', null, [2026, 11, 15]]);
  const fetchImpl = async (url, init = {}) => {
    if (String(url).startsWith('https://tasks-pa') && init.body && init.body !== JSON.stringify(SYNC_READ_BODY)) {
      const body = JSON.parse(init.body);
      writes.push(body);
      const slot = body[0][1][2][0][0][0][6][1][18];
      if (apply) answer = SYNC_ANSWER.replace(noon, JSON.stringify(slot ? [null, 'Noon', null, [2026, 11, 15], null, null, null, null, null, null, null, null, null, null, null, null, null, null, slot] : [null, 'Noon', null, [2026, 11, 15]]));
      return new Response('[]');
    }
    if (String(url).startsWith('https://tasks-pa')) return new Response(`)]}'\n${answer}`);
    return g.fetchImpl(url, init);
  };
  return { ...g, fetchImpl, writes };
}

test('PUT deadline writes the day and reads it back; repeating tasks and no change refused', async () => {
  const g = deadlineGoogle();
  const e = await connected(g);
  const o = { socketImpl: g.socketImpl };
  const res = await handleGtaskTimes(req('PUT', 'deadline', { id: publicId('private-noon'), date: '2026-12-24', tz: 'Europe/Brussels' }), e, g.fetchImpl, o);
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { id: publicId('private-noon'), deadline: '2026-12-24' });
  assert.deepEqual(g.writes[0][0][1][2][0][0][0][6][1][18], [null, [2026, 12, 24], null, 'Europe/Brussels', null, [epochOf('2026-12-24', null, 'Europe/Brussels')]]);
  const cleared = await handleGtaskTimes(req('PUT', 'deadline', { id: 'private-noon', date: null }), e, g.fetchImpl, o);
  assert.equal(cleared.status, 200);
  assert.equal((await cleared.json()).deadline, null);
  const rec = await handleGtaskTimes(req('PUT', 'deadline', { id: publicId('private-weekly'), date: '2026-12-24' }), e, g.fetchImpl, o);
  assert.equal(rec.status, 409);
  const bad = await handleGtaskTimes(req('PUT', 'deadline', { id: 'private-noon', date: 'morgen' }), e, g.fetchImpl, o);
  assert.equal(bad.status, 400);
  const stuck = deadlineGoogle(false);
  const e2 = await connected(stuck);
  const lost = await handleGtaskTimes(req('PUT', 'deadline', { id: 'private-noon', date: '2026-12-24' }), e2, stuck.fetchImpl, { socketImpl: stuck.socketImpl });
  assert.equal(lost.status, 502);
});

/**
 * A Sync service with a daily series of three, applying a tick as Google would. `drop`: a done task
 * leaves the answer; `ignore`: the write changes nothing; `spoil`: it takes the next occurrence along.
 */
function seriesGoogle({ drop = false, ignore = false, spoil = false } = {}) {
  const g = google();
  const state = { d1: { day: 28, v: 3, done: false }, d2: { day: 29, v: 4, done: false }, d3: { day: 30, v: 5, done: false } };
  const writes = [];
  const record = ([id, t]) => [id, [t.done ? 1 : null, 'Daily', null, [2026, 12, t.day], null, null, null, null, null, 'series-d'], ['1794680001', 0], 'private-list', null, null, null, [null, t.v], [[null, [2026, 12, t.day], null, 'Europe/Brussels', null, [epochOf(`2026-12-${t.day}`, null, 'Europe/Brussels')]]], null];
  const fetchImpl = async (url, init = {}) => {
    if (!String(url).startsWith('https://tasks-pa')) return g.fetchImpl(url, init);
    if (init.body !== JSON.stringify(SYNC_READ_BODY)) {
      const w = JSON.parse(init.body)[0][1][2][0][0][0];
      writes.push(w);
      if (!ignore) {
        state[w[2]].done = w[6][1][0] === 1;
        state[w[2]].v += 1;
        if (spoil) state.d2.done = true;
      }
      return new Response('[]');
    }
    const rows = Object.entries(state).filter(([, t]) => !(drop && t.done)).map(record);
    return new Response(JSON.stringify([[[['private-list', ['Mijn taken']], ...rows]], null, [['1794689999', 0]]]));
  };
  return { ...g, fetchImpl, writes, state };
}

test('doneMutation: one record changing only details[0] (field 1)', () => {
  const m = doneMutation({ cursor: ['1', 0], rawId: 'd1', version: 7, done: true, nowMs: 1794740400123, makeId: () => 'id1' });
  const records = m[0][1][2][0][0];
  assert.equal(records.length, 1);
  assert.deepEqual([records[0][2], records[0][6], records[0][27]], ['d1', [[null, [1]], [1]], [null, 7]]);
  assert.deepEqual(doneMutation({ cursor: null, rawId: 'd1', version: 7, done: false, nowMs: 1000, makeId: () => 'i' })[0][1][2][0][0][0][6], [[null, [1]], []]);
});

test('seriesIntact: later occurrences must stay open on their day; an earlier one or another series may go', () => {
  const t = (date, series = 's', more = {}) => ({ date, time: null, series, list: 'l', done: false, ...more });
  const before = { a: t('2026-12-27'), b: t('2026-12-28'), c: t('2026-12-29'), x: t('2026-12-29', 'other') };
  assert.equal(seriesIntact(before, { c: before.c }, 'b'), true);
  assert.equal(seriesIntact(before, {}, 'b'), false);
  assert.equal(seriesIntact(before, { c: { ...before.c, done: true } }, 'b'), false);
  assert.equal(seriesIntact(before, { c: t('2026-12-30') }, 'b'), false);
});

for (const drop of [false, true])
  test(`PUT done ticks one occurrence off and opens it again (Google ${drop ? 'leaves it out' : 'keeps listing it'})`, async () => {
    const g = seriesGoogle({ drop });
    const e = await connected(g);
    const put = (body) => handleGtaskTimes(req('PUT', 'done', body), e, g.fetchImpl, { socketImpl: g.socketImpl });
    const res = await put({ id: publicId('d1'), done: true, email: 'a@b.c' });
    assert.equal(res.status, 200);
    const answer = await res.json();
    assert.deepEqual(answer, { id: publicId('d1'), done: true, version: drop ? 3 : 4 });
    assert.deepEqual(Object.values(g.state).map((t) => t.done), [true, false, false]);
    const undo = await put({ id: publicId('d1'), done: false, email: 'a@b.c', version: answer.version });
    assert.equal(undo.status, 200);
    assert.equal((await undo.json()).done, false);
    assert.deepEqual(Object.values(g.state).map((t) => t.done), [false, false, false]);
    assert.equal(g.writes.length, 2);
  });

test('PUT done: a change that did not land or touched the series is an error; single tasks and bad calls are refused', async () => {
  const run = async (g, body) => {
    const res = await handleGtaskTimes(req('PUT', 'done', body), await connected(g), g.fetchImpl, { socketImpl: g.socketImpl });
    return [res.status, (await res.json()).error];
  };
  assert.deepEqual(await run(seriesGoogle({ ignore: true }), { id: publicId('d1'), done: true }), [502, 'unknown_outcome']);
  assert.deepEqual(await run(seriesGoogle({ spoil: true }), { id: publicId('d1'), done: true }), [502, 'series_changed']);
  assert.deepEqual(await run(seriesGoogle(), { id: publicId('d1') }), [400, 'invalid_request']);
  assert.deepEqual(await run(seriesGoogle(), { id: publicId('gone'), done: true }), [404, 'not_found']);
  const single = deadlineGoogle();
  assert.deepEqual(await run(single, { id: publicId('private-noon'), done: true }), [409, 'not_recurring']);
  assert.equal(single.writes.length, 0);
});

// Two Google accounts, each with its own Sync answer: the sign-in's Auth token names the account.
function twoAccounts() {
  const second = SYNC_ANSWER.replaceAll('private-', 'second-');
  const g = google({ auth: (form) => (form.Token ? { status: 200, text: `Token=aas_et/${form.Email}\n` } : { status: 200, text: `Auth=ya29.${form.Email}\nExpiry=9999999999\n` }) });
  const base = g.fetchImpl;
  g.fetchImpl = async (url, init = {}) => {
    if (String(url).startsWith('https://tasks-pa.clients6.google.com/') && String(init.headers.Authorization).includes('x@gmail.com')) {
      g.calls.push({ url: String(url), init });
      return new Response(`)]}'\n${second}`);
    }
    return base(url, init);
  };
  return g;
}

test('every Google account has its own connection: both read, the same one again replaces it', async () => {
  const e = env();
  const g = twoAccounts();
  const opts = { socketImpl: g.socketImpl };
  assert.equal((await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't', lists: ['private-list'] }), e, g.fetchImpl, opts)).status, 200);
  const second = await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't', lists: ['second-list'] }), e, g.fetchImpl, opts);
  assert.equal(second.status, 200);
  assert.equal((await second.json()).email, 'x@gmail.com');
  const before = storedAccounts(await unseal(e.SYNC.map.get(storeKey('u1')), SECRET))[1].device;
  assert.equal((await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't2', lists: ['second-list'] }), e, g.fetchImpl, opts)).status, 200);
  const stored = storedAccounts(await unseal(e.SYNC.map.get(storeKey('u1')), SECRET));
  assert.deepEqual(stored.map((a) => a.email), ['a@b.c', 'x@gmail.com']);
  assert.notEqual(stored[1].device, before);
  const body = await (await handleGtaskTimes(req('GET', 'tasks'), e, g.fetchImpl, opts)).json();
  assert.equal(body.connected, true);
  assert.deepEqual(body.accounts, [{ email: 'a@b.c' }, { email: 'x@gmail.com' }]);
  assert.equal(body.tasks[publicId('private-noon')].email, 'a@b.c');
  assert.equal(body.tasks[publicId('second-noon')].email, 'x@gmail.com');
  // Disconnecting one account leaves the other.
  assert.equal((await handleGtaskTimes(req('DELETE', 'connect?email=a%40b.c'), e, g.fetchImpl, opts)).status, 200);
  const after = await (await handleGtaskTimes(req('GET', 'tasks'), e, g.fetchImpl, opts)).json();
  assert.deepEqual(after.accounts, [{ email: 'x@gmail.com' }]);
  assert.equal(after.tasks[publicId('private-noon')], undefined);
  // Without an address (an older app): all of them.
  await handleGtaskTimes(req('DELETE', 'connect'), e, g.fetchImpl, opts);
  assert.equal(e.SYNC.map.size, 0);
});

test('the first stored form (one account by itself) still reads, and gains a second account', async () => {
  const e = env();
  const g = twoAccounts();
  const opts = { socketImpl: g.socketImpl };
  await e.SYNC.put(storeKey('u1'), await seal(JSON.stringify({ email: 'a@b.c', master: 'aas_et/a@b.c', device: '0123456789abcdef' }), SECRET));
  const body = await (await handleGtaskTimes(req('GET', 'tasks'), e, g.fetchImpl, opts)).json();
  assert.equal(body.email, 'a@b.c');
  assert.equal(body.tasks[publicId('private-noon')].time, '12:00');
  await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't', lists: ['second-list'] }), e, g.fetchImpl, opts);
  const stored = storedAccounts(await unseal(e.SYNC.map.get(storeKey('u1')), SECRET));
  assert.deepEqual(stored.map((a) => a.email), ['a@b.c', 'x@gmail.com']);
});

test('one expired account is dropped and named; the other keeps working', async () => {
  const e = env();
  const g = twoAccounts();
  const opts = { socketImpl: g.socketImpl };
  await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't', lists: ['private-list'] }), e, g.fetchImpl, opts);
  await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't', lists: ['second-list'] }), e, g.fetchImpl, opts);
  const refusing = { socketImpl: async (form) => (form.Email === 'a@b.c' ? { status: 403, text: 'Error=BadAuthentication\n' } : g.socketImpl(form)) };
  // A fresh worker instance: no cached access tokens.
  const res = await handleGtaskTimes(req('GET', 'tasks', null, 'good-u1'), e, g.fetchImpl, { ...refusing, now: Date.now() + 3600 * 1000 });
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.deepEqual(body.accounts, [{ email: 'a@b.c', expired: true }, { email: 'x@gmail.com' }]);
  assert.equal(body.email, 'x@gmail.com');
  assert.deepEqual(storedAccounts(await unseal(e.SYNC.map.get(storeKey('u1')), SECRET)).map((a) => a.email), ['x@gmail.com']);
});

test('an account connected while Google refuses an expired one is kept (round 7)', async () => {
  const e = env();
  const g = twoAccounts();
  const opts = { socketImpl: g.socketImpl };
  await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't', lists: ['private-list'] }), e, g.fetchImpl, opts);
  const socketImpl = async (form) => {
    if (form.Email !== 'a@b.c') return g.socketImpl(form);
    await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't', lists: ['second-list'] }), e, g.fetchImpl, opts);
    return { status: 403, text: 'Error=BadAuthentication\n' };
  };
  await handleGtaskTimes(req('GET', 'tasks', null, 'good-u1'), e, g.fetchImpl, { socketImpl, now: Date.now() + 3600 * 1000 });
  assert.deepEqual(storedAccounts(await unseal(e.SYNC.map.get(storeKey('u1')), SECRET)).map((a) => a.email), ['x@gmail.com']);
});

test('PUT time finds the task in the account that has it', async () => {
  const e = env();
  const g = twoAccounts();
  const opts = { socketImpl: g.socketImpl };
  await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 't', lists: ['private-list'] }), e, g.fetchImpl, opts);
  await handleGtaskTimes(req('POST', 'connect', { email: 'x@gmail.com', token: 't', lists: ['second-list'] }), e, g.fetchImpl, opts);
  g.calls.length = 0;
  const res = await handleGtaskTimes(req('PUT', 'time', { id: publicId('second-weekly'), date: '2026-12-06', time: '20:00' }), e, g.fetchImpl, opts);
  assert.equal(res.status, 409);
  assert.equal((await res.json()).error, 'recurring');
  const syncs = g.calls.filter((c) => c.url.startsWith('https://tasks-pa'));
  assert.deepEqual(syncs.map((c) => c.init.headers.Authorization), ['Bearer ya29.a@b.c', 'Bearer ya29.x@gmail.com']);
  g.calls.length = 0;
  await handleGtaskTimes(req('PUT', 'time', { id: publicId('second-weekly'), date: '2026-12-06', email: 'x@gmail.com' }), e, g.fetchImpl, opts);
  assert.equal(g.calls.filter((c) => c.url.startsWith('https://tasks-pa')).length, 1);
});
