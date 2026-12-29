import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { indexKey, MAX_ACCOUNTS, notionAccounts, notionIndexKey, RACE_WAIT_MS, REFUSAL_RETRY_MS, refusalKey, seal, serviceAccounts, serviceToken, tokenKey, unseal } from './tokens.js';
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
  GOOGLE_CLIENT_SECRET: 'gsecret',
});

/**
 * Google's tokeninfo ("good-<sub>" is a Planner token) and Notion's token endpoint, which answers
 * from `notion` (a list of [status, body]) and records what it was sent.
 */
function services(notion = [], google = []) {
  const calls = [];
  const fetchImpl = async (url, init = {}) => {
    const u = String(url);
    calls.push({ url: u, body: init.body });
    if (u.startsWith('https://oauth2.googleapis.com/tokeninfo')) {
      const token = new URL(u).searchParams.get('access_token');
      if (token.startsWith('good-')) return new Response(JSON.stringify({ azp: 'gid', aud: 'gid', sub: token.slice(5), email: `${token.slice(5)}@example.com` }));
      return new Response('{"error":"invalid_token"}', { status: 400 });
    }
    if (u === 'https://oauth2.googleapis.com/token') {
      const [status, body] = google.shift();
      return new Response(JSON.stringify(body), { status });
    }
    if (u === 'https://api.notion.com/v1/oauth/token') {
      const [status, body] = notion.shift();
      return new Response(JSON.stringify(body), { status });
    }
    // Notion's own word on which workspace a token reaches: `workspaces` maps a token to the
    // workspace id, to 'unsaid' (taken, no workspace named) or to a status Notion answers with. A token it doesn't know is refused.
    if (u === 'https://api.notion.com/v1/users/me' && workspaces) {
      const said = workspaces[String(init.headers.Authorization).replace('Bearer ', '')];
      if (typeof said === 'number') return new Response('{}', { status: said });
      if (!said) return new Response('{"code":"unauthorized"}', { status: 401 });
      if (said === 'unsaid') return new Response(JSON.stringify({ object: 'user', type: 'bot', bot: {} }));
      return new Response(JSON.stringify({ object: 'user', type: 'bot', bot: { workspace_id: said } }));
    }
    // ClickUp's and Toggl's answer to "who is this token": `taken` maps a token to the status.
    if ((u === 'https://api.clickup.com/api/v2/user' || u === 'https://api.track.toggl.com/api/v9/me') && taken) {
      const sent = String(init.headers.Authorization);
      const token = sent.startsWith('Basic ') ? atob(sent.slice(6)).split(':')[0] : sent;
      const status = taken[token] || 500;
      return new Response(JSON.stringify(status === 200 ? { id: 1, user: { id: 1 } } : {}), { status });
    }
    throw new Error(`unexpected call ${u}`);
  };
  let workspaces = null;
  let taken = null;
  return {
    calls,
    fetchImpl,
    notionCalls: () => calls.filter((c) => c.url.includes('notion.com/v1/oauth')),
    meCalls: () => calls.filter((c) => c.url.endsWith('/users/me')),
    set workspaces(map) {
      workspaces = map;
    },
    set taken(map) {
      taken = map;
    },
  };
}

const req = (path, { method = 'GET', token = 'good-a1', body } = {}) =>
  new Request(`${ORIGIN}${path}`, {
    method,
    body: body === undefined ? undefined : typeof body === 'string' ? body : JSON.stringify(body),
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });

/** The pauses a refused renewal asked for; `s.wait` can stand in for one (another device saving meanwhile). */
const waits = [];
const call = async (e, s, path, options) => {
  const wait = async (ms) => {
    waits.push(ms);
    if (s.wait) await s.wait();
  };
  const response = await handleRequest(req(path, options), e, s.fetchImpl, { wait, now: options && options.now });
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

const WS_A = '1b2c3d4e-0000-4000-8000-00000000abcd';
const WS_B = '2c3d4e5f-0000-4000-8000-00000000beef';

const storedOf = async (e, sub, service, acct = '0') => JSON.parse(await unseal(e.SYNC.map.get(tokenKey(sub, service, acct)), SECRET));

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
  assert.deepEqual(empty.body, { expired: [], notion: null, clickup: null, toggl: null, accounts: { google: [], notion: [], clickup: [], toggl: [] }, expiredAccounts: [] });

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
  assert.deepEqual((await call(e, s, '/tokens', { token: 'good-b2' })).body, { expired: [], notion: null, clickup: null, toggl: null, accounts: { google: [], notion: [], clickup: [], toggl: [] }, expiredAccounts: [] });
});

