import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { wrongArgument } from './mcp.js';
import { sealMcp } from './mcpauth.js';
import { storageKey } from './sync.js';
import { seal, tokenKey } from './tokens.js';
import { clickUpDue, dayLater, eventTimes, gtasksApiId, parseSlot, notionPageId, offsetIso, roundEntry, sortTasks, stopProblem, stoppedStatus, toMoment, calendarShown, notionFields } from './mcptools.js';

const ORIGIN = 'https://planner.example.dev';
const SECRET = 's'.repeat(40);
const NOW = Date.parse('2026-12-08T09:07:00Z');
const TZ = 'Europe/Brussels';

function memoryKv() {
  const map = new Map();
  return {
    map,
    async get(key, type) {
      const value = map.get(key);
      return value == null ? null : type === 'json' ? JSON.parse(value) : value;
    },
    async put(key, value) {
      map.set(key, value);
    },
    async delete(key) {
      map.delete(key);
    },
  };
}

const SETTINGS = {
  cal: { 'work@group': { on: false } },
  slotCal: 'planner@group',
  projects: [
    {
      id: 'p1',
      name: 'Klant A',
      sources: [{ type: 'notion', db: 'db-tasks', title: 'Taken', manual: true, planning: 'Gepland', deadline: 'Deadline' }],
      time: { db: 'db-time', title: 'Naam', date: 'Datum', status: 'Status', running: 'Loopt', done: 'Klaar', taskRelation: 'Taak', roundingMinutes: 15, descriptionRequired: false, extraProps: [{ propName: 'Soort', type: 'select', defaultValue: 'Werk' }] },
    },
    { id: 'p2', name: 'Thuis', sources: [{ type: 'gtasks', id: 'list1', title: 'Mijn taken' }], time: null, slotCal: 'work@group', slotFree: true },
    { id: 'p3', name: 'Oud', hidden: true, slotCal: null, sources: [] },
  ],
};

async function setup() {
  const env = { SYNC: memoryKv(), STATE_SECRET: SECRET, GOOGLE_CLIENT_ID: 'gid', GOOGLE_CLIENT_SECRET: 'gs' };
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 1, data: SETTINGS }));
  await env.SYNC.put(storageKey('1234', 'planning'), JSON.stringify({ updatedAt: 1, data: { plans: {} } }));
  await env.SYNC.put(tokenKey('1234', 'notion'), await seal(JSON.stringify({ access_token: 'n-token', refresh_token: 'n-r', expires_at: NOW + 3600000 }), SECRET));
  const token = await sealMcp({ t: 'access', sub: '1234', g: 'g-token', exp: NOW + 3600000 }, SECRET);
  return { env, token };
}

/** Google, Notion and ClickUp: `routes` maps "METHOD url-start" to a function (body, url) => [status, json]. */
function fakeServices(routes) {
  const calls = [];
  const fetchImpl = async (url, init = {}) => {
    const method = init.method || 'GET';
    if (String(url).startsWith('https://oauth2.googleapis.com/tokeninfo')) return new Response(JSON.stringify({ azp: 'gid', sub: '1234' }));
    const body = init.body ? JSON.parse(init.body) : undefined;
    calls.push({ method, url: String(url), body, headers: init.headers });
    const key = Object.keys(routes).find((k) => {
      const [m, prefix] = k.split(' ');
      return m === method && String(url).startsWith(prefix);
    });
    if (!key) return new Response(JSON.stringify({ error: { message: `no route ${method} ${url}` } }), { status: 404 });
    const [status, json] = routes[key](body, String(url));
    return new Response(status === 204 ? null : JSON.stringify(json), { status });
  };
  return { calls, fetchImpl };
}

/** Google answers who the token belongs to; nothing else is asked. */
const signedIn = fakeServices({}).fetchImpl;

const CAL = 'https://www.googleapis.com/calendar/v3/';
const calendarList = () => [
  200,
  {
    items: [
      { id: 'me@gmail.com', summary: 'Me', primary: true, accessRole: 'owner', selected: true, timeZone: TZ },
      { id: 'work@group', summary: 'Work', accessRole: 'writer', selected: true, timeZone: TZ },
      { id: 'holidays', summary: 'Holidays', accessRole: 'reader' },
    ],
  },
];
const GOOGLE = {
  [`GET ${CAL}users/me/calendarList/primary`]: () => [200, { id: 'me@gmail.com', timeZone: TZ }],
  [`GET ${CAL}users/me/calendarList?`]: calendarList,
};

async function rpc(env, token, fetchImpl, method, params = {}, id = 1) {
  const request = new Request(`${ORIGIN}/mcp`, {
    method: 'POST',
    body: JSON.stringify({ jsonrpc: '2.0', id, method, params }),
    headers: { 'Content-Type': 'application/json', Accept: 'application/json, text/event-stream', Authorization: `Bearer ${token}` },
  });
  const response = await handleRequest(request, env, fetchImpl, { now: NOW, wait: async () => {} });
  return { status: response.status, body: response.status === 200 ? await response.json() : null, response };
}

const callTool = async (env, token, fetchImpl, name, args = {}) => {
  const { body } = await rpc(env, token, fetchImpl, 'tools/call', { name, arguments: args });
  const result = body.result;
  return { isError: !!result.isError, text: result.content[0].text, data: result.isError ? null : JSON.parse(result.content[0].text) };
};

test('initialize, server/discover, tools/list and notifications', async () => {
  const { env, token } = await setup();
  const init = await rpc(env, token, signedIn, 'initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 't', version: '1' } });
  assert.equal(init.body.result.protocolVersion, '2025-06-18');
  assert.ok(init.body.result.capabilities.tools);
  const unknown = await rpc(env, token, signedIn, 'initialize', { protocolVersion: '1999-01-01' });
  assert.equal(unknown.body.result.protocolVersion, '2025-11-25');
  const discover = await rpc(env, token, signedIn, 'server/discover');
  assert.ok(discover.body.result.supportedVersions.includes('2026-07-28'));
  const list = await rpc(env, token, signedIn, 'tools/list');
  const names = list.body.result.tools.map((t) => t.name);
  assert.deepEqual(names, ['list_calendars', 'list_events', 'create_event', 'update_event', 'delete_event', 'respond_to_invite', 'list_projects', 'list_tasks', 'complete_task', 'plan_task', 'get_running_timers', 'start_timer', 'stop_timer', 'list_time_entries', 'list_routines', 'mark_routine', 'plan_routine', 'restock_routine', 'routine_history']);
  for (const tool of list.body.result.tools) {
    assert.equal(tool.inputSchema.type, 'object');
    assert.equal(tool.run, undefined);
  }
  assert.equal(list.body.result.tools.find((t) => t.name === 'delete_event').annotations.destructiveHint, true);
  const note = await handleRequest(new Request(`${ORIGIN}/mcp`, { method: 'POST', body: JSON.stringify({ jsonrpc: '2.0', method: 'notifications/initialized' }), headers: { Authorization: `Bearer ${token}` } }), env, signedIn, { now: NOW });
  assert.equal(note.status, 202);
  const missing = await rpc(env, token, signedIn, 'resources/list');
  assert.equal(missing.body.error.code, -32601);
  const getStream = await handleRequest(new Request(`${ORIGIN}/mcp`, { headers: { Authorization: `Bearer ${token}` } }), env);
  assert.equal(getStream.status, 405);
});

test('an expired MCP token is refused with 401', async () => {
  const { env } = await setup();
  const old = await sealMcp({ t: 'access', sub: '1234', g: 'g', exp: NOW - 1 }, SECRET);
  const response = await rpc(env, old, signedIn, 'tools/list');
  assert.equal(response.status, 401);
});

test('Google refusing the token in the sign-in makes Claude renew it (401)', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({ [`GET ${CAL}users/me/calendarList?`]: () => [401, { error: { message: 'Invalid Credentials' } }] });
  const response = await rpc(env, token, fake.fetchImpl, 'tools/call', { name: 'list_calendars', arguments: {} });
  assert.equal(response.status, 401);
});

test('list_calendars and list_events use the calendars Planner shows', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/me%40gmail.com/events?`]: () => [
      200,
      {
        items: [
          { id: 'e2', summary: 'Lunch', start: { dateTime: '2026-12-08T12:00:00+01:00' }, end: { dateTime: '2026-12-08T13:00:00+01:00' }, htmlLink: 'https://cal/e2' },
          { id: 'e1', summary: 'Verlof', start: { date: '2026-12-08' }, end: { date: '2026-12-10' } },
          { id: 'e3', summary: 'Gone', status: 'cancelled', start: { date: '2026-12-08' }, end: { date: '2026-12-09' } },
        ],
      },
    ],
  });
  const cals = await callTool(env, token, fake.fetchImpl, 'list_calendars');
  assert.deepEqual(cals.data.calendars.map((c) => [c.calendar_id, c.shown_in_planner, c.can_edit]), [
    ['me@gmail.com', true, true],
    ['work@group', false, true],
    ['holidays', false, false],
  ]);
  assert.deepEqual(cals.data.calendars.find((c) => c.calendar_id === 'work@group').time_slots_of, ['Thuis']);

  const events = await callTool(env, token, fake.fetchImpl, 'list_events', { start: '2026-12-08' });
  assert.equal(events.data.time_zone, TZ);
  assert.deepEqual(events.data.events.map((e) => [e.title, e.start, e.end, e.all_day]), [
    ['Verlof', '2026-12-08', '2026-12-09', true],
    ['Lunch', '2026-12-08T12:00:00+01:00', '2026-12-08T13:00:00+01:00', false],
  ]);
  const asked = new URL(fake.calls.find((c) => c.url.includes('/events?')).url);
  assert.equal(asked.searchParams.get('timeMin'), '2026-12-07T23:00:00.000Z', 'the day starts in the person\'s time zone');
  assert.equal(asked.searchParams.get('timeMax'), '2026-12-08T23:00:00.000Z');
  assert.ok(!fake.calls.some((c) => c.url.includes('work%40group')), 'a calendar switched off in Planner is left out');
  assert.ok(fake.calls.every((c) => c.headers.Authorization === 'Bearer g-token'));
});

test('create_event, update_event and delete_event write to Google', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`POST ${CAL}calendars/me%40gmail.com/events`]: (body) => [200, { id: 'new', ...body }],
    [`GET ${CAL}calendars/work%40group/events/ev1`]: () => [200, { id: 'ev1', start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:30:00+01:00' } }],
    [`PATCH ${CAL}calendars/work%40group/events/ev1`]: (body) => [200, { id: 'ev1', summary: 'x', ...body }],
    [`DELETE ${CAL}calendars/work%40group/events/ev1`]: () => [204, {}],
  });
  const created = await callTool(env, token, fake.fetchImpl, 'create_event', { title: 'Focus', start: '2026-12-09T14:00' });
  assert.equal(created.isError, false);
  const sent = fake.calls.find((c) => c.method === 'POST').body;
  assert.deepEqual(sent.start, { dateTime: '2026-12-09T14:00:00+01:00', timeZone: TZ });
  assert.deepEqual(sent.end, { dateTime: '2026-12-09T15:00:00+01:00', timeZone: TZ });

  const moved = await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'work@group', event_id: 'ev1', start: '2026-12-08T15:00' });
  assert.equal(moved.isError, false);
  const patch = fake.calls.find((c) => c.method === 'PATCH').body;
  assert.equal(patch.start.dateTime, '2026-12-08T15:00:00+01:00');
  assert.equal(patch.end.dateTime, '2026-12-08T16:30:00+01:00', 'keeps its length');

  const deleted = await callTool(env, token, fake.fetchImpl, 'delete_event', { calendar_id: 'work@group', event_id: 'ev1' });
  assert.deepEqual(deleted.data.deleted, { calendar_id: 'work@group', event_id: 'ev1' });

  const readOnly = await callTool(env, token, fake.fetchImpl, 'create_event', { title: 'x', start: '2026-12-09', calendar_id: 'holidays' });
  assert.equal(readOnly.isError, true);
  const unknown = await callTool(env, token, fake.fetchImpl, 'delete_event', { calendar_id: 'nope', event_id: 'ev1' });
  assert.match(unknown.text, /no calendar/);
});

test('update_event and respond_to_invite refuse an event that was deleted', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/me%40gmail.com/events/ev1`]: () => [200, { id: 'ev1', status: 'cancelled', start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' } }],
  });
  for (const [tool, args] of [['update_event', { title: 'New' }], ['respond_to_invite', { response: 'yes' }]]) {
    const result = await callTool(env, token, fake.fetchImpl, tool, { calendar_id: 'primary', event_id: 'ev1', ...args });
    assert.equal(result.isError, true);
    assert.match(result.text, /was deleted/);
  }
  assert.equal(fake.calls.some((c) => c.method === 'PATCH'), false);
});

