// What the audit of 2026-12-22 (rounds 7 and 8) found in the store: two devices that change the
// same time slot or time entry within a minute, and an edit that crosses a Stop.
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

const wait = (ms) => new Promise((r) => setTimeout(r, ms));
/** The slot as Google has it, the time entry as Notion has it, and what was sent. */
let slot = null;
let page = null;
let slow = [];
let refuseDelete = false;
let refuseField = false;
const sent = [];
const notion = [];
const ok = (data) => ({ status: 200, data });
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: false },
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
    if (service === 'notion') {
      if (path === 'pages/p1' && method === 'GET') {
        const now = structuredClone(page);
        await wait(slow.shift() || 0);
        return ok(now);
      }
      if (path === 'pages/p1' && method === 'PATCH') {
        notion.push(req.body.properties);
        const typed = Object.fromEntries(Object.entries(req.body.properties).map(([k, v]) => [k, { ...page.properties[k], ...v }]));
        page = { ...page, properties: { ...page.properties, ...typed } };
        return ok(page);
      }
      if (path === 'databases/d') return ok({ id: 'd', properties: { Name: { type: 'title', title: {} }, Datum: { type: 'date' }, Status: { type: 'status', status: { options: [], groups: [] } } } });
      return ok({ results: page && path.endsWith('/query') ? [page] : [] });
    }
    if (service === 'clickup') {
      if (method === 'DELETE' && refuseDelete) return { status: 403, data: { err: 'no' } };
      if (method !== 'GET' && refuseField) return { status: 403, data: { err: 'no' } };
      return ok({});
    }
    if (path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (path === 'calendars/work/events' && method === 'GET') return ok({ items: slot ? [slot] : [] });
    if (path === 'calendars/work/events/slot1') {
      if (method === 'GET') return slot ? ok(slot) : { status: 404, data: {} };
      sent.push([method, req.body]);
      slot = method === 'DELETE' ? null : { ...slot, ...req.body };
      return method === 'DELETE' ? { status: 204, data: null } : ok(slot);
    }
    if (path === 'calendars/work/events' && method === 'POST') {
      sent.push([method, req.body]);
      slot = { ...slot, id: 'slot1', status: 'confirmed', organizer: { self: true }, ...req.body };
      return ok(slot);
    }
    return { status: 404, data: {} };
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

// ----- time slots -----
const today = new Date();
const at = (h) => new Date(today.getFullYear(), today.getMonth(), today.getDate(), h).toISOString();
const line = (n) => ({ title: n.toUpperCase(), url: `https://app.clickup.com/t/${n}`, minutes: 30 });
const block = (...names) => slotDescription('Acme', names.map(line));
const keysNow = () => parseSlot(slot.description).keys;
const key = (n) => taskKey('clickup', n);
/** This device knows the slot with `names`; meanwhile another device wrote `elsewhere`. */
async function slotOf(names, elsewhere, loaded = ['a', 'b', 'c', 'd']) {
  const tasks = loaded.map((n) => ({ key: key(n), src: 'clickup', id: n, acct: '0', title: n.toUpperCase(), url: line(n).url, listId: 'L', status: { name: 'open' }, done: false, ps: null, pe: null, projectId: 'P' }));
  useStore.setState((st) => ({
    settings: { ...st.settings, projects: [{ id: 'P', name: 'Acme', slotCal: 'work', sources: [{ type: 'clickup', listId: 'L', acct: '0' }] }] },
    tasks: { x: { list: tasks } },
    undo: null,
    ask: async () => true,
  }));
  slot = { id: 'slot1', status: 'confirmed', summary: 'Acme', description: typeof names === 'string' ? names : block(...names), organizer: { self: true }, start: { dateTime: at(10) }, end: { dateTime: at(12) } };
  await s().loadEvents({ quiet: true });
  const ev = s().events.find((e) => e.id === 'slot1');
  if (elsewhere) slot = { ...slot, description: typeof elsewhere === 'string' ? elsewhere : block(...elsewhere) };
  sent.length = 0;
  return { ev, task: (n) => tasks.find((x) => x.id === n) };
}

test('a task added to a slot keeps the task another device added a moment before', async () => {
  const { ev, task } = await slotOf(['a', 'b'], ['a', 'b', 'd']);
  await s().addToSlot(task('c'), ev);
  assert.deepEqual(keysNow().sort(), ['a', 'b', 'c', 'd'].map(key));
});

test('a new order keeps what another device added and leaves out what it took away', async () => {
  const { ev } = await slotOf(['a', 'b', 'c'], ['a', 'c', 'd']);
  await s().writeSlot(ev, [line('c'), line('b'), line('a')].map((x) => ({ ...x, key: taskKey('clickup', x.url.split('/').pop()) })));
  assert.deepEqual(keysNow(), ['c', 'a', 'd'].map(key));
});

test('a slot is not removed as "down to one task" when another device filled it', async () => {
  const { ev, task } = await slotOf(['a', 'b'], ['a', 'b', 'c', 'd']);
  await s().leaveSlot(task('a'), ev);
  assert.equal(sent.some((x) => x[0] === 'DELETE'), false);
  assert.deepEqual(keysNow(), ['b', 'c', 'd'].map(key));
});

test('undo keeps a task another device added since', async () => {
  const { ev, task } = await slotOf(['a', 'b']);
  const before = s().captureUndo([key('a'), key('c')]);
  await s().addToSlot(task('c'), ev);
  slot = { ...slot, description: block('a', 'b', 'c', 'd') };
  await s().restoreUndo(before);
  assert.deepEqual(keysNow(), ['a', 'b', 'd'].map(key));
});

test('two tasks dropped on a slot right after each other are both in it', async () => {
  const { ev, task } = await slotOf(['a', 'b']);
  await Promise.all([s().addToSlot(task('c'), ev), s().addToSlot(task('d'), ev)]);
  assert.deepEqual(keysNow().sort(), ['a', 'b', 'c', 'd'].map(key));
});

test('notes in the description of a slot stay', async () => {
  const { ev, task } = await slotOf(['a', 'b'], `Door code 4412\n\n${block('a', 'b')}\n\nBring the contract`);
  await s().addToSlot(task('c'), ev);
  assert.match(slot.description, /^Door code 4412/);
  assert.match(slot.description, /Bring the contract$/);
  assert.deepEqual(keysNow(), ['a', 'b', 'c'].map(key));
});

test('a refused delete leaves the task in its slot', async () => {
  const { task } = await slotOf(['a', 'b', 'c']);
  refuseDelete = true;
  await s().deleteTask(task('a'));
  refuseDelete = false;
  assert.deepEqual(keysNow(), ['a', 'b', 'c'].map(key));
  assert.ok(s().findTask(key('a')));
});

// ----- time entries -----
const time = { db: 'd', date: 'Datum', status: 'Status', title: 'Name', running: 'Bezig', done: 'Klaar', roundingMinutes: 0, extraProps: [] };
const ago = (m) => new Date(Math.floor(Date.now() / 60000) * 60000 - m * 60000);
const pageOf = (title, start, end, status) => ({
  id: 'p1',
  properties: { Name: { type: 'title', title: [{ plain_text: title }] }, Datum: { type: 'date', date: { start: start.toISOString(), end: end && end.toISOString() } }, Status: { type: 'status', status: { name: status } } },
});
function entryOf(more = {}) {
  const entry = { id: 'p1', projectId: 'P', description: 'old text', start: ago(60), end: null, running: true, opdrachtIds: [], taskIds: [], extraValues: {}, ...more };
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [], time }] }, entries: [entry] }));
  page = pageOf('old text', entry.start, entry.end, entry.running ? 'Bezig' : 'Klaar');
  notion.length = 0;
  slow = [];
  return entry;
}
const dates = () => page.properties.Datum.date;

