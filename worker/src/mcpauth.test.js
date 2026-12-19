import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { challengeFor, signState, verifyState, GOOGLE_SCOPES } from './oauth.js';
import { allowedRedirect, CODE_TTL_MS, redirectMatches, sealMcp, subFromIdToken, unsealMcp } from './mcpauth.js';

const ORIGIN = 'https://planner.example.dev';
const SECRET = 's'.repeat(40);
const NOW = Date.now();
const env = { STATE_SECRET: SECRET, GOOGLE_CLIENT_ID: 'gid', GOOGLE_CLIENT_SECRET: 'gsecret' };
const VERIFIER = 'v'.repeat(64);
const CLAUDE = 'https://claude.ai/api/mcp/auth_callback';

const b64 = (o) => btoa(JSON.stringify(o)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const idToken = (claims) => `${b64({ alg: 'none' })}.${b64(claims)}.sig`;

const get = (path, headers = {}) => new Request(`${ORIGIN}${path}`, { headers });
const postJson = (path, body) => new Request(`${ORIGIN}${path}`, { method: 'POST', body: JSON.stringify(body), headers: { 'Content-Type': 'application/json' } });
const postForm = (path, fields) => new Request(`${ORIGIN}${path}`, { method: 'POST', body: new URLSearchParams(fields).toString(), headers: { 'Content-Type': 'application/x-www-form-urlencoded' } });

/** Google's token endpoint: answers `answers` in turn and records each form it got. */
function fakeGoogle(answers) {
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push({ url: String(url), form: Object.fromEntries(new URLSearchParams(init.body)) });
    const [status, body] = answers.shift();
    return new Response(JSON.stringify(body), { status });
  };
  return { calls, fetchImpl };
}

/** The sealed request and the browser cookie from Planner's consent page. */
async function consentOf(page) {
  const html = await page.text();
  const consent = html.match(/name="consent" value="([^"]+)"/)[1];
  const cookie = page.headers.get('Set-Cookie').match(/^mcp_consent=([^;]+)/)[1];
  return { html, consent, cookie };
}
const allowRequest = (consent, cookie) => new Request(`${ORIGIN}/mcp/authorize`, {
  method: 'POST',
  body: new URLSearchParams({ consent }).toString(),
  headers: { 'Content-Type': 'application/x-www-form-urlencoded', ...(cookie ? { Cookie: `mcp_consent=${cookie}` } : {}) },
});

async function register(redirectUris = [CLAUDE]) {
  const response = await handleRequest(postJson('/mcp/register', { redirect_uris: redirectUris, client_name: 'Claude', token_endpoint_auth_method: 'none' }), env);
  return { response, body: await response.json() };
}

/** Registers, authorizes and comes back from Google: the code Claude gets. */
async function signIn({ redirect = CLAUDE, google = [[200, { access_token: 'g-access', refresh_token: 'g-refresh', expires_in: 3599, id_token: idToken({ sub: '1234', email: 'a@b.c' }) }]] } = {}) {
  const { body: client } = await register([CLAUDE, 'http://localhost/callback']);
  const challenge = await challengeFor(VERIFIER);
  const params = new URLSearchParams({ response_type: 'code', client_id: client.client_id, redirect_uri: redirect, code_challenge: challenge, code_challenge_method: 'S256', state: 'claude-state' });
  const page = await handleRequest(get(`/mcp/authorize?${params}`), env);
  assert.equal(page.status, 200);
  const { consent, cookie } = await consentOf(page);
  const toGoogle = await handleRequest(allowRequest(consent, cookie), env);
  assert.equal(toGoogle.status, 303);
  const googleUrl = new URL(toGoogle.headers.get('Location'));
  const bound = toGoogle.headers.get('Set-Cookie').match(/mcp_google=([^;]+)/)[1];
  const fake = fakeGoogle(google);
  const back = await handleRequest(get(`/auth/google/callback?code=google-code&state=${encodeURIComponent(googleUrl.searchParams.get('state'))}`, { Cookie: `mcp_google=${bound}` }), env, fake.fetchImpl);
  return { client, googleUrl, back, fake, bound };
}

test('the discovery documents point Claude at this server', async () => {
  const resource = await (await handleRequest(get('/.well-known/oauth-protected-resource'), env)).json();
  assert.deepEqual(resource.authorization_servers, [ORIGIN]);
  assert.equal(resource.resource, `${ORIGIN}/mcp`);
  const withPath = await handleRequest(get('/.well-known/oauth-protected-resource/mcp'), env);
  assert.equal(withPath.status, 200);
  const server = await (await handleRequest(get('/.well-known/oauth-authorization-server'), env)).json();
  assert.equal(server.issuer, ORIGIN);
  assert.equal(server.registration_endpoint, `${ORIGIN}/mcp/register`);
  assert.deepEqual(server.code_challenge_methods_supported, ['S256']);
  assert.deepEqual(server.token_endpoint_auth_methods_supported, ['none']);
});