test('missing or foreign Google tokens, unknown services and bad bodies are refused', async () => {
  const e = env();
  const s = services();
  const cases = [
    ['/tokens', { token: null }, 401],
    ['/tokens', { token: 'bad' }, 401],
    ['/tokens/notion', { method: 'PUT', token: 'bad', body: notionAnswer }, 401],
    ['/tokens/unknown', { method: 'PUT', body: notionAnswer }, 404],
    ['/tokens/google', { method: 'PUT', body: notionAnswer }, 400],
    ['/tokens/google/refresh', { method: 'POST' }, 410],
    ['/tokens/notion/a0000000000/refresh', { method: 'POST' }, 410],
    ['/tokens/notion/a00000000000', { method: 'PUT', body: notionAnswer }, 404],
    ['/tokens/notion/0', { method: 'POST', body: notionAnswer }, 405],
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

/** Some minutes after a first refusal: the moment a second one counts. */
const LATER = () => Date.now() + REFUSAL_RETRY_MS + 1000;

test('one refused renewal keeps the sign-in; a second one minutes later deletes it and reports it as expired', async () => {
  const e = env();
  const s = services([[400, { error: 'invalid_grant' }], [400, { error: 'invalid_grant' }], [400, { error: 'invalid_grant' }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, expires_in: 60 } });
  const first = await call(e, s, '/tokens');
  assert.equal(first.body.notion.access_token, 'n-access');
  assert.deepEqual(first.body.expired, []);
  assert.equal((await storedOf(e, 'a1', 'notion')).refresh_token, 'n-refresh');
  // Refused again right away (two renewals crossing): still kept.
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: {} })).status, 502);
  assert.ok(e.SYNC.map.has(tokenKey('a1', 'notion')));
  const got = await call(e, s, '/tokens', { now: LATER() });
  assert.equal(got.body.notion, null);
  assert.deepEqual(got.body.expired, ['notion']);
  assert.equal(e.SYNC.map.has(tokenKey('a1', 'notion')), false);
  assert.equal(e.SYNC.map.has(refusalKey('a1', 'notion')), false);
});

test('a refusal from before the sign-in was stored again does not count against the new one', async () => {
  const e = env();
  const s = services([[400, { error: 'invalid_grant' }], [400, { error: 'invalid_grant' }], [200, { access_token: 'n3', refresh_token: 'r3', expires_in: 3600 }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: notionAnswer });
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: {} })).status, 502);
  // The user signs in again a little later; that sign-in is refused once, much later.
  const again = Date.now() + 60 * 1000;
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, access_token: 'n-new', refresh_token: 'r-new' }, now: again });
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: {}, now: again + 2 * REFUSAL_RETRY_MS })).status, 502);
  assert.equal((await storedOf(e, 'a1', 'notion')).refresh_token, 'r-new');
  // And a renewal that works afterwards is stored as always.
  const ok = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: {}, now: again + 3 * REFUSAL_RETRY_MS });
  assert.equal(ok.body.access_token, 'n3');
});

test('a service error keeps the current token', async () => {
  const e = env();
  const s = services([[500, {}], [503, {}]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, expires_in: 60 } });
  assert.equal((await call(e, s, '/tokens')).body.notion.access_token, 'n-access');
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: {} })).status, 502);
  assert.ok(e.SYNC.map.has(tokenKey('a1', 'notion')));
});

test('only a refused refresh token removes the sign-in: rate limits and other failures keep it', async () => {
  const e = env();
  const answers = [[429, {}], [401, { error: 'invalid_client' }], [403, {}], [400, { error: 'invalid_request' }], [200, { token_type: 'bearer' }]];
  const s = services(answers.map((a) => [...a]));
  await call(e, s, '/tokens/notion', { method: 'PUT', body: notionAnswer });
  const statuses = [];
  for (let i = 0; i < answers.length; i += 1) statuses.push((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: {} })).status);
  assert.deepEqual(statuses, [429, 502, 502, 502, 502]);
  assert.equal((await storedOf(e, 'a1', 'notion')).refresh_token, 'n-refresh');
  assert.equal((await call(e, s, '/tokens')).body.notion.access_token, 'n-access');
});

