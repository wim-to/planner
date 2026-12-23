// What the audit of 2026-12-22 (round 15) found in the store: a drop on a slot that is gone or
// refused, and a half-filled form closed without asking by something else on the screen.
import { test, after } from 'node:test';
import assert from 'node:assert/strict';

process.env.TZ = 'Europe/Brussels';
const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');
const { parseSlot, slotDescription, taskKey } = await import('../lib/planning.js');

const ok = (data) => ({ status: 200, data });
/** The events as Google has them, the ones whose writes it refuses, and what was sent. */
let events = {};
let refused = {};
let refuseTasks = false;
const sent = [];
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: true },
  clickup: { connected: false },
  toggl: { connected: false },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [], clickup: [], toggl: [] },
});
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    const method = req.method || 'GET';
    if (service !== 'google') return refuseTasks && method !== 'GET' ? { status: 403, data: {} } : ok({});
    if (path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (path === 'calendars/work/events' && method === 'GET') return ok({ items: Object.values(events).filter((x) => x.status !== 'cancelled') });
    const id = path.match(/^calendars\/work\/events\/(\w+)$/)?.[1];
    if (path.endsWith('/instances')) return ok({ items: [] });
    if (!id || !events[id]) return { status: 404, data: {} };
    if (method === 'GET') return ok(events[id]);
    sent.push([method, id]);
    if (refused[id]) return { status: refused[id], data: { error: { message: 'no' } } };
    // As Google: a write of a deleted event answers 200, and it stays deleted.
    events[id] = method === 'DELETE' ? { ...events[id], status: 'cancelled' } : { ...events[id], ...req.body };
    return method === 'DELETE' ? { status: 204, data: null } : ok(events[id]);
  },
  notify() {},
  getMini: async () => false,
  updateReady: async () => null,
  takeCalendarOpen: async () => [],
};
for (const name of ['setTheme', 'onAuthChanged', 'onFocus', 'onTrayAction', 'onUpdateReady', 'onMiniChanged', 'onCalendarPending', 'onNotificationClick', 'setTimerState', 'setLocale']) platform[name] = () => () => {};
const s = () => useStore.getState();
await s().init(platform);
after(() => setTimeout(() => process.exit(), 50).unref());

const today = new Date();
const at = (h) => new Date(today.getFullYear(), today.getMonth(), today.getDate(), h);
const line = (n) => ({ title: n.toUpperCase(), url: `https://app.clickup.com/t/${n}`, minutes: 30 });
const block = (...names) => slotDescription('Acme', names.map(line));
const key = (n) => taskKey('clickup', n);
const eventOf = (id, h, more) => ({ id, status: 'confirmed', summary: 'Acme', organizer: { self: true }, start: { dateTime: at(h).toISOString() }, end: { dateTime: at(h + 2).toISOString() }, ...more });
const keysOf = (id) => parseSlot(events[id].description).keys;

/** Slot "from" at 8:00 with `names`, slot "to" at 13:00 with two others. */
async function slots(names) {
  refused = {};
  refuseTasks = false;
  const tasks = ['a', 'b', 'c', 'd', 'e'].map((n) => ({ key: key(n), src: 'clickup', id: n, acct: '0', title: n.toUpperCase(), url: line(n).url, listId: 'L', status: { name: 'open' }, done: false, ps: null, pe: null, projectId: 'P' }));
  useStore.setState((st) => ({
    settings: { ...st.settings, projects: [{ id: 'P', name: 'Acme', slotCal: 'work', sources: [{ type: 'clickup', listId: 'L', acct: '0' }] }] },
    tasks: { x: { list: tasks } },
    undoEntry: null,
    toasts: [],
    ask: async () => true,
  }));
  events = { from: eventOf('from', 8, { description: block(...names) }), to: eventOf('to', 13, { description: block('d', 'e') }) };
  await s().loadEvents({ quiet: true });
  sent.length = 0;
  return { task: (n) => tasks.find((x) => x.id === n), to: s().events.find((x) => x.id === 'to') };
}

test('a drop on a slot deleted elsewhere leaves the task in its own slot and says so', async () => {
  const { task, to } = await slots(['a', 'b']);
  events.to.status = 'cancelled';
  await s().snapIntoSlot(task('a'), to);
  assert.equal(events.from.status, 'confirmed');
  assert.deepEqual(keysOf('from'), ['a', 'b'].map(key));
  assert.equal(s().undoEntry, null);
  assert.equal(s().toasts.length, 1);
});

