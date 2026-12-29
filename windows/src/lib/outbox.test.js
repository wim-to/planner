import { test } from 'node:test';
import assert from 'node:assert/strict';
import { accountKnown, accountOf, changedAfter, createOutbox, describe, isMadeFrom, lookupRequest, isGoogleRateLimit, isTempId, isTransient, queueKey, mergeBodies, newEventId, optimisticAnswer, overlay, packDates, readProperties, replaceId, unpackDates } from './outbox.js';
import { fromGoogle, toGoogleRaw } from './google.js';
import { madeBy } from './outboxFields.js';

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

test('an item made offline: changes go into its create; deleted it is never made, unless the delete is undone', async () => {
  let online = false;
  const f = fakeSend((service, req) => (online ? { status: 200, data: { id: req.method === 'POST' ? 'real' : 'other' } } : offline()));
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  // Behind a write that waits, so the create itself was never sent.
  await ob.request('notion', { method: 'PATCH', path: 'pages/other', body: { properties: {} } });
  const made = await ob.request('notion', { method: 'POST', path: 'pages', body: { parent: { database_id: 'db' }, properties: { Name: { title: [{ text: { content: 'T' } }] } } } });
  const id = made.data.id;
  assert.ok(isTempId(id));
  await ob.request('notion', { method: 'PATCH', path: `pages/${id}`, body: { properties: { Status: { status: { name: 'Klaar' } } } } });
  assert.equal(ob.count(), 2);
  assert.deepEqual(Object.keys(ob.list()[1].req.body.properties), ['Name', 'Status']);
  await ob.request('notion', { method: 'PATCH', path: `pages/${id}`, body: { archived: true } });
  assert.equal(ob.targets('notion').get(id), 'delete');
  // Undo: the page is made after all, with everything it held.
  await ob.request('notion', { method: 'PATCH', path: `pages/${id}`, body: { archived: false } });
  assert.equal(ob.targets('notion').get(id), 'create');
  assert.deepEqual(Object.keys(ob.list()[1].req.body.properties), ['Name', 'Status']);
  assert.ok(!('archived' in ob.list()[1].req.body));
  await ob.request('notion', { method: 'PATCH', path: `pages/${id}`, body: { archived: true } });
  online = true;
  f.calls.length = 0;
  await ob.flush();
  assert.equal(ob.count(), 0);
  assert.ok(!f.calls.some((c) => (c.req || c).method === 'POST'), 'never made');
});

