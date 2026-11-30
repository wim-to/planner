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
  assert.equal(buildWebUrl('gtasks', ORIGIN, 'lists/L/tasks', { showCompleted: false }), 'https://www.googleapis.com/tasks/v1/lists/L/tasks?showCompleted=false');
  assert.equal(buildWebUrl('clickup', ORIGIN, 'team/1/task', { 'space_ids[]': ['a', 'b'] }), `${ORIGIN}/api/clickup/team/1/task?space_ids%5B%5D=a&space_ids%5B%5D=b`);
  assert.equal(buildWebUrl('sync', ORIGIN, 'settings'), `${ORIGIN}/sync/settings`);
  assert.equal(buildWebUrl('push', ORIGIN, 'timer'), `${ORIGIN}/push/timer`);
  assert.throws(() => buildWebUrl('google', ORIGIN, '../x'));
  assert.throws(() => buildWebUrl('google', ORIGIN, '//evil.example/x'));
});

test('redeem stores the session, hands it to the server; requests carry the right header', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'g', refreshToken: 'gr', expiresAt: null });
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push({ url, init });
    if (url.endsWith('/auth/clickup/token')) return reply(200, { access_token: 'cu' });
    if (url === `${ORIGIN}/tokens/clickup`) return reply(200, { access_token: 'cu', expires_at: null });
    return reply(200, { ok: true });
  };
  const s = createWebSessions({ storage, fetchImpl, origin: ORIGIN });
  await s.redeem('clickup', { code: 'C', state: 'S' }, 'V');
  assert.deepEqual(JSON.parse(calls[0].init.body), { code: 'C', state: 'S', verifier: 'V' });
  assert.equal(calls[1].init.method, 'PUT');
  assert.equal(calls[1].init.headers.Authorization, 'Bearer g');
  assert.equal(JSON.parse(calls[1].init.body).access_token, 'cu');
  assert.equal(s.accounts().clickup.connected, true);
  assert.equal(storage.get('planner.auth.clickup').server, true);
  const res = await s.request('clickup', { path: 'user' });
  assert.equal(res.status, 200);
  assert.equal(calls[2].init.headers.Authorization, 'cu');
  assert.equal(calls[2].url, `${ORIGIN}/api/clickup/user`);
});

test('Notion and ClickUp cannot connect without Google', async () => {
  const s = createWebSessions({ storage: memStorage(), fetchImpl: async () => assert.fail('no network'), origin: ORIGIN });
  await assert.rejects(s.redeem('notion', { code: 'C', state: 'S' }, 'V'), /google_required/);
});

/** A fake Planner server for /tokens plus the Notion pass-through; records every call. */
function tokenServer(entries = {}) {
  const calls = [];
  const server = { entries, expired: [], refreshAnswer: null, notionStatus: 200 };
  server.fetchImpl = async (url, init = {}) => {
    const method = init.method || 'GET';
    calls.push(`${method} ${url.replace(ORIGIN, '')}`);
    const body = init.body ? JSON.parse(init.body) : undefined;
    if (url === `${ORIGIN}/tokens`) {
      const out = { notion: server.entries.notion || null, clickup: server.entries.clickup || null, toggl: server.entries.toggl || null, expired: server.expired };
      return reply(200, out);
    }
    const m = /\/tokens\/(notion|clickup|toggl)(\/refresh)?$/.exec(url);
    if (m && m[2]) return server.refreshAnswer || reply(410, { error: 'expired' });
    if (m && method === 'PUT') {
      server.uploaded = body;
      server.entries[m[1]] = { access_token: body.access_token, expires_at: null, workspace_name: body.workspace_name };
      return reply(200, server.entries[m[1]]);
    }
    if (m && method === 'DELETE') {
      delete server.entries[m[1]];
      return reply(200, { ok: true });
    }
    if (url.startsWith(`${ORIGIN}/api/toggl/`)) return reply(init.headers.Authorization === `Basic ${btoa('goodkey123:api_token')}` ? 200 : 403, { email: 'wim@example.com' });
    if (url.startsWith(`${ORIGIN}/api/notion/`)) return reply(init.headers.Authorization === `Bearer ${server.good}` ? 200 : 401, {});
    return reply(404, {});
  };
  return { server, calls };
}

const withGoogle = () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'g', refreshToken: 'gr', expiresAt: null });
  return storage;
};

test('a new browser takes the Notion and ClickUp sign-ins from the server', async () => {
  const storage = withGoogle();
  const { server } = tokenServer({ notion: { access_token: 'n1', expires_at: 9e15, workspace_name: 'Werk' }, clickup: { access_token: 'cu', expires_at: null } });
  const changes = [];
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN, onChange: (c) => changes.push(`${c.service} ${c.reason}`) });
  assert.equal(s.accounts().notion.connected, false);
  await s.sync();
  assert.deepEqual(s.accounts().notion, { connected: true, workspaceName: 'Werk' });
  assert.equal(s.accounts().clickup.connected, true);
  assert.equal(await s.token('notion'), 'n1');
  assert.equal(storage.get('planner.auth.notion').refreshToken, undefined, 'no refresh token on the device');
  assert.deepEqual(changes, ['notion signedIn', 'clickup signedIn']);
});

