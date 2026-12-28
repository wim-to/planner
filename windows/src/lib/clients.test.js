// The Google, Notion and ClickUp clients against a recorded fake `request`.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { CALENDAR_COLORS, GOOGLE_COLORS } from './settings.js';
import { ApiError, calendarColorBody, calendarColorFromGoogle, calendarFromGoogle, createGoogle, fromGoogle, isBirthdays, isNetworkError, patchTimes, sourceCalendar, withAccount, withBirthdays } from './google.js';
import { VIEW_TTL_MS, assigneeProp, createNotion, doneFilter, isMultiSource, parseSchema, statusInfo, taskFilter, taskFromPage, withMeAssigned } from './notion.js';
import { assignedToMe, createClickUp, dateToClickUp, dueFromClickUp, taskFromClickUp } from './clickup.js';

process.env.TZ = 'Europe/Brussels';

function fake(answers) {
  const calls = [];
  const request = async (service, req) => {
    calls.push({ service, ...req });
    const a = answers.shift();
    return typeof a === 'function' ? a(req) : a;
  };
  return { request, calls };
}

test('Google: events are paged and read; writes never notify guests by default', async () => {
  const { request, calls } = fake([
    { status: 200, data: { items: [{ id: 'a', summary: 'A', start: { dateTime: '2026-11-28T09:00:00+01:00' }, end: { dateTime: '2026-11-28T10:00:00+01:00' } }], nextPageToken: 'p2' } },
    { status: 200, data: { items: [{ id: 'b', status: 'cancelled', start: {} }, { id: 'c', start: { date: '2026-11-29' }, end: { date: '2026-11-30' }, attendees: [{ self: true, responseStatus: 'declined' }, { email: 'x@y' }] }] } },
    { status: 200, data: { id: 'n', start: { dateTime: '2026-11-28T09:00:00+01:00' }, end: { dateTime: '2026-11-28T10:00:00+01:00' } } },
    { status: 404, data: { error: { message: 'Not Found' } } },
  ]);
  const g = createGoogle(request);
  const evs = await g.events('wim@x.be', new Date(2026, 10, 23), new Date(2026, 10, 30));
  assert.deepEqual(evs.map((e) => e.id), ['a', 'c']);
  assert.equal(calls[0].path, 'calendars/wim%40x.be/events');
  assert.deepEqual(calls[0].query.eventTypes, ['default', 'outOfOffice', 'focusTime', 'workingLocation', 'fromGmail']);
  assert.equal(calls[1].query.pageToken, 'p2');
  assert.equal(evs[1].allDay, true);
  assert.equal(evs[1].hasGuests, true);
  assert.equal(evs[1].selfDeclined, true);
  await g.patch('c1', 'n', { summary: 'x' });
  assert.equal(calls[2].query.sendUpdates, 'none');
  assert.equal(await g.event('c1', 'gone'), null);
});

test('Google: a new event with guests is inserted with its attendees; invitations only when asked', async () => {
  const made = { status: 200, data: { id: 'n', start: { dateTime: '2026-11-28T09:00:00+01:00' }, end: { dateTime: '2026-11-28T10:00:00+01:00' }, organizer: { self: true }, attendees: [{ email: 'ik@x.be', self: true, organizer: true }, { email: 'an@x.be' }] } };
  const { request, calls } = fake([made, made]);
  const g = createGoogle(request);
  const body = { summary: 'Overleg', attendees: [{ email: 'an@x.be' }] };
  const ev = await g.insert('ik@x.be', body);
  assert.equal(calls[0].method, 'POST');
  assert.equal(calls[0].query.sendUpdates, 'none');
  assert.deepEqual(calls[0].body.attendees, [{ email: 'an@x.be' }]);
  assert.equal(ev.hasGuests, true);
  assert.equal(ev.organizerSelf, true);
  await g.insert('ik@x.be', body, 'all');
  assert.equal(calls[1].query.sendUpdates, 'all');
});

