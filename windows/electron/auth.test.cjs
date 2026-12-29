const { test } = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('crypto');
const { createAuth, createPkce, emailFromIdToken, listenForCallback, mainOwner, mergeExpired, otherMain, sessionFrom } = require('./auth.cjs');

function memTokens() {
  const m = {};
  const lists = {};
  return {
    get: (s) => m[s] || null,
    set: (s, v) => {
      if (v) m[s] = v;
      else delete m[s];
    },
    getList: (s) => (lists[s] ? structuredClone(lists[s]) : null),
    setList: (s, v) => {
      if (v) lists[s] = structuredClone(v);
      else delete lists[s];
    },
    lists,
  };
}
function memFlags() {
  const m = {};
  return { get: (k) => m[k], set: (k, v) => (m[k] = v) };
}
const reply = (status, body) => ({ status, json: async () => body });
const idToken = (claims) => `x.${Buffer.from(JSON.stringify(claims)).toString('base64url')}.y`;

/** The state the server signs for a start page: it carries the challenge (worker/src/oauth.js, signState). */
const stateOf = (u) => `${Buffer.from(JSON.stringify({ c: u.searchParams.get('challenge') })).toString('base64url')}.sig`;

test('PKCE: the challenge is the base64url sha256 of the verifier', () => {
  const { verifier, challenge } = createPkce();
  assert.match(verifier, /^[A-Za-z0-9_-]{43}$/);
  assert.equal(challenge, crypto.createHash('sha256').update(verifier).digest('base64url'));
});

test('sessionFrom keeps the refresh token, computes the expiry and reads the Google e-mail', () => {
  const s = sessionFrom('google', { access_token: 'a', expires_in: 3600 }, { refreshToken: 'r' }, 1000);
  assert.deepEqual(s, { accessToken: 'a', refreshToken: 'r', expiresAt: 3601000 });
  assert.equal(sessionFrom('notion', { access_token: 'a', workspace_name: 'W' }).workspaceName, 'W');
  assert.equal(sessionFrom('google', { access_token: 'a', id_token: idToken({ email: 'wim@example.com' }) }).email, 'wim@example.com');
  assert.equal(sessionFrom('google', { access_token: 'b' }, { email: 'wim@example.com' }).email, 'wim@example.com', 'kept on renewal');
  assert.equal(emailFromIdToken('garbage'), '');
  assert.equal(sessionFrom('google', { access_token: 'a', email: 'plain@example.com' }).email, 'plain@example.com', 'the server sends a plain e-mail field');
  assert.equal(sessionFrom('google', { access_token: 'a', email: 'plain@example.com', id_token: idToken({ email: 'wim@example.com' }) }).email, 'plain@example.com');
  assert.equal(sessionFrom('google', { access_token: 'a', email: 42 }, { email: 'wim@example.com' }).email, 'wim@example.com', 'a value that is no address is ignored');
});

test('expired accounts stay listed until connected again under the same name', () => {
  const fresh = [{ acct: '0', name: 'Werk' }];
  const local = [
    { acct: 'aaaaaaaaaaa', name: 'Thuis', accessToken: 't' },
    { acct: 'abbbbbbbbbb', name: 'Oud', expired: true },
    { acct: 'acccccccccc', name: 'Werk', expired: true },
  ];
  assert.deepEqual(
    mergeExpired(fresh, local, ['aaaaaaaaaaa']).map((a) => [a.acct, !!a.expired]),
    [
      ['0', false],
      ['aaaaaaaaaaa', true],
      ['abbbbbbbbbb', true],
    ],
  );
});

