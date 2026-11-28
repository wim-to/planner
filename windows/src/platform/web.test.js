import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createWebPlatform } from './web.js';
import { localJson } from './storage.js';

function memStore() {
  const m = new Map();
  return { getItem: (k) => (m.has(k) ? m.get(k) : null), setItem: (k, v) => m.set(k, String(v)), removeItem: (k) => m.delete(k), m };
}

function setup(search, fetchImpl = async () => ({ status: 200, json: async () => ({ access_token: 'tok', refresh_token: 'r', expires_in: 3600 }) })) {
  const session = memStore();
  const local = memStore();
  const assigned = [];
  const replaced = [];
  const location = { origin: 'https://planner.wim.to', search, assign: (u) => assigned.push(u) };
  const history = { replaceState: (...a) => replaced.push(a) };
  const p = createWebPlatform({ storage: localJson(local), session, location, history, fetchImpl });
  return { p, session, local, assigned, replaced };
}

test('sign-in leaves for the start page and keeps the verifier for this tab only', async () => {
  const { p, session, assigned } = setup('');
  p.signIn('google');
  await new Promise((r) => setTimeout(r, 20));
  assert.match(assigned[0], /^https:\/\/planner\.wim\.to\/auth\/google\/start\?platform=web&challenge=/);
  assert.equal(JSON.parse(session.getItem('planner.pkce')).service, 'google');
});

test('the callback is redeemed with the kept verifier and the address is cleaned', async () => {
  const posted = [];
  const { p, session, local, replaced } = setup('?service=google&code=C&state=S', async (url, init) => (posted.push(JSON.parse(init.body)), { status: 200, json: async () => ({ access_token: 'tok', expires_in: 60 }) }));
  session.setItem('planner.pkce', JSON.stringify({ service: 'google', verifier: 'V' }));
  assert.deepEqual(await p.completeSignIn(), { service: 'google' });
  assert.deepEqual(posted[0], { code: 'C', state: 'S', verifier: 'V' });
  assert.equal(replaced.length, 1);
  assert.equal(session.getItem('planner.pkce'), null);
  assert.equal(JSON.parse(local.getItem('planner.auth.google')).accessToken, 'tok');
  assert.equal((await p.accounts()).google.connected, true);
});

test('a callback without a matching verifier or with an error is refused', async () => {
  assert.deepEqual(await setup('?service=notion&code=C&state=S').p.completeSignIn(), { service: 'notion', error: 'verifier_missing' });
  assert.deepEqual(await setup('?service=notion&error=access_denied').p.completeSignIn(), { service: 'notion', error: 'access_denied' });
  assert.equal(await setup('').p.completeSignIn(), null);
});
