import { test } from 'node:test';
import assert from 'node:assert/strict';
import { accountKnown, accountOf, changedAfter, createOutbox, describe, isGoogleRateLimit, isTempId, isTransient, queueKey, mergeBodies, newEventId, optimisticAnswer, overlay, packDates, readProperties, replaceId, unpackDates } from './outbox.js';
import { fromGoogle, toGoogleRaw } from './google.js';

function memStorage() {
  const m = {};
  return { get: (k) => (k in m ? structuredClone(m[k]) : null), set: (k, v) => (v == null ? delete m[k] : (m[k] = structuredClone(v))), m };
}

/** A fake service: `answers` decide per call; every call is recorded. */
function fakeSend(answer) {
  const calls = [];
  const send = async (service, req) => {
    calls.push({ service, ...req });
    return answer(service, req, calls.length);
  };
  return { send, calls };
}
const offline = () => ({ status: 0, data: { error: 'Failed to fetch' } });

test('describe: only item writes are queued', () => {
  assert.equal(describe('google', { path: 'calendars/a/events' }), null);
  assert.equal(describe('notion', { method: 'POST', path: 'databases/x/query' }), null);
  assert.equal(describe('notion', { method: 'POST', path: 'search' }), null);
  assert.equal(describe('google', { method: 'POST', path: 'users/me/calendarList' }), null);
  assert.equal(describe('sync', { method: 'PUT', path: 'settings' }), null);
  assert.deepEqual(describe('google', { method: 'PATCH', path: 'calendars/me%40x.be/events/e1' }), { action: 'update', target: 'e1', check: 'calendars/me%40x.be/events/e1', stamp: 'updated' });
  assert.deepEqual(describe('google', { method: 'POST', path: 'calendars/c/events/e1/move' }), { action: 'move', target: 'e1', check: 'calendars/c/events/e1', stamp: 'updated' });
  assert.equal(describe('google', { method: 'POST', path: 'calendars/c/events', body: { id: 'abc' } }).target, 'abc');
  assert.equal(describe('notion', { method: 'PATCH', path: 'pages/p1', body: { archived: true } }).action, 'delete');
  assert.equal(describe('notion', { method: 'POST', path: 'pages' }).action, 'create');
  assert.equal(describe('clickup', { method: 'PUT', path: 'task/t1' }).stamp, 'date_updated');
  assert.equal(describe('gtasks', { method: 'DELETE', path: 'lists/l/tasks/t' }).action, 'delete');
});

test('a new Google event id is base32hex', () => {
  assert.match(newEventId(), /^[0-9a-v]{26}$/);
});

test('Notion properties as written read back with plain_text', () => {
  const p = readProperties({ Name: { title: [{ type: 'text', text: { content: 'Hi' } }] }, Datum: { date: { start: '2026-01-01' } }, Status: { status: { name: 'Bezig' } }, Taak: { relation: [{ id: 'r' }] } });
  assert.equal(p.Name.type, 'title');
  assert.equal(p.Name.title[0].plain_text, 'Hi');
  assert.deepEqual(p.Datum, { type: 'date', date: { start: '2026-01-01' } });
  assert.deepEqual(p.Status, { type: 'status', status: { name: 'Bezig' } });
  assert.deepEqual(p.Taak, { type: 'relation', relation: [{ id: 'r' }] });
});

test('made-up answers: a change keeps what the item had', () => {
  const d = describe('google', { method: 'PATCH', path: 'calendars/c/events/e' });
  const a = optimisticAnswer('google', { body: { summary: 'New' } }, d, { current: { id: 'e', summary: 'Old', location: 'Here' }, now: 0 });
  assert.equal(a.summary, 'New');
  assert.equal(a.location, 'Here');
  const n = optimisticAnswer('notion', { body: { properties: { Name: { title: [{ text: { content: 'x' } }] } } } }, describe('notion', { method: 'POST', path: 'pages' }), { tempId: 'local-1', now: 0 });
  assert.equal(n.id, 'local-1');
  assert.equal(n.properties.Name.title[0].plain_text, 'x');
  assert.equal(optimisticAnswer('gtasks', {}, describe('gtasks', { method: 'DELETE', path: 'lists/l/tasks/t' }), { now: 0 }), null);
});

