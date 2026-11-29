import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { seal, tokenKey, unseal } from './tokens.js';
import { seal as calsyncSeal } from './calsync.js';

const ORIGIN = 'https://planner.example.dev';
const SECRET = 's'.repeat(40);
const NOW = Date.now();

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
    async delete(key) {
      map.delete(key);
    },
  };
}

const env = () => ({
  SYNC: memoryKv(),
  STATE_SECRET: SECRET,
  GOOGLE_CLIENT_ID: 'gid',
  NOTION_CLIENT_ID: 'nid',
  NOTION_CLIENT_SECRET: 'nsecret',
});

/**
 * Google's tokeninfo ("good-<sub>" is a Planner token) and Notion's token endpoint, which answers
 * from `notion` (a list of [status, body]) and records what it was sent.
 */
function services(notion = []) {
  const calls = [];
  const fetchImpl = async (url, init = {}) => {
    const u = String(url);
    calls.push({ url: u, body: init.body });
    if (u.startsWith('https://oauth2.googleapis.com/tokeninfo')) {
      const token = new URL(u).searchParams.get('access_token');
      if (token.startsWith('good-')) return new Response(JSON.stringify({ azp: 'gid', aud: 'gid', sub: token.slice(5) }));
      return new Response('{"error":"invalid_token"}', { status: 400 });
    }
    if (u === 'https://api.notion.com/v1/oauth/token') {
      const [status, body] = notion.shift();
      return new Response(JSON.stringify(body), { status });
    }
    throw new Error(`unexpected call ${u}`);
  };
  return { calls, fetchImpl, notionCalls: () => calls.filter((c) => c.url.includes('notion')) };
}

const req = (path, { method = 'GET', token = 'good-a1', body } = {}) =>
  new Request(`${ORIGIN}${path}`, {
    method,
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body),
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });

const call = async (e, s, path, options) => {
  const response = await handleRequest(req(path, options), e, s.fetchImpl);
  const text = await response.text();
  return { status: response.status, text, body: text ? JSON.parse(text) : null };
};

const notionAnswer = {
  service: 'notion',
  access_token: 'n-access',
  refresh_token: 'n-refresh',
  expires_in: 3600,
  workspace_id: 'ws1',
  workspace_name: 'Werk',
  bot_id: 'bot1',
};

const storedOf = async (e, sub, service) => JSON.parse(await unseal(e.SYNC.map.get(tokenKey(sub, service)), SECRET));

test('seal and unseal round trip; another key label or a broken value gives null', async () => {
  const sealed = await seal('geheim', SECRET);
  assert.notEqual(sealed, 'geheim');
  assert.equal(await unseal(sealed, SECRET), 'geheim');
  assert.equal(await unseal(sealed, 'x'.repeat(40)), null);
  assert.equal(await unseal('garbage', SECRET), null);
  // The calendar sync's key cannot open a token entry, nor the other way round.
  assert.equal(await unseal(await calsyncSeal('geheim', SECRET), SECRET), null);
});

test('a sign-in is stored encrypted per Google account and given to the other devices', async () => {
  const e = env();
  const s = services();
  const empty = await call(e, s, '/tokens');
  assert.deepEqual(empty.body, { expired: [], notion: null, clickup: null, toggl: null });

  const put = await call(e, s, '/tokens/notion', { method: 'PUT', body: notionAnswer });
  assert.equal(put.status, 200);
  assert.equal(put.body.access_token, 'n-access');
  const raw = e.SYNC.map.get(tokenKey('a1', 'notion'));
  assert.ok(raw && !raw.includes('n-access') && !raw.includes('n-refresh'), 'never stored in plain text');
  const stored = await storedOf(e, 'a1', 'notion');
  assert.equal(stored.refresh_token, 'n-refresh');
  assert.ok(Math.abs(stored.expires_at - (NOW + 3600 * 1000)) < 60_000);

  await call(e, s, '/tokens/clickup', { method: 'PUT', body: { access_token: 'cu', refresh_token: null, expires_in: null } });
  const got = await call(e, s, '/tokens');
  assert.equal(got.body.notion.access_token, 'n-access');
  assert.equal(got.body.notion.workspace_name, 'Werk');
  assert.equal(got.body.notion.workspace_id, 'ws1');
  assert.deepEqual(got.body.clickup, { access_token: 'cu', expires_at: null, workspace_name: null, workspace_id: null });
  assert.ok(!got.text.includes('refresh'), 'refresh tokens never leave the server');
  assert.ok(!put.text.includes('n-refresh'));

  // Toggl: the API token the user typed, with the Toggl e-mail; never renewed.
  await call(e, s, '/tokens/toggl', { method: 'PUT', body: { access_token: 'tg-key', workspace_name: 'wim@example.com' } });
  const withToggl = await call(e, s, '/tokens');
  assert.deepEqual(withToggl.body.toggl, { access_token: 'tg-key', expires_at: null, workspace_name: 'wim@example.com', workspace_id: null });
  assert.ok(!e.SYNC.map.get(tokenKey('a1', 'toggl')).includes('tg-key'), 'never stored in plain text');

  // Another Google account sees nothing.
  assert.deepEqual((await call(e, s, '/tokens', { token: 'good-b2' })).body, { expired: [], notion: null, clickup: null, toggl: null });
});

