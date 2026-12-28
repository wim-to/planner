const { test } = require('node:test');
const assert = require('node:assert/strict');
const { buildUrl, createApi, validate } = require('./apiRequest.cjs');

test('builds URLs on the fixed host per service, with repeated query keys', () => {
  assert.equal(
    buildUrl('google', 'calendars/a%40b.com/events', { singleEvents: true, eventTypes: ['default', 'focusTime'] }),
    'https://www.googleapis.com/calendar/v3/calendars/a%40b.com/events?singleEvents=true&eventTypes=default&eventTypes=focusTime',
  );
  assert.equal(buildUrl('notion', 'databases/abc/query', {}), 'https://api.notion.com/v1/databases/abc/query');
  assert.equal(buildUrl('clickup', 'team/1/task', { 'list_ids[]': ['9'] }), 'https://api.clickup.com/api/v2/team/1/task?list_ids%5B%5D=9');
  assert.equal(buildUrl('sync', 'planning', {}), 'https://planner.wim.to/sync/planning');
  assert.equal(buildUrl('push', 'timer', {}), 'https://planner.wim.to/push/timer');
});

test('push only posts timer events', () => {
  assert.equal(validate('push', { method: 'POST', path: 'timer', body: { event: 'stopped', entryId: 'e1' } }).method, 'POST');
  assert.throws(() => validate('push', { method: 'PUT', path: 'devices', body: { token: 'x' } }));
  assert.throws(() => validate('push', { method: 'POST', path: 'devices', body: { token: 'x' } }));
  assert.throws(() => validate('push', { method: 'GET', path: 'timer' }));
});

test('refuses anything outside the allowed shape', () => {
  assert.throws(() => validate('evil', { path: 'x' }));
  assert.throws(() => validate('notion', { method: 'DELETE', path: 'pages/x' }));
  assert.throws(() => validate('notion', { path: '../oauth/token' }));
  assert.throws(() => validate('notion', { path: '/pages' }));
  assert.throws(() => validate('notion', { path: 'pages?x=1' }));
  assert.throws(() => validate('google', { path: 'https://evil.example/x' }));
  assert.throws(() => validate('google', { path: '//evil.example/x' }));
  assert.throws(() => validate('sync', { path: 'other' }));
  assert.equal(validate('sync', { method: 'DELETE', path: 'all' }).path, 'all');
  assert.throws(() => validate('sync', { method: 'DELETE', path: 'settings' }), /Invalid path/);
  assert.throws(() => validate('sync', { method: 'PUT', path: 'all', body: {} }), /Invalid path/);
  assert.throws(() => validate('google', { path: 'x', query: { a: { b: 1 } } }));
  assert.throws(() => validate('google', { method: 'GET', path: 'x', body: {} }));
  assert.throws(() => validate('notion', { method: 'POST', path: 'x', body: { big: 'a'.repeat(600000) } }));
  assert.equal(validate('sync', { method: 'put', path: 'settings', body: { data: {} } }).method, 'PUT');
});

test('a path can never leave the service base (the sign-in token goes nowhere else)', () => {
  const escapes = ['http:evil.com/x', 'ftp:evil.com/a', 'calendars/%2e%2e/%2e%2e/oauth2/v3/userinfo', 'calendars/%2E%2E/x', 'calendars/a%2fb', 'calendars/a%2Fb', 'calendars/a%5cb', 'calendars/a%5Cb', 'calendars\\x', 'javascript:alert(1)', 'calendars/./x', 'calendars//x'];
  for (const path of escapes) {
    assert.throws(() => validate('google', { path }), /Invalid path/, path);
    assert.throws(() => buildUrl('google', path, {}), /Invalid path/, path);
    assert.throws(() => validate('notion', { path }), /Invalid path/, path);
  }
  // A colon after the first part is an ordinary character (Google's "calendars/x/events:watch" style).
  assert.equal(buildUrl('google', 'calendars/a%40b.com/events/abc_20261203T100000Z', {}), 'https://www.googleapis.com/calendar/v3/calendars/a%40b.com/events/abc_20261203T100000Z');
  // Google Contacts' directory read keeps working: its colon is not read as a scheme.
  assert.equal(validate('contacts', { path: 'people:listDirectoryPeople' }).path, 'people:listDirectoryPeople');
  assert.equal(buildUrl('contacts', 'people:listDirectoryPeople', { pageSize: 5 }), 'https://people.googleapis.com/v1/people:listDirectoryPeople?pageSize=5');
  assert.throws(() => validate('google', { path: 'people:listDirectoryPeople' }), /Invalid path/);
  assert.equal(buildUrl('contacts', 'people:batchGet', { resourceNames: ['people/c1', 'people/c2'], personFields: 'birthdays' }), 'https://people.googleapis.com/v1/people:batchGet?resourceNames=people%2Fc1&resourceNames=people%2Fc2&personFields=birthdays');
});