test('a refusal after another device renewed uses that device\'s token, also when it shows up late', async () => {
  const other = { access_token: 'n-other', refresh_token: 'r-other', expires_at: NOW + 3600 * 1000, updated_at: NOW, workspace_name: 'Werk', workspace_id: 'w1' };
  for (const acctOf of [() => '0', (second) => second]) {
    const e = env();
    const s = services([[400, { error: 'invalid_grant' }], [400, { error: 'invalid_grant' }], [400, { error: 'invalid_grant' }]]);
    await call(e, s, '/tokens/notion', { method: 'POST', body: notionAnswer });
    const second = (await call(e, s, '/tokens/notion', { method: 'POST', body: { ...notionAnswer, access_token: 'n-b', refresh_token: 'r-b', workspace_id: 'w2' } })).body.acct;
    const acct = acctOf(second);
    const path = acct === '0' ? '/tokens/notion/refresh' : `/tokens/notion/${acct}/refresh`;
    const before = await storedOf(e, 'a1', 'notion', acct);

    // The other device's entry only becomes readable during the pause.
    waits.length = 0;
    s.wait = async () => e.SYNC.map.set(tokenKey('a1', 'notion', acct), await seal(JSON.stringify(other), SECRET));
    const late = await call(e, s, path, { method: 'POST', body: { access_token: before.access_token } });
    assert.equal(late.status, 200);
    assert.equal(late.body.access_token, 'n-other');
    assert.deepEqual(waits, [RACE_WAIT_MS]);
    assert.equal((await storedOf(e, 'a1', 'notion', acct)).refresh_token, 'r-other');
    if (acct !== '0') assert.deepEqual(JSON.parse(e.SYNC.map.get(indexKey('a1', 'notion'))), [second]);

    // Still the same token after the pause: kept for now, and the account goes when the service
    // still refuses it some minutes later.
    s.wait = null;
    waits.length = 0;
    const kept = await call(e, s, path, { method: 'POST', body: { access_token: 'n-other' } });
    assert.equal(kept.status, 502);
    assert.deepEqual(waits, [RACE_WAIT_MS]);
    assert.equal((await storedOf(e, 'a1', 'notion', acct)).refresh_token, 'r-other');
    const gone = await call(e, s, path, { method: 'POST', body: { access_token: 'n-other' }, now: LATER() });
    assert.equal(gone.status, 410);
    assert.equal(e.SYNC.map.has(tokenKey('a1', 'notion', acct)), false);
    if (acct !== '0') assert.equal(e.SYNC.map.has(indexKey('a1', 'notion')), false);
  }
});

test('an account id this server never handed out is not stored', async () => {
  const e = env();
  const s = services();
  const first = await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: 'cu1', account_key: 'u1' } });
  assert.equal(first.body.acct, '0');
  const unknown = await call(e, s, '/tokens/clickup/abcdefghij0', { method: 'PUT', body: { access_token: 'orphan' } });
  assert.equal(unknown.status, 404);
  assert.equal(e.SYNC.map.has(tokenKey('a1', 'clickup', 'abcdefghij0')), false);
  assert.equal(e.SYNC.map.has(indexKey('a1', 'clickup')), false);
  assert.equal((await call(e, s, '/tokens/clickup/0', { method: 'PUT', body: { access_token: 'cu1b' } })).status, 200);
  const second = await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: 'cu2', account_key: 'u2' } });
  assert.equal((await call(e, s, `/tokens/clickup/${second.body.acct}`, { method: 'PUT', body: { access_token: 'cu2b' } })).status, 200);
});