test('/mcp without a sign-in answers 401 with where to sign in', async () => {
  const response = await handleRequest(postJson('/mcp', { jsonrpc: '2.0', id: 1, method: 'tools/list' }), env);
  assert.equal(response.status, 401);
  assert.match(response.headers.get('WWW-Authenticate'), /^Bearer resource_metadata="https:\/\/planner\.example\.dev\/\.well-known\/oauth-protected-resource"/);
  const forged = await handleRequest(new Request(`${ORIGIN}/mcp`, { method: 'POST', body: '{}', headers: { Authorization: 'Bearer nope' } }), env);
  assert.equal(forged.status, 401);
  assert.match(forged.headers.get('WWW-Authenticate'), /error="invalid_token"/);
});

test('any https or loopback address can register; plain http, https localhost and none cannot', async () => {
  const ok = await register([CLAUDE, 'http://127.0.0.1/callback', 'http://localhost:3118/callback', 'https://agent.meta.ai/api/hatch/oauth/callback', 'https://chatgpt.com/connector_platform_oauth_redirect']);
  assert.equal(ok.response.status, 201);
  assert.equal(ok.body.token_endpoint_auth_method, 'none');
  for (const bad of [['http://claude.ai/api/mcp/auth_callback'], ['https://localhost/callback'], ['https://a.example/cb#frag'], ['https://user:pw@a.example/cb'], ['ftp://a.example/cb'], []]) {
    const { response } = await register(bad);
    assert.equal(response.status, 400, JSON.stringify(bad));
  }
  const confidential = await handleRequest(postJson('/mcp/register', { redirect_uris: [CLAUDE], token_endpoint_auth_method: 'client_secret_basic' }), env);
  assert.equal(confidential.status, 400);
});

test('a loopback address matches on any port; others match exactly', () => {
  assert.ok(redirectMatches('http://localhost:51234/callback', ['http://localhost/callback']));
  assert.ok(redirectMatches('http://127.0.0.1:9/callback', ['http://127.0.0.1/callback']));
  assert.ok(!redirectMatches('http://localhost:51234/other', ['http://localhost/callback']));
  assert.ok(!redirectMatches('http://127.0.0.1:9/callback', ['http://localhost/callback']));
  assert.ok(redirectMatches(CLAUDE, [CLAUDE]));
  assert.ok(!redirectMatches(CLAUDE, ['http://localhost/callback']));
  assert.ok(!allowedRedirect('https://localhost/callback'));
  assert.ok(!allowedRedirect('http://user:pw@localhost/callback'));
});

test('authorize first shows Planner\'s consent page with the app and where it returns', async () => {
  const muse = 'https://agent.meta.ai/api/hatch/oauth/callback';
  const { body: client } = await register([muse]);
  const challenge = await challengeFor(VERIFIER);
  const params = new URLSearchParams({ response_type: 'code', client_id: client.client_id, redirect_uri: muse, code_challenge: challenge, code_challenge_method: 'S256', state: 'muse-state' });
  const page = await handleRequest(get(`/mcp/authorize?${params}`, { 'Accept-Language': 'nl-BE' }), env);
  assert.equal(page.status, 200);
  assert.match(page.headers.get('Content-Security-Policy'), /frame-ancestors 'none'/);
  assert.match(page.headers.get('Set-Cookie'), /HttpOnly; Secure; SameSite=Strict/);
  const { html, consent, cookie } = await consentOf(page);
  assert.match(html, /agent\.meta\.ai/);
  assert.match(html, /Toestaan/);
  assert.match(html, /error=access_denied&amp;state=muse-state/);
  // Allowing needs the same browser: no cookie, another cookie or a changed form is refused.
  assert.equal((await handleRequest(allowRequest(consent, null), env)).status, 400);
  assert.equal((await handleRequest(allowRequest(consent, 'other'), env)).status, 400);
  assert.equal((await handleRequest(allowRequest(`${consent}x`, cookie), env)).status, 400);
  const toGoogle = await handleRequest(allowRequest(consent, cookie), env);
  assert.equal(toGoogle.status, 303);
  assert.match(toGoogle.headers.get('Set-Cookie'), /^mcp_consent=; .*Max-Age=0/);
  const state = await verifyState(new URL(toGoogle.headers.get('Location')).searchParams.get('state'), SECRET);
  assert.equal(state.r, muse);
  assert.equal(state.cs, 'muse-state');
});

