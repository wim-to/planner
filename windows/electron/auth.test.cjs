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

/** A fake Planner server for /tokens; records every call as "METHOD /path". */
function tokenServer(entries = {}) {
  const calls = [];
  const server = { entries, expired: [], refreshAnswer: reply(410, { error: 'expired' }), calls };
  server.fetchImpl = async (url, init = {}) => {
    const u = new URL(String(url));
    const method = init.method || 'GET';
    calls.push(`${method} ${u.pathname}`);
    assert.equal(u.origin, 'https://planner.wim.to');
    assert.equal(init.headers.Authorization, 'Bearer g', 'the Google token is the key');
    const body = init.body ? JSON.parse(init.body) : undefined;
    if (u.pathname === '/tokens') return reply(200, { notion: server.entries.notion || null, clickup: server.entries.clickup || null, toggl: server.entries.toggl || null, expired: server.expired });
    const m = /^\/tokens\/(notion|clickup|toggl)(\/refresh)?$/.exec(u.pathname);
    if (m && m[2]) return server.refreshAnswer;
    if (m && method === 'PUT') {
      server.uploaded = body;
      server.entries[m[1]] = { access_token: body.access_token, expires_at: null, workspace_name: body.workspace_name };
      return reply(200, server.entries[m[1]]);
    }
    if (m && method === 'DELETE') {
      delete server.entries[m[1]];
      return reply(200, { ok: true });
    }
    return reply(404, {});
  };
  return server;
}

function withGoogle() {
  const tokens = memTokens();
  tokens.set('google', { accessToken: 'g', refreshToken: 'gr', expiresAt: null });
  return tokens;
}

test('Notion and ClickUp need Google first', async () => {
  const auth = createAuth({ tokens: memTokens(), flags: memFlags(), openBrowser: () => assert.fail('no browser'), fetchImpl: async () => assert.fail() });
  await assert.rejects(auth.signIn('notion'), /google_required/);
});

test('a Notion sign-in is handed to the server; this PC keeps only the access token', async () => {
  const tokens = withGoogle();
  const server = tokenServer();
  const auth = createAuth({
    tokens,
    flags: memFlags(),
    fetchImpl: async (url, init) => {
      if (String(url).endsWith('/auth/notion/token')) return reply(200, { access_token: 'n1', refresh_token: 'nr', expires_in: 3600, workspace_name: 'Werk' });
      return server.fetchImpl(url, init);
    },
    openBrowser: async (url) => {
      const port = new URL(url).searchParams.get('port');
      setTimeout(() => fetch(`http://127.0.0.1:${port}/callback?service=notion&code=C&state=S`), 10);
    },
  });
  await auth.signIn('notion');
  assert.equal(server.uploaded.refresh_token, 'nr');
  assert.equal(tokens.get('notion').refreshToken, undefined);
  assert.equal(tokens.get('notion').server, true);
  assert.deepEqual(auth.accounts().notion, { connected: true, workspaceName: 'Werk' });
});

test('another PC takes the sign-ins from the server; an older local one is uploaded once', async () => {
  const tokens = withGoogle();
  tokens.set('clickup', { accessToken: 'c-old', refreshToken: null, expiresAt: null });
  const server = tokenServer({ notion: { access_token: 'n1', expires_at: null, workspace_name: 'Werk' } });
  const changes = [];
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl, onChange: (c) => changes.push(`${c.service} ${c.reason}`) });
  await auth.sync();
  assert.equal(await auth.token('notion'), 'n1');
  assert.equal(server.uploaded.access_token, 'c-old');
  assert.equal(tokens.get('clickup').server, true);
  await auth.sync();
  assert.equal(server.calls.filter((c) => c.startsWith('PUT')).length, 1);
  assert.deepEqual(changes, ['notion signedIn']);
});

test('disconnecting deletes on the server, also when that has to wait for the next sync', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ notion: { access_token: 'n1', expires_at: null } });
  let offline = false;
  const fetchImpl = async (url, init) => {
    if (offline) throw new Error('offline');
    return server.fetchImpl(url, init);
  };
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl });
  await auth.sync();
  offline = true;
  await auth.signOut('notion');
  assert.equal(auth.accounts().notion.connected, false);
  offline = false;
  await auth.sync();
  assert.ok(server.calls.includes('DELETE /tokens/notion'));
  assert.equal(auth.accounts().notion.connected, false);
  // A disconnect on another device: this PC drops it on the next sync and never uploads it back.
  server.entries.clickup = { access_token: 'c1', expires_at: null };
  await auth.sync();
  delete server.entries.clickup;
  await auth.sync();
  assert.equal(auth.accounts().clickup.connected, false);
  assert.ok(!server.calls.some((c) => c.startsWith('PUT')));
});