test('Stop pressed while an edit of the start is still being checked keeps its end', async () => {
  const entry = entryOf();
  slow = [150];
  const edit = s().autoSaveEntry(entry, { start: ago(50) });
  await wait(20);
  const stop = s().stopTimer({ ...s().entries[0], start: ago(50) }, { description: 'old text' });
  await Promise.all([edit, stop]);
  assert.ok(dates().end, 'the end is there');
  assert.equal(Date.parse(dates().start), ago(50).getTime());
  assert.equal(page.properties.Status.status.name, 'Klaar');
});

test('Stop from the list while the new start is still being checked keeps that start', async () => {
  const entry = entryOf();
  slow = [150];
  const edit = s().autoSaveEntry(entry, { start: ago(50) });
  await wait(20);
  await Promise.all([edit, s().stopTimer(entry)]);
  assert.ok(dates().end);
  assert.equal(Date.parse(dates().start), ago(50).getTime());
});

test('of two edits of the start the last one counts, also when the first is checked slowly', async () => {
  const entry = entryOf();
  slow = [150];
  await Promise.all([s().autoSaveEntry(entry, { start: ago(50) }), s().autoSaveEntry(entry, { start: ago(40) })]);
  assert.equal(Date.parse(dates().start), ago(40).getTime());
});

test('a new start for a timer stopped on the phone keeps the end it got there', async () => {
  for (const save of ['autoSaveEntry', 'saveEntry']) {
    const entry = entryOf();
    page = pageOf('old text', ago(60), ago(10), 'Klaar');
    assert.equal(await s()[save](entry, { description: 'old text', start: ago(50) }), true);
    assert.deepEqual([Date.parse(dates().start), Date.parse(dates().end)], [ago(50).getTime(), ago(10).getTime()], save);
    assert.equal(page.properties.Status.status.name, 'Klaar');
  }
});

test('saving an entry writes only what was changed here', async () => {
  const entry = entryOf({ running: false, end: ago(10) });
  page = pageOf('text from the phone', ago(70), ago(10), 'Klaar');
  assert.equal(await s().saveEntry(entry, { description: 'old text', start: ago(60), end: ago(10), opdrachtId: null, extraValues: {} }), true);
  assert.deepEqual(notion, []);
  await s().saveEntry(entry, { description: 'old text', start: ago(60), end: ago(5) });
  assert.deepEqual(notion.map((x) => Object.keys(x)), [['Datum']]);
  assert.equal(page.properties.Name.title[0].plain_text, 'text from the phone');
});