test('an ended account with the same name as another one still shows that it ended', () => {
  const list = mergeExpired([{ acct: '0', name: 'Notion' }], [{ acct: '0', name: 'Notion' }, { acct: 'aaaaaaaaaaa', name: 'Notion' }], ['aaaaaaaaaaa']);
  assert.deepEqual(list.map((a) => [a.acct, !!a.expired]), [['0', false], ['aaaaaaaaaaa', true]]);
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
      return reply(200, { access_token: 'tok', refresh_token: 'ref', expires_in: 3600, id_token: idToken({ email: 'wim@example.com' }) });
    },
    openBrowser: async (url) => {
      const u = new URL(url);
      assert.equal(u.origin + u.pathname, 'https://planner.wim.to/auth/google/start');
      assert.equal(u.searchParams.get('platform'), 'windows');
      assert.match(u.searchParams.get('challenge'), /^[A-Za-z0-9_-]{43}$/);
      const port = u.searchParams.get('port');
      // The browser comes back after consent.
      setTimeout(() => fetch(`http://127.0.0.1:${port}/callback?service=google&code=C&state=${stateOf(u)}`), 10);
    },
  });
  const account = await auth.signIn('google');
  assert.equal(account.connected, true);
  assert.equal(posted[0].url, 'https://planner.wim.to/auth/google/token');
  assert.equal(posted[0].body.code, 'C');
  assert.match(posted[0].body.state, /^[A-Za-z0-9_-]+\.sig$/);
  assert.match(posted[0].body.verifier, /^[A-Za-z0-9_-]{43}$/);
  assert.equal(tokens.get('google').refreshToken, 'ref');
  assert.deepEqual(changes, ['signedIn']);
  assert.deepEqual(auth.accounts().list.google, [{ acct: 'main', name: 'wim@example.com', main: true }]);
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

test('a rate limit or server error on renewal keeps the Google sign-in (only 400 asks to sign in again)', async () => {
  for (const [status, error] of [[429, 'rate_limited'], [502, 'bad_gateway'], [500, 'error'], [503, 'unavailable']]) {
    const tokens = memTokens();
    tokens.set('google', { accessToken: 'a', refreshToken: 'r', expiresAt: null });
    const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: async () => reply(status, { error }) });
    await assert.rejects(auth.refresh('google', 'a'), /Could not renew/);
    assert.equal(auth.accounts().google.connected, true, `HTTP ${status} is temporary`);
    assert.equal(tokens.get('google').refreshToken, 'r');
    assert.equal(await auth.token('google'), 'a');
  }
});

/**
 * A fake Planner server for /tokens with several accounts per service (worker/src/tokens.js);
 * records every call as "METHOD /path".
 */