test('authorize opens Google\'s main sign-in with the Claude request in the signed state', async () => {
  const { googleUrl } = await signIn();
  assert.equal(googleUrl.origin + googleUrl.pathname, 'https://accounts.google.com/o/oauth2/v2/auth');
  assert.equal(googleUrl.searchParams.get('redirect_uri'), `${ORIGIN}/auth/google/callback`);
  assert.equal(googleUrl.searchParams.get('scope'), GOOGLE_SCOPES.join(' '));
  assert.equal(googleUrl.searchParams.get('access_type'), 'offline');
  const state = await verifyState(googleUrl.searchParams.get('state'), SECRET);
  assert.equal(state.p, 'mcp');
  assert.equal(state.r, CLAUDE);
  assert.equal(state.cs, 'claude-state');
});

test('authorize refuses an unknown client, a foreign address and a missing PKCE', async () => {
  const { body: client } = await register();
  const challenge = await challengeFor(VERIFIER);
  const base = { response_type: 'code', client_id: client.client_id, redirect_uri: CLAUDE, code_challenge: challenge, code_challenge_method: 'S256' };
  const forged = await handleRequest(get(`/mcp/authorize?${new URLSearchParams({ ...base, client_id: 'x.y' })}`), env);
  assert.equal(forged.status, 400);
  const other = await handleRequest(get(`/mcp/authorize?${new URLSearchParams({ ...base, redirect_uri: 'http://localhost/callback' })}`), env);
  assert.equal(other.status, 400, 'an address the client did not register');
  // A sign-in state is not a client id, even though both are signed with STATE_SECRET.
  const state = await signState({ k: 'mcpc', r: [CLAUDE], exp: NOW + 60000 }, SECRET);
  assert.equal((await handleRequest(get(`/mcp/authorize?${new URLSearchParams({ ...base, client_id: state })}`), env)).status, 400);
  // A bad request shows a page here: nothing goes to a registered address before Allow or Deny (no open redirect).
  const plainPkce = await handleRequest(get(`/mcp/authorize?${new URLSearchParams({ ...base, code_challenge_method: 'plain' })}`), env);
  assert.equal(plainPkce.status, 400);
  assert.equal(plainPkce.headers.get('Location'), null);
  const token = await handleRequest(get(`/mcp/authorize?${new URLSearchParams({ ...base, response_type: 'token' })}`), env);
  assert.equal(token.status, 400);
  assert.equal(token.headers.get('Location'), null);
});

test('Google\'s answer becomes a sealed code for Claude, redeemed once with the PKCE verifier', async () => {
  const { client, back, fake } = await signIn();
  assert.equal(fake.calls[0].form.grant_type, 'authorization_code');
  assert.equal(fake.calls[0].form.redirect_uri, `${ORIGIN}/auth/google/callback`);
  assert.equal(back.status, 302);
  const location = new URL(back.headers.get('Location'));
  assert.equal(location.origin + location.pathname, CLAUDE);
  assert.equal(location.searchParams.get('state'), 'claude-state');
  const code = location.searchParams.get('code');
  assert.ok(!code.includes('g-refresh'), 'the code is sealed');

  const form = { grant_type: 'authorization_code', code, redirect_uri: CLAUDE, client_id: client.client_id, code_verifier: VERIFIER };
  const wrong = await handleRequest(postForm('/mcp/token', { ...form, code_verifier: 'w'.repeat(64) }), env);
  assert.equal(wrong.status, 400);
  assert.equal((await wrong.json()).error, 'invalid_grant');
  const otherAddress = await handleRequest(postForm('/mcp/token', { ...form, redirect_uri: 'http://localhost/callback' }), env);
  assert.equal(otherAddress.status, 400);

  const response = await handleRequest(postForm('/mcp/token', form), env);
  assert.equal(response.status, 200);
  const tokens = await response.json();
  assert.equal(tokens.token_type, 'Bearer');
  assert.ok(tokens.expires_in > 3000 && tokens.expires_in < 3599);
  const access = await unsealMcp(tokens.access_token, 'access', SECRET);
  assert.deepEqual({ sub: access.sub, g: access.g }, { sub: '1234', g: 'g-access' });
  assert.equal(await unsealMcp(tokens.access_token, 'refresh', SECRET), null, 'an access token is no refresh token');
  assert.equal((await unsealMcp(tokens.refresh_token, 'refresh', SECRET)).gr, 'g-refresh');
});

test('a refused Google sign-in goes back to Claude as access_denied', async () => {
  const { back } = await signIn({ google: [[400, { error: 'invalid_grant' }]] });
  const location = new URL(back.headers.get('Location'));
  assert.equal(location.searchParams.get('error'), 'access_denied');
  assert.equal(location.searchParams.get('code'), null);
});