test('merge: later field wins, Notion per property', () => {
  assert.deepEqual(mergeBodies({ a: 1, properties: { x: 1, y: 1 } }, { b: 2, properties: { y: 2 } }), { a: 1, b: 2, properties: { x: 1, y: 2 } });
});

test('changed after: Notion counts whole minutes', () => {
  assert.equal(changedAfter('google', 1001, 1000), true);
  assert.equal(changedAfter('google', 1000, 1000), false);
  assert.equal(changedAfter('notion', 60000 * 5 + 30000, 60000 * 5 + 10000), false);
  assert.equal(changedAfter('notion', 60000 * 6, 60000 * 5 + 10000), true);
  assert.equal(changedAfter('notion', null, 0), false);
});

test('online: writes go straight through; a Google insert gets an id', async () => {
  const f = fakeSend(() => ({ status: 200, data: { id: 'x' } }));
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { summary: 'A' } });
  assert.match(f.calls[0].body.id, /^[0-9a-v]{26}$/);
  await ob.request('google', { path: 'calendars/c/events' });
  assert.equal(f.calls.length, 2);
  assert.equal(ob.count(), 0);
});

test('offline: a write is queued, answered at once and kept in storage', async () => {
  const storage = memStorage();
  const f = fakeSend(offline);
  const counts = [];
  const ob = createOutbox({ storage, send: f.send, onChange: (n) => counts.push(n), current: () => ({ id: 'e', summary: 'Old' }), label: () => 'Old' });
  const res = await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', query: { sendUpdates: 'none' }, body: { summary: 'New' } });
  assert.equal(res.status, 200);
  assert.equal(res.queued, true);
  assert.equal(res.data.summary, 'New');
  assert.equal(ob.count(), 1);
  assert.deepEqual(counts, [1]);
  assert.equal(storage.m['planner.outbox'].ops.length, 1);
  // A new outbox on the same storage (the app restarted) has the write.
  assert.equal(createOutbox({ storage, send: f.send }).count(), 1);
});

test('two changes of one item become one write', async () => {
  const f = fakeSend(offline);
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p', body: { properties: { A: { number: 1 } } } });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p', body: { properties: { B: { number: 2 }, A: { number: 3 } } } });
  assert.equal(ob.count(), 1);
  assert.deepEqual(ob.list()[0].req.body.properties, { A: { number: 3 }, B: { number: 2 } });
});

test('an item made offline: changes go into its create, deleting drops it', async () => {
  const f = fakeSend(offline);
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  const made = await ob.request('notion', { method: 'POST', path: 'pages', body: { parent: { database_id: 'db' }, properties: { Name: { title: [{ text: { content: 'T' } }] } } } });
  const id = made.data.id;
  assert.ok(isTempId(id));
  await ob.request('notion', { method: 'PATCH', path: `pages/${id}`, body: { properties: { Status: { status: { name: 'Klaar' } } } } });
  assert.equal(ob.count(), 1);
  assert.deepEqual(Object.keys(ob.list()[0].req.body.properties), ['Name', 'Status']);
  await ob.request('notion', { method: 'PATCH', path: `pages/${id}`, body: { archived: true } });
  assert.equal(ob.count(), 0);
});

test('moving an event made offline creates it in the other calendar', async () => {
  const f = fakeSend(offline);
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  const made = await ob.request('google', { method: 'POST', path: 'calendars/a/events', body: { summary: 'X' } });
  await ob.request('google', { method: 'POST', path: `calendars/a/events/${made.data.id}/move`, query: { destination: 'b@x.be' } });
  assert.equal(ob.count(), 1);
  assert.equal(ob.list()[0].req.path, 'calendars/b%40x.be/events');
});