function tokenServer(entries = {}) {
  const calls = [];
  let next = 0;
  const server = { entries, expiredAccounts: [], refreshAnswer: reply(410, { error: 'expired' }), calls, posted: [], mainSub: 'main-sub' };
  const list = (svc) => (server.entries[svc] = server.entries[svc] || []);
  server.fetchImpl = async (url, init = {}) => {
    const u = new URL(String(url));
    const method = init.method || 'GET';
    calls.push(`${method} ${u.pathname}`);
    assert.equal(u.origin, 'https://planner.wim.to');
    assert.equal(init.headers.Authorization, 'Bearer g', 'the main Google token is the key');
    const body = init.body ? JSON.parse(init.body) : undefined;
    if (u.pathname === '/tokens') {
      const accounts = Object.fromEntries(['google', 'notion', 'clickup', 'toggl'].map((s) => [s, list(s).map(({ account_key: _key, ...e }) => e)]));
      return reply(200, { accounts, expiredAccounts: server.expiredAccounts });
    }
    const m = /^\/tokens\/(google|notion|clickup|toggl)(?:\/([a-z0-9]{1,11}))?(\/refresh)?$/.exec(u.pathname);
    if (!m) return reply(404, {});
    const [, svc, acct = '0', refresh] = m;
    if (refresh) return server.refreshAnswer;
    if (method === 'POST') {
      server.posted.push({ svc, body });
      if (svc === 'google' && body.sub === server.mainSub) return reply(409, { error: 'main_account' });
      const key = body.account_key || body.workspace_id || body.access_token;
      const same = list(svc).find((e) => e.account_key === key);
      const id = same ? same.acct : list(svc).some((e) => e.acct === '0') ? `a${String(next++).padStart(10, '0')}` : '0';
      const entry = { acct: id, access_token: body.access_token, expires_at: null, workspace_name: body.workspace_name || null, workspace_id: body.workspace_id || null, account_key: key };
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
    return reply(404, {});
  };
  return server;
}

function withGoogle() {
  const tokens = memTokens();
  tokens.set('google', { accessToken: 'g', refreshToken: 'gr', expiresAt: null, email: 'wim@example.com' });
  return tokens;
}

/** An auth whose sign-in page answers at once with the given token answer for `service`. */
function signInAuth({ tokens, server, answers, flags = memFlags(), onChange, extra = async () => null }) {
  return createAuth({
    tokens,
    flags,
    onChange,
    fetchImpl: async (url, init) => {
      const m = /\/auth\/(\w+)\/token$/.exec(String(url));
      if (m) return reply(200, answers.shift());
      const other = await extra(String(url), init);
      return other || server.fetchImpl(url, init);
    },
    openBrowser: async (url) => {
      const u = new URL(url);
      opened.push(u);
      const port = u.searchParams.get('port');
      const service = u.pathname.split('/')[2];
      setTimeout(() => fetch(`http://127.0.0.1:${port}/callback?service=${service}&code=C&state=${stateOf(u)}`), 10);
    },
  });
}
/** The sign-in pages signInAuth opened, newest last. */
const opened = [];

test('other accounts need the main Google account first', async () => {
  const auth = createAuth({ tokens: memTokens(), flags: memFlags(), openBrowser: () => assert.fail('no browser'), fetchImpl: async () => assert.fail() });
  await assert.rejects(auth.signIn('notion'), /google_required/);
  await assert.rejects(auth.signIn('google', { add: true }), /google_required/);
});

test('several Notion accounts: each sign-in is added on the server; this PC keeps only access tokens', async () => {
  const tokens = withGoogle();
  const server = tokenServer();
  const auth = signInAuth({
    tokens,
    server,
    answers: [
      { access_token: 'n1', refresh_token: 'nr1', expires_in: 3600, workspace_name: 'Werk', workspace_id: 'w1' },
      { access_token: 'n2', refresh_token: 'nr2', expires_in: 3600, workspace_name: 'Thuis', workspace_id: 'w2' },
      { access_token: 'n3', refresh_token: 'nr3', expires_in: 3600, workspace_name: 'Werk', workspace_id: 'w1' },
    ],
  });
  assert.deepEqual(await auth.signIn('notion'), { acct: '0', name: 'Werk' });
  assert.equal(server.posted[0].body.refresh_token, 'nr1', 'the server gets the refresh token');
  const second = await auth.signIn('notion', { add: true });
  assert.match(second.acct, /^a[a-z0-9]{10}$/);
  assert.ok(!JSON.stringify(tokens.lists).includes('nr'), 'no refresh token on this PC');
  assert.equal(await auth.token('notion'), 'n1', 'no account = account 0');
  assert.equal(await auth.token('notion', second.acct), 'n2');
  // The same workspace again replaces it instead of adding a third.
  await auth.signIn('notion');
  assert.equal(await auth.token('notion', '0'), 'n3');
  assert.deepEqual(auth.accounts().list.notion, [
    { acct: '0', name: 'Werk' },
    { acct: second.acct, name: 'Thuis' },
  ]);
  assert.deepEqual(auth.accounts().notion, { connected: true, workspaceName: 'Werk' });
});

test('ClickUp: who the account is comes from ClickUp’s /user', async () => {
  const tokens = withGoogle();
  const server = tokenServer();
  const asked = [];
  const auth = signInAuth({
    tokens,
    server,
    answers: [{ access_token: 'c1' }],
    extra: async (url, init) => {
      if (!url.startsWith('https://api.clickup.com/')) return null;
      asked.push([url, init.headers.Authorization]);
      return reply(200, { user: { id: 42, email: 'wim@werk.be' } });
    },
  });
  assert.deepEqual(await auth.signIn('clickup', { add: true }), { acct: '0', name: 'wim@werk.be' });
  assert.deepEqual(asked, [['https://api.clickup.com/api/v2/user', 'c1']]);
  assert.equal(server.posted[0].body.account_key, '42');
  assert.equal(server.posted[0].body.workspace_name, 'wim@werk.be');
});

test('an extra Google account is kept by the server; the main account itself is refused', async () => {
  const tokens = withGoogle();
  const server = tokenServer();
  const auth = signInAuth({
    tokens,
    server,
    answers: [
      { access_token: 'x1', refresh_token: 'xr', expires_in: 3600, sub: 'other' },
      { access_token: 'x2', refresh_token: 'xr2', expires_in: 3600, sub: 'main-sub' },
    ],
  });
  const added = await auth.signIn('google', { add: true });
  assert.equal(added.acct, '0');
  assert.equal(opened.at(-1).searchParams.get('extra'), '1', 'the server asks an extra account for fewer scopes');
  assert.equal(tokens.get('google').accessToken, 'g', 'the main account is untouched');
  assert.equal(await auth.token('google'), 'g');
  assert.equal(await auth.token('google', 'main'), 'g');
  assert.equal(await auth.token('google', '0'), 'x1');
  await assert.rejects(auth.signIn('google', { add: true }), /MAIN_ACCOUNT/);
  assert.deepEqual(
    auth.accounts().list.google.map((a) => a.acct),
    ['main', '0'],
  );
});

test('an older sign-in handed over gets the id the server gives it, not another account\'s 0', async () => {
  const tokens = withGoogle();
  tokens.set('clickup', { accessToken: 'c-old', refreshToken: null, expiresAt: null });
  const server = tokenServer({});
  server.placedAs = 'a0000000009';
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl, onChange: () => {} });
  await auth.sync();
  assert.deepEqual(auth.accounts().list.clickup.map((x) => x.acct), ['a0000000009']);
});

