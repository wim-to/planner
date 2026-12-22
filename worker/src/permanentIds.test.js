// Every account keeps its id for good, and the sign-ins in the account's own storage (writer.js).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { keptIdsKey, ownerKey, seal, serviceAccounts, serviceToken, tokenKey, unseal } from './tokens.js';
import { memoryWriters } from './testkit.js';

const SECRET = 's'.repeat(40);

/** Google, Notion's token endpoint, ClickUp's user (token `cu-<id>`) and Toggl's me (`tg-<id>`). */
function world({ writer = true } = {}) {
  const map = new Map();
  const e = {
    SYNC: {
      map,
      get: async (key, type) => (map.has(key) ? (type === 'json' ? JSON.parse(map.get(key)) : map.get(key)) : null),
      put: async (key, value) => void map.set(key, value),
      delete: async (key) => void map.delete(key),
    },
    STATE_SECRET: SECRET,
    GOOGLE_CLIENT_ID: 'gid',
    GOOGLE_CLIENT_SECRET: 'g',
    NOTION_CLIENT_ID: 'n',
    NOTION_CLIENT_SECRET: 'ns',
  };
  const w = { e, who: 0, renewals: 0, clickupDown: false };
  const used = new Set();
  w.fetch = async (url, init = {}) => {
    const u = String(url);
    if (u.includes('tokeninfo')) return Response.json({ azp: 'gid', aud: 'gid', sub: new URL(u).searchParams.get('access_token'), email: 'x@example.com' });
    if (u === 'https://api.clickup.com/api/v2/user') {
      w.who += 1;
      return w.clickupDown ? new Response('{}', { status: 503 }) : Response.json({ user: { id: Number(init.headers.Authorization.split('-')[1]) } });
    }
    if (u === 'https://api.track.toggl.com/api/v9/me') {
      w.who += 1;
      return Response.json({ id: Number(atob(init.headers.Authorization.slice(6)).split(/[-:]/)[1]) });
    }
    if (u === 'https://api.notion.com/v1/oauth/token') {
      await new Promise((resolve) => setTimeout(resolve, 5));
      const old = new URLSearchParams(typeof init.body === 'string' && !init.body.startsWith('{') ? init.body : '').get('refresh_token') || JSON.parse(init.body).refresh_token;
      // Notion takes every refresh token once.
      if (used.has(old)) return Response.json({ error: 'invalid_grant' }, { status: 400 });
      used.add(old);
      w.renewals += 1;
      return Response.json({ access_token: `n${w.renewals}`, refresh_token: `r${w.renewals}`, expires_in: 3600 });
    }
    throw new Error(`unexpected ${u}`);
  };
  if (writer) e.WRITER = memoryWriters(e, { fetchImpl: (...args) => w.fetch(...args), wait: async () => {} });
  w.call = async (method, path, body, now) => {
    const r = await handleRequest(new Request(`https://p.example${path}`, { method, headers: { Authorization: 'Bearer me' }, body: body && JSON.stringify(body) }), e, w.fetch, { wait: async () => {}, now });
    return { status: r.status, body: await r.json() };
  };
  w.put = async (key, entry) => map.set(key, await seal(JSON.stringify(entry), SECRET));
  return w;
}

const notion = (ws, extra = {}) => ({ access_token: `t-${ws}`, refresh_token: `r-${ws}`, expires_in: 3600, workspace_id: ws, workspace_name: ws, ...extra });
const accts = async (w, service) => (await w.call('GET', '/tokens')).body.accounts[service].map((a) => a.acct);