test('while writes wait, new writes queue behind them (order kept)', async () => {
  let online = false;
  const f = fakeSend(() => (online ? { status: 200, data: { id: 'real', updated: new Date(0).toISOString() } } : offline()));
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('clickup', { method: 'PUT', path: 'task/1', body: { name: 'a' } });
  online = true;
  const res = await ob.request('clickup', { method: 'PUT', path: 'task/2', body: { name: 'b' } });
  assert.equal(res.queued, true);
  await ob.flush();
  const puts = f.calls.filter((c) => c.method === 'PUT').map((c) => c.path);
  assert.deepEqual(puts.slice(-2), ['task/1', 'task/2']);
  assert.equal(ob.count(), 0);
});

test('flush: sends, swaps the temporary id in later writes and tells the app', async () => {
  let online = false;
  const remaps = [];
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    if (req.method === 'POST') return { status: 200, data: { id: 'real-1', last_edited_time: new Date(0).toISOString() } };
    return { status: 200, data: { id: 'real-1', last_edited_time: new Date(0).toISOString() } };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send, onRemap: (a, b) => remaps.push([a, b]) });
  const made = await ob.request('notion', { method: 'POST', path: 'pages', body: { properties: {} } });
  const temp = made.data.id;
  // A write that names the new page (a relation) is queued separately and gets the real id.
  await ob.request('notion', { method: 'PATCH', path: 'pages/other', body: { properties: { Taak: { relation: [{ id: temp }] } } } });
  online = true;
  const r = await ob.flush();
  assert.equal(r.sent, 2);
  assert.equal(r.remaining, 0);
  assert.deepEqual(remaps, [[temp, 'real-1']]);
  const patch = f.calls.find((c) => c.method === 'PATCH');
  assert.deepEqual(patch.body.properties.Taak.relation, [{ id: 'real-1' }]);
});

test('flush: a change made elsewhere later wins; the user is told', async () => {
  let online = false;
  let t = 1000;
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    if (!req.method) return { status: 200, data: { id: 'e', summary: 'Theirs', updated: new Date(5000).toISOString() } };
    return { status: 200, data: {} };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send, now: () => t, label: () => 'Mine' });
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', body: { summary: 'Mine' } });
  online = true;
  t = 9000;
  const r = await ob.flush();
  assert.equal(r.sent, 0);
  assert.deepEqual(r.conflicts, [{ service: 'google', label: 'Mine' }]);
  assert.equal(f.calls.filter((c) => c.method === 'PATCH').length, 1);
  assert.equal(ob.count(), 0);
});

test('flush: a change made elsewhere before ours is overwritten by ours', async () => {
  let online = false;
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    if (!req.method) return { status: 200, data: { id: 'e', updated: new Date(500).toISOString() } };
    return { status: 200, data: { updated: new Date(9000).toISOString() } };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send, now: () => 1000 });
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', body: { summary: 'Mine' } });
  online = true;
  const r = await ob.flush();
  assert.equal(r.sent, 1);
  assert.equal(r.conflicts.length, 0);
});

test('flush: a queued write and its check go with the account it was made with', async () => {
  let online = false;
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    if (!req.method) return { status: 200, data: { id: 'e', updated: new Date(500).toISOString() } };
    return { status: 200, data: { updated: new Date(9000).toISOString() } };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send, now: () => 1000 });
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', body: { summary: 'Mine' }, acct: 'a0123456789' });
  online = true;
  assert.equal((await ob.flush()).sent, 1);
  const replayed = f.calls.slice(1);
  assert.ok(replayed.length >= 2);
  assert.ok(replayed.every((c) => c.acct === 'a0123456789'));
});