test('another PC takes the accounts from the server; an older local sign-in is uploaded once', async () => {
  const tokens = withGoogle();
  tokens.set('clickup', { accessToken: 'c-old', refreshToken: null, expiresAt: null });
  tokens.set('notion', { accessToken: 'n-stale', expiresAt: null, server: true });
  const server = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null, workspace_name: 'Werk' }, { acct: 'abcdefghijk', access_token: 'n2', expires_at: null, workspace_name: 'Thuis' }] });
  const changes = [];
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl, onChange: (c) => changes.push(`${c.service}:${c.acct} ${c.reason}`) });
  assert.equal(await auth.token('clickup'), 'c-old', 'the old sign-in works until it is migrated');
  await auth.sync();
  assert.equal(await auth.token('notion'), 'n1');
  assert.equal(await auth.token('notion', 'abcdefghijk'), 'n2');
  assert.equal(server.uploaded.access_token, 'c-old');
  assert.equal(tokens.get('clickup'), null, 'the old copy is gone');
  assert.equal(tokens.get('notion'), null);
  assert.equal(await auth.token('clickup'), 'c-old');
  await auth.sync();
  assert.equal(server.calls.filter((c) => c.startsWith('PUT')).length, 1);
  assert.ok(changes.includes('notion:abcdefghijk signedIn'));
});

test('disconnecting one account deletes it on the server, also when that has to wait for the next sync', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null }, { acct: 'abcdefghijk', access_token: 'n2', expires_at: null }] });
  let offline = false;
  const fetchImpl = async (url, init) => {
    if (offline) throw new Error('offline');
    return server.fetchImpl(url, init);
  };
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl });
  await auth.sync();
  offline = true;
  await auth.signOut('notion', 'abcdefghijk');
  assert.deepEqual(
    auth.accounts().list.notion.map((a) => a.acct),
    ['0'],
  );
  offline = false;
  await auth.sync();
  assert.ok(server.calls.includes('DELETE /tokens/notion/abcdefghijk'));
  assert.equal(server.entries.notion.length, 1);
  assert.equal(auth.accounts().notion.connected, true, 'the other account stays');
  // A disconnect on another device: this PC drops it on the next sync and never uploads it back.
  server.entries.clickup = [{ acct: '0', access_token: 'c1', expires_at: null }];
  await auth.sync();
  server.entries.clickup = [];
  await auth.sync();
  assert.equal(auth.accounts().clickup.connected, false);
  assert.ok(!server.calls.some((c) => c.startsWith('PUT')));
});