test('a refused path never reaches the network', async () => {
  const seen = [];
  const api = createApi({ auth: fakeAuth({ google: 'g1' }), fetchImpl: async (url) => (seen.push(url), { status: 200, text: async () => '{}' }) });
  for (const path of ['http:evil.com/x', 'ftp:evil.com/a', 'calendars/%2e%2e/%2e%2e/oauth2/v3/userinfo']) await assert.rejects(api.request('google', { path }), /Invalid path/);
  assert.deepEqual(seen, []);
});

/** Tokens by service, or by "service:acct" for another account than the default. */
function fakeAuth(tokens) {
  const key = (s, acct) => (acct && acct !== 'main' ? `${s}:${acct}` : s);
  return {
    calls: [],
    token: async (s, acct) => tokens[key(s, acct)] || null,
    async refresh(s, _failed, acct) {
      this.calls.push(key(s, acct));
      tokens[key(s, acct)] = tokens[`${key(s, acct)}New`] || null;
      return tokens[key(s, acct)];
    },
  };
}

test('adds the token per service (ClickUp without Bearer, Notion with its version)', async () => {
  const seen = [];
  const api = createApi({
    auth: fakeAuth({ notion: 'n1', clickup: 'c1', google: 'g1' }),
    fetchImpl: async (url, init) => {
      seen.push({ url, init });
      return { status: 200, text: async () => '{"ok":true}' };
    },
  });
  assert.deepEqual(await api.request('notion', { method: 'POST', path: 'search', body: { a: 1 } }), { status: 200, data: { ok: true } });
  await api.request('clickup', { path: 'user' });
  await api.request('sync', { path: 'settings' });
  assert.equal(seen[0].init.headers.Authorization, 'Bearer n1');
  assert.equal(seen[0].init.headers['Notion-Version'], '2022-06-28');
  assert.equal(seen[0].init.body, '{"a":1}');
  assert.equal(seen[1].init.headers.Authorization, 'c1');
  assert.equal(seen[2].init.headers.Authorization, 'Bearer g1', 'sync uses the Google sign-in');
  await api.request('push', { method: 'POST', path: 'timer', body: { event: 'stopped', entryId: 'e1' } });
  assert.equal(seen[3].url, 'https://planner.wim.to/push/timer');
  assert.equal(seen[3].init.headers.Authorization, 'Bearer g1', 'push uses the Google sign-in');
  await api.request('gtasks', { method: 'PATCH', path: 'lists/L/tasks/t1', body: { status: 'completed' } });
  assert.equal(seen[4].url, 'https://www.googleapis.com/tasks/v1/lists/L/tasks/t1');
  assert.equal(seen[4].init.headers.Authorization, 'Bearer g1', 'Google Tasks uses the Google sign-in');
  await api.request('gtasks', { path: 'users/@me/lists' });
  assert.equal(seen[5].url, 'https://www.googleapis.com/tasks/v1/users/@me/lists');
  await api.request('contacts', { path: 'otherContacts', query: { readMask: 'names,emailAddresses', pageSize: 1000 } });
  assert.equal(seen[6].url, 'https://people.googleapis.com/v1/otherContacts?readMask=names%2CemailAddresses&pageSize=1000');
  assert.equal(seen[6].init.headers.Authorization, 'Bearer g1', 'Google Contacts uses the Google sign-in');
});