test('flush: our own earlier write is not a change made elsewhere', async () => {
  let online = false;
  let t = 1000;
  let serverStamp = 0;
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    if (!req.method) return { status: 200, data: { updated: new Date(serverStamp).toISOString() } };
    serverStamp = t + 50;
    return { status: 200, data: { updated: new Date(serverStamp).toISOString() } };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send, now: () => t });
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', query: { sendUpdates: 'none' }, body: { summary: 'A' } });
  t = 1100;
  // A different query cannot be merged: two writes for one item.
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', query: { sendUpdates: 'all' }, body: { summary: 'B' } });
  assert.equal(ob.count(), 2);
  online = true;
  t = 5000;
  const r = await ob.flush();
  assert.equal(r.sent, 2);
  assert.equal(r.conflicts.length, 0);
});

test('flush: gone items drop the change; a delete of a gone item counts as done', async () => {
  let online = false;
  const f = fakeSend(() => (online ? { status: 404, data: {} } : offline()));
  const ob = createOutbox({ storage: memStorage(), send: f.send, label: () => 'T' });
  await ob.request('gtasks', { method: 'PATCH', path: 'lists/l/tasks/a', body: { title: 'x' } });
  await ob.request('gtasks', { method: 'DELETE', path: 'lists/l/tasks/b' });
  online = true;
  const r = await ob.flush();
  assert.deepEqual(r.gone, [{ service: 'gtasks', label: 'T' }]);
  assert.equal(r.remaining, 0);
});

test('flush: no answer keeps the write; that service waits, others go on', async () => {
  const f = fakeSend((s) => (s === 'notion' ? offline() : { status: 200, data: { id: 'x', date_updated: '0' } }));
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p', body: { properties: {} } });
  await ob.request('clickup', { method: 'POST', path: 'list/l/task', body: { name: 'n' } });
  assert.equal(ob.count(), 1, 'clickup was online, so it went straight through');
  const r = await ob.flush();
  assert.equal(r.remaining, 1);
  assert.equal(ob.pending('notion'), 1);
});

test('one account that fails holds up only its own writes, not the other accounts of that service', async () => {
  let online = false;
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    if (req.acct === 'abcdefghijk') return { status: 401, data: { error: 'not_signed_in' } };
    return { status: 200, data: { id: 'x', last_edited_time: new Date(0).toISOString() } };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p1', body: { properties: {} }, acct: 'abcdefghijk' });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p2', body: { properties: {} }, acct: '0' });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p3', body: { properties: {} } });
  assert.equal(ob.count(), 3);
  online = true;
  const r = await ob.flush();
  assert.equal(r.sent, 2, 'account 0 (named or not) is sent');
  assert.equal(r.remaining, 1);
  assert.equal(ob.list()[0].req.acct, 'abcdefghijk');
  // Online again: a write with the account that waits joins its queue, another account goes straight through.
  const waiting = await ob.request('notion', { method: 'PATCH', path: 'pages/p4', body: { properties: {} }, acct: 'abcdefghijk' });
  assert.equal(waiting.queued, true);
  const direct = await ob.request('notion', { method: 'PATCH', path: 'pages/p5', body: { properties: {} }, acct: '0' });
  assert.equal(direct.queued, undefined);
  assert.equal(ob.count(), 2);
});

test('the queue of a write: per service and account; no account is the main Google account or account 0', () => {
  assert.equal(accountOf('google', {}), 'main');
  assert.equal(accountOf('gtasks', { acct: 'main' }), 'main');
  assert.equal(accountOf('google', { acct: 'a0123456789' }), 'a0123456789');
  assert.equal(accountOf('notion', {}), '0');
  assert.equal(accountOf('clickup', { acct: 'a0123456789' }), 'a0123456789');
  assert.equal(queueKey('notion', {}), queueKey('notion', { acct: '0' }));
  assert.notEqual(queueKey('google', {}), queueKey('gtasks', {}));
  assert.notEqual(queueKey('notion', { acct: '0' }), queueKey('notion', { acct: 'a0123456789' }));
});