test('connecting again before a waiting disconnect is sent keeps the account', async () => {
  const server = tokenServer({ toggl: [{ acct: '0', access_token: 'goodkey123', expires_at: null, account_key: '7' }] });
  let refused = false;
  const fetchImpl = async (url, init = {}) => {
    if (String(url).startsWith('https://api.track.toggl.com/')) return reply(200, { id: 7, email: 'wim@example.com' });
    return refused && init.method === 'DELETE' ? reply(503, {}) : server.fetchImpl(url, init);
  };
  const auth = createAuth({ tokens: withGoogle(), flags: memFlags(), openBrowser: () => {}, fetchImpl });
  await auth.sync();
  refused = true;
  await auth.signOut('toggl', '0');
  refused = false;
  await auth.connectKey('toggl', 'goodkey123');
  await auth.sync();
  assert.equal(server.entries.toggl.length, 1, 'still on the server');
  assert.equal(auth.accounts().toggl.connected, true);
});

test('an account connected while a sync waits for its list is not dropped by that list', async () => {
  const server = tokenServer({});
  let hold = null;
  const fetchImpl = async (url, init = {}) => {
    if (String(url).startsWith('https://api.track.toggl.com/')) return reply(200, { id: 7, email: 'wim@example.com' });
    const answer = await server.fetchImpl(url, init);
    if (String(url).endsWith('/tokens') && (init.method || 'GET') === 'GET' && hold) await hold;
    return answer;
  };
  const auth = createAuth({ tokens: withGoogle(), flags: memFlags(), openBrowser: () => {}, fetchImpl });
  let release;
  hold = new Promise((resolve) => (release = resolve));
  const sync = auth.sync();
  await new Promise((resolve) => setTimeout(resolve, 5));
  await auth.connectKey('toggl', 'goodkey123');
  release();
  await sync;
  assert.equal(auth.accounts().toggl.connected, true);
});

test('a Notion 401 asks the server to renew that account; 410 marks only that one expired', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null, workspace_name: 'Werk' }, { acct: 'abcdefghijk', access_token: 'm1', expires_at: null, workspace_name: 'Thuis' }] });
  server.refreshAnswer = reply(200, { acct: 'abcdefghijk', access_token: 'm2', expires_at: null, workspace_name: 'Thuis' });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl });
  await auth.sync();
  assert.equal(await auth.refresh('notion', 'm1', 'abcdefghijk'), 'm2');
  assert.ok(server.calls.includes('POST /tokens/notion/abcdefghijk/refresh'));
  server.refreshAnswer = reply(410, { error: 'expired' });
  assert.equal(await auth.refresh('notion', 'm2', 'abcdefghijk'), null);
  assert.deepEqual(auth.accounts().list.notion, [
    { acct: '0', name: 'Werk' },
    { acct: 'abcdefghijk', name: 'Thuis', expired: true },
  ]);
  assert.equal(await auth.token('notion', 'abcdefghijk'), null);
  // The server reports an account it could not renew: it shows "Aanmelding verlopen" too.
  server.entries.notion = [];
  server.expiredAccounts = [{ service: 'notion', acct: '0' }];
  await auth.sync();
  assert.deepEqual(auth.accounts().notion, { connected: false, expired: true });
});

