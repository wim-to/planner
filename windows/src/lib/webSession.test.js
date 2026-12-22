import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { createPkce, emailFromIdToken, readCallback, sessionFrom, startUrl } from './pkce.js';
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
  assert.equal(buildWebUrl('contacts', ORIGIN, 'otherContacts', { readMask: 'names' }), 'https://people.googleapis.com/v1/otherContacts?readMask=names');
  assert.equal(buildWebUrl('clickup', ORIGIN, 'team/1/task', { 'space_ids[]': ['a', 'b'] }), `${ORIGIN}/api/clickup/team/1/task?space_ids%5B%5D=a&space_ids%5B%5D=b`);
  assert.equal(buildWebUrl('sync', ORIGIN, 'settings'), `${ORIGIN}/sync/settings`);
  assert.equal(buildWebUrl('push', ORIGIN, 'timer'), `${ORIGIN}/push/timer`);
  assert.throws(() => buildWebUrl('google', ORIGIN, '../x'));
  assert.throws(() => buildWebUrl('google', ORIGIN, '//evil.example/x'));
  for (const path of ['http:evil.com/x', 'ftp:evil.com/a', 'calendars/%2e%2e/%2e%2e/oauth2/v3/userinfo', 'calendars/a%2Fb', 'calendars/a%5cb', 'calendars\\x', 'calendars/./x', 'calendars//x', 'a b']) {
    assert.throws(() => buildWebUrl('google', ORIGIN, path), /Invalid path/, path);
    assert.throws(() => buildWebUrl('notion', ORIGIN, path), /Invalid path/, path);
  }
  assert.equal(buildWebUrl('contacts', ORIGIN, 'people:listDirectoryPeople'), 'https://people.googleapis.com/v1/people:listDirectoryPeople');
  assert.throws(() => buildWebUrl('google', ORIGIN, 'people:listDirectoryPeople'), /Invalid path/);
  assert.equal(buildWebUrl('contacts', ORIGIN, 'people:batchGet', { resourceNames: ['people/c1'], personFields: 'birthdays' }), 'https://people.googleapis.com/v1/people:batchGet?resourceNames=people%2Fc1&personFields=birthdays');
});


test('sessionFrom reads the main Google e-mail from the id_token', () => {
  const payload = btoa(JSON.stringify({ email: 'wim@example.com' })).replace(/=+$/, '');
  assert.equal(sessionFrom('google', { access_token: 'a', id_token: `h.${payload}.s` }).email, 'wim@example.com');
  assert.equal(emailFromIdToken('nonsense'), '');
  assert.equal(sessionFrom('google', { access_token: 'a', email: 'plain@example.com' }).email, 'plain@example.com', 'the server sends a plain e-mail field');
  assert.equal(sessionFrom('google', { access_token: 'a', email: 'plain@example.com', id_token: `h.${payload}.s` }).email, 'plain@example.com');
  assert.equal(sessionFrom('google', { access_token: 'a', email: null }, { email: 'wim@example.com' }).email, 'wim@example.com');
});

/**
 * A fake Planner server for /tokens with several accounts per service (worker/src/tokens.js), the
 * Notion, ClickUp and Toggl pass-through; records every call as "METHOD /path".
 */