test('Google rate limits (403 with that reason) wait for the next try; another 403 is a refusal', async () => {
  const limit = (reason) => ({ error: { code: 403, message: 'Rate Limit Exceeded', errors: [{ domain: 'usageLimits', reason }] } });
  assert.equal(isGoogleRateLimit('google', 403, limit('rateLimitExceeded')), true);
  assert.equal(isGoogleRateLimit('gtasks', 403, limit('userRateLimitExceeded')), true);
  assert.equal(isGoogleRateLimit('google', 403, limit('forbidden')), false);
  assert.equal(isGoogleRateLimit('google', 403, null), false);
  assert.equal(isGoogleRateLimit('notion', 403, limit('rateLimitExceeded')), false);
  assert.equal(isGoogleRateLimit('google', 400, limit('rateLimitExceeded')), false);
  assert.equal(isTransient(403, 'google', limit('userRateLimitExceeded')), true);
  assert.equal(isTransient(403, 'google', limit('insufficientPermissions')), false);
  for (const status of [0, 401, 408, 429, 500, 503]) assert.equal(isTransient(status, 'notion', null), true);
  for (const status of [400, 403, 404, 409]) assert.equal(isTransient(status, 'notion', null), false);

  let answer = offline();
  const f = fakeSend((s, req) => (req.method ? answer : answer.status === 0 ? answer : { status: 200, data: { updated: new Date(0).toISOString() } }));
  const ob = createOutbox({ storage: memStorage(), send: f.send, label: () => 'Overleg' });
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', body: { summary: 'x' } });
  answer = { status: 403, data: limit('rateLimitExceeded') };
  let r = await ob.flush();
  assert.deepEqual([r.sent, r.failed.length, r.remaining], [0, 0, 1], 'kept for the next try');
  answer = { status: 403, data: limit('forbidden') };
  r = await ob.flush();
  assert.equal(r.failed.length, 1);
  assert.equal(r.remaining, 0);
});

test('a write for an account that is no longer on this device is dropped and reported, never sent', async () => {
  let online = false;
  const f = fakeSend(() => (online ? { status: 200, data: { id: 'real', last_edited_time: new Date(0).toISOString() } } : offline()));
  let gone = false;
  const ob = createOutbox({ storage: memStorage(), send: f.send, label: () => 'Taak', accountExists: (service, acct) => !(gone && service === 'notion' && acct === 'abcdefghijk') });
  const made = await ob.request('notion', { method: 'POST', path: 'pages', body: { parent: { database_id: 'd' }, properties: {} }, acct: 'abcdefghijk' });
  await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e', body: { description: `x ${made.data.id}` }, acct: 'a0123456789' });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p2', body: { properties: {} } });
  assert.equal(ob.count(), 3);
  online = true;
  gone = true;
  const before = f.calls.length;
  const r = await ob.flush();
  assert.deepEqual(r.failed, [{ service: 'notion', label: 'Taak', error: null, accountGone: true }]);
  assert.equal(r.sent, 1, 'the other account goes on; the write that needed the unsent page went with it');
  assert.equal(r.remaining, 0);
  assert.ok(f.calls.slice(before).every((c) => c.acct !== 'abcdefghijk'));
});

test('accountKnown: connected or expired accounts stay; a disconnected one is gone', () => {
  const accounts = { google: { connected: true }, list: { google: [{ acct: 'main', main: true }, { acct: 'a0123456789' }], notion: [{ acct: '0' }, { acct: 'abcdefghijk', expired: true }], clickup: [] } };
  assert.equal(accountKnown(accounts, 'google', 'main'), true);
  assert.equal(accountKnown(accounts, 'gtasks', 'a0123456789'), true);
  assert.equal(accountKnown(accounts, 'google', 'azzzzzzzzzz'), false);
  assert.equal(accountKnown(accounts, 'notion', '0'), true);
  assert.equal(accountKnown(accounts, 'notion', 'abcdefghijk'), true, 'expired: it can be connected again');
  assert.equal(accountKnown(accounts, 'notion', 'azzzzzzzzzz'), false);
  assert.equal(accountKnown(accounts, 'clickup', '0'), false);
  assert.equal(accountKnown({ notion: { connected: true } }, 'notion', '0'), true, 'no lists: nothing is known');
  assert.equal(accountKnown(null, 'notion', '0'), true);
});