test('update_event and delete_event never touch a whole series', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/me%40gmail.com/events/ev1`]: () => [200, { id: 'ev1', recurrence: ['RRULE:FREQ=WEEKLY'], start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' } }],
  });
  for (const [tool, args] of [['update_event', { title: 'New' }], ['delete_event', {}]]) {
    const result = await callTool(env, token, fake.fetchImpl, tool, { calendar_id: 'primary', event_id: 'ev1', ...args });
    assert.equal(result.isError, true);
    assert.match(result.text, /whole series/);
  }
  assert.equal(fake.calls.some((c) => c.url.includes('/events/') && c.method !== 'GET'), false);
});

test('list_projects and list_tasks read the synced settings and the sources', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    'GET https://api.notion.com/v1/databases/db-tasks': () => [
      200,
      {
        id: 'db-tasks',
        properties: {
          Naam: { type: 'title' },
          Gepland: { type: 'date' },
          Deadline: { type: 'date' },
          Status: { type: 'status', status: { options: [{ id: 'o1', name: 'Te doen' }, { id: 'o2', name: 'Klaar' }], groups: [{ name: 'To-do', option_ids: ['o1'] }, { name: 'Complete', option_ids: ['o2'] }] } },
        },
      },
    ],
    'POST https://api.notion.com/v1/databases/db-tasks/query': () => [
      200,
      {
        results: [
          { id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', url: 'https://notion.so/a', properties: { Naam: { type: 'title', title: [{ plain_text: 'Offerte' }] }, Status: { type: 'status', status: { name: 'Te doen' } }, Deadline: { type: 'date', date: { start: '2026-12-10' } }, Gepland: { type: 'date', date: null } } },
        ],
        has_more: false,
      },
    ],
    'GET https://www.googleapis.com/tasks/v1/lists/list1/tasks': () => [200, { items: [{ id: 't1', title: 'Boodschappen', status: 'needsAction', due: '2026-12-09T00:00:00.000Z', deadline: { date: { year: 2026, month: 12, day: 12 } } }] }],
  });
  const projects = await callTool(env, token, fake.fetchImpl, 'list_projects');
  // Each project's own time slot calendar; one from before takes the top-level calendar of then.
  assert.deepEqual(projects.data.projects.map((p) => [p.name, p.time_tracking, p.time_slot_calendar_id, p.time_slots]), [
    ['Klant A', 'notion', 'planner@group', 'busy'],
    ['Thuis', null, 'work@group', 'free'],
    ['Oud', null, null, 'busy'],
  ]);

  const tasks = await callTool(env, token, fake.fetchImpl, 'list_tasks');
  assert.deepEqual(tasks.data.tasks.map((t) => [t.task_id, t.title, t.planning?.start ?? null, t.deadline]), [
    ['notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', 'Offerte', null, '2026-12-10'],
    ['gtasks:t1', 'Boodschappen', '2026-12-09', '2026-12-12'],
  ]);
  const query = fake.calls.find((c) => c.url.endsWith('/query'));
  assert.deepEqual(query.body.filter, { and: [{ property: 'Status', status: { does_not_equal: 'Klaar' } }] });
  assert.equal(query.headers['Notion-Version'], '2022-06-28');

  const one = await callTool(env, token, fake.fetchImpl, 'list_tasks', { project: 'thuis', query: 'boods' });
  assert.equal(one.data.tasks.length, 1);
  const none = await callTool(env, token, fake.fetchImpl, 'list_tasks', { project: 'Nergens' });
  assert.equal(none.isError, true);
});

test('a source that fails is reported next to the tasks that loaded', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    'GET https://api.notion.com/v1/databases/db-tasks': () => [404, { message: 'Could not find database' }],
    'GET https://www.googleapis.com/tasks/v1/lists/list1/tasks': () => [200, { items: [] }],
  });
  const tasks = await callTool(env, token, fake.fetchImpl, 'list_tasks');
  assert.deepEqual(tasks.data.tasks, []);
  assert.match(tasks.data.problems[0], /Klant A \(Taken\): Notion answered 404/);
});

function timeServices(running = []) {
  return fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Naam: { type: 'title' }, Datum: { type: 'date' }, Status: { type: 'select' }, Taak: { type: 'relation' }, Soort: { type: 'select' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [200, { results: running }],
    'POST https://api.notion.com/v1/pages': (body) => [200, { id: 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb', url: 'https://notion.so/b', properties: { ...body.properties, Naam: { title: [{ plain_text: body.properties.Naam.title[0].text.content }] }, Status: { select: { name: 'Loopt' } } } }],
    'PATCH https://api.notion.com/v1/pages/': (body, url) => [200, { id: url.split('/').pop(), properties: { Naam: { title: [{ plain_text: 'x' }] }, ...body.properties } }],
    'GET https://api.notion.com/v1/pages/': () => [200, { properties: { Naam: { type: 'title', title: [{ plain_text: 'Offerte' }] } } }],
  });
}

const runningPage = { id: 'cccccccc-cccc-cccc-cccc-cccccccccccc', url: 'https://notion.so/c', properties: { Naam: { title: [{ plain_text: 'Mail' }] }, Datum: { date: { start: '2026-12-08T09:52:00+01:00' } }, Status: { select: { name: 'Loopt' } } } };

test('start_timer stops the running timer and starts one linked to a task', async () => {
  const { env, token } = await setup();
  const fake = timeServices([runningPage]);
  const result = await callTool(env, token, fake.fetchImpl, 'start_timer', { project: 'Klant A', task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' });
  assert.equal(result.isError, false, result.text);
  const stop = fake.calls.find((c) => c.method === 'PATCH');
  assert.deepEqual(stop.body.properties.Datum, { date: { start: '2026-12-08T09:45:00+01:00', end: '2026-12-08T10:00:00+01:00' } }, 'rounded to 15 minutes');
  assert.deepEqual(stop.body.properties.Status, { select: { name: 'Klaar' } });
  const created = fake.calls.find((c) => c.method === 'POST' && c.url.endsWith('/pages')).body;
  assert.equal(created.parent.database_id, 'db-time');
  assert.equal(created.properties.Naam.title[0].text.content, 'Offerte', 'the task title when there is no description');
  assert.deepEqual(created.properties.Status, { select: { name: 'Loopt' } });
  assert.deepEqual(created.properties.Taak, { relation: [{ id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' }] });
  assert.deepEqual(created.properties.Soort, { select: { name: 'Werk' } }, 'the default of an extra field');
  assert.equal(created.properties.Datum.date.start, '2026-12-08T10:07:00+01:00');
  assert.equal(result.data.stopped.length, 1);

  const keep = timeServices([runningPage]);
  await callTool(env, token, keep.fetchImpl, 'start_timer', { project: 'p1', description: 'Call', keep_running: true });
  assert.ok(!keep.calls.some((c) => c.method === 'PATCH'));

  const noTime = await callTool(env, token, fake.fetchImpl, 'start_timer', { project: 'Thuis' });
  assert.match(noTime.text, /no time tracking/);
  const clickupTask = await callTool(env, token, fake.fetchImpl, 'start_timer', { project: 'Klant A', task_id: 'clickup:abc' });
  assert.equal(clickupTask.isError, true);
});

test('start_timer leaves the timer of the same task running (audit 2026-12-23, round 1)', async () => {
  const { env, token } = await setup();
  const own = { ...runningPage, properties: { ...runningPage.properties, Taak: { relation: [{ id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' }] } } };
  const fake = timeServices([own]);
  const result = await callTool(env, token, fake.fetchImpl, 'start_timer', { project: 'Klant A', task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' });
  assert.match(result.text, /running already/);
  assert.ok(!fake.calls.some((c) => c.method === 'PATCH' || c.url.endsWith('/v1/pages')));
});

test('a service that cannot be reached: what was read is given, a change says it may have been made (audit 2026-12-23, round 1)', async () => {
  const { env, token } = await setup();
  const fake = timeServices([runningPage]);
  const down = async (url, init) => {
    if (String(url).endsWith('/query')) throw new TypeError('fetch failed');
    return fake.fetchImpl(url, init);
  };
  const list = await callTool(env, token, down, 'get_running_timers');
  assert.equal(list.isError, false, list.text);
  assert.match(list.data.problems[0], /Klant A could not be read/);
  const lost = async (url, init) => {
    if (init?.method === 'POST' && String(url).endsWith('/v1/pages')) throw new TypeError('fetch failed');
    return fake.fetchImpl(url, init);
  };
  const started = await callTool(env, token, lost, 'start_timer', { project: 'Klant A', description: 'Call' });
  assert.match(started.text, /may or may not have been made/);
  assert.match(started.text, /ran before is stopped already/);
  assert.doesNotMatch(started.text, /did not start/);
});

test('start_timer stops no timer when several run, and says which timers it could not read (audit 2026-12-22, round 11)', async () => {
  const { env, token } = await setup();
  const two = timeServices([runningPage, { ...runningPage, id: 'dddddddd-dddd-dddd-dddd-dddddddddddd' }]);
  const refused = await callTool(env, token, two.fetchImpl, 'start_timer', { project: 'Klant A', description: 'Call' });
  assert.equal(refused.isError, true);
  assert.match(refused.text, /2 timers are running/);
  assert.ok(!two.calls.some((c) => c.method === 'PATCH' || c.url.endsWith('/v1/pages')));

  const fake = timeServices([runningPage]);
  const down = async (url, init) => (String(url).endsWith('/query') ? Response.json({ message: 'down' }, { status: 500 }) : fake.fetchImpl(url, init));
  const list = await callTool(env, token, down, 'get_running_timers');
  assert.deepEqual(list.data.running, []);
  assert.match(list.data.problems[0], /Klant A could not be read/);
  const started = await callTool(env, token, down, 'start_timer', { project: 'Klant A', description: 'Call' });
  assert.equal(started.isError, false, started.text);
  assert.match(started.data.problems[0], /may be running/);
  assert.match((await callTool(env, token, down, 'stop_timer')).text, /could not be read/);
});

test('start_timer says that the old timer was stopped when the new one fails', async () => {
  const { env, token } = await setup();
  const fake = timeServices([runningPage]);
  const failing = async (url, init) => (init?.method === 'POST' && String(url).endsWith('/v1/pages') ? Response.json({ message: 'no' }, { status: 400 }) : fake.fetchImpl(url, init));
  const result = await callTool(env, token, failing, 'start_timer', { project: 'Klant A', description: 'Call' });
  assert.equal(result.isError, true);
  assert.match(result.text, /did not start, and the timer that ran before is stopped already/);
  const none = timeServices([]);
  const alone = async (url, init) => (init?.method === 'POST' && String(url).endsWith('/v1/pages') ? Response.json({ message: 'no' }, { status: 400 }) : none.fetchImpl(url, init));
  assert.doesNotMatch((await callTool(env, token, alone, 'start_timer', { project: 'Klant A', description: 'Call' })).text, /stopped already/);
});

test('stop_timer stops the one running timer, and asks which when several run', async () => {
  const { env, token } = await setup();
  const none = await callTool(env, token, timeServices([]).fetchImpl, 'stop_timer');
  assert.match(none.text, /No timer is running/);
  const one = timeServices([runningPage]);
  const stopped = await callTool(env, token, one.fetchImpl, 'stop_timer', { description: 'Mails beantwoord', end: '2026-12-08T10:31' });
  assert.equal(stopped.isError, false, stopped.text);
  const patch = one.calls.find((c) => c.method === 'PATCH').body.properties;
  assert.equal(patch.Datum.date.end, '2026-12-08T10:30:00+01:00');
  assert.equal(patch.Naam.title[0].text.content, 'Mails beantwoord');
  const two = timeServices([runningPage, { ...runningPage, id: 'dddddddd-dddd-dddd-dddd-dddddddddddd' }]);
  const ask = await callTool(env, token, two.fetchImpl, 'stop_timer');
  assert.match(ask.text, /2 timers are running/);
  const named = await callTool(env, token, two.fetchImpl, 'stop_timer', { entry_id: 'dddddddd-dddd-dddd-dddd-dddddddddddd' });
  assert.equal(named.isError, false);
  // Refused, not saved as an entry that ends before it starts.
  const early = timeServices([runningPage]);
  const refused = await callTool(env, token, early.fetchImpl, 'stop_timer', { end: '2020-01-01T10:00' });
  assert.equal(refused.isError, true);
  assert.ok(!early.calls.some((c) => c.method === 'PATCH'));
});

test('helpers: dates, rounding, ids and rules', () => {
  assert.equal(toMoment('2026-07-01T09:00', TZ), Date.parse('2026-07-01T07:00:00Z'), 'summer time');
  assert.equal(toMoment('2026-12-08T09:00:00Z', TZ), Date.parse('2026-12-08T09:00:00Z'));
  assert.throws(() => toMoment('tomorrow', TZ), /must be a date/);
  assert.equal(offsetIso(Date.parse('2026-07-01T07:00:00Z'), TZ), '2026-07-01T09:00:00+02:00');
  assert.deepEqual(eventTimes({ start: '2026-12-24', end: '2026-12-26' }, TZ), { start: { date: '2026-12-24' }, end: { date: '2026-12-27' } });
  assert.throws(() => eventTimes({ start: '2026-12-08T10:00', end: '2026-12-08T09:00' }, TZ), /after start/);
  const r = roundEntry(Date.parse('2026-12-08T09:52:00Z'), Date.parse('2026-12-08T09:55:00Z'), 15);
  assert.equal(r.end - r.start, 15 * 60000, 'at least one step');
  assert.deepEqual(roundEntry(Date.parse('2026-12-08T09:52:31Z'), Date.parse('2026-12-08T10:01:59Z'), 0), { start: Date.parse('2026-12-08T09:52:00Z'), end: Date.parse('2026-12-08T10:01:00Z') });
  assert.equal(notionPageId('https://www.notion.so/Offerte-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'), 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa');
  assert.equal(notionPageId('gtasks:abc'), null);
  assert.equal(clickUpDue(String(Date.parse('2026-12-09T03:00:00Z')), TZ), '2026-12-09', '04:00 in the zone is a day');
  assert.equal(stopProblem({ title: 'Naam', descriptionRequired: true }, { properties: { Naam: { title: [] } } }), 'This project needs a description before a timer stops. Give one with description.');
  assert.match(stopProblem({ title: 'Naam', extraProps: [{ propName: 'Klant', required: true }] }, { properties: { Naam: { title: [] }, Klant: { type: 'relation', relation: [] } } }), /Fill in Klant/);
  assert.equal(stopProblem({ title: 'Naam', descriptionRequired: true }, { properties: {} }, 'Iets'), null);
  assert.equal(stoppedStatus({ done: 'Voltooid', invoiced: 'Gefactureerd' }), 'Voltooid');
  assert.equal(stoppedStatus({ done: 'Voltooid', invoiced: 'Gefactureerd', invoiceOnStop: true }), 'Gefactureerd', 'stop_timer marks it invoiced at once');
  assert.equal(stoppedStatus({ done: 'Voltooid', invoiceOnStop: true }), 'Voltooid');
  assert.equal(calendarShown({ id: 'x', selected: true }, { cal: { x: { on: false } } }), false);
  assert.equal(calendarShown({ id: 'x' }, {}), false);
  assert.deepEqual(notionFields({ manual: true, planning: 'A', deadline: 'A' }, { properties: { A: { type: 'date' } } }), { planning: 'A', deadline: null });
  assert.deepEqual(sortTasks([{ title: 'b', done: false, deadline: null }, { title: 'a', done: true, deadline: '2026-01-01' }, { title: 'c', done: false, deadline: '2026-12-01' }]).map((t) => t.title), ['c', 'b', 'a']);
  // Deadline before planning, as in the apps (Wim, 2026-12-11).
  assert.deepEqual(sortTasks([
    { title: 'planned early', done: false, deadline: null, planning: { start: '2026-11-01' } },
    { title: 'due', done: false, deadline: '2026-12-20', planning: null },
    { title: 'due, planned', done: false, deadline: '2026-12-20', planning: { start: '2026-12-15' } },
  ]).map((t) => t.title), ['due, planned', 'due', 'planned early']);
});

// ---------------------------------------------------------------------------------------------
// Events: what they are for Planner, invitations and reminders

test('list_events says what each event is for Planner, your answer and its reminders', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/me%40gmail.com/events?`]: () => [
      200,
      {
        items: [
          { id: 'm1', summary: 'Overleg', start: { dateTime: '2026-12-09T10:00:00+01:00' }, end: { dateTime: '2026-12-09T11:00:00+01:00' }, attendees: [{ email: 'me@gmail.com', self: true, responseStatus: 'needsAction' }, { email: 'x@y.be', organizer: true }], reminders: { useDefault: false, overrides: [{ method: 'popup', minutes: 10 }, { method: 'email', minutes: 60 }] } },
          { id: 'r1', summary: 'Sertraline', start: { dateTime: '2026-12-09T08:00:00+01:00' }, end: { dateTime: '2026-12-09T08:15:00+01:00' }, extendedProperties: { private: { plannerRoutine: 'abc' } }, reminders: { useDefault: true } },
          { id: 'o1', summary: 'Weg', eventType: 'outOfOffice', start: { dateTime: '2026-12-09T13:00:00+01:00' }, end: { dateTime: '2026-12-09T17:00:00+01:00' } },
          { id: 'e1', summary: 'Tandarts', start: { dateTime: '2026-12-09T16:00:00+01:00' }, end: { dateTime: '2026-12-09T16:30:00+01:00' }, extendedProperties: { private: { plannerProject: 'p2' } } },
        ],
      },
    ],
    [`GET ${CAL}calendars/planner%40group/events?`]: () => [
      200,
      { items: [{ id: 's1', summary: 'Klant A', description: 'Tijdslot van de Planner\nProject: Klant A\n1. Offerte (45 min)\nhttps://www.notion.so/Offerte-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa', start: { dateTime: '2026-12-09T09:00:00+01:00' }, end: { dateTime: '2026-12-09T12:00:00+01:00' } }] },
    ],
    [`GET ${CAL}users/me/calendarList?`]: () => [200, { items: [{ id: 'me@gmail.com', summary: 'Me', primary: true, accessRole: 'owner', selected: true, timeZone: TZ }, { id: 'planner@group', summary: 'Planner', accessRole: 'owner', selected: true }] }],
  });
  const result = await callTool(env, token, fake.fetchImpl, 'list_events', { start: '2026-12-09' });
  assert.equal(result.isError, false, result.text);
  const by = Object.fromEntries(result.data.events.map((e) => [e.event_id, e]));
  assert.equal(by.s1.kind, 'time_slot');
  assert.equal(by.s1.project, 'Klant A');
  assert.deepEqual(by.s1.tasks, [{ task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', title: 'Offerte' }]);
  assert.equal(by.s1.description, undefined, 'a slot gives its tasks instead of its description');
  assert.equal(by.m1.kind, 'meeting');
  assert.equal(by.m1.your_response, 'not answered');
  assert.deepEqual(by.m1.reminders, [10]);
  assert.equal(by.r1.kind, 'routine');
  assert.equal(by.r1.routine_id, 'abc');
  assert.equal(by.r1.reminders, 'calendar default');
  assert.equal(by.o1.kind, 'out_of_office');
  assert.equal(by.e1.kind, 'event');
  assert.equal(by.e1.project, 'Thuis');
});

test('respond_to_invite changes only your own answer and tells the organizer', async () => {
  const { env, token } = await setup();
  const event = { id: 'm1', summary: 'Overleg', start: { dateTime: '2026-12-09T10:00:00+01:00' }, end: { dateTime: '2026-12-09T11:00:00+01:00' }, attendees: [{ email: 'me@gmail.com', self: true, responseStatus: 'needsAction' }, { email: 'x@y.be', organizer: true, responseStatus: 'accepted' }] };
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/me%40gmail.com/events/m1`]: () => [200, event],
    [`PATCH ${CAL}calendars/me%40gmail.com/events/m1`]: (body) => [200, { ...event, ...body }],
  });
  const result = await callTool(env, token, fake.fetchImpl, 'respond_to_invite', { calendar_id: 'me@gmail.com', event_id: 'm1', response: 'maybe' });
  assert.equal(result.isError, false, result.text);
  const patch = fake.calls.find((c) => c.method === 'PATCH');
  assert.ok(patch.url.endsWith('?sendUpdates=all'));
  assert.deepEqual(patch.body.attendees.map((a) => a.responseStatus), ['tentative', 'accepted']);
  assert.equal(result.data.answered.your_response, 'maybe');
  const wrong = await callTool(env, token, fake.fetchImpl, 'respond_to_invite', { calendar_id: 'me@gmail.com', event_id: 'm1', response: 'later' });
  assert.equal(wrong.isError, true);
});

test('create_event and update_event set reminders; e-mail reminders stay', async () => {
  const { env, token } = await setup();
  const current = { id: 'e1', summary: 'X', start: { dateTime: '2026-12-09T10:00:00+01:00' }, end: { dateTime: '2026-12-09T11:00:00+01:00' }, reminders: { useDefault: false, overrides: [{ method: 'email', minutes: 1440 }, { method: 'popup', minutes: 5 }] } };
  const fake = fakeServices({
    ...GOOGLE,
    [`POST ${CAL}calendars/work%40group/events`]: (body) => [200, { id: 'new', ...body }],
    [`GET ${CAL}calendars/work%40group/events/e1`]: () => [200, current],
    [`PATCH ${CAL}calendars/work%40group/events/e1`]: (body) => [200, { ...current, ...body }],
  });
  const created = await callTool(env, token, fake.fetchImpl, 'create_event', { title: 'Call', start: '2026-12-09T10:00', calendar_id: 'work@group', reminder_minutes: [30, 10] });
  assert.equal(created.isError, false, created.text);
  assert.deepEqual(fake.calls.find((c) => c.method === 'POST').body.reminders, { useDefault: false, overrides: [{ method: 'popup', minutes: 10 }, { method: 'popup', minutes: 30 }] });
  assert.deepEqual(created.data.created.reminders, [10, 30]);
  const updated = await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'work@group', event_id: 'e1', reminder_minutes: [60] });
  assert.deepEqual(fake.calls.find((c) => c.method === 'PATCH').body.reminders, { useDefault: false, overrides: [{ method: 'email', minutes: 1440 }, { method: 'popup', minutes: 60 }] });
  assert.equal(updated.isError, false);
  const back = await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'work@group', event_id: 'e1', default_reminders: true });
  assert.deepEqual(fake.calls.filter((c) => c.method === 'PATCH').pop().body.reminders, { useDefault: true });
  assert.equal(back.isError, false);
  const tooMany = await callTool(env, token, fake.fetchImpl, 'create_event', { title: 'x', start: '2026-12-09', reminder_minutes: [1, 2, 3, 4, 5, 6] });
  assert.equal(tooMany.isError, true);
});

// ---------------------------------------------------------------------------------------------
// Tasks: ticking off and planning

const TASK_DB = {
  id: 'db-tasks',
  properties: {
    Naam: { type: 'title' },
    Gepland: { type: 'date' },
    Deadline: { type: 'date' },
    Status: { type: 'status', status: { options: [{ id: 'o1', name: 'Te doen' }, { id: 'o2', name: 'Klaar' }, { id: 'o3', name: 'Geannuleerd' }], groups: [{ name: 'To-do', option_ids: ['o1'] }, { name: 'Complete', option_ids: ['o2', 'o3'] }] } },
  },
};
const TASK_PAGE = { id: 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', parent: { database_id: 'db-tasks' }, properties: { Naam: { type: 'title', title: [{ plain_text: 'Offerte' }] }, Status: { type: 'status', status: { name: 'Te doen' } } } };

function taskServices(extra = {}) {
  return fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/pages/aaaaaaaa': () => [200, TASK_PAGE],
    'GET https://api.notion.com/v1/databases/db-tasks': () => [200, TASK_DB],
    'PATCH https://api.notion.com/v1/pages/aaaaaaaa': (body) => [200, { ...TASK_PAGE, properties: { ...TASK_PAGE.properties, ...body.properties } }],
    'GET https://www.googleapis.com/tasks/v1/lists/list1/tasks/t1': () => [200, { id: 't1', title: 'Boodschappen', status: 'needsAction' }],
    'PATCH https://www.googleapis.com/tasks/v1/lists/list1/tasks/t1': (body) => [200, { id: 't1', title: 'Boodschappen', ...body }],
    ...extra,
  });
}

const storedDoc = async (env, doc) => (await env.SYNC.get(storageKey('1234', doc), 'json')).data;

test('complete_task asks for the done status when several fit, uses it and keeps it', async () => {
  const { env, token } = await setup();
  const fake = taskServices();
  const ask = await callTool(env, token, fake.fetchImpl, 'complete_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' });
  assert.equal(ask.isError, true);
  assert.match(ask.text, /several done statuses \(Klaar, Geannuleerd\)/);
  assert.ok(!fake.calls.some((c) => c.method === 'PATCH'), 'never guesses');
  const done = await callTool(env, token, fake.fetchImpl, 'complete_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', status: 'klaar' });
  assert.equal(done.isError, false, done.text);
  assert.deepEqual(fake.calls.find((c) => c.method === 'PATCH').body.properties, { Status: { status: { name: 'Klaar' } } });
  assert.equal((await storedDoc(env, 'settings')).projects[0].sources[0].doneStatus, 'Klaar', 'kept as the source\'s Status bij voltooien');
  const again = taskServices();
  const next = await callTool(env, token, again.fetchImpl, 'complete_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' });
  assert.equal(next.data.completed.status, 'Klaar');
});

test('complete_task completes a Google task and a ClickUp task', async () => {
  const { env, token } = await setup();
  const g = taskServices();
  const gt = await callTool(env, token, g.fetchImpl, 'complete_task', { task_id: 'gtasks:t1' });
  assert.equal(gt.isError, false, gt.text);
  assert.deepEqual(g.calls.find((c) => c.method === 'PATCH').body, { status: 'completed' });

  const settings = structuredClone(SETTINGS);
  settings.projects[1].sources.push({ type: 'clickup', level: 'list', id: 'L1', title: 'Lijst' });
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  await env.SYNC.put(tokenKey('1234', 'clickup'), await seal(JSON.stringify({ access_token: 'cu-token' }), SECRET));
  const cu = fakeServices({
    'GET https://api.clickup.com/api/v2/task/abc': () => [200, { id: 'abc', name: 'Factuur', status: { status: 'open', type: 'open' }, list: { id: 'L1' } }],
    'GET https://api.clickup.com/api/v2/list/L1': () => [200, { statuses: [{ status: 'open', type: 'open' }, { status: 'complete', type: 'closed' }, { status: 'klaar', type: 'done' }] }],
    'PUT https://api.clickup.com/api/v2/task/abc': (body) => [200, body],
  });
  const done = await callTool(env, token, cu.fetchImpl, 'complete_task', { task_id: 'clickup:abc' });
  assert.equal(done.isError, false, done.text);
  assert.deepEqual(cu.calls.find((c) => c.method === 'PUT').body, { status: 'klaar' }, 'done before closed');
  const unknown = await callTool(env, token, cu.fetchImpl, 'complete_task', { task_id: 'abc' });
  assert.match(unknown.text, /starts with notion:/);
});

test('a task whose source can not be reached is not called unknown', async () => {
  const { env, token } = await setup();
  const down = taskServices({ 'GET https://www.googleapis.com/tasks/v1/lists/list1/tasks/t1': () => [404, { error: { message: 'gone' } }] });
  assert.match((await callTool(env, token, down.fetchImpl, 'complete_task', { task_id: 'gtasks:t1' })).text, /has no task/);
  const refused = taskServices({ 'GET https://www.googleapis.com/tasks/v1/lists/list1/tasks/t1': () => [403, { error: { message: 'no access' } }] });
  assert.match((await callTool(env, token, refused.fetchImpl, 'complete_task', { task_id: 'gtasks:t1' })).text, /Google answered 403/);
  await env.SYNC.delete(tokenKey('1234', 'notion'));
  const signedOut = await callTool(env, token, taskServices().fetchImpl, 'complete_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' });
  assert.equal(signedOut.isError, true);
  assert.match(signedOut.text, /isn't connected/);
});

test('plan_task writes the planning where the task keeps it and leaves its meeting', async () => {
  const { env, token } = await setup();
  await env.SYNC.put(storageKey('1234', 'planning'), JSON.stringify({ updatedAt: 1, data: { plans: {}, meetings: { 'notion:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa': { cal: 'me@gmail.com', ev: 'm1' } } } }));
  const fake = taskServices();
  const timed = await callTool(env, token, fake.fetchImpl, 'plan_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', date: '2026-12-10', start: '14:00', end: '15:30' });
  assert.equal(timed.isError, false, timed.text);
  assert.deepEqual(fake.calls.find((c) => c.method === 'PATCH').body.properties, { Gepland: { date: { start: '2026-12-10T14:00:00+01:00', end: '2026-12-10T15:30:00+01:00' } } });
  assert.deepEqual((await storedDoc(env, 'planning')).meetings, {}, 'planned on its own, it leaves the meeting');

  const day = await callTool(env, token, fake.fetchImpl, 'plan_task', { task_id: 'gtasks:t1', date: '2026-12-11', start: '09:00' });
  assert.equal(day.isError, false, day.text);
  assert.deepEqual(fake.calls.filter((c) => c.method === 'PATCH').pop().body, { due: '2026-12-11T00:00:00.000Z' });
  assert.match(day.data.note, /only the day/);

  // A Notion source without a planning field: Planner keeps the plan itself.
  const settings = structuredClone(SETTINGS);
  settings.projects[0].sources[0] = { type: 'notion', db: 'db-tasks', title: 'Taken', manual: true, planning: null, deadline: 'Deadline' };
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  const own = await callTool(env, token, taskServices().fetchImpl, 'plan_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', date: '2026-12-12', last_day: '2026-12-13' });
  assert.equal(own.isError, false, own.text);
  assert.deepEqual((await storedDoc(env, 'planning')).plans['aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'], { ps: '2026-12-12', pe: '2026-12-13' });
  await callTool(env, token, taskServices().fetchImpl, 'plan_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', remove: true });
  assert.equal((await storedDoc(env, 'planning')).plans['aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa'], undefined);
  const bad = await callTool(env, token, fake.fetchImpl, 'plan_task', { task_id: 'gtasks:t1', date: '2026-12-11', start: '10:00', end: '09:00' });
  assert.match(bad.text, /after start/);
});

test('plan_task and list_tasks follow the planning and deadline chosen for the source', async () => {
  const { env, token } = await setup();
  const list = { id: 'L1' };
  const use = (source) => env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: { ...structuredClone(SETTINGS), projects: [{ id: 'p1', name: 'Acme', sources: [source] }] } }));
  await env.SYNC.put(tokenKey('1234', 'clickup'), await seal(JSON.stringify({ access_token: 'cu-token' }), SECRET));
  await env.SYNC.put(storageKey('1234', 'planning'), JSON.stringify({ updatedAt: 1, data: { plans: { t1: { ps: '2026-12-09', pe: null } }, deadlines: { abc: '2026-12-31' }, meetings: {} } }));
  const item = { id: 'abc', name: 'Factuur', status: { status: 'open', type: 'open' }, list, start_date: String(Date.parse('2026-12-10T03:00:00Z')), due_date: String(Date.parse('2026-12-20T03:00:00Z')) };
  const cu = () => fakeServices({
    ...GOOGLE,
    'GET https://api.clickup.com/api/v2/user': () => [200, { user: { id: 1, timezone: 'Europe/Brussels' } }],
    'GET https://api.clickup.com/api/v2/task/abc': () => [200, item],
    'GET https://api.clickup.com/api/v2/list/L1/task': () => [200, { tasks: [item], last_page: true }],
    'PUT https://api.clickup.com/api/v2/task/abc': (body) => [200, body],
  });
  await use({ type: 'clickup', level: 'list', id: 'L1', title: 'Lijst', mine: false, dateIs: 'deadline', planFrom: 'start_date', dueFrom: 'planner' });
  const listed = await callTool(env, token, cu().fetchImpl, 'list_tasks', {});
  assert.deepEqual([listed.data.tasks[0].planning, listed.data.tasks[0].deadline], [{ start: '2026-12-10', end: null }, '2026-12-31']);
  const fake = cu();
  const planned = await callTool(env, token, fake.fetchImpl, 'plan_task', { task_id: 'clickup:abc', date: '2026-12-11' });
  assert.equal(planned.isError, false, planned.text);
  assert.deepEqual(fake.calls.find((c) => c.method === 'PUT').body, { start_date: Date.parse('2026-12-11T03:00:00Z'), start_date_time: false });

  await use({ type: 'gtasks', id: 'list1', title: 'Taken', planFrom: 'planner', dueFrom: 'date' });
  const google = taskServices();
  const own = await callTool(env, token, google.fetchImpl, 'plan_task', { task_id: 'gtasks:t1', date: '2026-12-11', start: '09:00' });
  assert.equal(own.isError, false, own.text);
  assert.ok(!google.calls.some((c) => c.method === 'PATCH'), 'nothing of it to Google');
  assert.equal((await storedDoc(env, 'planning')).plans.t1.ps, '2026-12-11T09:00:00+01:00');

  await use({ type: 'gtasks', id: 'list1', title: 'Taken', planFrom: 'none', dueFrom: 'date' });
  const refused = await callTool(env, token, taskServices().fetchImpl, 'plan_task', { task_id: 'gtasks:t1', date: '2026-12-11' });
  assert.equal(refused.isError, true);
  assert.match(refused.text, /no planning/);

  await use({ type: 'gtasks', id: 'list1', title: 'Taken', planFrom: 'deadline', dueFrom: 'date' });
  const services = taskServices();
  const readOnly = await callTool(env, token, services.fetchImpl, 'plan_task', { task_id: 'gtasks:t1', date: '2026-12-11' });
  assert.equal(readOnly.isError, true);
  assert.match(readOnly.text, /own deadline/);
  assert.ok(!services.calls.some((c) => c.method === 'PATCH'), "Google's date is the deadline then, never written as the planning");
});

// ---------------------------------------------------------------------------------------------
// Time: entries of a period, and Toggl timers

const TOGGL = 'https://api.track.toggl.com/api/v9/';

async function withToggl(env) {
  const settings = structuredClone(SETTINGS);
  settings.projects[0].weekGoal = 20;
  settings.projects[0].time.invoiced = 'Gefactureerd';
  settings.projects.push({ id: 'p4', name: 'Bureau', sources: [], toggl: { workspaceId: 7, scope: 'client', id: 70 } });
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  await env.SYNC.put(tokenKey('1234', 'toggl'), await seal(JSON.stringify({ access_token: 'tg-key' }), SECRET));
}

test('list_time_entries gives Notion and Toggl entries with totals and the weekly goal', async () => {
  const { env, token } = await setup();
  await withToggl(env);
  const fake = fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Naam: { type: 'title' }, Datum: { type: 'date' }, Status: { type: 'select' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [
      200,
      { results: [{ id: 'e-1', properties: { Naam: { title: [{ plain_text: 'Offerte' }] }, Datum: { date: { start: '2026-12-07T09:00:00+01:00', end: '2026-12-07T11:00:00+01:00' } }, Status: { select: { name: 'Gefactureerd' } } } }] },
    ],
    [`GET ${TOGGL}me/time_entries?`]: () => [
      200,
      [
        { id: 11, workspace_id: 7, project_id: 700, description: 'Overleg', start: '2026-12-07T13:00:00Z', stop: '2026-12-07T13:45:00Z', duration: 2700, billable: true },
        { id: 12, workspace_id: 7, project_id: 999, description: 'Ander', start: '2026-12-07T14:00:00Z', stop: '2026-12-07T15:00:00Z', duration: 3600 },
      ],
    ],
    [`GET ${TOGGL}workspaces/7/projects`]: () => [200, [{ id: 700, name: 'Website', client_id: 70 }, { id: 999, name: 'Privé', client_id: 99 }]],
  });
  const result = await callTool(env, token, fake.fetchImpl, 'list_time_entries', { start: '2026-12-07', end: '2026-12-13' });
  assert.equal(result.isError, false, result.text);
  assert.deepEqual(result.data.entries.map((e) => [e.source, e.description, e.minutes]), [['notion', 'Offerte', 120], ['toggl', 'Overleg', 45]]);
  assert.equal(result.data.entries[0].invoiced, true);
  assert.equal(result.data.entries[1].toggl_project, 'Website');
  assert.deepEqual(result.data.totals.map((t) => [t.project, t.minutes, t.week_goal_hours]), [['Klant A', 120, 20], ['Bureau', 45, undefined]]);
  const auth = fake.calls.find((c) => c.url.startsWith(TOGGL)).headers.Authorization;
  assert.equal(auth, `Basic ${btoa('tg-key:api_token')}`);
  const query = fake.calls.find((c) => c.url.endsWith('db-time/query')).body.filter.and;
  assert.deepEqual(query.map((f) => Object.values(f.date)[0]), ['2026-12-07T00:00:00+01:00', '2026-12-14T00:00:00+01:00']);
});

test("Toggl entries of a client are never left out without a word when Toggl does not give its projects (audit 2026-12-23, round 1)", async () => {
  const { env, token } = await setup();
  await withToggl(env);
  const running = { id: 21, workspace_id: 7, project_id: 700, description: 'Overleg', start: '2026-12-08T08:00:00Z', duration: -1 };
  const fake = fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Naam: { type: 'title' }, Datum: { type: 'date' }, Status: { type: 'select' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [200, { results: [] }],
    [`GET ${TOGGL}me/time_entries/current`]: () => [200, running],
    [`GET ${TOGGL}me/time_entries?`]: () => [200, [running]],
    [`GET ${TOGGL}workspaces/7/projects`]: () => [402, {}],
  });
  const now = await callTool(env, token, fake.fetchImpl, 'get_running_timers');
  assert.match(now.data.problems[0], /Bureau could not be read/);
  const list = await callTool(env, token, fake.fetchImpl, 'list_time_entries', { start: '2026-12-07', end: '2026-12-13' });
  assert.match(list.data.problems[0], /^Toggl: .*limit/);
});

test('list_time_entries says so when a project has more entries than it reads', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Naam: { type: 'title' }, Datum: { type: 'date' }, Status: { type: 'select' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [200, { has_more: true, next_cursor: 'more', results: [] }],
  });
  const result = await callTool(env, token, fake.fetchImpl, 'list_time_entries', { start: '2026-12-07' });
  assert.equal(result.isError, false, result.text);
  assert.match(result.data.problems[0], /^Klant A: only the first 300 entries/);
});

test('start_timer and stop_timer work with Toggl Track', async () => {
  const { env, token } = await setup();
  await withToggl(env);
  const running = { id: 21, workspace_id: 7, project_id: 700, description: 'Overleg', start: '2026-12-08T09:00:00Z', duration: -1 };
  const fake = fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Naam: { type: 'title' }, Datum: { type: 'date' }, Status: { type: 'select' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [200, { results: [] }],
    [`GET ${TOGGL}me/time_entries/current`]: () => [200, running],
    [`GET ${TOGGL}workspaces/7/projects`]: () => [200, [{ id: 700, name: 'Website', client_id: 70, billable: true }]],
    [`POST ${TOGGL}workspaces/7/time_entries`]: (body) => [200, { id: 22, ...body }],
    [`PATCH ${TOGGL}workspaces/7/time_entries/21/stop`]: () => [200, { ...running, stop: '2026-12-08T09:07:00Z', duration: 420 }],
    [`PUT ${TOGGL}workspaces/7/time_entries/21`]: (body) => [200, { ...running, ...body }],
  });
  const list = await callTool(env, token, fake.fetchImpl, 'get_running_timers');
  assert.deepEqual(list.data.running.map((e) => [e.entry_id, e.project, e.running]), [['toggl:21', 'Bureau', true]]);

  const started = await callTool(env, token, fake.fetchImpl, 'start_timer', { project: 'Bureau', description: 'Mails' });
  assert.equal(started.isError, false, started.text);
  const body = fake.calls.find((c) => c.method === 'POST' && c.url.startsWith(TOGGL)).body;
  assert.deepEqual([body.project_id, body.billable, body.duration, body.description, body.created_with], [700, true, -1, 'Mails', 'Planner']);
  assert.ok(!fake.calls.some((c) => c.url.endsWith('/stop')), 'Toggl stops the same account\'s timer itself');
  const linked = await callTool(env, token, fake.fetchImpl, 'start_timer', { project: 'Bureau', task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa' });
  assert.equal(linked.isError, true);

  const stopped = await callTool(env, token, fake.fetchImpl, 'stop_timer');
  assert.equal(stopped.isError, false, stopped.text);
  assert.equal(stopped.data.stopped.running, false);
  assert.ok(fake.calls.some((c) => c.method === 'PATCH' && c.url.endsWith('/21/stop')));
  const at = await callTool(env, token, fake.fetchImpl, 'stop_timer', { entry_id: 'toggl:21', end: '2026-12-08T10:30' });
  assert.equal(at.isError, false, at.text);
  const put = fake.calls.find((c) => c.method === 'PUT').body;
  assert.deepEqual([put.stop, put.duration], ['2026-12-08T09:30:00Z', 1800]);
});

test('a Google task in a slot is read by its API id, from Google\'s link or the fallback link (2026-12-20)', () => {
  assert.equal(gtasksApiId('Xk7_qR2mVb9cT4Lw'), 'WGs3X3FSMm1WYjljVDRMdw');
  assert.equal(gtasksApiId('WGs3X3FSMm1WYjljVDRMdw'), 'WGs3X3FSMm1WYjljVDRMdw');
  const desc = 'Tijdslot van de Planner\n\nTaken:\n1. Bellen\nhttps://tasks.google.com/task/Xk7_qR2mVb9cT4Lw?sa=6';
  assert.deepEqual(parseSlot(desc).tasks, [{ task_id: 'gtasks:WGs3X3FSMm1WYjljVDRMdw', title: 'Bellen' }]);
});

const EV = `${CAL}calendars/me%40gmail.com/events/ev1`;
const updateWith = async (current, args) => {
  const { env, token } = await setup();
  const fake = fakeServices({ ...GOOGLE, [`GET ${EV}`]: () => [200, { id: 'ev1', ...current }], [`PATCH ${EV}`]: (body) => [200, { id: 'ev1', ...current, ...body }] });
  const result = await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'primary', event_id: 'ev1', ...args });
  return { result, sent: fake.calls.find((c) => c.method === 'PATCH')?.body };
};
const TIMED = { start: { dateTime: '2026-07-01T10:00:00+02:00' }, end: { dateTime: '2026-07-01T11:00:00+02:00' } };

test('update_event keeps the length of a moved all-day event and can switch between timed and all-day', async () => {
  const holiday = { start: { date: '2026-07-01' }, end: { date: '2026-07-15' } };
  const moved = await updateWith(holiday, { start: '2026-07-08' });
  assert.equal(moved.sent.start.date, '2026-07-08');
  assert.equal(moved.sent.end.date, '2026-07-22');
  const toDay = await updateWith(TIMED, { all_day: true, start: '2026-07-02' });
  assert.deepEqual(toDay.sent.start, { date: '2026-07-02', dateTime: null });
  assert.deepEqual(toDay.sent.end, { date: '2026-07-03', dateTime: null });
  const toTimed = await updateWith(holiday, { all_day: false, start: '2026-07-02T09:00' });
  assert.equal(toTimed.sent.start.date, null);
  assert.equal(toTimed.sent.end.dateTime, '2026-07-02T10:00:00+02:00');
});

test('update_event keeps the time of a timed event that only gets another day', async () => {
  const moved = await updateWith(TIMED, { start: '2026-07-03' });
  assert.equal(moved.sent.start.dateTime, '2026-07-03T10:00:00+02:00');
  assert.equal(moved.sent.end.dateTime, '2026-07-03T11:00:00+02:00');
  const winter = await updateWith(TIMED, { start: '2026-12-03' });
  assert.equal(winter.sent.start.dateTime, '2026-12-03T10:00:00+01:00');
  assert.equal(winter.sent.end.dateTime, '2026-12-03T11:00:00+01:00');
});

test('update_event never loses a description it only showed in part, nor a time slot\'s tasks', async () => {
  const long = 'x'.repeat(1500);
  const refused = await updateWith({ ...TIMED, description: long }, { description: 'short' });
  assert.equal(refused.result.isError, true);
  assert.equal(refused.sent, undefined);
  assert.equal((await updateWith({ ...TIMED, description: long }, { append_description: 'one more line' })).sent.description, `${long}\none more line`);
  assert.equal((await updateWith({ ...TIMED, description: long }, { description: 'short', replace_description: true })).sent.description, 'short');
  assert.equal((await updateWith({ ...TIMED, description: 'old' }, { description: 'new' })).sent.description, 'new');
  const slot = { ...TIMED, description: 'Tijdslot van de Planner\nProject: Klant A', extendedProperties: { private: { plannerProject: 'p1' } } };
  const slotted = await updateWith(slot, { append_description: 'hi' });
  assert.match(slotted.result.text, /time slot/);
  assert.equal(slotted.sent, undefined);
});

test('update_event leaves a calendar sync copy to the sync, but for its reminders, and says a slot moved alone (audit 2026-12-22, round 18)', async () => {
  const copy = { ...TIMED, summary: 'Meeting', description: 'Sync-11111: s@google.com' };
  for (const args of [{ append_description: 'Bring the contract' }, { description: '' }, { title: 'New' }, { location: 'Gent' }, { start: '2026-07-02T10:00' }]) {
    const { result, sent } = await updateWith(copy, args);
    assert.match(result.text, /copy made by calendar sync/);
    assert.equal(sent, undefined);
  }
  assert.ok((await updateWith(copy, { reminder_minutes: [10] })).sent.reminders);
  const slot = { ...TIMED, description: 'Tijdslot van de Planner\nProject: Klant A', extendedProperties: { private: { plannerProject: 'p1' } } };
  assert.match((await updateWith(slot, { start: '2026-07-02T10:00' })).result.data.note, /plan_task/);
});

test('a time without an offset is the person\'s own, also in a calendar with another zone; guests are mentioned', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}users/me/calendarList?`]: () => [200, { items: [{ id: 'ny@group', summary: 'NY', accessRole: 'writer', timeZone: 'America/New_York' }] }],
    [`POST ${CAL}calendars/ny%40group/events`]: (body) => [200, { id: 'n', ...body }],
  });
  await callTool(env, token, fake.fetchImpl, 'create_event', { calendar_id: 'ny@group', title: 'x', start: '2026-12-09T14:00' });
  assert.equal(fake.calls.find((c) => c.method === 'POST').body.start.dateTime, '2026-12-09T14:00:00+01:00');
  const guests = await updateWith({ ...TIMED, attendees: [{ email: 'a@b.c' }] }, { title: 'New' });
  assert.match(guests.result.data.note, /not notified/);
});

