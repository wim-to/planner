// What the audit of 2026-12-23 (round 9) found in the store: a slot with a completed task or one planned elsewhere,
// Toggl's list answering late, and the undo of a second edit made offline.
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
/** The events as Google has them and what was sent. */
let events = {};
const sent = [];
/** What reached Notion, and whether it is out of reach. */
const notion = [];
let offline = false;
/** Toggl: its entries, and what its list waits for before it answers. */
const toggl = { entries: [], next: 100, wait: null };
const accounts = async () => ({
  google: { connected: true },
  notion: { connected: true },
  clickup: { connected: false },
  toggl: { connected: true },
  list: { google: [{ acct: 'main', name: 'a@x.com', main: true }], notion: [{ acct: '0', name: 'W' }], clickup: [], toggl: [{ acct: '0', name: 'T' }] },
});
async function togglAnswer(method, path, body) {
  const id = Number(path.match(/time_entries\/(\d+)/)?.[1]);
  const change = (fields) => {
    toggl.entries = toggl.entries.map((e) => (e.id === id ? { ...e, ...fields } : e));
    return ok(toggl.entries.find((e) => e.id === id));
  };
  if (/\/stop$/.test(path)) return change({ stop: new Date().toISOString(), duration: 60 });
  if (method === 'DELETE') {
    toggl.entries = toggl.entries.filter((e) => e.id !== id);
    return ok(null);
  }
  if (method === 'POST') {
    for (const e of toggl.entries) if (!e.stop) Object.assign(e, { stop: body.start, duration: 60 });
    toggl.entries.push({ id: (toggl.next += 1), server_deleted_at: null, stop: null, ...body });
    return ok({ ...toggl.entries.at(-1) });
  }
  if (!/time_entries/.test(path)) return ok([]);
  const now = toggl.entries.map((e) => ({ ...e }));
  await toggl.wait;
  return ok(now);
}
const platform = {
  kind: 'web',
  storage: localJson(globalThis.localStorage),
  accounts,
  syncAccounts: accounts,
  completeSignIn: async () => null,
  async request(service, req) {
    const path = String(req.path);
    const method = req.method || 'GET';
    if (service === 'toggl') return togglAnswer(method, path, req.body);
    if (service === 'notion') {
      if (offline) return { status: 0, data: null };
      if (method === 'PATCH') notion.push(req.body.properties);
      return ok({ results: [] });
    }
    if (service !== 'google') return ok({});
    if (path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (path === 'calendars/work/events' && method === 'GET') return ok({ items: Object.values(events).filter((x) => x.status !== 'cancelled') });
    const id = path.match(/^calendars\/work\/events\/(\w+)$/)?.[1];
    if (path.endsWith('/instances')) return ok({ items: [] });
    if (!id || !events[id]) return { status: 404, data: {} };
    if (method === 'GET') return ok(events[id]);
    sent.push([method, id]);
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
const inside = [at(8).toISOString(), at(10).toISOString()];
const elsewhere = () => {
  const d = at(14);
  d.setDate(d.getDate() + 2);
  return [d.toISOString(), new Date(d.getTime() + 3600000).toISOString()];
};

/** Slot "from" from 8:00 to 10:00 with the tasks of `plans` ({name: [start, end]}); `done`: the completed ones. */
async function setup(plans, done = []) {
  const names = Object.keys(plans);
  const list = names.map((n) => ({ key: key(n), src: 'clickup', id: n, acct: '0', title: n.toUpperCase(), url: line(n).url, listId: 'L', status: { name: 'open' }, done: done.includes(n), ps: plans[n][0], pe: plans[n][1], projectId: 'P' }));
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'P', name: 'Acme', slotCal: 'work', sources: [{ type: 'clickup', listId: 'L', acct: '0' }] }] }, tasks: { x: { list } }, ask: async () => true }));
  events = { from: eventOf('from', 8, { description: block(...names) }) };
  await s().loadEvents({ quiet: true });
  sent.length = 0;
}
const task = (n) => s().tasks.x.list.find((x) => x.id === n);
const slot = () => s().events.find((x) => x.id === 'from');

test('a slot keeps its completed task when the last open one is planned elsewhere', async () => {
  await setup({ a: inside, b: inside }, ['b']);
  const d = at(9);
  d.setDate(d.getDate() + 1);
  await s().planAt(task('a'), d, 60);
  assert.notEqual(events.from.status, 'cancelled');
  assert.deepEqual(parseSlot(events.from.description).keys, [key('b')]);
});