test('clear: the queue is emptied without sending (main sign-out)', async () => {
  const storage = memStorage();
  const f = fakeSend(offline);
  const counts = [];
  const ob = createOutbox({ storage, send: f.send, onChange: (n) => counts.push(n) });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p', body: { properties: {} } });
  assert.ok(storage.get('planner.outbox'));
  ob.clear();
  assert.equal(ob.count(), 0);
  assert.equal(storage.get('planner.outbox'), null);
  assert.equal(counts.at(-1), 0);
  const calls = f.calls.length;
  await ob.flush();
  assert.equal(f.calls.length, calls);
});

test('flush: a refused write is dropped and reported, with the writes for an unsent new item', async () => {
  let online = false;
  const f = fakeSend(() => (online ? { status: 400, data: { message: 'bad' } } : offline()));
  const ob = createOutbox({ storage: memStorage(), send: f.send, label: () => 'Nieuw' });
  const made = await ob.request('clickup', { method: 'POST', path: 'list/l/task', body: { name: 'Nieuw' } });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p', body: { properties: { Link: { url: made.data.id } } } });
  online = true;
  const r = await ob.flush();
  assert.equal(r.failed[0].error, 'bad');
  assert.equal(r.remaining, 0);
});

test('flush: a Google insert already made (409) counts as done', async () => {
  let online = false;
  const f = fakeSend((s, req) => (!online ? offline() : req.method === 'POST' ? { status: 409, data: {} } : { status: 200, data: {} }));
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { summary: 'x' } });
  online = true;
  const r = await ob.flush();
  assert.equal(r.sent, 1);
  assert.equal(r.failed.length, 0);
});

test('flush: a Google insert already made (409) still gets the change made while it waited', async () => {
  // The event reached Google at 20:00 but its answer was lost; then it was moved to 19:40.
  let online = false;
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    if (req.method === 'POST') return { status: 409, data: { error: { code: 409, message: 'The requested identifier already exists.' } } };
    return { status: 200, data: { id: 'x', updated: '2026-12-07T18:28:00Z' } };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  const made = await ob.request('google', { method: 'POST', path: 'calendars/c/events', query: { sendUpdates: 'none' }, body: { summary: 'Test', start: { dateTime: '2026-12-07T20:00:00+01:00' } } });
  const id = made.data.id;
  await ob.request('google', { method: 'PATCH', path: `calendars/c/events/${id}`, body: { start: { dateTime: '2026-12-07T19:40:00+01:00' } } });
  assert.equal(ob.count(), 1, 'the move waits in the create');
  online = true;
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.failed.length, r.remaining], [1, 0, 0]);
  const patch = f.calls.at(-1);
  assert.equal(patch.method, 'PATCH');
  assert.equal(patch.path, `calendars/c/events/${id}`);
  assert.deepEqual(patch.query, { sendUpdates: 'none' });
  assert.equal(patch.body.start.dateTime, '2026-12-07T19:40:00+01:00');
  assert.equal(patch.body.summary, 'Test');
  assert.equal(patch.body.id, undefined);
});

test('flush: a Google insert already made (409) and since deleted in Google is reported gone', async () => {
  let online = false;
  const f = fakeSend((s, req) => (!online ? offline() : req.method === 'POST' ? { status: 409, data: {} } : { status: 404, data: {} }));
  const ob = createOutbox({ storage: memStorage(), send: f.send, label: () => 'Test' });
  await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { summary: 'Test' } });
  online = true;
  const r = await ob.flush();
  assert.deepEqual(r.gone, [{ service: 'google', label: 'Test' }]);
  assert.equal(r.remaining, 0);
});