function tokenServer(entries = {}) {
  const calls = [];
  let next = 0;
  const server = { entries, expiredAccounts: [], refreshAnswer: null, good: null, posted: [] };
  const list = (svc) => (server.entries[svc] = server.entries[svc] || []);
  server.fetchImpl = async (url, init = {}) => {
    const method = init.method || 'GET';
    calls.push(`${method} ${url.replace(ORIGIN, '')}`);
    const body = init.body ? JSON.parse(init.body) : undefined;
    if (url === `${ORIGIN}/tokens`) {
      const accounts = Object.fromEntries(['google', 'notion', 'clickup', 'toggl'].map((s) => [s, list(s).map(({ account_key: _key, ...e }) => e)]));
      return reply(200, { accounts, expiredAccounts: server.expiredAccounts });
    }
    const m = /\/tokens\/(google|notion|clickup|toggl)(?:\/([a-z0-9]{1,11}))?(\/refresh)?$/.exec(url);
    if (m) {
      const [, svc, acct = '0', refresh] = m;
      if (refresh) return server.refreshAnswer || reply(410, { error: 'expired' });
      if (method === 'POST') {
        server.posted.push({ svc, body });
        if (svc === 'google' && body.sub === 'main-sub') return reply(409, { error: 'main_account' });
        const key = body.account_key || body.workspace_id || body.access_token;
        const same = list(svc).find((e) => e.account_key === key);
        const id = same ? same.acct : list(svc).some((e) => e.acct === '0') ? `a${String(next++).padStart(10, '0')}` : '0';
        const entry = { acct: id, access_token: body.access_token, expires_at: null, workspace_name: body.workspace_name || null, account_key: key };
        server.entries[svc] = [...list(svc).filter((e) => e.acct !== id), entry];
        const { account_key: _key, ...pub } = entry;
        return reply(200, pub);
      }
      if (method === 'PUT') {
        server.uploaded = body;
        const entry = { acct: server.placedAs || acct, access_token: body.access_token, expires_at: null, workspace_name: body.workspace_name };
        server.entries[svc] = [...list(svc).filter((e) => e.acct !== entry.acct), entry];
        return reply(200, entry);
      }
      if (method === 'DELETE') {
        server.entries[svc] = list(svc).filter((e) => e.acct !== acct);
        return reply(200, { ok: true });
      }
    }
    if (url.startsWith(`${ORIGIN}/api/toggl/`)) return reply(init.headers.Authorization === `Basic ${btoa('goodkey123:api_token')}` ? 200 : 403, { id: 7, email: 'wim@example.com' });
    if (url === `${ORIGIN}/api/clickup/user`) return reply(200, { user: { id: 42, email: 'wim@werk.be' } });
    if (url.startsWith(`${ORIGIN}/api/notion/`)) return reply(init.headers.Authorization === `Bearer ${server.good}` ? 200 : 401, {});
    if (url.endsWith('/auth/notion/token')) return reply(200, server.notionAnswer.shift());
    if (url.endsWith('/auth/clickup/token')) return reply(200, { access_token: 'cu' });
    if (url.endsWith('/auth/google/token')) return reply(200, server.googleAnswer.shift());
    return reply(404, {});
  };
  return { server, calls };
}

const withGoogle = () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'g', refreshToken: 'gr', expiresAt: null, email: 'wim@example.com' });
  return storage;
};

test('a ClickUp sign-in is added on the server with who it is; requests carry the right header', async () => {
  const storage = withGoogle();
  const { server, calls } = tokenServer();
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  assert.deepEqual(await s.redeem('clickup', { code: 'C', state: 'S' }, 'V'), { acct: '0', name: 'wim@werk.be' });
  assert.ok(calls.includes('GET /api/clickup/user'));
  assert.deepEqual(server.posted[0], { svc: 'clickup', body: { access_token: 'cu', account_key: '42', workspace_name: 'wim@werk.be' } });
  assert.equal(s.accounts().clickup.connected, true);
  const seen = [];
  const t = createWebSessions({ storage, fetchImpl: async (url, init) => (seen.push([url, init.headers.Authorization]), reply(200, {})), origin: ORIGIN });
  assert.equal((await t.request('clickup', { path: 'team' })).status, 200);
  assert.deepEqual(seen[0], [`${ORIGIN}/api/clickup/team`, 'cu']);
});

test('other accounts cannot connect without the main Google account', async () => {
  const s = createWebSessions({ storage: memStorage(), fetchImpl: async () => assert.fail('no network'), origin: ORIGIN });
  await assert.rejects(s.redeem('notion', { code: 'C', state: 'S' }, 'V'), /google_required/);
  await assert.rejects(s.redeem('google', { code: 'C', state: 'S' }, 'V', { add: true }), /google_required/);
});