test('a forced renewal after a 401 returns a new token, or 410 when it is refused', async () => {
  const e = env();
  const s = services([[200, { access_token: 'n2', refresh_token: 'r2', expires_in: 3600 }], [400, { error: 'invalid_grant' }], [400, { error: 'invalid_grant' }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', body: notionAnswer });
  const renewed = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n-access' } });
  assert.equal(renewed.status, 200);
  assert.equal(renewed.body.access_token, 'n2');
  assert.ok(!renewed.text.includes('r2'));
  // A second device that got a 401 with the old token gets the new one without another renewal.
  const second = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n-access' } });
  assert.equal(second.body.access_token, 'n2');
  assert.equal(s.notionCalls().length, 1);
  // The new one is refused, and again some minutes later: renewal fails and the entry is gone.
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n2' } })).status, 502);
  const refused = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n2' }, now: LATER() });
  assert.equal(refused.status, 410);
  assert.equal(e.SYNC.map.has(tokenKey('a1', 'notion')), false);
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST' })).status, 410);
});

test('a ClickUp or Toggl sign-in only goes after the service itself refused its token twice, minutes apart', async () => {
  for (const [service, token] of [['clickup', 'cu'], ['toggl', 'tg']]) {
    const e = env();
    const s = services();
    await call(e, s, `/tokens/${service}`, { method: 'PUT', body: { access_token: token, account_key: 'u1' } });
    const refresh = (now) => call(e, s, `/tokens/${service}/refresh`, { method: 'POST', body: { access_token: token }, now });
    // The service can't be asked: nothing is removed.
    assert.equal((await refresh()).status, 502);
    assert.ok(e.SYNC.map.has(tokenKey('a1', service)));
    // The service still takes the token: the app gets it back.
    s.taken = { [token]: 200 };
    const kept = await refresh();
    assert.equal(kept.status, 200);
    assert.equal(kept.body.access_token, token);
    // Refused once is not proof.
    s.taken = { [token]: 401 };
    assert.equal((await refresh()).status, 502);
    assert.equal((await refresh(NOW + 1000)).status, 502);
    assert.ok(e.SYNC.map.has(tokenKey('a1', service)));
    const gone = await refresh(LATER());
    assert.equal(gone.status, 410);
    assert.equal(e.SYNC.map.has(tokenKey('a1', service)), false);
    assert.equal(s.notionCalls().length, 0);
  }
});

test('a refusal the service took back does not count towards removing a ClickUp sign-in', async () => {
  const e = env();
  const s = services();
  await call(e, s, '/tokens/clickup', { method: 'PUT', body: { access_token: 'cu', account_key: 'u1' } });
  const refresh = (now) => call(e, s, '/tokens/clickup/refresh', { method: 'POST', body: { access_token: 'cu' }, now });
  s.taken = { cu: 401 };
  assert.equal((await refresh()).status, 502);
  s.taken = { cu: 200 };
  assert.equal((await refresh(NOW + 1000)).status, 200);
  s.taken = { cu: 401 };
  assert.equal((await refresh(LATER())).status, 502, 'the first refusal again');
  assert.ok(e.SYNC.map.has(tokenKey('a1', 'clickup')));
});

test('a Notion sign-in without a refresh token is kept while Notion takes its token', async () => {
  const e = env();
  const s = services();
  s.workspaces = { 'n-old': WS_A };
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { access_token: 'n-old', workspace_id: WS_A } });
  const kept = await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n-old' } });
  assert.equal(kept.status, 200);
  s.workspaces = {};
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n-old' } })).status, 502);
  assert.equal((await call(e, s, '/tokens/notion/refresh', { method: 'POST', body: { access_token: 'n-old' }, now: LATER() })).status, 410);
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

test('disconnecting an extra Google account also forgets its Google Tasks times sign-in, the others stay', async () => {
  const e = env();
  const s = services();
  const added = await call(e, s, '/tokens/google', { method: 'POST', body: { access_token: 'good-x2', refresh_token: 'g-refresh', expires_in: 3600 } });
  const accounts = ['X2@example.com', 'main@example.com'].map((email) => ({ email, master: 'm', device: 'd' }));
  await e.SYNC.put('gtt:a1', await seal(JSON.stringify({ accounts }), SECRET));
  assert.equal((await call(e, s, `/tokens/google/${added.body.acct}`, { method: 'DELETE' })).status, 200);
  assert.deepEqual(JSON.parse(await unseal(e.SYNC.map.get('gtt:a1'), SECRET)).accounts.map((a) => a.email), ['main@example.com']);
});

test('a GET makes at most one tokeninfo call and one renewal', async () => {
  const e = env();
  const s = services([[200, { access_token: 'n2', refresh_token: 'r2', expires_in: 3600 }]]);
  await call(e, s, '/tokens/notion', { method: 'PUT', token: 'good-limit', body: { ...notionAnswer, expires_in: 10 } });
  await call(e, s, '/tokens/clickup', { method: 'PUT', token: 'good-limit', body: { access_token: 'cu' } });
  // Notion could not be asked about the workspace at the sign-in: that question is still open.
  s.workspaces = { n2: WS_A };
  const before = s.calls.length;
  await call(e, s, '/tokens', { token: 'good-limit' });
  // tokeninfo is cached from the PUTs, so only the renewal and the open question go out.
  assert.deepEqual(s.calls.slice(before).map((c) => new URL(c.url).pathname), ['/v1/oauth/token', '/v1/users/me']);
  await call(e, s, '/tokens', { token: 'good-limit' });
  assert.equal(s.calls.length - before, 2, 'nothing left to ask');
});

test('several accounts per service: the first is account 0, others get an id, the same one is replaced', async () => {
  const e = env();
  const s = services();
  const first = await call(e, s, '/tokens/notion', { method: 'POST', body: notionAnswer });
  assert.equal(first.body.acct, '0');
  const second = await call(e, s, '/tokens/notion', { method: 'POST', body: { ...notionAnswer, access_token: 'n-b', workspace_id: 'ws2', workspace_name: 'Thuis', bot_id: 'bot2' } });
  assert.match(second.body.acct, /^a[a-z0-9]{10}$/);
  const raw = e.SYNC.map.get(tokenKey('a1', 'notion', second.body.acct));
  assert.ok(raw && !raw.includes('n-b'), 'never stored in plain text');
  // Connecting the same workspace again replaces it instead of adding a third.
  const again = await call(e, s, '/tokens/notion', { method: 'POST', body: { ...notionAnswer, access_token: 'n-b2', workspace_id: 'ws2', workspace_name: 'Thuis', refresh_token: undefined } });
  assert.equal(again.body.acct, second.body.acct);
  const keptRefresh = JSON.parse(await unseal(e.SYNC.map.get(tokenKey('a1', 'notion', second.body.acct)), SECRET));
  assert.equal(keptRefresh.refresh_token, 'n-refresh', 'a reconnect without a refresh token keeps the old one');
  // ClickUp and Toggl use the account_key the app sends.
  const cu1 = await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: 'cu1', account_key: 'u1', workspace_name: 'wim' } });
  const cu2 = await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: 'cu2', account_key: 'u2', workspace_name: 'werk' } });
  assert.equal(cu1.body.acct, '0');
  assert.notEqual(cu2.body.acct, '0');

  const got = await call(e, s, '/tokens');
  assert.deepEqual(got.body.accounts.notion.map((a) => [a.acct, a.access_token, a.workspace_name]), [
    ['0', 'n-access', 'Werk'],
    [second.body.acct, 'n-b2', 'Thuis'],
  ]);
  assert.equal(got.body.accounts.clickup.length, 2);
  // Apps from before accounts still see account 0 at the top level.
  assert.equal(got.body.notion.access_token, 'n-access');
  assert.equal(got.body.notion.acct, undefined);
  assert.ok(!got.text.includes('refresh'));

  // Removing one account leaves the others.
  assert.equal((await call(e, s, `/tokens/notion/${second.body.acct}`, { method: 'DELETE' })).status, 200);
  const after = await call(e, s, '/tokens');
  assert.deepEqual(after.body.accounts.notion.map((a) => a.acct), ['0']);
  assert.equal(e.SYNC.map.has(indexKey('a1', 'notion')), false);
  // Account 0 stays the id of the workspace that had it: another one never takes its place.
  await call(e, s, '/tokens/notion', { method: 'DELETE' });
  const next = await call(e, s, '/tokens/notion', { method: 'POST', body: { ...notionAnswer, workspace_id: 'ws3' } });
  assert.match(next.body.acct, /^a/);
  const back = await call(e, s, '/tokens/notion', { method: 'POST', body: notionAnswer });
  assert.equal(back.body.acct, '0');
});