test('moving an event made offline creates it in the other calendar', async () => {
  const f = fakeSend(offline);
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  // Behind a write that waits, so the create itself was never sent.
  await ob.request('google', { method: 'PATCH', path: 'calendars/a/events/other', body: { summary: 'Y' } });
  const made = await ob.request('google', { method: 'POST', path: 'calendars/a/events', body: { summary: 'X' } });
  await ob.request('google', { method: 'POST', path: `calendars/a/events/${made.data.id}/move`, query: { destination: 'b@x.be' } });
  assert.equal(ob.count(), 2);
  assert.equal(ob.list()[1].req.path, 'calendars/b%40x.be/events');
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

test('an event that names a routine by its id without dash gets the real one, and goes with it when dropped', async () => {
  for (const real of ['real-1', null]) {
    let online = false;
    const f = fakeSend((x, req) => (!online ? offline() : req.path === 'pages' && !real ? { status: 400, data: {} } : { status: 200, data: { id: real || 'e', last_edited_time: new Date(0).toISOString(), updated: new Date(0).toISOString() } }));
    const ob = createOutbox({ storage: memStorage(), send: f.send });
    const { data: { id } } = await ob.request('notion', { method: 'POST', path: 'pages', body: { properties: {} } });
    const bare = id.replace(/-/g, '');
    await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { id: `rt${bare}0700`, summary: 'Pil', extendedProperties: { private: { plannerRoutine: bare } } } });
    online = true;
    f.calls.length = 0;
    await ob.flush();
    const events = f.calls.filter((c) => c.service === 'google' && c.method === 'POST');
    assert.equal(JSON.stringify(events).includes(bare), false);
    assert.equal(events.length, real ? 1 : 0);
    if (real) assert.equal(events[0].body.extendedProperties.private.plannerRoutine, 'real1');
  }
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

test('flush: what was made here just before is not a change made elsewhere', async () => {
  let online = true;
  let t = 1000;
  // This device's clock is some minutes behind Notion's.
  const stamp = new Date(300000).toISOString();
  const f = fakeSend((s, req) => {
    if (!online) return offline();
    return { status: 200, data: { id: 'p1', properties: { Naam: { id: 't', type: 'title', title: [] } }, last_edited_time: req.method === 'PATCH' ? new Date(t).toISOString() : stamp } };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send, now: () => t });
  await ob.request('notion', { method: 'POST', path: 'pages', body: { parent: { database_id: 'd' }, properties: {} } });
  online = false;
  t = 1200;
  await ob.request('notion', { method: 'PATCH', path: 'pages/p1', body: { properties: { Naam: { title: [{ type: 'text', text: { content: 'x' } }] } } } });
  online = true;
  t = 5000;
  const r = await ob.flush();
  assert.equal(r.sent, 1);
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
  for (const status of [400, 403, 404]) assert.equal(isTransient(status, 'notion', null), false);
  // Notion's 409 is two changes at once ("try again"); Google's is an id that is already in use.
  assert.deepEqual([isTransient(409, 'notion', null), isTransient(409, 'google', null)], [true, false]);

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
  // What accounts() answers while the main sign-in is expired (lib/webSession.js, electron/auth.cjs).
  const expired = { google: { connected: false, expired: true }, list: { google: [], notion: [], clickup: [], toggl: [] } };
  for (const service of ['google', 'gtasks', 'notion', 'clickup']) assert.equal(accountKnown(expired, service, 'a0123456789'), true, 'the main sign-in expired: the writes wait for it');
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

test('flush: Notion busy with another change (409) is tried again, not dropped', async () => {
  let answer = () => offline();
  const f = fakeSend(() => answer());
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  await ob.request('notion', { method: 'PATCH', path: 'pages/p', body: { properties: { Name: { title: [] } } } });
  answer = () => ({ status: 409, data: { code: 'conflict_error' } });
  let r = await ob.flush();
  assert.equal(r.failed.length, 0);
  assert.equal(r.remaining, 1);
  answer = () => ({ status: 200, data: { id: 'p' } });
  r = await ob.flush();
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
    return { status: 200, data: { id: 'x', summary: 'Test', start: { dateTime: '2026-12-07T19:00:00Z' }, updated: '2026-12-07T18:28:00Z' } };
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
  // Only what changed since the try that made it: the rest may have been changed elsewhere.
  assert.deepEqual(Object.keys(patch.body), ['start']);
});

test('flush: an event made by its second try, then changed back, gets the last title (audit 2026-12-23)', async () => {
  let mode = 'offline';
  let event = null;
  const f = fakeSend((s, req) => {
    if (mode === 'offline') return offline();
    if (req.method === 'POST') {
      if (event) return { status: 409, data: {} };
      event = { ...req.body, updated: new Date().toISOString() };
      return mode === 'lost' ? offline() : { status: 200, data: event };
    }
    if (req.method === 'PATCH') event = { ...event, ...req.body };
    return { status: 200, data: event };
  });
  const ob = createOutbox({ storage: memStorage(), send: f.send });
  const made = await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { summary: 'Overleg', location: 'Gent' } });
  const rename = (summary) => ob.request('google', { method: 'PATCH', path: `calendars/c/events/${made.data.id}`, body: { summary } });
  await rename('Middag');
  mode = 'lost';
  await ob.flush();
  assert.equal(event.summary, 'Middag', 'this try arrived, its answer did not');
  mode = 'offline';
  await rename('Overleg');
  mode = 'online';
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.conflicts.length, r.remaining], [1, 0, 0]);
  assert.equal(event.summary, 'Overleg');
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

// A service whose answers can get lost after it did the work (`lose`), or that is not reached at all (`down`).
function lossyNotion() {
  const net = { lose: false, down: false, refuse: null };
  const pages = [];
  const calls = [];
  let t = Date.parse('2026-12-22T10:00:20.000Z');
  const minute = () => new Date(Math.floor(t / 60000) * 60000).toISOString();
  const read = (props) => Object.fromEntries(Object.entries(props || {}).map(([k, v]) => [k, v.title ? { id: 'title', type: 'title', title: [{ plain_text: v.title[0].text.content, text: v.title[0].text }] } : v.date ? { type: 'date', date: { start: v.date.start.replace(':00+', ':00.000+'), end: null } } : v]));
  const send = async (service, req) => {
    calls.push(req);
    if (net.down) return offline();
    if (net.refuse) return net.refuse;
    let data;
    if (req.path === 'pages') {
      data = { id: `page-${pages.length + 1}`, archived: false, created_time: minute(), last_edited_time: minute(), properties: read(req.body.properties) };
      pages.push(data);
    } else if (/query$/.test(req.path)) {
      const [from, to] = req.body.filter.and.map((x) => Date.parse(Object.values(x.created_time)[0]));
      data = { results: pages.filter((p) => !p.archived && Date.parse(p.created_time) >= from && Date.parse(p.created_time) <= to), has_more: false };
    } else {
      const page = pages.find((p) => req.path === `pages/${p.id}`);
      if (!page) return { status: 404, data: {} };
      if (req.method === 'PATCH') Object.assign(page, { last_edited_time: minute(), ...('archived' in req.body ? { archived: req.body.archived } : {}), properties: { ...page.properties, ...read(req.body.properties) } });
      data = page;
    }
    return net.lose ? offline() : { status: 200, data: structuredClone(data) };
  };
  return { net, pages, calls, send, now: () => t, pause: async (ms) => (t += ms), later: (ms) => (t += ms) };
}
const newPage = (name, extra = {}) => ({ method: 'POST', path: 'pages', body: { parent: { database_id: 'db' }, properties: { Name: { title: [{ text: { content: name } }] }, Datum: { date: { start: '2026-12-22T11:00:00+01:00' } }, ...extra } } });
const live = (n) => n.pages.filter((p) => !p.archived);

test('a page whose answer got lost is found again, not made twice; its later changes are written', async () => {
  const n = lossyNotion();
  const remaps = [];
  const ob = createOutbox({ storage: memStorage(), ...n, onRemap: (a, b) => remaps.push([a, b]) });
  n.net.lose = true;
  const made = await ob.request('notion', newPage('Taak'));
  assert.equal(made.queued, true);
  await ob.request('notion', { method: 'PATCH', path: `pages/${made.data.id}`, body: { properties: { Status: { status: { name: 'Klaar' } } } } });
  n.net.lose = false;
  n.later(3 * 3600000);
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.conflicts.length, r.failed.length, r.remaining], [1, 0, 0, 0]);
  assert.equal(n.pages.length, 1);
  assert.equal(n.pages[0].properties.Status.status.name, 'Klaar');
  assert.deepEqual(remaps, [[made.data.id, 'page-1']]);
});

