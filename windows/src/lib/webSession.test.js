import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { createPkce, readCallback, sessionFrom, startUrl } from './pkce.js';
import { buildWebUrl, createWebSessions } from './webSession.js';

const ORIGIN = 'https://planner.wim.to';
function memStorage() {
  const m = {};
  return { get: (k) => (k in m ? m[k] : null), set: (k, v) => (m[k] = v), m };
}
const reply = (status, body) => ({ status, json: async () => body, text: async () => (body === undefined ? '' : JSON.stringify(body)) });

test('PKCE: the challenge is the base64url sha256 of the verifier', async () => {
  const { verifier, challenge } = await createPkce();
  assert.match(verifier, /^[A-Za-z0-9_-]{43}$/);
  assert.equal(challenge, createHash('sha256').update(verifier).digest('base64url'));
});

test('the start page and the callback for the web', () => {
  const u = new URL(startUrl(ORIGIN, 'google', 'CH'));
  assert.equal(u.pathname, '/auth/google/start');
  assert.equal(u.searchParams.get('platform'), 'web');
  assert.equal(u.searchParams.get('challenge'), 'CH');
  assert.deepEqual(readCallback('?service=notion&code=C&state=S'), { service: 'notion', code: 'C', state: 'S' });
  assert.deepEqual(readCallback('?service=clickup&error=access_denied'), { service: 'clickup', error: 'access_denied' });
  assert.equal(readCallback('?service=evil&code=C&state=S'), null);
  assert.equal(readCallback(''), null);
});

test('sessionFrom keeps the refresh token and the Notion workspace', () => {
  assert.deepEqual(sessionFrom('google', { access_token: 'a', expires_in: 60 }, { refreshToken: 'r' }, 1000), { accessToken: 'a', refreshToken: 'r', expiresAt: 61000 });
  assert.equal(sessionFrom('notion', { access_token: 'a', workspace_name: 'W' }).workspaceName, 'W');
});

test('web addresses: Google direct, Notion and ClickUp through the same origin', () => {
  assert.equal(buildWebUrl('google', ORIGIN, 'users/me/calendarList', { maxResults: 5 }), 'https://www.googleapis.com/calendar/v3/users/me/calendarList?maxResults=5');
  assert.equal(buildWebUrl('notion', ORIGIN, 'databases/x/query'), `${ORIGIN}/api/notion/databases/x/query`);
  assert.equal(buildWebUrl('clickup', ORIGIN, 'team/1/task', { 'space_ids[]': ['a', 'b'] }), `${ORIGIN}/api/clickup/team/1/task?space_ids%5B%5D=a&space_ids%5B%5D=b`);
  assert.equal(buildWebUrl('sync', ORIGIN, 'settings'), `${ORIGIN}/sync/settings`);
  assert.throws(() => buildWebUrl('google', ORIGIN, '../x'));
  assert.throws(() => buildWebUrl('google', ORIGIN, '//evil.example/x'));
});

test('redeem stores the session; requests carry the right header', async () => {
  const storage = memStorage();
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push({ url, init });
    if (url.endsWith('/auth/clickup/token')) return reply(200, { access_token: 'cu' });
    return reply(200, { ok: true });
  };
  const s = createWebSessions({ storage, fetchImpl, origin: ORIGIN });
  await s.redeem('clickup', { code: 'C', state: 'S' }, 'V');
  assert.deepEqual(JSON.parse(calls[0].init.body), { code: 'C', state: 'S', verifier: 'V' });
  assert.equal(s.accounts().clickup.connected, true);
  const res = await s.request('clickup', { path: 'user' });
  assert.equal(res.status, 200);
  assert.equal(calls[1].init.headers.Authorization, 'cu');
  assert.equal(calls[1].url, `${ORIGIN}/api/clickup/user`);
});

test('a 401 renews the Google token once and retries; a refused renewal asks to sign in again', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'old', refreshToken: 'r', expiresAt: null });
  let answers = [reply(401, {}), reply(200, { access_token: 'new', expires_in: 3600 }), reply(200, { items: [] })];
  const seen = [];
  const s = createWebSessions({ storage, fetchImpl: async (url, init) => (seen.push([url, init.headers?.Authorization]), answers.shift()), origin: ORIGIN });
  const res = await s.request('sync', { path: 'settings' });
  assert.equal(res.status, 200);
  assert.equal(seen[2][1], 'Bearer new');
  answers = [reply(401, {}), reply(400, { error: 'invalid_grant' })];
  const again = await s.request('google', { path: 'users/me/calendarList' });
  assert.equal(again.status, 401);
  assert.deepEqual(s.accounts().google, { connected: false, expired: true });
});

test('no sign-in: requests answer 401 without calling the network', async () => {
  const s = createWebSessions({ storage: memStorage(), fetchImpl: async () => assert.fail(), origin: ORIGIN });
  assert.equal((await s.request('notion', { path: 'users' })).status, 401);
});

test('calendar sync on the web: the session adds the refresh token to PUT /calsync/token', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'g', refreshToken: 'r', expiresAt: null });
  const seen = [];
  const s = createWebSessions({ storage, fetchImpl: async (url, init) => (seen.push([url, init]), reply(200, { enabled: true })), origin: ORIGIN });
  await s.request('calsync', { method: 'PUT', path: 'token' });
  assert.equal(seen[0][0], `${ORIGIN}/calsync/token`);
  assert.equal(seen[0][1].body, '{"refresh_token":"r"}');
  assert.equal(seen[0][1].headers.Authorization, 'Bearer g');
});
