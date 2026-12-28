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
  const clock = { t: 1_000_000 };
  const assigned = [];
  const replaced = [];
  const location = { origin: 'https://planner.wim.to', href: `https://planner.wim.to/${search}`, search, assign: (u) => assigned.push(u) };
  const history = { replaceState: (...a) => replaced.push(a) };
  const p = createWebPlatform({ storage: localJson(local), pending: session, location, history, fetchImpl, now: () => clock.t });
  return { p, session, local, assigned, replaced, clock };
}

test('sign-in leaves for the start page and keeps the verifier with the time it was made', async () => {
  const { p, session, assigned } = setup('');
  p.signIn('google');
  await new Promise((r) => setTimeout(r, 20));
  assert.match(assigned[0], /^https:\/\/planner\.wim\.to\/auth\/google\/start\?platform=web&challenge=/);
  const saved = JSON.parse(session.getItem('planner.pkce'));
  assert.equal(saved.service, 'google');
  assert.equal(saved.at, 1_000_000);
});

test('the callback is redeemed with the kept verifier and the address is cleaned', async () => {
  const posted = [];
  const { p, session, local, replaced } = setup('?service=google&code=C&state=S', async (url, init) => (posted.push(JSON.parse(init.body)), { status: 200, json: async () => ({ access_token: 'tok', expires_in: 60 }) }));
  session.setItem('planner.pkce', JSON.stringify({ service: 'google', verifier: 'V', at: 1_000_000 - 60_000 }));
  // A first sign-in: nobody was signed in here, so the store starts it on an empty browser.
  assert.deepEqual(await p.completeSignIn(), { service: 'google', owner: 'new' });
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

test('a verifier older than 15 minutes, or without a time, is refused', async () => {
  const old = setup('?service=notion&code=C&state=S');
  old.session.setItem('planner.pkce', JSON.stringify({ service: 'notion', verifier: 'V', at: 1_000_000 - 16 * 60_000 }));
  assert.deepEqual(await old.p.completeSignIn(), { service: 'notion', error: 'verifier_missing' });
  assert.equal(old.session.getItem('planner.pkce'), null);
  const untimed = setup('?service=notion&code=C&state=S');
  untimed.session.setItem('planner.pkce', JSON.stringify({ service: 'notion', verifier: 'V' }));
  assert.deepEqual(await untimed.p.completeSignIn(), { service: 'notion', error: 'verifier_missing' });
});

test('adding an extra Google account needs the main one and is remembered through the sign-in page', async () => {
  const none = setup('');
  await assert.rejects(none.p.signIn('google', { add: true }), /google_required/);
  const { p, session, local, assigned } = setup('');
  local.setItem('planner.auth.google', JSON.stringify({ accessToken: 'g', refreshToken: 'r', expiresAt: null }));
  p.signIn('google', { add: true });
  await new Promise((r) => setTimeout(r, 20));
  assert.match(assigned[0], /\/auth\/google\/start\?/);
  assert.equal(JSON.parse(session.getItem('planner.pkce')).add, true);
  const main = setup('');
  main.p.signIn('google');
  await new Promise((r) => setTimeout(r, 20));
  assert.equal(JSON.parse(main.session.getItem('planner.pkce')).add, undefined);
});

test('the answer for an extra Google account is handed to the server, the main sign-in stays', async () => {
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push(`${init.method || 'GET'} ${url}`);
    if (url.endsWith('/auth/google/token')) return { status: 200, json: async () => ({ access_token: 'x1', refresh_token: 'xr', expires_in: 3600 }) };
    return { status: 200, json: async () => ({ acct: 'a0123456789', access_token: 'x1', expires_at: null, workspace_name: 'ander@example.com' }) };
  };
  const { p, session, local } = setup('?service=google&code=C&state=S', fetchImpl);
  local.setItem('planner.auth.google', JSON.stringify({ accessToken: 'g', refreshToken: 'r', expiresAt: null }));
  session.setItem('planner.pkce', JSON.stringify({ service: 'google', verifier: 'V', at: 1_000_000, add: true }));
  // An added account takes nothing over: no owner.
  assert.deepEqual(await p.completeSignIn(), { service: 'google' });
  assert.ok(calls.includes('POST https://planner.wim.to/tokens/google'));
  assert.equal(JSON.parse(local.getItem('planner.auth.google')).accessToken, 'g');
  assert.deepEqual(
    (await p.accounts()).list.google.map((a) => a.acct),
    ['main', 'a0123456789'],
  );
});

test('an app shortcut of the installed website opens its action once and leaves a clean address (UX-6)', async () => {
  const { p, replaced } = setup('?open=new-task');
  assert.equal(await p.launchAction(), 'new-task');
  assert.deepEqual(replaced.at(-1), [null, '', '/']);
  const plain = setup('');
  assert.equal(await plain.p.launchAction(), null);
  assert.equal(plain.replaced.length, 0);
});

test('a tab whose account changed in another tab writes nothing more and starts again', async () => {
  const local = memStore();
  local.setItem('planner.auth.google', JSON.stringify({ accessToken: 'a', refreshToken: 'ra', expiresAt: null }));
  let reloads = 0;
  const open = () => createWebPlatform({ storage: localJson(local), pending: memStore(), location: { origin: 'https://planner.wim.to', search: '', reload: () => (reloads += 1) }, history: {}, fetchImpl: async () => ({ status: 200, json: async () => ({}), text: async () => '{}' }) });
  const one = open();
  const two = open();
  two.storage.set('planner.sync.settings', { data: 'of a' });
  assert.deepEqual(two.storage.get('planner.sync.settings'), { data: 'of a' });
  await one.signOut('google');
  one.storage.set('planner.sync.settings', null);
  two.storage.set('planner.sync.settings', { data: 'of a' });
  assert.equal(two.storage.get('planner.sync.settings'), null);
  assert.equal((await two.request('google', { path: 'users/me/calendarList' })).status, 401);
  assert.equal(reloads, 1);
  assert.equal(two.restarting(), true);
});

test('Google Drive: the picker opens in its own window and answers on the channel', async () => {
  const channels = [];
  class Channel {
    constructor(name) {
      this.name = name;
      channels.push(this);
    }
    close() {
      this.closed = true;
    }
  }
  const windows = [];
  const posted = [];
  let status = 200;
  let blocked = false;
  const p = createWebPlatform({
    storage: localJson(memStore()),
    pending: memStore(),
    location: { origin: 'https://planner.wim.to', href: 'https://planner.wim.to/', search: '' },
    history: { replaceState: () => {} },
    fetchImpl: async (url, init) => (posted.push({ url, body: JSON.parse(init.body) }), { status, json: async () => (status === 200 ? { files: [{ fileUrl: 'u', title: 'Plan', mimeType: 'm' }] } : { error: 'drive_failed' }) }),
    openWindow: () => (blocked ? null : (windows.push({ location: {} }), windows.at(-1))),
    Channel,
  });
  const open = async () => {
    const n = windows.length;
    const result = p.pickDriveFiles();
    result.catch(() => {});
    assert.equal(windows.length, n + 1, 'opened in the click itself');
    await new Promise((r) => setTimeout(r, 20));
    const url = new URL(windows.at(-1).location.href);
    return { result, url, challenge: url.searchParams.get('challenge'), answer: (data) => channels.at(-1).onmessage({ data }) };
  };

  const one = await open();
  assert.equal(one.url.pathname, '/auth/google/start');
  assert.equal(one.url.searchParams.get('pick'), '1');
  // Another tab's choice is not this one's.
  one.answer({ challenge: 'other', code: 'X', state: 'X', picked_file_ids: 'x' });
  one.answer({ challenge: one.challenge, code: 'C', state: 'S', picked_file_ids: 'a1' });
  assert.deepEqual(await one.result, [{ fileUrl: 'u', title: 'Plan', mimeType: 'm' }]);
  assert.equal(posted[0].url, 'https://planner.wim.to/auth/google/files');
  assert.deepEqual({ ...posted[0].body, verifier: '' }, { code: 'C', state: 'S', verifier: '', picked: 'a1' });
  assert.equal(channels[0].closed, true);

  const cancelled = await open();
  cancelled.answer({ challenge: cancelled.challenge, error: 'access_denied' });
  assert.equal(await cancelled.result, null);

  const waiting = await open();
  const next = await open();
  assert.equal(await waiting.result, null);
  status = 502;
  next.answer({ challenge: next.challenge, code: 'C', state: 'S', picked_file_ids: 'a1' });
  await assert.rejects(next.result, /drive_failed/);
  blocked = true;
  await assert.rejects(p.pickDriveFiles(), /popup_blocked/);
});
