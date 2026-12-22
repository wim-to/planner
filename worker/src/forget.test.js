import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { AccountWriter, storageKey } from './sync.js';
import { indexKey, notionIndexKey, refusalKey, seal, tokenKey } from './tokens.js';
import { stateKey } from './calsync.js';
import { storeKey } from './gtasktimes.js';
import { devicesKey } from './push.js';

const ORIGIN = 'https://planner.example.dev';
const SECRET = 's'.repeat(40);
const WS = '0123456789abcdef0123456789abcdef';

function memoryKv() {
  const map = new Map();
  return {
    map,
    get: async (key, type) => (map.has(key) ? (type === 'json' ? JSON.parse(map.get(key)) : map.get(key)) : null),
    put: async (key, value) => void map.set(key, value),
    delete: async (key) => void map.delete(key),
  };
}

function google({ revoke = 200 } = {}) {
  const revoked = [];
  const fetchImpl = async (url, init = {}) => {
    const u = String(url);
    if (u === 'https://oauth2.googleapis.com/revoke') {
      revoked.push(init.body);
      if (revoke === 'down') throw new Error('network');
      return new Response('{}', { status: revoke });
    }
    const token = new URL(u).searchParams.get('access_token') || '';
    if (token.startsWith('del-')) return new Response(JSON.stringify({ azp: 'gid', aud: 'gid', sub: token.split('-')[1] }));
    return new Response('{}', { status: 400 });
  };
  return { fetchImpl, revoked };
}

const req = (path, method, token, body) =>
  new Request(`${ORIGIN}${path}`, { method, headers: token ? { Authorization: `Bearer ${token}` } : {}, body: body && JSON.stringify(body) });

async function setup() {
  const env = { SYNC: memoryKv(), STATE_SECRET: SECRET, GOOGLE_CLIENT_ID: 'gid' };
  const made = new Map();
  env.WRITER = {
    idFromName: (name) => name,
    get: (id) => {
      if (!made.has(id)) made.set(id, new AccountWriter({}, env));
      return { fetch: (url, init) => made.get(id).fetch(new Request(url, init)) };
    },
  };
  const put = (key, value) => env.SYNC.put(key, value);
  const sealed = (entry) => seal(JSON.stringify(entry), SECRET);
  const extra = 'a0123456789';
  for (const sub of ['me', 'you']) {
    await put(tokenKey(sub, 'notion'), await sealed({ access_token: 'n', workspace_id: WS }));
    await put(tokenKey(sub, 'google', extra), await sealed({ access_token: 'g' }));
    await put(indexKey(sub, 'google'), JSON.stringify([extra]));
    await put(refusalKey(sub, 'notion'), '5');
    await put(tokenKey(sub, 'toggl'), 'can not be read');
    await put(stateKey(sub), JSON.stringify({ rt: 'x', lastRun: 1 }));
    await put(storeKey(sub), 'sealed');
    await put(devicesKey(sub), JSON.stringify([{ token: 'phone' }]));
  }
  await put(notionIndexKey(WS), JSON.stringify(['me', 'you']));
  return env;
}

const save = (env, g, token, doc, data, baseUpdatedAt) => handleRequest(req(`/sync/${doc}`, 'PUT', token, { data, baseUpdatedAt }), env, g.fetchImpl);

test('everything of the account goes, and nothing of another one', async () => {
  const env = await setup();
  const g = google();
  for (const sub of ['me', 'you']) for (const doc of ['settings', 'planning']) assert.equal((await save(env, g, `del-${sub}-1`, doc, { a: 1 }, 0)).status, 200);
  const others = [...env.SYNC.map.keys()].filter((k) => k.includes('you'));
  const res = await handleRequest(req('/sync/all', 'DELETE', 'del-me-1'), env, g.fetchImpl);
  assert.equal(res.status, 200);
  assert.deepEqual([...env.SYNC.map.keys()].filter((k) => k.includes('me')), []);
  assert.deepEqual([...env.SYNC.map.keys()].filter((k) => k.includes('you')), others);
  assert.deepEqual(JSON.parse(env.SYNC.map.get(notionIndexKey(WS))), ['you']);
  assert.deepEqual(g.revoked, ['token=del-me-1'], 'every device is signed out at Google');
});

test('several sign-ins of one service go in one go: each list is written once', async () => {
  const env = await setup();
  const more = ['a1111111111', 'a2222222222', 'a3333333333'];
  for (const acct of more) await env.SYNC.put(tokenKey('me', 'notion', acct), await seal(JSON.stringify({ access_token: 'n', workspace_id: WS }), SECRET));
  await env.SYNC.put(indexKey('me', 'notion'), JSON.stringify(more));
  // Workers KV takes one write a second for a key.
  const written = new Map();
  for (const op of ['put', 'delete']) {
    const real = env.SYNC[op].bind(env.SYNC);
    env.SYNC[op] = async (key, ...rest) => {
      written.set(key, (written.get(key) || 0) + 1);
      if (written.get(key) > 1) throw new Error('429 Too Many Requests');
      return real(key, ...rest);
    };
  }
  const res = await handleRequest(req('/sync/all', 'DELETE', 'del-me-7'), env, google().fetchImpl);
  assert.equal(res.status, 200);
  assert.deepEqual([...env.SYNC.map.keys()].filter((k) => k.includes('me')), []);
  assert.deepEqual(JSON.parse(env.SYNC.map.get(notionIndexKey(WS))), ['you']);
});

test('a device that still has a copy can not put it back; a new start can', async () => {
  const env = await setup();
  const g = google();
  const { updatedAt } = await (await save(env, g, 'del-me-2', 'settings', { theme: 'dark' }, 0)).json();
  await handleRequest(req('/sync/all', 'DELETE', 'del-me-2'), env, g.fetchImpl);
  assert.equal((await save(env, g, 'del-me-3', 'settings', { theme: 'light' }, updatedAt)).status, 503);
  assert.equal(env.SYNC.map.has(storageKey('me', 'settings')), false);
  const fresh = await save(env, g, 'del-me-4', 'settings', { theme: 'system' }, 0);
  assert.equal(fresh.status, 200, 'not refused with what the writer remembered');
  assert.equal((await save(env, g, 'del-me-4', 'settings', { theme: 'dark' }, (await fresh.json()).updatedAt)).status, 200);
});

test('only with a Planner sign-in, and only DELETE', async () => {
  const env = await setup();
  const g = google();
  const before = env.SYNC.map.size;
  assert.equal((await handleRequest(req('/sync/all', 'DELETE'), env, g.fetchImpl)).status, 401);
  assert.equal((await handleRequest(req('/sync/all', 'DELETE', 'bad'), env, g.fetchImpl)).status, 401);
  assert.equal((await handleRequest(req('/sync/all', 'GET', 'del-me-5'), env, g.fetchImpl)).status, 405);
  assert.equal(env.SYNC.map.size, before);
});

test('a failed step keeps the sign-in, so asking again finishes it; Google being down does not fail it', async () => {
  const env = await setup();
  const g = google({ revoke: 'down' });
  const { WRITER } = env;
  env.WRITER = { idFromName: (n) => n, get: () => ({ fetch: async () => { throw new Error('overloaded'); } }) };
  assert.equal((await handleRequest(req('/sync/all', 'DELETE', 'del-me-6'), env, g.fetchImpl)).status, 503);
  assert.deepEqual(g.revoked, []);
  env.WRITER = WRITER;
  assert.equal((await handleRequest(req('/sync/all', 'DELETE', 'del-me-6'), env, g.fetchImpl)).status, 200);
});
