import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleRequest } from './index.js';
import { bufferMs, clearCopies, copyInWindow, copyOf, forgetCalsync, isDue, patchFor, planJob, runAccount, runKey, scheduledCalsync, seal, stateKey, unseal } from './calsync.js';
import { storageKey } from './sync.js';

const TAG = 'Sync-123:';
const timed = (id, start, end, extra = {}) => ({
  id: `src-${id}`,
  iCalUID: `${id}@google.com`,
  summary: `Event ${id}`,
  start: { dateTime: start },
  end: { dateTime: end },
  ...extra,
});
const full = { syncMode: 'full', skipFreeEvents: true };

test('a copy keeps the title, carries the label and gets the buffers', () => {
  const copy = copyOf(timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z', { description: 'notes', location: 'Room' }), { ...full, bufferBeforeH: 0, bufferBeforeM: 15, bufferAfterH: 1, color: 5 }, TAG);
  assert.equal(copy.summary, 'Event a');
  assert.equal(copy.description, 'Sync-123: a@google.com\n\nnotes');
  assert.equal(copy.location, 'Room');
  assert.equal(copy.start.dateTime, '2026-12-01T08:45:00.000Z');
  assert.equal(copy.end.dateTime, '2026-12-01T11:00:00.000Z');
  assert.equal(copy.colorId, '5');
  assert.equal(copy.visibility, 'default');
});

test('private mode locks the copy and never colours it; custom mode masks', () => {
  const source = timed('b', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z', { description: 'secret', location: 'Home' });
  const priv = copyOf(source, { syncMode: 'private', color: 3, visibilityOverride: 'public' }, TAG);
  assert.equal(priv.visibility, 'private');
  assert.equal(priv.colorId, undefined);
  const custom = copyOf(source, { syncMode: 'custom', titleMode: 'replace', titleContent: 'Bezet', stripDescription: true, stripLocation: true, transparencyOverride: 'free' }, TAG);
  assert.equal(custom.summary, 'Bezet');
  assert.equal(custom.description, 'Sync-123: b@google.com');
  assert.equal(custom.location, '');
  assert.equal(custom.transparency, 'transparent');
  const prefix = copyOf(source, { syncMode: 'custom', titleMode: 'prefix', titleContent: 'W: ' }, TAG);
  assert.equal(prefix.summary, 'W: Event b');
});

test('all-day events keep their dates and get no buffers', () => {
  const copy = copyOf({ iCalUID: 'd@x', start: { date: '2026-12-02' }, end: { date: '2026-12-03' } }, { ...full, bufferBeforeH: 2 }, TAG);
  assert.deepEqual(copy.start, { date: '2026-12-02' });
  assert.deepEqual(copy.end, { date: '2026-12-03' });
});

test('buffers ignore empty and negative input', () => {
  assert.equal(bufferMs('', -3), 0);
  assert.equal(bufferMs('1', '30'), 90 * 60 * 1000);
});

test('the plan creates new copies, patches changed ones, removes leftovers and doubles', () => {
  const a = timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z');
  const b = timed('b', '2026-12-01T11:00:00Z', '2026-12-01T12:00:00Z');
  const freeOne = timed('f', '2026-12-01T13:00:00Z', '2026-12-01T14:00:00Z', { transparency: 'transparent' });
  const loop = timed('l', '2026-12-01T15:00:00Z', '2026-12-01T16:00:00Z', { description: 'Sync-123: other' });
  const copyA = { id: 'd1', ...copyOf(a, full, TAG) };
  const staleB = { id: 'd2', ...copyOf(b, full, TAG), summary: 'Old title' };
  const doubleB = { id: 'd3', ...copyOf(b, full, TAG) };
  const orphan = { id: 'd4', ...copyOf(timed('gone', '2026-12-01T17:00:00Z', '2026-12-01T18:00:00Z'), full, TAG) };
  const foreign = { id: 'd5', summary: 'Mine', description: 'not synced', start: a.start, end: a.end };
  const created = timed('n', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z');
  const plan = planJob({ SYNC_TAG: TAG }, [copyA, staleB, doubleB, orphan, foreign], [{ config: full, events: [a, b, freeOne, loop, created], ok: true }]);
  assert.equal(plan.create.length, 1);
  assert.equal(plan.create[0].summary, 'Event n');
  assert.deepEqual(plan.patch, [{ id: 'd2', body: { summary: 'Event b' } }]);
  assert.deepEqual(plan.remove.sort(), ['d3', 'd4']);
});

test('a declined meeting, a birthday and a working location are not copied, and a copy of one goes (audit 2026-12-23, round 4)', () => {
  const at = (id, over) => timed(id, '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z', over);
  const mine = { ...full, id: 'me@example.com' };
  const declined = at('d', { attendees: [{ email: 'boss@example.com', responseStatus: 'accepted' }, { email: 'me@example.com', self: true, responseStatus: 'declined' }] });
  // Another account's calendar: Google marks nobody as `self` there.
  const shared = at('s', { attendees: [{ email: 'Me@Example.com', responseStatus: 'declined' }] });
  const others = at('o', { attendees: [{ email: 'boss@example.com', responseStatus: 'declined' }, { email: 'me@example.com', self: true, responseStatus: 'accepted' }] });
  const events = [declined, shared, others, at('b', { eventType: 'birthday' }), at('w', { eventType: 'workingLocation' })];
  const copy = { id: 'c1', ...copyOf(declined, mine, TAG) };
  const plan = planJob({ SYNC_TAG: TAG }, [copy], [{ config: mine, events, ok: true }]);
  assert.deepEqual(plan.create.map((x) => x.summary), ['Event o']);
  assert.deepEqual(plan.remove, ['c1']);
  // Declined in one calendar, accepted in the other: that one's copy.
  const both = planJob({ SYNC_TAG: TAG }, [], [{ config: mine, events: [declined], ok: true }, { config: { ...full, id: 'two@example.com' }, events: [at('d')], ok: true }]);
  assert.equal(both.create.length, 1);
});

test('an event that only mentions the label further on is no copy: never changed or removed', () => {
  const pasted = { ...timed('own', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z', { description: 'Agenda\n\nSync-123: gone@google.com' }), id: 'mine' };
  assert.deepEqual(planJob({ SYNC_TAG: TAG }, [pasted], [{ config: full, events: [], ok: true }]).remove, []);
  const html = { ...pasted, description: '<p>Sync-123: gone@google.com<br>more</p>' };
  assert.deepEqual(planJob({ SYNC_TAG: TAG }, [html], [{ config: full, events: [], ok: true }]).remove, ['mine']);
});

test('a meeting that is in two source calendars is copied once', () => {
  const shared = timed('s', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z');
  const sources = [
    { config: full, events: [shared], ok: true },
    { config: full, events: [shared], ok: true },
  ];
  const first = planJob({ SYNC_TAG: TAG }, [], sources);
  assert.equal(first.create.length, 1);
  // Next run: the one copy is kept, nothing is created or removed again.
  const copy = { id: 'd1', ...copyOf(shared, full, TAG) };
  assert.deepEqual(planJob({ SYNC_TAG: TAG }, [copy], sources), { create: [], patch: [], remove: [] });
});

test('nothing is removed when a source could not be read', () => {
  const orphan = { id: 'd4', ...copyOf(timed('gone', '2026-12-01T17:00:00Z', '2026-12-01T18:00:00Z'), full, TAG) };
  const plan = planJob({ SYNC_TAG: TAG }, [orphan], [{ config: full, events: [], ok: false }]);
  assert.deepEqual(plan.remove, []);
});

test('an unchanged copy needs no patch', () => {
  const a = timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z');
  const wanted = copyOf(a, full, TAG);
  assert.equal(patchFor({ ...wanted, start: { dateTime: '2026-12-01T10:00:00+01:00' }, end: { dateTime: '2026-12-01T11:00:00+01:00' } }, wanted), null);
});

test('a run is due after its frequency, right away when the last one stopped early, never when off', () => {
  const now = Date.parse('2026-12-01T12:00:00Z');
  const state = { rt: 'x', lastRun: now - 14 * 60 * 1000 };
  assert.equal(isDue({ frequency: 15 }, state, now), true);
  assert.equal(isDue({ frequency: 30 }, state, now), false);
  assert.equal(isDue({ frequency: 60 }, { ...state, result: { incomplete: true } }, now), true);
  assert.equal(isDue({ frequency: 1440 }, { ...state, result: { error: 'service_error' } }, state.lastRun + 31 * 60000), true, 'a failed daily run is tried again soon');
  assert.equal(isDue({ frequency: 1440 }, { ...state, result: { error: 'service_error' } }, state.lastRun + 15 * 60000), false);
  assert.equal(isDue({ frequency: 0 }, state, now), false);
  assert.equal(isDue({ frequency: 15 }, { lastRun: 0 }, now), false);
});

test('the refresh token is sealed and only opens with the same secret', async () => {
  const sealed = await seal('refresh-1', 'secret-a');
  assert.notEqual(sealed.includes('refresh-1'), true);
  assert.equal(await unseal(sealed, 'secret-a'), 'refresh-1');
  assert.equal(await unseal(sealed, 'secret-b'), null);
});

/** `zones`: a calendar's time zone as hours ahead of UTC with its name, UTC when left out. */
function fakeGoogle(calendars, zones = {}) {
  const calls = [];
  const fetchImpl = async (input, init = {}) => {
    const url = new URL(String(input));
    calls.push(`${init.method || 'GET'} ${url.pathname}${url.search}`);
    if (url.hostname === 'oauth2.googleapis.com' && url.pathname === '/tokeninfo') {
      const token = url.searchParams.get('access_token');
      return token.startsWith('good-') ? Response.json({ azp: 'gid', aud: 'gid', sub: token.slice(5) }) : new Response('{}', { status: 400 });
    }
    if (url.hostname === 'oauth2.googleapis.com' && url.pathname === '/token') {
      const form = new URLSearchParams(init.body);
      return form.get('refresh_token') === 'rt-1' ? Response.json({ access_token: 'good-1', expires_in: 3600 }) : Response.json({ error: 'invalid_grant' }, { status: 400 });
    }
    const m = /^\/calendar\/v3\/calendars\/([^/]+)\/events(?:\/([^/]+))?$/.exec(url.pathname);
    const cal = calendars[decodeURIComponent(m[1])];
    if (!cal) return new Response('{}', { status: 404 });
    if (!m[2] && (init.method || 'GET') === 'GET') {
      // Like Google: events that end after timeMin and start before timeMax (all-day ones in the calendar's zone).
      const [hours, timeZone] = zones[decodeURIComponent(m[1])] || [0, 'UTC'];
      const ms = (edge) => (edge.dateTime ? Date.parse(edge.dateTime) : Date.parse(`${edge.date}T00:00:00Z`) - hours * 3600000);
      const [min, max] = [Date.parse(url.searchParams.get('timeMin')), Date.parse(url.searchParams.get('timeMax'))];
      return Response.json({ timeZone, items: cal.filter((event) => ms(event.end) > min && ms(event.start) < max) });
    }
    if (!m[2] && init.method === 'POST') {
      const body = JSON.parse(init.body);
      cal.push({ id: `new${cal.length}`, ...body });
      return Response.json(body);
    }
    const idx = cal.findIndex((e) => e.id === decodeURIComponent(m[2]));
    if (init.method === 'DELETE') {
      cal.splice(idx, 1);
      return new Response(null, { status: 204 });
    }
    Object.assign(cal[idx], JSON.parse(init.body));
    return Response.json(cal[idx]);
  };
  return { calls, fetchImpl };
}

const settings = { frequency: 15, jobs: [{ DESTINATION_CALENDAR_ID: 'dest', SYNC_DAYS: 30, SYNC_TAG: TAG, SOURCES: [{ id: 'work', ...full }] }] };
const NOW = Date.parse('2026-12-01T08:00:00Z');

test('a run copies, never mails guests and is idempotent', async () => {
  const google = fakeGoogle({ dest: [], work: [timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z'), timed('b', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z')] });
  const first = await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual({ created: first.created, updated: first.updated, deleted: first.deleted, ok: first.ok }, { created: 2, updated: 0, deleted: 0, ok: true });
  assert.ok(google.calls.filter((c) => c.startsWith('POST')).every((c) => c.includes('sendUpdates=none')));
  const second = await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual({ created: second.created, updated: second.updated, deleted: second.deleted }, { created: 0, updated: 0, deleted: 0 });
});

test('a run that hits the budget stops early and the next one finishes the job', async () => {
  const work = Array.from({ length: 8 }, (_, i) => timed(`e${i}`, `2026-12-0${(i % 5) + 1}T09:0${i}:00Z`, `2026-12-0${(i % 5) + 1}T10:00:00Z`));
  const google = fakeGoogle({ dest: [], work });
  const first = await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW, budget: 6 });
  assert.equal(first.incomplete, true);
  assert.equal(first.created, 3);
  const second = await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW, budget: 20 });
  assert.equal(second.incomplete, false);
  assert.equal(second.created, 5);
});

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
    async list({ prefix }) {
      return { keys: [...map.keys()].filter((k) => k.startsWith(prefix)).map((name) => ({ name })), list_complete: true };
    },
  };
}

