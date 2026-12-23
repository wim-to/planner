import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { pickedIds } from './drive.js';
import { challengeFor, DRIVE_SCOPE } from './oauth.js';

const env = { GOOGLE_CLIENT_ID: 'google-id', GOOGLE_CLIENT_SECRET: 'google-secret', NOTION_CLIENT_ID: 'n', STATE_SECRET: 'state-secret' };
const ORIGIN = 'https://planner.example.dev';
const VERIFIER = 'a'.repeat(64);
const DOC = 'doc1234567890';
const PDF = 'pdf1234567890';

const get = (path) => handleRequest(new Request(`${ORIGIN}${path}`), env);
const post = (path, body, fetchImpl) => handleRequest(new Request(`${ORIGIN}${path}`, { method: 'POST', body: JSON.stringify(body) }), env, fetchImpl);
const start = async (extra) => {
  const response = await get(`/auth/google/start?challenge=${await challengeFor(VERIFIER)}&${extra}`);
  const location = response.headers.get('Location') && new URL(response.headers.get('Location'));
  return { status: response.status, location, state: location?.searchParams.get('state') };
};

/** The code as the app gets it for `state`: sealed by /callback. */
async function handed(state) {
  const html = await (await get(`/auth/google/callback?code=C&state=${encodeURIComponent(state)}`)).text();
  return JSON.parse(/postMessage\((.*?)\);setTimeout/.exec(html)[1]).code;
}

/** Google: the token, one readable file and one it refuses. */
function google() {
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push({ url: String(url), init });
    if (String(url).includes('/token')) return Response.json({ access_token: 'drive-token', scope: DRIVE_SCOPE });
    if (String(url).includes(DOC)) return Response.json({ name: 'Plan', mimeType: 'application/vnd.google-apps.document', webViewLink: `https://docs.google.com/document/d/${DOC}/edit` });
    return new Response('{}', { status: 403 });
  };
  return { calls, fetchImpl };
}

test('the picker asks Google for the chosen files only, without lasting access', async () => {
  const { location } = await start('platform=windows&port=50123&pick=1');
  const q = location.searchParams;
  assert.equal(location.origin + location.pathname, 'https://accounts.google.com/o/oauth2/v2/auth');
  assert.deepEqual([q.get('scope'), q.get('prompt'), q.get('trigger_onepick'), q.get('allow_multiple')], [DRIVE_SCOPE, 'consent', 'true', 'true']);
  assert.equal(q.get('access_type'), null);
  assert.equal(q.get('include_granted_scopes'), null);
  assert.equal(q.get('redirect_uri'), `${ORIGIN}/auth/google/callback`);
  for (const bad of ['platform=web&pick=2', 'platform=web&pick=1&extra=1']) assert.equal((await start(bad)).status, 400, bad);
  assert.equal((await get(`/auth/notion/start?platform=web&pick=1&challenge=${await challengeFor(VERIFIER)}`)).status, 400);
});

test('the answer goes back to the app as "drive", never as a sign-in', async () => {
  const win = await start('platform=windows&port=50123&pick=1');
  const back = new URL((await get(`/auth/google/callback?code=C&picked_file_ids=${DOC},${PDF}&state=${win.state}`)).headers.get('Location'));
  assert.equal(back.origin, 'http://127.0.0.1:50123');
  assert.deepEqual([back.searchParams.get('service'), back.searchParams.get('picked_file_ids')], ['drive', `${DOC},${PDF}`]);
  const phone = await start('platform=android&pick=1');
  const html = await (await get(`/auth/google/callback?code=C&picked_file_ids=${DOC}&state=${phone.state}`)).text();
  assert.match(html, /planner:\/\/auth\?service=drive&amp;code=[\w.-]{40}/);
});

test('the website gets the answer from the small window, and no value can break out of its script', async () => {
  const web = await start('platform=web&pick=1');
  const response = await get(`/auth/google/callback?code=${encodeURIComponent('</script><b>')}&picked_file_ids=${DOC}&state=${web.state}`);
  const html = await response.text();
  const nonce = /<script nonce="([^"]+)">/.exec(html)[1];
  assert.match(response.headers.get('Content-Security-Policy'), new RegExp(`script-src 'nonce-${nonce}'`));
  assert.equal(html.split('</script>').length, 2);
  const sent = JSON.parse(/postMessage\((.*?)\);setTimeout/.exec(html)[1]);
  const { code, ...rest } = sent;
  assert.match(code, /^[\w.-]+$/);
  assert.deepEqual(rest, { challenge: await challengeFor(VERIFIER), state: web.state, error: null, picked_file_ids: DOC });
});

test('the chosen files come back with their name; one Google does not show keeps its link', async () => {
  const { state } = await start('platform=web&pick=1');
  const { calls, fetchImpl } = google();
  const response = await post('/auth/google/files', { code: await handed(state), state, verifier: VERIFIER, picked: `${DOC},${PDF},../x` }, fetchImpl);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), {
    files: [
      { fileUrl: `https://docs.google.com/document/d/${DOC}/edit`, title: 'Plan', mimeType: 'application/vnd.google-apps.document' },
      { fileUrl: `https://drive.google.com/open?id=${PDF}`, title: '', mimeType: null },
    ],
  });
  assert.equal(calls.length, 3);
  assert.equal(calls[1].init.headers.Authorization, 'Bearer drive-token');
});

test('a picker answer is no sign-in and a sign-in is no picker answer', async () => {
  const pick = await start('platform=web&pick=1');
  const signIn = await start('platform=web');
  const { calls, fetchImpl } = google();
  assert.equal((await post('/auth/google/token', { code: 'C', state: pick.state, verifier: VERIFIER }, fetchImpl)).status, 400);
  assert.equal((await post('/auth/google/files', { code: 'C', state: signIn.state, verifier: VERIFIER, picked: DOC }, fetchImpl)).status, 400);
  assert.equal((await post('/auth/google/files', { code: 'C', state: pick.state, verifier: 'other', picked: DOC }, fetchImpl)).status, 400);
  assert.equal(calls.length, 0);
});

test('only file ids are read, at most 25', () => {
  assert.deepEqual(pickedIds(` ${DOC},${DOC},short,a/../b1234567890`), [DOC]);
  assert.equal(pickedIds(Array.from({ length: 40 }, (_, i) => `file-number-${i}`).join(',')).length, 25);
  assert.deepEqual(pickedIds(null), []);
});
