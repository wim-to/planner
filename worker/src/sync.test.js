import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { AccountWriter, storageKey } from './sync.js';

const ORIGIN = 'https://planner.example.dev';

function memoryKv() {
  const map = new Map();
  return {
    map,
    async get(key, type) {
      const value = map.get(key);
      return value == null ? null : type === 'json' ? JSON.parse(value) : value;
    },
    async put(key, value) {
      map.set(key, value);
    },
  };
}

/** Google's tokeninfo: token "good-<sub>" belongs to Planner, "other" to another app. */
function google() {
  const calls = [];
  const fetchImpl = async (url) => {
    calls.push(String(url));
    const token = new URL(url).searchParams.get('access_token');
    if (token.startsWith('good-')) return new Response(JSON.stringify({ azp: 'planner-id', aud: 'planner-id', sub: token.slice(5) }));
    // An extra Google account's sign-in: Planner's client, but without the profile scope.
    if (token === 'extra') return new Response(JSON.stringify({ azp: 'planner-id', aud: 'planner-id', sub: 'x1', scope: 'openid https://www.googleapis.com/auth/userinfo.email https://www.googleapis.com/auth/calendar.events' }));
    if (token === 'main') return new Response(JSON.stringify({ azp: 'planner-id', aud: 'planner-id', sub: 'm1', scope: 'openid https://www.googleapis.com/auth/userinfo.email https://www.googleapis.com/auth/userinfo.profile https://www.googleapis.com/auth/calendar.events' }));
    if (token === 'other') return new Response(JSON.stringify({ azp: 'someone-else', aud: 'someone-else', sub: '9' }));
    return new Response('{"error":"invalid_token"}', { status: 400 });
  };
  return { calls, fetchImpl };
}

const req = (path, { method = 'GET', token, body } = {}) =>
  new Request(`${ORIGIN}${path}`, {
    method,
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body),
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });

test('a document is saved per Google account and read back', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  const g = google();
  assert.equal((await handleRequest(req('/sync/settings', { token: 'good-a1' }), env, g.fetchImpl)).status, 404);
  const put = await handleRequest(req('/sync/settings', { method: 'PUT', token: 'good-a1', body: { data: { theme: 'dark' }, baseUpdatedAt: 0 } }), env, g.fetchImpl);
  assert.equal(put.status, 200);
  const { updatedAt } = await put.json();
  assert.ok(updatedAt > 0);
  const got = await handleRequest(req('/sync/settings', { token: 'good-a1' }), env, g.fetchImpl);
  assert.deepEqual(await got.json(), { updatedAt, data: { theme: 'dark' } });
  assert.ok(env.SYNC.map.has(storageKey('a1', 'settings')));
  // Another account sees nothing.
  assert.equal((await handleRequest(req('/sync/settings', { token: 'good-b2' }), env, g.fetchImpl)).status, 404);
});

test('a save based on an older version is refused with the newer one', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  const g = google();
  const first = await (await handleRequest(req('/sync/planning', { method: 'PUT', token: 'good-a1', body: { data: { plans: { x: 1 } } } }), env, g.fetchImpl)).json();
  const stale = await handleRequest(req('/sync/planning', { method: 'PUT', token: 'good-a1', body: { data: { plans: {} }, baseUpdatedAt: first.updatedAt - 1 } }), env, g.fetchImpl);
  assert.equal(stale.status, 409);
  assert.deepEqual((await stale.json()).data, { plans: { x: 1 } });
  const ok = await handleRequest(req('/sync/planning', { method: 'PUT', token: 'good-a1', body: { data: { plans: {} }, baseUpdatedAt: first.updatedAt } }), env, g.fetchImpl);
  assert.equal(ok.status, 200);
  assert.ok((await ok.json()).updatedAt > first.updatedAt);
});