test('PUT with an account replaces that account; a missing one cannot be created that way', async () => {
  const e = env();
  const s = services();
  await call(e, s, '/tokens/toggl', { method: 'POST', body: { access_token: 'tg1', account_key: '1', workspace_name: 'a@x' } });
  const b = await call(e, s, '/tokens/toggl', { method: 'POST', body: { access_token: 'tg2', account_key: '2', workspace_name: 'b@x' } });
  const put = await call(e, s, `/tokens/toggl/${b.body.acct}`, { method: 'PUT', body: { access_token: 'tg2b', account_key: '2', workspace_name: 'b@x' } });
  assert.equal(put.body.acct, b.body.acct);
  const got = await call(e, s, '/tokens');
  assert.deepEqual(got.body.accounts.toggl.map((a) => a.access_token), ['tg1', 'tg2b']);
});

test('at most MAX_ACCOUNTS accounts per service', async () => {
  const e = env();
  const s = services();
  for (let i = 0; i < MAX_ACCOUNTS; i += 1) {
    assert.equal((await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: `cu${i}`, account_key: `u${i}` } })).status, 200);
  }
  assert.equal((await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: 'cux', account_key: 'ux' } })).status, 409);
});

test('extra Google accounts: checked with Google, never the main account, renewed by the server', async () => {
  const e = env();
  const s = services([], [[200, { access_token: 'good-x2-new', expires_in: 3600 }], [400, { error: 'invalid_grant' }], [400, { error: 'invalid_grant' }]]);
  // Without a refresh token the server could not keep it working.
  assert.equal((await call(e, s, '/tokens/google', { method: 'POST', body: { access_token: 'good-x2', expires_in: 3600 } })).status, 400);
  // The main account itself is refused.
  assert.equal((await call(e, s, '/tokens/google', { method: 'POST', body: { access_token: 'good-a1', refresh_token: 'r', expires_in: 3600 } })).status, 409);
  const added = await call(e, s, '/tokens/google', { method: 'POST', body: { access_token: 'good-x2', refresh_token: 'g-refresh', expires_in: 120 } });
  assert.equal(added.status, 200);
  assert.equal(added.body.workspace_name, 'x2@example.com');
  assert.ok(!added.text.includes('g-refresh'));
  // The same Google account again replaces it.
  const same = await call(e, s, '/tokens/google', { method: 'POST', body: { access_token: 'good-x2', refresh_token: 'g-refresh', expires_in: 120 } });
  assert.equal(same.body.acct, added.body.acct);

  // Expires within 5 minutes: renewed on the next list, keeping the refresh token.
  const got = await call(e, s, '/tokens');
  assert.equal(got.body.accounts.google.length, 1);
  assert.equal(got.body.accounts.google[0].access_token, 'good-x2-new');
  assert.equal(got.body.accounts.google[0].workspace_name, 'x2@example.com');
  assert.equal(got.body.google, undefined, 'not shown to apps from before accounts');
  const stored = JSON.parse(await unseal(e.SYNC.map.get(tokenKey('a1', 'google', added.body.acct)), SECRET));
  assert.equal(stored.refresh_token, 'g-refresh');
  const sent = new URLSearchParams(s.calls.find((c) => c.url === 'https://oauth2.googleapis.com/token').body);
  assert.equal(sent.get('grant_type'), 'refresh_token');
  assert.equal(sent.get('refresh_token'), 'g-refresh');

  // Google refuses the refresh token, and again some minutes later: the account is gone and reported.
  assert.equal((await call(e, s, `/tokens/google/${added.body.acct}/refresh`, { method: 'POST', body: { access_token: 'good-x2-new' } })).status, 502);
  const refused = await call(e, s, `/tokens/google/${added.body.acct}/refresh`, { method: 'POST', body: { access_token: 'good-x2-new' }, now: LATER() });
  assert.equal(refused.status, 410);
  const after = await call(e, s, '/tokens');
  assert.deepEqual(after.body.accounts.google, []);
});