test('missing or foreign Google tokens, unknown services and bad bodies are refused', async () => {
  const e = env();
  const s = services();
  const cases = [
    ['/tokens', { token: null }, 401],
    ['/tokens', { token: 'bad' }, 401],
    ['/tokens/notion', { method: 'PUT', token: 'bad', body: notionAnswer }, 401],
    ['/tokens/google', { method: 'PUT', body: notionAnswer }, 404],
    ['/tokens/google/refresh', { method: 'POST' }, 404],
    ['/tokens/notion/other', { method: 'POST' }, 404],
    ['/tokens', { method: 'PUT', body: {} }, 405],
    ['/tokens/notion', { method: 'GET' }, 405],
    ['/tokens/notion/refresh', { method: 'GET' }, 405],
    ['/tokens/notion', { method: 'PUT', body: 'not json' }, 400],
    ['/tokens/notion', { method: 'PUT', body: { refresh_token: 'r' } }, 400],
    ['/tokens/notion', { method: 'PUT', body: { access_token: 'a', refresh_token: 5 } }, 400],
    ['/tokens/notion', { method: 'PUT', body: { access_token: 'x'.repeat(20000) } }, 413],
  ];
  for (const [path, options, status] of cases) assert.equal((await call(e, s, path, options)).status, status, `${options.method || 'GET'} ${path}`);
  assert.equal(e.SYNC.map.size, 0);
  assert.equal((await call({ GOOGLE_CLIENT_ID: 'gid' }, s, '/tokens')).status, 503);
});

test('a Notion token that expires within 5 minutes is renewed by the server and the rotated pair stored', async () => {
  const e = env();
  const s = services([[200, { access_token: 'n2', refresh_token: 'r2', expires_in: 3600 }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, expires_in: 120 } });
  const got = await call(e, s, '/tokens');
  assert.equal(got.body.notion.access_token, 'n2');
  assert.equal(got.body.notion.workspace_name, 'Werk', 'workspace kept');
  assert.ok(!got.text.includes('r2'));
  const sent = s.notionCalls()[0];
  assert.deepEqual(JSON.parse(sent.body), { grant_type: 'refresh_token', refresh_token: 'n-refresh' });
  const stored = await storedOf(e, 'a1', 'notion');
  assert.equal(stored.refresh_token, 'r2');
  assert.equal(stored.access_token, 'n2');
  // Fresh now: the next call doesn't renew again.
  await call(e, s, '/tokens');
  assert.equal(s.notionCalls().length, 1);
});

test('a refused renewal deletes the sign-in and reports it as expired', async () => {
  const e = env();
  const s = services([[400, { error: 'invalid_grant' }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, expires_in: 60 } });
  const got = await call(e, s, '/tokens');
  assert.equal(got.body.notion, null);
  assert.deepEqual(got.body.expired, ['notion']);
  assert.equal(e.SYNC.map.has(tokenKey('a1', 'notion')), false);
});

test('a service error keeps the current token', async () => {
  const e = env();
  const s = services([[500, {}], [503, {}]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, expires_in: 60 } });
  assert.equal((await call(e, s, '/tokens')).body.notion.access_token, 'n-access');
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: {} })).status, 502);
  assert.ok(e.SYNC.map.has(tokenKey('a1', 'notion')));
});

test('a forced renewal after a 401 returns a new token, or 410 when it is refused', async () => {
  const e = env();
  const s = services([[200, { access_token: 'n2', refresh_token: 'r2', expires_in: 3600 }], [400, { error: 'invalid_grant' }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: notionAnswer });
  const renewed = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n-access' } });
  assert.equal(renewed.status, 200);
  assert.equal(renewed.body.access_token, 'n2');
  assert.ok(!renewed.text.includes('r2'));
  // A second device that got a 401 with the old token gets the new one without another renewal.
  const second = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n-access' } });
  assert.equal(second.body.access_token, 'n2');
  assert.equal(s.notionCalls().length, 1);
  // The new one is refused too: renewal fails and the entry is gone.
  const refused = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n2' } });
  assert.equal(refused.status, 410);
  assert.equal(e.SYNC.map.has(tokenKey('a1', 'notion')), false);
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST' })).status, 410);
});

test('ClickUp tokens cannot be renewed: a refused one is removed', async () => {
  const e = env();
  const s = services();
  await call(e, s, '/tokens/clickup', { method: 'PUT', body: { access_token: 'cu' } });
  assert.equal((await call(e, s, '/tokens/clickup/refresh', { method: 'POST', body: { access_token: 'cu' } })).status, 410);
  assert.equal(e.SYNC.map.has(tokenKey('a1', 'clickup')), false);
  assert.equal(s.notionCalls().length, 0);
});

test('disconnecting deletes the sign-in for every device', async () => {
  const e = env();
  const s = services();
  await call(e, s, '/tokens/notion', { method: 'PUT', body: notionAnswer });
  await call(e, s, '/tokens/clickup', { method: 'PUT', body: { access_token: 'cu' } });
  assert.equal((await call(e, s, '/tokens/notion', { method: 'DELETE' })).status, 200);
  const got = await call(e, s, '/tokens');
  assert.equal(got.body.notion, null);
  assert.equal(got.body.clickup.access_token, 'cu');
  assert.deepEqual(got.body.expired, []);
});

test('a GET makes at most one tokeninfo call and one renewal', async () => {
  const e = env();
  const s = services([[200, { access_token: 'n2', refresh_token: 'r2', expires_in: 3600 }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', token: 'good-limit', body: { ...notionAnswer, expires_in: 10 } });
  await call(e, s, '/tokens/clickup', { method: 'PUT', token: 'good-limit', body: { access_token: 'cu' } });
  const before = s.calls.length;
  await call(e, s, '/tokens', { token: 'good-limit' });
  // tokeninfo is cached from the PUTs, so only the renewal goes out.
  assert.equal(s.calls.length - before, 1);
});