test('missing, foreign and invalid tokens, unknown documents and bad bodies are refused', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  const g = google();
  const cases = [
    [req('/sync/settings'), 401],
    [req('/sync/settings', { token: 'other' }), 401],
    [req('/sync/settings', { token: 'bad' }), 401],
    [req('/sync/tokens', { token: 'good-a1' }), 404],
    [req('/sync/settings', { method: 'DELETE', token: 'good-a1' }), 405],
    [req('/sync/settings', { method: 'PUT', token: 'good-a1', body: 'not json' }), 400],
    [req('/sync/settings', { method: 'PUT', token: 'good-a1', body: { nothing: true } }), 400],
    [req('/sync/settings', { method: 'PUT', token: 'good-a1', body: { data: [{ a: 1 }] } }), 400],
    [req('/sync/settings', { method: 'PUT', token: 'good-a1', body: { data: 'text' } }), 400],
    [req('/sync/settings', { method: 'PUT', token: 'good-a1', body: { data: { big: 'x'.repeat(300 * 1024) } } }), 413],
  ];
  for (const [r, status] of cases) assert.equal((await handleRequest(r, env, g.fetchImpl)).status, status, `${r.method} ${r.url}`);
  assert.equal(env.SYNC.map.size, 0);
  assert.equal((await handleRequest(req('/sync/settings', { token: 'good-a1' }), { GOOGLE_CLIENT_ID: 'planner-id' }, g.fetchImpl)).status, 503);
});

test('Google is asked once per token within a few minutes', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  const g = google();
  await handleRequest(req('/sync/settings', { token: 'good-cache' }), env, g.fetchImpl);
  await handleRequest(req('/sync/settings', { token: 'good-cache' }), env, g.fetchImpl);
  assert.equal(g.calls.filter((u) => u.includes('good-cache')).length, 1);
});

test('an extra Google account\'s token is not a Planner account', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  const g = google();
  assert.equal((await handleRequest(req('/sync/settings', { token: 'extra' }), env, g.fetchImpl)).status, 401);
  assert.equal((await handleRequest(req('/sync/settings', { method: 'PUT', token: 'extra', body: { data: { a: 1 } } }), env, g.fetchImpl)).status, 401);
  // The main sign-in carries profile.
  assert.equal((await handleRequest(req('/sync/settings', { token: 'main' }), env, g.fetchImpl)).status, 404);
});

/** The WRITER binding: one AccountWriter per name, as Cloudflare keeps one object per id. */
function writers(env) {
  const made = new Map();
  return {
    made,
    idFromName: (name) => name,
    get(id) {
      if (!made.has(id)) made.set(id, new AccountWriter({}, env));
      const writer = made.get(id);
      return { fetch: (url, init) => writer.fetch(new Request(url, init)) };
    },
  };
}

/** KV that takes a moment for every read and write, so two saves at once really overlap. */
function slowKv() {
  const kv = memoryKv();
  const pause = () => new Promise((resolve) => setTimeout(resolve, 5));
  return {
    map: kv.map,
    async get(key, type) {
      await pause();
      return kv.get(key, type);
    },
    async put(key, value) {
      await pause();
      return kv.put(key, value);
    },
  };
}

const save = (env, g, token, data, base) => handleRequest(req('/sync/planning', { method: 'PUT', token, body: { data, baseUpdatedAt: base } }), env, g.fetchImpl);

test('two devices saving at the same moment: one is stored, the other gets it back to merge', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: slowKv() };
  env.WRITER = writers(env);
  const g = google();
  const first = await (await save(env, g, 'good-a1', { plans: { start: 1 } }, 0)).json();
  const [a, b] = await Promise.all([
    save(env, g, 'good-a1', { plans: { phone: 1 } }, first.updatedAt),
    save(env, g, 'good-a1', { plans: { pc: 1 } }, first.updatedAt),
  ]);
  assert.deepEqual([a.status, b.status].sort(), [200, 409]);
  const winner = a.status === 200 ? { plans: { phone: 1 } } : { plans: { pc: 1 } };
  const refused = await (a.status === 409 ? a : b).json();
  assert.deepEqual(refused.data, winner);
  assert.deepEqual(JSON.parse(env.SYNC.map.get(storageKey('a1', 'planning'))).data, winner);
  // Each account has its own writer; another account is not held up or mixed in.
  assert.equal((await save(env, g, 'good-b2', { plans: {} }, 0)).status, 200);
  assert.deepEqual([...env.WRITER.made.keys()], ['a1', 'b2']);
});