test('a KV error while reading the account index fails the list instead of leaving accounts out', async () => {
  const e = env();
  const s = services();
  await call(e, s, '/tokens/toggl', { method: 'POST', body: { access_token: 'tg-1', account_key: 'u1', workspace_name: 'one' } });
  await call(e, s, '/tokens/toggl', { method: 'POST', body: { access_token: 'tg-2', account_key: 'u2', workspace_name: 'two' } });
  const ok = await call(e, s, '/tokens');
  assert.equal(ok.body.accounts.toggl.length, 2);
  const get = e.SYNC.get;
  e.SYNC.get = async (key, type) => {
    if (key === indexKey('a1', 'toggl')) throw new Error('KV GET failed: 500');
    return get(key, type);
  };
  await assert.rejects(() => call(e, s, '/tokens'), /KV GET failed/);
});

test('a Notion sign-in files its Google account under the Notion workspace, and signing out takes it off', async () => {
  const e = env();
  const s = services();
  const ws = '1b2c3d4e-0000-4000-8000-00000000abcd';
  s.workspaces = { 'n-access': ws };
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, workspace_id: ws } });
  await call(e, s, '/tokens/notion', { method: 'PUT', token: 'good-b2', body: { ...notionAnswer, workspace_id: ws } });
  assert.deepEqual(await notionAccounts(e, ws), ['a1', 'b2']);
  await call(e, s, '/tokens/notion', { method: 'DELETE' });
  assert.deepEqual(await notionAccounts(e, ws), ['b2']);
  await call(e, s, '/tokens/notion', { method: 'DELETE', token: 'good-b2' });
  assert.equal(e.SYNC.map.has(notionIndexKey(ws)), false);
});

test('a Notion sign-in from before the index is filed when an app lists its sign-ins', async () => {
  const e = env();
  const s = services();
  const ws = '1b2c3d4e-0000-4000-8000-00000000abcd';
  s.workspaces = { 'n-access': ws };
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, workspace_id: ws } });
  e.SYNC.map.delete(notionIndexKey(ws));
  await call(e, s, '/tokens');
  assert.deepEqual(await notionAccounts(e, ws), ['a1']);
});