test('several Notion accounts and an extra Google account; each request uses its own account', async () => {
  const storage = withGoogle();
  const { server } = tokenServer();
  server.notionAnswer = [
    { access_token: 'n1', refresh_token: 'r1', workspace_name: 'Werk', workspace_id: 'w1' },
    { access_token: 'n2', refresh_token: 'r2', workspace_name: 'Thuis', workspace_id: 'w2' },
  ];
  server.googleAnswer = [{ access_token: 'x1', refresh_token: 'xr', expires_in: 3600 }, { access_token: 'x2', refresh_token: 'xr2', sub: 'main-sub' }];
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await s.redeem('notion', { code: 'C', state: 'S' }, 'V');
  const second = await s.redeem('notion', { code: 'C', state: 'S' }, 'V');
  const extra = await s.redeem('google', { code: 'C', state: 'S' }, 'V', { add: true });
  await assert.rejects(s.redeem('google', { code: 'C', state: 'S' }, 'V', { add: true }), /MAIN_ACCOUNT/);
  assert.equal(storage.get('planner.auth.google').accessToken, 'g', 'the main account is untouched');
  assert.ok(!JSON.stringify(storage.get('planner.accounts.notion')).includes('r1'), 'no refresh token here');
  assert.deepEqual(s.accounts().list.notion, [
    { acct: '0', name: 'Werk' },
    { acct: second.acct, name: 'Thuis' },
  ]);
  assert.deepEqual(
    s.accounts().list.google.map((a) => [a.acct, !!a.main]),
    [
      ['main', true],
      [extra.acct, false],
    ],
  );
  const seen = [];
  const t = createWebSessions({ storage, fetchImpl: async (url, init) => (seen.push(init.headers.Authorization), reply(200, {})), origin: ORIGIN });
  await t.request('notion', { path: 'users', acct: second.acct });
  await t.request('notion', { path: 'users' });
  await t.request('google', { path: 'users/me/calendarList', acct: extra.acct });
  await t.request('gtasks', { path: 'users/@me/lists', acct: 'main' });
  await t.request('contacts', { path: 'otherContacts', acct: extra.acct });
  assert.deepEqual(seen, ['Bearer n2', 'Bearer n1', 'Bearer x1', 'Bearer g', 'Bearer x1']);
  await assert.rejects(t.request('contacts', { method: 'POST', path: 'otherContacts', body: {} }), /Method not allowed/);
  await assert.rejects(t.request('notion', { path: 'users', acct: 'main' }), /Invalid account/);
  await assert.rejects(t.request('sync', { path: 'settings', acct: '0' }), /Invalid account/);
});

test('a new browser takes every account from the server', async () => {
  const storage = withGoogle();
  const { server } = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: 9e15, workspace_name: 'Werk' }], clickup: [{ acct: '0', access_token: 'cu', expires_at: null }] });
  const changes = [];
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN, onChange: (c) => changes.push(`${c.service} ${c.reason}`) });
  assert.equal(s.accounts().notion.connected, false);
  await s.sync();
  assert.deepEqual(s.accounts().notion, { connected: true, workspaceName: 'Werk' });
  assert.equal(s.accounts().clickup.connected, true);
  assert.equal(await s.token('notion'), 'n1');
  assert.deepEqual(changes, ['notion signedIn', 'clickup signedIn']);
});

test('an older sign-in on this device is uploaded once, with its refresh token, then dropped locally', async () => {
  const storage = withGoogle();
  storage.set('planner.auth.notion', { accessToken: 'old', refreshToken: 'nr', expiresAt: 2_000_000, workspaceName: 'Werk', workspaceId: 'w1' });
  const { server, calls } = tokenServer();
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN, now: () => 1_000_000 });
  assert.equal(s.accounts().notion.connected, true, 'usable before the upload');
  await s.sync();
  assert.deepEqual(server.uploaded, { access_token: 'old', refresh_token: 'nr', expires_in: 1000, workspace_id: 'w1', workspace_name: 'Werk' });
  assert.ok(calls.includes('PUT /tokens/notion'));
  assert.equal(storage.get('planner.auth.notion'), null);
  assert.deepEqual(s.accounts().list.notion, [{ acct: '0', name: 'Werk' }]);
  await s.sync();
  assert.equal(calls.filter((c) => c.startsWith('PUT')).length, 1, 'uploaded once');
});