for (const writer of [true, false]) {
  const where = writer ? "in the account's storage" : 'in KV';

  test(`${where}: number 0 never becomes another account's`, async () => {
    const w = world({ writer });
    assert.equal((await w.call('POST', '/tokens/notion', notion('A'))).body.acct, '0');
    assert.equal((await w.call('DELETE', '/tokens/notion/0')).status, 200);
    const b = (await w.call('POST', '/tokens/notion', notion('B'))).body.acct;
    assert.match(b, /^a[a-z0-9]{10}$/);
    // An app from before several accounts hands over its only sign-in without an id.
    assert.equal((await w.call('PUT', '/tokens/notion', notion('B'))).body.acct, b);
    const c = (await w.call('PUT', '/tokens/notion/0', notion('C'))).body.acct;
    assert.ok(c !== '0' && c !== b);
    // Disconnecting the first account late (it was offline) leaves the others alone.
    await w.call('DELETE', '/tokens/notion/0');
    assert.deepEqual(await accts(w, 'notion'), [b, c]);
    assert.equal((await w.call('POST', '/tokens/notion', notion('A'))).body.acct, '0');
    // The other one gets its own id back as well.
    await w.call('DELETE', `/tokens/notion/${b}`);
    assert.equal((await w.call('POST', '/tokens/notion', notion('B'))).body.acct, b);
  });

  test(`${where}: an old app's copy never replaces the newer sign-in the server has under its own id`, async () => {
    const w = world({ writer });
    await w.call('POST', '/tokens/notion', notion('A'));
    const b = (await w.call('POST', '/tokens/notion', notion('B', { access_token: 'new-B', refresh_token: 'new-rB' }))).body.acct;
    assert.equal((await w.call('PUT', '/tokens/notion', notion('B', { access_token: 'old-B', refresh_token: 'old-rB' }))).body.acct, b);
    const list = (await w.call('GET', '/tokens')).body.accounts.notion;
    assert.deepEqual(list.map((a) => a.access_token), ['t-A', 'new-B']);
  });

  test(`${where}: a sign-in from before owners were kept is the owner of 0`, async () => {
    const w = world({ writer });
    await w.put(tokenKey('me', 'notion'), { access_token: 'x', refresh_token: 'rx', expires_at: null, updated_at: 1, workspace_id: 'A', account_key: 'A' });
    await w.call('DELETE', '/tokens/notion');
    assert.notEqual((await w.call('POST', '/tokens/notion', notion('B'))).body.acct, '0');
    assert.equal((await w.call('POST', '/tokens/notion', notion('A'))).body.acct, '0');
  });

  test(`${where}: an old ClickUp or Toggl sign-in without a name is looked up once`, async () => {
    const w = world({ writer });
    await w.put(tokenKey('me', 'clickup'), { access_token: 'cu-7', updated_at: 1 });
    await w.put(tokenKey('me', 'toggl'), { access_token: 'tg-9', updated_at: 1 });
    w.clickupDown = true;
    assert.deepEqual(await accts(w, 'clickup'), ['0'], 'it keeps working when ClickUp has trouble');
    assert.equal(w.who, 2);
    await w.call('GET', '/tokens');
    assert.equal(w.who, 2, 'not asked again the same day');
    w.clickupDown = false;
    await w.call('GET', '/tokens', undefined, Date.now() + 25 * 60 * 60 * 1000);
    assert.equal(w.who, 3);
    assert.equal((await w.call('POST', '/tokens/clickup', { access_token: 'cu-7', account_key: '7' })).body.acct, '0');
    assert.equal((await w.call('POST', '/tokens/toggl', { access_token: 'tg-9', account_key: '9' })).body.acct, '0');
    assert.notEqual((await w.call('PUT', '/tokens/clickup', { access_token: 'cu-8' })).body.acct, '0');
    assert.equal((await w.call('GET', '/tokens')).body.clickup.access_token, 'cu-7');
  });
}

for (const writer of [true, false]) {
  test(`an account with an id from before ids were permanent gets it back (${writer ? 'writer' : 'KV'})`, async () => {
    const w = world({ writer });
    const old = 'aoldrandom1';
    await w.put(tokenKey('me', 'notion', '0'), { access_token: 'x', refresh_token: 'rx', expires_at: null, updated_at: 1, workspace_id: 'A', account_key: 'A' });
    await w.put(tokenKey('me', 'notion', old), { access_token: 'y', refresh_token: 'ry', expires_at: null, updated_at: 1, workspace_id: 'B', account_key: 'B' });
    w.e.SYNC.map.set(`tki:me:notion`, JSON.stringify([old]));
    assert.deepEqual(await accts(w, 'notion'), ['0', old]);
    await w.call('DELETE', `/tokens/notion/${old}`);
    assert.equal((await w.call('POST', '/tokens/notion', notion('B'))).body.acct, old);
    assert.notEqual((await w.call('POST', '/tokens/notion', notion('C'))).body.acct, old);
  });

  test(`a second account does not take the free 0 when it is connected again (${writer ? 'writer' : 'KV'})`, async () => {
    const w = world({ writer });
    // The first account was disconnected before its owner was kept.
    const old = 'aoldrandom1';
    await w.put(tokenKey('me', 'notion', old), { access_token: 'y', refresh_token: 'ry', expires_at: null, updated_at: 1, workspace_id: 'B', account_key: 'B' });
    w.e.SYNC.map.set(`tki:me:notion`, JSON.stringify([old]));
    await w.call('DELETE', `/tokens/notion/${old}`);
    assert.equal((await w.call('POST', '/tokens/notion', notion('B'))).body.acct, old);
  });
}

