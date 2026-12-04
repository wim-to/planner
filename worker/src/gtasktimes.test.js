import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { accessForm, decodeSchedule, decodeSync, dechunk, exchangeForm, handleGtaskTimes, parseAuthText, parseHttp, publicId, skeleton, storeKey } from './gtasktimes.js';
import { unseal } from './tokens.js';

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
      ['private-weekly', [null, 'Weekly', null, [2026, 11, 16], null, null, null, null, null, [[1, 'WEEKLY']]], ['1794680001', 0], 'private-list', null, null, null, [null, 3], [[null, [2026, 11, 16], null, 'Europe/Brussels', null, [1794787200]]], null],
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
  assert.deepEqual(tasks[publicId('private-noon')], { raw: 'private-noon', title: 'Noon', list: publicId('private-list'), date: '2026-11-15', time: '12:00', tz: 'Europe/Brussels', at: 1794740400, done: false, recurring: false, rule: null });
  const weekly = tasks[publicId('private-weekly')];
  assert.equal(weekly.time, null);
  assert.equal(weekly.date, '2026-11-16');
  assert.equal(weekly.recurring, true);
  assert.equal(weekly.rule, '[[1,"WEEKLY"]]');
  assert.equal(tasks[publicId('private-done')].done, true);
  assert.equal(tasks[publicId('private-done')].date, null);
  assert.throws(() => decodeSync('<html>'));
});

test('skeleton keeps the layout and hides the text; samples hold repeating tasks only', () => {
  const sk = skeleton(['abc', [null, 'abc', 3, ['x']]]);
  assert.equal(sk[0], sk[1][1]);
  assert.ok(sk[0].startsWith('#') && !sk[0].includes('abc'));
  assert.deepEqual(sk[1].slice(2, 3), [3]);
  assert.notEqual(skeleton('x'), skeleton('y'));
  const { samples } = decodeSync(`)]}'\n${SYNC_ANSWER}`);
  assert.equal(samples.length, 1);
  assert.equal(samples[0][0], skeleton('private-weekly'));
});

test('connect exchanges the cookie, checks the account and stores the sign-in sealed', async () => {
  const e = env();
  const g = google();
  const res = await handleGtaskTimes(req('POST', 'connect', { email: 'a@b.c', token: 'oauth2_4/tmp' }), e, g.fetchImpl, { socketImpl: g.socketImpl });
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { lists: 1, tasks: 3, timed: 1 });
  assert.equal(g.forms[0].Token, 'oauth2_4/tmp');
  assert.equal(g.forms[1].EncryptedPasswd, 'aas_et/master');
  assert.equal(g.forms[0].androidId, g.forms[1].androidId);
  const sealed = e.SYNC.map.get(storeKey('u1'));
  assert.ok(!sealed.includes('aas_et'));
  const saved = JSON.parse(await unseal(sealed, SECRET));
  assert.deepEqual(Object.keys(saved), ['email', 'master', 'device']);
  assert.equal(saved.master, 'aas_et/master');
  const sync = g.calls.find((c) => c.url.startsWith('https://tasks-pa'));
  assert.equal(sync.init.headers.Authorization, 'Bearer ya29.access');
});

test('connect refuses another Google account than the signed-in one', async () => {
  const e = env();
  const g = google({ lists: ['someone-else'] });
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