test('Google Contacts: only the three reads, never a change', () => {
  for (const path of ['people/me', 'people/me/connections', 'people:listDirectoryPeople', 'otherContacts', 'people:batchGet']) assert.equal(validate('contacts', { path }).path, path);
  assert.equal(validate('contacts', { path: 'otherContacts', acct: 'a1234567890' }).acct, 'a1234567890');
  assert.equal(validate('contacts', { path: 'otherContacts', acct: 'main' }).acct, 'main');
  assert.throws(() => validate('contacts', { path: 'people/c123' }), /Invalid path/);
  assert.throws(() => validate('contacts', { path: 'people:createContact' }), /Invalid path/);
  assert.throws(() => validate('contacts', { method: 'POST', path: 'otherContacts', body: {} }), /Method not allowed/);
  assert.throws(() => validate('contacts', { method: 'DELETE', path: 'otherContacts' }), /Method not allowed/);
});

test('renews once on 401 and retries; without a sign-in it answers 401 without calling out', async () => {
  const auth = fakeAuth({ google: 'old', googleNew: 'new' });
  const used = [];
  const api = createApi({
    auth,
    fetchImpl: async (_url, init) => {
      used.push(init.headers.Authorization);
      return { status: init.headers.Authorization === 'Bearer new' ? 200 : 401, text: async () => '{}' };
    },
  });
  assert.equal((await api.request('google', { path: 'users/me/calendarList' })).status, 200);
  assert.deepEqual(used, ['Bearer old', 'Bearer new']);
  const none = createApi({ auth: fakeAuth({}), fetchImpl: async () => assert.fail('no call') });
  assert.equal((await none.request('notion', { path: 'users' })).status, 401);
});

test('a ClickUp 401 is retried only when the server has a newer token, and is otherwise passed on', async () => {
  const used = [];
  const fetchImpl = async (_url, init) => {
    used.push(init.headers.Authorization);
    return { status: init.headers.Authorization === 'c2' ? 200 : 401, text: async () => '{}' };
  };
  const newer = createApi({ auth: fakeAuth({ clickup: 'c1', clickupNew: 'c2' }), fetchImpl });
  assert.equal((await newer.request('clickup', { path: 'user' })).status, 200);
  assert.deepEqual(used, ['c1', 'c2']);
  const same = createApi({ auth: fakeAuth({ clickup: 'c1', clickupNew: 'c1' }), fetchImpl });
  assert.equal((await same.request('clickup', { path: 'user' })).status, 401);
  assert.deepEqual(used, ['c1', 'c2', 'c1'], 'no second call with the same token');
});

test('Toggl: only GET, Basic authorization, and a refused key is retried only with a newer one', async () => {
  const used = [];
  const fetchImpl = async (url, init) => {
    used.push({ url, auth: init.headers.Authorization });
    return { status: init.headers.Authorization === `Basic ${Buffer.from('k2:api_token').toString('base64')}` ? 200 : 403, text: async () => '[]' };
  };
  const api = createApi({ auth: fakeAuth({ toggl: 'k1', togglNew: 'k2' }), fetchImpl });
  assert.equal((await api.request('toggl', { path: 'me/time_entries', query: { start_date: '2026-11-01T00:00:00Z' } })).status, 200);
  assert.equal(used[0].url, 'https://api.track.toggl.com/api/v9/me/time_entries?start_date=2026-11-01T00%3A00%3A00Z');
  assert.equal(used[0].auth, `Basic ${Buffer.from('k1:api_token').toString('base64')}`);
  assert.equal(used.length, 2);
  for (const method of ['POST', 'PATCH']) assert.throws(() => validate('toggl', { method, path: 'me' }), /Invalid path/);
  assert.throws(() => validate('toggl', { method: 'HEAD', path: 'me' }), /Method not allowed/);
  assert.equal(validate('toggl', { method: 'POST', path: 'workspaces/5/time_entries', body: { duration: -1 } }).method, 'POST');
  assert.equal(validate('toggl', { method: 'PATCH', path: 'workspaces/5/time_entries/9/stop' }).method, 'PATCH');
  assert.throws(() => validate('toggl', { method: 'POST', path: 'workspaces/5/time_entries/9' }), /Invalid path/);
  assert.throws(() => validate('toggl', { method: 'PATCH', path: 'workspaces/5/time_entries/9' }), /Invalid path/);
  assert.throws(() => validate('toggl', { method: 'POST', path: 'workspaces/5/projects' }), /Invalid path/);
});