test('flush: no answer to the patch after a 409 keeps the write for the next try', async () => {
  let answer = offline;
  const f = fakeSend((s, req) => answer(req));
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { summary: 'Test' } });
  answer = (req) => (req.method === 'POST' ? { status: 409, data: {} } : offline());
  assert.equal((await ob.flush()).remaining, 1);
  answer = (req) => (req.method === 'POST' ? { status: 409, data: {} } : { status: 200, data: { id: 'x' } });
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.remaining], [1, 0]);
});

test('targets: which items have a queued write', async () => {
  const f = fakeSend(offline);
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('google', { method: 'DELETE', path: 'calendars/c/events/e1' });
  await ob.request('google', { method: 'POST', path: 'calendars/c/events/e2/move', query: { destination: 'd' } });
  assert.deepEqual([...ob.targets('google')], [['e1', 'delete'], ['e2', 'update']]);
});

test('replaceId: in strings, keys and nested values; dates stay dates', () => {
  const d = new Date(5);
  const out = replaceId({ 'notion:local-1': { id: 'local-1', at: d, list: ['x', 'local-1'] } }, 'local-1', 'real');
  assert.deepEqual(Object.keys(out), ['notion:real']);
  assert.equal(out['notion:real'].id, 'real');
  assert.equal(out['notion:real'].at, d);
  assert.deepEqual(out['notion:real'].list, ['x', 'real']);
});

test('overlay: queued items keep their local version, deleted ones stay away, new ones stay', () => {
  const loaded = [{ id: 'a', v: 'server' }, { id: 'b', v: 'server' }, { id: 'c', v: 'server' }];
  const local = [{ id: 'a', v: 'mine' }, { id: 'n', v: 'new' }];
  const targets = new Map([['a', 'update'], ['b', 'delete'], ['n', 'create']]);
  assert.deepEqual(overlay(loaded, local, targets), [{ id: 'c', v: 'server' }, { id: 'a', v: 'mine' }, { id: 'n', v: 'new' }]);
  assert.equal(overlay(loaded, local, new Map()), loaded);
});

test('pack and unpack dates for the offline copy', () => {
  const v = { events: [{ start: new Date(1000), title: 'x', n: null }] };
  const back = unpackDates(JSON.parse(JSON.stringify(packDates(v))));
  assert.deepEqual(back, v);
  assert.ok(back.events[0].start instanceof Date);
});

test('toGoogleRaw: an event read back gives the same event', () => {
  const raw = { id: 'e', summary: 'S', description: 'D', location: 'L', start: { dateTime: '2026-03-02T10:00:00+01:00' }, end: { dateTime: '2026-03-02T11:00:00+01:00' }, attendees: [{ email: 'a@x.be', self: true, responseStatus: 'accepted' }], status: 'confirmed', transparency: 'transparent', htmlLink: 'h', eventType: 'default', reminders: { useDefault: true }, hangoutLink: 'https://meet.google.com/x', organizer: { self: true } };
  const ev = fromGoogle(raw, 'c');
  assert.deepEqual(fromGoogle(toGoogleRaw(ev), 'c'), ev);
  const day = fromGoogle({ id: 'd', start: { date: '2026-03-02' }, end: { date: '2026-03-03' } }, 'c');
  assert.deepEqual(fromGoogle(toGoogleRaw(day), 'c'), day);
});

test('queued event patches keep the other extended properties', () => {
  const a = { extendedProperties: { private: { plannerProject: 'p1', plannerAutoColor: '7' } } };
  const b = { colorId: '4', extendedProperties: { private: { plannerAutoColor: '' } } };
  assert.deepEqual(mergeBodies(a, b), { colorId: '4', extendedProperties: { private: { plannerProject: 'p1', plannerAutoColor: '' } } });
});