test('an account whose 0 was given up before this change still finds a first account', async () => {
  const w = world();
  assert.equal((await w.call('POST', '/tokens/clickup', { access_token: 'cu-1', account_key: '1' })).body.acct, '0');
});

test('two devices renewing at the same moment use the refresh token once and get the same token', async () => {
  const w = world();
  await w.call('POST', '/tokens/notion', notion('A', { expires_in: 10 }));
  const [list, refreshed, own] = await Promise.all([
    w.call('GET', '/tokens'),
    w.call('POST', '/tokens/notion/0/refresh', { access_token: 't-A' }),
    serviceToken(w.e, 'me', 'notion', '0', w.fetch),
  ]);
  assert.equal(w.renewals, 1);
  assert.equal(list.body.notion.access_token, 'n1');
  assert.equal(refreshed.body.access_token, 'n1');
  assert.equal(own, 'n1');
});

test('two accounts added at the same moment both stay', async () => {
  const w = world();
  await w.call('POST', '/tokens/notion', notion('A'));
  await Promise.all(['B', 'C', 'D'].map((ws) => w.call('POST', '/tokens/notion', notion(ws))));
  assert.equal((await accts(w, 'notion')).length, 4);
  assert.equal((await serviceAccounts(w.e, 'me', 'notion')).length, 4);
});

test('a sign-in stays sealed in the storage and its copy, and survives a restart without KV', async () => {
  const w = world();
  await w.call('POST', '/tokens/notion', notion('A'));
  const stored = w.e.WRITER.storages.get('me').map.get(tokenKey('me', 'notion')).value;
  assert.ok(!stored.includes('t-A') && JSON.parse(await unseal(stored, SECRET)).access_token === 't-A');
  assert.equal(w.e.SYNC.map.get(tokenKey('me', 'notion')), stored);
  w.e.SYNC.map.clear();
  w.e.WRITER.restart();
  assert.deepEqual(await accts(w, 'notion'), ['0']);
});

test('"delete my data" also clears the kept ids', async () => {
  const w = world();
  await w.call('POST', '/tokens/notion', notion('A'));
  const old = 'aoldrandom1';
  await w.put(tokenKey('me', 'notion', old), { access_token: 'y', refresh_token: 'ry', expires_at: null, updated_at: 1, workspace_id: 'B', account_key: 'B' });
  await w.call('DELETE', `/tokens/notion/${old}`);
  assert.ok(w.e.SYNC.map.has(keptIdsKey('me', 'notion')));
  const { fetch } = w;
  w.fetch = async (url, init) => (String(url).endsWith('/revoke') ? new Response('{}') : fetch(url, init));
  assert.equal((await w.call('DELETE', '/sync/all')).status, 200);
  assert.deepEqual([...w.e.SYNC.map.keys()].filter((k) => k.startsWith('tk')), []);
});

test('"delete my data" also clears whose 0 was', async () => {
  const w = world();
  await w.call('POST', '/tokens/notion', notion('A'));
  assert.ok(w.e.SYNC.map.has(ownerKey('me', 'notion')));
  const { fetch } = w;
  w.fetch = async (url, init) => (String(url).endsWith('/revoke') ? new Response('{}') : fetch(url, init));
  assert.equal((await w.call('DELETE', '/sync/all')).status, 200);
  assert.deepEqual([...w.e.SYNC.map.keys()].filter((k) => k.startsWith('tk')), []);
  for (const record of w.e.WRITER.storages.get('me').map.values()) assert.equal(record.value, null);
  assert.equal((await w.call('POST', '/tokens/notion', notion('B'))).body.acct, '0');
});

test('with the storage out of reach the apps hear "later", never "no accounts"', async () => {
  const w = world();
  await w.call('POST', '/tokens/notion', notion('A'));
  w.e.WRITER = { idFromName: (n) => n, get: () => ({ fetch: async () => { throw new Error('overloaded'); } }) };
  for (const [method, path] of [['GET', '/tokens'], ['POST', '/tokens/notion/0/refresh'], ['DELETE', '/tokens/notion/0'], ['DELETE', '/sync/all']]) {
    assert.equal((await w.call(method, path, method === 'POST' ? {} : undefined)).status, 503, `${method} ${path}`);
  }
});