test('an older sign-in on this device is uploaded once, with its refresh token, then dropped locally', async () => {
  const storage = withGoogle();
  storage.set('planner.auth.notion', { accessToken: 'old', refreshToken: 'nr', expiresAt: 2_000_000, workspaceName: 'Werk', workspaceId: 'w1' });
  const { server, calls } = tokenServer();
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN, now: () => 1_000_000 });
  await s.sync();
  assert.deepEqual(server.uploaded, { access_token: 'old', refresh_token: 'nr', expires_in: 1000, workspace_id: 'w1', workspace_name: 'Werk' });
  assert.equal(storage.get('planner.auth.notion').refreshToken, undefined);
  assert.equal(storage.get('planner.auth.notion').server, true);
  await s.sync();
  assert.equal(calls.filter((c) => c.startsWith('PUT')).length, 1, 'uploaded once');
});

test('disconnecting deletes on the server; other devices then drop it', async () => {
  const entries = { notion: { access_token: 'n1', expires_at: null } };
  const { server, calls } = tokenServer(entries);
  const a = createWebSessions({ storage: withGoogle(), fetchImpl: server.fetchImpl, origin: ORIGIN });
  const bStorage = withGoogle();
  const b = createWebSessions({ storage: bStorage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await a.sync();
  await b.sync();
  await a.signOut('notion');
  assert.ok(calls.includes('DELETE /tokens/notion'));
  assert.equal(a.accounts().notion.connected, false);
  await b.sync();
  assert.deepEqual(b.accounts().notion, { connected: false, expired: false });
  assert.equal(calls.filter((c) => c.startsWith('PUT')).length, 0, 'never uploaded back');
});

test('a disconnect while the server is unreachable is sent on the next sync', async () => {
  const { server, calls } = tokenServer({ clickup: { access_token: 'cu', expires_at: null } });
  let offline = false;
  const fetchImpl = async (url, init) => {
    if (offline) throw new Error('offline');
    return server.fetchImpl(url, init);
  };
  const storage = withGoogle();
  const s = createWebSessions({ storage, fetchImpl, origin: ORIGIN });
  await s.sync();
  offline = true;
  await s.signOut('clickup');
  assert.equal(s.accounts().clickup.connected, false);
  offline = false;
  await s.sync();
  assert.ok(calls.includes('DELETE /tokens/clickup'));
  assert.equal(s.accounts().clickup.connected, false, 'not brought back');
});

test('a Notion 401 asks the server to renew; 410 means sign in again', async () => {
  const storage = withGoogle();
  const { server, calls } = tokenServer({ notion: { access_token: 'n1', expires_at: null } });
  server.good = 'n2';
  server.refreshAnswer = reply(200, { access_token: 'n2', expires_at: null });
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await s.sync();
  const res = await s.request('notion', { path: 'users' });
  assert.equal(res.status, 200);
  assert.ok(calls.includes('POST /tokens/notion/refresh'));
  server.good = 'none';
  server.refreshAnswer = reply(410, { error: 'expired' });
  assert.equal((await s.request('notion', { path: 'users' })).status, 401);
  assert.deepEqual(s.accounts().notion, { connected: false, expired: true });
});

test('a Notion token close to expiry is fetched again from the server, which renews it', async () => {
  const storage = withGoogle();
  const { server } = tokenServer({ notion: { access_token: 'n1', expires_at: 1_100_000 } });
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN, now: () => 1_000_000 });
  await s.sync();
  server.entries.notion = { access_token: 'n2', expires_at: 9_000_000 };
  assert.equal(await s.token('notion'), 'n2');
});

test('the server reporting an expired Notion sign-in marks it here too', async () => {
  const storage = withGoogle();
  storage.set('planner.auth.notion', { accessToken: 'n1', expiresAt: null, server: true });
  const { server } = tokenServer();
  server.expired = ['notion'];
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await s.sync();
  assert.deepEqual(s.accounts().notion, { connected: false, expired: true });
});

test('signing out of Google drops the server-kept sign-ins here, not on the server', async () => {
  const storage = withGoogle();
  const { server, calls } = tokenServer({ notion: { access_token: 'n1', expires_at: null } });
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await s.sync();
  await s.signOut('google');
  assert.equal(s.accounts().notion.connected, false);
  assert.ok(!calls.some((c) => c.startsWith('DELETE')));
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

test('Toggl: the typed key is checked through the pass-through, kept by the server, sent as Basic', async () => {
  const storage = withGoogle();
  const { server, calls } = tokenServer();
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await assert.rejects(s.connectKey('toggl', 'badkey1234'), /KEY_REFUSED/);
  await assert.rejects(s.connectKey('toggl', 'x'), /KEY_REFUSED/);
  assert.deepEqual(await s.connectKey('toggl', 'goodkey123'), { connected: true, workspaceName: 'wim@example.com' });
  assert.equal(server.uploaded.access_token, 'goodkey123');
  assert.equal(storage.get('planner.auth.toggl').server, true);
  assert.equal((await s.request('toggl', { path: 'me/workspaces' })).status, 200);
  assert.ok(calls.includes('GET /api/toggl/me/workspaces'));
  assert.ok(!calls.some((c) => c.includes('/tokens/toggl/refresh')));
});