test('a save right after another is checked against it, also while KV still shows the older version', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  env.WRITER = writers(env);
  const g = google();
  const first = await (await save(env, g, 'good-a1', { plans: { start: 1 } }, 0)).json();
  // KV answers with the first version for a while after the second save.
  const old = env.SYNC.map.get(storageKey('a1', 'planning'));
  const second = await (await save(env, g, 'good-a1', { plans: { phone: 1 } }, first.updatedAt)).json();
  env.SYNC.map.set(storageKey('a1', 'planning'), old);
  const stale = await save(env, g, 'good-a1', { plans: { pc: 1 } }, first.updatedAt);
  assert.equal(stale.status, 409);
  assert.deepEqual(await stale.json(), { updatedAt: second.updatedAt, data: { plans: { phone: 1 } } });
  const merged = await save(env, g, 'good-a1', { plans: { phone: 1, pc: 1 } }, second.updatedAt);
  assert.equal(merged.status, 200);
  assert.ok((await merged.json()).updatedAt > second.updatedAt);
});

test('when the writer cannot be reached the save is refused for now and nothing is stored around it', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  env.WRITER = { idFromName: (name) => name, get: () => ({ fetch: async () => { throw new Error('overloaded'); } }) };
  const g = google();
  const put = await save(env, g, 'good-a1', { plans: { x: 1 } }, 0);
  assert.equal(put.status, 503);
  assert.equal(env.SYNC.map.get(storageKey('a1', 'planning')), undefined);
  env.WRITER = { idFromName: (name) => name, get: () => ({ fetch: async () => new Response('{"error":"storage_error"}', { status: 500 }) }) };
  assert.equal((await save(env, g, 'good-a1', { plans: { x: 2 } }, 0)).status, 503);
  assert.equal(env.SYNC.map.get(storageKey('a1', 'planning')), undefined);
});

test('a save on a document that is gone says so through the writer too, so the app can make it again', async () => {
  const env = { GOOGLE_CLIENT_ID: 'planner-id', SYNC: memoryKv() };
  env.WRITER = writers(env);
  const put = await save(env, google(), 'good-a1', { plans: { x: 1 } }, 5);
  assert.equal(put.status, 503);
  assert.deepEqual(await put.json(), { error: 'no_document' });
});

test('the writer keeps nothing of its own and refuses what is not a save', async () => {
  const ctx = { storage: { put() { throw new Error('the writer must not store'); } } };
  const env = { SYNC: memoryKv() };
  const writer = new AccountWriter(ctx, env);
  const post = (body) => writer.fetch(new Request('https://writer/', { method: 'POST', body: JSON.stringify(body) }));
  assert.equal((await post({ key: 'u:a1:planning', data: { a: 1 }, base: 0 })).status, 200);
  assert.equal((await post({ nothing: true })).status, 400);
  assert.equal((await writer.fetch(new Request('https://writer/', { method: 'POST', body: 'x' }))).status, 400);
  // A failing store answers 500 and does not block the next save.
  const put = env.SYNC.put;
  env.SYNC.put = async () => { throw new Error('KV down'); };
  assert.equal((await post({ key: 'u:a1:settings', data: { a: 1 }, base: 0 })).status, 500);
  env.SYNC.put = put;
  assert.equal((await post({ key: 'u:a1:settings', data: { a: 1 }, base: 0 })).status, 200);
});