test('an older sign-in handed over gets the id the server gives it, not another account\'s 0', async () => {
  const storage = withGoogle();
  storage.set('planner.auth.notion', { accessToken: 'old', refreshToken: 'nr', expiresAt: 2_000_000, workspaceName: 'Werk', workspaceId: 'w1' });
  const { server } = tokenServer();
  server.placedAs = 'a0000000009';
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN, now: () => 1_000_000 });
  await s.sync();
  assert.deepEqual(s.accounts().list.notion, [{ acct: 'a0000000009', name: 'Werk' }]);
});

test('disconnecting one account deletes it on the server; other devices then drop it', async () => {
  const { server, calls } = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null }, { acct: 'a0000000009', access_token: 'n2', expires_at: null }] });
  const a = createWebSessions({ storage: withGoogle(), fetchImpl: server.fetchImpl, origin: ORIGIN });
  const b = createWebSessions({ storage: withGoogle(), fetchImpl: server.fetchImpl, origin: ORIGIN });
  await a.sync();
  await b.sync();
  await a.signOut('notion', '0');
  assert.ok(calls.includes('DELETE /tokens/notion/0'));
  assert.deepEqual(
    a.accounts().list.notion.map((x) => x.acct),
    ['a0000000009'],
  );
  await b.sync();
  assert.deepEqual(
    b.accounts().list.notion.map((x) => x.acct),
    ['a0000000009'],
  );
  assert.equal(calls.filter((c) => c.startsWith('PUT')).length, 0, 'never uploaded back');
});

test('a disconnect while the server is unreachable is sent on the next sync', async () => {
  const { server, calls } = tokenServer({ clickup: [{ acct: '0', access_token: 'cu', expires_at: null }] });
  let offline = false;
  const fetchImpl = async (url, init) => {
    if (offline) throw new Error('offline');
    return server.fetchImpl(url, init);
  };
  const s = createWebSessions({ storage: withGoogle(), fetchImpl, origin: ORIGIN });
  await s.sync();
  offline = true;
  await s.signOut('clickup', '0');
  assert.equal(s.accounts().clickup.connected, false);
  offline = false;
  await s.sync();
  assert.ok(calls.includes('DELETE /tokens/clickup/0'));
  assert.equal(s.accounts().clickup.connected, false, 'not brought back');
});

test('connecting again before a waiting disconnect is sent keeps the account', async () => {
  const { server } = tokenServer({ toggl: [{ acct: '0', access_token: 'goodkey123', expires_at: null, account_key: '7' }] });
  let refused = false;
  const fetchImpl = async (url, init = {}) => (refused && init.method === 'DELETE' ? reply(503, {}) : server.fetchImpl(url, init));
  const s = createWebSessions({ storage: withGoogle(), fetchImpl, origin: ORIGIN });
  await s.sync();
  refused = true;
  await s.signOut('toggl', '0');
  refused = false;
  await s.connectKey('toggl', 'goodkey123');
  await s.sync();
  assert.equal(server.entries.toggl.length, 1, 'still on the server');
  assert.equal(s.accounts().toggl.connected, true);
});

test('an account connected while a sync waits for its list is not dropped by that list', async () => {
  const { server } = tokenServer({});
  let hold = null;
  const fetchImpl = async (url, init) => {
    const answer = await server.fetchImpl(url, init);
    if (url === `${ORIGIN}/tokens` && hold) await hold;
    return answer;
  };
  const s = createWebSessions({ storage: withGoogle(), fetchImpl, origin: ORIGIN });
  let release;
  hold = new Promise((resolve) => (release = resolve));
  const sync = s.sync();
  await new Promise((resolve) => setTimeout(resolve, 5));
  await s.connectKey('toggl', 'goodkey123');
  release();
  await sync;
  assert.equal(s.accounts().toggl.connected, true);
});

