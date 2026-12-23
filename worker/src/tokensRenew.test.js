// A sign-in that changes while it is being renewed (audit 2026-12-22, round 5).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { tokenKey, unseal } from './tokens.js';
const S = 's'.repeat(40);
const kv = () => { const map = new Map(); return { map, async get(k, t) { const v = map.get(k); return v == null ? null : t === 'json' ? JSON.parse(v) : v; }, async put(k, v) { map.set(k, v); }, async delete(k) { map.delete(k); }, async list({ prefix = '' } = {}) { return { keys: [...map.keys()].filter((k) => k.startsWith(prefix)).map((name) => ({ name })), list_complete: true }; } }; };
const mk = () => ({ SYNC: kv(), STATE_SECRET: S, GOOGLE_CLIENT_ID: 'gid', GOOGLE_CLIENT_SECRET: 'g', NOTION_CLIENT_ID: 'n', NOTION_CLIENT_SECRET: 'ns' });
const req = (path, method = 'GET', body) => new Request(`https://p.example${path}`, { method, body: body && JSON.stringify(body), headers: { Authorization: 'Bearer good-a1' } });
const ans = { access_token: 'old', refresh_token: 'r-old', expires_in: 60, workspace_id: 'ws1', workspace_name: 'Old' };
function net(during) {
  return async (url) => {
    const u = String(url);
    if (u.includes('tokeninfo')) return new Response(JSON.stringify({ azp: 'gid', aud: 'gid', sub: 'a1', email: 'a@x' }));
    if (u.includes('notion.com/v1/oauth/token')) { await during(); return new Response(JSON.stringify({ access_token: 'renewed', refresh_token: 'r2', expires_in: 3600 })); }
    return new Response('{}');
  };
}
const go = (e, f, r) => handleRequest(r, e, f, { wait: async () => {} });
test('disconnect during a renewal stays disconnected', async () => {
  const e = mk(); let f;
  f = net(async () => { assert.equal((await go(e, f, req('/tokens/notion', 'DELETE'))).status, 200); });
  await go(e, f, req('/tokens/notion', 'PUT', ans));
  await go(e, f, req('/tokens'));
  assert.equal(e.SYNC.map.has(tokenKey('a1', 'notion')), false, 'sign-in is back on the server');
});
test('delete my data during a renewal leaves nothing', async () => {
  const e = mk(); let f;
  f = net(async () => { const r = await go(e, f, req('/sync/all', 'DELETE')); assert.equal(r.status, 200, await r.text()); });
  await go(e, f, req('/tokens/notion', 'PUT', ans));
  await go(e, f, req('/tokens'));
  assert.deepEqual([...e.SYNC.map.keys()].filter((k) => k.startsWith('tk')), []);
});
test('account 0 signed in again during a renewal keeps the new sign-in', async () => {
  const e = mk(); let f;
  f = net(async () => { await go(e, f, req('/tokens/notion', 'PUT', { access_token: 'new', refresh_token: 'rn', expires_in: 3600, workspace_id: 'ws1', workspace_name: 'New' })); });
  await go(e, f, req('/tokens/notion', 'PUT', ans));
  await go(e, f, req('/tokens'));
  assert.equal(JSON.parse(await unseal(e.SYNC.map.get(tokenKey('a1', 'notion')), S)).workspace_name, 'New');
});
test('a service that cannot be reached leaves the other accounts their sign-in (audit 2026-12-23, round 1)', async () => {
  const e = mk();
  const f = net(async () => { throw new TypeError('fetch failed'); });
  await go(e, f, req('/tokens/notion', 'PUT', ans));
  const answer = await go(e, f, req('/tokens'));
  assert.equal(answer.status, 200, await answer.clone().text());
  assert.ok(e.SYNC.map.has(tokenKey('a1', 'notion')), 'the sign-in stays');
});