test("Google: a series' deleted days are read to the end; when Google refuses, that is an error and not \"none\"", async () => {
  const day = (n, status = 'cancelled') => ({ status, originalStartTime: { dateTime: `2026-12-0${n}T09:00:00+01:00` } });
  const { request, calls } = fake([
    { status: 200, data: { items: [day(1), day(2, 'confirmed')], nextPageToken: 'p2' } },
    { status: 200, data: { items: [day(3)] } },
    { status: 403, data: { error: { message: 'Forbidden' } } },
  ]);
  const g = createGoogle(request);
  const days = await g.skipped('c1', 's');
  assert.deepEqual(days.map((d) => d.toISOString()), ['2026-12-01T08:00:00.000Z', '2026-12-03T08:00:00.000Z']);
  assert.equal(calls[1].query.pageToken, 'p2');
  await assert.rejects(g.skipped('c1', 's'), /Forbidden/);
});

test("Google: a calendar's colour is written to the account's calendar list, with readable text", async () => {
  assert.deepEqual(calendarColorBody('#FBD75B'), { backgroundColor: '#fbd75b', foregroundColor: '#000000' });
  assert.deepEqual(calendarColorBody('#123456'), { backgroundColor: '#123456', foregroundColor: '#ffffff' });
  const { request, calls } = fake([{ status: 200, data: { id: 'wim@x.be', summary: 'Wim', backgroundColor: '#123456', accessRole: 'owner' } }]);
  const cal = await createGoogle(request).setCalendarColor('wim@x.be', '#123456');
  assert.equal(calls[0].method, 'PATCH');
  assert.equal(calls[0].path, 'users/me/calendarList/wim%40x.be');
  assert.deepEqual(calls[0].query, { colorRgbFormat: true });
  assert.equal(cal.color, '#123456');
});

test("Google: Google's own calendar colours are read and written as Google Calendar shows them", async () => {
  // 24 colours, each name once; the eleven event colours are among them with the same colour.
  assert.equal(CALENDAR_COLORS.length, 24);
  assert.equal(new Set(CALENDAR_COLORS.map(([n]) => n)).size, 24);
  assert.deepEqual(CALENDAR_COLORS.map(([, , id]) => Number(id)).sort((a, b) => a - b), Array.from({ length: 24 }, (_, i) => i + 1));
  for (const [name, c] of GOOGLE_COLORS) assert.equal(CALENDAR_COLORS.find(([n]) => n === name)[1], c, name);
  // The API reports Peacock as the old #9fe1e7: Planner shows Google's #039BE5.
  assert.equal(calendarFromGoogle({ id: 'a', backgroundColor: '#9fe1e7' }).color, '#039BE5');
  assert.equal(calendarFromGoogle({ id: 'a', dataOwner: 'ik@x.be' }).dataOwner, 'ik@x.be');
  assert.equal('dataOwner' in calendarFromGoogle({ id: 'a' }), false);
  assert.equal(calendarColorFromGoogle('#AC725E'), '#795548');
  assert.equal(calendarColorFromGoogle('#123456'), '#123456');
  // Picking Cocoa writes Google's own Cocoa (colorId 1), so Google shows it by name.
  assert.deepEqual(calendarColorBody('#795548'), { colorId: '1', backgroundColor: '#ac725e', foregroundColor: '#000000' });
  // Google refuses any text colour but black or white ("Invalid foreground color"), even the
  // #1d1d1d its own colour list names.
  for (const [name, c] of CALENDAR_COLORS) assert.ok(['#000000', '#ffffff'].includes(calendarColorBody(c).foregroundColor), name);
  for (const c of ['#123456', '#FAD165', '#ffffff']) assert.ok(['#000000', '#ffffff'].includes(calendarColorBody(c).foregroundColor), c);
  const { request, calls } = fake([{ status: 200, data: { id: 'wim@x.be', summary: 'Wim', colorId: '3', backgroundColor: '#f83a22', accessRole: 'owner' } }]);
  const cal = await createGoogle(request).setCalendarColor('wim@x.be', '#D50000');
  assert.deepEqual(calls[0].body, { colorId: '3', backgroundColor: '#f83a22', foregroundColor: '#000000' });
  assert.equal(cal.color, '#D50000');
});

test('Google: an event with only the user as attendee has no guests', () => {
  const e = fromGoogle({ id: 'x', start: { dateTime: '2026-11-28T09:00:00Z' }, end: { dateTime: '2026-11-28T10:00:00Z' }, attendees: [{ self: true }] }, 'c');
  assert.equal(e.hasGuests, false);
});