test('a Notion 401 asks the server to renew that account; 410 marks it expired', async () => {
  const { server, calls } = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null, workspace_name: 'Werk' }] });
  server.good = 'n2';
  server.refreshAnswer = reply(200, { acct: '0', access_token: 'n2', expires_at: null, workspace_name: 'Werk' });
  const s = createWebSessions({ storage: withGoogle(), fetchImpl: server.fetchImpl, origin: ORIGIN });
  await s.sync();
  assert.equal((await s.request('notion', { path: 'users' })).status, 200);
  assert.ok(calls.includes('POST /tokens/notion/0/refresh'));
  server.good = 'none';
  server.refreshAnswer = reply(410, { error: 'expired' });
  assert.equal((await s.request('notion', { path: 'users' })).status, 401);
  assert.deepEqual(s.accounts().notion, { connected: false, expired: true });
  assert.deepEqual(s.accounts().list.notion, [{ acct: '0', name: 'Werk', expired: true }]);
});

test('Notion views go with the newer Notion-Version, other Notion calls with the usual one', async () => {
  const { server } = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null, workspace_name: 'Werk' }] });
  server.good = 'n1';
  const versions = [];
  const fetchImpl = (url, init) => {
    if (url.startsWith(`${ORIGIN}/api/notion/`)) versions.push([url.slice(ORIGIN.length), init.headers['Notion-Version']]);
    return server.fetchImpl(url, init);
  };
  const s = createWebSessions({ storage: withGoogle(), fetchImpl, origin: ORIGIN });
  await s.sync();
  await s.request('notion', { path: 'views', query: { database_id: 'abc' } });
  await s.request('notion', { path: 'views/v1' });
  await s.request('notion', { path: 'databases/abc' });
  // A database with a Status column is made with the newer version; asked for elsewhere, it isn't used.
  await s.request('notion', { method: 'POST', path: 'databases', body: {}, notionVersion: '2026-03-11' });
  await s.request('notion', { method: 'POST', path: 'pages', body: {}, notionVersion: '2026-03-11' });
  assert.deepEqual(versions, [
    ['/api/notion/views?database_id=abc', '2026-03-11'],
    ['/api/notion/views/v1', '2026-03-11'],
    ['/api/notion/databases/abc', '2022-06-28'],
    ['/api/notion/databases', '2026-03-11'],
    ['/api/notion/pages', '2022-06-28'],
  ]);
});

test('a Notion token close to expiry is fetched again from the server, which renews it', async () => {
  const { server } = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: 1_100_000 }] });
  const s = createWebSessions({ storage: withGoogle(), fetchImpl: server.fetchImpl, origin: ORIGIN, now: () => 1_000_000 });
  await s.sync();
  server.entries.notion = [{ acct: '0', access_token: 'n2', expires_at: 9_000_000 }];
  assert.equal(await s.token('notion'), 'n2');
});

test('the server reporting an expired account marks it here too', async () => {
  const storage = withGoogle();
  storage.set('planner.auth.notion', { accessToken: 'n1', expiresAt: null, server: true, workspaceName: 'Werk' });
  const { server } = tokenServer();
  server.expiredAccounts = [{ service: 'notion', acct: '0' }];
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await s.sync();
  assert.deepEqual(s.accounts().notion, { connected: false, expired: true });
});

test('signing out of the main Google account drops every account here, not on the server', async () => {
  const { server, calls } = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null }] });
  const s = createWebSessions({ storage: withGoogle(), fetchImpl: server.fetchImpl, origin: ORIGIN });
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