test('a page that never arrived is made once', async () => {
  const n = lossyNotion();
  const ob = createOutbox({ storage: memStorage(), ...n });
  n.net.down = true;
  await ob.request('notion', newPage('Taak'));
  await ob.flush();
  n.net.down = false;
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.remaining, n.pages.length], [1, 0, 1]);
});

test('an answer lost while sending the queue, also when the app closed then: still one page', async () => {
  const n = lossyNotion();
  const storage = memStorage();
  n.net.down = true;
  await createOutbox({ storage, ...n }).request('notion', newPage('Taak'));
  n.net.down = false;
  // The app closes between sending the page and its answer.
  const closing = createOutbox({ storage, ...n, send: async (s, req) => { const res = await n.send(s, req); return req.path === 'pages' ? new Promise(() => {}) : res; } });
  closing.flush();
  while (!n.pages.length) await new Promise((done) => setImmediate(done));
  n.later(10 * 60000);
  const r = await createOutbox({ storage, ...n }).flush();
  assert.deepEqual([r.sent, r.remaining, n.pages.length], [1, 0, 1]);
});

test('two pages with the same content stay two pages', async () => {
  const n = lossyNotion();
  const ob = createOutbox({ storage: memStorage(), ...n });
  await ob.request('notion', newPage('Taak'));
  n.net.down = true;
  await ob.request('notion', newPage('Taak'));
  await ob.request('notion', newPage('Taak'));
  n.net.down = false;
  await ob.flush();
  assert.equal(n.pages.length, 3);
});

test('a page made and deleted offline: deleted when it had arrived after all, never made when not', async () => {
  for (const arrived of [true, false]) {
    const n = lossyNotion();
    const ob = createOutbox({ storage: memStorage(), ...n });
    n.net[arrived ? 'lose' : 'down'] = true;
    const made = await ob.request('notion', newPage('Taak'));
    await ob.request('notion', { method: 'PATCH', path: `pages/${made.data.id}`, body: { archived: true } });
    assert.deepEqual([...ob.targets('notion').values()], ['delete']);
    n.net.lose = n.net.down = false;
    const r = await ob.flush();
    assert.deepEqual([r.failed.length, r.remaining, live(n).length, n.pages.length], [0, 0, 0, arrived ? 1 : 0]);
  }
});

test('undo of deleting a page that may have arrived keeps it', async () => {
  const n = lossyNotion();
  const ob = createOutbox({ storage: memStorage(), ...n });
  n.net.lose = true;
  const made = await ob.request('notion', newPage('Taak'));
  await ob.request('notion', { method: 'PATCH', path: `pages/${made.data.id}`, body: { archived: true } });
  await ob.request('notion', { method: 'PATCH', path: `pages/${made.data.id}`, body: { archived: false } });
  n.net.lose = false;
  await ob.flush();
  assert.deepEqual([live(n).length, n.pages.length, ob.count()], [1, 1, 0]);
});

test('the lookup itself gets no answer: the page waits; "too many calls" is not a lost answer', async () => {
  const n = lossyNotion();
  const ob = createOutbox({ storage: memStorage(), ...n });
  n.net.lose = true;
  await ob.request('notion', newPage('Taak'));
  assert.equal((await ob.flush()).remaining, 1);
  assert.equal(n.pages.length, 1, 'not sent again without knowing');
  n.net.lose = false;
  await ob.flush();
  assert.equal(n.pages.length, 1);

  const m = lossyNotion();
  const other = createOutbox({ storage: memStorage(), ...m });
  m.net.down = true;
  await other.request('notion', { method: 'PATCH', path: 'pages/x', body: { properties: {} } });
  await other.request('notion', newPage('Nieuw'));
  m.net.down = false;
  m.net.refuse = { status: 429, data: {} };
  await other.flush();
  assert.equal(other.list().at(-1).tried, undefined);
});