test('a choice or on/off value outside the schema is refused before anything is changed', async () => {
  const schema = { properties: { state: { type: 'string', enum: ['done', 'missed'] }, all_day: { type: 'boolean' }, n: { type: 'integer' } } };
  assert.match(wrongArgument(schema, { state: 'Done' }), /state must be one of: done, missed/);
  assert.match(wrongArgument(schema, { all_day: 'false' }), /true or false/);
  assert.equal(wrongArgument(schema, { state: null, n: '3', other: 1 }), null);
  const { env, token } = await setup();
  const fake = fakeServices(GOOGLE);
  const refused = await callTool(env, token, fake.fetchImpl, 'mark_routine', { routine: 'x', state: 'Missed' });
  assert.equal(refused.isError, true);
  assert.equal(fake.calls.length, 0);
});

test('list_events names a calendar it could not read and lists the others', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}users/me/calendarList?`]: () => [200, { items: calendarList()[1].items.map((c) => ({ ...c, selected: true })) }],
    [`GET ${CAL}calendars/me%40gmail.com/events?`]: () => [200, { items: [{ id: 'e1', summary: 'e1', start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' } }] }],
  });
  const both = await callTool(env, token, fake.fetchImpl, 'list_events', { start: '2026-12-08', calendar_ids: ['me@gmail.com', 'holidays'] });
  assert.equal(both.isError, false, both.text);
  assert.deepEqual(both.data.events.map((e) => e.title), ['e1']);
  assert.match(both.data.problems[0], /^Holidays could not be read.*404/);
  assert.equal((await callTool(env, token, fake.fetchImpl, 'list_events', { start: '2026-12-08', calendar_ids: ['holidays'] })).isError, true);
});

test('a day or time that does not exist is refused', () => {
  for (const bad of ['2026-02-30', '2026-13-01', '2026-02-30T10:00', '2026-12-08T25:00', '2026-12-08T10:75', '2026-02-30T10:00:00Z']) assert.throws(() => toMoment(bad, TZ), bad);
  assert.ok(toMoment('2028-02-29', TZ));
});

test('list_events and list_tasks read every page and say when something is missing', async () => {
  const { env, token } = await setup();
  const event = (id) => ({ id, summary: id, start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' } });
  const eventsWith = (last) => fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/me%40gmail.com/events?`]: (_, url) => {
      const page = Number(new URL(url).searchParams.get('pageToken') || 1);
      return [200, { items: [event(`e${page}`)], ...(page < last ? { nextPageToken: String(page + 1) } : {}) }];
    },
  });
  const all = await callTool(env, token, eventsWith(2).fetchImpl, 'list_events', { start: '2026-12-08' });
  assert.deepEqual(all.data.events.map((e) => e.title), ['e1', 'e2']);
  assert.equal(all.data.problems, undefined);
  const cut = await callTool(env, token, eventsWith(99).fetchImpl, 'list_events', { start: '2026-12-08' });
  assert.match(cut.data.problems[0], /not all events/);

  const tasks = fakeServices({
    ...GOOGLE,
    'GET https://www.googleapis.com/tasks/v1/lists/list1/tasks': (_, url) => (new URL(url).searchParams.get('pageToken') ? [200, { items: [{ id: 'b', title: 'B' }] }] : [200, { items: [{ id: 'a', title: 'A' }], nextPageToken: 'x' }]),
  });
  assert.equal((await callTool(env, token, tasks.fetchImpl, 'list_tasks', { project: 'Thuis' })).data.tasks.length, 2);
});