const DB = {
  id: 'db1',
  title: [{ plain_text: 'Taken' }],
  properties: {
    Naam: { id: 't', type: 'title', title: {} },
    Status: { id: 's', type: 'status', status: { options: [{ id: '1', name: 'Te doen' }, { id: '2', name: 'Klaar' }], groups: [{ name: 'To-do', option_ids: ['1'] }, { name: 'Complete', option_ids: ['2'] }] } },
    Gepland: { id: 'g', type: 'date', date: {} },
    Deadline: { id: 'd', type: 'date', date: {} },
  },
};

test("Notion: properties follow the database's first view, remembered for half an hour", async () => {
  const id = '11111111-2222-3333-4444-555555555555';
  const view = { status: 200, data: { object: 'view', id: 'v1', configuration: { type: 'table', properties: [{ property_name: 'Naam' }, { property_name: 'Deadline', visible: false }, { property_name: 'Status' }] } } };
  const { request, calls } = fake([{ status: 200, data: DB }, { status: 200, data: { results: [{ object: 'view', id: 'v1' }] } }, view, { status: 200, data: DB }, { status: 200, data: DB }, { status: 200, data: { results: [] } }]);
  let t = 0;
  const notion = createNotion(request, { now: () => t, cache: new Map() });
  const schema = await notion.schema(id);
  assert.deepEqual(schema.props.map((p) => p.name), ['Naam', 'Deadline', 'Status', 'Gepland']);
  assert.deepEqual(calls[1], { service: 'notion', path: 'views', query: { database_id: id.replace(/-/g, ''), page_size: 1 } });
  assert.equal(calls[2].path, 'views/v1');
  t = VIEW_TTL_MS - 1;
  await notion.schema(id);
  assert.equal(calls.length, 4, 'the order is remembered: only the database is read');
  t = VIEW_TTL_MS;
  const again = await notion.schema(id);
  assert.equal(calls.length, 6);
  assert.deepEqual(again.props.map((p) => p.name), ['Naam', 'Status', 'Gepland', 'Deadline'], "no view: Notion's own order");
});

test("Notion: a refused view keeps Notion's own order", async () => {
  const { request } = fake([{ status: 200, data: DB }, { status: 404, data: { code: 'object_not_found' } }]);
  const schema = await createNotion(request, { cache: new Map() }).schema('11111111222233334444555555555555');
  assert.deepEqual(schema.props, parseSchema(DB).props);
});

test('Notion: schema, complete statuses filtered out, paging, task fields', async () => {
  const schema = parseSchema(DB);
  assert.deepEqual(statusInfo(schema).done, ['Klaar']);
  const page = (id) => ({ id, url: `https://www.notion.so/${id}`, properties: { Naam: { title: [{ plain_text: `T${id}` }] }, Status: { status: { name: 'Te doen' } }, Gepland: { date: { start: '2026-11-28T09:00:00+01:00', end: '2026-11-28T10:00:00+01:00' } }, Deadline: { date: { start: '2026-11-30' } } } });
  const { request, calls } = fake([
    { status: 200, data: { results: [page('a')], has_more: true, next_cursor: 'c2' } },
    { status: 200, data: { results: [page('b')], has_more: false } },
  ]);
  const tasks = await createNotion(request).tasks({ type: 'notion', db: 'db1' }, schema, 'p1');
  assert.deepEqual(calls[0].body.filter, { and: [{ property: 'Status', status: { does_not_equal: 'Klaar' } }] });
  assert.equal(calls[1].body.start_cursor, 'c2');
  assert.equal(tasks.length, 2);
  assert.equal(tasks[0].ps, '2026-11-28T09:00:00+01:00');
  assert.equal(tasks[0].deadline, '2026-11-30');
  assert.equal(tasks[0].planningProp, 'Gepland');
  assert.equal(tasks[0].key, 'notion:a');
});

test('Notion: a task in a complete status is marked done', () => {
  const schema = parseSchema(DB);
  const t = taskFromPage({ id: 'x', properties: { Status: { status: { name: 'Klaar' } } } }, { schema, fields: { planning: null, deadline: null }, projectId: 'p', status: statusInfo(schema) });
  assert.equal(t.done, true);
});

