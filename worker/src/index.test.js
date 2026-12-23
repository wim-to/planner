import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { handleRequest } from './index.js';
import { challengeFor, signState, verifyState, parseStart, STATE_TTL_MS, GOOGLE_SCOPES, GOOGLE_EXTRA_SCOPES } from './oauth.js';
import { pickLanguage } from './page.js';

const env = {
  GOOGLE_CLIENT_ID: 'google-id',
  GOOGLE_CLIENT_SECRET: 'google-secret',
  NOTION_CLIENT_ID: 'notion-id',
  NOTION_CLIENT_SECRET: 'notion-secret',
  CLICKUP_CLIENT_ID: 'clickup-id',
  CLICKUP_CLIENT_SECRET: 'clickup-secret',
  STATE_SECRET: 'state-secret',
};
const ORIGIN = 'https://planner.example.dev';
const VERIFIER = 'a'.repeat(64);

const get = (path, headers = {}) => new Request(`${ORIGIN}${path}`, { headers });
const post = (path, body) =>
  new Request(`${ORIGIN}${path}`, { method: 'POST', body: JSON.stringify(body), headers: { 'Content-Type': 'application/json' } });

/** A fake token endpoint that records what it was asked. */
function fakeService(status, body) {
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push({ url: String(url), init });
    return new Response(JSON.stringify(body), { status });
  };
  return { calls, fetchImpl };
}

async function startState(service, params) {
  const response = await handleRequest(get(`/auth/${service}/start?${params}`), env);
  assert.equal(response.status, 302);
  const location = new URL(response.headers.get('Location'));
  return { location, state: location.searchParams.get('state') };
}