/** What the server keeps of account `sub`: the token and the last run, each under its own key. */
const kept = (e, sub) => ({ ...JSON.parse(e.SYNC.map.get(stateKey(sub)) || '{}'), ...JSON.parse(e.SYNC.map.get(runKey(sub)) || '{}') });
const env = () => ({ SYNC: memoryKv(), STATE_SECRET: 's'.repeat(40), GOOGLE_CLIENT_ID: 'gid', GOOGLE_CLIENT_SECRET: 'gs' });
const call = (path, method, token, body) =>
  new Request(`https://planner.example.dev${path}`, {
    method,
    headers: token ? { Authorization: `Bearer ${token}` } : {},
    body: body === undefined ? undefined : JSON.stringify(body),
  });

test('turning the sync on keeps an encrypted token, the cron runs it, turning it off wipes it', async () => {
  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
  const google = fakeGoogle({ dest: [], work: [timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z')] });

  assert.equal((await handleRequest(call('/calsync/token', 'PUT', 'good-1', { refresh_token: 'nope' }), e, google.fetchImpl)).status, 400);
  assert.equal((await handleRequest(call('/calsync/token', 'PUT', 'good-1', { refresh_token: 'rt-1' }), e, google.fetchImpl)).status, 200);
  assert.equal(e.SYNC.map.get(stateKey('1')).includes('rt-1'), false);

  assert.deepEqual(await scheduledCalsync(e, google.fetchImpl, NOW), { ran: 1 });
  const status = await (await handleRequest(call('/calsync/status', 'GET', 'good-1'), e, google.fetchImpl)).json();
  assert.equal(status.enabled, true);
  assert.equal(status.result.created, 1);
  assert.deepEqual(await scheduledCalsync(e, google.fetchImpl, NOW + 60 * 1000), { ran: 0 });

  assert.equal((await handleRequest(call('/calsync/token', 'DELETE', 'good-1'), e, google.fetchImpl)).status, 200);
  assert.equal(e.SYNC.map.has(stateKey('1')), false);
});

test('a manual run and clearing work with the caller token; clearing only removes copies', async () => {
  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
  // The endpoints run at the real time, so these events lie just ahead of it.
  const [start, end] = [new Date(Date.now() + 3600 * 1000).toISOString(), new Date(Date.now() + 7200 * 1000).toISOString()];
  const cals = { dest: [{ id: 'mine', summary: 'Own', description: 'x', start: { dateTime: start }, end: { dateTime: end } }], work: [timed('a', start, end)] };
  const google = fakeGoogle(cals);
  const run = await (await handleRequest(call('/calsync/run', 'POST', 'good-1'), e, google.fetchImpl)).json();
  assert.equal(run.created, 1);
  assert.equal((await handleRequest(call('/calsync/clear', 'POST', 'good-1', { calendarId: 'other' }), e, google.fetchImpl)).status, 404);
  const cleared = await (await handleRequest(call('/calsync/clear', 'POST', 'good-1', { calendarId: 'dest' }), e, google.fetchImpl)).json();
  assert.deepEqual(cleared, { deleted: 1, more: false });
  assert.deepEqual(cals.dest.map((ev) => ev.id), ['mine']);
});

test('calsync refuses missing tokens and unknown routes', async () => {
  const e = env();
  const google = fakeGoogle({});
  assert.equal((await handleRequest(call('/calsync/status', 'GET'), e, google.fetchImpl)).status, 401);
  assert.equal((await handleRequest(call('/calsync/run', 'GET', 'good-1'), e, google.fetchImpl)).status, 405);
  assert.equal((await handleRequest(call('/calsync/other', 'GET', 'good-1'), e, google.fetchImpl)).status, 404);
});

test('a revoked sign-in stops the schedule and asks to turn it on again', async () => {
  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
  e.SYNC.map.set(stateKey('1'), JSON.stringify({ rt: await seal('revoked', e.STATE_SECRET) }));
  await scheduledCalsync(e, fakeGoogle({}).fetchImpl, NOW);
  const state = kept(e, '1');
  assert.equal(state.rt, undefined);
  assert.equal(state.result.error, 'reauth');
});

test('a copy that still runs because of its buffer is kept after its source ended', async () => {
  const buffered = { frequency: 15, jobs: [{ DESTINATION_CALENDAR_ID: 'dest', SYNC_DAYS: 30, SYNC_TAG: TAG, SOURCES: [{ id: 'work', ...full, bufferBeforeM: 30, bufferAfterM: 30 }, { id: 'home', ...full }] }] };
  const cals = {
    dest: [],
    // Ended 10 minutes ago, its copy runs 20 minutes more; and one that ended before its buffer.
    work: [timed('a', '2026-12-01T07:00:00Z', '2026-12-01T07:50:00Z'), timed('old', '2026-12-01T06:00:00Z', '2026-12-01T07:20:00Z')],
    // No buffer on this source: an event that ended is not copied again.
    home: [timed('h', '2026-12-01T07:00:00Z', '2026-12-01T07:50:00Z'), { id: 'day', iCalUID: 'day@google.com', summary: 'Yesterday', start: { date: '2026-11-30' }, end: { date: '2026-12-01' } }],
  };
  const google = fakeGoogle(cals);
  const first = await runAccount(buffered, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual([first.created, first.deleted], [1, 0]);
  assert.equal(cals.dest[0].end.dateTime, '2026-12-01T08:20:00.000Z');
  const second = await runAccount(buffered, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual([second.created, second.updated, second.deleted], [0, 0, 0]);
  assert.equal(cals.dest.length, 1);
  // Once the copy itself is over, nothing is created or removed for it any more.
  const later = await runAccount(buffered, 'good-1', google.fetchImpl, { now: NOW + 30 * 60 * 1000 });
  assert.deepEqual([later.created, later.deleted], [0, 0]);
});

test('the window of a copy follows the buffers; all-day events follow the calendar\'s time zone', () => {
  const min = NOW;
  const max = NOW + 24 * 60 * 60 * 1000;
  const ended = timed('a', '2026-12-01T07:00:00Z', '2026-12-01T07:50:00Z');
  assert.equal(copyInWindow(ended, {}, min, max), false);
  assert.equal(copyInWindow(ended, { bufferAfterM: 30 }, min, max), true);
  assert.equal(copyInWindow(ended, { bufferAfterM: 10 }, min, max), false);
  const next = timed('b', '2026-12-02T08:20:00Z', '2026-12-02T09:00:00Z');
  assert.equal(copyInWindow(next, {}, min, max), false);
  assert.equal(copyInWindow(next, { bufferBeforeM: 30 }, min, max), true);
  // 08:00 UTC on 1 December is still 30 November in Honolulu and already 1 December in Brussels.
  const yesterday = { start: { date: '2026-11-30' }, end: { date: '2026-12-01' } };
  assert.equal(copyInWindow(yesterday, { bufferAfterH: 5 }, min, max, 'Europe/Brussels'), false);
  assert.equal(copyInWindow(yesterday, {}, min, max, 'Pacific/Honolulu'), true);
  assert.equal(copyInWindow(yesterday, {}, min, max, 'Not/AZone'), false);
  assert.equal(copyInWindow({ start: { date: '2026-12-03' }, end: { date: '2026-12-04' } }, {}, min, max, 'Europe/Brussels'), false);
  assert.equal(copyInWindow({ start: { date: '2026-12-02' }, end: { date: '2026-12-03' } }, {}, min, max, 'Europe/Brussels'), true);
});

test('copies of events whose id has other characters than letters are recognised, not made again', async () => {
  const ids = ['040000008200E00074C5B7101A82E00800000000A0/B1+c==', '{6F9619FF-8B86-D011-B42D-00C04FC964FF}', 'urn:uuid:1234', 'a_b.c-d@google.com'];
  const work = ids.map((uid, i) => ({ ...timed(`x${i}`, '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z', { description: 'own notes' }), iCalUID: uid }));
  const cals = { dest: [], work };
  const google = fakeGoogle(cals);
  const first = await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW });
  assert.equal(first.created, ids.length);
  const second = await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual([second.created, second.updated, second.deleted], [0, 0, 0]);
  assert.deepEqual(cals.dest.map((event) => event.description), ids.map((uid) => `${TAG} ${uid}\n\nown notes`));

  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
  const cleared = await (await handleRequest(call('/calsync/clear', 'POST', 'good-1', { calendarId: 'dest' }), e, google.fetchImpl)).json();
  assert.equal(cleared.deleted, ids.length);
});

test('turning the sync off during a run does not bring the token back', async () => {
  for (const start of ['cron', 'manual']) {
    const e = env();
    e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
    const google = fakeGoogle({ dest: [], work: [timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z')] });
    assert.equal((await handleRequest(call('/calsync/token', 'PUT', 'good-1', { refresh_token: 'rt-1' }), e, google.fetchImpl)).status, 200);
    // The owner turns it off while the run is reading the calendars.
    const during = async (input, init = {}) => {
      if (String(input).includes('/events')) e.SYNC.map.delete(stateKey('1'));
      return google.fetchImpl(input, init);
    };
    if (start === 'cron') assert.deepEqual(await scheduledCalsync(e, during, NOW), { ran: 1 });
    else assert.equal((await handleRequest(call('/calsync/run', 'POST', 'good-1'), e, during)).status, 200);
    const state = kept(e, '1');
    assert.equal(state.rt, undefined, start);
    assert.equal(state.result.ok, true);
    assert.equal((await (await handleRequest(call('/calsync/status', 'GET', 'good-1'), e, google.fetchImpl)).json()).enabled, false);
  }
});

test('deleting your data during a run leaves nothing of the run behind', async () => {
  for (const start of ['cron', 'manual', 'broken']) {
    const e = env();
    e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
    const google = fakeGoogle({ dest: [], work: [timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z')] });
    assert.equal((await handleRequest(call('/calsync/token', 'PUT', 'good-1', { refresh_token: 'rt-1' }), e, google.fetchImpl)).status, 200);
    let forgot = false;
    const during = async (input, init = {}) => {
      if (!forgot && String(input).includes('/events')) {
        forgot = true;
        await forgetCalsync(e, '1');
      }
      if (start === 'broken' && String(input).includes('/events')) throw new Error('network');
      return google.fetchImpl(input, init);
    };
    if (start === 'manual') assert.equal((await handleRequest(call('/calsync/run', 'POST', 'good-1'), e, during)).status, 200);
    else await scheduledCalsync(e, during, NOW);
    assert.equal(forgot, true);
    assert.deepEqual([...e.SYNC.map.keys()].filter((k) => k.startsWith('cs:')), [], start);
  }
});

test('a token that was replaced during a run is kept, and trouble at Google keeps the sync on', async () => {
  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
  const revoked = await seal('revoked', e.STATE_SECRET);
  e.SYNC.map.set(stateKey('1'), JSON.stringify({ rt: revoked }));
  const google = fakeGoogle({});
  // Signed in again on another device just as Google refuses the old token.
  const replaced = async (input, init = {}) => {
    const response = await google.fetchImpl(input, init);
    if (String(input) === 'https://oauth2.googleapis.com/token') e.SYNC.map.set(stateKey('1'), JSON.stringify({ rt: 'new-sealed-token' }));
    return response;
  };
  await scheduledCalsync(e, replaced, NOW);
  assert.equal(JSON.parse(e.SYNC.map.get(stateKey('1'))).rt, 'new-sealed-token');

  for (const status of [429, 401, 503]) {
    e.SYNC.map.set(stateKey('1'), JSON.stringify({ rt: revoked }));
    await scheduledCalsync(e, async () => Response.json({ error: 'nope' }, { status }), NOW);
    const state = kept(e, '1');
    assert.equal(state.rt, revoked, String(status));
    assert.equal(state.result.error, 'service_error');
  }
});

test('the cron records a run that broke and carries on', async () => {
  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
  e.SYNC.map.set(stateKey('1'), JSON.stringify({ rt: await seal('refresh', e.STATE_SECRET) }));
  const broken = async (input) => {
    if (String(input) === 'https://oauth2.googleapis.com/token') return Response.json({ access_token: 'at', expires_in: 3600 });
    throw new Error('network down');
  };
  assert.deepEqual(await scheduledCalsync(e, broken, NOW), { ran: 0 });
  const state = kept(e, '1');
  assert.deepEqual(state.result, { ok: false, error: 'service_error' });
  assert.ok(state.rt);
});

test('two jobs into one calendar with one label keep each other\'s copies', async () => {
  const jobs = { jobs: [{ DESTINATION_CALENDAR_ID: 'dest', SYNC_DAYS: 30, SYNC_TAG: TAG, SOURCES: [{ id: 'work', ...full }] }, { DESTINATION_CALENDAR_ID: 'dest', SYNC_DAYS: 2, SYNC_TAG: TAG, SOURCES: [{ id: 'home', ...full }] }] };
  const cals = {
    dest: [],
    work: [timed('w', '2026-12-10T09:00:00Z', '2026-12-10T10:00:00Z')],
    // The second job looks two days ahead: its event of the 10th is left out.
    home: [timed('h', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z'), timed('late', '2026-12-10T12:00:00Z', '2026-12-10T13:00:00Z')],
  };
  const google = fakeGoogle(cals);
  const first = await runAccount(jobs, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual([first.created, first.deleted], [2, 0]);
  const second = await runAccount(jobs, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual([second.created, second.updated, second.deleted], [0, 0, 0]);
  assert.deepEqual(cals.dest.map((event) => event.summary).sort(), ['Event h', 'Event w']);
});

const job = (from, to, tag, extra = {}) => ({ DESTINATION_CALENDAR_ID: to, SYNC_DAYS: 30, SYNC_TAG: tag, SOURCES: [].concat(from).map((id) => ({ id, ...full, ...extra })) });
/** Google gives every new event an iCalUID of its own. */
const withUids = (google) => async (input, init) => {
  const body = init && init.method === 'POST' && String(input).includes('/events') ? { ...JSON.parse(init.body), iCalUID: `made-${Math.random()}@google.com` } : null;
  return google.fetchImpl(input, body ? { ...init, body: JSON.stringify(body) } : init);
};

test('a sync in both directions copies each event once and cleans up the doubles of before', async () => {
  const jobs = { jobs: [job('a', 'b', 'Sync-111:'), job('b', 'a', 'Sync-222:')] };
  const cals = { a: [timed('a1', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z')], b: [timed('b1', '2026-12-03T09:00:00Z', '2026-12-03T10:00:00Z')] };
  // A double an earlier version made: the copy of the copy, back in its own calendar.
  cals.a.push(timed('double', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z', { summary: 'Event a1', description: 'Sync-222: copy-of-a1@google.com' }));
  const fetchImpl = withUids(fakeGoogle(cals));
  for (let run = 0; run < 3; run += 1) await runAccount(jobs, 'good-1', fetchImpl, { now: NOW });
  assert.deepEqual(cals.a.map((event) => event.summary).sort(), ['Event a1', 'Event b1']);
  assert.deepEqual(cals.b.map((event) => event.summary).sort(), ['Event a1', 'Event b1']);
});

test('a source that becomes a whole-day event takes its copy along, and back (audit 2026-12-22, round 18)', async () => {
  const cals = { a: [timed('a1', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z')], b: [] };
  const google = withUids(fakeGoogle(cals));
  // Google merges start and end into what the event has, and refuses one with both a day and a time.
  const fetchImpl = async (input, init = {}) => {
    if (init.method !== 'PATCH') return google(input, init);
    const body = JSON.parse(init.body);
    for (const k of ['start', 'end']) {
      if (!body[k]) continue;
      body[k] = Object.fromEntries(Object.entries({ ...cals.b[0][k], ...body[k] }).filter(([, v]) => v !== null));
      if (body[k].date && body[k].dateTime) return Response.json({}, { status: 400 });
    }
    return google(input, { ...init, body: JSON.stringify(body) });
  };
  const jobs = { jobs: [job('a', 'b', 'Sync-111:')] };
  await runAccount(jobs, 'good-1', fetchImpl, { now: NOW });
  Object.assign(cals.a[0], { start: { date: '2026-12-03' }, end: { date: '2026-12-04' } });
  assert.equal((await runAccount(jobs, 'good-1', fetchImpl, { now: NOW })).failed, 0);
  assert.equal(cals.b[0].start.date, '2026-12-03');
  Object.assign(cals.a[0], { start: { dateTime: '2026-12-02T09:00:00Z' }, end: { dateTime: '2026-12-02T10:00:00Z' } });
  assert.equal((await runAccount(jobs, 'good-1', fetchImpl, { now: NOW })).failed, 0);
  assert.equal(cals.b.length, 1);
  assert.ok(cals.b[0].start.dateTime);
});

test('an event that just ended does not come back from a copy that runs on longer (audit 2026-12-22, round 18)', async () => {
  const cals = { a: [timed('e', '2026-12-01T07:00:00Z', '2026-12-01T09:00:00Z')], c: [], b: [] };
  const into = job(['a', 'c'], 'b', 'Sync-111:');
  for (const one of into.SOURCES) one.bufferAfterM = 30;
  const jobs = { jobs: [into, job('b', 'a', 'Sync-222:')] };
  const fetchImpl = withUids(fakeGoogle(cals));
  for (let run = 0; run < 10; run += 1) await runAccount(jobs, 'good-1', fetchImpl, { now: NOW + run * 15 * 60000 });
  assert.equal(cals.a.length, 1);
});

test('a circle of three calendars does not keep copying, and a copy still goes on to a calendar it does not come from', async () => {
  const circle = { jobs: [job('a', 'b', 'Sync-111:', { syncMode: 'private' }), job('b', 'c', 'Sync-222:', { syncMode: 'custom', stripDescription: true }), job('c', 'a', 'Sync-333:')] };
  const cals = { a: [timed('a1', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z')], b: [], c: [] };
  const fetchImpl = withUids(fakeGoogle(cals));
  for (let run = 0; run < 4; run += 1) await runAccount(circle, 'good-1', fetchImpl, { now: NOW });
  // Where a copy started can't be told in a circle, so it goes one step and no further.
  assert.deepEqual([cals.a.length, cals.b.length, cals.c.length], [1, 1, 0]);

  // Work and home into b, and b back to work: work gets home's event, not its own again.
  const chain = { jobs: [job(['work', 'home'], 'b', 'Sync-111:'), job('b', 'work', 'Sync-222:')] };
  const two = { work: [timed('w', '2026-12-02T09:00:00Z', '2026-12-02T10:00:00Z')], home: [timed('h', '2026-12-03T09:00:00Z', '2026-12-03T10:00:00Z')], b: [] };
  const chained = withUids(fakeGoogle(two));
  for (let run = 0; run < 3; run += 1) await runAccount(chain, 'good-1', chained, { now: NOW });
  assert.deepEqual(two.work.map((event) => event.summary).sort(), ['Event h', 'Event w']);
  assert.deepEqual(two.b.map((event) => event.summary).sort(), ['Event h', 'Event w']);
});

test('a network error at one account\'s sign-in does not stop the accounts after it', async () => {
  const e = env();
  for (const sub of ['1', '2']) {
    e.SYNC.map.set(storageKey(sub, 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
    e.SYNC.map.set(stateKey(sub), JSON.stringify({ rt: await seal(sub === '1' ? 'broken' : 'rt-1', e.STATE_SECRET) }));
  }
  const google = fakeGoogle({ dest: [], work: [] });
  const fetchImpl = async (input, init = {}) => {
    if (String(init.body || '').includes('broken')) throw new Error('network down');
    return google.fetchImpl(input, init);
  };
  assert.deepEqual(await scheduledCalsync(e, fetchImpl, NOW), { ran: 1 });
  const first = kept(e, '1');
  assert.deepEqual(first.result, { ok: false, error: 'service_error' });
  assert.ok(first.rt, 'the sign-in stays');
});

test('an all-day copy is made once and not removed when the calendars are in different time zones', async () => {
  const brussels = [1, 'Europe/Brussels'];
  for (const [zones, name] of [[{ dest: brussels }, 'source in UTC'], [{ work: brussels }, 'destination in UTC']]) {
    const cals = { dest: [], work: [{ id: 'day', iCalUID: 'day@google.com', summary: 'Day off', start: { date: '2026-12-01' }, end: { date: '2026-12-02' } }] };
    const google = fakeGoogle(cals, zones);
    // Every quarter from the evening before the day to the morning after it.
    for (let at = Date.parse('2026-11-30T21:00:00Z'); at <= Date.parse('2026-12-02T05:00:00Z'); at += 15 * 60 * 1000) await runAccount(settings, 'good-1', google.fetchImpl, { now: at });
    assert.equal(cals.dest.length, 1, name);
  }
});

test('turning the sync off during a run wipes the token, also when KV still shows the old value', async () => {
  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
  const google = fakeGoogle({ dest: [], work: [] });
  await handleRequest(call('/calsync/token', 'PUT', 'good-1', { refresh_token: 'rt-1' }), e, google.fetchImpl);
  const old = e.SYNC.map.get(stateKey('1'));
  // The run is in another part of the world: it reads the token from before for a while.
  const far = { ...e, SYNC: { ...e.SYNC, get: async (key, type) => (key === stateKey('1') ? (type === 'json' ? JSON.parse(old) : old) : e.SYNC.get(key, type)) } };
  const during = async (input, init = {}) => {
    if (String(input).includes('/events')) await handleRequest(call('/calsync/token', 'DELETE', 'good-1'), e, google.fetchImpl);
    return google.fetchImpl(input, init);
  };
  await scheduledCalsync(far, during, NOW);
  assert.equal(e.SYNC.map.has(stateKey('1')), false);
  assert.equal([...e.SYNC.map.values()].some((v) => v.includes('"rt"')), false);
});

test('a moved event keeps its copy, a series and a second new time do not mix (audit 2026-12-22, round 17)', () => {
  const job = { SYNC_TAG: TAG, DESTINATION_CALENDAR_ID: 'dest' };
  const at = (uid, hour) => ({ ...timed(uid, `2026-12-23T${hour}:00:00Z`, `2026-12-23T${hour}:30:00Z`), iCalUID: uid });
  const copy = (id, uid, hour) => ({ id, ...copyOf(at(uid, hour), { id: 'src' }, TAG) });
  const plan = (dest, events, ok = true) => planJob(job, dest, [{ config: { id: 'src' }, events, ok }]);
  const moved = plan([copy('c1', 'm', '09')], [at('m', '14')]);
  assert.deepEqual([moved.create, moved.remove], [[], []]);
  assert.equal(moved.patch[0].id, 'c1');
  assert.equal(Date.parse(moved.patch[0].body.start.dateTime), Date.parse('2026-12-23T14:00:00Z'));
  // Two occurrences moved: which copy is which isn't known, so they are made again.
  const both = plan([copy('c1', 's', '09'), copy('c2', 's', '10')], [at('s', '14'), at('s', '15')]);
  assert.deepEqual([both.create.length, both.remove, both.patch], [2, ['c1', 'c2'], []]);
  // One of them moved: that one goes along, the other is untouched.
  const one = plan([copy('c1', 's', '09'), copy('c2', 's', '10')], [at('s', '10'), at('s', '15')]);
  assert.deepEqual([one.create.length, one.remove, one.patch.map((x) => x.id)], [0, [], ['c1']]);
  // A cancelled occurrence and another one that just came into the window: not the same (round 19).
  const occurrence = (hour, first) => ({ ...at('s', hour), recurringEventId: 's', originalStartTime: { dateTime: `2026-12-23T${first}:00:00Z` } });
  const cancelled = plan([copy('c1', 's', '09'), copy('c2', 's', '10')], [occurrence('10', '10'), occurrence('15', '15')]);
  assert.deepEqual([cancelled.create.length, cancelled.remove, cancelled.patch], [1, ['c1'], []]);
  const shifted = plan([copy('c1', 's', '09'), copy('c2', 's', '10')], [occurrence('10', '10'), occurrence('15', '09')]);
  assert.deepEqual([shifted.create, shifted.remove, shifted.patch.map((x) => x.id)], [[], [], ['c1']]);
  // With a buffer the copy starts earlier than the occurrence did.
  const wide = { id: 'src', bufferBeforeM: 15 };
  const buffered = planJob(job, [{ id: 'c1', ...copyOf(at('s', '09'), wide, TAG) }], [{ config: wide, events: [occurrence('15', '09')], ok: true }]);
  assert.deepEqual([buffered.create, buffered.remove, buffered.patch.map((x) => x.id)], [[], [], ['c1']]);
  // A source that couldn't be read: nothing is taken for moved.
  const partly = planJob(job, [copy('c1', 'm', '09')], [{ config: { id: 'src' }, events: [at('m', '14')], ok: true }, { config: { id: 'b' }, events: [], ok: false }]);
  assert.deepEqual([partly.create.length, partly.remove, partly.patch], [1, [], []]);
});

test('turning the sync on again after a refused sign-in forgets that answer and runs at the next tick', async () => {
  const e = env();
  e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: { ...settings, frequency: 1440 } } }));
  e.SYNC.map.set(stateKey('1'), JSON.stringify({ rt: await seal('revoked', e.STATE_SECRET) }));
  const google = fakeGoogle({ dest: [], work: [] });
  await scheduledCalsync(e, google.fetchImpl, NOW);
  await handleRequest(call('/calsync/token', 'PUT', 'good-1', { refresh_token: 'rt-1' }), e, google.fetchImpl);
  const status = await (await handleRequest(call('/calsync/status', 'GET', 'good-1'), e, google.fetchImpl)).json();
  assert.deepEqual(status, { enabled: true, lastRun: null, result: null });
  assert.deepEqual(await scheduledCalsync(e, google.fetchImpl, NOW + 60000), { ran: 1 });
});

test('a budget too small for every account goes to the one waiting longest', async () => {
  const e = { ...env(), CALSYNC_BUDGET: '6' };
  const google = fakeGoogle({ dest: [], work: [] });
  for (const sub of ['1', '2', '3']) {
    e.SYNC.map.set(storageKey(sub, 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
    e.SYNC.map.set(stateKey(sub), JSON.stringify({ rt: await seal('rt-1', e.STATE_SECRET) }));
  }
  for (let i = 0; i < 3; i += 1) assert.deepEqual(await scheduledCalsync(e, google.fetchImpl, NOW + i * 15 * 60000), { ran: 1 });
  for (const sub of ['1', '2', '3']) assert.ok(kept(e, sub).lastRun, sub);
});

test('an account that turns the sync off during another one\'s run is left alone', async () => {
  const e = env();
  const google = fakeGoogle({ dest: [], work: [] });
  for (const sub of ['1', '2']) {
    e.SYNC.map.set(storageKey(sub, 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
    e.SYNC.map.set(stateKey(sub), JSON.stringify({ rt: await seal('rt-1', e.STATE_SECRET) }));
  }
  const fetchImpl = (input, init) => {
    e.SYNC.map.delete(stateKey('2'));
    return google.fetchImpl(input, init);
  };
  assert.deepEqual(await scheduledCalsync(e, fetchImpl, NOW), { ran: 1 });
  assert.ok(![...e.SYNC.map.keys()].some((k) => k.startsWith('cs:') && k.endsWith(':2')), [...e.SYNC.map.keys()].join());
});

test('clearing lists a series once and says so when Google refuses to remove a copy', async () => {
  const [start, end] = [new Date(Date.now() + 3600 * 1000).toISOString(), new Date(Date.now() + 7200 * 1000).toISOString()];
  const cals = { dest: ['a', 'b'].map((id) => ({ id, description: `${TAG} ${id}@google.com`, start: { dateTime: start }, end: { dateTime: end } })) };
  const google = fakeGoogle(cals);
  let refuse = ['b'];
  const fetchImpl = (input, init = {}) => (init.method === 'DELETE' && refuse.some((id) => String(input).includes(`/events/${id}?`)) ? Promise.resolve(new Response('{}', { status: 403 })) : google.fetchImpl(input, init));
  assert.deepEqual(await clearCopies(settings, 'dest', 'good-1', fetchImpl), { status: 200, body: { deleted: 1, more: true } });
  assert.ok(google.calls.some((c) => c.startsWith('GET') && c.includes('singleEvents=false')));
  assert.equal((await clearCopies(settings, 'dest', 'good-1', fetchImpl)).status, 502);
  refuse = [];
  assert.deepEqual(await clearCopies(settings, 'dest', 'good-1', fetchImpl), { status: 200, body: { deleted: 1, more: false } });
});

test('a calendar that takes no copies does not use up the calls of the next job (audit 2026-12-23, round 1)', async () => {
  const work = Array.from({ length: 20 }, (_, i) => timed(`e${i}`, `2026-12-0${(i % 5) + 1}T09:0${i % 10}:00Z`, `2026-12-0${(i % 5) + 1}T10:00:00Z`));
  const google = fakeGoogle({ shut: [], dest: [], work });
  const job = settings.jobs[0];
  const two = { ...settings, jobs: [{ ...job, DESTINATION_CALENDAR_ID: 'shut', SYNC_TAG: 'Sync-other' }, job] };
  const shut = async (url, init) => (init?.method === 'POST' && String(url).includes('/shut/') ? Response.json({ error: { message: 'forbidden' } }, { status: 403 }) : google.fetchImpl(url, init));
  const run = await runAccount(two, 'good-1', shut, { now: NOW, budget: 30 });
  assert.deepEqual([run.created, run.failed, run.ok, run.incomplete], [20, 3, false, false]);
});

test('a copy that is over moves along when its event is made longer or moved to later', async () => {
  const at = (h) => `2026-12-01T${h}:00:00.000Z`;
  for (const [start, end] of [[at('06'), at('10')], ['2026-12-02T06:00:00.000Z', '2026-12-02T07:00:00.000Z']]) {
    const meeting = timed('m', at('06'), at('07'));
    const cals = { dest: [], work: [meeting] };
    const google = fakeGoogle(cals);
    await runAccount(settings, 'good-1', google.fetchImpl, { now: Date.parse(at('05')) });
    const [copy] = cals.dest;
    Object.assign(meeting, { start: { dateTime: start }, end: { dateTime: end } });
    const run = await runAccount(settings, 'good-1', google.fetchImpl, { now: Date.parse(at('08')) });
    assert.deepEqual([run.created, run.updated, run.deleted], [0, 1, 0]);
    assert.deepEqual(cals.dest.map((e) => [e.id, Date.parse(e.start.dateTime), Date.parse(e.end.dateTime)]), [[copy.id, Date.parse(start), Date.parse(end)]]);
  }
});

test('a copy that is over is left alone when nothing changed', async () => {
  const cals = { dest: [], work: [timed('m', '2026-12-01T06:00:00Z', '2026-12-01T07:00:00Z')] };
  const google = fakeGoogle(cals);
  await runAccount(settings, 'good-1', google.fetchImpl, { now: Date.parse('2026-12-01T05:00:00Z') });
  const run = await runAccount(settings, 'good-1', google.fetchImpl, { now: Date.parse('2026-12-01T08:00:00Z') });
  assert.deepEqual([run.created, run.updated, run.deleted, cals.dest.length], [0, 0, 0, 1]);
});

test('a lock Workers KV refuses to remove (one write a second for a key) does not undo a run that went well', async () => {
  for (const start of ['cron', 'manual']) {
    const e = env();
    e.SYNC.map.set(storageKey('1', 'settings'), JSON.stringify({ updatedAt: 1, data: { calsync: settings } }));
    const google = fakeGoogle({ dest: [], work: [timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z')] });
    assert.equal((await handleRequest(call('/calsync/token', 'PUT', 'good-1', { refresh_token: 'rt-1' }), e, google.fetchImpl)).status, 200);
    const remove = e.SYNC.delete.bind(e.SYNC);
    e.SYNC.delete = async (key) => {
      if (key.includes('lock')) throw new Error('KV DELETE failed: 429 Too Many Requests');
      return remove(key);
    };
    if (start === 'cron') assert.deepEqual(await scheduledCalsync(e, google.fetchImpl, NOW), { ran: 1 });
    else assert.equal((await handleRequest(call('/calsync/run', 'POST', 'good-1'), e, google.fetchImpl)).status, 200);
    assert.equal(kept(e, '1').result.ok, true);
  }
});

test('copies of events whose id holds a space or "<" are recognised, also the ones made before (audit 2026-12-29, round 3)', async () => {
  const ids = ['<abc.123@mail.example.com>', 'meeting 42 @host', 'x<y@z'];
  const work = ids.map((uid, i) => ({ ...timed(`x${i}`, '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z'), iCalUID: uid }));
  // A copy of the version before: the id as it is. It is known as the label's copy, so it is cleaned up.
  const old = { id: 'old', ...copyOf(work[0], full, TAG), description: `${TAG} ${ids[0]}` };
  const cals = { dest: [old], work };
  const google = fakeGoogle(cals);
  await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW });
  assert.equal(cals.dest.length, ids.length);
  const second = await runAccount(settings, 'good-1', google.fetchImpl, { now: NOW });
  assert.deepEqual([second.created, second.updated, second.deleted], [0, 0, 0]);
});

test('a daily run that Google held up for a moment is tried again soon; one it refused waits its day (audit 2026-12-29, round 3)', async () => {
  const run = async (status, body) => {
    const google = fakeGoogle({ dest: [], work: [timed('a', '2026-12-01T09:00:00Z', '2026-12-01T10:00:00Z')] });
    const result = await runAccount(settings, 'good-1', async (input, init) => (/calendars\/work\/events/.test(String(input)) ? Response.json(body, { status }) : google.fetchImpl(input, init)), { now: NOW });
    assert.equal(result.ok, false, String(status));
    return isDue({ frequency: 1440 }, { rt: 'x', lastRun: NOW, result }, NOW + 31 * 60000);
  };
  assert.equal(await run(503, {}), true);
  assert.equal(await run(429, {}), true);
  assert.equal(await run(403, { error: { errors: [{ reason: 'userRateLimitExceeded' }] } }), true);
  assert.equal(await run(403, { error: { errors: [{ reason: 'forbidden' }] } }), false);
  assert.equal(await run(404, {}), false);
});