test('serviceToken renews a token that expires soon, and serviceAccounts lists accounts without tokens', async () => {
  const e = env();
  await e.SYNC.put(tokenKey('a1', 'notion'), await seal(JSON.stringify({ access_token: 'old', refresh_token: 'r1', expires_at: NOW + 60000, workspace_name: 'WS' }), SECRET));
  const s = services([[200, { access_token: 'fresh', refresh_token: 'r2', expires_in: 3600 }]]);
  assert.equal(await serviceToken(e, 'a1', 'notion', '0', s.fetchImpl, NOW, async () => {}), 'fresh');
  const stored = JSON.parse(await unseal(await e.SYNC.get(tokenKey('a1', 'notion')), SECRET));
  assert.equal(stored.refresh_token, 'r2', 'the renewed sign-in is kept for the apps too');
  assert.equal(await serviceToken(e, 'a1', 'notion', '0', s.fetchImpl, NOW, async () => {}), 'fresh', 'no second renewal');
  assert.equal(await serviceToken(e, 'a1', 'clickup', '0', s.fetchImpl, NOW), null);
  assert.equal(await serviceToken(e, 'a1', 'notion', '../x', s.fetchImpl, NOW), null);
  assert.deepEqual(await serviceAccounts(e, 'a1', 'notion'), [{ acct: '0', workspace_name: 'WS', workspace_id: null }]);
});

test('a refresh that reads an old copy does not delete the sign-in of just now', async () => {
  const e = env();
  const s = services();
  await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: 'old', account_key: '7' } });
  const stale = e.SYNC.map.get(tokenKey('a1', 'clickup'));
  await call(e, s, '/tokens/clickup', { method: 'POST', body: { access_token: 'new', account_key: '7' } });
  const fresh = e.SYNC.get;
  let first = true;
  e.SYNC.get = async (key, type) => {
    if (key === tokenKey('a1', 'clickup') && first) {
      first = false;
      return stale;
    }
    return fresh(key, type);
  };
  const res = await call(e, s, '/tokens/clickup/refresh', { method: 'POST', body: { access_token: 'old' } });
  assert.equal(res.status, 200);
  assert.equal(res.body.access_token, 'new');
  assert.ok(e.SYNC.map.has(tokenKey('a1', 'clickup')));
});

test('an extra account signed in again after it was gone gets the id it had', async () => {
  const e = env();
  const s = services();
  const add = async (token, key) => (await call(e, s, '/tokens/toggl', { method: 'POST', body: { access_token: token, account_key: key } })).body.acct;
  assert.equal(await add('w1', 'work'), '0');
  const extra = await add('p1', 'private');
  const third = await add('t1', 'third');
  assert.notEqual(extra, third);
  await call(e, s, `/tokens/toggl/${extra}`, { method: 'DELETE' });
  assert.equal(await add('p2', 'private'), extra);
});


test('a Notion sign-in is filed under a workspace only when Notion says its token reaches that workspace', async () => {
  const e = env();
  const s = services();
  s.workspaces = { 'n-real': WS_A, 'n-elsewhere': WS_B };
  await call(e, s, '/tokens/notion', { method: 'POST', token: 'good-victim', body: { access_token: 'n-real', workspace_id: WS_A } });
  // Strangers with their own Google accounts: a made-up token, and a real token of another workspace.
  for (const sub of ['s1', 's2', 's3', 's4']) {
    assert.equal((await call(e, s, '/tokens/notion', { method: 'POST', token: `good-${sub}`, body: { access_token: 'made-up', workspace_id: WS_A } })).status, 200);
  }
  const other = await call(e, s, '/tokens/notion', { method: 'POST', token: 'good-s5', body: { access_token: 'n-elsewhere', workspace_id: WS_A } });
  assert.deepEqual(await notionAccounts(e, WS_A), ['victim']);
  // The workspace the token really reaches is the one kept and filed.
  assert.equal(other.body.workspace_id, WS_B);
  assert.deepEqual(await notionAccounts(e, WS_B), ['s5']);
  // Listing the sign-ins doesn't file an unproven one either, and asks Notion about a refused token once a day at most.
  const asked = s.meCalls().length;
  await call(e, s, '/tokens', { token: 'good-s1' });
  assert.equal(s.meCalls().length, asked);
  await call(e, s, '/tokens', { token: 'good-s1', now: NOW + 25 * 60 * 60 * 1000 });
  assert.equal(s.meCalls().length, asked + 1);
  assert.deepEqual(await notionAccounts(e, WS_A), ['victim']);
});

test('a Notion sign-in stays filed as the app says when Notion takes the token without naming a workspace', async () => {
  const e = env();
  const s = services();
  s.workspaces = { 'n-access': 'unsaid' };
  const put = await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, workspace_id: WS_A } });
  assert.equal(put.body.workspace_id, WS_A);
  assert.deepEqual(await notionAccounts(e, WS_A), ['a1']);
  // A token Notion refuses is still not filed.
  await call(e, s, '/tokens/notion', { method: 'POST', token: 'good-s1', body: { access_token: 'made-up', workspace_id: WS_A } });
  assert.deepEqual(await notionAccounts(e, WS_A), ['a1']);
});