test('a rate limit or server error while renewing a Notion account keeps that account', async () => {
  for (const [status, error] of [[429, 'rate_limited'], [502, 'bad_gateway']]) {
    const tokens = withGoogle();
    const server = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null, workspace_name: 'Werk' }] });
    server.refreshAnswer = reply(status, { error });
    const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl });
    await auth.sync();
    await assert.rejects(auth.refresh('notion', 'n1', '0'), /Could not renew/);
    assert.equal(auth.accounts().notion.connected, true, `HTTP ${status} is temporary`);
    assert.equal(auth.accounts().list.notion[0].expired, undefined);
  }
});

test('ClickUp is not renewed: a 401 only picks up a newer token from the server', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ clickup: [{ acct: '0', access_token: 'c1', expires_at: null }] });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl });
  await auth.sync();
  assert.equal(await auth.refresh('clickup', 'c1'), null);
  assert.equal(auth.accounts().clickup.connected, true, 'not marked expired');
  server.entries.clickup = [{ acct: '0', access_token: 'c2', expires_at: null }];
  assert.equal(await auth.refresh('clickup', 'c1'), 'c2');
  assert.ok(!server.calls.some((c) => c.endsWith('/refresh')));
});

test('signing out of the main Google account drops every account on this PC only', async () => {
  const tokens = withGoogle();
  const server = tokenServer({ notion: [{ acct: '0', access_token: 'n1', expires_at: null }], google: [{ acct: '0', access_token: 'x1', expires_at: null }] });
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: server.fetchImpl });
  await auth.sync();
  await auth.signOut('google');
  assert.equal(auth.accounts().notion.connected, false);
  assert.deepEqual(auth.accounts().list.google, []);
  assert.equal(await auth.token('google', '0'), null);
  assert.ok(!server.calls.some((c) => c.startsWith('DELETE')));
});

test('Google Drive: the picker opens in the browser and its files come back by name', async () => {
  const posted = [];
  const started = [];
  let answer = 'service=drive&code=C&picked_file_ids=a1,b2';
  let page = '';
  let files = reply(200, { files: [{ fileUrl: 'https://drive.google.com/open?id=a1', title: 'Plan', mimeType: 'application/pdf' }] });
  const make = (tokens) =>
    createAuth({
      tokens,
      flags: memFlags(),
      fetchImpl: async (url, init) => (posted.push({ url: String(url), body: JSON.parse(init.body) }), files),
      openBrowser: async (url) => {
        const u = new URL(url);
        started.push(u.searchParams);
        if (answer) setTimeout(async () => (page = await (await fetch(`http://127.0.0.1:${u.searchParams.get('port')}/callback?${answer}&state=${stateOf(u)}`)).text()), 10);
      },
    });
  const auth = make(withGoogle());
  assert.deepEqual(await auth.pickDriveFiles(), [{ fileUrl: 'https://drive.google.com/open?id=a1', title: 'Plan', mimeType: 'application/pdf' }]);
  assert.equal(started[0].get('pick'), '1');
  assert.equal(started[0].get('platform'), 'windows');
  assert.equal(posted[0].url, 'https://planner.wim.to/auth/google/files');
  assert.deepEqual({ ...posted[0].body, verifier: '', state: '' }, { code: 'C', state: '', verifier: '', picked: 'a1,b2' });
  await new Promise((r) => setTimeout(r, 50));
  assert.match(page, /You can close this tab/);
  assert.doesNotMatch(page, /Signed in/);

  // Closed without choosing: nothing, and nothing is asked of the server.
  for (const none of ['service=drive&error=access_denied', 'service=drive&code=C&picked_file_ids=']) {
    answer = none;
    assert.equal(await auth.pickDriveFiles(), null, none);
  }
  assert.equal(posted.length, 1);

  // A sign-in's answer isn't a choice of files, and a refusal is an error.
  answer = 'service=google&code=C';
  await assert.rejects(auth.pickDriveFiles(), /invalid_callback/);
  answer = 'service=drive&code=C&picked_file_ids=a1';
  files = reply(502, { error: 'drive_failed' });
  await assert.rejects(auth.pickDriveFiles(), /drive_failed/);

  // Another choice ends the one still waiting.
  answer = '';
  const first = auth.pickDriveFiles();
  await new Promise((r) => setTimeout(r, 20));
  answer = 'service=drive&error=access_denied';
  assert.equal(await auth.pickDriveFiles(), null);
  assert.equal(await first, null);
  await assert.rejects(make(memTokens()).pickDriveFiles(), /google_required/);
});