test('a rate limit or server error on renewal keeps the Google sign-in (only 400 asks to sign in again)', async () => {
  for (const [status, error] of [[429, 'rate_limited'], [502, 'bad_gateway'], [500, 'error']]) {
    const storage = memStorage();
    storage.set('planner.auth.google', { accessToken: 'old', refreshToken: 'r', expiresAt: null });
    const s = createWebSessions({ storage, fetchImpl: async () => reply(status, { error }), origin: ORIGIN });
    await assert.rejects(s.refresh('google', 'old'), /Could not renew/);
    assert.equal(s.accounts().google.connected, true, `HTTP ${status} is temporary`);
    assert.equal(storage.get('planner.auth.google').refreshToken, 'r');
  }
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


test('Google Tasks times on the web: same-origin server calls with the main Google token', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'g', refreshToken: 'r', expiresAt: null });
  const seen = [];
  const s = createWebSessions({ storage, fetchImpl: async (url, init) => (seen.push([url, init]), reply(200, { connected: false })), origin: ORIGIN });
  await s.request('gtasktimes', { method: 'GET', path: 'tasks' });
  assert.equal(seen[0][0], `${ORIGIN}/gtasktimes/tasks`);
  assert.equal(seen[0][1].headers.Authorization, 'Bearer g');
});

test('Toggl: the typed key is checked through the pass-through, kept by the server, sent as Basic', async () => {
  const storage = withGoogle();
  const { server, calls } = tokenServer();
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await assert.rejects(s.connectKey('toggl', 'badkey1234'), /KEY_REFUSED/);
  await assert.rejects(s.connectKey('toggl', 'x'), /KEY_REFUSED/);
  assert.deepEqual(await s.connectKey('toggl', 'goodkey123'), { acct: '0', name: 'wim@example.com' });
  assert.deepEqual(server.posted[0].body, { access_token: 'goodkey123', account_key: '7', workspace_name: 'wim@example.com' });
  assert.equal((await s.request('toggl', { path: 'me/workspaces' })).status, 200);
  assert.ok(calls.includes('GET /api/toggl/me/workspaces'));
  assert.ok(!calls.some((c) => c.endsWith('/refresh')));
});

test('another Google account never replaces the main one, also after the sign-in expired', async () => {
  const storage = withGoogle();
  const { server } = tokenServer();
  server.googleAnswer = [
    { access_token: 'x', refresh_token: 'xr', expires_in: 3600, email: 'savoie@example.com' },
    { access_token: 'x', refresh_token: 'xr', expires_in: 3600, email: 'savoie@example.com' },
    { access_token: 'w', refresh_token: 'wr', expires_in: 3600, email: 'WIM@example.com' },
    { access_token: 's', refresh_token: 'sr', expires_in: 3600, email: 'savoie@example.com' },
  ];
  const fetchImpl = async (url, init) => (String(url).endsWith('/auth/google/refresh') ? reply(400, { error: 'invalid_grant' }) : server.fetchImpl(url, init));
  const s = createWebSessions({ storage, fetchImpl, origin: ORIGIN });
  await assert.rejects(s.redeem('google', { code: 'C', state: 'S' }, 'V'), /OTHER_MAIN_ACCOUNT wim@example\.com/);
  assert.equal(storage.get('planner.auth.google').refreshToken, 'gr');
  // An expired sign-in still remembers who it was.
  assert.equal(await s.refresh('google', 'g'), null);
  assert.equal(storage.get('planner.auth.google'), null);
  assert.equal(storage.get('planner.main.email'), 'wim@example.com');
  await assert.rejects(s.redeem('google', { code: 'C', state: 'S' }, 'V'), /OTHER_MAIN_ACCOUNT/);
  // The same account again: what this browser holds is still its own.
  const again = await s.redeem('google', { code: 'C', state: 'S' }, 'V');
  assert.equal(again.connected, true);
  assert.equal(again.owner, 'same');
  // After signing out, any account may be the main one, and it starts on an empty browser.
  await s.signOut('google');
  const next = await s.redeem('google', { code: 'C', state: 'S' }, 'V');
  assert.equal(next.connected, true);
  assert.equal(next.owner, 'new');
  assert.equal(storage.get('planner.auth.google').email, 'savoie@example.com');
});