test('an expired code is refused', async () => {
  const code = await sealMcp({ t: 'code', sub: '1', g: 'a', ge: NOW, gr: 'r', r: CLAUDE, cc: await challengeFor(VERIFIER), ci: 'x', exp: NOW - 1 }, SECRET);
  const response = await handleRequest(postForm('/mcp/token', { grant_type: 'authorization_code', code, redirect_uri: CLAUDE, code_verifier: VERIFIER }), env);
  assert.equal(response.status, 400);
  assert.ok(CODE_TTL_MS <= 5 * 60 * 1000);
});

test('a refresh renews the Google token and hands out a new refresh token', async () => {
  const refresh = await sealMcp({ t: 'refresh', sub: '1234', gr: 'g-refresh', ci: 'c' }, SECRET);
  const ok = fakeGoogle([[200, { access_token: 'g-new', expires_in: 3599 }]]);
  const response = await handleRequest(postForm('/mcp/token', { grant_type: 'refresh_token', refresh_token: refresh }), env, ok.fetchImpl);
  assert.equal(response.status, 200);
  const tokens = await response.json();
  assert.equal(ok.calls[0].form.refresh_token, 'g-refresh');
  assert.equal((await unsealMcp(tokens.access_token, 'access', SECRET)).g, 'g-new');
  assert.notEqual(tokens.refresh_token, refresh);
  assert.equal((await unsealMcp(tokens.refresh_token, 'refresh', SECRET)).gr, 'g-refresh');

  const refused = fakeGoogle([[400, { error: 'invalid_grant' }]]);
  const gone = await handleRequest(postForm('/mcp/token', { grant_type: 'refresh_token', refresh_token: refresh }), env, refused.fetchImpl);
  assert.equal(gone.status, 400);
  assert.equal((await gone.json()).error, 'invalid_grant');

  const down = fakeGoogle([[500, {}]]);
  assert.equal((await handleRequest(postForm('/mcp/token', { grant_type: 'refresh_token', refresh_token: refresh }), env, down.fetchImpl)).status, 503);
  assert.equal((await handleRequest(postForm('/mcp/token', { grant_type: 'refresh_token', refresh_token: 'forged' }), env)).status, 400);
});

test('the apps\' token endpoint never redeems a Claude sign-in', async () => {
  const state = await signState({ s: 'google', p: 'mcp', r: CLAUDE, cc: await challengeFor(VERIFIER), exp: NOW + 60000 }, SECRET);
  const response = await handleRequest(postJson('/auth/google/token', { code: 'c', state, verifier: VERIFIER }), env);
  assert.equal(response.status, 400);
});

test('the Google account id comes from the ID token', () => {
  assert.equal(subFromIdToken(idToken({ sub: '1234' })), '1234');
  assert.equal(subFromIdToken(idToken({ sub: 'x:y' })), null);
  assert.equal(subFromIdToken('nonsense'), null);
});

test('Google\'s sign-in link after Allow only works in the browser that pressed Allow', async () => {
  const evil = 'https://evil.example/cb';
  const { body: client } = await register([evil]);
  const params = new URLSearchParams({ response_type: 'code', client_id: client.client_id, redirect_uri: evil, code_challenge: await challengeFor(VERIFIER), code_challenge_method: 'S256' });
  const { consent, cookie } = await consentOf(await handleRequest(get(`/mcp/authorize?${params}`), env));
  const toGoogle = await handleRequest(allowRequest(consent, cookie), env);
  assert.match(toGoogle.headers.get('Set-Cookie'), /mcp_google=[^;]+; Path=\/auth\/google\/callback; .*HttpOnly; Secure; SameSite=Lax/);
  const state = new URL(toGoogle.headers.get('Location')).searchParams.get('state');
  const google = () => fakeGoogle([[200, { access_token: 'g', refresh_token: 'r', expires_in: 3599, id_token: idToken({ sub: '99' }) }]]);
  // Someone else's browser (the link passed on): no code goes to the app, and Google isn't asked.
  for (const headers of [{}, { Cookie: 'mcp_google=other' }]) {
    const fake = google();
    const res = await handleRequest(get(`/auth/google/callback?code=x&state=${encodeURIComponent(state)}`, headers), env, fake.fetchImpl);
    assert.equal(res.status, 400);
    assert.equal(res.headers.get('Location'), null);
    assert.equal(fake.calls.length, 0);
  }
  // The same browser: back to the app, and the cookie is cleared.
  const bound = toGoogle.headers.get('Set-Cookie').match(/mcp_google=([^;]+)/)[1];
  const ok = await handleRequest(get(`/auth/google/callback?code=x&state=${encodeURIComponent(state)}`, { Cookie: `mcp_google=${bound}` }), env, google().fetchImpl);
  assert.equal(ok.status, 302);
  assert.ok(new URL(ok.headers.get('Location')).searchParams.get('code'));
  assert.match(ok.headers.get('Set-Cookie'), /^mcp_google=; .*Max-Age=0/);
});