test('the callback listener only answers /callback on 127.0.0.1 and can be cancelled', async () => {
  const listener = listenForCallback({ timeoutMs: 5000 });
  const port = await listener.ready;
  assert.equal((await fetch(`http://127.0.0.1:${port}/other`)).status, 404);
  listener.cancel();
  await assert.rejects(listener.result, /SIGN_IN_CANCELLED/);
});

test('an answer of another sign-in changes nothing: the one that waits still ends as it should', async () => {
  const mine = 'c'.repeat(43);
  const listener = listenForCallback({ timeoutMs: 5000, challenge: mine });
  const at = `http://127.0.0.1:${await listener.ready}/callback?service=google`;
  const state = (c) => stateOf(new URL(`https://x.test/?challenge=${c}`));
  for (const other of ['&error=access_denied', '&code=C&state=S', `&code=C&state=${state('d'.repeat(43))}`]) assert.equal((await fetch(at + other)).status, 400, other);
  assert.equal((await fetch(`${at}&code=C&state=${state(mine)}`)).status, 200);
  assert.equal((await listener.result).code, 'C');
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
        return init.headers.Authorization === `Basic ${Buffer.from('goodkey123:api_token').toString('base64')}` ? reply(200, { id: 7, email: 'wim@example.com' }) : reply(403, {});
      }
      return server.fetchImpl(url, init);
    },
  });
  await assert.rejects(auth.connectKey('toggl', 'badkey1234'), /KEY_REFUSED/);
  await assert.rejects(auth.connectKey('toggl', 'no spaces allowed'), /KEY_REFUSED/);
  assert.equal(toggl.length, 1, 'a malformed key is refused without calling Toggl');
  await assert.rejects(auth.signIn('toggl'), /connectKey/);
  const account = await auth.connectKey('toggl', ' goodkey123 ');
  assert.deepEqual(account, { acct: '0', name: 'wim@example.com' });
  assert.deepEqual(server.posted[0].body, { access_token: 'goodkey123', account_key: '7', workspace_name: 'wim@example.com' });
  // A refused key only looks for a newer one on the server.
  assert.equal(await auth.refresh('toggl', 'goodkey123'), null);
  assert.ok(!server.calls.some((c) => c.endsWith('/refresh')));
  assert.equal(auth.accounts().toggl.connected, true);
  await auth.signOut('toggl', '0');
  assert.ok(server.calls.includes('DELETE /tokens/toggl/0'));
  assert.equal(auth.accounts().toggl.connected, false);
});

test('Toggl needs Google first', async () => {
  const auth = createAuth({ tokens: memTokens(), flags: memFlags(), openBrowser: () => assert.fail(), fetchImpl: async () => assert.fail('no call') });
  await assert.rejects(auth.connectKey('toggl', 'goodkey123'), /google_required/);
});