test('signing out of the main account also drops sign-ins the server never got and disconnects that waited', async () => {
  const storage = withGoogle();
  // A Notion sign-in from before the server kept them, and a disconnect that could not be sent.
  storage.set('planner.auth.notion', { accessToken: 'old-notion', expiresAt: null });
  storage.set('planner.unlink.clickup', ['0']);
  const { server } = tokenServer();
  const s = createWebSessions({ storage, fetchImpl: server.fetchImpl, origin: ORIGIN });
  await s.signOut('google');
  assert.equal(storage.get('planner.auth.notion'), null);
  assert.equal(s.accounts().notion.connected, false);
  assert.ok(!storage.get('planner.unlink.clickup'));
});

test('Place suggestions on the web: same-origin server calls with the main Google token', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'g', refreshToken: 'r', expiresAt: null });
  const seen = [];
  const s = createWebSessions({ storage, fetchImpl: async (url, init) => (seen.push([url, init]), reply(200, { suggestions: [] })), origin: ORIGIN });
  await s.request('places', { method: 'POST', path: 'autocomplete', body: { input: 'x', session: 'abcdefgh' } });
  assert.equal(seen[0][0], `${ORIGIN}/places/autocomplete`);
  assert.equal(seen[0][1].headers.Authorization, 'Bearer g');
});

test('a renewal that answers after signing out does not sign in again', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'a', refreshToken: 'ra', expiresAt: 1 });
  let answer;
  const s = createWebSessions({ storage, fetchImpl: (url) => (String(url).endsWith('/auth/google/refresh') ? new Promise((r) => (answer = () => r(reply(200, { access_token: 'a2', expires_in: 60 })))) : Promise.resolve(reply(200, {}))), origin: ORIGIN });
  const asked = s.request('google', { path: 'users/me/calendarList' });
  await new Promise((r) => setTimeout(r, 0));
  await s.signOut('google');
  answer();
  assert.equal((await asked).status, 401);
  assert.equal(storage.get('planner.auth.google'), null);
  assert.equal(s.accounts().google.connected, false);
});

test('a tab whose account was replaced in another tab asks and stores nothing, and signs nobody out', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'a', refreshToken: 'ra', expiresAt: null, email: 'a@x.com' });
  const asked = [];
  const fetchImpl = async (url, init) => {
    if (String(url).endsWith('/auth/google/token')) return reply(200, { access_token: 'b', refresh_token: 'rb', email: 'b@x.com' });
    asked.push([String(url), init?.headers?.Authorization]);
    return reply(200, {});
  };
  const first = createWebSessions({ storage, fetchImpl, origin: ORIGIN });
  const second = createWebSessions({ storage, fetchImpl, origin: ORIGIN });
  assert.equal(second.stale(), false);
  await first.signOut('google');
  assert.equal(second.stale(), true);
  assert.equal((await first.redeem('google', { code: 'C', state: 'S' }, 'V')).owner, 'new');
  assert.equal(first.stale(), false);
  assert.equal(second.stale(), true);
  assert.equal((await second.request('sync', { method: 'PUT', path: 'settings', body: { data: 'of a' } })).status, 401);
  await second.signOut('google');
  assert.equal(storage.get('planner.auth.google').email, 'b@x.com');
  assert.deepEqual(asked, []);
  assert.equal((await first.request('sync', { path: 'settings' })).status, 200);
});

test('a service that is too busy is asked again after its own wait', async () => {
  const storage = memStorage();
  storage.set('planner.auth.google', { accessToken: 'g', refreshToken: 'r', expiresAt: null });
  const waits = [];
  const answers = [{ ...reply(429, {}), headers: new Headers({ 'Retry-After': '2' }) }, reply(200, { items: [] })];
  const s = createWebSessions({ storage, fetchImpl: async () => answers.shift(), origin: ORIGIN, sleep: async (ms) => void waits.push(ms) });
  assert.deepEqual(await s.request('google', { path: 'users/me/calendarList' }), { status: 200, data: { items: [] } });
  assert.deepEqual(waits, [2000]);
});