test('ClickUp: only a task can be deleted; Notion archives a page with PATCH, never DELETE', () => {
  assert.equal(validate('clickup', { method: 'DELETE', path: 'task/86abc_1-x' }).method, 'DELETE');
  assert.throws(() => validate('clickup', { method: 'DELETE', path: 'list/9' }), /Invalid path/);
  assert.throws(() => validate('clickup', { method: 'DELETE', path: 'task/86abc/comment' }), /Invalid path/);
  assert.throws(() => validate('clickup', { method: 'DELETE', path: 'team/1' }), /Invalid path/);
  assert.throws(() => validate('clickup', { method: 'DELETE', path: 'task/86abc', body: {} }), /Body not allowed/);
  assert.throws(() => validate('clickup', { method: 'PATCH', path: 'task/86abc', body: {} }), /Method not allowed/);
  assert.deepEqual(JSON.parse(validate('notion', { method: 'PATCH', path: 'pages/abc', body: { archived: true } }).body), { archived: true });
  assert.throws(() => validate('notion', { method: 'DELETE', path: 'blocks/abc' }), /Method not allowed/);
});

test('Toggl: only a time entry can be changed or deleted', () => {
  assert.equal(validate('toggl', { method: 'PUT', path: 'workspaces/5/time_entries/9', body: { description: 'x' } }).method, 'PUT');
  assert.equal(validate('toggl', { method: 'DELETE', path: 'workspaces/5/time_entries/9' }).method, 'DELETE');
  assert.throws(() => validate('toggl', { method: 'PUT', path: 'me', body: {} }), /Invalid path/);
  assert.throws(() => validate('toggl', { method: 'DELETE', path: 'workspaces/5/projects/9' }), /Invalid path/);
});

test('the account: checked, and its own token is used and renewed', async () => {
  assert.equal(validate('notion', { path: 'users', acct: 'a0123456789' }).acct, 'a0123456789');
  assert.equal(validate('gtasks', { path: 'users/@me/lists', acct: 'main' }).acct, 'main');
  assert.equal(validate('sync', { path: 'settings', acct: 'main' }).acct, undefined);
  for (const acct of ['1', 'A0123456789', 'a01234', 'main', 5, '../x']) assert.throws(() => validate('notion', { path: 'users', acct }), /Invalid account/);
  assert.throws(() => validate('sync', { path: 'settings', acct: '0' }), /Invalid account/, 'the server calls always use the main account');
  const seen = [];
  const auth = fakeAuth({ google: 'g1', 'google:0': 'x1', 'google:0New': 'x2', 'notion:a0123456789': 'n9' });
  const api = createApi({
    auth,
    fetchImpl: async (url, init) => {
      seen.push(init.headers.Authorization);
      return { status: init.headers.Authorization === 'Bearer x1' ? 401 : 200, text: async () => '{}' };
    },
  });
  await api.request('google', { path: 'users/me/calendarList' });
  await api.request('google', { path: 'users/me/calendarList', acct: '0' });
  await api.request('gtasks', { path: 'users/@me/lists', acct: 'main' });
  await api.request('notion', { path: 'users', acct: 'a0123456789' });
  assert.deepEqual(seen, ['Bearer g1', 'Bearer x1', 'Bearer x2', 'Bearer g1', 'Bearer n9']);
  assert.deepEqual(auth.calls, ['google:0'], 'only the refused account is renewed');
});