test('ClickUp: date-only due dates at 00:00/04:00 in the account zone; written at 04:00', () => {
  const tz = 'America/New_York';
  const four = Date.UTC(2026, 10, 28, 9, 0);
  assert.equal(dueFromClickUp(String(four), tz), '2026-11-28');
  assert.equal(dueFromClickUp(String(Date.UTC(2026, 10, 28, 15, 30)), tz), '2026-11-28T15:30:00.000Z');
  assert.deepEqual(dateToClickUp('due_date', '2026-11-28', tz), { due_date: four, due_date_time: false });
  assert.deepEqual(dateToClickUp('due_date', null, tz), { due_date: null, due_date_time: false });
  // The start date, when the source plans with it.
  assert.deepEqual(dateToClickUp('start_date', '2026-11-28T15:30:00.000Z', tz), { start_date: Date.UTC(2026, 10, 28, 15, 30), start_date_time: true });
  assert.deepEqual(dateToClickUp('start_date', null, tz), { start_date: null, start_date_time: false });
});

test('ClickUp: tasks per level with my assignee filter; planning from the synced plans', async () => {
  const { request, calls } = fake([
    { status: 200, data: { tasks: [{ id: 't1', name: 'Bug', status: { status: 'open', type: 'open' }, due_date: null }], last_page: true } },
    { status: 200, data: { tasks: [], last_page: true } },
    { status: 200, data: { tasks: [], last_page: true } },
    // The other workspace doesn't know the space.
    { status: 401, data: { err: 'x' } },
  ]);
  const cu = createClickUp(request);
  const raw = await cu.tasks({ level: 'list', id: 'L', mine: true }, { userId: 7, teams: [] });
  assert.equal(calls[0].path, 'list/L/task');
  assert.deepEqual(calls[0].query['assignees[]'], [7]);
  assert.equal(calls[0].query.include_closed, false);
  await cu.tasks({ level: 'list', id: 'L', mine: false, openOnly: false }, { userId: 7, teams: [] });
  assert.equal(calls[1].query.include_closed, true);
  calls.splice(1, 1);
  await cu.tasks({ level: 'space', id: 'S', mine: false }, { userId: 7, teams: [{ id: '1' }, { id: '2' }] });
  assert.deepEqual(calls[1].query['space_ids[]'], ['S']);
  assert.equal(calls[1].query['assignees[]'], undefined);
  const task = taskFromClickUp(raw[0], { projectId: 'p', plans: { t1: { ps: '2026-11-28', pe: null } }, tz: 'Europe/Brussels' });
  assert.equal(task.key, 'clickup:t1');
  assert.equal(task.ps, '2026-11-28');
  assert.equal(task.url, 'https://app.clickup.com/t/t1');
});

test('Notion: one query page keeps its own page size and sorts (the recent entries)', async () => {
  const { request, calls } = fake([{ status: 200, data: { results: [{ id: 'a' }], has_more: true, next_cursor: 'c2' } }]);
  const body = { filter: { property: 'Status', status: { equals: 'Klaar' } }, sorts: [{ property: 'Datum', direction: 'descending' }], page_size: 15 };
  const pages = await createNotion(request).query('db1', body);
  assert.deepEqual(pages, [{ id: 'a' }]);
  assert.equal(calls.length, 1);
  assert.equal(calls[0].path, 'databases/db1/query');
  assert.deepEqual(calls[0].body, body);
});

test('isNetworkError: only a request that never got an answer (status 0)', async () => {
  const offline = createGoogle(async () => ({ status: 0, data: { error: 'Failed to fetch' } }));
  const refused = createGoogle(async () => ({ status: 403, data: { error: { message: 'Forbidden' } } }));
  const e0 = await offline.calendars().catch((e) => e);
  const e403 = await refused.calendars().catch((e) => e);
  assert.equal(isNetworkError(e0), true);
  assert.equal(isNetworkError(e403), false);
  assert.equal(isNetworkError(null), false);
});

test('Google: calendars keep their access role', async () => {
  const { request } = fake([
    { status: 200, data: { items: [{ id: 'ik@x.be', summary: 'Ik', accessRole: 'owner', primary: true }, { id: 'an@x.be', summary: 'An', accessRole: 'writer' }, { id: 'jo@x.be', summary: 'Jo', accessRole: 'freeBusyReader' }, { id: 'feest@x.be', summary: 'Feest', accessRole: 'reader' }] } },
  ]);
  const g = createGoogle(request);
  const cals = await g.calendars();
  // The primary calendar brings its birthdays calendar, read only.
  assert.deepEqual(cals.map((c) => [c.accessRole, c.writable]), [['owner', true], ['reader', false], ['writer', true], ['freeBusyReader', false], ['reader', false]]);
});

