// The first project time of a project without a calendar of its own yet, and an event deleted
// elsewhere (audit 2026-12-23, round 7).
import { test, after } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';

process.env.TZ = 'Europe/Brussels';
const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
const every = globalThis.setInterval;
globalThis.setInterval = (...args) => every(...args).unref();
const { localJson } = await import('../platform/storage.js');
const { useStore } = await import('./useStore.js');
const { parseSlot, taskKey } = await import('../lib/planning.js');

const ok = (data) => ({ status: 200, data });
/** The events as Google has them. */
let events = {};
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
    if (service !== 'google') return ok({});
    if (path === 'users/me/calendarList') return ok({ items: [{ id: 'work', summary: 'work', primary: true, accessRole: 'owner' }] });
    if (path === 'calendars/work/events' && method === 'GET') return ok({ items: Object.values(events).filter((x) => x.status !== 'cancelled') });
    if (path === 'calendars/work/events') return ok((events[req.body.id || 'new'] = { status: 'confirmed', id: 'new', organizer: { self: true }, ...req.body }));
    const id = path.match(/^calendars\/work\/events\/(\w+)$/)?.[1];
    if (path.endsWith('/instances')) return ok({ items: [] });
    if (!id || !events[id]) return { status: 404, data: {} };
    if (method === 'GET') return ok(events[id]);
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
const url = (n) => `https://app.clickup.com/t/${n}`;
const key = (n) => taskKey('clickup', n);
const made = () => Object.values(events).filter((x) => x.status !== 'cancelled');

/** A project as the settings make it: no calendar chosen for its project times. */
function project(tasks = [], more = {}) {
  events = {};
  useStore.setState((st) => ({
    settings: { ...st.settings, projects: [{ id: 'P', name: 'Acme', slotCal: null, sources: [{ type: 'clickup', listId: 'L', acct: '0' }] }] },
    tasks: { x: { list: tasks.map((n) => ({ key: key(n), src: 'clickup', id: n, acct: '0', title: n, url: url(n), listId: 'L', status: { name: 'open' }, done: false, ps: null, pe: null, projectId: 'P', ...more })) } },
    events: [],
    toasts: [],
    undoEntry: null,
    ask: async () => true,
  }));
}
const slotCal = () => s().settings.projects[0].slotCal;

test('the first project time of a project is made, and its calendar is remembered', async () => {
  project();
  await s().createSlot({ start: at(9), end: at(10), projectName: 'Acme' });
  assert.equal(made().length, 1);
  assert.equal(slotCal(), 'work');
});

test('two tasks put together at the first project time', async () => {
  project(['a', 'b'], { ps: at(9).toISOString(), pe: at(10).toISOString() });
  const [a, b] = s().tasks.x.list;
  await s().mergeIntoSlot(a, b, at(8), 30);
  assert.deepEqual(made().map((x) => parseSlot(x.description).keys.sort()), [[key('a'), key('b')]]);
  assert.equal(slotCal(), 'work');
});

test('a change of an event deleted elsewhere is not called saved', async () => {
  project();
  events = { e1: { id: 'e1', status: 'confirmed', summary: 'Lunch', organizer: { self: true }, start: { dateTime: at(12).toISOString() }, end: { dateTime: at(13).toISOString() } } };
  await s().loadEvents({ quiet: true });
  const ev = s().events.find((x) => x.id === 'e1');
  events.e1.status = 'cancelled';
  await s().saveEvent(ev, { start: at(14), end: at(15) }).catch(() => {});
  assert.equal(events.e1.status, 'cancelled');
  assert.match(s().toasts.map((x) => x.text).join(), /no longer exists|bestaat niet meer/);
  assert.equal(s().undoEntry, null);
});

test('every function of the store that is called exists', () => {
  const src = new URL('../', import.meta.url);
  const files = readdirSync(src, { recursive: true }).filter((f) => /\.jsx?$/.test(f) && !/\.test\./.test(f));
  const missing = new Set();
  for (const f of files) {
    const text = readFileSync(new URL(f, src), 'utf8');
    for (const [, names] of text.matchAll(/const \{([^{}]+)\} = useStore\.getState\(\)/g)) for (const n of names.split(',')) if (n.trim() && !(n.split(/[:=]/)[0].trim() in s())) missing.add(`${f}: ${n}`);
    for (const [, name] of text.matchAll(/useStore\(\((\w)\) => \1\.(\w+)\)/g).map((m) => [0, m[2]])) if (!(name in s())) missing.add(`${f}: ${name}`);
    for (const [, name] of text.matchAll(/(?:\bget\(\)|\buseStore\.getState\(\)|\bs\(\))\.(\w+)\(/g)) if (typeof s()[name] !== 'function') missing.add(`${f}: ${name}`);
  }
  assert.deepEqual([...missing], []);
});