test('two windows on one queue: neither overwrites the other, and each write is sent once', async () => {
  const storage = memStorage();
  let online = false;
  const { send, calls } = fakeSend((service, req) => (online ? { status: 200, data: { id: `real-${req.body?.n ?? 'x'}` } } : offline()));
  let busy = false;
  const alone = async (_name, fn, other) => {
    if (busy) return other;
    busy = true;
    try {
      return await fn();
    } finally {
      busy = false;
    }
  };
  const a = createOutbox({ storage, send, alone });
  const b = createOutbox({ storage, send, alone });
  await a.request('notion', { method: 'POST', path: 'pages', body: { n: 1 } });
  await b.request('notion', { method: 'POST', path: 'pages', body: { n: 2 } });
  await a.request('notion', { method: 'POST', path: 'pages', body: { n: 3 } });
  assert.equal(b.count(), 3);
  online = true;
  calls.length = 0;
  const [x, y] = await Promise.all([a.flush(), b.flush()]);
  assert.equal(x.sent + y.sent, 3);
  assert.deepEqual(calls.map((c) => c.body.n), [1, 2, 3]);
  assert.equal(storage.get('planner.outbox'), null);
  assert.equal(b.count(), 0);
});

test('a change made in another window while a write is being sent is not merged into it', async () => {
  const storage = memStorage();
  let online = false;
  let during = null;
  const { send, calls } = fakeSend(async (service, req) => {
    if (!online) return offline();
    if (req.method !== 'PATCH') return { status: 200, data: { id: 'p1', last_edited_time: new Date(0).toISOString() } };
    const run = during;
    during = null;
    await run?.();
    return { status: 200, data: { id: 'p1', last_edited_time: new Date(0).toISOString() } };
  });
  const a = createOutbox({ storage, send });
  const b = createOutbox({ storage, send });
  const patch = (n) => ({ method: 'PATCH', path: 'pages/p1', body: { properties: { n } } });
  await a.request('notion', patch(1));
  online = true;
  during = () => b.request('notion', patch(2));
  calls.length = 0;
  await a.flush();
  assert.deepEqual(calls.filter((c) => c.method === 'PATCH').map((c) => c.body.properties.n), [1, 2]);
  assert.equal(a.count(), 0);
});

test('a storage that is full: the queue goes on in memory', async () => {
  let online = false;
  const { send } = fakeSend(() => (online ? { status: 200, data: { id: 'r' } } : offline()));
  const box = createOutbox({ storage: { get: () => null, set: () => false }, send });
  await box.request('notion', { method: 'POST', path: 'pages', body: {} });
  await box.request('notion', { method: 'POST', path: 'pages', body: {} });
  assert.equal(box.count(), 2);
  online = true;
  assert.equal((await box.flush()).sent, 2);
  assert.equal(box.count(), 0);
});

test('another window sees that the waiting changes were sent', async () => {
  const storage = memStorage();
  let online = false;
  const { send } = fakeSend(() => (online ? { status: 200, data: { id: 'e' } } : offline()));
  const a = createOutbox({ storage, send });
  const seen = [];
  const b = createOutbox({ storage, send, onChange: (n) => seen.push(n) });
  await a.request('google', { method: 'PATCH', path: 'calendars/c/events/e', body: { summary: 'A' } });
  assert.equal(b.count(), 1);
  online = true;
  await a.flush();
  await b.flush();
  assert.deepEqual(seen, [1, 0]);
});

test('a create of an event that waits already takes the place of its waiting changes', async () => {
  const storage = memStorage();
  let online = false;
  const { send, calls } = fakeSend((service, req) => (!online ? offline() : req.method === 'GET' || !req.method ? { status: 404, data: {} } : { status: 200, data: { id: 'e' } }));
  const box = createOutbox({ storage, send });
  await box.request('google', { method: 'PATCH', path: 'calendars/c/events/e', body: { status: 'confirmed' } });
  const res = await box.request('google', { method: 'POST', path: 'calendars/c/events', body: { id: 'e', summary: 'A', status: 'confirmed' } });
  assert.equal(res.data.summary, 'A');
  online = true;
  calls.length = 0;
  const report = await box.flush();
  assert.deepEqual([report.sent, report.gone, box.count()], [1, [], 0]);
  assert.deepEqual(calls.map((c) => (c.req || c[1] || c).method), ['POST']);
});