test('list_tasks with completed tasks asks Notion for open ones and those changed in the last 90 days', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    'GET https://api.notion.com/v1/databases/db-tasks': () => [200, { properties: { Naam: { type: 'title' }, Status: { type: 'status', status: { options: [{ id: 'o2', name: 'Klaar' }], groups: [{ name: 'Complete', option_ids: ['o2'] }] } } } }],
    'POST https://api.notion.com/v1/databases/db-tasks/query': () => [200, { results: [], has_more: false }],
  });
  await callTool(env, token, fake.fetchImpl, 'list_tasks', { project: 'Klant A', include_done: true });
  const { filter } = fake.calls.find((c) => c.url.endsWith('/query')).body;
  assert.equal(filter.or.length, 2);
  assert.equal(filter.or[1].and[0].last_edited_time.on_or_after.slice(0, 10), '2026-09-09');
});

test('a change made while another device saves is made again on top of that one', async () => {
  const { changeDoc } = await import('./mcptasks.js');
  const key = storageKey('1234', 'planning');
  const old = { updatedAt: 1, data: { plans: {} } };
  const newest = { updatedAt: 50, data: { plans: { first: { ps: '2026-12-09' } } } };
  let saved = null;
  const env = {
    SYNC: {},
    WRITER: {
      idFromName: (n) => n,
      get: () => ({
        fetch: async (_, init) => {
          const body = JSON.parse(init.body);
          const headers = { 'X-Planner-Writer': '2' };
          assert.equal(body.key, key);
          if (body.op === 'get') return Response.json({ value: JSON.stringify(old) }, { headers });
          if (body.base < newest.updatedAt) return Response.json(newest, { status: 409, headers });
          saved = body.data;
          return Response.json({ updatedAt: 60 }, { headers });
        },
      }),
    },
  };
  await changeDoc({ env, sub: '1234', now: NOW, forget() {} }, 'planning', (d) => { d.plans.second = { ps: '2026-12-10' }; }, Error);
  assert.deepEqual(Object.keys(saved.plans), ['first', 'second']);
});