test('Google Tasks times: only connect, forget, read and the two writes, on the Planner server with the main Google account', async () => {
  const seen = [];
  const api = createApi({ auth: fakeAuth({ google: 'g1' }), fetchImpl: async (url, init) => (seen.push({ url, init }), { status: 200, text: async () => '{}' }) });
  await api.request('gtasktimes', { method: 'POST', path: 'connect', body: { email: 'a@b.c', token: 't' } });
  assert.equal(seen[0].url, 'https://planner.wim.to/gtasktimes/connect');
  assert.equal(seen[0].init.headers.Authorization, 'Bearer g1');
  await api.request('gtasktimes', { method: 'GET', path: 'tasks' });
  assert.equal(seen[1].url, 'https://planner.wim.to/gtasktimes/tasks');
  await api.request('gtasktimes', { method: 'DELETE', path: 'connect' });
  await api.request('gtasktimes', { method: 'PUT', path: 'time', body: { id: 'x', date: '2026-12-06', time: '20:00', tz: 'Europe/Brussels' } });
  await api.request('gtasktimes', { method: 'PUT', path: 'deadline', body: { id: 'x', date: '2026-12-24', tz: 'Europe/Brussels' } });
  assert.equal(seen.at(-1).url, 'https://planner.wim.to/gtasktimes/deadline');
  await api.request('gtasktimes', { method: 'PUT', path: 'done', body: { id: 'x', done: true } });
  assert.equal(seen.at(-1).url, 'https://planner.wim.to/gtasktimes/done');
  assert.throws(() => validate('gtasktimes', { method: 'GET', path: 'done' }));
  assert.throws(() => validate('gtasktimes', { method: 'GET', path: 'deadline' }));
  assert.throws(() => validate('gtasktimes', { method: 'PUT', path: 'tasks' }));
  assert.throws(() => validate('gtasktimes', { method: 'GET', path: 'connect' }));
  assert.throws(() => validate('gtasktimes', { method: 'POST', path: 'tasks' }));
  assert.throws(() => validate('gtasktimes', { method: 'GET', path: 'tasks', acct: 'a1234567890' }));
});

test('calendar sync: only its five calls; turning it on adds the refresh token here', async () => {
  const seen = [];
  const auth = { ...fakeAuth({ google: 'g1' }), refreshToken: () => 'r1' };
  const api = createApi({ auth, fetchImpl: async (url, init) => (seen.push({ url, init }), { status: 200, text: async () => '{"enabled":true}' }) });
  await api.request('calsync', { method: 'PUT', path: 'token' });
  assert.equal(seen[0].url, 'https://planner.wim.to/calsync/token');
  assert.equal(seen[0].init.body, '{"refresh_token":"r1"}');
  assert.equal(seen[0].init.headers.Authorization, 'Bearer g1');
  await api.request('calsync', { method: 'POST', path: 'clear', body: { calendarId: 'c' } });
  assert.equal(seen[1].init.body, '{"calendarId":"c"}');
  assert.throws(() => validate('calsync', { method: 'GET', path: 'run' }));
  assert.throws(() => validate('calsync', { method: 'PUT', path: 'token', body: { refresh_token: 'x' } }));
  assert.throws(() => validate('calsync', { method: 'POST', path: 'other' }));
});

test('Notion views are asked with the newer Notion-Version, the rest with the usual one', async () => {
  const seen = [];
  const api = createApi({
    auth: fakeAuth({ notion: 'n1' }),
    fetchImpl: async (url, init) => {
      seen.push({ url, version: init.headers['Notion-Version'] });
      return { status: 200, text: async () => '{}' };
    },
  });
  await api.request('notion', { path: 'views', query: { database_id: 'abc', page_size: 1 } });
  await api.request('notion', { path: 'views/v1' });
  await api.request('notion', { path: 'viewsx' });
  assert.deepEqual(seen, [
    { url: 'https://api.notion.com/v1/views?database_id=abc&page_size=1', version: '2026-03-11' },
    { url: 'https://api.notion.com/v1/views/v1', version: '2026-03-11' },
    { url: 'https://api.notion.com/v1/viewsx', version: '2022-06-28' },
  ]);
});