test('Google: each account has its own calendar list; events go with the calendar’s account', async () => {
  const ok = { status: 200, data: { items: [{ id: 'x@y.be', summary: 'X', accessRole: 'owner' }] } };
  const { request, calls } = fake([ok, ok, { status: 200, data: { items: [] } }, { status: 200, data: { id: 'n', start: { date: '2026-11-28' }, end: { date: '2026-11-29' } } }]);
  const g = createGoogle(request, { acctOf: (calId) => (calId === 'x@y.be' ? 'a0123456789' : undefined) });
  assert.equal((await g.calendars())[0].acct, 'main');
  assert.equal((await g.calendars('a0123456789'))[0].acct, 'a0123456789');
  assert.equal(calls[0].acct, undefined);
  assert.equal(calls[1].acct, 'a0123456789');
  await g.events('x@y.be', new Date(2026, 10, 23), new Date(2026, 10, 30));
  assert.equal(calls[2].acct, 'a0123456789');
  await g.insert('ik@x.be', { summary: 'a' });
  assert.equal(calls[3].acct, undefined, 'the main account');
  assert.deepEqual(await withAccount(async (service, req) => req, 'a1111111111')('notion', { path: 'users' }), { path: 'users', acct: 'a1111111111' });
});

test('Google: an event organized by the shared calendar itself counts as your own', () => {
  const times = { start: { dateTime: '2026-11-28T09:00:00Z' }, end: { dateTime: '2026-11-28T10:00:00Z' } };
  assert.equal(fromGoogle({ id: 'x', ...times, organizer: { email: 'an@x.be' } }, 'an@x.be').organizerSelf, true);
  assert.equal(fromGoogle({ id: 'x', ...times, organizer: { email: 'baas@x.be' } }, 'an@x.be').organizerSelf, false);
});

test('a new Notion task is assigned to the signed-in person, on the chosen or first people property', () => {
  const schema = { props: [{ name: 'Status', type: 'status' }, { name: 'Eigenaar', type: 'people' }, { name: 'Wie', type: 'people' }] };
  const title = { Naam: { title: [] } };
  assert.deepEqual(withMeAssigned(title, {}, schema, 'me'), { ...title, Eigenaar: { people: [{ id: 'me' }] } });
  assert.deepEqual(withMeAssigned({}, { assignee: 'Wie' }, schema, 'me'), { Wie: { people: [{ id: 'me' }] } });
  // Also without "Alleen taken die aan mij toegewezen zijn".
  assert.deepEqual(withMeAssigned({}, { mine: false }, schema, 'me'), { Eigenaar: { people: [{ id: 'me' }] } });
  // Unknown person (an internal integration, offline), no people property, or a value already given: as they are.
  assert.deepEqual(withMeAssigned(title, {}, schema, null), title);
  assert.deepEqual(withMeAssigned(title, {}, { props: [{ name: 'Status', type: 'status' }] }, 'me'), title);
  const given = { Eigenaar: { people: [{ id: 'iemand' }] } };
  assert.deepEqual(withMeAssigned(given, {}, schema, 'me'), given);
});