test('update_event with only days keeps a timed event timed (audit 2026-12-22, round 9)', async () => {
  const times = async (args) => {
    const { sent, result } = await updateWith(TIMED, args);
    assert.equal(result.isError, false, result.text);
    return [sent.start.dateTime, sent.end.dateTime];
  };
  assert.deepEqual(await times({ start: '2026-07-03', end: '2026-07-03' }), ['2026-07-03T10:00:00+02:00', '2026-07-03T11:00:00+02:00']);
  assert.deepEqual(await times({ end: '2026-07-02' }), ['2026-07-01T10:00:00+02:00', '2026-07-02T11:00:00+02:00']);
  assert.deepEqual(await times({ start: '2026-07-03T14:00', end: '2026-07-03' }), ['2026-07-03T14:00:00+02:00', '2026-07-03T15:00:00+02:00']);
  const day = await updateWith(TIMED, { start: '2026-07-03', end: '2026-07-04', all_day: true });
  assert.deepEqual([day.sent.start.date, day.sent.end.date], ['2026-07-03', '2026-07-05']);
});

test('one timer in a time database that two projects share is one timer', async () => {
  const { env, token } = await setup();
  const shared = { ...SETTINGS, projects: [...SETTINGS.projects, { ...SETTINGS.projects[0], id: 'p9', name: 'Klant B' }] };
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 1, data: shared }));
  const stopped = await callTool(env, token, timeServices([runningPage]).fetchImpl, 'stop_timer', { description: 'Mails', end: '2026-12-08T10:31' });
  assert.equal(stopped.isError, false, stopped.text);
});