test('signing out while a page is looked for: nothing of it is sent or shown afterwards', async () => {
  const n = lossyNotion();
  const remaps = [];
  let ob;
  ob = createOutbox({ storage: memStorage(), ...n, onRemap: (...x) => remaps.push(x), send: async (s, req) => { const res = await n.send(s, req); if (/query$/.test(req.path)) ob.clear(); return res; } });
  n.net.lose = true;
  await ob.request('notion', newPage('Taak'));
  n.net.lose = false;
  await ob.flush();
  assert.deepEqual([remaps.length, n.pages.length, ob.count()], [0, 1, 0]);
});

test('an event made without an answer and then deleted or moved: gone, or in one calendar only', async () => {
  const run = async (after) => {
    let up = false;
    // calendar -> ids; the first insert arrives, its answer is lost.
    const cals = { a: new Set(), b: new Set() };
    const send = async (s, req) => {
      const [, cal, id, move] = req.path.match(/^calendars\/(\w)\/events(?:\/(\w+))?(\/move)?$/);
      if (!up && req.method !== 'POST') return offline();
      if (move) {
        if (!up) return offline();
        cals[cal].delete(id);
        cals[req.query.destination].add(id);
      } else if (req.method === 'POST') {
        if (cals[cal].has(req.body.id)) return { status: 409, data: {} };
        cals[cal].add(req.body.id);
      } else if (!cals[cal].has(id)) return { status: 404, data: {} };
      else if (req.method === 'DELETE') cals[cal].delete(id);
      return up ? { status: 200, data: { id: id || req.body.id, updated: new Date(0).toISOString() } } : offline();
    };
    const ob = createOutbox({ storage: memStorage(), send });
    const made = await ob.request('google', { method: 'POST', path: 'calendars/a/events', body: { summary: 'X' } });
    await ob.request('google', after(made.data.id));
    up = true;
    const r = await ob.flush();
    return [cals.a.size, cals.b.size, r.remaining, r.failed.length];
  };
  assert.deepEqual(await run((id) => ({ method: 'DELETE', path: `calendars/a/events/${id}` })), [0, 0, 0, 0]);
  assert.deepEqual(await run((id) => ({ method: 'POST', path: `calendars/a/events/${id}/move`, query: { destination: 'b' } })), [0, 1, 0, 0]);
});

/** Two calendars that hold event `e1` in the first; `up` false is offline, `refuse` a path that answers 403. */
function twoCalendars(event = {}) {
  const cals = { a: { e1: { id: 'e1', status: 'confirmed', summary: 'X', updated: '2026-01-02T10:00:00Z', ...event } }, b: {} };
  const net = { up: false, refuse: null };
  const send = async (s, req) => {
    if (!net.up) return offline();
    const [, cal, id, move] = req.path.match(/^calendars\/(\w)\/events(?:\/(\w+))?(\/move)?$/);
    if (net.refuse && move) return { status: 403, data: {} };
    if (!id) return cals[cal][req.body.id] ? { status: 409, data: {} } : { status: 200, data: (cals[cal][req.body.id] = { ...req.body }) };
    const e = cals[cal][id];
    if (!e) return { status: 404, data: {} };
    if (move) {
      cals[req.query.destination][id] = { ...e };
      e.status = 'cancelled';
      return { status: 200, data: cals[req.query.destination][id] };
    }
    if (req.method === 'DELETE') e.status = 'cancelled';
    if (req.method === 'PATCH') Object.assign(e, req.body);
    return { status: 200, data: { ...e } };
  };
  const ob = createOutbox({ storage: memStorage(), send, current: () => ({ ...cals.a.e1 }), now: () => Date.parse('2026-01-10T10:00:00Z') });
  const del = (cal) => ob.request('google', { method: 'DELETE', path: `calendars/${cal}/events/e1` });
  const undo = async (cal) => {
    await ob.request('google', { method: 'PATCH', path: `calendars/${cal}/events/e1`, body: { status: 'confirmed' } });
    if (ob.targets('google').has('e1')) await ob.request('google', { method: 'POST', path: `calendars/${cal}/events`, body: { id: 'e1', summary: 'X', status: 'confirmed' } });
  };
  const move = (cal, destination) => ob.request('google', { method: 'POST', path: `calendars/${cal}/events/e1/move`, query: { destination } });
  const shown = () => ['a', 'b'].filter((c) => cals[c].e1 && cals[c].e1.status !== 'cancelled').join('');
  return { ob, cals, net, del, undo, move, shown };
}

