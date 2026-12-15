import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { sealMcp } from './mcpauth.js';
import { storageKey } from './sync.js';
import { seal, tokenKey } from './tokens.js';
import { clickUpDue, eventTimes, notionPageId, offsetIso, roundEntry, sortTasks, stopProblem, stoppedStatus, toMoment, calendarShown, notionFields } from './mcptools.js';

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
      color: '#D50000',
      sources: [{ type: 'notion', db: 'db-tasks', title: 'Taken', manual: true, planning: 'Gepland', deadline: 'Deadline' }],
      time: { db: 'db-time', title: 'Naam', date: 'Datum', status: 'Status', running: 'Loopt', done: 'Klaar', taskRelation: 'Taak', roundingMinutes: 15, descriptionRequired: false, extraProps: [{ propName: 'Soort', type: 'select', defaultValue: 'Werk' }] },
    },
    { id: 'p2', name: 'Thuis', sources: [{ type: 'gtasks', id: 'list1', title: 'Mijn taken' }], time: null, slotCal: 'work@group', slotFree: true, color: '#33B679', routineMinutes: 30 },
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
  const init = await rpc(env, token, fetch, 'initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 't', version: '1' } });
  assert.equal(init.body.result.protocolVersion, '2025-06-18');
  assert.ok(init.body.result.capabilities.tools);
  const unknown = await rpc(env, token, fetch, 'initialize', { protocolVersion: '1999-01-01' });
  assert.equal(unknown.body.result.protocolVersion, '2025-11-25');
  const discover = await rpc(env, token, fetch, 'server/discover');
  assert.ok(discover.body.result.supportedVersions.includes('2026-07-28'));
  const list = await rpc(env, token, fetch, 'tools/list');
  const names = list.body.result.tools.map((t) => t.name);
  assert.deepEqual(names, ['list_calendars', 'list_events', 'create_event', 'update_event', 'delete_event', 'list_projects', 'list_tasks', 'get_running_timers', 'start_timer', 'stop_timer', 'list_routines', 'mark_routine', 'plan_routine', 'restock_routine', 'routine_history']);
  for (const tool of list.body.result.tools) {
    assert.equal(tool.inputSchema.type, 'object');
    assert.equal(tool.run, undefined);
  }
  assert.equal(list.body.result.tools.find((t) => t.name === 'delete_event').annotations.destructiveHint, true);
  const note = await handleRequest(new Request(`${ORIGIN}/mcp`, { method: 'POST', body: JSON.stringify({ jsonrpc: '2.0', method: 'notifications/initialized' }), headers: { Authorization: `Bearer ${token}` } }), env, fetch, { now: NOW });
  assert.equal(note.status, 202);
  const missing = await rpc(env, token, fetch, 'resources/list');
  assert.equal(missing.body.error.code, -32601);
  const getStream = await handleRequest(new Request(`${ORIGIN}/mcp`, { headers: { Authorization: `Bearer ${token}` } }), env);
  assert.equal(getStream.status, 405);
});

test('an expired MCP token is refused with 401', async () => {
  const { env } = await setup();
  const old = await sealMcp({ t: 'access', sub: '1234', g: 'g', exp: NOW - 1 }, SECRET);
  const response = await rpc(env, old, fetch, 'tools/list');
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

  assert.equal(sent.extendedProperties, undefined, 'without a project no block');
  assert.equal(sent.transparency, undefined);
  const untitled = await callTool(env, token, fake.fetchImpl, 'create_event', { start: '2026-12-09T14:00' });
  assert.match(untitled.text, /title is missing/);

  const readOnly = await callTool(env, token, fake.fetchImpl, 'create_event', { title: 'x', start: '2026-12-09', calendar_id: 'holidays' });
  assert.equal(readOnly.isError, true);
  const unknown = await callTool(env, token, fake.fetchImpl, 'delete_event', { calendar_id: 'nope', event_id: 'ev1' });
  assert.match(unknown.text, /no calendar/);
});