test('a write that got no answer in time says it may have been made', async () => {
  const { env, token } = await setup();
  const fake = fakeServices(GOOGLE);
  const slow = async (url, init) => {
    if (String(url).includes('/events')) throw Object.assign(new Error('timeout'), { name: 'TimeoutError' });
    return fake.fetchImpl(url, init);
  };
  const made = await callTool(env, token, slow, 'create_event', { calendar_id: 'work@group', title: 'x', start: '2026-12-09T14:00' });
  assert.match(made.text, /may or may not have been made/);
});

test('a write whose answer is lost, or cut off, never says to just try again (audit 2026-12-22, round 10)', async () => {
  const { env, token } = await setup();
  const f = fakeServices({ ...GOOGLE });
  const lost = async (url, init) => {
    if (init?.method === 'POST') throw new Error('Network connection lost.');
    return f.fetchImpl(url, init);
  };
  const made = await callTool(env, token, lost, 'create_event', { title: 'X', start: '2026-12-09T14:00' });
  assert.match(made.text, /may or may not have been made/);
});

test('an event whose answer was cut off is not written over as if it were empty', async () => {
  const { env, token } = await setup();
  const f = fakeServices({ ...GOOGLE, [`PATCH ${CAL}calendars/me%40gmail.com/events/e1`]: (body) => [200, { id: 'e1', ...body }] });
  const cut = async (url, init = {}) => {
    if (!String(url).endsWith('/events/e1') || (init.method || 'GET') !== 'GET') return f.fetchImpl(url, init);
    return new Response('{"id":"e1","descr', { status: 200 });
  };
  const r = await callTool(env, token, cut, 'update_event', { calendar_id: 'me@gmail.com', event_id: 'e1', append_description: 'extra' });
  assert.equal(r.isError, true);
  assert.equal(f.calls.filter((c) => c.method === 'PATCH').length, 0);
});