test('offline: deleted, undone and deleted again is deleted; moved in between it stays one event', async () => {
  for (const [steps, want] of [['DUD', ''], ['DUDU', 'a'], ['DUM', 'b'], ['DUMD', ''], ['DUMDU', 'b'], ['DUMDUM', 'a']]) {
    const f = twoCalendars();
    let cal = 'a';
    for (const x of steps) {
      if (x === 'D') await f.del(cal);
      if (x === 'U') await f.undo(cal);
      if (x === 'M') {
        const next = cal === 'a' ? 'b' : 'a';
        await f.move(cal, next);
        cal = next;
      }
    }
    f.net.up = true;
    const r = await f.ob.flush();
    assert.deepEqual([steps, f.shown(), r.remaining, r.failed.length], [steps, want, 0, 0]);
  }
});

test('an offline move goes through when somebody changed something else of the event meanwhile', async () => {
  const f = twoCalendars();
  await f.move('a', 'b');
  await f.ob.request('google', { method: 'PATCH', path: 'calendars/b/events/e1', body: { summary: 'New' } });
  Object.assign(f.cals.a.e1, { updated: '2026-01-10T11:00:00Z', attendees: [{ email: 'g@x.be', responseStatus: 'accepted' }] });
  f.net.up = true;
  const r = await f.ob.flush();
  assert.deepEqual([f.shown(), f.cals.b.e1.summary, f.cals.b.e1.attendees.length, r.conflicts.length, r.gone.length], ['b', 'New', 1, 0, 0]);
});

test('an offline move, then a rename or a delete: what somebody changed elsewhere meanwhile stays (audit 2026-12-23, round 1)', async () => {
  const theirs = { updated: '2026-01-10T11:00:00Z', summary: 'Theirs' };
  const f = twoCalendars();
  await f.move('a', 'b');
  await f.ob.request('google', { method: 'PATCH', path: 'calendars/b/events/e1', body: { summary: 'New' } });
  Object.assign(f.cals.a.e1, theirs);
  f.net.up = true;
  const r = await f.ob.flush();
  assert.deepEqual([f.shown(), f.cals.b.e1.summary, r.conflicts.length], ['b', 'Theirs', 1]);
  const g = twoCalendars();
  await g.move('a', 'b');
  await g.del('b');
  Object.assign(g.cals.a.e1, theirs);
  g.net.up = true;
  const d = await g.ob.flush();
  assert.deepEqual([g.shown(), g.cals.b.e1.summary, d.conflicts.length], ['b', 'Theirs', 1]);
});

test('a refused move: the changes that came after it reach the event where it still is', async () => {
  const f = twoCalendars();
  await f.move('a', 'b');
  await f.ob.request('google', { method: 'PATCH', path: 'calendars/b/events/e1', body: { summary: 'New' } });
  f.net.up = true;
  f.net.refuse = true;
  const r = await f.ob.flush();
  assert.deepEqual([f.shown(), f.cals.a.e1.summary, r.failed.length, r.gone.length], ['a', 'New', 1, 0]);
});

test('the server gave up waiting for the service (504, or 408 and 520-524 on the way): the write waits like one without an answer', async () => {
  for (const status of [504, 408, 520, 524]) {
    const f = fakeSend(() => ({ status, data: { error: 'timeout' } }));
    const ob = createOutbox({ storage: memStorage(), send: f.send });
    assert.equal((await ob.request('clickup', { method: 'POST', path: 'list/l/task', body: { name: 'n' } })).queued, true);
    assert.ok(ob.list()[0].tried);
  }
});

test('lookups: the items made around the try, per service, with the account of the create', () => {
  const at = Date.parse('2026-12-22T10:00:00Z');
  const q = lookupRequest('notion', { path: 'pages', body: { parent: { database_id: 'db' } }, acct: 'a0123456789' }, at);
  assert.equal(q.path, 'databases/db/query');
  assert.equal(q.acct, 'a0123456789');
  assert.deepEqual(q.body.filter.and.map((x) => x.created_time), [{ on_or_after: '2026-12-22T09:58:00.000Z' }, { on_or_before: '2026-12-22T10:05:00.000Z' }]);
  assert.equal(lookupRequest('notion', { path: 'pages', body: { parent: { page_id: 'p' } } }, at), null);
  const c = lookupRequest('clickup', { path: 'list/9/task' }, at);
  assert.deepEqual([c.path, c.query.date_created_gt, c.query.include_closed], ['list/9/task', at - 120000, true]);
  assert.equal(lookupRequest('gtasks', { path: 'lists/l/tasks' }, at).query.updatedMin, '2026-12-22T09:58:00.000Z');
});