test('an event with a project is a block: create_event and update_event write it as the apps do', async () => {
  const { env, token } = await setup();
  const fake = fakeServices({
    ...GOOGLE,
    [`POST ${CAL}calendars/`]: (body) => [200, { id: 'new', ...body }],
    [`GET ${CAL}calendars/me%40gmail.com/events/plain`]: () => [200, { id: 'plain', summary: 'Overleg', start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' } }],
    [`GET ${CAL}calendars/me%40gmail.com/events/block`]: () => [200, { id: 'block', summary: 'Werk', colorId: '11', extendedProperties: { private: { plannerProject: 'p1', plannerAutoColor: '11' } }, start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' } }],
    [`GET ${CAL}calendars/me%40gmail.com/events/own`]: () => [200, { id: 'own', summary: 'Eigen', colorId: '3', start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' } }],
    [`PATCH ${CAL}calendars/me%40gmail.com/events/`]: (body, url) => [200, { id: url.split('/').pop(), summary: 'x', start: { dateTime: '2026-12-08T10:00:00+01:00' }, end: { dateTime: '2026-12-08T11:00:00+01:00' }, ...body }],
  });

  // No calendar given: the project's calendar, its busy/free, its colour and the slot description.
  const home = await callTool(env, token, fake.fetchImpl, 'create_event', { project: 'thuis', start: '2026-12-09T14:00' });
  assert.equal(home.isError, false, home.text);
  const first = fake.calls.find((c) => c.method === 'POST');
  assert.ok(first.url.startsWith(`${CAL}calendars/work%40group/events`));
  assert.equal(first.body.summary, 'Thuis', 'the project name without a title');
  assert.equal(first.body.transparency, 'transparent');
  assert.equal(first.body.description, 'Tijdslot van de Planner\nProject: Thuis\n');
  assert.equal(first.body.colorId, '2');
  assert.deepEqual(first.body.extendedProperties, { private: { plannerProject: 'p2', plannerAutoColor: '2' } });
  assert.deepEqual([home.data.created.project, home.data.created.project_id, home.data.created.block], ['Thuis', 'p2', true]);

  // A calendar and a description given: both stay; busy as the project says.
  await callTool(env, token, fake.fetchImpl, 'create_event', { title: 'Offerte', project: 'p1', calendar_id: 'me@gmail.com', description: 'Bellen', start: '2026-12-09T09:00' });
  const second = fake.calls.filter((c) => c.method === 'POST')[1];
  assert.ok(second.url.startsWith(`${CAL}calendars/me%40gmail.com/events`));
  assert.deepEqual([second.body.summary, second.body.description, second.body.transparency, second.body.colorId], ['Offerte', 'Bellen', 'opaque', '11']);
  assert.equal(second.body.extendedProperties.private.plannerProject, 'p1');

  const unknown = await callTool(env, token, fake.fetchImpl, 'create_event', { project: 'Nergens', start: '2026-12-09T09:00' });
  assert.match(unknown.text, /no project "Nergens"/);

  // update_event: the project and its colour; busy/free and the calendar stay.
  const made = await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'me@gmail.com', event_id: 'plain', project: 'Klant A' });
  assert.equal(made.isError, false, made.text);
  const patches = () => fake.calls.filter((c) => c.method === 'PATCH');
  assert.deepEqual(patches()[0].body, { colorId: '11', extendedProperties: { private: { plannerProject: 'p1', plannerAutoColor: '11' } } });
  assert.equal(made.data.updated.block, true);

  const off = await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'me@gmail.com', event_id: 'block', project: '' });
  assert.deepEqual(patches()[1].body, { colorId: null, extendedProperties: { private: { plannerProject: '', plannerAutoColor: '' } } });
  assert.equal(off.data.updated.project, undefined);
  assert.equal(off.data.updated.block, undefined);

  await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'me@gmail.com', event_id: 'own', project: 'Klant A' });
  assert.deepEqual(patches()[2].body, { extendedProperties: { private: { plannerProject: 'p1' } } }, 'a colour of its own stays');

  const same = await callTool(env, token, fake.fetchImpl, 'update_event', { calendar_id: 'me@gmail.com', event_id: 'block', project: 'Klant A' });
  assert.equal(same.isError, false, 'already a block of that project: nothing to write');
  assert.equal(patches().length, 3);
});

test('list_events gives each event its project and whether it is a block', async () => {
  const { env, token } = await setup();
  const at = (h) => ({ start: { dateTime: `2026-12-08T${h}:00:00+01:00` }, end: { dateTime: `2026-12-08T${h}:30:00+01:00` } });
  const fake = fakeServices({
    ...GOOGLE,
    [`GET ${CAL}calendars/me%40gmail.com/events?`]: () => [
      200,
      {
        items: [
          { id: 'a', summary: 'Offerte', ...at('09'), extendedProperties: { private: { plannerProject: 'p1' } } },
          { id: 'b', summary: 'Lunch', ...at('12') },
          { id: 'c', summary: 'Focus', eventType: 'focusTime', ...at('14'), extendedProperties: { private: { plannerProject: 'p1' } } },
          { id: 'd', summary: 'Pil', ...at('15'), extendedProperties: { private: { plannerRoutine: 'r1' } } },
          { id: 'e', summary: 'Weg', ...at('16'), extendedProperties: { private: { plannerProject: 'gone' } } },
        ],
      },
    ],
    // An older time slot without the property: recognised by its description.
    [`GET ${CAL}calendars/work%40group/events?`]: () => [200, { items: [{ id: 's', summary: 'Iets', description: 'Tijdslot van de Planner\nProject: Thuis\n', ...at('10') }] }],
  });
  const events = await callTool(env, token, fake.fetchImpl, 'list_events', { start: '2026-12-08', calendar_ids: ['me@gmail.com', 'work@group'] });
  assert.equal(events.isError, false, events.text);
  assert.deepEqual(events.data.events.map((e) => [e.title, e.project ?? null, e.block ?? false]), [
    ['Offerte', 'Klant A', true],
    ['Iets', 'Thuis', true],
    ['Lunch', null, false],
    ['Focus', 'Klant A', false],
    ['Pil', null, false],
    ['Weg', null, false],
  ]);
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
  // Every project, also one without task sources or time tracking ("Oud").
  assert.deepEqual(projects.data.projects.map((p) => [p.name, p.time_tracking, p.time_slot_calendar_id, p.time_slots, p.routine_minutes, p.sources.length]), [
    ['Klant A', 'notion', 'planner@group', 'busy', 15, 1],
    ['Thuis', null, 'work@group', 'free', 30, 1],
    ['Oud', null, null, 'busy', 15, 0],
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