/** The code as the app gets it for `state`: sealed by /callback. */
async function handed(service, state, code = 'c') {
  const response = await handleRequest(get(`/auth/${service}/callback?code=${code}&state=${encodeURIComponent(state)}`), env);
  const location = response.headers.get('Location');
  if (location) return new URL(location).searchParams.get('code');
  return new URL(/planner:\/\/auth[^"'<\s]+/.exec(await response.text())[0].replace(/&amp;/g, '&')).searchParams.get('code');
}

test('a caught code can only be redeemed by the app that began the sign-in', async () => {
  const mine = await startState('google', `platform=android&challenge=${await challengeFor(VERIFIER)}`);
  const evil = 'e'.repeat(64);
  const theirs = await startState('google', `platform=android&challenge=${await challengeFor(evil)}`);
  const google = fakeService(200, { access_token: 'x' });
  const caught = await handed('google', mine.state);
  const redeem = (body, service = 'google') => handleRequest(post(`/auth/${service}/token`, body), env, google.fetchImpl);
  assert.equal((await redeem({ code: caught, state: theirs.state, verifier: evil })).status, 400);
  // Passing it through the callback again doesn't bind it to the other sign-in.
  const again = await handed('google', theirs.state, caught);
  assert.equal((await redeem({ code: again, state: theirs.state, verifier: evil })).status, 200);
  assert.equal(new URLSearchParams(google.calls[0].init.body).get('code'), caught, 'Google gets the sealed text, which is no code of its own');
  assert.equal((await redeem({ code: 'c', state: mine.state, verifier: VERIFIER })).status, 400, 'a code that did not come through the callback');
  assert.equal(google.calls.length, 1);
  assert.ok(!caught.includes('.c.') && !atob(caught.split('.').pop().replace(/-/g, '+').replace(/_/g, '/')).includes('"code"'), 'the code itself is not readable');
  assert.equal((await redeem({ code: caught, state: mine.state, verifier: VERIFIER })).status, 200);
});

test('start sends the browser to Google with the calendar scopes, offline access and a signed state', async () => {
  const challenge = await challengeFor(VERIFIER);
  const { location, state } = await startState('google', `platform=web&challenge=${challenge}`);
  assert.equal(location.origin + location.pathname, 'https://accounts.google.com/o/oauth2/v2/auth');
  assert.equal(location.searchParams.get('client_id'), 'google-id');
  assert.equal(location.searchParams.get('redirect_uri'), `${ORIGIN}/auth/google/callback`);
  assert.equal(location.searchParams.get('response_type'), 'code');
  assert.equal(location.searchParams.get('scope'), GOOGLE_SCOPES.join(' '));
  assert.ok(GOOGLE_SCOPES.includes('https://www.googleapis.com/auth/tasks'), 'Google Tasks');
  assert.ok(GOOGLE_SCOPES.includes('https://www.googleapis.com/auth/calendar.calendarlist'), 'add shared calendars');
  for (const s of ['contacts.readonly', 'contacts.other.readonly', 'directory.readonly']) assert.ok(GOOGLE_SCOPES.includes(`https://www.googleapis.com/auth/${s}`), `guest suggestions: ${s}`);
  assert.equal(location.searchParams.get('access_type'), 'offline');
  assert.equal(location.searchParams.get('prompt'), 'select_account consent');
  const data = await verifyState(state, env.STATE_SECRET);
  assert.deepEqual({ s: data.s, p: data.p, c: data.c }, { s: 'google', p: 'web', c: challenge });
});

test('start sends the browser to Notion and ClickUp with their own callback', async () => {
  const challenge = await challengeFor(VERIFIER);
  const notion = await startState('notion', `platform=windows&port=49152&challenge=${challenge}`);
  assert.equal(notion.location.origin + notion.location.pathname, 'https://api.notion.com/v1/oauth/authorize');
  assert.equal(notion.location.searchParams.get('owner'), 'user');
  assert.equal(notion.location.searchParams.get('redirect_uri'), `${ORIGIN}/auth/notion/callback`);
  assert.equal((await verifyState(notion.state, env.STATE_SECRET)).port, 49152);

  const clickup = await startState('clickup', `platform=android&challenge=${challenge}`);
  assert.equal(clickup.location.origin + clickup.location.pathname, 'https://app.clickup.com/api');
  assert.equal(clickup.location.searchParams.get('client_id'), 'clickup-id');
  assert.equal(clickup.location.searchParams.get('redirect_uri'), `${ORIGIN}/auth/clickup/callback`);
});

test('start refuses unknown services and platforms, bad challenges and misplaced ports', async () => {
  const challenge = await challengeFor(VERIFIER);
  for (const path of [
    `/auth/google/start?platform=ios&challenge=${challenge}`,
    '/auth/google/start?platform=android&challenge=short',
    `/auth/notion/start?platform=windows&challenge=${challenge}`,
    `/auth/notion/start?platform=windows&port=80&challenge=${challenge}`,
    `/auth/clickup/start?platform=web&port=50000&challenge=${challenge}`,
  ]) {
    const response = await handleRequest(get(path), env);
    assert.equal(response.status, 400, path);
  }
  const unknown = await handleRequest(get(`/auth/github/start?platform=web&challenge=${challenge}`), env);
  assert.equal(unknown.status, 404);
  const proto = await handleRequest(get(`/auth/constructor/start?platform=web&challenge=${challenge}`), env);
  assert.equal(proto.status, 404);
});

test('start refuses while the worker is not configured yet', async () => {
  const challenge = await challengeFor(VERIFIER);
  const response = await handleRequest(get(`/auth/google/start?platform=web&challenge=${challenge}`), { STATE_SECRET: 's' });
  assert.equal(response.status, 400);
  assert.equal(response.headers.get('Location'), null);
});

test('callback hands the code back to the web page on the same address', async () => {
  const { state } = await startState('google', `platform=web&challenge=${await challengeFor(VERIFIER)}`);
  const response = await handleRequest(get(`/auth/google/callback?code=the-code&state=${encodeURIComponent(state)}`), env);
  assert.equal(response.status, 302);
  const target = new URL(response.headers.get('Location'));
  assert.equal(target.origin + target.pathname, `${ORIGIN}/`);
  assert.equal(target.searchParams.get('service'), 'google');
  assert.ok(target.searchParams.get('code'));
  assert.notEqual(target.searchParams.get('code'), 'the-code');
  assert.equal(target.searchParams.get('state'), state);
});

test('callback hands the code to the local Windows address', async () => {
  const { state } = await startState('notion', `platform=windows&port=50123&challenge=${await challengeFor(VERIFIER)}`);
  const response = await handleRequest(get(`/auth/notion/callback?code=c&state=${encodeURIComponent(state)}`), env);
  assert.equal(response.status, 302);
  const target = new URL(response.headers.get('Location'));
  assert.equal(target.origin, 'http://127.0.0.1:50123');
  assert.equal(target.pathname, '/callback');
  assert.equal(target.searchParams.get('service'), 'notion');
});

test('callback shows Android a page that opens the matching app (release or Dev build)', async () => {
  for (const [platform, scheme] of [['android', 'planner:'], ['android-debug', 'planner-debug:']]) {
    const { state } = await startState('clickup', `platform=${platform}&challenge=${await challengeFor(VERIFIER)}`);
    const response = await handleRequest(
      get(`/auth/clickup/callback?error=access_denied&state=${encodeURIComponent(state)}`, { 'Accept-Language': 'nl-BE,nl;q=0.9' }),
      env,
    );
    assert.equal(response.status, 200);
    const html = await response.text();
    assert.match(html, new RegExp(`href="${scheme}//auth\\?service=clickup&amp;state=[^"]*&amp;error=access_denied"`));
    assert.match(html, /Planner openen/);
  }
});

test('callback with a forged, expired or other-service state goes nowhere', async () => {
  const forged = await signState({ s: 'google', p: 'web', c: 'x', exp: Date.now() + 1000 }, 'other-secret');
  const expired = await signState({ s: 'google', p: 'web', c: 'x', exp: Date.now() - 1 }, env.STATE_SECRET);
  const otherService = await signState({ s: 'notion', p: 'web', c: 'x', exp: Date.now() + 1000 }, env.STATE_SECRET);
  for (const state of [forged, expired, otherService, 'garbage']) {
    const response = await handleRequest(get(`/auth/google/callback?code=c&state=${encodeURIComponent(state)}`), env);
    assert.equal(response.status, 400);
    assert.equal(response.headers.get('Location'), null);
  }
});

test('Google token swap sends a form with the client secret and returns the tokens', async () => {
  const { state } = await startState('google', `platform=web&challenge=${await challengeFor(VERIFIER)}`);
  const google = fakeService(200, {
    access_token: 'ya29.access',
    refresh_token: '1//refresh',
    expires_in: 3599,
    scope: GOOGLE_SCOPES.join(' '),
    id_token: 'not-passed-on',
  });
  const response = await handleRequest(post('/auth/google/token', { code: await handed('google', state), state, verifier: VERIFIER }), env, google.fetchImpl);
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.access_token, 'ya29.access');
  assert.equal(body.refresh_token, '1//refresh');
  assert.equal(body.expires_in, 3599);
  assert.equal(body.id_token, undefined);
  assert.equal(google.calls[0].url, 'https://oauth2.googleapis.com/token');
  const form = new URLSearchParams(google.calls[0].init.body);
  assert.equal(form.get('client_secret'), 'google-secret');
  assert.equal(form.get('code'), 'c');
  assert.equal(form.get('redirect_uri'), `${ORIGIN}/auth/google/callback`);
  assert.equal(form.get('grant_type'), 'authorization_code');
});

test('Notion token swap uses basic auth and keeps the workspace name', async () => {
  const { state } = await startState('notion', `platform=android&challenge=${await challengeFor(VERIFIER)}`);
  const notion = fakeService(200, { access_token: 'ntn', refresh_token: 'nrt', workspace_id: 'w', workspace_name: 'Werk', owner: {} });
  const response = await handleRequest(post('/auth/notion/token', { code: await handed('notion', state), state, verifier: VERIFIER }), env, notion.fetchImpl);
  const body = await response.json();
  assert.equal(body.workspace_name, 'Werk');
  assert.equal(body.owner, undefined);
  assert.equal(notion.calls[0].init.headers.Authorization, `Basic ${btoa('notion-id:notion-secret')}`);
  assert.equal(JSON.parse(notion.calls[0].init.body).redirect_uri, `${ORIGIN}/auth/notion/callback`);
});

test('ClickUp token swap sends the secret as query parameters', async () => {
  const { state } = await startState('clickup', `platform=web&challenge=${await challengeFor(VERIFIER)}`);
  const clickup = fakeService(200, { access_token: 'cu-token' });
  const response = await handleRequest(post('/auth/clickup/token', { code: await handed('clickup', state), state, verifier: VERIFIER }), env, clickup.fetchImpl);
  assert.equal((await response.json()).access_token, 'cu-token');
  const url = new URL(clickup.calls[0].url);
  assert.equal(url.origin + url.pathname, 'https://api.clickup.com/api/v2/oauth/token');
  assert.equal(url.searchParams.get('client_secret'), 'clickup-secret');
  assert.equal(url.searchParams.get('code'), 'c');
});

test('token refuses a wrong verifier or a state for another service without calling the service', async () => {
  const { state } = await startState('google', `platform=web&challenge=${await challengeFor(VERIFIER)}`);
  const google = fakeService(200, { access_token: 'x' });
  const wrong = await handleRequest(post('/auth/google/token', { code: 'c', state, verifier: 'b'.repeat(64) }), env, google.fetchImpl);
  assert.equal(wrong.status, 400);
  assert.equal((await wrong.json()).error, 'invalid_grant');
  const other = await handleRequest(post('/auth/notion/token', { code: await handed('google', state), state, verifier: VERIFIER }), env, google.fetchImpl);
  assert.equal(other.status, 400);
  assert.equal(google.calls.length, 0);
});

test('token passes on a used code as invalid_grant and service trouble as 502', async () => {
  const { state } = await startState('google', `platform=web&challenge=${await challengeFor(VERIFIER)}`);
  const used = await handleRequest(
    post('/auth/google/token', { code: await handed('google', state), state, verifier: VERIFIER }),
    env,
    fakeService(400, { error: 'invalid_grant' }).fetchImpl,
  );
  assert.equal(used.status, 400);
  assert.equal((await used.json()).error, 'invalid_grant');
  const down = await handleRequest(post('/auth/google/token', { code: await handed('google', state), state, verifier: VERIFIER }), env, fakeService(503, {}).fetchImpl);
  assert.equal(down.status, 502);
});

test('refresh renews Google and Notion tokens; ClickUp has no refresh', async () => {
  const google = fakeService(200, { access_token: 'new', expires_in: 3599 });
  const response = await handleRequest(post('/auth/google/refresh', { refresh_token: '1//r' }), env, google.fetchImpl);
  assert.equal(response.status, 200);
  assert.equal((await response.json()).access_token, 'new');
  const form = new URLSearchParams(google.calls[0].init.body);
  assert.equal(form.get('grant_type'), 'refresh_token');
  assert.equal(form.get('refresh_token'), '1//r');

  const missing = await handleRequest(post('/auth/notion/refresh', {}), env);
  assert.equal(missing.status, 400);
  const clickup = await handleRequest(post('/auth/clickup/refresh', { refresh_token: 'x' }), env);
  assert.equal(clickup.status, 404);
});

test('a token swap answers not_configured while a secret is missing', async () => {
  const response = await handleRequest(post('/auth/clickup/refresh', { refresh_token: 'x' }), { ...env, CLICKUP_CLIENT_SECRET: '' });
  assert.equal(response.status, 404);
  const google = await handleRequest(post('/auth/google/refresh', { refresh_token: 'x' }), { ...env, GOOGLE_CLIENT_SECRET: '' });
  assert.equal(google.status, 503);
});

test('an extra Google account signs in without profile, so its token is no Planner account', async () => {
  const challenge = await challengeFor(VERIFIER);
  const { location, state } = await startState('google', `platform=web&challenge=${challenge}&extra=1`);
  assert.equal(location.searchParams.get('scope'), GOOGLE_EXTRA_SCOPES.join(' '));
  assert.ok(!GOOGLE_EXTRA_SCOPES.includes('profile'));
  assert.deepEqual(GOOGLE_SCOPES.filter((s) => !GOOGLE_EXTRA_SCOPES.includes(s)), ['profile']);
  // Not the scopes this account was given before as a main account.
  assert.equal(location.searchParams.get('include_granted_scopes'), null);
  assert.equal((await verifyState(state, env.STATE_SECRET)).x, 1);
  // Only Google has extra accounts, and only extra=1 is known.
  assert.equal(parseStart('notion', new URLSearchParams(`platform=web&challenge=${challenge}&extra=1`)), null);
  assert.equal(parseStart('google', new URLSearchParams(`platform=web&challenge=${challenge}&extra=yes`)), null);
  assert.equal(parseStart('google', new URLSearchParams(`platform=web&challenge=${challenge}`)).x, undefined);
});

test('a state expires after the sign-in window', async () => {
  const data = parseStart('google', new URLSearchParams(`platform=web&challenge=${await challengeFor(VERIFIER)}`), 1000);
  const state = await signState(data, env.STATE_SECRET);
  assert.ok(await verifyState(state, env.STATE_SECRET, 1000 + STATE_TTL_MS - 1));
  assert.equal(await verifyState(state, env.STATE_SECRET, 1000 + STATE_TTL_MS + 1), null);
});

test('other addresses are served from the web files', async () => {
  const assets = { fetch: async (request) => new Response(`asset ${new URL(request.url).pathname}`) };
  const response = await handleRequest(get('/privacy'), { ...env, ASSETS: assets });
  assert.equal(await response.text(), 'asset /privacy');
  const none = await handleRequest(get('/privacy'), env);
  assert.equal(none.status, 404);
});

test('sign-in pages pick Dutch or English from the browser', () => {
  assert.equal(pickLanguage('nl-BE,nl;q=0.9,en;q=0.8'), 'nl');
  assert.equal(pickLanguage('fr-BE'), 'en');
  assert.equal(pickLanguage(null), 'en');
});

const idToken = (payload) => `h.${Buffer.from(JSON.stringify(payload)).toString('base64url')}.sig`;

test('Google token answers carry the account e-mail from the ID token, never the ID token itself', async () => {
  const { state } = await startState('google', `platform=web&challenge=${await challengeFor(VERIFIER)}`);
  const google = fakeService(200, { access_token: 'ya29', refresh_token: '1//r', expires_in: 3599, id_token: idToken({ sub: '42', email: 'zoë@example.com' }) });
  const swapped = await (await handleRequest(post('/auth/google/token', { code: await handed('google', state), state, verifier: VERIFIER }), env, google.fetchImpl)).json();
  assert.equal(swapped.email, 'zoë@example.com');
  assert.equal(swapped.id_token, undefined);
  const renewed = await (await handleRequest(post('/auth/google/refresh', { refresh_token: '1//r' }), env, google.fetchImpl)).json();
  assert.equal(renewed.email, 'zoë@example.com');

  for (const broken of [undefined, 'not-a-token', idToken({ sub: '42' }), idToken({ email: 7 }), 'a.%%%.c']) {
    const answer = await (await handleRequest(post('/auth/google/refresh', { refresh_token: '1//r' }), env, fakeService(200, { access_token: 'x', id_token: broken }).fetchImpl)).json();
    assert.equal(answer.email, null);
  }
  const notion = await (await handleRequest(post('/auth/notion/refresh', { refresh_token: 'r' }), env, fakeService(200, { access_token: 'n', id_token: idToken({ email: 'a@b.c' }) }).fetchImpl)).json();
  assert.equal('email' in notion, false);
});

test('only a real refusal is a 400: rate limits are 429 and every other failure is 502', async () => {
  const refresh = async (service, status, body) => {
    const response = await handleRequest(post(`/auth/${service}/refresh`, { refresh_token: 'r' }), env, fakeService(status, body).fetchImpl);
    return [response.status, (await response.json()).error];
  };
  assert.deepEqual(await refresh('google', 400, { error: 'invalid_grant' }), [400, 'invalid_grant']);
  assert.deepEqual(await refresh('notion', 400, { error: 'invalid_grant' }), [400, 'invalid_grant']);
  assert.deepEqual(await refresh('notion', 401, { error: 'invalid_grant' }), [400, 'invalid_grant']);
  assert.deepEqual(await refresh('google', 429, { error: 'rate_limit_exceeded' }), [429, 'rate_limited']);
  assert.deepEqual(await refresh('notion', 429, {}), [429, 'rate_limited']);
  assert.deepEqual(await refresh('google', 401, { error: 'invalid_client' }), [502, 'service_error']);
  assert.deepEqual(await refresh('google', 403, { error: 'access_denied' }), [502, 'service_error']);
  assert.deepEqual(await refresh('google', 400, { error: 'invalid_request' }), [502, 'service_error']);
  assert.deepEqual(await refresh('notion', 400, { object: 'error', code: 'validation_error' }), [502, 'service_error']);
  assert.deepEqual(await refresh('google', 200, { token_type: 'Bearer' }), [502, 'service_error']);
  assert.deepEqual(await refresh('google', 500, {}), [502, 'service_error']);

  const { state } = await startState('clickup', `platform=web&challenge=${await challengeFor(VERIFIER)}`);
  const swap = async (status, body) => {
    const response = await handleRequest(post('/auth/clickup/token', { code: await handed('clickup', state), state, verifier: VERIFIER }), env, fakeService(status, body).fetchImpl);
    return [response.status, (await response.json()).error];
  };
  assert.deepEqual(await swap(400, { err: 'Code already used', ECODE: 'OAUTH_014' }), [400, 'invalid_grant']);
  assert.deepEqual(await swap(401, { err: 'Oauth app not authorized', ECODE: 'OAUTH_023' }), [502, 'service_error']);
  assert.deepEqual(await swap(429, { err: 'Rate limit reached' }), [429, 'rate_limited']);
});

test('the server\'s own pages and the website may not be shown inside another site', async () => {
  const response = await handleRequest(get('/auth/google/start?platform=nope'), env);
  assert.equal(response.status, 400);
  assert.equal(response.headers.get('X-Frame-Options'), 'DENY');
  assert.match(response.headers.get('Content-Security-Policy'), /frame-ancestors 'none'/);
  // The website's files are served by Cloudflare itself, with the headers of web/public/_headers.
  const headers = await readFile(new URL('../../web/public/_headers', import.meta.url), 'utf8');
  assert.match(headers, /^\/\*\n {2}X-Frame-Options: DENY\n {2}Content-Security-Policy: frame-ancestors 'none'\n/m);
});

test('Android one-tap: the app gets the web client id and scopes, and the code is swapped with an empty redirect', async () => {
  const info = await handleRequest(get('/auth/google/native'), env);
  assert.equal(info.status, 200);
  assert.deepEqual(await info.json(), { client_id: 'google-id', scopes: GOOGLE_SCOPES });
  const google = fakeService(200, { access_token: 'ya29.native', refresh_token: '1//native', expires_in: 3599, scope: GOOGLE_SCOPES.join(' ') });
  const response = await handleRequest(post('/auth/google/native', { code: '4/abc' }), env, google.fetchImpl);
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.access_token, 'ya29.native');
  assert.equal(body.refresh_token, '1//native');
  const form = new URLSearchParams(google.calls[0].init.body);
  assert.equal(form.get('code'), '4/abc');
  assert.equal(form.get('redirect_uri'), '');
  assert.equal(form.get('client_secret'), 'google-secret');
  assert.equal(form.get('grant_type'), 'authorization_code');
});

test('Android one-tap refuses a missing code, other services and an unconfigured worker', async () => {
  const google = fakeService(200, {});
  assert.equal((await handleRequest(post('/auth/google/native', {}), env, google.fetchImpl)).status, 400);
  assert.equal((await handleRequest(post('/auth/notion/native', { code: 'x' }), env, google.fetchImpl)).status, 404);
  assert.equal(google.calls.length, 0);
  const bare = { ...env, GOOGLE_CLIENT_SECRET: '' };
  assert.equal((await handleRequest(get('/auth/google/native'), bare)).status, 503);
  const used = await handleRequest(post('/auth/google/native', { code: 'used' }), env, fakeService(400, { error: 'invalid_grant' }).fetchImpl);
  assert.equal(used.status, 400);
  assert.deepEqual(await used.json(), { error: 'invalid_grant' });
});