test('a database with a Status column is made with the newer Notion-Version, and only that', async () => {
  const seen = [];
  const api = createApi({
    auth: fakeAuth({ notion: 'n1' }),
    fetchImpl: async (url, init) => {
      seen.push(init.headers['Notion-Version']);
      return { status: 200, text: async () => '{}' };
    },
  });
  await api.request('notion', { method: 'POST', path: 'databases', body: { title: [] }, notionVersion: '2026-03-11' });
  await api.request('notion', { method: 'POST', path: 'databases', body: { title: [] } });
  assert.deepEqual(seen, ['2026-03-11', '2022-06-28']);
  assert.throws(() => validate('notion', { method: 'POST', path: 'pages', body: {}, notionVersion: '2026-03-11' }));
  assert.throws(() => validate('notion', { method: 'POST', path: 'databases', body: {}, notionVersion: '2030-01-01' }));
  assert.throws(() => validate('google', { method: 'POST', path: 'databases', body: {}, notionVersion: '2026-03-11' }));
});

test('places: only the suggestions, the pick and the weather, POST, to the Planner server with the main Google sign-in', async () => {
  assert.equal(buildUrl('places', 'autocomplete', {}), 'https://planner.wim.to/places/autocomplete');
  assert.equal(validate('places', { method: 'POST', path: 'pick', body: { id: 'x', session: 's' } }).method, 'POST');
  assert.equal(validate('places', { method: 'POST', path: 'weather', body: { home: 'Gent', date: '2026-12-28' } }).method, 'POST');
  assert.throws(() => validate('places', { method: 'GET', path: 'autocomplete' }));
  assert.throws(() => validate('places', { method: 'POST', path: 'details' }));
  assert.throws(() => validate('places', { method: 'POST', path: 'autocomplete', acct: 'a1234567890' }));
});

test('a service that is too busy is asked again after its own wait, unless the account changed meanwhile', async () => {
  const waits = [];
  let alive = true;
  let calls = 0;
  const answers = [429, 200];
  const api = createApi({
    auth: { ...fakeAuth({ notion: 'n1' }), alive: () => () => alive },
    sleep: async (ms) => void waits.push(ms),
    fetchImpl: async () => {
      calls += 1;
      return { status: answers[Math.min(calls, 2) - 1], headers: new Headers({ 'Retry-After': '2' }), text: async () => '{}' };
    },
  });
  assert.deepEqual(await api.request('notion', { method: 'PATCH', path: 'pages/p', body: {} }), { status: 200, data: {} });
  assert.deepEqual([calls, waits], [2, [2000]]);
  calls = 0;
  const signedOut = createApi({
    auth: { ...fakeAuth({ notion: 'n1' }), alive: () => () => alive },
    sleep: async () => void (alive = false),
    fetchImpl: async () => ((calls += 1), { status: 429, text: async () => '{}' }),
  });
  assert.equal((await signedOut.request('notion', { path: 'pages/p' })).status, 429);
  assert.equal(calls, 1);
});

test("Toggl's own API token never comes back to the page with an answer", async () => {
  const KEY = 'secrettogglkey1234';
  const auth = { token: async () => KEY, refresh: async () => null, alive: () => () => true };
  const fetchImpl = async () => ({ status: 200, headers: new Map(), text: async () => JSON.stringify({ id: 1, email: 'x@y.z', api_token: KEY, nested: { api_token: KEY } }) });
  const result = await createApi({ auth, fetchImpl }).request('toggl', { path: 'me' });
  assert.equal(JSON.stringify(result).includes(KEY), false);
  assert.equal(result.data.id, 1);
});

test('a write that is too big is refused as the service would, not told as offline', async () => {
  const api = createApi({ auth: { token: async () => 't' }, fetchImpl: () => assert.fail('nothing sent') });
  const res = await api.request('notion', { method: 'POST', path: 'pages', body: { big: 'a'.repeat(600000) } });
  assert.equal(res.status, 413);
});