test('Notion tasks: not complete and, with "assigned to me", on the chosen or first people property', () => {
  const schema = { props: [{ name: 'Status', type: 'status' }, { name: 'Eigenaar', type: 'people' }, { name: 'Wie', type: 'people' }] };
  const status = { name: 'Status', done: ['Klaar'] };
  assert.deepEqual(taskFilter({}, schema, status, 'me'), { and: [{ property: 'Status', status: { does_not_equal: 'Klaar' } }] });
  // "Alleen onvoltooide taken" off: complete pages too, only the ones changed in the last 90 days.
  const now = new Date('2026-12-03T12:00:00Z');
  // Notion allows two levels of nesting: or > and > condition, never and > or > and (Wim's 2026-12-04 error).
  const since = { timestamp: 'last_edited_time', last_edited_time: { on_or_after: '2026-09-04T12:00:00.000Z' } };
  const notDone = { property: 'Status', status: { does_not_equal: 'Klaar' } };
  assert.deepEqual(taskFilter({ openOnly: false }, schema, status, null, now), { or: [notDone, since] });
  const two = { name: 'Status', done: ['Klaar', 'Geannuleerd'] };
  const notCancelled = { property: 'Status', status: { does_not_equal: 'Geannuleerd' } };
  const me = { property: 'Eigenaar', people: { contains: 'me' } };
  assert.deepEqual(taskFilter({ openOnly: false, mine: true }, schema, two, 'me', now), { or: [{ and: [notDone, notCancelled, me] }, { and: [since, me] }] });
  assert.equal(assigneeProp({}, schema), 'Eigenaar');
  assert.equal(assigneeProp({ assignee: 'Wie' }, schema), 'Wie');
  assert.deepEqual(taskFilter({ mine: true, assignee: 'Wie' }, schema, status, 'me').and[1], { property: 'Wie', people: { contains: 'me' } });
  // Without the person's id (an internal integration) the filter is left out.
  assert.equal(taskFilter({ mine: true }, schema, null, null), undefined);
  assert.deepEqual(taskFilter({ mine: true }, schema, null, 'me'), { and: [{ property: 'Eigenaar', people: { contains: 'me' } }] });
});

test('deleting a task: ClickUp deletes it, Notion archives the page', async () => {
  const { request, calls } = fake([
    { status: 200, data: {} },
    { status: 200, data: { id: 'pg', archived: true } },
    { status: 200, data: { id: 'pg', archived: false } },
  ]);
  await createClickUp(request).remove('86abc');
  assert.equal(calls[0].method, 'DELETE');
  assert.equal(calls[0].path, 'task/86abc');
  assert.equal(calls[0].body, undefined);
  await createNotion(request).archive('pg');
  assert.equal(calls[1].method, 'PATCH');
  assert.equal(calls[1].path, 'pages/pg');
  assert.deepEqual(calls[1].body, { archived: true });
  // Undo: the same page comes back.
  await createNotion(request).restore('pg');
  assert.deepEqual([calls[2].method, calls[2].path, calls[2].body], ['PATCH', 'pages/pg', { archived: false }]);
});

test('Google: birthdays are a read-only calendar of their own, read from the primary calendar', async () => {
  const calls = [];
  const request = async (service, req) => {
    calls.push(req);
    if (req.path === 'users/me/calendarList') return { status: 200, data: { items: [{ id: 'me@x', summary: 'Me', primary: true, accessRole: 'owner' }, { id: 'o@x', accessRole: 'reader' }] } };
    if (req.path.endsWith('/events')) return { status: 200, data: { items: [{ id: 'b1', eventType: 'birthday', summary: 'Jan', start: { date: '2026-12-09' }, end: { date: '2026-12-10' }, reminders: { useDefault: false } }] } };
    return { status: 200, data: { id: 'b1', eventType: 'birthday', start: { date: '2026-12-09' }, end: { date: '2026-12-10' } } };
  };
  const g = createGoogle(request);
  const cals = await g.calendars('x');
  assert.deepEqual(cals.map((c) => [c.id, c.birthdays || false, c.writable, c.acct]), [['me@x', false, true, 'x'], ['me@x#birthdays', true, false, 'x'], ['o@x', false, false, 'x']]);
  const list = await g.events('me@x#birthdays', new Date(2026, 11, 1), new Date(2026, 11, 31));
  assert.equal(calls.at(-1).path, 'calendars/me%40x/events');
  assert.deepEqual(calls.at(-1).query.eventTypes, ['birthday']);
  assert.equal(list[0].calId, 'me@x#birthdays');
  await g.events('me@x', new Date(2026, 11, 1), new Date(2026, 11, 31));
  assert.ok(!calls.at(-1).query.eventTypes.includes('birthday'));
  assert.equal((await g.event('me@x#birthdays', 'b1')).calId, 'me@x#birthdays');
  assert.equal(calls.at(-1).path, 'calendars/me%40x/events/b1');
  // The same id asked as an ordinary event of the primary calendar is not one.
  assert.equal(await g.event('me@x', 'b1'), null);
  assert.ok(isBirthdays('me@x#birthdays') && !isBirthdays('nl#holiday@group.v.calendar.google.com'));
  assert.equal(sourceCalendar('me@x#birthdays'), 'me@x');
  assert.deepEqual(withBirthdays([{ id: 's', primary: false, accessRole: 'owner' }]).length, 1);
});

