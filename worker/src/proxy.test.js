import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { NOTION_VERSION, upstreamUrl } from './proxy.js';

const ORIGIN = 'https://planner.example.dev';

function recorder(status = 200, body = { ok: true }) {
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push({ url: String(url), init });
    return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', 'Set-Cookie': 'x=y' } });
  };
  return { calls, fetchImpl };
}

const request = (path, { method = 'GET', headers = {}, body } = {}) =>
  new Request(`${ORIGIN}${path}`, { method, body, headers: { 'Sec-Fetch-Site': 'same-origin', Authorization: 'Bearer t', ...headers } });

test('Notion calls go to api.notion.com/v1 with the token, body and a Notion version', async () => {
  const upstream = recorder();
  const response = await handleRequest(
    request('/api/notion/databases/abc/query', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Cookie: 'secret=1' },
      body: '{"page_size":10}',
    }),
    {},
    upstream.fetchImpl,
  );
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { ok: true });
  assert.equal(response.headers.get('Set-Cookie'), null);
  const call = upstream.calls[0];
  assert.equal(call.url, 'https://api.notion.com/v1/databases/abc/query');
  assert.equal(call.init.method, 'POST');
  assert.equal(call.init.body, '{"page_size":10}');
  assert.equal(call.init.headers.get('authorization'), 'Bearer t');
  assert.equal(call.init.headers.get('notion-version'), NOTION_VERSION);
  assert.equal(call.init.headers.get('cookie'), null);
});

test('ClickUp calls go to api.clickup.com/api/v2 with the query string and the status passed back', async () => {
  const upstream = recorder(404, { err: 'Team not found' });
  const response = await handleRequest(request('/api/clickup/team/1/task?page=2'), {}, upstream.fetchImpl);
  assert.equal(response.status, 404);
  assert.equal(upstream.calls[0].url, 'https://api.clickup.com/api/v2/team/1/task?page=2');
  assert.equal(upstream.calls[0].init.body, undefined);
});

test('Toggl calls go to api.track.toggl.com/api/v9, reads and edits', async () => {
  const upstream = recorder(200, []);
  const response = await handleRequest(request('/api/toggl/me/time_entries?start_date=2026-11-01', { headers: { Authorization: 'Basic abc' } }), {}, upstream.fetchImpl);
  assert.equal(response.status, 200);
  assert.equal(upstream.calls[0].url, 'https://api.track.toggl.com/api/v9/me/time_entries?start_date=2026-11-01');
  assert.equal(upstream.calls[0].init.headers.get('authorization'), 'Basic abc');
  const edit = await handleRequest(
    request('/api/toggl/workspaces/1/time_entries/2', { method: 'PUT', headers: { Authorization: 'Basic abc', 'Content-Type': 'application/json' }, body: '{"description":"x"}' }),
    {},
    upstream.fetchImpl,
  );
  assert.equal(edit.status, 200);
  assert.equal(upstream.calls[1].init.method, 'PUT');
  assert.equal(upstream.calls[1].init.body, '{"description":"x"}');
  const del = await handleRequest(request('/api/toggl/workspaces/1/time_entries/2', { method: 'DELETE', headers: { Authorization: 'Basic abc' } }), {}, upstream.fetchImpl);
  assert.equal(del.status, 200);
  assert.equal(upstream.calls[2].init.method, 'DELETE');
});

test('other websites, missing tokens and odd methods are refused without calling out', async () => {
  const upstream = recorder();
  const cases = [
    [request('/api/notion/users', { headers: { 'Sec-Fetch-Site': 'cross-site' } }), 403],
    [new Request(`${ORIGIN}/api/notion/users`, { headers: { Origin: 'https://evil.example', Authorization: 'Bearer t' } }), 403],
    [new Request(`${ORIGIN}/api/notion/users`, { headers: { 'Sec-Fetch-Site': 'same-origin' } }), 401],
    [request('/api/notion/users', { method: 'OPTIONS' }), 405],
    [request('/api/github/user'), 404],
  ];
  for (const [req, status] of cases) {
    const response = await handleRequest(req, {}, upstream.fetchImpl);
    assert.equal(response.status, status, `${req.method} ${req.url}`);
  }
  assert.equal(upstream.calls.length, 0);
});

test('a request without Sec-Fetch-Site is accepted from its own origin', async () => {
  const upstream = recorder();
  const response = await handleRequest(
    new Request(`${ORIGIN}/api/notion/users/me`, { headers: { Origin: ORIGIN, Authorization: 'Bearer t' } }),
    {},
    upstream.fetchImpl,
  );
  assert.equal(response.status, 200);
});

test('paths can not climb out of the API', () => {
  assert.equal(upstreamUrl(new URL(`${ORIGIN}/api/notion/../../evil`)), null);
  assert.deepEqual(upstreamUrl(new URL('https://x/api/notion/a/%2e%2e/b')), { service: 'notion', url: 'https://api.notion.com/v1/b' });
  assert.equal(upstreamUrl(new URL('https://x/api/notion/a//b')), null);
  assert.equal(upstreamUrl(new URL('https://x/api/notion/')), null);
  assert.deepEqual(upstreamUrl(new URL('https://x/api/notion/pages/1')), { service: 'notion', url: 'https://api.notion.com/v1/pages/1' });
});
