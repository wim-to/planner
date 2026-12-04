import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { storageKey } from './sync.js';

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