test('made from: everything written has to match', () => {
  const item = { id: 'p', properties: { Name: { type: 'title', title: [{ plain_text: 'Ta' }, { plain_text: 'ak' }] }, Rel: { type: 'relation', relation: [{ id: 'ab-cd' }] }, D: { type: 'date', date: { start: '2026-12-22', end: null } }, S: { type: 'status', status: { id: '1', name: 'Bezig' } } } };
  const props = { Name: { title: [{ text: { content: 'Taak' } }] }, Rel: { relation: [{ id: 'abcd' }] }, D: { date: { start: '2026-12-22' } }, S: { status: { name: 'Bezig' } } };
  assert.equal(isMadeFrom('notion', { properties: props }, item), true);
  assert.equal(isMadeFrom('notion', { properties: { ...props, D: { date: { start: '2026-12-22T10:00:00Z' } } } }, item), false);
  assert.equal(isMadeFrom('notion', { properties: { ...props, D: { date: null } } }, item), false);
  assert.equal(isMadeFrom('notion', { properties: { ...props, S: { status: { name: 'Klaar' } } } }, item), false);
  assert.equal(isMadeFrom('notion', { properties: props }, { ...item, archived: true }), false);
  assert.equal(isMadeFrom('clickup', { name: 'n ', due_date: 1000 }, { id: 't', name: 'n', due_date: '15000000' }), true);
  assert.equal(isMadeFrom('clickup', { name: 'n', due_date: 1000, due_date_time: true }, { id: 't', name: 'n', due_date: '15000000' }), false);
  assert.equal(isMadeFrom('clickup', { name: 'n' }, { id: 't', name: 'n', due_date: '1' }), false);
  assert.equal(isMadeFrom('gtasks', { title: 'n', due: '2026-12-22T00:00:00.000Z' }, { id: 't', title: 'n', due: '2026-12-22T00:00:00.000Z', status: 'needsAction' }), true);
  assert.equal(isMadeFrom('gtasks', { title: 'n' }, { id: 't', title: 'n', status: 'completed' }), false);
});

test('a ClickUp task and a Google task whose answer got lost are found again too', async () => {
  for (const [service, path, body, later, list] of [
    ['clickup', 'list/9/task', { name: 'n' }, { method: 'PUT', path: (id) => `task/${id}`, body: { name: 'm' } }, 'tasks'],
    ['gtasks', 'lists/l/tasks', { title: 'n' }, { method: 'PATCH', path: (id) => `lists/l/tasks/${id}`, body: { title: 'm' } }, 'items'],
  ]) {
    let lose = true;
    const items = [];
    const send = async (s, req) => {
      let data;
      if (req.method === 'POST') items.push((data = { id: `t${items.length}`, status: 'needsAction', ...req.body }));
      else if (req.path === path) data = { [list]: items };
      else {
        data = items.find((x) => req.path.endsWith(`/${x.id}`));
        if (req.body) Object.assign(data, req.body);
      }
      return lose ? offline() : { status: 200, data: { ...data } };
    };
    const ob = createOutbox({ storage: memStorage(), send, pause: async () => {} });
    const made = await ob.request(service, { method: 'POST', path, body });
    await ob.request(service, { ...later, path: later.path(made.data.id) });
    lose = false;
    const r = await ob.flush();
    assert.deepEqual([r.remaining, items.length, items[0].name || items[0].title], [0, 1, 'm'], service);
  }
});

test('a timer started at any second is found again: Notion keeps times to the minute', async () => {
  const n = lossyNotion();
  const send = async (service, req) => {
    const res = await n.send(service, req);
    for (const page of n.pages) if (page.properties.Datum) page.properties.Datum.date.start = page.properties.Datum.date.start.replace(/T(\d\d:\d\d):\d\d/, 'T$1:00');
    return res;
  };
  const ob = createOutbox({ storage: memStorage(), ...n, send });
  n.net.lose = true;
  await ob.request('notion', newPage('Werk', { Datum: { date: { start: '2026-12-22T11:00:37+01:00' } } }));
  n.net.lose = false;
  await ob.flush();
  assert.equal(n.pages.length, 1);
  const page = { id: 'x', properties: { Datum: { type: 'date', date: { start: '2026-12-22T11:02:00.000+01:00' } } } };
  assert.equal(isMadeFrom('notion', { properties: { Datum: { date: { start: '2026-12-22T11:00:37+01:00' } } } }, page), false);
});

test('an older change without an answer never ends up over a newer one of the same item', async () => {
  const event = { id: 'e1', start: '09:00', updated: new Date(1000).toISOString() };
  let clock = 2000;
  const hung = [];
  const send = async (service, req) => {
    if (req.method === 'PATCH') {
      if (req.body.start === '10:00' && !hung.length) return new Promise((done) => hung.push(() => done(offline())));
      Object.assign(event, req.body, { updated: new Date(clock).toISOString() });
    }
    return { status: 200, data: { ...event } };
  };
  const ob = createOutbox({ storage: memStorage(), send, now: () => clock });
  const move = (start) => ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body: { start } });
  const first = move('10:00');
  const second = move('11:00');
  // Another item doesn't wait for it.
  assert.equal((await ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e2', body: {} })).status, 200);
  clock += 30000;
  hung[0]();
  await Promise.all([first, second]);
  clock += 1000;
  await ob.flush();
  assert.equal(event.start, '11:00');
  assert.equal(ob.count(), 0);
});

