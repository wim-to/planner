const { test } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('crypto');
const { createAuth, createPkce, listenForCallback, sessionFrom } = require('./auth.cjs');

function memTokens() {
  const m = {};
  return {
    get: (s) => m[s] || null,
    set: (s, v) => {
      if (v) m[s] = v;
      else delete m[s];
    },
  };
}
function memFlags() {
  const m = {};
  return { get: (k) => m[k], set: (k, v) => (m[k] = v) };
}
const reply = (status, body) => ({ status, json: async () => body });

test('PKCE: the challenge is the base64url sha256 of the verifier', () => {
  const { verifier, challenge } = createPkce();
  assert.match(verifier, /^[A-Za-z0-9_-]{43}$/);
  assert.equal(challenge, crypto.createHash('sha256').update(verifier).digest('base64url'));
});

test('sessionFrom keeps the refresh token and computes the expiry', () => {
  const s = sessionFrom('google', { access_token: 'a', expires_in: 3600 }, { refreshToken: 'r' }, 1000);
  assert.deepEqual(s, { accessToken: 'a', refreshToken: 'r', expiresAt: 3601000 });
  assert.equal(sessionFrom('notion', { access_token: 'a', workspace_name: 'W' }).workspaceName, 'W');
});

test('sign-in: opens the start page, catches the callback and redeems the code', async () => {
  const tokens = memTokens();
  const posted = [];
  const changes = [];
  const auth = createAuth({
    tokens,
    flags: memFlags(),
    onChange: (c) => changes.push(c.reason),
    fetchImpl: async (url, init) => {
      posted.push({ url: String(url), body: JSON.parse(init.body) });
      return reply(200, { access_token: 'tok', refresh_token: 'ref', expires_in: 3600 });
    },
    openBrowser: async (url) => {
      const u = new URL(url);
      assert.equal(u.origin + u.pathname, 'https://planner.wim.to/auth/google/start');
      assert.equal(u.searchParams.get('platform'), 'windows');
      assert.match(u.searchParams.get('challenge'), /^[A-Za-z0-9_-]{43}$/);
      const port = u.searchParams.get('port');
      // The browser comes back after consent.
      setTimeout(() => fetch(`http://127.0.0.1:${port}/callback?service=google&code=C&state=S`), 10);
    },
  });
  const account = await auth.signIn('google');
  assert.equal(account.connected, true);
  assert.equal(posted[0].url, 'https://planner.wim.to/auth/google/token');
  assert.equal(posted[0].body.code, 'C');
  assert.equal(posted[0].body.state, 'S');
  assert.match(posted[0].body.verifier, /^[A-Za-z0-9_-]{43}$/);
  assert.equal(tokens.get('google').refreshToken, 'ref');
  assert.deepEqual(changes, ['signedIn']);
});

test('renews Google five minutes before expiry; a refused refresh asks to sign in again', async () => {
  let now = 0;
  const tokens = memTokens();
  tokens.set('google', { accessToken: 'a', refreshToken: 'r', expiresAt: 10 * 60 * 1000 });
  let answer = reply(200, { access_token: 'b', expires_in: 3600 });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: async () => answer, now: () => now });
  assert.equal(await auth.token('google'), 'a');
  now = 6 * 60 * 1000;
  assert.equal(await auth.token('google'), 'b');
  answer = reply(400, { error: 'invalid_grant' });
  assert.equal(await auth.refresh('google', 'b'), null);
  assert.deepEqual(auth.accounts().google, { connected: false, expired: true });
});

test('ClickUp has no refresh: a 401 means sign in again', async () => {
  const tokens = memTokens();
  tokens.set('clickup', { accessToken: 'c' });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: async () => assert.fail() });
  assert.equal(await auth.refresh('clickup', 'c'), null);
  assert.equal(auth.accounts().clickup.expired, true);
});

test('the callback listener only answers /callback on 127.0.0.1 and can be cancelled', async () => {
  const listener = listenForCallback({ timeoutMs: 5000 });
  const port = await listener.ready;
  assert.equal((await fetch(`http://127.0.0.1:${port}/other`)).status, 404);
  listener.cancel();
  await assert.rejects(listener.result, /SIGN_IN_CANCELLED/);
});