test('a new ClickUp task is assigned to the signed-in person', () => {
  assert.deepEqual(assignedToMe({ id: 42 }), { assignees: [42] });
  assert.deepEqual(assignedToMe(null), {});
  assert.deepEqual(assignedToMe({}), {});
});

test('Notion: pages to hold new databases, and a new database under a page (Routines)', async () => {
  const { request, calls } = fake([
    { status: 200, data: { results: [
      { id: 'p1', properties: { title: { type: 'title', title: [{ plain_text: 'Thuis' }] } }, parent: { type: 'workspace' } },
      { id: 'row', properties: { Naam: { type: 'title', title: [{ plain_text: 'Rij' }] } }, parent: { type: 'database_id' } },
      { id: 'old', archived: true, properties: {}, parent: { type: 'workspace' } },
    ] } },
    { status: 200, data: { id: 'db9', title: [{ plain_text: 'Routines' }] } },
  ]);
  const notion = createNotion(request);
  assert.deepEqual(await notion.searchPages('th'), [{ id: 'p1', title: 'Thuis' }]);
  assert.deepEqual(calls[0].body, { query: 'th', filter: { property: 'object', value: 'page' }, page_size: 50 });
  assert.deepEqual(await notion.createDatabase('p1', 'Routines', { Naam: { title: {} } }), { id: 'db9', title: 'Routines' });
  assert.equal(calls[1].method, 'POST');
  assert.equal(calls[1].path, 'databases');
  assert.deepEqual(calls[1].body.parent, { type: 'page_id', page_id: 'p1' });
  assert.deepEqual(calls[1].body.properties, { Naam: { title: {} } });
});

test('Notion done tasks (the summary on top of Taken): done at the deadline, or edited since the day without one', async () => {
  const schema = parseSchema(DB);
  const status = statusInfo(schema);
  const since = new Date('2026-12-07T00:00:00+01:00');
  const f = doneFilter({ type: 'notion' }, schema, status, null, since, 'Deadline');
  const isDone = { property: 'Status', status: { equals: 'Klaar' } };
  assert.deepEqual(f, {
    or: [
      { and: [isDone, { property: 'Deadline', date: { on_or_after: '2026-12-06' } }] },
      { and: [isDone, { property: 'Deadline', date: { is_empty: true } }, { timestamp: 'last_edited_time', last_edited_time: { on_or_after: since.toISOString() } }] },
    ],
  });
  assert.deepEqual(doneFilter({ type: 'notion' }, schema, status, null, since, null), { and: [isDone, { timestamp: 'last_edited_time', last_edited_time: { on_or_after: since.toISOString() } }] });
  assert.equal(doneFilter({ type: 'notion' }, schema, null, null, since), null);
  const page = { id: 'a', last_edited_time: '2026-12-10T08:00:00.000Z', properties: { Naam: { title: [{ plain_text: 'A' }] }, Status: { status: { name: 'Klaar' } }, Deadline: { date: { start: '2026-12-09' } } } };
  const { request, calls } = fake([{ status: 200, data: { results: [page, { ...page, id: 'b', archived: true }], has_more: false } }]);
  const list = await createNotion(request).doneTasks({ type: 'notion', db: 'db1' }, schema, 'p1', null, since);
  assert.deepEqual(calls[0].body.filter, f);
  assert.equal(list.length, 1);
  assert.equal(list[0].done, true);
  assert.equal(list[0].edited, '2026-12-10T08:00:00.000Z');
  assert.equal(list[0].deadline, '2026-12-09');
});