test('a refused drop writes nothing to the slot it came from', async () => {
  const { task, to } = await slots(['a', 'b', 'c']);
  // Another device wrote a note and another time meanwhile.
  const now = { ...events.from, description: `Door code 4412\n\n${block('a', 'b')}`, start: { dateTime: at(9).toISOString() } };
  events.from = now;
  refused.to = 403;
  await s().snapIntoSlot(task('a'), to);
  assert.equal(events.from, now);
});

test('a drop on another slot takes the task out of the first one', async () => {
  const { task, to } = await slots(['a', 'b', 'c']);
  await s().snapIntoSlot(task('a'), to);
  assert.deepEqual(keysOf('to').sort(), ['a', 'd', 'e'].map(key));
  assert.deepEqual(keysOf('from'), ['b', 'c'].map(key));
  assert.ok(s().undoEntry);
});

test('off the calendar, refused by the service: its slot is not touched', async () => {
  const { task } = await slots(['a', 'b', 'c']);
  refuseTasks = true;
  // The store's own copy: planned through ClickUp's date.
  Object.assign(task('a'), { planWhere: 'service', ps: at(8).toISOString() });
  await s().unplan(task('a'));
  refuseTasks = false;
  assert.deepEqual(sent, []);
  assert.deepEqual(keysOf('from'), ['a', 'b', 'c'].map(key));
});

// ----- a half-filled form -----
const form = { type: 'new', kind: 'event', seq: 1 };
/** A form somebody typed in; the question whether to discard it is answered with `discard`. */
function typing(discard = false) {
  useStore.setState({ panel: form, ask: async () => discard });
  s().setLeaveGuard(() => true);
}
const settle = () => new Promise((r) => setTimeout(r, 10));

test('a calendar file or link opened while a form is half filled asks first', async () => {
  const text = 'BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nSUMMARY:X\r\nDTSTART:20261224T100000Z\r\nEND:VEVENT\r\nEND:VCALENDAR';
  await slots(['a', 'b']);
  typing();
  await s().openCalendar({ kind: 'ics', text });
  await settle();
  assert.equal(s().panel, form);
  await s().openEventById('to', 'work');
  await settle();
  assert.equal(s().panel, form);
  typing(true);
  await s().openEventById('to', 'work');
  await settle();
  assert.equal(s().panel.id, 'to');
});

test('moving a whole series closes its own panel, never the form of something else', async () => {
  await slots(['a', 'b']);
  events.series1 = eventOf('series1', 10, { recurrence: ['RRULE:FREQ=DAILY'] });
  await s().loadEvents({ quiet: true });
  const first = s().events.find((e) => e.id === 'series1');
  const ev = { ...first, id: 'series1_20261222T090000Z', recurringEventId: 'series1', recurrence: null, originalStart: at(10) };
  typing();
  useStore.setState({ askScope: async () => 'all', ask: async () => 'all' });
    await s().saveEvent(ev, { start: at(12), end: at(14) });
  assert.deepEqual(sent.at(-1), ['PATCH', 'series1']);
  assert.equal(s().panel, form);
  useStore.setState({ panel: { type: 'event', calId: 'work', id: ev.id } });
  await s().saveEvent(ev, { start: at(13), end: at(15) });
  assert.equal(s().panel, null);
});

test('deleting a time entry from the list leaves another form open and closes its own', async () => {
  await slots(['a', 'b']);
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [], time: { db: 'd', title: 'Name', date: 'Datum', status: 'Status', running: 'r', done: 'd', extraProps: [] } }] } }));
  const entry = { id: 'p1', projectId: 'P', running: false, start: at(8), end: at(9), description: 'x', taskIds: [], opdrachtIds: [] };
  useStore.setState({ panel: form, ask: async () => true });
  assert.equal(await s().deleteEntry(entry), true);
  assert.equal(s().panel, form);
  useStore.setState({ panel: { type: 'time', id: 'p1' } });
  await s().deleteEntry(entry);
  assert.equal(s().panel, null);
});

test('a slot that takes the task while its service refuses the time: the task stays where it was (audit 2026-12-23, round 3)', async () => {
  const { task, to } = await slots(['a', 'b', 'c']);
  Object.assign(task('a'), { planWhere: 'service', ps: at(8).toISOString() });
  refuseTasks = true;
  assert.equal(await s().addToSlot(task('a'), to), false);
  refuseTasks = false;
  assert.deepEqual(keysOf('to'), ['d', 'e'].map(key));
  assert.deepEqual(keysOf('from'), ['a', 'b', 'c'].map(key));
  assert.equal(s().tasks.x.list.find((x) => x.id === 'a').ps, at(8).toISOString());
});