test('the workspace is compared without dashes and capitals', async () => {
  const e = env();
  const s = services();
  s.workspaces = { 'n-access': WS_A.replace(/-/g, '').toUpperCase() };
  const put = await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, workspace_id: WS_A } });
  assert.equal(put.body.workspace_id, WS_A);
  assert.deepEqual(await notionAccounts(e, WS_A), ['a1']);
});

test('a Notion sign-in is saved when Notion cannot be asked, and filed when an app lists its sign-ins later', async () => {
  const e = env();
  const s = services();
  s.workspaces = { 'n-access': 503 };
  const put = await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, workspace_id: WS_A } });
  assert.equal(put.status, 200);
  assert.equal(put.body.workspace_id, WS_A);
  assert.deepEqual(await notionAccounts(e, WS_A), []);
  s.workspaces = { 'n-access': WS_A };
  await call(e, s, '/tokens');
  assert.deepEqual(await notionAccounts(e, WS_A), ['a1']);
  // Proven once: not asked again.
  const asked = s.meCalls().length;
  await call(e, s, '/tokens');
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, workspace_id: WS_A } });
  assert.equal(s.meCalls().length, asked);
});

test('a renewed Notion sign-in stays filed without asking Notion again', async () => {
  const e = env();
  const s = services([[200, { access_token: 'n2', refresh_token: 'r2', expires_in: 3600, workspace_id: WS_A }]]);
  s.workspaces = { 'n-access': WS_A };
  await call(e, s, '/tokens/notion', { method: 'PUT', body: { ...notionAnswer, workspace_id: WS_A, expires_in: 60 } });
  const asked = s.meCalls().length;
  const got = await call(e, s, '/tokens');
  assert.equal(got.body.notion.access_token, 'n2');
  await call(e, s, '/tokens');
  assert.equal(s.meCalls().length, asked);
  assert.deepEqual(await notionAccounts(e, WS_A), ['a1']);
});

test('an account that changes to another Notion workspace is taken off the old one', async () => {
  const e = env();
  const s = services();
  s.workspaces = { 'n-a': WS_A, 'n-b': WS_B, 'n-c': WS_A };
  await call(e, s, '/tokens/notion', { method: 'POST', body: { access_token: 'n-a', workspace_id: WS_A, account_key: 'k1' } });
  const second = await call(e, s, '/tokens/notion', { method: 'POST', body: { access_token: 'n-c', workspace_id: WS_A, account_key: 'k2' } });
  assert.notEqual(second.body.acct, '0');
  // Account 0 moves to another workspace: the other account still reaches the first one.
  await call(e, s, '/tokens/notion/0', { method: 'PUT', body: { access_token: 'n-b', workspace_id: WS_B, account_key: 'k1' } });
  assert.deepEqual(await notionAccounts(e, WS_A), ['a1']);
  assert.deepEqual(await notionAccounts(e, WS_B), ['a1']);
  await call(e, s, `/tokens/notion/${second.body.acct}`, { method: 'PUT', body: { access_token: 'n-b', workspace_id: WS_B } });
  assert.deepEqual(await notionAccounts(e, WS_A), []);
  assert.deepEqual(await notionAccounts(e, WS_B), ['a1']);
});

test('a sign-in from before the check that Notion places elsewhere is filed where it belongs', async () => {
  const e = env();
  const s = services();
  s.workspaces = { old: WS_B };
  await e.SYNC.put(tokenKey('a1', 'notion'), await seal(JSON.stringify({ access_token: 'old', workspace_id: WS_A, updated_at: NOW }), SECRET));
  await e.SYNC.put(notionIndexKey(WS_A), JSON.stringify(['a1', 'b2']));
  const got = await call(e, s, '/tokens');
  assert.equal(got.body.notion.workspace_id, WS_B);
  assert.deepEqual(await notionAccounts(e, WS_A), ['b2']);
  assert.deepEqual(await notionAccounts(e, WS_B), ['a1']);
});

test('an extra Google account while Google is down is a server error, not a refused sign-in', async () => {
  const e = env();
  const s = services();
  const fetchImpl = (url, init) =>
    String(url).endsWith('access_token=good-extra') ? Promise.resolve(new Response('', { status: 503 })) : s.fetchImpl(url, init);
  const answer = await call(e, { ...s, fetchImpl }, '/tokens/google', { method: 'PUT', body: { access_token: 'good-extra', refresh_token: 'r', expires_in: 3600 } });
  assert.equal(answer.status, 502);
});