test('another Google account never replaces the main one, also after the sign-in expired', async () => {
  const tokens = withGoogle();
  const flags = memFlags();
  const answers = [
    { access_token: 'x', refresh_token: 'xr', expires_in: 3600, email: 'savoie@example.com' },
    { access_token: 'x', refresh_token: 'xr', expires_in: 3600, email: 'savoie@example.com' },
    { access_token: 'w', refresh_token: 'wr', expires_in: 3600, email: 'Wim@Example.com' },
    { access_token: 's', refresh_token: 'sr', expires_in: 3600, email: 'savoie@example.com' },
  ];
  const refused = async (url) => (url.endsWith('/auth/google/refresh') ? reply(400, { error: 'invalid_grant' }) : null);
  const auth = signInAuth({ tokens, server: tokenServer(), answers, flags, extra: refused });
  await assert.rejects(auth.signIn('google'), /OTHER_MAIN_ACCOUNT wim@example\.com/);
  assert.equal(tokens.get('google').refreshToken, 'gr');
  // An expired sign-in still remembers who it was.
  assert.equal(await auth.refresh('google', 'g'), null);
  assert.equal(tokens.get('google'), null);
  await assert.rejects(auth.signIn('google'), /OTHER_MAIN_ACCOUNT wim@example\.com/);
  // The same account again: what this PC holds is still its own.
  const again = await auth.signIn('google');
  assert.equal(again.connected, true);
  assert.equal(again.owner, 'same');
  assert.equal(tokens.get('google').refreshToken, 'wr');
  // After signing out, any account may be the main one, and it starts on an empty PC.
  await auth.signOut('google');
  const next = await auth.signIn('google');
  assert.equal(next.connected, true);
  assert.equal(next.owner, 'new');
  assert.equal(tokens.get('google').email, 'savoie@example.com');
});

test('signing out of the main account also drops sign-ins the server never got and disconnects that waited', async () => {
  const tokens = withGoogle();
  const flags = memFlags();
  // A Notion sign-in from before the server kept them, and a disconnect that could not be sent.
  tokens.set('notion', { accessToken: 'old-notion', expiresAt: null });
  flags.set('unlink.clickup', ['0']);
  const auth = createAuth({ tokens, flags, openBrowser: () => {}, fetchImpl: tokenServer().fetchImpl });
  await auth.signOut('google');
  assert.equal(tokens.get('notion'), null);
  assert.equal(auth.accounts().notion.connected, false);
  assert.ok(!flags.get('unlink.clickup'));
});

test('mainOwner: only a renewed sign-in of the same address keeps what the PC holds', () => {
  assert.equal(mainOwner(false, null, 'a@x.nl'), 'new');
  assert.equal(mainOwner(false, 'a@x.nl', 'a@x.nl'), 'new');
  assert.equal(mainOwner(true, 'a@x.nl', ' A@X.nl '), 'same');
  assert.equal(mainOwner(true, null, 'a@x.nl'), 'unknown');
  assert.equal(mainOwner(true, 'a@x.nl', ''), 'unknown');
  assert.equal(mainOwner(true, 'a@x.nl', undefined), 'unknown');
});

test('otherMain only refuses a different address', () => {
  assert.equal(otherMain('a@x.nl', 'b@x.nl'), 'a@x.nl');
  assert.equal(otherMain('a@x.nl', ' A@X.nl '), null);
  assert.equal(otherMain(null, 'b@x.nl'), null);
  assert.equal(otherMain('a@x.nl', ''), null);
});

test('a renewal that answers after signing out does not sign in again', async () => {
  const tokens = withGoogle();
  tokens.set('google', { accessToken: 'a', refreshToken: 'ra', expiresAt: 1 });
  let answer;
  const auth = createAuth({ tokens, flags: memFlags(), openBrowser: () => {}, fetchImpl: () => new Promise((r) => (answer = () => r({ status: 200, json: async () => ({ access_token: 'a2', expires_in: 60 }) }))) });
  const asked = auth.token('google');
  await new Promise((r) => setTimeout(r, 0));
  await auth.signOut('google');
  answer();
  assert.equal(await asked, null);
  assert.equal(auth.accounts().google.connected, false);
});

test('a request that is no address gets an answer instead of stopping the app', async () => {
  const listener = listenForCallback({ timeoutMs: 5000 });
  const port = await listener.ready;
  const answer = await new Promise((resolve, reject) => {
    const socket = require('node:net').connect(port, '127.0.0.1', () => socket.write('GET // HTTP/1.1\r\nHost: x\r\nConnection: close\r\n\r\n'));
    socket.once('data', (d) => resolve(String(d))).once('error', reject);
  });
  assert.match(answer, /^HTTP\/1\.1 400/);
  listener.cancel();
  await assert.rejects(listener.result, /SIGN_IN_CANCELLED/);
});