/** A project whose tasks are a ClickUp space, in an account with two ClickUp workspaces. */
async function clickUpSpace(teamAnswers) {
  const { env, token } = await setup();
  const settings = { projects: [{ id: 'p1', name: 'Klant A', sources: [{ type: 'clickup', level: 'space', id: 'sp1', title: 'Space' }] }] };
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  await env.SYNC.put(tokenKey('1234', 'clickup'), await seal(JSON.stringify({ access_token: 'cu-token' }), SECRET));
  const fake = fakeServices({
    'GET https://api.clickup.com/api/v2/user': () => [200, { user: { id: 1, timezone: TZ } }],
    'GET https://api.clickup.com/api/v2/team/t1/task': teamAnswers.t1,
    'GET https://api.clickup.com/api/v2/team/t2/task': teamAnswers.t2,
    'GET https://api.clickup.com/api/v2/team': () => [200, { teams: [{ id: 't1' }, { id: 't2' }] }],
  });
  return callTool(env, token, fake.fetchImpl, 'list_tasks');
}

test('list_tasks says so when the ClickUp workspace of a space could not be read', async () => {
  const wrong = () => [404, { err: 'Space not found' }];
  const task = () => [200, { tasks: [{ id: 'c1', name: 'Bellen', status: { status: 'open', type: 'open' } }], last_page: true }];
  // The workspace that has the space fails; the other one doesn't know the space.
  for (const status of [500, 429]) {
    const failed = await clickUpSpace({ t1: () => [status, { err: 'boom' }], t2: wrong });
    assert.deepEqual(failed.data.tasks, []);
    assert.match(failed.data.problems[0], new RegExp(`Klant A \\(Space\\): ClickUp answered ${status}`));
    const last = await clickUpSpace({ t1: wrong, t2: () => [status, { err: 'boom' }] });
    assert.match(last.data.problems[0], new RegExp(`ClickUp answered ${status}`));
  }
  // No workspace knows the space.
  const nowhere = await clickUpSpace({ t1: wrong, t2: wrong });
  assert.match(nowhere.data.problems[0], /ClickUp answered 404/);
  // A workspace that doesn't know the space is no problem when another has it.
  const fine = await clickUpSpace({ t1: wrong, t2: task });
  assert.deepEqual(fine.data.tasks.map((t) => t.title), ['Bellen']);
  assert.equal(fine.data.problems, undefined);
  // "Open tasks only": a status of ClickUp's group "done" comes along in the answer and is left out.
  const done = { id: 'c2', name: 'Klaar', status: { status: 'klaar', type: 'done' } };
  const open = await clickUpSpace({ t1: wrong, t2: () => [200, { tasks: [...task()[1].tasks, done], last_page: true }] });
  assert.deepEqual(open.data.tasks.map((t) => t.title), ['Bellen']);
});

test('two projects that share one time database list each entry once', async () => {
  const { env, token } = await setup();
  const settings = structuredClone(SETTINGS);
  settings.projects.push({ id: 'p9', name: 'Klant B', sources: [], time: { ...settings.projects[0].time } });
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  const fake = fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Naam: { type: 'title' }, Datum: { type: 'date' }, Status: { type: 'select' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [
      200,
      { results: [{ id: 'e-1', properties: { Naam: { title: [{ plain_text: 'Mails' }] }, Datum: { date: { start: '2026-12-07T09:00:00+01:00', end: '2026-12-07T10:00:00+01:00' } }, Status: { select: { name: 'Klaar' } } } }] },
    ],
  });
  const result = await callTool(env, token, fake.fetchImpl, 'list_time_entries', { start: '2026-12-07' });
  assert.deepEqual(result.data.entries.map((e) => [e.entry_id, e.project]), [['e-1', 'Klant A']]);
  assert.deepEqual(result.data.totals.map((t) => [t.project, t.minutes]), [['Klant A', 60]]);
  assert.equal(fake.calls.filter((c) => c.url.endsWith('/query')).length, 1);
  assert.match(result.data.problems[0], /^Klant B: shares its time database with Klant A/);
  // Asked for the second project alone, the entries are its own.
  const own = await callTool(env, token, fake.fetchImpl, 'list_time_entries', { start: '2026-12-07', project: 'Klant B' });
  assert.deepEqual(own.data.entries.map((e) => e.project), ['Klant B']);
});