test('a Notion 401 asks the server to renew; 410 or an expired report means sign in again', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ notion: { access_token: 'n1', expires_at: null } });
  server.refreshAnswer = reply(200, { access_token: 'n2', expires_at: null });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl });
  await auth.sync();
  assert.equal(await auth.refresh('notion', 'n1'), 'n2');
  assert.ok(server.calls.includes('POST /tokens/notion/refresh'));
  server.refreshAnswer = reply(410, { error: 'expired' });
  assert.equal(await auth.refresh('notion', 'n2'), null);
  assert.deepEqual(auth.accounts().notion, { connected: false, expired: true });
  tokens.set('notion', { accessToken: 'n3', expiresAt: null, server: true });
  delete server.entries.notion;
  server.expired = ['notion'];
  await auth.sync();
  assert.equal(auth.accounts().notion.expired, true);
});

test('ClickUp is not renewed: a 401 only picks up a newer token from the server', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ clickup: { access_token: 'c1', expires_at: null } });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl });
  await auth.sync();
  assert.equal(await auth.refresh('clickup', 'c1'), null);
  assert.equal(auth.accounts().clickup.connected, true, 'not marked expired');
  server.entries.clickup = { access_token: 'c2', expires_at: null };
  assert.equal(await auth.refresh('clickup', 'c1'), 'c2');
  assert.ok(!server.calls.includes('POST /tokens/clickup/refresh'));
});

test('signing out of Google drops the server-kept sign-ins on this PC only', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ notion: { access_token: 'n1', expires_at: null } });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl });
  await auth.sync();
  await auth.signOut('google');
  assert.equal(auth.accounts().notion.connected, false);
  assert.ok(!server.calls.some((c) => c.startsWith('DELETE')));
});

test('the callback listener only answers /callback on 127.0.0.1 and can be cancelled', async () => {
  const listener = listenForCallback({ timeoutMs: 5000 });
  const port = await listener.ready;
  assert.equal((await fetch(`http://127.0.0.1:${port}/other`)).status, 404);
  listener.cancel();
  await assert.rejects(listener.result, /SIGN_IN_CANCELLED/);
});

test('Toggl: the typed key is checked with Toggl, kept by the server and never renewed', async () => {
  const tokens = withGoogle();
  const server = tokenServer();
  const toggl = [];
  const auth = createAuth({
    tokens,
    flags: memFlags(),
    openBrowser: () => assert.fail('no browser'),
    fetchImpl: async (url, init = {}) => {
      if (String(url).startsWith('https://api.track.toggl.com/')) {
        toggl.push(init.headers.Authorization);
        return init.headers.Authorization === `Basic ${Buffer.from('goodkey123:api_token').toString('base64')}` ? reply(200, { email: 'wim@example.com' }) : reply(403, {});
      }
      return server.fetchImpl(url, init);
    },
  });
  await assert.rejects(auth.connectKey('toggl', 'badkey1234'), /KEY_REFUSED/);
  await assert.rejects(auth.connectKey('toggl', 'no spaces allowed'), /KEY_REFUSED/);
  assert.equal(toggl.length, 1, 'a malformed key is refused without calling Toggl');
  await assert.rejects(auth.signIn('toggl'), /connectKey/);
  const account = await auth.connectKey('toggl', ' goodkey123 ');
  assert.deepEqual(account, { connected: true, workspaceName: 'wim@example.com' });
  assert.deepEqual(server.uploaded.access_token, 'goodkey123');
  assert.equal(server.uploaded.workspace_name, 'wim@example.com');
  assert.equal(tokens.get('toggl').server, true);
  // A refused key only looks for a newer one on the server.
  assert.equal(await auth.refresh('toggl', 'goodkey123'), null);
  assert.ok(!server.calls.includes('POST /tokens/toggl/refresh'));
  assert.equal(auth.accounts().toggl.connected, true);
  await auth.signOut('toggl');
  assert.ok(server.calls.includes('DELETE /tokens/toggl'));
  assert.equal(auth.accounts().toggl.connected, false);
});

test('Toggl needs Google first', async () => {
  const auth = createAuth({ tokens: memTokens(), flags: memFlags(), openBrowser: () => assert.fail(), fetchImpl: async () => assert.fail('no call') });
  await assert.rejects(auth.connectKey('toggl', 'goodkey123'), /google_required/);
});