test('ClickUp done tasks: closed ones too, updated since the day; the done date is kept', async () => {
  const since = new Date('2026-12-07T00:00:00+01:00');
  const { request, calls } = fake([{ status: 200, data: { tasks: [{ id: 't1', name: 'Bug', status: { status: 'complete', type: 'closed' }, date_done: '1765400000000', due_date: null }], last_page: true } }]);
  const raw = await createClickUp(request).doneTasks({ level: 'list', id: 'L', mine: true }, { userId: 7, teams: [] }, since);
  assert.equal(calls[0].path, 'list/L/task');
  assert.equal(calls[0].query.include_closed, true);
  assert.equal(calls[0].query.date_updated_gt, since.getTime());
  assert.deepEqual(calls[0].query['assignees[]'], [7]);
  const task = taskFromClickUp(raw[0], { projectId: 'p', plans: {}, tz: 'Europe/Brussels' });
  assert.equal(task.done, true);
  assert.equal(task.doneAt, '1765400000000');
});

test('patchTimes: a move between a time and the whole day clears the other key (Wim, 2026-12-18)', () => {
  const toDay = patchTimes({ start: { date: '2026-12-19' }, end: { date: '2026-12-20' }, transparency: 'opaque' });
  assert.deepEqual(toDay, { start: { date: '2026-12-19', dateTime: null }, end: { date: '2026-12-20', dateTime: null }, transparency: 'opaque' });
  const toTime = patchTimes({ start: { dateTime: '2026-12-19T08:00:00+01:00', timeZone: 'Europe/Brussels' }, end: { dateTime: '2026-12-19T08:15:00+01:00', timeZone: 'Europe/Brussels' } });
  assert.equal(toTime.start.date, null);
  assert.equal(toTime.end.date, null);
  assert.equal(toTime.start.timeZone, 'Europe/Brussels');
  const title = { summary: 'Nieuw' };
  assert.equal(patchTimes(title), title);
});

test('google.patch sends the cleared key to Google', async () => {
  const { request, calls } = fake([{ status: 200, data: { id: 'e1', summary: 'X', start: { date: '2026-12-19' }, end: { date: '2026-12-20' } } }]);
  await createGoogle(request).patch('primary', 'e1', { start: { date: '2026-12-19' }, end: { date: '2026-12-20' } });
  assert.equal(calls[0].body.start.dateTime, null);
});

test('ClickUp: a full page without last_page is not the end', async () => {
  const page = (n) => ({ status: 200, data: { tasks: Array.from({ length: n }, (_, i) => ({ id: `t${i}`, name: 'x' })) } });
  const { request, calls } = fake([page(100), page(3)]);
  assert.equal((await createClickUp(request).tasks({ level: 'list', id: 'L' }, { userId: 7, teams: [] })).length, 103);
  assert.deepEqual(calls.map((c) => c.query.page), [0, 1]);
});

test('Notion: done is the Complete group, or the last of the three when it has another name', () => {
  const info = (...names) => statusInfo({ props: [{ name: 'S', type: 'status', options: names.map((n, i) => ({ id: String(i), name: `o${i}` })), groups: names.map((name, i) => ({ name, optionIds: [String(i)] })) }] }).done;
  assert.deepEqual(info('To-do', 'In progress', 'Complete'), ['o2']);
  assert.deepEqual(info('Offen', 'In Arbeit', 'Fertig'), ['o2']);
  assert.deepEqual(info('Incomplete', 'Bezig', 'Archief'), ['o2'], '"Incomplete" is not done');
  assert.deepEqual(info('Done', 'Later'), ['o0']);
  assert.deepEqual(info('A', 'B'), []);
});

test('Notion: a database with several data sources is recognized', () => {
  assert.equal(isMultiSource(new ApiError('notion', 400, { message: 'x', additional_data: { error_type: 'multiple_data_sources_for_database' } })), true);
  assert.equal(isMultiSource(new ApiError('notion', 400, { message: 'Databases with multiple data sources are not supported in this API version.' })), true);
  assert.equal(isMultiSource(new ApiError('notion', 400, { message: 'other' })), false);
});

test("Google: an invitation whose guest list is hidden still has guests (audit 2026-12-23, round 8)", () => {
  const e = (organizer, attendees = [{ self: true }]) => fromGoogle({ id: 'x', organizer, start: { dateTime: '2026-11-28T09:00:00Z' }, end: { dateTime: '2026-11-28T10:00:00Z' }, attendees }, 'c').hasGuests;
  assert.deepEqual([e({ email: 'boss@x.be' }), e({ self: true }), e({ email: 'c' }), e({ email: 'boss@x.be' }, undefined), e({ email: 'boss@x.be' }, [])], [true, false, false, true, false]);
});