test('a day without an end runs to the start of the next day, also when the clock changes', async () => {
  // 25 October 2026 has 25 hours in Brussels, 29 March 23.
  assert.equal(dayLater(Date.parse('2026-10-24T22:00:00Z'), TZ), Date.parse('2026-10-25T23:00:00Z'));
  assert.equal(dayLater(Date.parse('2026-03-28T23:00:00Z'), TZ), Date.parse('2026-03-29T22:00:00Z'));
  assert.equal(dayLater(Date.parse('2026-12-08T13:30:00Z'), TZ), Date.parse('2026-12-09T13:30:00Z'));
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/`]: () => [200, { items: [] }],
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Naam: { type: 'title' }, Datum: { type: 'date' }, Status: { type: 'select' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [200, { results: [] }],
  });
  await callTool(env, token, fake.fetchImpl, 'list_events', { start: '2026-10-25' });
  const asked = new URL(fake.calls.find((c) => c.url.includes('/events?')).url).searchParams;
  assert.deepEqual([asked.get('timeMin'), asked.get('timeMax')].map((t) => Date.parse(t)), [Date.parse('2026-10-24T22:00:00Z'), Date.parse('2026-10-25T23:00:00Z')]);
  await callTool(env, token, fake.fetchImpl, 'list_time_entries', { start: '2026-10-25' });
  const query = fake.calls.find((c) => c.url.endsWith('db-time/query')).body.filter.and;
  assert.deepEqual(query.map((f) => Object.values(f.date)[0]), ['2026-10-25T00:00:00+02:00', '2026-10-26T00:00:00+01:00']);
});

test('update_event makes an all-day event timed over the same days', async () => {
  const one = await updateWith({ id: 'e1', summary: 'A', start: { date: '2026-12-24' }, end: { date: '2026-12-25' } }, { all_day: false });
  assert.equal(one.result.isError, false, one.result.text);
  assert.deepEqual([one.sent.start.dateTime, one.sent.end.dateTime], ['2026-12-24T00:00:00+01:00', '2026-12-25T00:00:00+01:00']);
  assert.equal(one.sent.start.date, null);
  const three = await updateWith({ id: 'e1', summary: 'M', start: { date: '2026-12-24' }, end: { date: '2026-12-27' } }, { all_day: false });
  assert.deepEqual([three.sent.start.dateTime, three.sent.end.dateTime], ['2026-12-24T00:00:00+01:00', '2026-12-27T00:00:00+01:00']);
  // An all-day event that stays all-day keeps its last day.
  const kept = await updateWith({ id: 'e1', summary: 'M', start: { date: '2026-12-24' }, end: { date: '2026-12-27' } }, { all_day: true });
  assert.deepEqual([kept.sent.start.date, kept.sent.end.date], ['2026-12-24', '2026-12-27']);
});

test('a date title from Time Tracker is no description: stop_timer still asks for one', async () => {
  const cfg = { title: 'Naam', date: 'Datum', descriptionRequired: true };
  const page = (title, start) => ({ properties: { Naam: { title: [{ plain_text: title }] }, Datum: { date: { start } } } });
  for (const title of ['23/12/2026', '12/23/2026', '2026-12-23']) {
    assert.match(stopProblem(cfg, page(title, '2026-12-23T00:30:00+01:00'), undefined, TZ), /needs a description/);
    // Notion can give the moment in another offset than the person's.
    assert.match(stopProblem(cfg, page(title, '2026-12-22T23:30:00.000Z'), undefined, TZ), /needs a description/);
  }
  assert.equal(stopProblem(cfg, page('23/12/2026', '2026-12-23T09:00:00+01:00'), 'Mails', TZ), null);
  assert.equal(stopProblem(cfg, page('Mails', '2026-12-23T09:00:00+01:00'), undefined, TZ), null);
  assert.equal(stopProblem(cfg, page('01/01/2026', '2026-12-23T09:00:00+01:00'), undefined, TZ), null, 'another day is a real description');

  const { env, token } = await setup();
  const settings = structuredClone(SETTINGS);
  settings.projects[0].time.descriptionRequired = true;
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  const dated = { ...runningPage, properties: { ...runningPage.properties, Naam: { title: [{ plain_text: '08/12/2026' }] } } };
  const fake = timeServices([dated]);
  const running = await callTool(env, token, fake.fetchImpl, 'get_running_timers');
  assert.equal(running.data.running[0].description, '');
  const stopped = await callTool(env, token, fake.fetchImpl, 'stop_timer');
  assert.equal(stopped.isError, true);
  assert.match(stopped.text, /needs a description/);
  assert.ok(!fake.calls.some((c) => c.method === 'PATCH'));
});

test('plan_task says the date is set when only Planner\'s own note of it could not be saved', async () => {
  const { env, token } = await setup();
  await env.SYNC.put(storageKey('1234', 'planning'), JSON.stringify({ updatedAt: 1, data: { plans: {}, meetings: { 'notion:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa': { cal: 'me@gmail.com', ev: 'm1' } } } }));
  const put = env.SYNC.put;
  env.SYNC.put = async (key, value, options) => {
    if (key === storageKey('1234', 'planning')) throw new Error('KV PUT failed: 429');
    return put(key, value, options);
  };
  const fake = taskServices();
  const planned = await callTool(env, token, fake.fetchImpl, 'plan_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', date: '2026-12-10' });
  assert.equal(planned.isError, false, planned.text);
  assert.equal(planned.data.planned.planning.start, '2026-12-10');
  assert.match(planned.data.note, /date is set/);
  assert.equal(fake.calls.filter((c) => c.method === 'PATCH').length, 1);

  // A plan that Planner keeps itself was not made when it can't be saved.
  const settings = structuredClone(SETTINGS);
  settings.projects[0].sources[0] = { type: 'notion', db: 'db-tasks', title: 'Taken', manual: true, planning: null, deadline: 'Deadline' };
  await put.call(env.SYNC, storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  const own = await callTool(env, token, taskServices().fetchImpl, 'plan_task', { task_id: 'notion:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa', date: '2026-12-12' });
  assert.equal(own.isError, true);
});

test("a timed event made all-day lands on the person's own days (audit 2026-12-23)", async () => {
  const late = { id: 'e1', summary: 'A', start: { dateTime: '2026-12-09T23:30:00Z' }, end: { dateTime: '2026-12-10T00:30:00Z' } };
  const days = (b) => [b.start.date, b.end.date];
  assert.deepEqual(days((await updateWith(late, { all_day: true })).sent), ['2026-12-10', '2026-12-11'], '00:30 to 01:30 in Brussels');
  const midnight = { ...late, start: { dateTime: '2026-12-10T20:00:00+01:00' }, end: { dateTime: '2026-12-11T00:00:00+01:00' } };
  assert.deepEqual(days((await updateWith(midnight, { all_day: true })).sent), ['2026-12-10', '2026-12-11'], 'an end at midnight is no extra day');
  const trip = { ...late, start: { dateTime: '2026-12-10T20:00:00+01:00' }, end: { dateTime: '2026-12-12T10:00:00+01:00' } };
  assert.deepEqual(days((await updateWith(trip, { all_day: true, start: '2026-12-20' })).sent), ['2026-12-20', '2026-12-23'], 'moved it keeps its days');
  assert.deepEqual(days((await updateWith(trip, { all_day: true, end: '2026-12-11' })).sent), ['2026-12-10', '2026-12-12']);
});

test("another person's running timer in a shared database is neither shown nor stopped (audit 2026-12-23)", async () => {
  const { env, token } = await setup();
  const settings = structuredClone(SETTINGS);
  settings.projects[0].time.extraProps = [{ propName: 'Wie', type: 'people', defaultValue: 'aaaa-1' }];
  await env.SYNC.put(storageKey('1234', 'settings'), JSON.stringify({ updatedAt: 2, data: settings }));
  const entry = (id, who) => ({ id, properties: { Naam: { title: [] }, Datum: { date: { start: '2026-12-08T09:00:00Z' } }, Status: { status: { name: 'Loopt' } }, Wie: { people: [{ id: who }] } } });
  const fake = fakeServices({
    ...GOOGLE,
    'GET https://api.notion.com/v1/databases/db-time': () => [200, { properties: { Status: { type: 'status' } } }],
    'POST https://api.notion.com/v1/databases/db-time/query': () => [200, { results: [entry('theirs', 'bbbb2'), entry('mine', 'aaaa1')] }],
  });
  const running = await callTool(env, token, fake.fetchImpl, 'get_running_timers');
  assert.deepEqual(running.data.running.map((e) => e.entry_id), ['mine']);
  // Nor does it count as this person's time (audit 2026-12-29).
  const list = await callTool(env, token, fake.fetchImpl, 'list_time_entries', { start: '2026-12-08' });
  assert.deepEqual(list.data.entries.map((e) => e.entry_id ?? e.id), ['mine']);
});

test('respond_to_invite answers an invitation whose other guests are hidden, not an event of your own', async () => {
  const { env, token } = await setup();
  const event = { id: 'm1', summary: 'Overleg', guestsCanSeeOtherGuests: false, start: { dateTime: '2026-12-09T10:00:00+01:00' }, end: { dateTime: '2026-12-09T11:00:00+01:00' }, organizer: { email: 'x@y.be' }, attendees: [{ email: 'me@gmail.com', self: true, responseStatus: 'needsAction' }] };
  const services = (e) => fakeServices({ ...GOOGLE, [`GET ${CAL}calendars/me%40gmail.com/events/m1`]: () => [200, e], [`PATCH ${CAL}calendars/me%40gmail.com/events/m1`]: (body) => [200, { ...e, ...body }] });
  const fake = services(event);
  const args = { calendar_id: 'me@gmail.com', event_id: 'm1', response: 'yes' };
  const result = await callTool(env, token, fake.fetchImpl, 'respond_to_invite', args);
  assert.equal(result.isError, false, result.text);
  assert.deepEqual(fake.calls.find((c) => c.method === 'PATCH').body.attendees.map((a) => a.responseStatus), ['accepted']);
  const mine = services({ ...event, organizer: { email: 'me@gmail.com', self: true } });
  assert.equal((await callTool(env, token, mine.fetchImpl, 'respond_to_invite', args)).isError, true);
});

test('access taken away at Google ends for Claude too, also while the sealed token still counts', async () => {
  const { env } = await setup();
  const ask = async (g, tokeninfo) => {
    const token = await sealMcp({ t: 'access', sub: '1234', g, exp: NOW + 3600000 }, SECRET);
    return (await rpc(env, token, async () => tokeninfo(), 'tools/list')).status;
  };
  assert.equal(await ask('g-revoked', () => new Response('{"error":"invalid_token"}', { status: 400 })), 401);
  assert.equal(await ask('g-other', () => new Response(JSON.stringify({ azp: 'gid', sub: '99' }))), 401);
  // Google has trouble: no reason to sign in again.
  assert.equal(await ask('g-down', () => new Response('', { status: 503 })), 502);
  assert.equal(await ask('g-fine', () => new Response(JSON.stringify({ azp: 'gid', sub: '1234' }))), 200);
});

test('update_event: another day with a new end time keeps the old start time', async () => {
  const { sent } = await updateWith(TIMED, { start: '2026-07-03', end: '2026-07-03T12:00' });
  assert.deepEqual([Date.parse(sent.start.dateTime), Date.parse(sent.end.dateTime)], [Date.parse('2026-07-03T10:00:00+02:00'), Date.parse('2026-07-03T12:00:00+02:00')]);
});