test("a task planned elsewhere since is not pulled back to its old slot's day", async () => {
  const away = elsewhere();
  await setup({ a: inside, b: away });
  await s().removeFromSlot(task('a'), slot());
  assert.deepEqual([task('b').ps, task('b').pe], away);
  await setup({ a: inside, b: inside, c: away });
  await s().splitSlot(slot());
  assert.deepEqual([task('c').ps, task('c').pe], away);
  assert.equal(new Date(task('b').ps).getTime(), at(8).getTime() + 30 * 60000);
  await setup({ a: inside, b: inside, c: away });
  await s().fitSlot(slot());
  assert.equal(new Date(events.from.end.dateTime).getTime(), at(9).getTime());
});

test('a slot moved in Google meanwhile takes its tasks along when it is split or left', async () => {
  const moved = () => (events.from = { ...events.from, start: { dateTime: at(12).toISOString() }, end: { dateTime: at(14).toISOString() } });
  await setup({ a: inside, b: inside });
  moved();
  await s().splitSlot(slot());
  assert.deepEqual([task('a').ps, task('b').ps].map((x) => new Date(x).getHours() + new Date(x).getMinutes() / 60), [12, 12.5]);
  // Shortened on another device, its tasks with it, and only those were loaded here.
  const short = [inside[0], new Date(at(9).getTime() + 1800000).toISOString()];
  await setup({ a: short, b: short });
  events.from = { ...events.from, end: { dateTime: short[1] } };
  await s().splitSlot(slot());
  assert.deepEqual([task('a').ps, task('b').ps].map((x) => new Date(x).getHours() + new Date(x).getMinutes() / 60), [8, 8.5]);
  await setup({ a: inside, b: inside });
  moved();
  await s().removeFromSlot(task('a'), slot());
  assert.equal(new Date(task('b').ps).getTime(), at(12).getTime());
});

test("Toggl's list asked before a stop or a start doesn't undo it", async () => {
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'T', name: 'Toggl', color: '#654321', sources: [], toggl: { workspaceId: 3, scope: 'workspace', acct: '0' } }] } }));
  const running = () => s().togglEntries.filter((e) => e.running).map((e) => e.description);
  assert.ok(await s().startTogglTimer({ projectId: 'T', description: 'Mail', start: at(0) }));
  assert.deepEqual(running(), ['Mail']);
  const during = async (change) => {
    let go;
    toggl.wait = new Promise((r) => (go = r));
    const load = s().loadToggl({ force: true });
    await new Promise((r) => setTimeout(r, 20));
    await change();
    go();
    toggl.wait = null;
    await load;
  };
  await during(() => s().stopTogglTimer(s().togglEntries.find((e) => e.running)));
  assert.deepEqual(running(), []);
  await during(() => s().startTogglTimer({ projectId: 'T', description: 'Bellen' }));
  assert.deepEqual(running(), ['Bellen']);
  assert.equal(s().togglEntries.length, 2);
  // Undoing the first stop: Toggl stops the timer that was started since.
  const mail = s().togglEntries.find((e) => e.description === 'Mail');
  assert.ok(await s().resumeTimer({ ...mail, running: true, end: null }));
  assert.deepEqual(running(), ['Mail']);
  assert.equal(s().togglEntries.length, 2);
  // It ended when that happened, not at its own start.
  const bellen = s().togglEntries.find((e) => e.description === 'Bellen');
  assert.ok(bellen.end > bellen.start);
  await during(() => s().deleteTogglEntry(s().togglEntries.find((e) => e.running)));
  assert.deepEqual(s().togglEntries.map((e) => e.description), ['Bellen']);
});

test("undo of a second edit made offline goes back to the first, not to Notion's old text", async () => {
  const time = { databaseId: 'd', title: 'Name', date: 'Datum', status: 'Status', running: 'Bezig', done: 'Klaar', extraProps: [] };
  const seen = { properties: { Name: { type: 'title', title: [{ type: 'text', text: { content: 'nul' }, plain_text: 'nul' }] } } };
  const entry = { id: 'p1', projectId: 'P', description: 'nul', start: at(8), end: at(9), running: false, taskIds: [], opdrachtIds: [], extraValues: {}, seen };
  useStore.setState((st) => ({ settings: { ...st.settings, projects: [{ id: 'P', name: 'P', sources: [], time }] }, entries: [entry] }));
  const shown = () => s().entries.find((e) => e.id === 'p1');
  offline = true;
  assert.ok(await s().saveEntry(shown(), { description: 'een' }));
  assert.ok(await s().saveEntry(shown(), { description: 'twee' }));
  assert.equal(shown().description, 'twee');
  await s().undo();
  assert.equal(shown().description, 'een');
  offline = false;
  await s().flushOutbox();
  const text = notion.at(-1).Name.title.map((x) => x.text.content).join('');
  assert.equal(text, 'een');
});