test('a change that waited for another one is not sent any more after signing out', async () => {
  const sent = [];
  let answer;
  const ob = createOutbox({ storage: memStorage(), send: (_s, req) => (sent.push(req.body), new Promise((done) => (answer = done))) });
  const patch = (body) => ob.request('google', { method: 'PATCH', path: 'calendars/c/events/e1', body });
  const first = patch({ a: 1 });
  const second = patch({ a: 2 });
  ob.clear();
  answer({ status: 200, data: {} });
  await first;
  await assert.rejects(second, /session-ended/);
  assert.deepEqual(sent, [{ a: 1 }]);
});

test('two windows: the one that made an item learns the real id from the one that sent it', async () => {
  const n = lossyNotion();
  const storage = memStorage();
  const seen = [];
  const a = createOutbox({ storage, ...n, onRemap: (temp, real) => seen.push([temp, real]) });
  const b = createOutbox({ storage, ...n });
  n.net.down = true;
  const { data } = await a.request('notion', newPage('Taak'));
  n.net.down = false;
  await b.flush();
  // An edit in the first window, still with the temporary id.
  const res = await a.request('notion', { method: 'PATCH', path: `pages/${data.id}`, body: { properties: { Status: { status: { name: 'Klaar' } } } } });
  assert.equal(res.status, 200);
  assert.deepEqual(seen, [[data.id, 'page-1']]);
  assert.equal(n.pages[0].properties.Status.status.name, 'Klaar');
  a.clear();
  assert.deepEqual(Object.keys(storage.m), []);
});

test("flush: an 'Altijd inplannen' series ended elsewhere since isn't brought back", async () => {
  for (const [id, minutes, back] of [['rtaaaabbbb0800', 10, false], ['rtaaaabbbb0800', -10, true], ['abcdef0800', 10, true]]) {
    let online = false;
    const updated = new Date(Date.now() + minutes * 60000).toISOString();
    const f = fakeSend((s, req) => (!online ? offline() : req.method === 'POST' ? { status: 409, data: {} } : { status: 200, data: { id, status: req.method === 'PATCH' ? 'confirmed' : 'cancelled', updated } }));
    const ob = createOutbox({ storage: memStorage(), send: f.send, label: () => 'Pillen' });
    await ob.request('google', { method: 'POST', path: 'calendars/c/events', body: { id, status: 'confirmed', summary: 'Pillen' } });
    online = true;
    const r = await ob.flush();
    assert.equal(f.calls.some((c) => c.method === 'PATCH'), back, `${id} ${minutes}`);
    assert.equal(r.remaining, 0);
  }
});

/** A fake ClickUp list: `net.down` gives no answer and does nothing, `net.lose` does the write and loses the answer. */
function fakeClickUp() {
  const tasks = [];
  const net = { down: false, lose: false };
  const calls = [];
  const send = async (service, req) => {
    const method = req.method || 'GET';
    calls.push(`${method} ${req.path}`);
    if (net.down) return offline();
    let res;
    const id = (req.path.match(/^task\/(.+)$/) || [])[1];
    const at = tasks.findIndex((x) => x.id === id);
    if (method === 'POST') {
      tasks.push({ id: `t${tasks.length + 1}`, date_created: '1000', date_updated: '1000', ...req.body });
      res = { status: 200, data: { ...tasks.at(-1) } };
    } else if (!id) res = { status: 200, data: { tasks: tasks.map((x) => ({ ...x })), last_page: true } };
    else if (at === -1) res = { status: 404, data: { err: 'Task not found, deleted', ECODE: 'ITEM_013' } };
    else if (method === 'DELETE') {
      tasks.splice(at, 1);
      res = { status: 204, data: null };
    } else {
      if (req.body) Object.assign(tasks[at], req.body);
      res = { status: 200, data: { ...tasks[at] } };
    }
    return net.lose ? offline() : res;
  };
  return { send, tasks, net, calls, pause: async () => {} };
}

test('describe: deleting a ClickUp task is a write that is queued', () => {
  assert.deepEqual(describe('clickup', { method: 'DELETE', path: 'task/t1' }), { action: 'delete', target: 't1', check: 'task/t1', stamp: 'date_updated' });
  assert.equal(optimisticAnswer('clickup', {}, describe('clickup', { method: 'DELETE', path: 'task/t1' }), { now: 0 }), null);
});

test('deleting a ClickUp task offline waits in the queue and is sent later', async () => {
  const c = fakeClickUp();
  c.tasks.push({ id: 'a', name: 'Oud', date_created: '1000', date_updated: '1000' });
  const ob = createOutbox({ storage: memStorage(), ...c });
  c.net.down = true;
  const res = await ob.request('clickup', { method: 'DELETE', path: 'task/a' });
  assert.deepEqual([res.status, res.queued, ob.count()], [200, true, 1]);
  assert.deepEqual([...ob.targets('clickup')], [['a', 'delete']]);
  c.net.down = false;
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.failed.length, r.remaining, c.tasks.length], [1, 0, 0, 0]);
});

test('a queued ClickUp delete of a task that is gone already counts as done', async () => {
  const c = fakeClickUp();
  const ob = createOutbox({ storage: memStorage(), ...c });
  c.net.down = true;
  await ob.request('clickup', { method: 'DELETE', path: 'task/a' });
  c.net.down = false;
  c.calls.length = 0;
  const r = await ob.flush();
  assert.deepEqual([r.sent, r.failed.length, r.gone.length, r.remaining], [1, 0, 0, 0]);
  assert.deepEqual(c.calls, ['GET task/a']);
});

test('a queued ClickUp delete gives way to a later change elsewhere', async () => {
  const c = fakeClickUp();
  c.tasks.push({ id: 'a', name: 'Oud', date_created: '1000', date_updated: '1000' });
  let clock = 5000;
  const ob = createOutbox({ storage: memStorage(), ...c, now: () => clock });
  c.net.down = true;
  await ob.request('clickup', { method: 'DELETE', path: 'task/a' });
  c.net.down = false;
  c.tasks[0].date_updated = '9000';
  clock = 10000;
  const r = await ob.flush();
  assert.deepEqual([r.conflicts.length, r.remaining, c.tasks.length], [1, 0, 1]);
});

test('a ClickUp task made and deleted offline: never made, or deleted when it had arrived after all', async () => {
  for (const arrived of [true, false]) {
    const c = fakeClickUp();
    const ob = createOutbox({ storage: memStorage(), ...c });
    c.net[arrived ? 'lose' : 'down'] = true;
    const made = await ob.request('clickup', { method: 'POST', path: 'list/9/task', body: { name: 'Nieuw' } });
    assert.equal(isTempId(made.data.id), true);
    const res = await ob.request('clickup', { method: 'DELETE', path: `task/${made.data.id}` });
    assert.equal(res.queued, true);
    assert.deepEqual([...ob.targets('clickup').values()], ['delete']);
    c.net.lose = c.net.down = false;
    c.calls.length = 0;
    const r = await ob.flush();
    assert.deepEqual([r.failed.length, r.remaining, c.tasks.length], [0, 0, 0], arrived ? 'arrived' : 'never sent');
    assert.equal(c.calls.some((x) => x.startsWith('POST')), false, 'never made (again)');
    assert.equal(c.calls.includes('DELETE task/t1'), arrived);
  }
});

test('which try made the event: one that emptied fields does not win from the one that arrived (audit 2026-12-23)', () => {
  const first = { at: 1, body: { summary: 'Overleg' } };
  const later = { at: 2, body: { summary: 'Nieuw', description: '', location: '' } };
  assert.equal(madeBy('google', { ...first, later: [later] }, { id: 'e', summary: 'Overleg' }).body.summary, 'Overleg');
  assert.equal(madeBy('google', { ...first, later: [later] }, { id: 'e', summary: 'Nieuw' }).body.summary, 'Nieuw');
});

test('time tracked on a task that was made and deleted offline is kept, without the task', async () => {
  for (const tried of [false, true]) {
    let online = false;
    const sent = [];
    const send = async (_, r) => {
      if (!online) return { status: 0, data: null };
      sent.push(r);
      if (JSON.stringify(r).includes('local-')) return { status: 400, data: {} };
      if (r.path.endsWith('/query')) return { status: 200, data: { results: [] } };
      return { status: 200, data: { id: 'made' } };
    };
    const ob = createOutbox({ storage: memStorage(), send });
    // Behind a write that waits, so the create itself was never sent.
    if (!tried) await ob.request('notion', { method: 'PATCH', path: 'pages/x', body: { properties: { A: { checkbox: true } } } });
    const task = (await ob.request('notion', { method: 'POST', path: 'pages', body: { parent: { database_id: 'tasks' }, properties: { Name: { title: [{ text: { content: 'T' } }] } } } })).data.id;
    await ob.request('notion', { method: 'POST', path: 'pages', body: { parent: { database_id: 'time' }, properties: { Name: { title: [{ text: { content: 'Work' } }] }, Task: { relation: [{ id: task }] } } } });
    await ob.request('notion', { method: 'PATCH', path: `pages/${task}`, body: { archived: true } });
    online = true;
    const r = await ob.flush();
    assert.deepEqual([r.failed.length, r.remaining], [0, 0]);
    assert.deepEqual(sent.filter((x) => x.path === 'pages').map((x) => [x.body.parent.database_id, 'Task' in x.body.properties]), [['time', false]]);
  }
});
